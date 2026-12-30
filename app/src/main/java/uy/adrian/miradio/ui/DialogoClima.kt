package uy.adrian.miradio.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import uy.adrian.miradio.data.Ciudad
import uy.adrian.miradio.data.Clima

/**
 * Elegir la ciudad del clima de la pantalla grande: se escribe el nombre, salen hasta 5 resultados y
 * se elige uno. "Usar la ubicación del teléfono" vuelve a Automática. Se maneja también con el
 * control remoto de la tele: el foco arranca en el campo, las flechas bajan a los resultados y OK elige.
 * [alElegir] recibe la ciudad elegida (o null si se volvió a Automática).
 */
@Composable
fun DialogoCiudadClima(onCerrar: () -> Unit, alElegir: (Ciudad?) -> Unit) {
    val context = LocalContext.current
    var texto by remember { mutableStateOf("") }
    var resultados by remember { mutableStateOf<List<Ciudad>>(emptyList()) }
    var buscando by remember { mutableStateOf(false) }
    var sinResultados by remember { mutableStateOf(false) }
    var sinRed by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }

    // Busca un ratito después de la última letra (no en cada una)
    LaunchedEffect(texto) {
        sinResultados = false
        sinRed = false
        if (texto.trim().length < 2) {
            resultados = emptyList()
            buscando = false
            return@LaunchedEffect
        }
        buscando = true
        delay(450)
        val r = Clima.buscarCiudades(texto)
        resultados = r.orEmpty()
        sinRed = r == null
        sinResultados = r?.isEmpty() == true
        buscando = false
    }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Ciudad del clima", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.focusRequester(foco).focusGroup()) {
                    CampoRetro(texto, { texto = it }, "Escribí el nombre de la ciudad", Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                when {
                    buscando -> Text("Buscando…", color = Retro.textoSuave, fontSize = 17.sp)
                    sinRed -> Text("No se pudo buscar. Revisá la conexión a internet.", color = Retro.textoSuave, fontSize = 17.sp)
                    sinResultados -> Text("No encontré esa ciudad. Revisá cómo está escrita o probá sin acentos.", color = Retro.textoSuave, fontSize = 17.sp)
                }
                resultados.take(5).forEach { c ->
                    OpcionRetro(c.etiqueta(), Modifier.fillMaxWidth().heightIn(min = 52.dp), conLuz = false) {
                        Clima.elegirCiudad(context, c)
                        alElegir(c)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Clima.elegirCiudad(context, null)
                alElegir(null)
            }, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Usar la ubicación del teléfono", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Retro.acento)
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) { Text("Cerrar", fontSize = 22.sp) }
        },
    )
}
