package uy.adrian.miradio.audio

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Cuánto baja de verdad el reproductor: promedio de una ventana de [VENTANA_MS] (bytes que terminaron de cargar,
 * en kbps). El servicio lo enlaza al ExoPlayer y la pantalla lee [kbps]. Se actualiza como mucho una vez por ventana.
 * Es null hasta tener la primera medición, y cada vez que se pausa o cambia lo que suena.
 */
@UnstableApi
object Medidor {
    const val VENTANA_MS = 5_000L

    private val _kbps = MutableStateFlow<Int?>(null)
    val kbps: StateFlow<Int?> = _kbps

    private val bytes = AtomicLong(0)
    private var desdeMs = 0L
    private var player: ExoPlayer? = null
    private val handler = Handler(Looper.getMainLooper())

    private val escuchaCarga = object : AnalyticsListener {
        override fun onLoadCompleted(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
        ) {
            bytes.addAndGet(loadEventInfo.bytesLoaded)
        }

        override fun onPlayWhenReadyChanged(eventTime: AnalyticsListener.EventTime, playWhenReady: Boolean, reason: Int) =
            reiniciar()

        override fun onMediaItemTransition(
            eventTime: AnalyticsListener.EventTime,
            mediaItem: androidx.media3.common.MediaItem?,
            reason: Int,
        ) = reiniciar()
    }

    private val reloj = object : Runnable {
        override fun run() {
            val p = player ?: return
            val ahora = SystemClock.elapsedRealtime()
            // Lo que Android cuenta como bajado por la app (lo que se gasta de verdad). Las cargas que informa
            // el reproductor daban hasta 5 veces más que la red real con el video de YouTube (tele, 2026-12-14),
            // así que quedan solo de respaldo por si el sistema no da el dato.
            val rx = rxApp()
            val cargado = if (rx >= 0 && rxBase >= 0) rx - rxBase else bytes.get()
            rxBase = rx
            bytes.set(0)
            val ms = ahora - desdeMs
            desdeMs = ahora
            val activo = p.playWhenReady && p.mediaItemCount > 0 &&
                p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED
            _kbps.value = if (activo && ms > 0) (cargado * 8L / ms).toInt() else null // bytes*8/ms = kbit/s
            handler.postDelayed(this, VENTANA_MS)
        }
    }

    /** Lo bajado por la app al empezar la ventana; -1 = el sistema no lo informa. */
    private var rxBase = -1L

    /** Bytes bajados por esta app desde que arrancó el teléfono, o -1 si el sistema no lo informa. */
    private fun rxApp(): Long =
        android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()).let { if (it == android.net.TrafficStats.UNSUPPORTED.toLong()) -1L else it }

    /** Empieza una ventana nueva y borra la medición vieja (se pausó o cambió de radio). */
    private fun reiniciar() {
        bytes.set(0)
        rxBase = rxApp()
        desdeMs = SystemClock.elapsedRealtime()
        handler.removeCallbacks(reloj)
        _kbps.value = null
        if (player != null) handler.postDelayed(reloj, VENTANA_MS)
    }

    fun enlazar(p: ExoPlayer) {
        soltar()
        player = p
        p.addAnalyticsListener(escuchaCarga)
        reiniciar()
    }

    fun soltar() {
        handler.removeCallbacks(reloj)
        player?.removeAnalyticsListener(escuchaCarga)
        player = null
        bytes.set(0)
        _kbps.value = null
    }
}

/** "128 kbps", o "1,2 Mbps" desde los 1000 kbps. */
fun textoKbps(kbps: Int): String =
    if (kbps >= 1000) "%.1f Mbps".format(java.util.Locale.forLanguageTag("es"), kbps / 1000f) else "$kbps kbps"
