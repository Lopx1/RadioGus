package uy.adrian.miradio.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import uy.adrian.miradio.data.Prefs

/**
 * Lo nuevo de la versión: sale una sola vez, la primera vez que se abre la app después de instalarla.
 * Para la próxima: cambiar [ID] y los textos. Si una versión no trae nada para contar, no se toca y no sale.
 */
object Novedades {
    const val ID = "2026-12-camaras-7"

    val TEXTOS = listOf(
        "Salvapantallas Cámaras: ahora cambia cada minuto y medio, y alterna una de Antel y una sin cuenta.",
        "Nueva: Punta del Este, La Mano, con los colores corregidos.",
        "Seis más de la costa de Canelones, como Atlántida y Lagomar: aparecen cuando la Intendencia las prende.",
        "Los avisos de Antel se saltean solos apenas se puede.",
        "Si una cámara de Antel está caída, pasa sola a otra.",
        "Se pone en Ajustes, Diseño, Estilo. Las de Antel piden iniciar sesión una vez, con cuenta gratis.",
        "Gastan datos mientras se ven.",
    )

    /** Está en pantalla: al girar el teléfono se vuelve a crear todo, y tiene que seguir ahí hasta que la cierren. */
    private var abiertas = false

    /**
     * Si hay que mostrarlas. Quedan como vistas acá mismo, no al tocar "Entendido": si se sale de la app con el
     * cartel abierto, no vuelve a salir.
     */
    fun mostrar(p: SharedPreferences): Boolean {
        if (p.getString(Prefs.NOVEDADES_VISTAS, null) != ID) {
            p.edit().putString(Prefs.NOVEDADES_VISTAS, ID).apply()
            abiertas = true
        }
        return abiertas
    }

    fun cerrar() {
        abiertas = false
    }
}

@Composable
fun DialogoNovedades(onCerrar: () -> Unit) {
    // Con el control de la tele, "Entendido" ya viene marcado: se cierra con un OK
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
    AlertDialog(
        onDismissRequest = onCerrar,
        // Más ancho que un cartel común: en el teléfono acostado entra entero, sin deslizar
        modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 880.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Novedades de esta versión", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            // Horizontal en pantalla baja: que se pueda leer todo
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Novedades.TEXTOS.forEach { Text(it, fontSize = 18.sp, lineHeight = 24.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 56.dp).focoTv().focusRequester(foco)) {
                Text("Entendido", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Retro.acento)
            }
        },
    )
}
