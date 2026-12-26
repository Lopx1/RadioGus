package uy.adrian.miradio.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * El navegador para las cámaras que solo se ven en su página. La sesión (cookies) queda en este aparato y la
 * comparten la pantalla de iniciar sesión y el salvapantallas; la app nunca lee ni guarda la clave.
 * [muda]: el salvapantallas la necesita sin sonido, porque la página le quitaría el lugar a la radio.
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun crearWeb(context: Context, muda: Boolean, alMorir: () -> Unit = {}): WebView = WebView(context).apply {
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
    if (muda) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(this, true)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(this, JS_MUDA, setOf("*"))
        }
    }
    webViewClient = object : WebViewClient() {
        // Los enlaces a otras apps (intent://, market://) no se siguen
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.url.scheme != "https" && request.url.scheme != "http"

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            alMorir()
            return true
        }
    }
    webChromeClient = object : WebChromeClient() {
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
})();
"""

/**
 * Agranda el video de la página a toda la pantalla y dice cómo va: "bien" (avanza), "carga", "publicidad"
 * o "sesion" (Antel pide entrar). Se llama una vez por segundo. [recorta]: llena la pantalla cortando bordes.
 */
internal fun jsCamara(recorta: Boolean): String = """
(function(){
  var W = window, D = document;
  if (/(^|\.)login\./.test(location.hostname)) return 'sesion';
  function area(e){ var r = e.getBoundingClientRect(); return r.width * r.height; }
  function seVe(e){ var s = getComputedStyle(e); return s.display !== 'none' && s.opacity !== '0' && area(e) > 0; }
  var v = null;
  D.querySelectorAll('video').forEach(function(x){
    if (!v || (x.readyState > v.readyState) || (x.readyState === v.readyState && area(x) > area(v))) v = x;
  });
  var total = W.innerWidth * W.innerHeight;
  var aviso = false;
  if (v) {
    D.querySelectorAll('iframe').forEach(function(f){
      if (/imasdk\.googleapis|doubleclick|2mdn/.test(f.src || '') && seVe(f) && area(f) > total * 0.15) aviso = true;
    });
    D.querySelectorAll('.ad-showing,.bmpui-ui-ads-status,.bmpui-ui-skipbutton,.bmpui-ui-label-ad-message').forEach(function(e){
      if (seVe(e)) aviso = true;
    });
  }
  if (aviso) return 'publicidad';
  if (!v) {
    if (/anteltv/.test(location.hostname)) {
      var hay = Object.keys(localStorage).some(function(k){ return k.indexOf('oidc.user:') === 0; });
      if (!hay && D.readyState === 'complete') return 'sesion';
    }
    return 'carga';
  }
  if (!D.getElementById('mr-estilo')) {
    var s = D.createElement('style'); s.id = 'mr-estilo';
    s.textContent = 'html,body{background:#000!important;overflow:hidden!important}' +
      'body *{visibility:hidden!important}' +
      '.mr-padre{transform:none!important;filter:none!important;perspective:none!important;contain:none!important;' +
      'overflow:visible!important;opacity:1!important;z-index:auto!important;clip-path:none!important;will-change:auto!important}' +
      'video.mr-video{visibility:visible!important;position:fixed!important;left:0!important;top:0!important;' +
      'width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;' +
      'transform:none!important;opacity:1!important;z-index:2147483647!important;background:#000!important}';
    D.head.appendChild(s);
  }
  if (!v.classList.contains('mr-video')) {
    D.querySelectorAll('.mr-video').forEach(function(x){ x.classList.remove('mr-video'); });
    v.classList.add('mr-video');
    for (var p = v.parentElement; p && p !== D.body; p = p.parentElement) p.classList.add('mr-padre');
  }
  v.style.setProperty('object-fit', '${if (recorta) "cover" else "contain"}', 'important');
  v.controls = false;
  v.muted = true;
  if (v.paused) { var q = v.play(); if (q && q.catch) q.catch(function(){}); }
  var antes = W.__mrT; W.__mrT = v.currentTime;
  return (v.videoWidth > 0 && antes !== undefined && v.currentTime > antes) ? 'bien' : 'carga';
})()
"""
