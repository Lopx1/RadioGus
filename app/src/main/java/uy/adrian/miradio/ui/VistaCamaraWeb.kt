package uy.adrian.miradio.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.mutableStateOf
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import uy.adrian.miradio.data.Camara
import uy.adrian.miradio.data.cuantaNocheEnMontevideo

/**
 * El navegador para las cámaras que solo se ven en su página. La sesión (cookies) queda en este aparato y la
 * comparten la pantalla de iniciar sesión y el salvapantallas; la app nunca lee ni guarda la clave.
 * Sin [muda] es la de iniciar sesión: solo abre páginas seguras (https) y avisa de qué sitio es cada una.
 * [muda]: el salvapantallas la necesita sin sonido, porque la página le quitaría el lugar a la radio.
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun crearWeb(
    context: Context, muda: Boolean, alCambiarSitio: (String) -> Unit = {}, alMorir: () -> Unit = {},
): WebView = WebView(context).apply {
    // Sin esto Compose lo mide "según el contenido" y la página recibe alto 0: el video a 100vh no se ve
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    setBackgroundColor(Color.BLACK)
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mediaPlaybackRequiresUserGesture = !muda
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    // Sin sonido desde el navegador, también al iniciar sesión: la página no puede volver a prenderlo
    if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(this, true)
    if (muda) {
        // En una capa propia: si no, el navegador manda el video a una superficie aparte ("overlay") que no
        // se funde con la cámara siguiente y en la tele salía negra
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(this, JS_MUDA, setOf("*"))
        }
    }
    webViewClient = object : WebViewClient() {
        // Los enlaces a otras apps (intent://, market://) no se siguen
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.url.scheme != "https" && (request.url.scheme != "http" || !muda)

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) =
            alCambiarSitio(url?.let { Uri.parse(it).host }.orEmpty().removePrefix("www."))

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            alMorir()
            return true
        }
    }
    webChromeClient = object : WebChromeClient() {
        // Sin esto, mientras un video no tiene imagen el navegador dibuja un botón de reproducir gigante
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        // Solo el video protegido; ni cámara ni micrófono
        override fun onPermissionRequest(request: PermissionRequest) {
            val video = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
            if (video in request.resources) request.grant(arrayOf(video)) else request.deny()
        }
    }
}

/** Antes que nada de la página: todo video arranca mudo, así nunca pide el audio del teléfono. */
private const val JS_MUDA = """
(function(){
  var p = HTMLMediaElement.prototype, play = p.play;
  p.play = function(){ this.muted = true; return play.apply(this, arguments); };
  // Los que arrancan solos no pasan por play()
  ['play', 'volumechange'].forEach(function(t){ addEventListener(t, function(e){ if (e.target.muted === false) e.target.muted = true; }, true); });
  // Clima ao Vivo se vuelve a cargar entera cada 75 segundos, ande o no el video: ese reloj no se pone en marcha.
  // Si igual se recarga o se reinicia el reproductor, mientras tanto queda la última imagen
  if (window.top === window && /climaaovivo/.test(location.hostname)) {
    var reloj75 = window.setInterval;
    window.setInterval = function(f){ return /location\.reload/.test(String(f)) ? 0 : reloj75.apply(window, arguments); };
    var foto = null, tapa = null, reloj = 0;
    // Siempre la última: si no, el video le gana. Cuando la cámara vuelve a andar la saca el código de abajo
    var poner = function(){
      if (tapa && document.documentElement && (!tapa.isConnected || tapa.nextElementSibling)) document.documentElement.appendChild(tapa);
    };
    window.__mrDestapar = function(){ clearTimeout(reloj); if (tapa) tapa.remove(); tapa = null; };
    var tapar = function(foto){
      if (tapa) return;
      tapa = document.createElement('img'); tapa.id = 'mr-tapa'; tapa.src = foto.foto;
      tapa.style.cssText = 'position:fixed!important;left:0!important;top:0!important;width:100vw!important;height:100vh!important;margin:0!important;' +
        'z-index:2147483647!important;background:#000!important;object-fit:' + foto.ajuste + '!important;filter:' + foto.filtro + '!important';
      poner(); reloj = setTimeout(window.__mrDestapar, 45000);
    };
    new MutationObserver(poner).observe(document, {childList: true, subtree: true});
    try { foto = JSON.parse(sessionStorage.getItem('mr-foto')); sessionStorage.removeItem('mr-foto'); } catch (e) {}
    if (foto) tapar(foto);
    // La página puede sacar el video antes de irse: por las dudas se copia cada unos segundos
    var copia = document.createElement('canvas'), hay = false, filtro = 'none', ajuste = 'cover';
    var copiar = function(){
      var v = document.querySelector('.mr-video'); if (!v || !v.videoWidth || v.readyState < 2 || tapa) return;
      copia.width = Math.min(1280, v.videoWidth); copia.height = Math.round(copia.width * v.videoHeight / v.videoWidth);
      copia.getContext('2d').drawImage(v, 0, 0, copia.width, copia.height);
      var s = getComputedStyle(v); filtro = s.filter; ajuste = s.objectFit; hay = true;
    };
    setInterval(function(){ try { copiar(); } catch (e) {} }, 4000);
    var sacar = function(){ return {foto: copia.toDataURL('image/jpeg', 0.85), filtro: filtro, ajuste: ajuste}; };
    // A veces no se recarga la página sino solo el reproductor: el video queda vacío un par de segundos
    addEventListener('emptied', function(e){ try { if ((hay || foto) && e.target.classList.contains('mr-video')) tapar(hay ? sacar() : foto); } catch (x) {} }, true);
    ['beforeunload', 'pagehide'].forEach(function(t){ addEventListener(t, function(){
      try { copiar(); } catch (e) {}
      try { if (hay) sessionStorage.setItem('mr-foto', JSON.stringify(sacar())); } catch (e) {}
    }); });
  }
  // Los avisos de Google van en un marco aparte, con el botón de saltear adentro
  if (location.hostname === 'imasdk.googleapis.com') setInterval(function(){
    var b = document.querySelector('.videoAdUiSkipButton,.videoAdUiSkipContainer button');
    if (b && !b.disabled && b.offsetWidth) b.click();
  }, 500);
})();
"""

/** Para probar: qué mejoras de imagen van ("fsr,deband,noche,nivel" o "no"), y se anota cuánto tardan. null = todas, sin medir. */
internal val pruebaImagen = mutableStateOf<String?>(null)

/** Cuánto aguanta la placa con cada cámara, de 0 (todo) a 3 (nada): imagen.js lo baja si no llega. Vale hasta que se cierra la app. */
internal val escalonImagen = HashMap<String, Int>()

/**
 * Le dice a assets/camaras/imagen.js qué hacer con la imagen de [c] y devuelve cómo va; "falta" si todavía no está en la
 * página (recién abierta o recargada). [ve]: está a la vista; las que se cargan abajo no usan la placa de video.
 * [juzga]: no hay otra cargando, que ocupa el aparato y haría parecer que la placa no llega. [minimo]: desde qué escalón arranca.
 */
internal fun jsImagen(c: Camara, recorta: Boolean, ve: Boolean, juzga: Boolean, minimo: Int, ahora: Long): String {
    val prueba = pruebaImagen.value
    fun va(que: String) = prueba == null || que in prueba.split(',')
    val f = cuantaNocheEnMontevideo(ahora)
    return "window.__mrImagen?__mrImagen({recorta:$recorta,ve:$ve,juzga:$juzga,placa:${maxOf(minimo, escalonImagen[c.id] ?: 0)},fsr:${va("fsr")},deband:${va("deband")},f:$f,medir:${prueba != null}," +
        "noche:${c.revelado?.takeIf { f > 0 && va("noche") } ?: "null"},nivel:${c.nivel?.takeIf { va("nivel") } ?: "null"}}):'falta'"
}

/**
 * Toca el botón de iniciar sesión de la página de Antel. Si el sitio de las cuentas todavía recuerda a este
 * aparato, vuelve solo a la cámara sin pedir nada; si pide la clave, ahí no se toca nada. Devuelve qué tocó.
 */
internal const val JS_VOLVER_A_ENTRAR = """
(function(){
  if (!/(^|\.)anteltv\.com\.uy$/.test(location.hostname)) return 'fuera de Antel';
  var botones = Array.prototype.filter.call(document.querySelectorAll('button,a,[role=button]'), function(e){ return e.offsetWidth > 0; });
  var b = botones.find(function(e){ return /^(inici(ar|á|a)|ingres(ar|á|a))( sesi[oó]n)?$/i.test(e.innerText.trim()); });
  if (b) { b.click(); return 'tocó ' + b.innerText.trim(); }
  return 'sin botón: ' + botones.map(function(e){ return e.innerText.trim().slice(0, 20); }).filter(Boolean).slice(0, 12).join(', ');
})()
"""

/**
 * Agranda el video de la página a toda la pantalla y dice cómo va: "bien" (avanza), "carga", "sinsenal" (Antel pasa su cartel de cámara caída), "anuncio"
 * (el sitio pasa un aviso antes o en el medio), "publicidad" (de terceros) o "sesion" (Antel pide entrar; con
 * "vencida" atrás si en este aparato ya se había entrado); atrás
 * de un "|" puede venir el detalle. Se llama una vez por segundo. [recorta]: llena la pantalla cortando bordes.
 * [filtro]: corrección de color, en CSS.
 */
internal fun jsCamara(recorta: Boolean, filtro: String? = null): String = """
(function(){
  var W = window, D = document;
  if (/(^|\.)login\./.test(location.hostname)) return 'sesion';
  function area(e){ var r = e.getBoundingClientRect(); return r.width * r.height; }
  function seVe(e){ var s = getComputedStyle(e); return s.display !== 'none' && s.opacity !== '0' && area(e) > 0; }
  // El cartel "La señal no está disponible" de Antel es un video: se reconoce por su fondo, azul casi negro y
  // parejo en todo el costado izquierdo, que se aclara hacia la derecha
  function sinSenal(v){
    var c = W.__mrC || (W.__mrC = D.createElement('canvas')); c.width = 32; c.height = 18;
    var g = c.getContext('2d', {willReadFrequently: true}); g.drawImage(v, 0, 0, 32, 18);
    var p = g.getImageData(0, 0, 32, 18).data;
    function cerca(x, y, r, gr, b, m){ var i = (y * 32 + x) * 4; return Math.abs(p[i] - r) <= m && Math.abs(p[i + 1] - gr) <= m && Math.abs(p[i + 2] - b) <= m; }
    for (var x = 0; x < 7; x++) for (var y = 2; y < 16; y++) if ((y < 7 || y > 11) && !cerca(x, y, 0, 0, 34, 14)) return false;
    return cerca(28, 5, 20, 55, 107, 26) && cerca(20, 5, 15, 43, 95, 26) && cerca(12, 5, 4, 13, 63, 26);
  }
  var v = null;
  D.querySelectorAll('video').forEach(function(x){
    if (!v || (x.readyState > v.readyState) || (x.readyState === v.readyState && area(x) > area(v))) v = x;
  });
  var total = W.innerWidth * W.innerHeight;
  var aviso = false;
  // Skyline no arranca solo: espera el botón de reproducir. Sus avisos están en la página, alrededor: cuentan solo los del reproductor
  var skyline = /skylinewebcams/.test(location.hostname);
  if (skyline && v && !v.currentSrc) { var b = D.querySelector('.player-poster'); if (b) b.click(); }
  if (v) {
    D.querySelectorAll('iframe').forEach(function(f){
      if ((!skyline || f.closest('.player')) && /imasdk\.googleapis|doubleclick|2mdn/.test(f.src || '') && seVe(f) && area(f) > total * 0.15) aviso = true;
    });
    D.querySelectorAll('.ad-showing,.bmpui-ui-ads-status,.bmpui-ui-skipbutton,.bmpui-ui-label-ad-message').forEach(function(e){
      if (seVe(e)) aviso = true;
    });
  }
  if (aviso) {
    // El botón de saltear del propio reproductor, apenas lo habilita
    var saltar = D.querySelector('.bmpui-ui-button-ad-skip:not(.bmpui-disabled),.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');
    if (saltar && !saltar.disabled) { saltar.click(); W.__mrSaltos = (W.__mrSaltos || 0) + 1; }
    return 'publicidad|toques en saltear: ' + (W.__mrSaltos || 0);
  }
  if (!v) {
    if (/anteltv/.test(location.hostname)) {
      var k = Object.keys(localStorage).find(function(k){ return k.indexOf('oidc.user:') === 0; }), hay = !!k, vencio = false;
      // Si venció hace mucho, Antel no pide entrar: muestra "Error inesperado". Se sabe por la hora de la sesión guardada
      try { vencio = hay && JSON.parse(localStorage[k]).expires_at * 1000 < Date.now(); } catch (e) {}
      if (D.readyState === 'complete' && (!hay || vencio || /Iniciá sesión o registrate/i.test(D.body.innerText))) return 'sesion' + (hay ? '|vencida' : '');
    }
    var cartel = D.querySelector('[role=dialog],[class*=modal],[class*=Modal]');
    return 'carga|sin video, ' + D.readyState + ', marcos ' + D.querySelectorAll('iframe').length + (cartel ? ', cartel: ' + cartel.innerText.replace(/[\s"]+/g, ' ').slice(0, 80) : '');
  }
  if (!D.getElementById('mr-estilo')) {
    var s = D.createElement('style'); s.id = 'mr-estilo';
    s.textContent = 'html,body{background:#000!important;overflow:hidden!important}' +
      'body *{visibility:hidden!important}' +
      '.mr-padre{transform:none!important;border-radius:0!important;filter:none!important;perspective:none!important;contain:none!important;' +
      'overflow:visible!important;opacity:1!important;z-index:auto!important;clip-path:none!important;will-change:auto!important}' +
      'video.mr-video{visibility:visible!important;position:fixed!important;left:0!important;top:0!important;' +
      'width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;' +
      'transform:none!important;border-radius:0!important;opacity:0.999!important;z-index:2147483647!important;background:#000!important}';
    D.head.appendChild(s);
  }
  if (!v.classList.contains('mr-video')) {
    D.querySelectorAll('.mr-video').forEach(function(x){ x.classList.remove('mr-video'); });
    v.classList.add('mr-video');
    for (var p = v.parentElement; p && p !== D.body; p = p.parentElement) p.classList.add('mr-padre');
  }
  // Algunos avisos de la página (el cartel de Google pegado abajo, en Skyline) se imponen al estilo de arriba: se recortan aparte
  D.querySelectorAll('ins.adsbygoogle,body>*,html>:not(head):not(body):not(#mr-tapa):not(#mr-imagen)').forEach(function(e){
    if (!e.contains(v) && getComputedStyle(e).visibility === 'visible') e.style.setProperty('clip-path', 'inset(50%)', 'important');
  });
  v.style.setProperty('object-fit', '${if (recorta) "cover" else "contain"}', 'important');
  v.style.setProperty('filter', '${filtro ?: "none"}', 'important');
  v.controls = false;
  v.muted = true;
  if (v.paused) { var q = v.play(); if (q && q.catch) q.catch(function(){}); }
  var antes = W.__mrT; W.__mrT = v.currentTime;
  // Un aviso es un video corto de duración fija; el vivo no tiene fin o se va alargando mientras se mira
  var dura = v.duration, src = v.currentSrc || '';
  if (W.__mrS !== src) { W.__mrS = src; W.__mrD = 0; W.__mrVivo = false; }
  if (isFinite(dura)) {
    if (W.__mrD > 0 && dura > W.__mrD + 0.5) W.__mrVivo = true;
    W.__mrD = dura;
  }
  // Fuera de Antel el vivo también dura poco al arrancar, pero viene de a pedazos (blob); un aviso es un archivo suelto
  var anuncio = isFinite(dura) && dura > 0 && dura < 180 && !W.__mrVivo && (/anteltv/.test(location.hostname) || !/^blob:/.test(src));
  var avanza = v.videoWidth > 0 && antes !== undefined && v.currentTime > antes;
  if (/anteltv/.test(location.hostname) && v.videoWidth > 0) { try { if (sinSenal(v)) return 'sinsenal'; } catch (e) {} }
  if (avanza && W.__mrDestapar) W.__mrDestapar();
  return (anuncio ? 'anuncio' : avanza ? 'bien' : 'carga') + '|video ' + v.readyState + ', ' + v.videoWidth + 'x' + v.videoHeight +
    ', dura ' + Math.round(dura) + ', va ' + Math.round(v.currentTime) + ', ' + src.split(':')[0] +
    ', error ' + (v.error ? v.error.code : 0) + ', pausa ' + v.paused;
})()
"""
