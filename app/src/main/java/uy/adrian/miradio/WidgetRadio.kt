package uy.adrian.miradio

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Prefs

/**
 * Widget de la pantalla de inicio: qué radio está puesta y los botones anterior / play-pausa /
 * siguiente. Los botones le hablan directo al servicio de la radio (PlaybackService), así andan
 * con la app cerrada. El servicio llama a [actualizar] cada vez que cambia la radio o si suena.
 */
class WidgetRadio : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Recién puesto en la pantalla (o el sistema lo pide): la última radio guardada, en pausa
        // salvo que el servicio diga que está sonando.
        val ultima = runCatching { Prefs.leerUltima(Prefs.of(context)) }.getOrNull()
        dibujar(context, manager, ids, ultima, PlaybackService.sonando)
    }

    companion object {
        const val ACCION_PLAY_PAUSA = "uy.adrian.miradio.widget.PLAY_PAUSA"
        const val ACCION_SIGUIENTE = "uy.adrian.miradio.widget.SIGUIENTE"
        const val ACCION_ANTERIOR = "uy.adrian.miradio.widget.ANTERIOR"

        fun esAccion(accion: String?): Boolean =
            accion == ACCION_PLAY_PAUSA || accion == ACCION_SIGUIENTE || accion == ACCION_ANTERIOR

        /** Redibuja todos los widgets puestos con la radio y el estado (sonando o no). Barato si no hay ninguno. */
        fun actualizar(context: Context, emisora: Emisora?, sonando: Boolean) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, WidgetRadio::class.java))
                if (ids.isEmpty()) return
                dibujar(context, manager, ids, emisora, sonando)
            }
        }

        private fun dibujar(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            emisora: Emisora?,
            sonando: Boolean,
        ) {
            val v = RemoteViews(context.packageName, R.layout.widget_radio)
            if (emisora == null) {
                v.setTextViewText(R.id.widget_etiqueta, context.getString(R.string.app_name))
                v.setTextViewText(R.id.widget_nombre, "Tocá para elegir una radio")
            } else {
                v.setTextViewText(R.id.widget_etiqueta, emisora.etiqueta())
                v.setTextViewText(R.id.widget_nombre, emisora.nombre)
            }
            v.setImageViewResource(
                R.id.widget_play,
                if (sonando) R.drawable.widget_ic_pausa else R.drawable.widget_ic_play,
            )
            v.setContentDescription(R.id.widget_play, if (sonando) "Pausar" else "Prender")

            val abrir = PendingIntent.getActivity(
                context, 10, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(R.id.widget_textos, abrir)
            v.setOnClickPendingIntent(R.id.widget_anterior, alServicio(context, ACCION_ANTERIOR, 11))
            v.setOnClickPendingIntent(R.id.widget_play, alServicio(context, ACCION_PLAY_PAUSA, 12))
            v.setOnClickPendingIntent(R.id.widget_siguiente, alServicio(context, ACCION_SIGUIENTE, 13))
            manager.updateAppWidget(ids, v)
        }

        /**
         * Toque de un botón → servicio de la radio en primer plano. Tocar un widget le da permiso a la
         * app de arrancar el servicio aunque esté en el fondo (Android 12+).
         */
        private fun alServicio(context: Context, accion: String, codigo: Int): PendingIntent =
            PendingIntent.getForegroundService(
                context, codigo,
                Intent(context, PlaybackService::class.java).setAction(accion),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
