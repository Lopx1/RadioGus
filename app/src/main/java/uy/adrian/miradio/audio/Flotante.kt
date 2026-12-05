package uy.adrian.miradio.audio

import android.app.PendingIntent
import android.app.Service
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import uy.adrian.miradio.EstadoApp
import uy.adrian.miradio.MainActivity
import uy.adrian.miradio.R
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.VigiaVivos
import uy.adrian.miradio.ui.Retro
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Radio flotante: un recuadro chico con la hora y lo que suena, encima de Waze, Maps u otras apps
 * mientras la radio suena y la pantalla de Radio Gus no está a la vista.
 *
 * Se arrastra con el dedo; llevándolo a la zona de abajo (aparece una X) se esconde hasta la próxima
 * vez que se sale de la app. Tocarlo abre la radio. Son Views comunes sobre WindowManager (no Compose).
 * Nada de acá puede romper el servicio de audio: todo lo del WindowManager va con runCatching.
 */
class Flotante(
    private val servicio: Service,
    private val abrirApp: PendingIntent? = null,
) {
    private val wm = servicio.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = Prefs.of(servicio)
    private val densidad = servicio.resources.displayMetrics.density
    /** Papelera sin nada encima: el panel de la app, un poco translúcido (0xCC de opacidad). */
    private val COLOR_PAPELERA = Retro.panel.copy(alpha = 0.8f).toArgb()
    private val slop = ViewConfiguration.get(servicio).scaledTouchSlop

    private fun dp(v: Int) = (v * densidad).toInt()

    private var caja: LinearLayout? = null
    private var cajaParams: WindowManager.LayoutParams? = null
    private var papelera: TextView? = null
    private var horaTexto: TextView? = null
    private var linea: TextView? = null
    private var punto: View? = null

    private var debeMostrarse = false
    /** El usuario la llevó a la X: queda escondida hasta que la app se vea y se vuelva a dejar. */
    private var escondida = false
    private var appVistaDesdeEsconder = false
    private var liberada = false

    private val formatoHora = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val ticHora = object : Runnable {
        override fun run() {
            horaTexto?.text = formatoHora.format(Date())
            val ahora = System.currentTimeMillis()
            handler.postDelayed(this, 60_000L - ahora % 60_000L + 200L)
        }
    }

    /** Al girar el teléfono, la posición guardada puede quedar fuera de la pantalla nueva. */
    private val alCambiarConfiguracion = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            handler.post { acomodarAdentro() }
        }
        override fun onLowMemory() {}
    }

    init {
        scope.launch {
            combine(Repositorio.actual, Repositorio.sonandoAhora, VigiaVivos.recienArranco) { _, _, _ -> }
                .collect { refrescarTexto() }
        }
        scope.launch {
            EstadoApp.aLaVista.collect { vista ->
                if (vista) {
                    if (escondida) appVistaDesdeEsconder = true
                } else if (escondida && appVistaDesdeEsconder) {
                    escondida = false
                    appVistaDesdeEsconder = false
                    aplicar()
                }
            }
        }
        runCatching { servicio.registerComponentCallbacks(alCambiarConfiguracion) }
    }

    /** El servicio dice si ahora corresponde mostrarla; acá se suma lo de "escondida por el usuario". */
    fun actualizar(debeMostrarse: Boolean) {
        this.debeMostrarse = debeMostrarse
        aplicar()
    }

    fun liberar() {
        liberada = true
        scope.cancel()
        runCatching { servicio.unregisterComponentCallbacks(alCambiarConfiguracion) }
        ocultar()
    }

    private fun aplicar() {
        if (liberada) return
        if (debeMostrarse && !escondida) mostrar() else ocultar()
    }

    // ---------------------------------------------------------------- vistas

    private fun mostrar() {
        if (caja != null) {
            refrescarTexto()
            return
        }
        val c = armarCaja()
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(Prefs.FLOTANTE_X, -1).takeIf { it >= 0 } ?: dp(16)
            y = prefs.getInt(Prefs.FLOTANTE_Y, -1).takeIf { it >= 0 } ?: dp(80)
        }
        cajaParams = p
        caja = c
        refrescarTexto()
        acomodarAdentro()
        val agregada = runCatching { wm.addView(c, p) }.isSuccess
        if (!agregada) {
            caja = null
            cajaParams = null
            return
        }
        handler.removeCallbacks(ticHora)
        ticHora.run()
    }

    private fun ocultar() {
        handler.removeCallbacks(ticHora)
        quitarPapelera()
        caja?.let { v -> runCatching { wm.removeView(v) } }
        caja = null
        cajaParams = null
        horaTexto = null
        linea = null
        punto = null
    }

    private fun armarCaja(): LinearLayout {
        val fuente = runCatching { ResourcesCompat.getFont(servicio, R.font.dseg7_bold) }.getOrNull()
        val crudo = Color.parseColor("#FFE8E2D0")

        val hora = TextView(servicio).apply {
            setTextColor(crudo)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
            typeface = fuente ?: Typeface.MONOSPACE
            includeFontPadding = false
            text = formatoHora.format(Date())
        }
        val rojo = View(servicio).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Retro.rojo.toArgb())
            }
            visibility = View.GONE
        }
        val fila = LinearLayout(servicio).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(hora)
            addView(rojo, LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginStart = dp(10) })
        }
        val texto = TextView(servicio).apply {
            setTextColor(crudo)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(220)
        }
        val c = LinearLayout(servicio).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = dp(150)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#E6101418"))
            }
            contentDescription = "Radio flotante. Tocar para abrir la radio."
            addView(fila)
            addView(texto, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) })
        }
        horaTexto = hora
        linea = texto
        punto = rojo
        c.setOnClickListener { abrirRadio() }
        c.setOnTouchListener(Arrastre())
        return c
    }

    private fun refrescarTexto() {
        val t = linea ?: return
        val vivo = VigiaVivos.recienArranco.value
        punto?.visibility = if (vivo != null) View.VISIBLE else View.GONE
        t.text = if (vivo != null) {
            "En vivo: ${vivo.nombre}"
        } else {
            val nombre = Repositorio.actual.value?.nombre ?: servicio.getString(R.string.app_name)
            val suena = Repositorio.sonandoAhora.value
            if (suena.isNullOrBlank()) nombre else "$nombre · $suena"
        }
    }

    // ------------------------------------------------------------- pantalla

    private fun tamanoPantalla(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            return b.width() to b.height()
        }
        val m = servicio.resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    private fun medidaCaja(): Pair<Int, Int> {
        val c = caja ?: return 0 to 0
        c.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return c.measuredWidth to c.measuredHeight
    }

    /** Deja el recuadro entero dentro de la pantalla (sin guardar: al volver a girar vuelve a su lugar). */
    private fun acomodarAdentro() {
        val c = caja ?: return
        val p = cajaParams ?: return
        val (pw, ph) = tamanoPantalla()
        val (w, h) = medidaCaja()
        // Siempre desde la posición guardada: si se acomodó con la pantalla girada, al volver queda donde se dejó
        val x = (prefs.getInt(Prefs.FLOTANTE_X, -1).takeIf { it >= 0 } ?: dp(16)).coerceIn(0, maxOf(0, pw - w))
        val y = (prefs.getInt(Prefs.FLOTANTE_Y, -1).takeIf { it >= 0 } ?: dp(80)).coerceIn(0, maxOf(0, ph - h))
        if (x != p.x || y != p.y) {
            p.x = x
            p.y = y
            if (c.isAttachedToWindow) runCatching { wm.updateViewLayout(c, p) }
        }
    }

    // --------------------------------------------------------------- toque

    private fun abrirRadio() {
        val i = Intent(servicio, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { servicio.startActivity(i) }.onFailure {
            runCatching { abrirApp?.send() }
        }
    }

    /** Distingue toque de arrastre con el touchSlop y maneja la X de abajo. */
    private inner class Arrastre : View.OnTouchListener {
        private var inicioX = 0
        private var inicioY = 0
        private var tocoX = 0f
        private var tocoY = 0f
        private var arrastrando = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val p = cajaParams ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    inicioX = p.x
                    inicioY = p.y
                    tocoX = e.rawX
                    tocoY = e.rawY
                    arrastrando = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - tocoX
                    val dy = e.rawY - tocoY
                    if (!arrastrando && (dx * dx + dy * dy) > slop * slop) {
                        arrastrando = true
                        mostrarPapelera()
                    }
                    if (arrastrando) {
                        val (pw, ph) = tamanoPantalla()
                        val (w, h) = medidaCaja()
                        p.x = (inicioX + dx).toInt().coerceIn(0, maxOf(0, pw - w))
                        p.y = (inicioY + dy).toInt().coerceIn(0, maxOf(0, ph - h))
                        runCatching { wm.updateViewLayout(v, p) }
                        marcarPapelera(enZonaDeEsconder())
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (arrastrando) soltar() else v.performClick()
                    arrastrando = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (arrastrando) soltar()
                    arrastrando = false
                }
            }
            return true
        }
    }

    /** El centro del recuadro está en el 15% de abajo de la pantalla. */
    private fun enZonaDeEsconder(): Boolean {
        val p = cajaParams ?: return false
        val (_, ph) = tamanoPantalla()
        val (_, h) = medidaCaja()
        return p.y + h / 2 > ph * 0.85f
    }

    private fun soltar() {
        val p = cajaParams
        val zona = enZonaDeEsconder()
        quitarPapelera()
        if (zona) {
            escondida = true
            appVistaDesdeEsconder = false
            aplicar()
        } else if (p != null) {
            prefs.edit().putInt(Prefs.FLOTANTE_X, p.x).putInt(Prefs.FLOTANTE_Y, p.y).apply()
        }
    }

    // ------------------------------------------------------------ la X

    private fun mostrarPapelera() {
        if (papelera != null) return
        val x = TextView(servicio).apply {
            text = "X"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(COLOR_PAPELERA)
            }
        }
        val p = WindowManager.LayoutParams(
            dp(64), dp(64),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(40)
        }
        if (runCatching { wm.addView(x, p) }.isSuccess) papelera = x
    }

    private fun marcarPapelera(encima: Boolean) {
        val x = papelera ?: return
        (x.background as? GradientDrawable)?.setColor(if (encima) Retro.rojo.toArgb() else COLOR_PAPELERA)
        x.scaleX = if (encima) 1.2f else 1f
        x.scaleY = x.scaleX
    }

    private fun quitarPapelera() {
        papelera?.let { v -> runCatching { wm.removeView(v) } }
        papelera = null
    }
}
