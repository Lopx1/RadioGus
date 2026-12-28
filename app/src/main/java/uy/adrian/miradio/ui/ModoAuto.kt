package uy.adrian.miradio.ui

import android.app.Activity
import android.content.Context
import android.content.BroadcastReceiver
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import android.content.SharedPreferences
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import uy.adrian.miradio.data.Prefs
import java.time.LocalTime

/** Cosas pensadas para el auto: reloj, pantalla prendida y modo noche. */

private const val BRILLO_NOCHE = 0.15f
private const val OSCURO_NOCHE = 0.35f

private fun Context.actividad(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Hora del teléfono, que se vuelve a leer justo al empezar cada minuto (solo con la pantalla a la vista). */
@Composable
fun horaActual(): State<LocalTime> {
    val ciclo = LocalLifecycleOwner.current.lifecycle
    return produceState(LocalTime.now(), ciclo) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = LocalTime.now()
                val resto = 60_000L - (System.currentTimeMillis() % 60_000L)
                delay(resto + 50L)
            }
        }
    }
}

/** Un ajuste on/off que se vuelve a leer si cambia en otra pantalla. */
@Composable
private fun prefBooleana(prefs: SharedPreferences, clave: String, def: Boolean): State<Boolean> {
    val estado = remember(prefs, clave) { mutableStateOf(prefs.getBoolean(clave, def)) }
    DisposableEffect(prefs, clave) {
        val escucha = SharedPreferences.OnSharedPreferenceChangeListener { p, k ->
            if (k == clave) estado.value = p.getBoolean(clave, def)
        }
        estado.value = prefs.getBoolean(clave, def)
        prefs.registerOnSharedPreferenceChangeListener(escucha)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(escucha) }
    }
    return estado
}

/** Un ajuste de texto que se vuelve a leer si cambia en otra pantalla. */
@Composable
fun prefTexto(prefs: SharedPreferences, clave: String, def: String): State<String> {
    val estado = remember(prefs, clave) { mutableStateOf(prefs.getString(clave, def) ?: def) }
    DisposableEffect(prefs, clave) {
        val escucha = SharedPreferences.OnSharedPreferenceChangeListener { p, k ->
            if (k == clave) estado.value = p.getString(clave, def) ?: def
        }
        estado.value = prefs.getString(clave, def) ?: def
        prefs.registerOnSharedPreferenceChangeListener(escucha)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(escucha) }
    }
    return estado
}

/** Un ajuste con número que se vuelve a leer si cambia en otra pantalla. */
@Composable
fun prefEntera(prefs: SharedPreferences, clave: String, def: Int): State<Int> {
    val estado = remember(prefs, clave) { mutableStateOf(prefs.getInt(clave, def)) }
    DisposableEffect(prefs, clave) {
        val escucha = SharedPreferences.OnSharedPreferenceChangeListener { p, k ->
            if (k == clave) estado.value = p.getInt(clave, def)
        }
        estado.value = prefs.getInt(clave, def)
        prefs.registerOnSharedPreferenceChangeListener(escucha)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(escucha) }
    }
    return estado
}

/** Un ajuste on/off que se vuelve a leer si cambia en otra pantalla (versión pública de la de arriba). */
@Composable
fun prefSiNo(prefs: SharedPreferences, clave: String, def: Boolean): State<Boolean> = prefBooleana(prefs, clave, def)

/** true mientras el teléfono está enchufado y cargando (o ya cargado). Solo escucha mientras [activo]. */
@Composable
private fun cargando(activo: Boolean): State<Boolean> {
    val context = LocalContext.current.applicationContext
    val estado = remember { mutableStateOf(false) }
    DisposableEffect(context, activo) {
        if (!activo) {
            estado.value = false
            return@DisposableEffect onDispose {}
        }
        fun leer(i: Intent?) {
            val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val enchufado = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            estado.value = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL || enchufado
        }
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) = leer(i)
        }
        val filtro = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        // El broadcast de la batería es "pegajoso": devuelve el último estado al registrarse
        leer(ContextCompat.registerReceiver(context, receptor, filtro, ContextCompat.RECEIVER_NOT_EXPORTED))
        onDispose { runCatching { context.unregisterReceiver(receptor) } }
    }
    return estado
}

/** De 20:00 a 07:00. */
private fun esHoraDeNoche(h: LocalTime): Boolean = h.hour >= 20 || h.hour < 7

/**
 * Pantalla prendida mientras la radio quiere sonar y modo noche (brillo bajo y capa oscura).
 * Va al final de la raíz de la pantalla: la capa no toma toques.
 */
@Composable
fun EfectosDeAuto(quiereSonar: Boolean, pantallaGrandeALaVista: Boolean = false) {
    val context = LocalContext.current
    val window = remember(context) { context.actividad()?.window }
    val prefs = remember { Prefs.of(context) }
    val pantallaPrendida by prefBooleana(prefs, Prefs.PANTALLA_PRENDIDA, false)
    val modoNoche by prefBooleana(prefs, Prefs.MODO_NOCHE, false)
    val hora by horaActual()

    // En la tele, mientras suena o con la pantalla grande a la vista (las cámaras se miran también sin radio): si no,
    // el protector del televisor las tapa. Con la radio callada y sin pantalla grande, que salga el del televisor
    val esTele = remember(context) { ControlRemoto.sinTactil(context) }
    // En el teléfono, con la pantalla grande a la vista y enchufado (el auto), la pantalla no se apaga
    val cargandoAhora by cargando(pantallaGrandeALaVista && !esTele)
    val mantener = if (esTele) quiereSonar || pantallaGrandeALaVista
    else (pantallaPrendida && quiereSonar) || (pantallaGrandeALaVista && cargandoAhora)
    DisposableEffect(window, mantener) {
        if (mantener) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val oscurecer = modoNoche && esHoraDeNoche(hora)
    DisposableEffect(window, oscurecer) {
        if (oscurecer && window != null) {
            val p = window.attributes
            p.screenBrightness = BRILLO_NOCHE
            window.attributes = p
        }
        onDispose {
            window?.let {
                val p = it.attributes
                p.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                it.attributes = p
            }
        }
    }
    if (oscurecer) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = OSCURO_NOCHE)))
}
