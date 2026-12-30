package uy.adrian.miradio.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import uy.adrian.miradio.Config
import uy.adrian.miradio.PlaybackService
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Red
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.Salud
import uy.adrian.miradio.data.NoEstaEnVivo
import uy.adrian.miradio.data.Stream
import uy.adrian.miradio.data.YouTube
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cuida la conexión de la radio que suena, del lado del servicio:
 *
 * - Calidad automática (solo con Calidad AUTO): si se traba dos veces en 20 s o tarda más de 4 s en
 *   arrancar, pasa a la transmisión de menos kbps de la misma radio. Si anda bien 90 s, mide si la
 *   red da para la siguiente mejor (dentro del tope: 64 kbps con datos) y, si da, cambia con un
 *   fundido corto. Si la mejor falla enseguida, no vuelve a probarla por 10 min (después 20, 40...).
 * - Señal (Repositorio.senal 0..4) según cortes del último minuto, búfer y si está conectando.
 * - Lo que suena (Repositorio.sonandoAhora) desde los metadatos ICY/ID3, limpio.
 * - No quedarse muda (pref NO_QUEDAR_MUDA): si se corta, estática de fondo muy bajita y reintentos
 *   solos a los 2, 4, 8, 15 y 30 s (y después cada 30 s), rotando por las transmisiones de la radio.
 *   Si vuelve internet, reintenta enseguida. Pausar o apagar corta todo.
 *   Con la pref apagada, se comporta como antes (alternativas y hasta 5 reintentos).
 * - Señal de prueba: si el metadato dice que lo que suena es ruido blanco, un tono, etc. (hay radios
 *   que dejan puesto el test del servidor), esa transmisión se da por caída por 10 min: se pasa a la
 *   siguiente de la misma radio y, si no queda ninguna, se para con el aviso "Esta radio no está
 *   transmitiendo ahora". No entra en reconexión (reintentar ruido no tiene sentido).
 * - Canales de YouTube ("yt://<canalId>", ver FuenteYT): tienen una sola transmisión, así que no
 *   hay subir ni bajar calidad. Si el canal no está en vivo, se reintenta como cualquier corte
 *   (puede ser un corte del vivo) pero solo una vuelta de esperas (~1 min); después se para con
 *   el aviso "Este canal no está en vivo ahora". Con "no quedarse muda" apagada se para enseguida.
 *
 * Todo corre en el hilo principal (el del player).
 */
@UnstableApi
class Transmision(
    private val context: Context,
    private val player: ExoPlayer,
    private val prefs: SharedPreferences,
    private val nivelador: Nivelador,
) : Player.Listener {

    private companion object {
        val ESPERAS_S = intArrayOf(2, 4, 8, 15, 30)
        const val ARRANQUE_LENTO_MS = 4_000L
        const val VENTANA_CORTES_MS = 20_000L
        const val ESTABLE_PARA_SUBIR_MS = 90_000L
        const val TRABADO_MS = 12_000L
        const val SIN_ARRANCAR_MS = 15_000L
        const val BLOQUEO_SUBIR_MS = 10 * 60_000L
        const val BLOQUEO_SUBIR_MAX_MS = 60 * 60_000L
        const val TOPE_DATOS_KBPS = 64
        /** Cada cuánto se vuelve a pedir el audio si otro no lo suelta (una llamada). */
        const val ESPERA_FOCO_MS = 5_000L
        const val PRUEBA_REINTENTO_MS = 10 * 60_000L
        const val AVISO_SIN_TRANSMISION = "Esta radio no está transmitiendo ahora"
        const val AVISO_SIN_VIVO = "Este canal no está en vivo ahora"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val red = context.getSystemService(ConnectivityManager::class.java)

    private var emisoraId: String? = null
    /** URL que puso este mismo código (para distinguir sus cambios de los de la persona). */
    private var urlPropia: String? = null
    private var estadoAnterior = Player.STATE_IDLE
    /** La transmisión actual ya llegó a sonar. */
    private var listo = false
    private val cortes = ArrayDeque<Long>()
    private var bajadaEn = Long.MIN_VALUE / 2
    private var subidaDesde: String? = null
    private var subidaEn = Long.MIN_VALUE / 2
    /** Por radio: hasta cuándo no probar subir de calidad, y cuánto esperar la próxima vez. */
    private val bloqueoSubir = HashMap<String, Pair<Long, Long>>()
    private var sondeando = false
    /** URL de transmisiones que mandaban una señal de prueba, y hasta cuándo no se vuelven a usar. */
    private val deParaPrueba = HashMap<String, Long>()

    private var intento = 0
    private var baseRotacion = 0
    private var esperandoReintento = false
    private var reintentosViejos = 0
    /** Ya se llamó a [liberar]: lo que llegue tarde (medición de red, avisos de red) no hace nada. */
    private var liberado = false

    // ---------------------------------------------------------------------------------------------
    // Ciclo de vida

    private val escuchaRed = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post {
                // En una llamada no se reconecta: se retoma cuando termina (ver onPlaybackSuppressionReasonChanged)
                if (!liberado && esperandoReintento && !suprimido()) {
                    handler.removeCallbacks(reintento)
                    handler.postDelayed(reintento, 1_000)
                }
            }
        }
    }

    fun arrancar() {
        player.addListener(this)
        runCatching { red?.registerDefaultNetworkCallback(escuchaRed) }
        if (player.playWhenReady) handler.post(tickSenal)
    }

    fun liberar() {
        liberado = true
        player.removeListener(this)
        runCatching { red?.unregisterNetworkCallback(escuchaRed) }
        terminarReconexion()
        handler.removeCallbacksAndMessages(null)
        Repositorio.senal.value = 0
    }

    // ---------------------------------------------------------------------------------------------
    // Eventos del player

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val url = mediaItem?.localConfiguration?.uri?.toString()
        if (url != null && url == urlPropia) {
            urlPropia = null
            return
        }
        urlPropia = null
        // La persona eligió una radio (u otra vez la misma, desde cero)
        limpiarAvisoDePrueba()
        val nueva = mediaItem?.mediaId
        if (nueva != emisoraId) {
            cortes.clear()
            Repositorio.sonandoAhora.value = null
            subidaDesde = null
            purgarRecuerdos(nueva)
        }
        emisoraId = nueva
        intento = 0
        reintentosViejos = 0
        esperandoReintento = false
        handler.removeCallbacks(reintento)
        empezarConexion()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val ahora = SystemClock.elapsedRealtime()
        when (playbackState) {
            Player.STATE_READY -> {
                handler.removeCallbacks(chequeoArranque)
                handler.removeCallbacks(trabado)
                listo = true
                reintentosViejos = 0
                programarSubir()
            }
            Player.STATE_BUFFERING -> {
                if (estadoAnterior == Player.STATE_IDLE || !listo) {
                    if (estadoAnterior == Player.STATE_IDLE) empezarConexion()
                } else if (player.playWhenReady) {
                    // Se trabó una transmisión que ya sonaba
                    cortes.addLast(ahora)
                    while (cortes.isNotEmpty() && ahora - cortes.first() > 60_000) cortes.removeFirst()
                    handler.removeCallbacks(subir)
                    val recientes = cortes.count { ahora - it <= VENTANA_CORTES_MS }
                    if (!(calidadAuto() && recientes >= 2 && bajar())) {
                        handler.removeCallbacks(trabado)
                        handler.postDelayed(trabado, TRABADO_MS)
                    }
                }
            }
            // Una radio en vivo no "termina": se cortó
            Player.STATE_ENDED -> if (player.playWhenReady) { if (noQuedarMuda()) falla() else probarOtraTransmisionComoAntes() }
            Player.STATE_IDLE -> {
                handler.removeCallbacks(chequeoArranque)
                handler.removeCallbacks(trabado)
                handler.removeCallbacks(subir)
            }
        }
        estadoAnterior = playbackState
        actualizarSenal()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            intento = 0
            terminarReconexion()
            Salud.marcar(context, emisoraId, anda = true)
        }
        actualizarSenal()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        handler.removeCallbacks(tickSenal)
        if (playWhenReady) {
            limpiarAvisoDePrueba()
            handler.post(tickSenal) // la señal se recalcula cada segundo solo mientras suena
        }
        if (!playWhenReady) {
            // Pausa o apagado: se corta todo (reintentos, estática, sondeos)
            terminarReconexion()
            handler.removeCallbacks(chequeoArranque)
            handler.removeCallbacks(trabado)
            handler.removeCallbacks(subir)
        }
        actualizarSenal()
    }

    /**
     * Llamada (o algo que se queda con el audio un rato): la radio queda en pausa "suprimida".
     * Mientras dura, nada de estática de fondo ni reintentos; al terminar, se retoma.
     */
    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            if (Repositorio.reconectando.value) SonidoSintonia.fondo(context, false)
            if (esperandoReintento) handler.removeCallbacks(reintento) // queda esperando la vuelta
            handler.removeCallbacks(trabado)
            handler.removeCallbacks(chequeoArranque)
        } else if (player.playWhenReady) {
            if (Repositorio.reconectando.value) {
                SonidoSintonia.fondo(context, true)
                if (esperandoReintento) {
                    handler.removeCallbacks(reintento)
                    handler.postDelayed(reintento, 1_000)
                }
            } else if (player.playbackState == Player.STATE_BUFFERING) {
                // Se trabó durante la llamada: se le da el plazo de siempre desde ahora
                handler.removeCallbacks(trabado)
                handler.postDelayed(trabado, TRABADO_MS)
            }
        }
        actualizarSenal()
    }

    private fun suprimido() = audioPrestado || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE

    // ---------------------------------------------------------------------------------------------
    // El audio del teléfono mientras se reconecta

    private val audio = context.getSystemService(AudioManager::class.java)
    private var tengoFoco = false
    private var audioPrestado = false

    /**
     * Entre reintentos el player está detenido y suelta el foco de audio: sin pedirlo acá, la estática seguiría
     * sonando arriba de una llamada o de otra app de música.
     */
    private val pedidoDeFoco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
        )
        .setOnAudioFocusChangeListener({ cambio ->
            if (tengoFoco) when (cambio) {
                // Otra app se quedó con el audio: como cualquier radio, se pausa
                AudioManager.AUDIOFOCUS_LOSS -> player.pause()
                // Alguien lo usa un rato (el asistente): Android avisa cuando lo devuelve
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    audioPrestado = true
                    SonidoSintonia.fondo(context, false)
                    esperandoReintento = true
                    handler.removeCallbacks(reintento)
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    audioPrestado = false
                    SonidoSintonia.fondo(context, true)
                    handler.removeCallbacks(reintento)
                    handler.postDelayed(reintento, 1_000)
                }
            }
        }, handler)
        .build()

    private fun tomarFoco(): Boolean {
        val am = audio ?: return true
        tengoFoco = am.requestAudioFocus(pedidoDeFoco) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return tengoFoco
    }

    /** Antes de que el player vuelva a intentar: él pide el suyo. */
    private fun soltarFoco() {
        audioPrestado = false
        if (!tengoFoco) return
        tengoFoco = false
        audio?.abandonAudioFocusRequest(pedidoDeFoco)
    }

    /** Android no da el audio (hay una llamada) y no avisa cuando se puede: sin estática, y se vuelve a pedir cada tanto. */
    private fun esperarElAudio() {
        SonidoSintonia.fondo(context, false)
        esperandoReintento = true
        handler.removeCallbacks(reintento)
        handler.postDelayed(reintento, ESPERA_FOCO_MS)
    }

    /** Olvida lo vencido de otras radios (bloqueos de subir calidad, transmisiones de prueba). */
    private fun purgarRecuerdos(actual: String?) {
        val ahora = SystemClock.elapsedRealtime()
        bloqueoSubir.entries.removeAll { (id, b) -> id != actual && b.first <= ahora }
        if (bloqueoSubir.size > 10) bloqueoSubir.keys.retainAll { it == actual }
        deParaPrueba.entries.removeAll { it.value <= ahora }
        if (deParaPrueba.size > 20) deParaPrueba.clear()
    }

    override fun onPlayerError(error: PlaybackException) {
        // Sin internet no es culpa de la radio: no se la marca caída
        if (hayRed()) Salud.marcar(context, emisoraId, anda = false)
        if (esNoEstaEnVivo(error) && (!noQuedarMuda() || intento >= ESPERAS_S.size)) {
            pararConAviso(AVISO_SIN_VIVO)
            actualizarSenal()
            return
        }
        if (noQuedarMuda()) {
            if (player.playWhenReady) empezarReconexion()
        } else {
            probarOtraTransmisionComoAntes()
        }
        actualizarSenal()
    }

    override fun onMetadata(metadata: Metadata) {
        if (Sonando.esSenalDePrueba(metadata)) {
            Repositorio.sonandoAhora.value = null
            senalDePrueba()
            return
        }
        val (habia, texto) = Sonando.desde(metadata, nombreRadio())
        if (habia && Repositorio.sonandoAhora.value != texto) Repositorio.sonandoAhora.value = texto
    }

    // ---------------------------------------------------------------------------------------------
    // Arranque y cortes

    private fun empezarConexion() {
        listo = false
        handler.removeCallbacks(chequeoArranque)
        handler.removeCallbacks(trabado)
        handler.removeCallbacks(subir)
        handler.postDelayed(chequeoArranque, ARRANQUE_LENTO_MS)
        handler.postDelayed(trabado, SIN_ARRANCAR_MS)
    }

    // ---------------------------------------------------------------------------------------------
    // Señal de prueba

    private fun cayoPorPrueba(url: String): Boolean {
        val hasta = deParaPrueba[url] ?: return false
        return hasta > SystemClock.elapsedRealtime()
    }

    private fun limpiarAvisoDePrueba() {
        val aviso = Repositorio.aviso.value
        if (aviso == AVISO_SIN_TRANSMISION || aviso == AVISO_SIN_VIVO) Repositorio.aviso.value = null
    }

    /** El error viene de que el canal de YouTube no está en vivo (ver FuenteYT). */
    private fun esNoEstaEnVivo(error: PlaybackException): Boolean {
        var c: Throwable? = error
        repeat(8) {
            if (c == null) return false
            if (c is NoEstaEnVivo) return true
            c = c?.cause
        }
        return false
    }

    /** No hay nada para escuchar: se corta (sin más reintentos) y el visor avisa. La pausa ya frena los relojes. */
    private fun pararConAviso(aviso: String) {
        player.pause()
        player.stop()
        Repositorio.aviso.value = aviso
    }

    /** La transmisión actual manda ruido de prueba: se da por caída y se pasa a otra o se para. */
    private fun senalDePrueba() {
        if (!player.playWhenReady) return
        urlActual()?.let { deParaPrueba[it] = SystemClock.elapsedRealtime() + PRUEBA_REINTENTO_MS }
        val otra = streamsDeEmisora().firstOrNull { !cayoPorPrueba(it.url) }
        if (otra != null) {
            cambiarA(otra)
            return
        }
        // No queda ninguna
        Salud.marcar(context, emisoraId, anda = false)
        pararConAviso(AVISO_SIN_TRANSMISION)
    }

    /** Tarda en arrancar: con calidad automática, a una de menos kbps. */
    private val chequeoArranque = Runnable {
        if (!listo && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING &&
            calidadAuto() && !Repositorio.reconectando.value
        ) {
            bajar()
        }
    }

    /** Lleva mucho trabada (o conectando): se da por caída. */
    private val trabado = Runnable {
        // En una llamada no se da por caída: al terminar se vuelve a contar (onPlaybackSuppressionReasonChanged)
        if (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING && !suprimido()) {
            if (!listo && hayRed()) Salud.marcar(context, emisoraId, anda = false)
            falla()
        }
    }

    private fun falla() {
        if (!player.playWhenReady || !noQuedarMuda()) return
        handler.removeCallbacks(chequeoArranque)
        handler.removeCallbacks(trabado)
        handler.removeCallbacks(subir)
        empezarReconexion()
    }

    // ---------------------------------------------------------------------------------------------
    // Calidad automática

    private fun calidadAuto() = prefs.getString(Prefs.CALIDAD, "AUTO") == "AUTO"
    private fun noQuedarMuda() = prefs.getBoolean(Prefs.NO_QUEDAR_MUDA, true)
    private fun kbps(s: Stream) = if (s.bitrate <= 0) 128 else s.bitrate
    private fun urlActual() = player.currentMediaItem?.localConfiguration?.uri?.toString()
    /** Lista HLS por la URL, o canal de YouTube (siempre HLS). */
    private fun esHls(url: String) = url.contains(".m3u8") || YouTube.canalDeUrl(url) != null

    /** Pasa a la transmisión inmediatamente peor de la misma radio. false si no hay. */
    private fun bajar(): Boolean {
        val lista = streamsDeEmisora()
        val actual = lista.firstOrNull { it.url == urlActual() }
        val kActual = actual?.let(::kbps) ?: Int.MAX_VALUE
        val destino = lista.filter { kbps(it) < kActual && !cayoPorPrueba(it.url) }.maxByOrNull(::kbps)
            ?: return false
        val ahora = SystemClock.elapsedRealtime()
        // Si recién se había subido y ya se traba, esa mejor no anda: no probarla por un rato
        if (subidaDesde != null && ahora - subidaEn < 120_000) bloquearSubir()
        subidaDesde = null
        bajadaEn = ahora
        cambiarA(destino)
        return true
    }

    private fun bloquearSubir() {
        val id = emisoraId ?: return
        val espera = bloqueoSubir[id]?.second?.let { minOf(it * 2, BLOQUEO_SUBIR_MAX_MS) } ?: BLOQUEO_SUBIR_MS
        bloqueoSubir[id] = (SystemClock.elapsedRealtime() + espera) to espera
    }

    private fun programarSubir() {
        handler.removeCallbacks(subir)
        if (calidadAuto()) handler.postDelayed(subir, ESTABLE_PARA_SUBIR_MS)
    }

    private fun reintentarSubir(enMs: Long) {
        handler.removeCallbacks(subir)
        handler.postDelayed(subir, enMs.coerceAtLeast(ESTABLE_PARA_SUBIR_MS))
    }

    /** Anduvo bien un rato: si la red da, probar la siguiente mejor. */
    private val subir = Runnable {
        if (!player.isPlaying || !calidadAuto() || sondeando) return@Runnable
        val id = emisoraId ?: return@Runnable
        val ahora = SystemClock.elapsedRealtime()
        // Todavía bloqueada: se vuelve a mirar cuando venza
        val libreEn = (bloqueoSubir[id]?.first ?: 0L) - ahora
        if (libreEn > 0) return@Runnable reintentarSubir(libreEn)
        val lista = streamsDeEmisora()
        val url = urlActual()
        val actual = lista.firstOrNull { it.url == url } ?: return@Runnable
        val tope = if (Red.esMedida(context)) TOPE_DATOS_KBPS else Int.MAX_VALUE
        val mejor = lista.filter { kbps(it) > kbps(actual) && kbps(it) <= tope && !cayoPorPrueba(it.url) }.minByOrNull(::kbps)
            // Ya es la mejor que se permite; con datos el tope es más bajo, y puede volver el Wi‑Fi
            ?: return@Runnable reintentarSubir(BLOQUEO_SUBIR_MS)
        sondeando = true
        medirRed(mejor) { daLaRed ->
            sondeando = false
            val sigue = player.isPlaying && emisoraId == id && urlActual() == url && calidadAuto()
            if (!sigue) return@medirRed
            if (!daLaRed) {
                bloquearSubir()
                reintentarSubir((bloqueoSubir[id]?.first ?: 0L) - SystemClock.elapsedRealtime())
                return@medirRed
            }
            // Fundido corto de salida y cambio; la nueva entra con el fundido de entrada del nivelador
            nivelador.fundirSalida(300)
            handler.postDelayed({
                if (player.isPlaying && emisoraId == id && urlActual() == url) {
                    subidaDesde = url
                    subidaEn = SystemClock.elapsedRealtime()
                    cambiarA(mejor)
                } else {
                    nivelador.fundirEntrada(400)
                }
            }, 450)
        }
    }

    /**
     * Baja unos segundos de la transmisión mejor (sin sonarla) para ver si la red da.
     * Con HLS no se puede medir así: se prueba directo.
     */
    private fun medirRed(s: Stream, fin: (Boolean) -> Unit) {
        // Con HLS (y los canales de YouTube, "yt://") no se puede medir así: se prueba directo
        if (s.hls || esHls(s.url)) {
            fin(true)
            return
        }
        Thread {
            val ok = runCatching {
                val c = URL(s.url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 4_000
                    c.readTimeout = 3_000
                    c.instanceFollowRedirects = true
                    c.setRequestProperty("User-Agent", Config.USER_AGENT)
                    val entrada = c.inputStream
                    val buf = ByteArray(8_192)
                    val inicio = SystemClock.elapsedRealtime()
                    var desde = -1L
                    var bytes = 0L
                    // El primer segundo no cuenta (muchos servidores mandan una ráfaga al conectar)
                    while (true) {
                        val t = SystemClock.elapsedRealtime() - inicio
                        if (t > 4_000) break
                        val n = entrada.read(buf)
                        if (n < 0) break
                        if (t >= 1_000) {
                            if (desde < 0) desde = SystemClock.elapsedRealtime()
                            bytes += n
                        }
                    }
                    val ms = if (desde < 0) 0L else SystemClock.elapsedRealtime() - desde
                    val necesita = kbps(s) * 1000 / 8 * 1.3 // bytes por segundo, con margen
                    ms > 1_500 && bytes * 1000.0 / ms >= necesita
                } finally {
                    c.disconnect()
                }
            }.getOrDefault(false)
            handler.post { if (!liberado) fin(ok) }
        }.apply { isDaemon = true }.start()
    }

    /** Cambia a otra transmisión de la misma radio, sin tocar playWhenReady. */
    private fun cambiarA(s: Stream) {
        val item = player.currentMediaItem ?: return
        val nuevo = item.buildUpon()
            .setUri(s.url)
            .setMimeType(if (s.hls || esHls(s.url)) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        urlPropia = s.url
        cortes.clear()
        listo = false // el cambio pasa por "cargando": no es un corte
        soltarFoco()
        player.setMediaItem(nuevo)
        player.prepare()
        if (Repositorio.actual.value?.id == item.mediaId) Repositorio.streamActual.value = s
        empezarConexion()
    }

    /** Las transmisiones de la radio que suena, en el orden de la calidad elegida. */
    private fun streamsDeEmisora(): List<Stream> {
        val item = player.currentMediaItem ?: return emptyList()
        val e = Repositorio.actual.value
        if (e != null && e.id == item.mediaId && e.streams.isNotEmpty()) {
            return Repositorio.ordenarStreams(e, Red.esMedida(context))
        }
        val urls = listOfNotNull(item.localConfiguration?.uri?.toString()) +
            (item.mediaMetadata.extras?.getStringArrayList(PlaybackService.EXTRA_ALTERNATIVAS) ?: emptyList())
        return urls.distinct().map { Stream(it, 0, "", esHls(it)) }
    }

    private fun nombreRadio(): String? =
        Repositorio.actual.value?.takeIf { it.id == emisoraId }?.nombre
            ?: player.currentMediaItem?.mediaMetadata?.artist?.toString()

    // ---------------------------------------------------------------------------------------------
    // No quedarse muda

    private fun empezarReconexion() {
        if (!Repositorio.reconectando.value) {
            Repositorio.reconectando.value = true
            // La rotación arranca por la misma transmisión (casi siempre es un corte de red)
            val lista = streamsDeEmisora()
            baseRotacion = lista.indexOfFirst { it.url == urlActual() }.coerceAtLeast(0)
        }
        // Corta la conexión colgada y suelta el foco de audio (con un error el player se lo queda, y al pedirlo acá
        // abajo creería que se lo sacó otra app y pondría pausa). playWhenReady queda como estaba
        player.stop()
        handler.removeCallbacks(chequeoArranque)
        handler.removeCallbacks(trabado)
        handler.removeCallbacks(reintento)
        // En una llamada, sin estática ni reintentos: se retoma cuando termina
        if (!suprimido()) {
            if (!tomarFoco()) return esperarElAudio()
            SonidoSintonia.fondo(context, true)
        }
        val espera = ESPERAS_S[minOf(intento, ESPERAS_S.lastIndex)]
        esperandoReintento = true
        handler.postDelayed(reintento, espera * 1_000L)
    }

    private val reintento = Runnable {
        esperandoReintento = false
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            terminarReconexion()
            return@Runnable
        }
        if (suprimido()) {
            // En una llamada no se reconecta: se retoma cuando termina
            esperandoReintento = true
            return@Runnable
        }
        if (!tengoFoco) {
            if (!tomarFoco()) return@Runnable esperarElAudio()
            SonidoSintonia.fondo(context, true)
        }
        if (!hayRed()) {
            intento++
            empezarReconexion()
            return@Runnable
        }
        val lista = streamsDeEmisora()
        if (lista.isEmpty()) {
            intento++
            soltarFoco()
            player.prepare()
            return@Runnable
        }
        val s = lista[(baseRotacion + intento) % lista.size]
        intento++
        // Canal de YouTube: algo falló, así que se vuelve a preguntar por el vivo (no la URL guardada)
        YouTube.canalDeUrl(s.url)?.let { YouTube.olvidarVivo(it) }
        cambiarA(s)
    }

    private fun terminarReconexion() {
        handler.removeCallbacks(reintento)
        esperandoReintento = false
        soltarFoco()
        if (Repositorio.reconectando.value) {
            Repositorio.reconectando.value = false
            SonidoSintonia.fondo(context, false)
        }
    }

    private fun hayRed() = Red.hayInternet(context)

    /** Como funcionaba antes de "no quedarse muda": alternativas y hasta 5 reintentos. */
    private fun probarOtraTransmisionComoAntes() {
        if (!player.playWhenReady) return // se pausó mientras fallaba
        val item = player.currentMediaItem ?: return
        val extras = item.mediaMetadata.extras
        val alternativas = extras?.getStringArrayList(PlaybackService.EXTRA_ALTERNATIVAS) ?: arrayListOf()
        if (alternativas.isNotEmpty()) {
            val siguiente = alternativas.removeAt(0)
            val nuevosExtras = Bundle(extras).apply {
                putStringArrayList(PlaybackService.EXTRA_ALTERNATIVAS, alternativas)
            }
            val nuevo = item.buildUpon()
                .setUri(siguiente)
                .setMimeType(if (esHls(siguiente)) MimeTypes.APPLICATION_M3U8 else null)
                .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(nuevosExtras).build())
                .build()
            urlPropia = siguiente
            player.setMediaItem(nuevo)
            player.prepare()
            player.play()
        } else if (reintentosViejos < 5) {
            reintentosViejos++
            handler.postDelayed({
                if (player.playWhenReady) {
                    player.prepare()
                    player.play()
                }
            }, 3_000L * reintentosViejos)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Señal

    private val tickSenal = object : Runnable {
        override fun run() {
            actualizarSenal()
            handler.postDelayed(this, 1_000)
        }
    }

    private fun actualizarSenal() {
        val ahora = SystemClock.elapsedRealtime()
        val v = when {
            !player.playWhenReady || player.mediaItemCount == 0 -> 0
            Repositorio.reconectando.value || player.playerError != null -> 0
            !hayRed() -> 0
            player.playbackState == Player.STATE_READY -> {
                var n = 4
                val c = cortes.count { ahora - it <= 60_000 }
                if (c == 1) n = 3 else if (c >= 2) n = 2
                val buf = player.totalBufferedDuration
                if (buf < 500) n = minOf(n, 2) else if (buf < 1_500) n = minOf(n, 3)
                if (ahora - bajadaEn < 60_000) n = minOf(n, 3)
                n
            }
            player.playbackState == Player.STATE_BUFFERING -> 1
            else -> 0
        }
        if (Repositorio.senal.value != v) Repositorio.senal.value = v
    }
}
