package uy.adrian.miradio.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.R
import uy.adrian.miradio.data.Prefs

/** ¿Android deja mostrar la radio flotante sobre otras apps? */
fun puedeFlotar(context: Context): Boolean =
    runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

/** Abre la pantalla de Android donde se da el permiso "Mostrar sobre otras apps" para esta app. */
fun pedirPermisoFlotante(context: Context) {
    val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }
}

/**
 * Explica la radio flotante y pide el permiso, UNA sola vez: la primera vez que la radio suena con la
 * app a la vista y todavía no hay permiso. Con cualquiera de los dos botones (o al cerrar) no vuelve a salir.
 */
@Composable
fun DialogoRadioFlotante(sonando: Boolean) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(sonando) {
        if (sonando && !visible &&
            prefs.getBoolean(Prefs.FLOTANTE, true) &&
            !prefs.getBoolean(Prefs.FLOTANTE_PREGUNTADO, false) &&
            !puedeFlotar(context)
        ) visible = true
    }
    if (!visible) return

    val cerrar = {
        prefs.edit().putBoolean(Prefs.FLOTANTE_PREGUNTADO, true).apply()
        visible = false
    }
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Radio flotante", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "Cuando uses Waze, Maps u otra app con la radio sonando, aparece un recuadro chico con la hora " +
                    "y lo que está sonando. Se puede mover con el dedo, se esconde llevándolo abajo y se toca " +
                    "para volver a la radio.\n\n" +
                    "Para eso Android pide el permiso \"Mostrar sobre otras apps\". En la pantalla que se abre, " +
                    "si aparece una lista, buscá ${context.getString(R.string.app_name)}; activalo y volvé con el botón Atrás.",
                fontSize = 19.sp, lineHeight = 26.sp,
                // Horizontal en pantalla baja: que se pueda leer todo
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                cerrar()
                pedirPermisoFlotante(context)
            }, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Dar permiso", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Retro.acento)
            }
        },
        dismissButton = {
            TextButton(onClick = cerrar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Ahora no", fontSize = 22.sp)
            }
        },
    )
}
