package uy.adrian.miradio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.core.content.ContextCompat
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionResult
import java.util.UUID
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
import uy.adrian.miradio.data.Banda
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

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

        /** true desde que el apagado automático corta la radio hasta que vuelve a sonar. */
        @Volatile var apagadaPorReloj = false

        /** Por qué se pide arrancar sola: el arranque solo (Bluetooth/cargador) o el asistente. */
        const val MOTIVO_ARRANQUE_SOLO = "arranque_solo"
        const val MOTIVO_ASISTENTE = "asistente"
        private const val EXTRA_MOTIVO = "motivo"
        private const val EXTRA_CLAVE = "clave"

        /**
         * Clave que solo conoce este proceso: el servicio está exportado (lo exige Media3), así que
         * otra app podría mandarle la acción de arrancar; sin esta clave no suena.
         */
        private val CLAVE = UUID.randomUUID().toString()

        /** Intent para startForegroundService que pone a sonar la última radio (solo desde la propia app). */
        fun intentArrancarSola(context: Context, motivo: String): Intent =
            Intent(context, PlaybackService::class.java)
                .setAction(ArranqueSolo.ACCION)
                .putExtra(EXTRA_MOTIVO, motivo)
                .putExtra(EXTRA_CLAVE, CLAVE)

        /** El arranque solo espera la notificación de Media3 como mucho esto; después la suelta. */
        private const val ARRANQUE_PENDIENTE_MAX_MS = 30_000L
        /** Tope del WakeLock propio durante una reconexión (si dura más, se suelta solo). */
        private const val WAKELOCK_RECONEXION_MS = 10 * 60_000L
        private const val UID_BLUETOOTH = 1002 // Process.BLUETOOTH_UID (no es API pública en minSdk 26)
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
    private lateinit var abrirApp: PendingIntent
    /**
     * Arranque solo en curso: el servicio ya está en primer plano con la notificación propia y
     * Media3 todavía no mostró la suya (su controlador interno se conecta un rato después).
     */
    private var arranquePendiente = false
    private val soltarArranquePendiente = Runnable { arranquePendiente = false }
    /** Mantiene la CPU despierta entre reintentos de reconexión (ExoPlayer suelta el suyo en IDLE). */
    private var wakeLockReconexion: PowerManager.WakeLock? = null
    private var reconectandoAntes = false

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
        apagadaPorReloj = true
        Reproductor.apagar(player)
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
        uy.adrian.miradio.data.Consumo.vigilarRed(this)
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
        uy.adrian.miradio.audio.Medidor.enlazar(player)
        // Barras de la pantalla grande: les avisa qué ms está saliendo por el parlante, contados desde
        // el último arranque del audio (el mismo cero que usa el Nivelador para sus cuadros). Se usa la
        // posición dentro del período (no la de la ventana): en un vivo HLS (canales de YouTube) la
        // ventana se corre y currentPosition casi no avanza; la del período sí es continua.
        val ventana = androidx.media3.common.Timeline.Window()
        val reloj = object : Runnable {
            var epocaVista = 0
            var baseMs = 0L

            fun posicionPeriodo(): Long {
                var pos = player.currentPosition
                val t = player.currentTimeline
                if (!t.isEmpty && player.currentMediaItemIndex < t.windowCount) {
                    val extra = t.getWindow(player.currentMediaItemIndex, ventana).positionInFirstPeriodMs
                    if (extra != C.TIME_UNSET) pos += extra
                }
                return pos
            }

            override fun run() {
                val esp = uy.adrian.miradio.audio.Espectro
                val ahora = android.os.SystemClock.uptimeMillis()
                if (esp.epoca != epocaVista) {
                    // El audio arrancó de nuevo (radio nueva, salto, cambio de calidad): ahí empieza la cuenta.
                    // Si ya estaba sonando, se descuenta lo que pasó desde el arranque hasta este chequeo.
                    epocaVista = esp.epoca
                    val desde = if (player.isPlaying) (ahora - esp.epocaEn).coerceIn(0L, 200L) else 0L
                    baseMs = posicionPeriodo() - desde
                }
                if (esp.mirando && player.isPlaying) {
                    esp.sonandoMs = (posicionPeriodo() - baseMs).coerceAtLeast(0L)
                    esp.sonandoEn = ahora
                } else {
                    esp.sonandoMs = -1L
                }
                handler.postDelayed(this, 100)
            }
        }
        handler.post(reloj)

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
                if (playWhenReady) ponerEnHoraElApagado()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                sonando = player.playWhenReady && player.mediaItemCount > 0
                alCambiarSonando()
            }
        })
        // Calidad automática, señal, lo que suena y reconexión
        transmision = Transmision(this, player, prefs, nivelador).also { it.arrancar() }

        abrirApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val sesion = MediaSession.Builder(this, player)
            .setSessionActivity(abrirApp)
            .setCallback(object : MediaSession.Callback {
                /**
                 * La propia app, la notificación, el sistema, el Bluetooth y Android Auto manejan
                 * todo. Cualquier otra app solo los botones (play/pausa, siguiente, anterior, parar):
                 * no puede poner una URL a sonar.
                 */
                override fun onConnect(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    if (esDeConfianza(mediaSession, controller)) {
                        return MediaSession.ConnectionResult.AcceptedResultBuilder(mediaSession).build()
                    }
                    val soloBotones = Player.Commands.Builder().addAll(
                        Player.COMMAND_PLAY_PAUSE,
                        Player.COMMAND_PREPARE,
                        Player.COMMAND_STOP,
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                        Player.COMMAND_GET_TIMELINE,
                        Player.COMMAND_GET_METADATA,
                        Player.COMMAND_GET_AUDIO_ATTRIBUTES,
                        Player.COMMAND_GET_VOLUME,
                        Player.COMMAND_GET_DEVICE_VOLUME,
                        Player.COMMAND_RELEASE,
                    ).build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(mediaSession)
                        .setAvailablePlayerCommands(soloBotones)
                        .setAvailableSessionCommands(SessionCommands.EMPTY)
                        .build()
                }

                /** La tecla STOP del auto, del Bluetooth o de la notificación apaga del todo (ver [Reproductor.apagar]). */
                override fun onPlayerCommandRequest(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    playerCommand: Int,
                ): Int {
                    if (playerCommand == Player.COMMAND_STOP) session.player.pause()
                    return SessionResult.RESULT_SUCCESS
                }

                // La app manda la URL en requestMetadata; acá la volvemos a poner en el item.
                // De otras apps (aunque sean de confianza) no se acepta ninguna URL: solo radios
                // conocidas por su id.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> {
                    if (controller.uid != Process.myUid()) {
                        return Futures.immediateFuture(radiosConocidas(mediaItems))
                    }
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
        session = sesion
        // Se agrega ya: así Media3 conecta su controlador de la notificación sin esperar a que se
        // conecte alguien (el arranque solo llega con el proceso muerto y nadie conectado)
        addSession(sesion)
        // Reconexión: primer plano y CPU despierta mientras dura (entre reintentos el player queda IDLE)
        scopeServicio.launch {
            Repositorio.reconectando.collect { r -> alCambiarReconectando(r) }
        }

        // Radio flotante sobre Waze/Maps: se muestra con la radio sonando y la app fuera de la vista
        flotante = Flotante(this, abrirApp)
        // Widget de la pantalla de inicio: se redibuja cuando cambia la radio
        scopeServicio.launch {
            Repositorio.actual.collect { e -> e?.let { WidgetRadio.actualizar(this@PlaybackService, it, sonando) } }
        }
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
        if (intent?.action == ArranqueSolo.ACCION) arrancarSola(intent)
        if (WidgetRadio.esAccion(intent?.action)) botonWidget(intent!!.action!!)
        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * Botón del widget (anterior, play/pausa, siguiente). Llega por startForegroundService como el
     * arranque solo, así que primero se pasa a primer plano; después actúa igual que en la app.
     * Los botones no pueden poner una URL cualquiera, así que no hace falta la clave.
     */
    private fun botonWidget(accion: String) {
        asegurarPrimerPlano()
        val s = session
        if (s == null) {
            terminarArranqueSinSonar()
            return
        }
        Repositorio.iniciar(this)
        if (accion == WidgetRadio.ACCION_PLAY_PAUSA) {
            if (player.playWhenReady && player.mediaItemCount > 0) {
                Reproductor.playPausa(this, player) // pausa
                terminarArranqueSinSonar()
                return
            }
            if (Repositorio.actual.value == null) {
                terminarArranqueSinSonar()
                return
            }
            empezarDesdeWidget(s) { Reproductor.playPausa(this, player) }
            return
        }
        val paso = if (accion == WidgetRadio.ACCION_SIGUIENTE) 1 else -1
        scopeServicio.launch {
            // Con la app recién abierta la lista se carga sola en unos segundos: se espera un poco
            if (Repositorio.deBanda(Repositorio.banda.value).none { it.tieneSenal }) {
                withTimeoutOrNull(8_000L) {
                    Repositorio.emisoras.first { lista ->
                        Repositorio.deBanda(Repositorio.banda.value, lista).any { it.tieneSenal }
                    }
                }
            }
            // Con la app cerrada nadie miró qué canales de YouTube están en vivo
            if (Repositorio.banda.value == Banda.YT && VigiaVivos.enVivo.value.isEmpty()) {
                withTimeoutOrNull(8_000L) { VigiaVivos.revisar() }
            }
            empezarDesdeWidget(s) { Reproductor.saltar(this@PlaybackService, player, paso) }
        }
    }

    /** El primer plano se sostiene hasta que Media3 muestre su notificación (con un tope). */
    private fun esperarNotificacion() {
        arranquePendiente = true
        handler.removeCallbacks(soltarArranquePendiente)
        handler.postDelayed(soltarArranquePendiente, ARRANQUE_PENDIENTE_MAX_MS)
    }

    /** Pone a sonar desde el widget sosteniendo el primer plano hasta que Media3 muestre su notificación. */
    private inline fun empezarDesdeWidget(s: MediaSession, accion: () -> Unit) {
        esperarNotificacion()
        accion()
        if (player.playWhenReady) runCatching { onUpdateNotification(s, true) }
        else terminarArranqueSinSonar()
    }

    /**
     * Arranque solo (Bluetooth del auto o cargador) o pedido del asistente: pone la última radio y
     * entra con fundido largo. Llega por startForegroundService, así que lo primero, siempre, es
     * pasar a primer plano (aunque después no suene): si no, Android cierra la app. Media3 no lo
     * hace todavía porque su controlador de la notificación se conecta un rato después.
     */
    private fun arrancarSola(intent: Intent) {
        asegurarPrimerPlano()
        val s = session
        if (player.playWhenReady && player.mediaItemCount > 0) {
            // Ya suena: que Media3 vuelva a poner su notificación en lugar de la mínima
            s?.let { runCatching { super.onUpdateNotification(it, true) } }
            return
        }
        val motivo = intent.getStringExtra(EXTRA_MOTIVO)
        val autorizado = intent.getStringExtra(EXTRA_CLAVE) == CLAVE && when (motivo) {
            MOTIVO_ASISTENTE -> true
            MOTIVO_ARRANQUE_SOLO -> prefs.getBoolean(Prefs.ARRANQUE_SOLO, false)
            else -> false
        }
        if (!autorizado || s == null) {
            terminarArranqueSinSonar()
            return
        }
        Repositorio.iniciar(this)
        val ultima = Repositorio.actual.value ?: Prefs.leerUltima(prefs)
        val item = ultima?.let { Reproductor.armarItem(this, it) }
        if (item == null) {
            terminarArranqueSinSonar()
            return
        }
        esperarNotificacion()
        Nivelador.fundidoLargoPendiente = true
        player.setMediaItem(item)
        player.prepare()
        player.play()
        runCatching { onUpdateNotification(s, true) }
    }

    /** El arranque no va a sonar: se suelta el primer plano recién tomado y, si no suena nada, se para. */
    private fun terminarArranqueSinSonar() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        // Si había una radio en pausa con su notificación, Media3 la vuelve a poner
        session?.let { runCatching { super.onUpdateNotification(it, false) } }
        if (!player.playWhenReady) stopSelf()
    }

    /**
     * Pasa a primer plano con una notificación mínima en el canal y con el id de la de Media3:
     * cuando Media3 muestre la suya, la reemplaza sin que se note.
     */
    private fun asegurarPrimerPlano() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm != null && nm.getNotificationChannel(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID,
                        getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID),
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
            val notificacion = NotificationCompat.Builder(this, DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID)
                .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
                .setContentTitle(getString(R.string.app_name))
                .setContentText("Prendiendo la radio…")
                .setContentIntent(abrirApp)
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .build()
            val tipo = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            ServiceCompat.startForeground(this, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, notificacion, tipo)
        }
    }

    /** true si el servicio está en primer plano (antes de Android 10 no se puede saber: se asume que sí). */
    private fun enPrimerPlano(): Boolean =
        Build.VERSION.SDK_INT < 29 || foregroundServiceType != 0 // 0 = no está en primer plano

    /** Mientras arranca solo o se reconecta queriendo sonar, el servicio no puede salir del primer plano. */
    private fun sostenerPrimerPlano(): Boolean =
        player.playWhenReady && player.mediaItemCount > 0 &&
            (arranquePendiente || Repositorio.reconectando.value)

    /** El controlador interno de Media3 (el que arma la notificación) ya está conectado. */
    private fun notificacionLista(s: MediaSession): Boolean =
        runCatching { s.connectedControllers.any { s.isMediaNotificationController(it) } }.getOrDefault(false)

    /**
     * Media3 saca la notificación (y el primer plano) si el player queda IDLE o si su controlador
     * todavía no se conectó. Durante el arranque solo y entre reintentos de reconexión eso haría que
     * Android no deje volver a sonar desde el fondo (Android 12+), así que en esos momentos se
     * deja la notificación que está.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (!sostenerPrimerPlano()) {
            super.onUpdateNotification(session, startInForegroundRequired)
            return
        }
        if (Repositorio.reconectando.value || !notificacionLista(session)) return
        // Media3 ya puede mostrar la suya (suena o está conectando): desde acá la maneja Media3
        arranquePendiente = false
        handler.removeCallbacks(soltarArranquePendiente)
        super.onUpdateNotification(session, true)
        if (!enPrimerPlano()) asegurarPrimerPlano()
    }

    private fun alCambiarReconectando(reconectando: Boolean) {
        if (reconectando == reconectandoAntes) return // el primer valor (false) no es un cambio
        reconectandoAntes = reconectando
        if (reconectando) {
            if (player.playWhenReady && !enPrimerPlano()) asegurarPrimerPlano()
            tomarWakeLock()
        } else {
            soltarWakeLock()
            // Terminó (volvió a sonar, o se pausó): que la notificación muestre el estado real
            session?.let { runCatching { onUpdateNotification(it, false) } }
        }
    }

    private fun tomarWakeLock() {
        runCatching {
            val wl = wakeLockReconexion ?: getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MiRadio:reconexion")
                ?.also { it.setReferenceCounted(false); wakeLockReconexion = it }
            wl?.acquire(WAKELOCK_RECONEXION_MS)
        }
    }

    private fun soltarWakeLock() {
        runCatching { wakeLockReconexion?.takeIf { it.isHeld }?.release() }
    }

    /** Controllers que pueden hacer de todo: la app, la notificación, el sistema, el Bluetooth y Android Auto. */
    private fun esDeConfianza(s: MediaSession, c: MediaSession.ControllerInfo): Boolean =
        // Por uid y no por nombre: el nombre del paquete lo dice la otra app y podría mentir
        c.uid == Process.myUid() ||
            s.isMediaNotificationController(c) ||
            s.isAutomotiveController(c) ||
            s.isAutoCompanionController(c) ||
            c.uid == Process.SYSTEM_UID ||
            c.uid == UID_BLUETOOTH ||
            c.isTrusted

    /** Pedidos de otras apps: solo radios que ya están guardadas (por id), con su URL propia. */
    private fun radiosConocidas(pedidos: List<MediaItem>): MutableList<MediaItem> {
        val conocidas = listOfNotNull(Repositorio.actual.value) +
            Repositorio.favoritos.value + Repositorio.historial.value
        return pedidos.mapNotNull { pedido ->
            val e = conocidas.firstOrNull { it.id == pedido.mediaId } ?: return@mapNotNull null
            Reproductor.armarItem(this, e)
        }.toMutableList()
    }

    private val escuchaPermiso = android.app.AppOpsManager.OnOpChangedListener { _, _ ->
        handler.post { actualizarFlotante() }
    }

    /** Empezó o dejó de sonar: el vigía de canales en vivo corre solo mientras suena, y la flotante se recalcula. */
    private fun alCambiarSonando() {
        WidgetRadio.actualizar(this, Repositorio.actual.value ?: Prefs.leerUltima(prefs), sonando)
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

    /**
     * El reloj del apagado no corre con el teléfono dormido (en pausa y a oscuras). Si la hora pasó mientras estaba en
     * pausa, ya cumplió: no tiene que apagar la radio que se acaba de prender.
     */
    private fun ponerEnHoraElApagado() {
        if (prefs.getLong(Prefs.APAGAR_EN, 0L) in 1..System.currentTimeMillis()) {
            prefs.edit().putLong(Prefs.APAGAR_EN, 0L).apply()
        }
        programarApagado()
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
        uy.adrian.miradio.audio.Medidor.soltar()
        soltarWakeLock()
        arranquePendiente = false
        sonando = false
        WidgetRadio.actualizar(this, Repositorio.actual.value ?: Prefs.leerUltima(prefs), false)
        handler.removeCallbacksAndMessages(null)
        runCatching { Consumo.muestrear(this) }
        ecualizador?.liberar()
        modoVoz?.liberar()
        session?.run {
            player.release()
            release()
        }
        session = null
        uy.adrian.miradio.data.Consumo.dejarDeVigilarRed(this)
        super.onDestroy()
    }
}
