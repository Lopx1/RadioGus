package uy.adrian.miradio.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout

/**
 * Una página web con puntero, para la tele: las flechas del control lo mueven, OK toca donde está y contra el borde
 * de arriba o de abajo corre la página. Hace falta porque muchas páginas (la de Antel) no dejan llegar a sus botones
 * con las flechas. Con el teclado en pantalla abierto las teclas son del teclado y acá no llegan.
 */
@SuppressLint("ViewConstructor")
internal class PunteroWeb(private val web: WebView) : FrameLayout(web.context) {
    private val dp = resources.displayMetrics.density
    private var x = -1f
    private var y = -1f
    private var tecla = 0
    private var desde = 0L
    private var ultimo = 0L
    private var ultimaCorrida = 0L

    private val flecha = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 25f); lineTo(5.8f, 19.8f); lineTo(9.6f, 28.4f)
        lineTo(13.6f, 26.6f); lineTo(9.9f, 18.2f); lineTo(17.6f, 17.6f); close()
    }
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 2.4f; strokeJoin = Paint.Join.ROUND
    }

    private val seguir = object : Runnable {
        override fun run() {
            if (tecla == 0) return
            val ahora = SystemClock.uptimeMillis()
            val apretada = ahora - desde
            // Un toque corto da un solo paso; mantenida arranca despacio y se acelera
            if (apretada > ESPERA_MS) {
                val velocidad = 220f + 780f * ((apretada - ESPERA_MS) / 1_100f).coerceAtMost(1f)
                mover(velocidad * dp * (ahora - ultimo).coerceAtMost(50) / 1_000f, ahora)
            }
            ultimo = ahora
            postOnAnimation(this)
        }
    }

    init {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        addView(web)
    }

    /** Un poco antes del borde, para que el puntero se vea. */
    private fun abajoDeTodo(alto: Int) = (alto - 16f * dp).coerceAtLeast(0f)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Las teclas llegan solo si el foco está acá adentro
        post { web.requestFocus() }
    }

    override fun onDetachedFromWindow() {
        tecla = 0
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (x < 0) { x = w / 2f; y = h / 2f }
        x = x.coerceIn(0f, (w - 1f).coerceAtLeast(0f))
        y = y.coerceIn(0f, abajoDeTodo(h))
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val abajo = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (abajo && event.repeatCount == 0) {
                    tecla = event.keyCode
                    desde = SystemClock.uptimeMillis()
                    ultimo = desde
                    mover(PASO_DP * dp, desde)
                    removeCallbacks(seguir)
                    postOnAnimation(seguir)
                } else if (!abajo && event.keyCode == tecla) tecla = 0
            }
            KeyEvent.KEYCODE_DPAD_CENTER -> if (abajo && event.repeatCount == 0) tocar()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // Si se suelta la tecla en otra ventana, el aviso no llega
        if (!hasWindowFocus) tecla = 0
    }

    private fun mover(cuanto: Float, ahora: Long) {
        val vertical = tecla == KeyEvent.KEYCODE_DPAD_UP || tecla == KeyEvent.KEYCODE_DPAD_DOWN
        val signo = if (tecla == KeyEvent.KEYCODE_DPAD_UP || tecla == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
        if (vertical) {
            val nuevo = y + signo * cuanto
            y = nuevo.coerceIn(0f, abajoDeTodo(height))
            if (nuevo != y && ahora - ultimaCorrida >= CORRE_CADA_MS) { ultimaCorrida = ahora; correr(-signo.toFloat()) }
        } else x = (x + signo * cuanto).coerceIn(0f, width - 1f)
        invalidate()
    }

    private fun punto(accion: Int, bajo: Long, fuente: Int, tipo: Int, rueda: Float = 0f) {
        val ahora = SystemClock.uptimeMillis()
        val quien = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tipo })
        val donde = arrayOf(MotionEvent.PointerCoords().apply {
            x = this@PunteroWeb.x; y = this@PunteroWeb.y; pressure = 1f; size = 1f
            if (rueda != 0f) setAxisValue(MotionEvent.AXIS_VSCROLL, rueda)
        })
        val ev = MotionEvent.obtain(bajo, ahora, accion, 1, quien, donde, 0, 0, 1f, 1f, 0, 0, fuente, 0)
        if (accion == MotionEvent.ACTION_SCROLL) web.dispatchGenericMotionEvent(ev) else web.dispatchTouchEvent(ev)
        ev.recycle()
    }

    /** Como la rueda del mouse: corre también lo que se mueve adentro de la página. */
    private fun correr(rueda: Float) = punto(MotionEvent.ACTION_SCROLL, SystemClock.uptimeMillis(), InputDevice.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE, rueda)

    private fun tocar() {
        val bajo = SystemClock.uptimeMillis()
        web.requestFocus()
        punto(MotionEvent.ACTION_DOWN, bajo, InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_FINGER)
        postDelayed({ punto(MotionEvent.ACTION_UP, bajo, InputDevice.SOURCE_TOUCHSCREEN, MotionEvent.TOOL_TYPE_FINGER) }, 60)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(dp, dp)
        canvas.drawPath(flecha, borde)
        canvas.drawPath(flecha, relleno)
        canvas.restore()
    }

    private companion object {
        const val PASO_DP = 10f
        const val ESPERA_MS = 180L
        const val CORRE_CADA_MS = 90L
    }
}
