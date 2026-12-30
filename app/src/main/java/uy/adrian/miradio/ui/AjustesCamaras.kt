package uy.adrian.miradio.ui

import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import uy.adrian.miradio.data.Camaras
import uy.adrian.miradio.data.Grupo
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.SesionAntel

/** Lo del estilo Cámaras en Ajustes: cada cuánto cambia, las cuentas y cuáles se ven. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AjustesCamaras(prefs: SharedPreferences) {
    var segundos by remember { mutableIntStateOf(Camaras.segundos(prefs)) }
    var apagadas by remember { mutableStateOf(prefs.getStringSet(Prefs.CAMARAS_APAGADAS, emptySet()).orEmpty().toSet()) }
    var entrarEn by remember { mutableStateOf<Grupo?>(null) }
    var eligiendo by remember { mutableStateOf(false) }
    val sesion = remember(entrarEn) { SesionAntel.leer(prefs) }

    Spacer(Modifier.height(10.dp))
    Text("Cambia de cámara cada", color = Retro.texto, fontSize = 16.sp)
    FlowRow(
        Modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(60 to "1 min", 90 to "1 min y medio", 180 to "3 min", 300 to "5 min").forEach { (seg, titulo) ->
            OpcionRetro(titulo, elegida = segundos == seg) {
                segundos = seg
                prefs.edit().putInt(Prefs.CAMARAS_SEG, seg).apply()
            }
        }
    }
    FlowRow(
        Modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OpcionRetro(
            "Elegir cámaras", Modifier.heightIn(min = 56.dp), conLuz = false,
            detalle = "${Camaras.TODAS.count { it.id !in apagadas }} de ${Camaras.TODAS.size}",
        ) { eligiendo = true }
        Grupo.entries.filter { it.entrada != null }.forEach { g ->
            OpcionRetro(
                "Cuenta de ${g.titulo}", Modifier.heightIn(min = 56.dp), conLuz = false,
                detalle = sesion.resumen(System.currentTimeMillis()),
            ) { entrarEn = g }
        }
    }
    NotaChica("Se alternan una de Antel y una sin cuenta. Las de Antel piden una cuenta gratis: se entra una vez y la sesión queda en este aparato. Las cámaras gastan datos mientras se ven.")

    entrarEn?.let { g -> PantallaCuenta(g, prefs) { entrarEn = null } }
    if (eligiendo) {
        ElegirCamaras(
            apagadas,
            alCambiar = {
                apagadas = it
                prefs.edit().putStringSet(Prefs.CAMARAS_APAGADAS, it).apply()
            },
            onCerrar = { eligiendo = false },
        )
    }
}

@Composable
private fun PantallaEntera(onCerrar: () -> Unit, sobreElTeclado: Boolean = false, contenido: @Composable () -> Unit) {
    Dialog(onCerrar, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !sobreElTeclado)) { contenido() }
}

/**
 * La página del sitio, para iniciar sesión ahí mismo. Si hace falta entrar, la app toca una vez el "Ingresar" de la
 * página, y al quedar abierta la sesión se cierra sola. Atrás vuelve en la página y, si no hay más, cierra.
 */
@Composable
private fun PantallaCuenta(g: Grupo, prefs: SharedPreferences, onCerrar: () -> Unit) {
    val entrada = g.entrada ?: return
    val context = LocalContext.current
    val conPuntero = remember { ControlRemoto.sinTactil(context) }
    // La ventana no se achica sola: sin esto, en la tele y con el teléfono acostado, el teclado tapa el campo donde se escribe
    PantallaEntera(onCerrar, sobreElTeclado = true) {
        val falta = remember { sePuedeRenovar() && SesionAntel.leer(prefs).hayQueEntrar(System.currentTimeMillis()) }
        // Acá se escribe la clave: se ve de qué sitio es la página
        var sitio by remember { mutableStateOf("") }
        val web: WebView? = remember {
            runCatching { crearWeb(context, muda = false, alCambiarSitio = { sitio = it }).apply { if (falta) abrirParaEntrar() else loadUrl(entrada) } }.getOrNull()
        }
        DisposableEffect(Unit) {
            onDispose {
                CookieManager.getInstance().flush()
                web?.destroy()
            }
        }
        LaunchedEffect(Unit) {
            if (!falta || web == null) return@LaunchedEffect
            val vence = web.esperarQueEntre()
            SesionAntel().renovo(System.currentTimeMillis(), vence * 1_000).guardar(prefs)
            RenovarAntelDeFondo.programar(context)
            Toast.makeText(context, "Listo: sesión de ${g.titulo} abierta", Toast.LENGTH_LONG).show()
            onCerrar()
        }
        BackHandler { if (web?.canGoBack() == true) web.goBack() else onCerrar() }
        Column(Modifier.fillMaxSize().background(Retro.fondo).safeDrawingPadding()) {
            BarraArriba("Cuenta de ${g.titulo}" + if (sitio.isBlank()) "" else " · $sitio") { onCerrar() }
            if (web == null) NotaChica("Este aparato no puede abrir páginas web dentro de la app.", Modifier.padding(16.dp))
            else {
                if (conPuntero) NotaChica("Las flechas mueven el puntero, OK toca y Atrás vuelve.", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                AndroidView(factory = { if (conPuntero) PunteroWeb(web) else web }, modifier = Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElegirCamaras(apagadas: Set<String>, alCambiar: (Set<String>) -> Unit, onCerrar: () -> Unit) {
    PantallaEntera(onCerrar) {
        Column(Modifier.fillMaxSize().background(Retro.fondo)) {
            BarraArriba("Elegir cámaras") { onCerrar() }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)) {
                Grupo.entries.forEach { g ->
                    val del = Camaras.TODAS.filter { it.grupo == g }
                    val ids = del.map { it.id }.toSet()
                    Text(g.titulo, color = Retro.texto, fontSize = 20.sp)
                    FlowRow(
                        Modifier.padding(top = 8.dp, bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val todas = ids.none { it in apagadas }
                        OpcionRetro(if (todas) "Sacar todas" else "Poner todas", conLuz = false) {
                            alCambiar(if (todas) apagadas + ids else apagadas - ids)
                        }
                        del.forEach { cam ->
                            val prendida = cam.id !in apagadas
                            OpcionRetro(cam.nombre, elegida = prendida) { alCambiar(if (prendida) apagadas + cam.id else apagadas - cam.id) }
                        }
                    }
                }
            }
        }
    }
}
