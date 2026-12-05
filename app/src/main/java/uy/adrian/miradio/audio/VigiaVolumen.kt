package uy.adrian.miradio.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import kotlin.math.abs

/**
 * Mira el volumen de música del teléfono.
 * Si baja hasta 0 mientras la radio suena, la pausa (así no sigue gastando datos en silencio).
 * Si la radio arranca con el volumen ya en 0, no hace nada; y al volver a subirlo queda en pausa.
 * Si el 0 viene de que se conectó o desconectó un aparato (Bluetooth del auto, auriculares),
 * no pausa: eso no lo hizo la persona.
 */
class VigiaVolumen(private val context: Context, private val player: Player) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var ultimo = -1
    private var andando = false

    /** Cuándo cambió por última vez la lista de aparatos de audio (reloj desde el arranque). */
    private var cambioAparato = Long.MIN_VALUE / 2

    private val receptor = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = revisar()
    }

    private val observador = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = revisar()
    }

    private val aparatos = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(agregados: Array<out AudioDeviceInfo>?) = marcarCambio()
        override fun onAudioDevicesRemoved(quitados: Array<out AudioDeviceInfo>?) = marcarCambio()
    }

    /** Lo que se fija si hay que pausar, un ratito después de ver el 0. */
    private val decidir = Runnable {
        if (!andando) return@Runnable
        val ahora = SystemClock.elapsedRealtime()
        if (volumen() == 0 && player.playWhenReady && !cercaDeCambioDeAparato(ahora)) player.pause()
    }
    private var cuandoLlegoA0 = 0L

    fun arrancar() {
        if (andando || audio == null) return
        andando = true
        ultimo = volumen()
        ContextCompat.registerReceiver(
            context, receptor, IntentFilter(ACCION_VOLUMEN), ContextCompat.RECEIVER_EXPORTED,
        )
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observador)
        // Al registrarse avisa los aparatos que ya están: eso cuenta como "cambio" solo al arrancar
        audio.registerAudioDeviceCallback(aparatos, handler)
    }

    fun parar() {
        if (!andando) return
        andando = false
        handler.removeCallbacks(decidir)
        runCatching { context.unregisterReceiver(receptor) }
        context.contentResolver.unregisterContentObserver(observador)
        runCatching { audio?.unregisterAudioDeviceCallback(aparatos) }
    }

    private fun volumen(): Int = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0

    private fun marcarCambio() {
        cambioAparato = SystemClock.elapsedRealtime()
    }

    /** El aviso del aparato puede llegar un poco antes o un poco después que el del volumen. */
    private fun cercaDeCambioDeAparato(ahora: Long): Boolean =
        abs(cuandoLlegoA0 - cambioAparato) < VENTANA_APARATO_MS || ahora - cambioAparato < VENTANA_APARATO_MS

    private fun revisar() {
        // Los avisos llegan por el hilo principal, igual que lo que usa el reproductor
        handler.post {
            if (!andando) return@post
            val nuevo = volumen()
            if (ultimo > 0 && nuevo == 0 && player.playWhenReady) {
                cuandoLlegoA0 = SystemClock.elapsedRealtime()
                // Espera un momento por si justo cambió el aparato de salida
                handler.removeCallbacks(decidir)
                handler.postDelayed(decidir, ESPERA_MS)
            }
            ultimo = nuevo
        }
    }

    private companion object {
        const val ACCION_VOLUMEN = "android.media.VOLUME_CHANGED_ACTION"
        /** Bajadas a 0 dentro de este tiempo de un cambio de aparato no pausan. */
        const val VENTANA_APARATO_MS = 3_000L
        /** Cuánto se espera para decidir (por si el aviso del aparato llega después). */
        const val ESPERA_MS = 700L
    }
}
