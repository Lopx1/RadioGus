package uy.adrian.miradio.audio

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
    }

    private fun reiniciar() {
        x1.fill(0.0); x2.fill(0.0); y1.fill(0.0); y2.fill(0.0); suma.fill(0.0)
        cuenta = 0
    }

    /** Una muestra mono (-1..1). Llamar desde el hilo de audio solo si [mirando]. */
    fun muestra(v: Float) {
        if (tasa == 0) return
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
        }
    }

    /** Sin sonido (pausa o se dejó de mirar): las barras bajan a cero. */
    fun apagar() {
        niveles.fill(0f)
    }
}
