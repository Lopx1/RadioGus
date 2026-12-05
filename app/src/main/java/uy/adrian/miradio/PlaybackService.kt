package uy.adrian.miradio

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import uy.adrian.miradio.audio.Ecualizador
import uy.adrian.miradio.audio.VigiaVolumen
import uy.adrian.miradio.data.Prefs

/**
 * El "motor" de la radio. Sigue sonando con la pantalla apagada, muestra la notificación
 * y responde a los botones de los auriculares Bluetooth.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        const val EXTRA_ALTERNATIVAS = "alternativas"
        const val EXTRA_HLS = "hls"
    }

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private var ecualizador: Ecualizador? = null
    private var vigiaVolumen: VigiaVolumen? = null
    private val handler = Handler(Looper.getMainLooper())
    private var reintentos = 0

    /** Pausa larga = cortar la conexión. Así una pausa no sigue bajando datos. */
    private val cortarSiSigueEnPausa = Runnable {
        if (!player.playWhenReady && player.playbackState != Player.STATE_IDLE) player.stop()
    }

    private val apagar = Runnable {
        player.pause()
        player.stop()
        prefs.edit().putLong(Prefs.APAGAR_EN, 0L).apply()
    }

    private val escuchaPrefs = SharedPreferences.OnSharedPreferenceChangeListener { _, clave ->
        when (clave) {
            Prefs.EQ_ACTIVO, Prefs.EQ_NIVELES, Prefs.BASS -> ecualizador?.aplicar()
            Prefs.APAGAR_EN -> programarApagado()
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

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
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

        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                handler.removeCallbacks(cortarSiSigueEnPausa)
                if (!playWhenReady) {
                    handler.postDelayed(cortarSiSigueEnPausa, Config.CORTAR_PAUSA_MS)
                } else if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    player.prepare()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) reintentos = 0
            }

            override fun onPlayerError(error: PlaybackException) = probarOtraTransmision()
        })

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

        prefs.registerOnSharedPreferenceChangeListener(escuchaPrefs)
        programarApagado()
        // Volumen bajado a 0 mientras suena = pausa
        vigiaVolumen = VigiaVolumen(this, player).also { it.arrancar() }
    }

    /** Si una transmisión falla, prueba la siguiente de la misma radio; si no hay, reintenta. */
    private fun probarOtraTransmision() {
        val item = player.currentMediaItem ?: return
        val extras = item.mediaMetadata.extras
        val alternativas = extras?.getStringArrayList(EXTRA_ALTERNATIVAS) ?: arrayListOf()
        if (alternativas.isNotEmpty()) {
            val siguiente = alternativas.removeAt(0)
            val nuevosExtras = Bundle(extras).apply { putStringArrayList(EXTRA_ALTERNATIVAS, alternativas) }
            val nuevo = item.buildUpon()
                .setUri(siguiente)
                .setMimeType(if (siguiente.contains(".m3u8")) MimeTypes.APPLICATION_M3U8 else null)
                .setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(nuevosExtras).build())
                .build()
            player.setMediaItem(nuevo)
            player.prepare()
            player.play()
        } else if (reintentos < 5) {
            reintentos++
            handler.postDelayed({
                if (player.playWhenReady) {
                    player.prepare()
                    player.play()
                }
            }, 3_000L * reintentos)
        }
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
        prefs.unregisterOnSharedPreferenceChangeListener(escuchaPrefs)
        vigiaVolumen?.parar()
        vigiaVolumen = null
        handler.removeCallbacksAndMessages(null)
        ecualizador?.liberar()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
