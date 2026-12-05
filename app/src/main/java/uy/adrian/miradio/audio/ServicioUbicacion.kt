package uy.adrian.miradio.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import uy.adrian.miradio.EstadoApp
import uy.adrian.miradio.MainActivity

/**
 * Servicio en primer plano de tipo "ubicación": deja medir la velocidad con la app en el fondo
 * (por ejemplo con Waze adelante), que Android 14 no permite de otra manera. Solo lo usa
 * "Volumen según la velocidad"; lo arranca y lo para el servicio de la radio.
 */
class ServicioUbicacion : Service() {

    companion object {
        private const val CANAL = "velocidad"
        private const val ID_NOTIFICACION = 4207

        /**
         * Intenta arrancarlo. Devuelve false si no se pudo (Android puede negarlo desde el fondo).
         * En Android 14+ solo se intenta con la app a la vista: desde el fondo no le daría la ubicación.
         */
        fun arrancar(ctx: Context): Boolean {
            if (!Velocidad.tienePermiso(ctx)) return false
            if (Build.VERSION.SDK_INT >= 34 && !EstadoApp.aLaVista.value) return false
            return runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, ServicioUbicacion::class.java))
                true
            }.getOrDefault(false)
        }

        fun parar(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, ServicioUbicacion::class.java)) }
        }
    }

    private var usando = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ok = runCatching {
            val tipo = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            ServiceCompat.startForeground(this, ID_NOTIFICACION, armarNotificacion(), tipo)
        }.isSuccess
        if (!ok) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!usando) {
            usando = true
            Velocidad.usar(this, "fondo")
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (usando) Velocidad.soltar("fondo")
        usando = false
        super.onDestroy()
    }

    private fun armarNotificacion(): android.app.Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            val canal = NotificationChannel(CANAL, "Velocidad", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(canal)
        }
        val abrirApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CANAL)
            // El mismo ícono chico que la notificación de la radio
            .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
            .setContentTitle(getString(uy.adrian.miradio.R.string.app_name))
            .setContentText("Midiendo la velocidad para ajustar el volumen")
            .setContentIntent(abrirApp)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
