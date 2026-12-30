package uy.adrian.miradio.ui

import android.os.SystemClock
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import uy.adrian.miradio.data.SesionAntel
import kotlin.coroutines.resume

/** Cómo terminó el pedido de una sesión nueva a Antel. */
internal enum class Renovacion { RENOVADA, SIN_SESION, PIDE_CLAVE, NO_SE_PUDO }

private const val PAGINA = "https://anteltv.com.uy/play/2strc"
private const val TOPE_MS = 50_000L

/**
 * Solo al renovar y al iniciar sesión a mano: Antel cree que nadie entró y así muestra su botón de iniciar sesión. La sesión que
 * hay no se borra ni se cambia: si algo sale mal, sigue sirviendo hasta que venza.
 */
private const val JS_COMO_SIN_SESION = """
(function(){
  if (window.top !== window || !/(^|\.)anteltv\.com\.uy$/.test(location.hostname)) return;
  if (/id_token/.test(location.hash + location.search)) sessionStorage.setItem('mr-volvio', '1');
  if (sessionStorage.getItem('mr-volvio')) return;
  var p = Storage.prototype, leer = p.getItem, sacar = p.removeItem;
  function esLaSesion(s, k){ return s === window.localStorage && String(k).indexOf('oidc.user:') === 0; }
  p.getItem = function(k){ return esLaSesion(this, k) ? null : leer.apply(this, arguments); };
  p.removeItem = function(k){ if (!esLaSesion(this, k)) sacar.apply(this, arguments); };
})();
"""

/** De la sesión guardada por la página solo se saca a qué hora vence (segundos desde 1970; 0 si no hay). */
private const val JS_VENCE = """
  var k = Object.keys(localStorage).find(function(k){ return k.indexOf('oidc.user:') === 0; }), vence = 0;
  try { if (k) vence = JSON.parse(localStorage[k]).expires_at || 0; } catch (e) {}
"""

/** En una página de Antel: a qué hora vence la sesión. */
internal const val JS_CUANDO_VENCE = "(function(){ $JS_VENCE return vence; })()"

private const val JS_COMO_VA = """
(function(){
  if (/(^|\.)login\./.test(location.hostname)) return document.querySelector('input[type=password]') ? 'clave|0' : 'login|0';
  if (!/(^|\.)anteltv\.com\.uy$/.test(location.hostname) || document.readyState !== 'complete') return 'carga|0';
  $JS_VENCE
  return (sessionStorage.getItem('mr-volvio') ? 'volvio|' : 'antes|') + vence;
})()
"""

/** Lo que contesta la página, o "" si no contesta (se le puede cerrar el proceso por falta de memoria). */
private suspend fun WebView.evaluar(js: String): String = withTimeoutOrNull(5_000) {
    suspendCancellableCoroutine { c -> evaluateJavascript(js) { if (c.isActive) c.resume(it?.trim('"').orEmpty()) } }
}.orEmpty()

/** Con un navegador del sistema muy viejo no se le puede pedir otra sesión a Antel: queda entrar en su página. */
internal fun sePuedeRenovar() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

/** Abre Antel como si nadie hubiera entrado: con una sesión vencida la página muestra un error en vez de "Ingresar". */
internal fun WebView.abrirParaEntrar() {
    if (sePuedeRenovar())
        WebViewCompat.addDocumentStartJavaScript(this, JS_COMO_SIN_SESION, setOf("https://anteltv.com.uy", "https://*.anteltv.com.uy"))
    loadUrl(PAGINA)
}

/**
 * Para la pantalla donde entra el usuario: toca una vez el "Ingresar" de Antel y espera, sin apuro, a que la sesión
 * quede abierta. Devuelve a qué hora vence, en segundos. En la página de la clave no toca nada.
 */
internal suspend fun WebView.esperarQueEntre(): Long {
    var antes = 0L
    var toco = false
    while (true) {
        delay(1_000)
        val dice = evaluar(JS_COMO_VA)
        val vence = dice.substringAfter('|').toLongOrNull() ?: 0
        when (dice.substringBefore('|')) {
            "antes" -> {
                antes = vence
                if (!toco) toco = evaluar(JS_VOLVER_A_ENTRAR).startsWith("tocó")
            }
            "volvio" -> if (vence > antes && vence * 1_000 > System.currentTimeMillis()) return vence
        }
    }
}

/** En una página abierta con [abrirParaEntrar]: toca "Ingresar" y dice cómo salió y a qué hora vence (en segundos). */
internal suspend fun WebView.renovar(topeMs: Long = TOPE_MS): Pair<Renovacion, Long> {
    val hasta = SystemClock.elapsedRealtime() + topeMs
    var antes = 0L
    var toco = false
    var claves = 0
    var ultimo = ""
    while (SystemClock.elapsedRealtime() < hasta) {
        delay(1_000)
        val dice = evaluar(JS_COMO_VA)
        if (dice != ultimo) Log.i("Camaras", "sesión de Antel: $dice")
        ultimo = dice
        val vence = dice.substringAfter('|').toLongOrNull() ?: 0
        when (dice.substringBefore('|')) {
            "antes" -> {
                if (vence == 0L) return Renovacion.SIN_SESION to 0L
                antes = vence
                if (!toco) {
                    val r = evaluar(JS_VOLVER_A_ENTRAR)
                    toco = r.startsWith("tocó")
                    if (toco) Log.i("Camaras", "sesión de Antel: $r")
                }
            }
            "volvio" -> if (vence > antes) return Renovacion.RENOVADA to vence
            // Unos segundos de margen: la página de la clave puede pasar de largo sola
            "clave" -> if (++claves >= 6) return Renovacion.PIDE_CLAVE to antes
        }
    }
    return Renovacion.NO_SE_PUDO to antes
}

/** Lo que queda anotado de la sesión después de pedir otra. */
internal fun SesionAntel.conResultado(r: Renovacion, ahora: Long, venceAhora: Long): SesionAntel = when (r) {
    Renovacion.RENOVADA -> renovo(ahora, venceAhora)
    Renovacion.PIDE_CLAVE -> pideClave(ahora)
    Renovacion.SIN_SESION -> SesionAntel()
    Renovacion.NO_SE_PUDO -> this
}

/**
 * Pide a Antel una sesión nueva antes de que venza la que hay, en una página que no se ve (va debajo de la cámara).
 * Es lo mismo que tocar "Ingresar": si el sitio de las cuentas todavía recuerda a este aparato, la da sin preguntar;
 * si pide la clave, ahí no se toca nada.
 */
@Composable
internal fun RenovarAntel(alTerminar: (Renovacion, venceSeg: Long) -> Unit) {
    val context = LocalContext.current
    val web: WebView? = remember {
        if (!sePuedeRenovar()) null
        else runCatching { crearWeb(context, muda = true).apply { abrirParaEntrar() } }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            web?.destroy()
        }
    }
    LaunchedEffect(Unit) {
        val (r, vence) = web?.renovar() ?: (Renovacion.NO_SE_PUDO to 0L)
        alTerminar(r, vence)
    }
    if (web != null) AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
}
