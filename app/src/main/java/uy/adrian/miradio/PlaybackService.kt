package uy.adrian.miradio

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.core.content.ContextCompat
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import uy.adrian.miradio.audio.ArranqueSolo
import uy.adrian.miradio.audio.Ecualizador
import uy.adrian.miradio.audio.Flotante
import uy.adrian.miradio.audio.FuenteYT
import uy.adrian.miradio.audio.ModoVoz
import uy.adrian.miradio.audio.Nivelador
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.audio.ServicioUbicacion
import uy.adrian.miradio.audio.VolumenPorVelocidad
import uy.adrian.miradio.audio.Transmision
import uy.adrian.miradio.data.Consumo
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.VigiaVivos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * El "motor" de la radio. Sigue sonando con la pantalla apagada, muestra la notificación
 * y responde a los botones de los auriculares Bluetooth.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        const val EXTRA_ALTERNATIVAS = "alternativas"
        const val EXTRA_HLS = "hls"

        /** true mientras la radio está puesta a sonar (lo mira el arranque solo para no pisarla). */
        @Volatile var sonando = false
            private set
    }

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private var ecualizador: Ecualizador? = null
    private var modoVoz: ModoVoz? = null
    private var transmision: Transmision? = null
    private val nivelador = Nivelador()
    private val handler = Handler(Looper.getMainLooper())
    private var flotante: Flotante? = null
    private val scopeServicio = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var volumenPorVelocidad: VolumenPorVelocidad? = null
    /** El servicio de ubicación (GPS con la app en el fondo) tendría que estar andando y todavía no arrancó. */
    private var faltaUbicacion = false

    /** Cargador conectado: solo se registra con el servicio vivo (Android no lo avisa con la app cerrada). */
    private val receptorCargador = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.action == Intent.ACTION_POWER_CONNECTED) ArranqueSolo.arrancar(this@PlaybackService)
        }
    }

    /** Pausa larga = cortar la conexión. Así una pausa no sigue bajando datos. */
    private val cortarSiSigueEnPausa = Runnable {
        if (!player.playWhenReady && player.playbackState != Player.STATE_IDLE) player.stop()
    }

    private val apagar = Runnable {
        player.pause()
        player.stop()
        prefs.edit().putLong(Prefs.APAGAR_EN, 0L).apply()
    }

    /** Cuenta de datos del mes: cada 60 s, solo mientras suena (leer dos números, barato). */
    private val muestrearConsumo = object : Runnable {
        override fun run() {
            if (sonando) runCatching { Consumo.muestrear(this@PlaybackService) }
            handler.postDelayed(this, 60_000L)
        }
    }

    private val escuchaPrefs = SharedPreferences.OnSharedPreferenceChangeListener { _, clave ->
        when (clave) {
            Prefs.EQ_ACTIVO, Prefs.EQ_NIVELES, Prefs.BASS -> ecualizador?.aplicar()
            Prefs.APAGAR_EN -> programarApagado()
            Prefs.VOLUMEN_PAREJO -> nivelador.parejo = prefs.getBoolean(Prefs.VOLUMEN_PAREJO, true)
            Prefs.MODO_VOZ -> modoVoz?.aplicar()
            Prefs.FLOTANTE -> actualizarFlotante()
            Prefs.VOLUMEN_VELOCIDAD -> volumenPorVelocidad?.actualizar(sonando)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs.of(this)

        // Búfer chico: arranca rápido y no baja de más.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8_000, 20_000, 1_500, 3_000)
            .build()
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Config.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        nivelador.parejo = prefs.getBoolean(Prefs.VOLUMEN_PAREJO, true)
        // El nivelador de volumen va adentro de ExoPlayer, antes de los efectos de Android
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(nivelador))
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
        }

        player = ExoPlayer.Builder(this, renderers)
            // Los canales de YouTube ("yt://<canalId>") se traducen a la URL del vivo recién al cargar
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(FuenteYT.envolver(http)))
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // si se desconectan los auriculares, pausa
            .setWakeMode(C.WAKE_MODE_NETWORK)  // sigue con la pantalla apagada
            .build()

        val sesionAudio = Util.generateAudioSessionIdV21(this)
        player.setAudioSessionId(sesionAudio)
        ecualizador = Ecualizador(sesionAudio, prefs).also { it.aplicar() }
        modoVoz = ModoVoz(sesionAudio, prefs).also { it.aplicar() }

        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                sonando = playWhenReady && player.mediaItemCount > 0
                alCambiarSonando()
                handler.removeCallbacks(cortarSiSigueEnPausa)
                if (!playWhenReady) {
                    runCatching { Consumo.muestrear(this@PlaybackService) }
                    handler.postDelayed(cortarSiSigueEnPausa, Config.CORTAR_PAUSA_MS)
                } else if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    player.prepare()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                sonando = player.playWhenReady && player.mediaItemCount > 0
                alCambiarSonando()
            }
        })
        // Calidad automática, señal, lo que suena y reconexión
        transmision = Transmision(this, player, prefs, nivelador).also { it.arrancar() }

        val abrirApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(abrirApp)
            .setCallback(object : MediaSession.Callback {
                // La app manda la URL en requestMetadata; acá la volvemos a poner en el item.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> {
                    val listos = mediaItems.map { item ->
                        val uri = item.requestMetadata.mediaUri
                        if (item.localConfiguration == null && uri != null) {
                            val b = item.buildUpon().setUri(uri)
                            if (item.requestMetadata.extras?.getBoolean(EXTRA_HLS) == true) {
                                b.setMimeType(MimeTypes.APPLICATION_M3U8)
                            }
                            b.build()
                        } else item
                    }.toMutableList()
                    return Futures.immediateFuture(listos)
                }
            })
            .build()

        // Radio flotante sobre Waze/Maps: se muestra con la radio sonando y la app fuera de la vista
        flotante = Flotante(this, abrirApp)
        scopeServicio.launch { EstadoApp.aLaVista.collect { actualizarFlotante() } }

        // Volumen según la velocidad: con la app en el fondo el GPS necesita el servicio de ubicación
        volumenPorVelocidad = VolumenPorVelocidad(this, prefs).also { v ->
            v.alCambiarActiva = { activa ->
                if (activa) {
                    faltaUbicacion = !ServicioUbicacion.arrancar(this)
                } else {
                    faltaUbicacion = false
                    ServicioUbicacion.parar(this)
                }
            }
        }
        scopeServicio.launch {
            EstadoApp.aLaVista.collect { vista ->
                if (!vista) return@collect
                // Al volver a la app: el permiso pudo haberse dado recién, y si el servicio no pudo arrancar se reintenta
                volumenPorVelocidad?.actualizar(sonando)
                if (faltaUbicacion && volumenPorVelocidad?.activa == true) {
                    faltaUbicacion = !ServicioUbicacion.arrancar(this@PlaybackService)
                }
            }
        }
        // El permiso "Mostrar sobre otras apps" se puede dar con la app ya en el fondo: avisar al instante
        runCatching {
            getSystemService(android.app.AppOpsManager::class.java).startWatchingMode(
                android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, escuchaPermiso,
            )
        }

        prefs.registerOnSharedPreferenceChangeListener(escuchaPrefs)
        programarApagado()
        handler.postDelayed(muestrearConsumo, 60_000L)
        ContextCompat.registerReceiver(
            this, receptorCargador, IntentFilter(Intent.ACTION_POWER_CONNECTED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ArranqueSolo.ACCION) arrancarSola()
        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * Arranque solo (Bluetooth del auto o cargador): pone la última radio, pasa a primer plano
     * con la notificación antes de pedir el audio (Android 15 lo exige) y entra con fundido largo.
     */
    private fun arrancarSola() {
        val s = session
        if (player.playWhenReady && player.mediaItemCount > 0) {
            // Ya suena: igual hay que cumplir con el primer plano que pidió startForegroundService
            s?.let { runCatching { onUpdateNotification(it, true) } }
            return
        }
        Repositorio.iniciar(this)
        val ultima = Repositorio.actual.value ?: Prefs.leerUltima(prefs)
        val item = ultima?.let { Reproductor.armarItem(this, it) }
        if (item == null || s == null) {
            stopSelf()
            return
        }
        Nivelador.fundidoLargoPendiente = true
        player.setMediaItem(item)
        player.prepare()
        runCatching { onUpdateNotification(s, true) }
        player.play()
    }

    private val escuchaPermiso = android.app.AppOpsManager.OnOpChangedListener { _, _ ->
        handler.post { actualizarFlotante() }
    }

    /** Empezó o dejó de sonar: el vigía de canales en vivo corre solo mientras suena, y la flotante se recalcula. */
    private fun alCambiarSonando() {
        if (sonando) VigiaVivos.arrancar("servicio") else VigiaVivos.detener("servicio")
        actualizarFlotante()
        volumenPorVelocidad?.actualizar(sonando)
    }

    /** Muestra la flotante solo si suena, la app no está a la vista, está prendida en Ajustes y hay permiso. */
    private fun actualizarFlotante() {
        val debe = player.playWhenReady && player.mediaItemCount > 0 &&
            !EstadoApp.aLaVista.value &&
            prefs.getBoolean(Prefs.FLOTANTE, true) &&
            runCatching { Settings.canDrawOverlays(this) }.getOrDefault(false)
        flotante?.actualizar(debe)
    }

    private fun programarApagado() {
        handler.removeCallbacks(apagar)
        val en = prefs.getLong(Prefs.APAGAR_EN, 0L)
        if (en <= 0L) return
        val falta = en - System.currentTimeMillis()
        if (falta > 0) handler.postDelayed(apagar, falta) else apagar.run()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scopeServicio.cancel()
        runCatching { getSystemService(android.app.AppOpsManager::class.java).stopWatchingMode(escuchaPermiso) }
        flotante?.liberar()
        flotante = null
        volumenPorVelocidad?.liberar()
        volumenPorVelocidad = null
        VigiaVivos.detener("servicio")
        prefs.unregisterOnSharedPreferenceChangeListener(escuchaPrefs)
        runCatching { unregisterReceiver(receptorCargador) }
        transmision?.liberar()
        transmision = null
        sonando = false
        handler.removeCallbacksAndMessages(null)
        runCatching { Consumo.muestrear(this) }
        ecualizador?.liberar()
        modoVoz?.liberar()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
