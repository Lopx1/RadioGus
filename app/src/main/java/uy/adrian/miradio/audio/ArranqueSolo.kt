package uy.adrian.miradio.audio

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import uy.adrian.miradio.PlaybackService
import uy.adrian.miradio.data.Prefs

/**
 * Permisos que hay que pedir al prender "Arrancar sola" (para enterarse de que se conectó el
 * Bluetooth del auto). En Android 11 o menos no hace falta ninguno.
 */
fun permisosArranqueSolo(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
    else emptyArray()

/**
 * En Android 12 o más, para poder arrancar con la app cerrada hace falta que la app no tenga
 * "optimización de batería". Devuelve el Intent que abre la pregunta del sistema
 * ("¿Permitir que Mi Radio funcione siempre en segundo plano?"), o null si no hace falta
 * (Android 11 o menos, o ya está permitido). La UI lo abre con startActivity al prender la opción.
 */
@SuppressLint("BatteryLife")
fun pedidoBateriaArranqueSolo(context: Context): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    if (ArranqueSolo.sinOptimizacionBateria(context)) return null
    return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData(Uri.parse("package:${context.packageName}"))
}

/**
 * Arrancar sola: al conectar el Bluetooth de audio del auto (o el cargador, con la app abierta),
 * empieza a sonar la última radio, entrando despacito.
 */
object ArranqueSolo {
    /** Acción que entiende PlaybackService.onStartCommand. */
    const val ACCION = "uy.adrian.miradio.ARRANCAR_SOLA"

    private var ultimoIntento = Long.MIN_VALUE / 2

    fun sinOptimizacionBateria(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    private fun appEnPantalla(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    fun hayAudioBluetooth(context: Context): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }
    }

    /**
     * Pide al servicio que arranque la última radio, si corresponde. Devuelve false si no se pudo
     * (opción apagada, ya suena, no hay radio, o Android no deja arrancar desde segundo plano).
     */
    fun arrancar(context: Context): Boolean {
        val app = context.applicationContext
        val prefs = Prefs.of(app)
        if (!prefs.getBoolean(Prefs.ARRANQUE_SOLO, false)) return false
        if (PlaybackService.sonando) return false
        val ultima = Prefs.leerUltima(prefs)
        if (ultima == null || !ultima.tieneSenal) return false
        val ahora = SystemClock.elapsedRealtime()
        if (ahora - ultimoIntento < 20_000) return false // Bluetooth y cargador juntos: una sola vez
        // Android 12+: desde segundo plano solo se puede si la app no tiene optimización de batería
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !appEnPantalla() && !sinOptimizacionBateria(app)) {
            return false
        }
        ultimoIntento = ahora
        return runCatching {
            ContextCompat.startForegroundService(
                app, PlaybackService.intentArrancarSola(app, PlaybackService.MOTIVO_ARRANQUE_SOLO),
            )
        }.isSuccess
    }
}

/**
 * Se entera de que se conectó un aparato Bluetooth. Estos avisos (A2DP y ACL) están entre los que
 * Android deja recibir con la app cerrada. Espera a que el audio Bluetooth esté listo (hasta 8 s)
 * para no arrancar por el parlante del teléfono.
 */
class ReceptorArranqueSolo : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs.of(context)
        if (!prefs.getBoolean(Prefs.ARRANQUE_SOLO, false)) return
        when (intent.action) {
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                if (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) != BluetoothProfile.STATE_CONNECTED) return
            }
            // Se conectó cualquier cosa por Bluetooth: un reloj o un teclado no prenden la radio
            BluetoothDevice.ACTION_ACL_CONNECTED -> if (!esDeAudio(intent)) return
            else -> return
        }
        val pendiente = goAsync()
        val handler = Handler(Looper.getMainLooper())
        val inicio = SystemClock.elapsedRealtime()
        val mirar = object : Runnable {
            override fun run() {
                val listo = ArranqueSolo.hayAudioBluetooth(context)
                if (listo) {
                    // Un respiro para que el auto termine de tomar el audio
                    handler.postDelayed({
                        runCatching { ArranqueSolo.arrancar(context) }
                        pendiente.finish()
                    }, 1_000)
                } else if (SystemClock.elapsedRealtime() - inicio < 8_000) {
                    handler.postDelayed(this, 500)
                } else {
                    pendiente.finish()
                }
            }
        }
        handler.post(mirar)
    }

    /** true también si no se puede saber qué es (falta el permiso): ahí decide que haya audio Bluetooth. */
    @SuppressLint("MissingPermission")
    private fun esDeAudio(intent: Intent): Boolean = runCatching {
        val aparato = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        when (aparato?.bluetoothClass?.majorDeviceClass) {
            null, BluetoothClass.Device.Major.AUDIO_VIDEO, BluetoothClass.Device.Major.UNCATEGORIZED -> true
            else -> false
        }
    }.getOrDefault(true)
}
