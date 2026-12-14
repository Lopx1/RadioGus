package uy.adrian.miradio.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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

/** De 20:00 a 07:00. */
private fun esHoraDeNoche(h: LocalTime): Boolean = h.hour >= 20 || h.hour < 7

/**
 * Pantalla prendida mientras la radio quiere sonar y modo noche (brillo bajo y capa oscura).
 * Va al final de la raíz de la pantalla: la capa no toma toques.
 */
@Composable
fun EfectosDeAuto(quiereSonar: Boolean) {
    val context = LocalContext.current
    val window = remember(context) { context.actividad()?.window }
    val prefs = remember { Prefs.of(context) }
    val pantallaPrendida by prefBooleana(prefs, Prefs.PANTALLA_PRENDIDA, false)
    val modoNoche by prefBooleana(prefs, Prefs.MODO_NOCHE, false)
    val hora by horaActual()

    // En la tele siempre: si no, el protector de pantalla del televisor tapa la radio (y la pantalla grande)
    val esTele = remember(context) { ControlRemoto.sinTactil(context) }
    val mantener = (pantallaPrendida || esTele) && quiereSonar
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
