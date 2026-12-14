package uy.adrian.miradio.audio

import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Barras que se mueven con el sonido (pantalla grande de la tele), como los equipos de antes.
 *
 * El [Nivelador] le pasa cada muestra (mono, ya con el volumen parejo) mientras alguien mira
 * ([mirando] en true): un banco de filtros pasabanda, uno por barra, mide cuánto suena cada zona
 * de graves a agudos. Sin el Visualizer de Android, así que no hace falta el permiso de micrófono.
 * Con nadie mirando no gasta nada.
 *
 * [niveles] lo escribe el hilo de audio y lo lee la pantalla: son solo dibujos, no hace falta
 * sincronizar más que eso.
 */
object Espectro {
    const val BARRAS = 16
    private const val HZ_MIN = 50.0
    private const val HZ_MAX = 12_000.0
    /** Rango que se dibuja: -48 dB = barra vacía, -6 dB = llena (antes casi siempre estaban llenas). */
    private const val PISO_DB = -48f
    private const val TECHO_DB = -6f
    /** Cuántas mediciones por segundo (una por cuadro de pantalla, más o menos). */
    private const val POR_SEGUNDO = 40

    /** true mientras la pantalla grande está a la vista. */
    @Volatile var mirando = false

    /**
     * Posición de lo que suena por el parlante (ms desde el último arranque del audio) y cuándo se tomó
     * ([SystemClock.uptimeMillis]); -1 = no está sonando. La escribe el servicio de audio.
     */
    @Volatile var sonandoMs = -1L
    @Volatile var sonandoEn = 0L

    /**
     * Cuenta cuántas veces arrancó de cero el audio ([configurar]) y cuándo fue la última ([SystemClock.uptimeMillis]).
     * El servicio la mira para anotar en qué posición del reproductor empezó esa cuenta, así [sonandoMs] queda en
     * los mismos ms que las medidas aunque la posición del reproductor no arranque en 0 (vivos HLS).
     */
    @Volatile var epoca = 0
    @Volatile var epocaEn = 0L

    /** Nivel de cada barra de 0 a 1, de graves (0) a agudos. */
    val niveles = FloatArray(BARRAS)

    // ---- Estado del hilo de audio ----
    private var tasa = 0
    private val b0 = DoubleArray(BARRAS)
    private val b2 = DoubleArray(BARRAS)
    private val a1 = DoubleArray(BARRAS)
    private val a2 = DoubleArray(BARRAS)
    private val x1 = DoubleArray(BARRAS)
    private val x2 = DoubleArray(BARRAS)
    private val y1 = DoubleArray(BARRAS)
    private val y2 = DoubleArray(BARRAS)
    private val suma = DoubleArray(BARRAS)
    private var cuenta = 0
    private var porVentana = 1
    /** Cuadros de audio medidos desde el último arranque (para saber a qué ms del reproductor corresponde cada medida). */
    private var cuadro = 0L

    // ---- Historial: las barras se miden ~0,4 s antes de que el sonido salga por el parlante ----
    // (medido en la tele 2026-12-14: 367 a 442 ms). Se guardan con su ms y se muestran a tiempo.
    private const val HISTORIAL = 128 // a 40 por segundo, 3,2 s
    private val tiempos = LongArray(HISTORIAL) { Long.MIN_VALUE }
    private val historial = FloatArray(HISTORIAL * BARRAS)
    @Volatile private var escritos = 0

    /** Arma los filtros para la frecuencia de muestreo (si cambió). Llamar desde el hilo de audio. */
    fun configurar(tasaNueva: Int) {
        if (tasaNueva <= 0) return
        if (tasaNueva != tasa) {
            tasa = tasaNueva
            val tope = minOf(HZ_MAX, tasa * 0.45)
            val q = 2.0
            for (i in 0 until BARRAS) {
                // Frecuencias repartidas parejo en escala logarítmica (como el oído)
                val f = HZ_MIN * (tope / HZ_MIN).pow(i / (BARRAS - 1.0))
                val w = 2 * PI * f / tasa
                val alfa = sin(w) / (2 * q)
                val a0 = 1 + alfa
                // Pasabanda con ganancia 0 dB en el centro (RBJ)
                b0[i] = alfa / a0
                b2[i] = -alfa / a0
                a1[i] = -2 * cos(w) / a0
                a2[i] = (1 - alfa) / a0
            }
            porVentana = (tasa / POR_SEGUNDO).coerceAtLeast(1)
        }
        reiniciar()
        epocaEn = SystemClock.uptimeMillis()
        epoca++
    }

    private fun reiniciar() {
        x1.fill(0.0); x2.fill(0.0); y1.fill(0.0); y2.fill(0.0); suma.fill(0.0)
        cuenta = 0
        cuadro = 0
        tiempos.fill(Long.MIN_VALUE)
    }

    /** Antes de cada tanda de muestras: cuántos cuadros lleva el audio desde el arranque. */
    fun marcar(cuadrosDesdeArranque: Long) {
        cuadro = cuadrosDesdeArranque
    }

    /**
     * Copia en [destino] las barras de lo que suena ahora por el parlante, o ceros si no suena nada.
     * Llamar desde la pantalla.
     */
    fun nivelesAhora(destino: FloatArray, ahoraUptime: Long) {
        val pos = sonandoMs
        if (pos < 0) { destino.fill(0f); return }
        val ms = pos + (ahoraUptime - sonandoEn).coerceIn(0L, 1000L)
        // La medida más nueva que ya debería haber sonado
        var mejor = -1
        var mejorT = Long.MIN_VALUE
        for (k in 0 until HISTORIAL) {
            val t = tiempos[k]
            if (t != Long.MIN_VALUE && t <= ms && t > mejorT) { mejorT = t; mejor = k }
        }
        if (mejor < 0 || ms - mejorT > 300) { destino.fill(0f); return }
        System.arraycopy(historial, mejor * BARRAS, destino, 0, BARRAS)
    }

    // ---- Onda cruda para el Túnel (projectM): las muestras con su número de cuadro de audio ----
    // Igual que las barras, se guardan al decodificar y se leen cuando suenan (~0,4 s después).
    private const val ONDA = 1 shl 17 // 2,7 s a 48 kHz
    /** true mientras el Túnel quiere la onda; si no, no se guarda nada (ni se reserva memoria). */
    @Volatile var conOnda = false
    @Volatile private var onda: FloatArray? = null
    @Volatile private var ondaCuadro: IntArray? = null

    /**
     * Copia en [destino] las muestras que sonaron por el parlante desde [desde] (número de cuadro de audio,
     * exclusivo) hasta ahora, como mucho destino.size (las más nuevas). Devuelve cuántas copió y deja en
     * [fin] el cuadro hasta el que llegó (pasarlo como [desde] la próxima vez). Llamar desde la pantalla.
     */
    fun ondaAhora(destino: FloatArray, desde: Long, ahoraUptime: Long, fin: LongArray): Int {
        val buf = onda
        val marcas = ondaCuadro
        val pos = sonandoMs
        val t = tasa
        if (buf == null || marcas == null || pos < 0 || t <= 0) { fin[0] = -1; return 0 }
        val ms = pos + (ahoraUptime - sonandoEn).coerceIn(0L, 1000L)
        val hasta = ms * t / 1000L
        fin[0] = hasta
        var inicio = if (desde < 0 || desde > hasta) hasta - destino.size / 2 else desde
        if (hasta - inicio > destino.size) inicio = hasta - destino.size
        var n = 0
        var c = inicio + 1
        while (c <= hasta) {
            val k = (c and (ONDA - 1).toLong()).toInt()
            // Si esa muestra no es la que corresponde (no llegó todavía o es vieja), silencio
            destino[n++] = if (marcas[k] == c.toInt()) buf[k] else 0f
            c++
        }
        return n
    }

    /** Una muestra mono (-1..1). Llamar desde el hilo de audio solo si [mirando]. */
    fun muestra(v: Float) {
        if (tasa == 0) return
        cuadro++
        if (conOnda) {
            var buf = onda
            var marcas = ondaCuadro
            if (buf == null || marcas == null) {
                marcas = IntArray(ONDA) { Int.MIN_VALUE }
                buf = FloatArray(ONDA)
                ondaCuadro = marcas
                onda = buf
            }
            // El cuadro de esta muestra arranca en 1 (igual que la cuenta de ms de las barras)
            val k = (cuadro and (ONDA - 1).toLong()).toInt()
            buf[k] = v
            marcas[k] = cuadro.toInt()
        } else if (onda != null) {
            onda = null
            ondaCuadro = null
        }
        val x = v.toDouble()
        for (i in 0 until BARRAS) {
            val y = b0[i] * x + b2[i] * x2[i] - a1[i] * y1[i] - a2[i] * y2[i]
            x2[i] = x1[i]; x1[i] = x
            y2[i] = y1[i]; y1[i] = y
            suma[i] += y * y
        }
        if (++cuenta >= porVentana) {
            for (i in 0 until BARRAS) {
                val rms = sqrt(suma[i] / cuenta)
                val db = if (rms <= 1e-7) -140f else (20 * log10(rms)).toFloat()
                // Los agudos tienen menos energía: se les da una ayudita para que las barras se parezcan
                val compensado = db + 9f * i / (BARRAS - 1)
                niveles[i] = ((compensado - PISO_DB) / (TECHO_DB - PISO_DB)).coerceIn(0f, 1f)
                suma[i] = 0.0
            }
            cuenta = 0
            // Al historial, con el ms del medio de la ventana
            val k = escritos % HISTORIAL
            System.arraycopy(niveles, 0, historial, k * BARRAS, BARRAS)
            tiempos[k] = (cuadro - porVentana / 2) * 1000L / tasa
            escritos = k + 1
        }
    }

    /** Sin sonido (pausa o se dejó de mirar): las barras bajan a cero. */
    fun apagar() {
        niveles.fill(0f)
        tiempos.fill(Long.MIN_VALUE)
    }
}
