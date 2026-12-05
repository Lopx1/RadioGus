package uy.adrian.miradio.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import uy.adrian.miradio.R
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.random.Random

/**
 * La estática que suena mientras se mueve el dial, como en una radio de verdad.
 *
 * - El audio (res/raw/sintonia) se decodifica una sola vez a PCM en memoria, en un hilo propio.
 * - Ese mismo hilo lo escribe en un AudioTrack en streaming y aplica los fundidos muestra a muestra,
 *   así nunca hay clics. Si pasa un rato sin uso (30 s), suelta el AudioTrack y el hilo termina.
 * - Mientras se arrastra, la radio que suena baja al 20 % (player.volume) y vuelve con la radio nueva.
 *
 * Todo lo público se llama desde el hilo principal.
 */
object SonidoSintonia {
    /** Volumen de la estática respecto a la radio: que nunca suene más fuerte que una emisora. */
    private const val NIVEL = 0.55f
    /** Unos -10 dB: lo que queda sonando mientras conecta la radio elegida. */
    private const val NIVEL_ESPERA = NIVEL * 0.316f
    /** Volumen de la radio mientras suena la estática del arrastre. */
    private const val RADIO_AGACHADA = 0.2f
    /** Unos -20 dB: la estática de fondo mientras se reconecta una radio que se cortó. */
    private const val NIVEL_FONDO = NIVEL * 0.1f
    private const val FONDO_ENTRA_MS = 2_000L
    private const val FONDO_SALE_MS = 1_500L
    private const val ESPERA_MAXIMA_MS = 8_000L
    private const val SIN_USO_MS = 30_000L

    private enum class Modo { QUIETO, ARRASTRE, ESPERA, RAFAGA }

    // ---- Lado del hilo principal ----
    private val principal = Handler(Looper.getMainLooper())
    private var modo = Modo.QUIETO
    private var player: Player? = null
    private var escucha: Player.Listener? = null
    private var rampa: Runnable? = null
    private val tope = Runnable { soltarRadio(conCruce = false) }

    // ---- Compartido con el hilo de audio (todo bajo `lock`) ----
    private val lock = java.lang.Object()
    private var hilo: Thread? = null
    private var appContext: Context? = null
    private var activo = false
    private var objetivo = 0f
    private var paso = 0f
    /** Fracción 0..1 del audio donde arrancar; -1 = seguir donde estaba. */
    private var saltarA = -1f
    /** Si es > 0, cuántas muestras faltan para que la ráfaga empiece a apagarse. */
    private var rafagaMuestras = 0L
    private var rafagaSalidaMs = 0L
    private var salir = false

    @Volatile private var pcm: ShortArray? = null
    @Volatile private var tasa = 44_100
    @Volatile private var ganancia = 0f
    /** Nivel al que vuelve la estática cuando no se está usando el dial (0, o el fondo de reconexión). */
    @Volatile private var reposo = 0f

    /** Decodifica el audio de antemano (en otro hilo) para que el primer arrastre ya suene. */
    fun preparar(context: Context) {
        if (pcm != null) return
        synchronized(lock) { asegurarHilo(context) }
    }

    /** Empieza un arrastre del dial: estática desde un lugar al azar y la radio que suena baja. */
    fun empezar(context: Context, player: Player?) {
        cortarEspera()
        modo = Modo.ARRASTRE
        this.player = player
        rampaVolumen(RADIO_AGACHADA, 250)
        mandar(context, NIVEL, 60, azar = true)
    }

    /**
     * Terminó el arrastre. Si se soltó sobre una radio con señal, la estática queda bajita hasta que
     * la radio suene y entonces se cruzan; si no, se apaga y la radio vuelve a su volumen.
     */
    fun terminar(haciaRadio: Boolean) {
        if (modo != Modo.ARRASTRE) return
        val p = player
        if (!haciaRadio || p == null) {
            modo = Modo.QUIETO
            mandar(null, reposo, 150)
            rampaVolumen(1f, 300)
            return
        }
        modo = Modo.ESPERA
        mandar(null, NIVEL_ESPERA, 120)
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) soltarRadio(conCruce = true)
            }

            override fun onPlayerError(error: PlaybackException) = soltarRadio(conCruce = false)
        }
        escucha = l
        p.addListener(l)
        principal.postDelayed(tope, ESPERA_MAXIMA_MS)
    }

    /** Un pedacito de dial que pasa, para los saltos con ‹ ›. */
    fun rafaga(context: Context, ms: Long = 350) {
        if (modo == Modo.ARRASTRE || modo == Modo.ESPERA) return
        modo = Modo.RAFAGA
        mandar(context, NIVEL, 40, azar = true, rafagaMs = ms)
    }

    /**
     * Estática de fondo muy bajita mientras el servicio reconecta una radio que se cortó.
     * Entra en ~2 s y sale en ~1,5 s, nunca de golpe. Si en ese momento se está usando el dial,
     * el dial manda y al terminar la estática queda en este nivel de fondo.
     */
    fun fondo(context: Context, encendido: Boolean) {
        val nivel = if (encendido) NIVEL_FONDO else 0f
        if (reposo == nivel) return
        reposo = nivel
        if (modo == Modo.QUIETO || modo == Modo.RAFAGA) {
            modo = Modo.QUIETO
            if (encendido) mandar(context, nivel, FONDO_ENTRA_MS) else mandar(null, 0f, FONDO_SALE_MS)
        }
    }

    /** Si se está arrastrando (y la pantalla se va), se apaga como si se hubiera soltado sin radio. */
    fun cancelarArrastre() {
        if (modo == Modo.ARRASTRE) terminar(haciaRadio = false)
    }

    /** Corta todo ya (la app se va al fondo): estática afuera y la radio a su volumen. */
    fun callar() {
        cortarEspera()
        rampa?.let(principal::removeCallbacks)
        rampa = null
        runCatching { player?.volume = 1f }
        modo = Modo.QUIETO
        player = null
        mandar(null, reposo, 150)
    }

    /** Suelta el AudioTrack y el hilo (onDestroy). El audio decodificado queda en memoria. */
    fun liberar() {
        callar()
        // Si está sonando el fondo de reconexión (lo maneja el servicio), el hilo sigue
        if (reposo > 0f) return
        synchronized(lock) {
            salir = true
            activo = false
            lock.notifyAll()
        }
    }

    // ---------------------------------------------------------------------------------------------

    /** La radio nueva ya suena (fundido cruzado) o no va a sonar (fundido de salida). */
    private fun soltarRadio(conCruce: Boolean) {
        if (modo != Modo.ESPERA) return
        cortarEspera()
        modo = Modo.QUIETO
        if (conCruce) {
            mandar(null, reposo, 600)
            rampaVolumen(1f, 600)
        } else {
            mandar(null, reposo, 150)
            rampaVolumen(1f, 300)
        }
    }

    private fun cortarEspera() {
        principal.removeCallbacks(tope)
        escucha?.let { l -> runCatching { player?.removeListener(l) } }
        escucha = null
    }

    /** Lleva player.volume de a poco hasta [hasta] (en el hilo principal, como pide el MediaController). */
    private fun rampaVolumen(hasta: Float, ms: Long) {
        rampa?.let(principal::removeCallbacks)
        rampa = null
        val p = player ?: return
        val desde = runCatching { p.volume }.getOrDefault(1f)
        if (abs(desde - hasta) < 0.01f) {
            runCatching { p.volume = hasta }
            return
        }
        val inicio = SystemClock.uptimeMillis()
        val r = object : Runnable {
            override fun run() {
                val t = ((SystemClock.uptimeMillis() - inicio) / ms.toFloat()).coerceIn(0f, 1f)
                runCatching { p.volume = desde + (hasta - desde) * t }
                if (t < 1f) principal.postDelayed(this, 16) else if (rampa === this) rampa = null
            }
        }
        rampa = r
        r.run()
    }

    /** Le pide al hilo de audio que vaya hasta [nivel] en [ms]. */
    private fun mandar(context: Context?, nivel: Float, ms: Long, azar: Boolean = false, rafagaMs: Long = 0) {
        synchronized(lock) {
            if (nivel <= 0f && hilo == null) return
            if (context != null) asegurarHilo(context)
            if (hilo == null) return
            // Una ráfaga se apaga sola; cualquier otro pedido cancela esa cuenta
            rafagaMuestras = rafagaMs * tasa / 1000
            rafagaSalidaMs = 120
            if (azar) saltarA = Random.nextFloat()
            objetivo = nivel
            val muestras = (ms * tasa / 1000).coerceAtLeast(1)
            paso = (abs(nivel - ganancia) / muestras).coerceAtLeast(1e-6f)
            if (nivel > 0f) activo = true
            salir = false
            lock.notifyAll()
        }
    }

    /** Llamar con `lock` tomado. */
    private fun asegurarHilo(context: Context) {
        appContext = context.applicationContext
        if (hilo != null) return
        salir = false
        hilo = Thread(::bucle, "sintonia").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    // ---- Hilo de audio ----

    private fun bucle() {
        val datos = pcm ?: appContext?.let { runCatching { decodificar(it) }.getOrNull() }
        if (datos == null || datos.isEmpty()) {
            synchronized(lock) { hilo = null; activo = false }
            return
        }
        pcm = datos
        var pista: AudioTrack? = null
        var sonando = false
        var pos = 0
        var g = 0f
        val bloque = ShortArray(tasa / 100) // 10 ms
        try {
            while (true) {
                var obj: Float
                var p: Float
                synchronized(lock) {
                    if (!activo) {
                        // Deja terminar lo que ya se escribió (que termina en silencio) y espera
                        if (sonando) { runCatching { pista?.stop() }; sonando = false }
                        val hasta = SystemClock.uptimeMillis() + SIN_USO_MS
                        while (!activo && !salir) {
                            val falta = hasta - SystemClock.uptimeMillis()
                            if (falta <= 0) break
                            lock.wait(falta)
                        }
                        if (!activo || salir) {
                            hilo = null
                            activo = false
                            return
                        }
                    }
                    // Solo salta de lugar si está en silencio: así nunca hay un corte audible
                    if (saltarA >= 0f) {
                        if (g < 0.001f) pos = (saltarA * datos.size).toInt().coerceIn(0, datos.size - 1)
                        saltarA = -1f
                    }
                    if (rafagaMuestras > 0) {
                        rafagaMuestras -= bloque.size
                        if (rafagaMuestras <= 0) {
                            objetivo = reposo
                            paso = (abs(g - reposo) / (rafagaSalidaMs * tasa / 1000)).coerceAtLeast(1e-6f)
                        }
                    }
                    obj = objetivo
                    p = paso
                }
                if (pista == null) pista = crearPista()
                if (pista == null) {
                    synchronized(lock) { hilo = null; activo = false }
                    return
                }
                for (i in bloque.indices) {
                    g = when {
                        g < obj -> minOf(obj, g + p)
                        g > obj -> maxOf(obj, g - p)
                        else -> g
                    }
                    bloque[i] = (datos[pos] * g).toInt().toShort()
                    pos++
                    if (pos >= datos.size) pos = 0
                }
                ganancia = g
                if (!sonando) { pista.play(); sonando = true }
                pista.write(bloque, 0, bloque.size)
                if (g <= 0f && obj <= 0f) {
                    synchronized(lock) {
                        if (objetivo <= 0f) {
                            activo = false
                            principal.post { if (modo == Modo.RAFAGA) modo = Modo.QUIETO }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            synchronized(lock) { hilo = null; activo = false }
        } finally {
            runCatching { pista?.release() }
            ganancia = 0f
        }
    }

    private fun crearPista(): AudioTrack? = runCatching {
        val min = AudioTrack.getMinBufferSize(tasa, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(tasa)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(min * 2, tasa / 10 * 2)) // unos 100 ms
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
    }.getOrNull()

    /** res/raw/sintonia → PCM 16 bits mono, con la vuelta del loop ya fundida para que no se note. */
    private fun decodificar(context: Context): ShortArray {
        val extractor = MediaExtractor()
        context.resources.openRawResourceFd(R.raw.sintonia).use { afd ->
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        }
        var codec: MediaCodec? = null
        try {
            val indice = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            extractor.selectTrack(indice)
            val formato = extractor.getTrackFormat(indice)
            var canales = formato.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = formato.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val duracionUs = if (formato.containsKey(MediaFormat.KEY_DURATION)) formato.getLong(MediaFormat.KEY_DURATION) else 90_000_000L
            var salida = ShortArray((duracionUs * rate / 1_000_000L + rate).toInt())
            var n = 0

            codec = MediaCodec.createDecoderByType(formato.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(formato, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var finEntrada = false
            var finSalida = false
            while (!finSalida) {
                if (!finEntrada) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val leidos = extractor.readSampleData(buf, 0)
                        if (leidos < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            finEntrada = true
                        } else {
                            codec.queueInputBuffer(i, 0, leidos, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        canales = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    o >= 0 -> {
                        if (info.size > 0) {
                            val buf = codec.getOutputBuffer(o)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val cortos = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val cuadros = cortos.remaining() / canales
                            if (n + cuadros > salida.size) salida = salida.copyOf(maxOf(salida.size * 3 / 2, n + cuadros))
                            for (c in 0 until cuadros) {
                                var suma = 0
                                for (k in 0 until canales) suma += cortos.get(c * canales + k)
                                salida[n++] = (suma / canales).toShort()
                            }
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finSalida = true
                    }
                }
            }
            tasa = rate
            return hacerLoop(salida, n, rate / 20)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /**
     * Funde los últimos [largo] cuadros con los primeros y los recorta del final: así, al llegar
     * al final y volver al principio, la onda sigue sin salto.
     */
    private fun hacerLoop(datos: ShortArray, n: Int, largo: Int): ShortArray {
        if (n <= largo * 4) return datos.copyOf(n)
        val total = n - largo
        val r = datos.copyOf(total)
        for (i in 0 until largo) {
            val t = i / largo.toFloat()
            r[i] = (datos[i] * t + datos[total + i] * (1f - t)).toInt().toShort()
        }
        return r
    }
}
