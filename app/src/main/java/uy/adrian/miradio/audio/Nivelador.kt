package uy.adrian.miradio.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * "Volumen parejo": un control automático de volumen lento, metido adentro de ExoPlayer
 * (procesa el audio antes de que llegue al parlante y a los efectos de Android).
 *
 * - Mide cuán fuerte suena la radio (promedio de unos 3 s, sin contar los graves ni los silencios)
 *   y lleva la ganancia de a poco hacia un nivel fijo: baja rápido si algo viene fuerte, sube
 *   despacito (medio dB por segundo) para que no "respire".
 * - Al cambiar de radio (ExoPlayer vacía el audio) la ganancia vuelve a 0 dB como máximo, mide
 *   rápido los primeros 2 s y además el sonido entra con un fundido corto: nunca un pico de golpe.
 * - Un limitador de picos al final evita que la ganancia sature.
 *
 * Se hace acá y no con DynamicsProcessing porque los efectos de Android no saben medir el nivel
 * (para eso harían falta el Visualizer y el permiso de micrófono); así además anda en Android 8 y 9
 * sin LoudnessEnhancer. El modo voz sí usa DynamicsProcessing (ver [ModoVoz]).
 *
 * Los ajustes se cambian desde el hilo principal; el audio corre en el hilo de ExoPlayer.
 */
@UnstableApi
class Nivelador : BaseAudioProcessor() {

    companion object {
        /** Nivel al que se lleva toda radio (RMS de la señal sin graves, en dB de escala completa). */
        private const val OBJETIVO_DB = -20f
        private const val GANANCIA_MIN_DB = -12f
        private const val GANANCIA_MAX_DB = 9f
        /** Debajo de esto es silencio o casi: no se mide (así la ganancia no sube en las pausas). */
        private const val SILENCIO_DB = -50f
        private const val TECHO = 0.89f // -1 dB
        private const val BLOQUE_MS = 50
        private const val ARRANQUE_RAPIDO_MS = 2_000
        private const val FUNDIDO_NORMAL_MS = 400
        private const val FUNDIDO_LARGO_MS = 3_000

        /** Si es true, el próximo arranque entra con un fundido largo (arranque solo). */
        @Volatile var fundidoLargoPendiente = false
    }

    /** Volumen parejo prendido o apagado. Apagado, la ganancia vuelve sola a 0 dB, despacio. */
    @Volatile var parejo = true

    /** Pedido de fundido de salida (para cambiar de transmisión sin corte seco). */
    @Volatile private var pedidoSalidaMs = 0
    @Volatile private var pedidoEntradaMs = 0

    // ---- Estado del hilo de audio ----
    private var tasa = 44_100
    private var canales = 2
    private var gananciaDb = 0f
    private var objetivoDb = 0f
    private var nivelDb = Float.NaN
    private var muestrasDesdeArranque = 0L
    private var sumaBloque = 0.0
    private var cuadrosBloque = 0
    // Filtro que saca los graves de la medición (primer orden, ~150 Hz)
    private var hpX = 0f
    private var hpY = 0f
    private var hpA = 0.98f
    private var fundido = 1f
    private var fundidoPaso = 1f
    private var fundidoHacia = 1f
    private var limite = 1f
    private var limiteSuelta = 0.999f
    /** Un cuadro de muestras (una por canal), reusado en cada buffer para no crear basura. */
    private var muestra = FloatArray(2)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    /** Pide bajar el sonido a 0 en [ms] (luego, al cambiar de transmisión, vuelve con el fundido de entrada). */
    fun fundirSalida(ms: Int) {
        pedidoSalidaMs = ms.coerceAtLeast(1)
    }

    /** Deshace un [fundirSalida] que al final no terminó en cambio de transmisión. */
    fun fundirEntrada(ms: Int) {
        pedidoSalidaMs = 0
        pedidoEntradaMs = ms.coerceAtLeast(1)
    }

    override fun onFlush() {
        tasa = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 44_100
        canales = inputAudioFormat.channelCount.coerceAtLeast(1)
        val dt = 1f / tasa
        val rc = 1f / (2f * Math.PI.toFloat() * 150f)
        hpA = rc / (rc + dt)
        hpX = 0f
        hpY = 0f
        sumaBloque = 0.0
        cuadrosBloque = 0
        muestrasDesdeArranque = 0
        nivelDb = Float.NaN
        // Radio nueva: nunca arrancar con más ganancia que la natural
        gananciaDb = min(gananciaDb, 0f)
        objetivoDb = gananciaDb
        limite = 1f
        limiteSuelta = exp(-1f / (0.15f * tasa))
        val ms = if (fundidoLargoPendiente) FUNDIDO_LARGO_MS else FUNDIDO_NORMAL_MS
        fundidoLargoPendiente = false
        fundido = 0f
        fundidoHacia = 1f
        fundidoPaso = 1f / (ms * tasa / 1000f)
        pedidoSalidaMs = 0
        pedidoEntradaMs = 0
        Espectro.configurar(tasa)
    }

    override fun onReset() {
        gananciaDb = 0f
        objetivoDb = 0f
        fundido = 1f
        fundidoHacia = 1f
        limite = 1f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val restantes = inputBuffer.remaining()
        if (restantes == 0) return
        val salida = replaceOutputBuffer(restantes)
        val entrada = inputBuffer.order(ByteOrder.nativeOrder())
        salida.order(ByteOrder.nativeOrder())

        val salidaPedida = pedidoSalidaMs
        if (salidaPedida > 0) {
            pedidoSalidaMs = 0
            fundidoHacia = 0f
            fundidoPaso = 1f / (salidaPedida * tasa / 1000f)
        }
        val entradaPedida = pedidoEntradaMs
        if (entradaPedida > 0) {
            pedidoEntradaMs = 0
            fundidoHacia = 1f
            fundidoPaso = 1f / (entradaPedida * tasa / 1000f)
        }

        val n = canales
        val cuadros = restantes / (2 * n)
        val porBloque = tasa * BLOQUE_MS / 1000
        if (muestra.size < n) muestra = FloatArray(n)
        // Cuánto puede moverse la ganancia por cuadro
        val cuadroSeg = 1f / tasa
        var lineal = dbALineal(gananciaDb)
        // Barras de la pantalla grande: solo si alguien las está mirando
        val espectro = Espectro.mirando
        if (espectro) Espectro.marcar(muestrasDesdeArranque)

        for (c in 0 until cuadros) {
            var mono = 0f
            for (k in 0 until n) {
                val v = entrada.short / 32768f
                muestra[k] = v
                mono += v
            }
            mono /= n

            // Medición (sin graves)
            val y = hpA * (hpY + mono - hpX)
            hpX = mono
            hpY = y
            sumaBloque += (y * y).toDouble()
            cuadrosBloque++
            if (cuadrosBloque >= porBloque) {
                cerrarBloque()
            }

            // La ganancia camina hacia el objetivo, más rápido para bajar que para subir
            val diferencia = objetivoDb - gananciaDb
            if (diferencia != 0f) {
                val rapido = muestrasDesdeArranque < ARRANQUE_RAPIDO_MS * tasa / 1000L
                val dbPorSeg = when {
                    diferencia < 0f && (rapido || diferencia < -4f) -> 12f
                    diferencia < 0f -> 1.5f
                    rapido -> 4f
                    else -> 0.5f
                }
                val paso = dbPorSeg * cuadroSeg
                gananciaDb = if (diferencia > 0f) min(objetivoDb, gananciaDb + paso) else max(objetivoDb, gananciaDb - paso)
                if ((c and 31) == 0) lineal = dbALineal(gananciaDb)
            }
            muestrasDesdeArranque++

            // Fundido de entrada / salida
            if (fundido != fundidoHacia) {
                fundido = if (fundido < fundidoHacia) min(fundidoHacia, fundido + fundidoPaso)
                else max(fundidoHacia, fundido - fundidoPaso)
            }
            // Curva suave (cuadrática) para que el fundido no se note "en escalón"
            val g = lineal * fundido * fundido

            // Limitador de picos: ataque inmediato, suelta en ~150 ms
            var pico = 0f
            for (k in 0 until n) pico = max(pico, abs(muestra[k] * g))
            limite = if (pico * limite > TECHO) TECHO / pico else 1f - (1f - limite) * limiteSuelta
            val total = g * limite
            // Sin el limitador de picos, que aplanaría justo los golpes que tienen que hacer saltar las barras
            if (espectro) Espectro.muestra(mono * g)
            for (k in 0 until n) {
                val v = (muestra[k] * total).coerceIn(-1f, 1f)
                salida.putShort((v * 32767f).toInt().toShort())
            }
        }
        // Si quedó algún byte suelto (no debería), se copia tal cual
        while (entrada.hasRemaining()) salida.put(entrada.get())
        salida.flip()
    }

    private fun cerrarBloque() {
        val ms = sumaBloque / cuadrosBloque.coerceAtLeast(1)
        sumaBloque = 0.0
        cuadrosBloque = 0
        val bloqueDb = if (ms <= 1e-12) -120f else (10.0 * log10(ms)).toFloat()
        if (bloqueDb > SILENCIO_DB) {
            val rapido = muestrasDesdeArranque < ARRANQUE_RAPIDO_MS * tasa / 1000L
            // Promedio en dB: ~0,3 s al arrancar, ~3 s después
            val tau = if (rapido) 0.3f else 3f
            val a = 1f - exp(-(BLOQUE_MS / 1000f) / tau)
            nivelDb = if (nivelDb.isNaN()) bloqueDb else nivelDb + (bloqueDb - nivelDb) * a
        }
        objetivoDb = if (parejo && !nivelDb.isNaN()) {
            (OBJETIVO_DB - nivelDb).coerceIn(GANANCIA_MIN_DB, GANANCIA_MAX_DB)
        } else if (parejo) {
            min(objetivoDb, 0f)
        } else 0f
    }

    private fun dbALineal(db: Float): Float = exp(db * (ln(10f) / 20f))
}
