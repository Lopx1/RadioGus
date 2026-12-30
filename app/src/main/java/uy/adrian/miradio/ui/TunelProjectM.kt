package uy.adrian.miradio.ui

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import uy.adrian.miradio.audio.Espectro
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Túnel con projectM (el MilkDrop libre, LGPL-2.1): presets elegidos en assets/tunel/presets que rotan
 * cada ~90 s con transición suave, y la onda de lo que suena AHORA por el parlante (Espectro.ondaAhora).
 * Si no hay OpenGL ES 3 o projectM no arranca, SalvaTunel usa el túnel dibujado a mano.
 */

private const val TAG = "MiRadioTunel"
private const val SEGUNDOS_POR_PRESET = 90
private const val SEGUNDOS_TRANSICION = 7

/** Las funciones de libmiradio_tunel.so (app/src/main/cpp/tunel_jni.cpp). Llamar solo desde el hilo de GL. */
internal object TunelNativo {
    /** Si la biblioteca cargó. */
    val cargada: Boolean by lazy {
        try {
            System.loadLibrary("miradio_tunel"); true
        } catch (t: Throwable) {
            Log.w(TAG, "Sin libmiradio_tunel", t); false
        }
    }

    /** Si ya falló una vez en esta ejecución: no se insiste, va el túnel dibujado. */
    @Volatile var fallo = false

    fun disponible(context: Context): Boolean {
        if (fallo) return false
        val am = context.getSystemService(ActivityManager::class.java) ?: return false
        return am.deviceConfigurationInfo.reqGlEsVersion >= 0x30000 && cargada
    }

    @JvmStatic external fun crear(
        ancho: Int, alto: Int, texturas: String, mallaAncho: Int, mallaAlto: Int, fps: Int,
        segundosPorPreset: Int, segundosTransicion: Int,
    ): Long
    @JvmStatic external fun agregarPreset(h: Long, nombre: String, datos: String)
    @JvmStatic external fun empezar(h: Long, primero: Int)
    @JvmStatic external fun tamano(h: Long, ancho: Int, alto: Int)
    @JvmStatic external fun pcm(h: Long, muestras: FloatArray, cuantas: Int)
    @JvmStatic external fun cuadro(h: Long): Int
    @JvmStatic external fun destruir(h: Long)
}

/** Copia las texturas de assets a archivos (projectM las busca en carpetas). Devuelve la carpeta. */
private fun texturasEnDisco(context: Context): File {
    val dir = File(context.filesDir, "tunel/texturas")
    val nombres = context.assets.list("tunel/texturas").orEmpty()
    dir.mkdirs()
    for (n in nombres) {
        val f = File(dir, n)
        if (f.exists() && f.length() > 0) continue
        context.assets.open("tunel/texturas/$n").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    }
    return dir
}

/**
 * Presets a usar: los de assets, salvo que haya .milk en la carpeta de pruebas
 * (Android/data/uy.adrian.miradio/files/tunel_prueba, solo se llena por adb para elegir presets).
 */
private fun leerPresets(context: Context): Pair<List<Pair<String, String>>, File?> {
    val prueba = context.getExternalFilesDir(null)?.let { File(it, "tunel_prueba") }
    val dePrueba = prueba?.listFiles { f -> f.name.endsWith(".milk") }?.sortedBy { it.name }.orEmpty()
    if (dePrueba.isNotEmpty()) {
        Log.i(TAG, "Usando ${dePrueba.size} presets de prueba")
        return dePrueba.map { it.name to conAvanceAdelante(it.readText(Charsets.ISO_8859_1)) } to prueba
    }
    val nombres = context.assets.list("tunel/presets").orEmpty().filter { it.endsWith(".milk") }.shuffled()
    return nombres.map { n ->
        n to conAvanceAdelante(context.assets.open("tunel/presets/$n").use { it.readBytes().toString(Charsets.ISO_8859_1) })
    } to null
}

/** En pruebas, cuánto dura cada preset (segundos.txt en la carpeta de pruebas; 20 si no está). */
private fun segundosDePrueba(dir: File): Int =
    File(dir, "segundos.txt").takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull()?.coerceIn(2, 600) ?: 20

private class RenderTunel(
    private val context: Context,
    private val tele: Boolean,
    private val alFallar: () -> Unit,
) : GLSurfaceView.Renderer {
    private var h = 0L
    private var cuantosPresets = 0
    private val onda = FloatArray(2048)
    private val silencio = FloatArray(735)
    private val fin = LongArray(1)
    private var desde = -1L
    private var cuadros = 0
    private var desdeMedida = 0L
    private var fallado = false
    private var ultimoCuadro = 0L
    private var nanosDibujando = 0L
    private var sumaOnda = 0.0
    private var muestrasOnda = 0

    private fun fallar(motivo: String) {
        if (fallado) return
        fallado = true
        Log.w(TAG, "projectM no anda ($motivo): vuelve el túnel dibujado")
        TunelNativo.fallo = true
        Handler(Looper.getMainLooper()).post(alFallar)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Si se perdió el contexto, lo viejo ya no existe en la GPU: se suelta y se arranca de nuevo
        if (h != 0L) { TunelNativo.destruir(h); h = 0L }
        try {
            val (presets, prueba) = leerPresets(context)
            if (presets.isEmpty()) { fallar("sin presets"); return }
            val texturas = texturasEnDisco(context)
            // En pruebas las texturas que hagan falta se suben por adb a la misma carpeta
            val rutas = prueba?.absolutePath ?: texturas.absolutePath
            val malla = if (tele) 32 to 24 else 48 to 36
            h = TunelNativo.crear(
                1, 1, rutas, malla.first, malla.second, if (tele) 30 else 60,
                if (prueba != null) segundosDePrueba(prueba) else SEGUNDOS_POR_PRESET,
                if (prueba != null) 1 else SEGUNDOS_TRANSICION,
            )
            if (h == 0L) { fallar("no se creó"); return }
            for ((nombre, datos) in presets) TunelNativo.agregarPreset(h, nombre, datos)
            cuantosPresets = presets.size
            TunelNativo.empezar(h, 0)
            desdeMedida = SystemClock.uptimeMillis()
            cuadros = 0
        } catch (t: Throwable) {
            Log.w(TAG, "Error al crear projectM", t)
            fallar(t.javaClass.simpleName)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        if (h != 0L) TunelNativo.tamano(h, width, height)
        Log.i(TAG, "Superficie ${width}x$height")
    }

    override fun onDrawFrame(gl: GL10?) {
        if (h == 0L) return
        // En la tele, 30 cuadros por segundo: alcanza para que se vea fluido y el Chromecast no se agita
        if (tele) {
            val falta = 33L - (SystemClock.uptimeMillis() - ultimoCuadro)
            if (falta in 1L..33L) SystemClock.sleep(falta)
            ultimoCuadro = SystemClock.uptimeMillis()
        }
        // La onda de lo que suena ahora; sin sonido, silencio (si no, projectM repite la última)
        val ahora = SystemClock.uptimeMillis()
        val n = Espectro.ondaAhora(onda, desde, ahora, fin)
        if (fin[0] < 0) {
            desde = -1L
            TunelNativo.pcm(h, silencio, silencio.size)
        } else {
            desde = fin[0]
            if (n > 0) {
                TunelNativo.pcm(h, onda, n)
                for (i in 0 until n) sumaOnda += onda[i] * onda[i]
                muestrasOnda += n
            }
        }
        val antesDeDibujar = SystemClock.elapsedRealtimeNanos()
        val fallas = TunelNativo.cuadro(h)
        nanosDibujando += SystemClock.elapsedRealtimeNanos() - antesDeDibujar
        if (fallas >= cuantosPresets) fallar("fallaron todos los presets")
        cuadros++
        if (ahora - desdeMedida >= 10_000L) {
            val rms = if (muestrasOnda > 0) kotlin.math.sqrt(sumaOnda / muestrasOnda) else 0.0
            Log.i(TAG, "fps %.1f (dibujar %.1f ms, onda %.3f)".format(cuadros * 1000f / (ahora - desdeMedida), nanosDibujando / 1e6f / cuadros, rms))
            sumaOnda = 0.0
            muestrasOnda = 0
            nanosDibujando = 0L
            cuadros = 0
            desdeMedida = ahora
        }
    }

    /** Suelta projectM (desde el hilo de GL, con el contexto todavía vivo). */
    fun liberar() {
        if (h != 0L) { TunelNativo.destruir(h); h = 0L }
    }
}

/** Suelta projectM al salir de la pantalla: después de super el hilo de GL ya terminó y quedaría en memoria. */
private class VistaTunel(context: Context, private val renderer: RenderTunel) : GLSurfaceView(context) {
    override fun onDetachedFromWindow() {
        // Si el hilo de GL no responde rápido, se sigue igual
        val listo = CountDownLatch(1)
        queueEvent { renderer.liberar(); listo.countDown() }
        listo.await(700, TimeUnit.MILLISECONDS)
        super.onDetachedFromWindow()
    }
}

/**
 * El túnel de projectM a pantalla completa. En la tele se dibuja a menos resolución (lado largo 960)
 * y la pantalla lo estira: la GPU del Chromecast es floja y así pasa los 30 cuadros por segundo.
 * Se pausa cuando la app no está a la vista.
 */
@Composable
internal fun TunelGL(modifier: Modifier, alFallar: () -> Unit) {
    val context = LocalContext.current
    val tele = remember { ControlRemoto.sinTactil(context) }
    val alFallarAhora by rememberUpdatedState(alFallar)
    val lado = if (tele) 960 else 1280
    val renderer = remember { RenderTunel(context.applicationContext, tele) { alFallarAhora() } }
    val vista = remember {
        VistaTunel(context, renderer).apply {
            setEGLContextClientVersion(3)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
                val w = r - l
                val alto = b - t
                if (w <= 0 || alto <= 0) return@addOnLayoutChangeListener
                val k = minOf(1f, lado.toFloat() / max(w, alto))
                (v as GLSurfaceView).holder.setFixedSize((w * k).roundToInt(), (alto * k).roundToInt())
            }
        }
    }
    // La onda solo se guarda mientras el túnel está a la vista
    DisposableEffect(Unit) {
        Espectro.conOnda = true
        onDispose { Espectro.conOnda = false }
    }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> vista.onPause()
                Lifecycle.Event.ON_RESUME -> vista.onResume()
                else -> {}
            }
        }
        ciclo.addObserver(obs)
        onDispose { ciclo.removeObserver(obs) }
    }
    AndroidView(
        factory = { vista },
        modifier = modifier,
    )
}
