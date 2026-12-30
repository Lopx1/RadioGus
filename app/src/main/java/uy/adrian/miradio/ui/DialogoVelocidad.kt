package uy.adrian.miradio.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.audio.Velocidad

private const val PIE_PERMISO =
    "La ubicación no se guarda ni se manda a ningún lado.\n\n" +
        "Android va a pedir permiso de ubicación: elegí \"Mientras la app está en uso\"."

/** Texto del diálogo para el velocímetro del visor. */
const val TEXTO_PERMISO_VISOR = "Para mostrar la velocidad del auto en el visor, la radio usa el GPS del teléfono. $PIE_PERMISO"

/** Texto del diálogo para "Volumen según la velocidad". */
const val TEXTO_PERMISO_VOLUMEN = "Para subir el volumen según la velocidad, la radio usa el GPS del teléfono. $PIE_PERMISO"

/** Abre la pantalla de Android con los permisos de esta app (cuando Android ya no muestra el pedido). */
fun abrirAjustesDeLaApp(context: Context) {
    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }
}

/**
 * Devuelve una función que pide el permiso de ubicación. Si lo dan, llama a [onPermitido]. Si Android
 * ya no muestra el pedido (lo negaron dos veces), abre los ajustes de la app. Va en la pantalla que
 * muestra el diálogo (no adentro del diálogo, que se cierra antes de que llegue la respuesta).
 */
@Composable
fun rememberPedirUbicacion(onPermitido: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val permitido by rememberUpdatedState(onPermitido)
    var pedidoEn by remember { mutableLongStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Velocidad.tienePermiso(context)) {
            permitido()
        } else if (SystemClock.elapsedRealtime() - pedidoEn < 600L) {
            // La respuesta llegó al instante: Android no mostró el pedido (ya se negó antes)
            abrirAjustesDeLaApp(context)
        } else if (it[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            Toast.makeText(context, "Para medir la velocidad hace falta la ubicación precisa.", Toast.LENGTH_LONG).show()
        }
    }
    return remember(launcher) {
        {
            pedidoEn = SystemClock.elapsedRealtime()
            runCatching {
                launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
    }
}

/** Explica para qué se usa el GPS. "Continuar" llama a [onContinuar] (que pide el permiso); [onCerrar] lo saca. */
@Composable
fun DialogoPermisoVelocidad(texto: String, onContinuar: () -> Unit, onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Velocímetro", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                texto, fontSize = 19.sp, lineHeight = 26.sp,
                // Horizontal en pantalla baja: que se pueda leer todo
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onCerrar()
                onContinuar()
            }, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Continuar", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Retro.acento)
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Ahora no", fontSize = 22.sp)
            }
        },
    )
}
