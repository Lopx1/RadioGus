package uy.adrian.miradio.ui

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import uy.adrian.miradio.audio.Espectro
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import android.graphics.Canvas as LienzoAndroid
import android.graphics.Color as ColorAndroid
import android.graphics.Path as CaminoAndroid

/*
 * Ondas: el mismo espectro que las barras de la radio clásica, dibujado como una cinta de hilos finos y
 * brillantes. A lo ancho van las 16 zonas del sonido (graves a la izquierda, agudos a la derecha) unidas con
 * una curva suave. La línea quieta está en el medio: en cada zona la cinta sube cuando esa zona suena más
 * fuerte que en los últimos segundos y baja cuando suena menos, así oscila alrededor del medio. Cada hilo es
 * la misma curva un instante antes (lo último de medio segundo), un poco más abajo y más tenue: así la cinta
 * tiene volumen y los hilos se cruzan solos cuando la onda cambia de dirección.
 *
 * Los hilos se dibujan como líneas de un píxel (la placa de video las hace muy rápido; con líneas gruesas
 * el Chromecast tardaba casi un segundo por cuadro). El resplandor sale de una imagen chica dibujada en
 * otro hilo con los hilos más nuevos, estirada debajo: al estirarla queda borrosa, como un brillo.
 */

/** Cuántos hilos (fotos de la curva) tiene la cinta y cada cuánto se saca una foto (segundos). */
private const val FOTOS = 24
private const val CADA_FOTO = 0.022f

/** Muestras de la curva entre zona y zona. */
private const val MUESTRAS_POR_TRAMO = 8

/** Colores a lo ancho: rojo y naranja en los graves, violeta y azul en los medios, magenta y rojo en los agudos. */
// En las puntas se apagan del todo: la cinta se afina y desaparece en los bordes
private val COLORES = listOf(
    Color(0x00FF6A1E), Color(0xFFFF6A1E), Color(0xFFFF2D3A), Color(0xFFB03CFF), Color(0xFF4A5CFF), Color(0xFF8A3CFF),
    Color(0xFFE0309A), Color(0xFFFF2D55), Color(0x00FF2D55),
)
private val PARADAS_COLOR = floatArrayOf(0f, 0.07f, 0.16f, 0.36f, 0.5f, 0.64f, 0.84f, 0.93f, 1f)

/**
 * La curva y su historia. Por zona: el promedio de los últimos segundos, el desvío de ahora respecto de ese
 * promedio (suavizado apenas, para que no tiemble) y las últimas fotos del desvío.
 */
internal class Cinta {
    private val n = Espectro.BARRAS
    private val promedio = FloatArray(n) { 0.3f }
    private val desvio = FloatArray(n)
    private val fotos = Array(FOTOS) { FloatArray(n) }
    @Volatile private var cabeza = 0
    private var acumulado = 0f

    fun actualizar(niveles: FloatArray, dt: Float) {
        for (i in 0 until n) {
            val nivel = niveles[i]
            promedio[i] += (nivel - promedio[i]) * (dt / 3f).coerceAtMost(1f)
            desvio[i] += (nivel - promedio[i] - desvio[i]) * (dt / 0.06f).coerceAtMost(1f)
        }
        acumulado += dt
        if (acumulado >= CADA_FOTO) {
            acumulado = 0f
            val siguiente = (cabeza + 1) % FOTOS
            desvio.copyInto(fotos[siguiente])
            cabeza = siguiente
        }
    }

    /** La foto [k] (0 = la más nueva). */
    fun foto(k: Int): FloatArray = fotos[(cabeza - k + FOTOS) % FOTOS]
}

/**
 * Llena [ys] con la altura de la curva de [desv] a lo ancho ([ys].size muestras, ver [xDeMuestra]).
 * Puntos de control: 0 en cada borde y las 16 zonas entre el 6% y el 94% del ancho; Catmull-Rom entre ellos.
 * Cerca de los bordes se aplana suave. [escala]: píxeles por cada 1 de desvío (para arriba es negativo).
 */
internal fun curva(desv: FloatArray, centro: Float, escala: Float, limite: Float, ys: FloatArray) {
    val n = desv.size
    val tramos = n + 1
    fun control(j: Int): Float = if (j <= 0 || j >= n + 1) 0f else desv[j - 1]
    val total = ys.size - 1
    for (s in 0..total) {
        val g = s.toFloat() / total * tramos
        val j = minOf(g.toInt(), tramos - 1)
        val t = g - j
        val p0 = control(j - 1)
        val p1 = control(j)
        val p2 = control(j + 1)
        val p3 = control(j + 2)
        val t2 = t * t
        val v = 0.5f * (2f * p1 + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t2 * t)
        val u = xDeMuestra(s, total, tramos)
        val borde = (minOf(u, 1f - u) / 0.08f).coerceIn(0f, 1f)
        val apagado = borde * borde * (3f - 2f * borde)
        // Tope suave: los golpes muy grandes se achatan de a poco, sin quedar planos contra el límite
        val y = v * escala * apagado
        ys[s] = centro - y / (1f + abs(y) / limite)
    }
}

/** Posición a lo ancho (0..1) de la muestra [s] de [total]: las zonas van entre el 6% y el 94%. */
internal fun xDeMuestra(s: Int, total: Int, tramos: Int): Float {
    val g = s.toFloat() / total * tramos
    val j = minOf(g.toInt(), tramos - 1)
    val t = g - j
    fun borde(k: Int): Float = when {
        k <= 0 -> 0f
        k >= tramos -> 1f
        else -> 0.06f + 0.88f * (k - 1) / (tramos - 2)
    }
    return borde(j) + (borde(j + 1) - borde(j)) * t
}

/** Píxeles por cada 1 de desvío: un golpe común (desvío de 0,2 a 0,3) mueve la cinta un 15 a 25% del alto. */
private fun escalaDesvio(h: Float, w: Float, horizontal: Boolean) = (if (horizontal) h else w * 1.2f) * 1.1f

/** Corrimiento vertical entre un hilo y el siguiente (más viejo). */
private fun pasoHilos(h: Float) = h * 0.0045f

/** El resplandor: los hilos más nuevos en una imagen chica, en otro hilo. Tres imágenes que se turnan. */
internal class MotorBrillo(val ancho: Int, val alto: Int) {
    private val imagenes = Array(3) { Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888) }
    private val lienzos = imagenes.map { LienzoAndroid(it) }
    private val paraCompose: List<ImageBitmap> = imagenes.map { it.asImageBitmap() }
    @Volatile private var actual = 0
    var cuadro by mutableLongStateOf(0L)
    val imagen: ImageBitmap get() = paraCompose[actual]

    private val camino = CaminoAndroid()
    private val ys = FloatArray((Espectro.BARRAS + 1) * 4 + 1)
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0f
        val col = COLORES.map { c -> ColorAndroid.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()) }.toIntArray()
        shader = LinearGradient(0f, 0f, ancho.toFloat(), 0f, col, PARADAS_COLOR, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private var pasos = 0L

    fun paso(cinta: Cinta, cy: Float, horizontal: Boolean) {
        val indice = (actual + 1) % 3
        val lienzo = lienzos[indice]
        imagenes[indice].eraseColor(ColorAndroid.BLACK)
        val w = ancho.toFloat()
        val h = alto.toFloat()
        val escala = escalaDesvio(h, w, horizontal)
        val total = ys.size - 1
        for (k in 0 until FOTOS step 3) {
            curva(cinta.foto(k), h * cy + k * pasoHilos(h), escala, h * 0.42f, ys)
            camino.rewind()
            for (s in 0..total) {
                val x = xDeMuestra(s, total, Espectro.BARRAS + 1) * w
                if (s == 0) camino.moveTo(x, ys[s]) else camino.lineTo(x, ys[s])
            }
            pincel.alpha = (200 * (1f - k / FOTOS.toFloat())).toInt()
            lienzo.drawPath(camino, pincel)
        }
        actual = indice
        pasos++
        cuadro = pasos
    }
}

/**
 * Ondas a pantalla completa con la hora, el clima y la radio. En "si" la cinta queda centrada arriba del
 * bloque de la hora; en "movimiento" sube y baja despacio y el bloque recorre la pantalla.
 */
@Composable
internal fun SalvaOndas(c: Contenido, movimiento: Boolean, tiempo: () -> Double) {
    val v = rememberNiveles()
    val inicio = remember { System.nanoTime() }
    val cinta = remember { Cinta() }
    val ultimo = remember { LongArray(1) }
    val camino = remember { Path() }
    val ys = remember { FloatArray((Espectro.BARRAS + 1) * MUESTRAS_POR_TRAMO + 1) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontal = maxWidth >= maxHeight
        val anchoPx = constraints.maxWidth
        val altoPx = constraints.maxHeight
        // Altura del medio de la cinta (0..1) en el instante t
        val altura: (Float) -> Float = { t ->
            if (movimiento) 0.5f + 0.17f * sin(2 * PI * t / SALVA_PERIODO_Y).toFloat()
            else if (horizontal) 0.44f else 0.42f
        }
        val brillo = remember(anchoPx, altoPx) { MotorBrillo(maxOf(2, anchoPx / 6), maxOf(2, altoPx / 6)) }
        LaunchedEffect(brillo, movimiento, horizontal) {
            withContext(Dispatchers.Default) {
                while (isActive) {
                    val ahora = System.nanoTime()
                    brillo.paso(cinta, altura(((ahora - inicio) / 1e9).toFloat()), horizontal)
                    val tardo = (System.nanoTime() - ahora) / 1_000_000L
                    delay((33L - tardo).coerceAtLeast(4L))
                }
            }
        }
        val pincel = remember(anchoPx) {
            Brush.horizontalGradient(*PARADAS_COLOR.zip(COLORES).toTypedArray(), startX = 0f, endX = anchoPx.toFloat())
        }
        Canvas(Modifier.fillMaxSize()) {
            val cuadro = v.cuadro // leer el cuadro hace que se redibuje en cada uno
            val dt = if (ultimo[0] == 0L) 0.016f else ((cuadro - ultimo[0]) / 1e9f).coerceIn(0f, 0.1f)
            ultimo[0] = cuadro
            // Lo que suena ahora por el parlante, zona por zona (lo mismo que mueve las barras)
            cinta.actualizar(v.objetivo, dt)
            val t = ((System.nanoTime() - inicio) / 1e9).toFloat()
            val w = size.width
            val h = size.height
            // Primero el resplandor borroso, después los hilos finos encima
            if (brillo.cuadro >= 0L) drawImage(
                brillo.imagen, srcOffset = IntOffset.Zero, srcSize = IntSize(brillo.ancho, brillo.alto),
                dstOffset = IntOffset.Zero, dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.Low,
            )
            val centro = h * altura(t)
            val escala = escalaDesvio(h, w, horizontal)
            val total = ys.size - 1
            val hilo = Stroke(width = Stroke.HairlineWidth)
            // Del más viejo (abajo, tenue) al más nuevo (arriba, fuerte)
            for (k in FOTOS - 1 downTo 0) {
                curva(cinta.foto(k), centro + k * pasoHilos(h), escala, h * 0.42f, ys)
                camino.rewind()
                for (s in 0..total) {
                    val x = xDeMuestra(s, total, Espectro.BARRAS + 1) * w
                    if (s == 0) camino.moveTo(x, ys[s]) else camino.lineTo(x, ys[s])
                }
                val fuerza = 1f - k / FOTOS.toFloat()
                drawPath(camino, pincel, alpha = 0.12f + 0.75f * fuerza * fuerza, style = hilo, blendMode = BlendMode.Plus)
                // El más nuevo, más grueso: dos líneas pegadas
                if (k == 0) translate(0f, 1f) {
                    drawPath(camino, pincel, alpha = 0.9f, style = hilo, blendMode = BlendMode.Plus)
                }
            }
        }
        val k = escalaChica(maxWidth.value, maxHeight.value)
        val mod = if (movimiento) Modifier.recorrer(Recorrido.LISSAJOUS, tiempo)
        else Modifier.align(Alignment.BottomCenter).padding(bottom = (14f * k).dp)
        BloqueChico(c, k, horizontal, mod)
    }
}
