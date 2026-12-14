package uy.adrian.miradio.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import android.graphics.Canvas as LienzoAndroid
import android.graphics.Color as ColorAndroid
import android.graphics.Path as CaminoAndroid

/*
 * Túnel: al estilo de "Ambience" del Windows Media Player de Windows XP. Se dibuja en una imagen chica que
 * se realimenta: en cada cuadro la imagen anterior se vuelve a pintar deformada con una malla (más grande
 * desde el punto de fuga, con un remolino que gira más en los bordes y anillos que ondulan), un poco
 * apagada y teñida del color del momento; encima, en el centro, se agregan cosas nuevas: una mancha
 * blanca que estalla con los graves, rayos finos y lazos blancos que al agrandarse dejan estelas curvas.
 * Con cada golpe de la música el túnel da un saltito (se abre y se vuelve a cerrar, como un resorte).
 */

/** Cuadros "de referencia" por segundo: todo lo que cambia por cuadro se escala con el tiempo real. */
private const val TUNEL_REF_FPS = 30f

/** Lado de las celdas de la grilla de la deformación, en píxeles de la imagen chica. */
private const val CELDA = 8

/**
 * El motor del túnel. Trabaja en otro hilo: la imagen anterior está en [previo] (píxeles ARGB), se deforma
 * a mano en [nuevo] (más rápido que drawBitmapMesh, que en el Chromecast tardaba 16 ms) y lo nuevo se
 * dibuja encima con un Canvas común. Tres imágenes que se turnan: la que se muestra nunca es la que se
 * está dibujando.
 */
internal class MotorTunel(val ancho: Int, val alto: Int) {
    private val imagenes = Array(3) { Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888) }
    private val lienzos = imagenes.map { LienzoAndroid(it) }
    private val paraCompose: List<ImageBitmap> = imagenes.map { it.asImageBitmap() }
    @Volatile private var actual = 0

    /** Cambia en cada paso: leerlo al dibujar hace que se redibuje. */
    var cuadro by mutableLongStateOf(0L)
    val imagen: ImageBitmap get() = paraCompose[actual]

    private var previo = IntArray(ancho * alto) { ColorAndroid.BLACK }
    private var nuevo = IntArray(ancho * alto)

    // Grilla de la deformación: para cada nudo, de dónde (en la imagen anterior) sale ese punto
    private val nx = ancho / CELDA + 1
    private val ny = alto / CELDA + 1
    private val grillaX = FloatArray(nx * ny)
    private val grillaY = FloatArray(nx * ny)
    private val filaX = FloatArray(nx)
    private val filaY = FloatArray(nx)

    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
    private val camino = CaminoAndroid()
    private val azar = Random(1977)
    private val col = FloatArray(3)

    // Estado de la música
    private var promedioGraves = 0.15f
    private var resorte = 0f
    private var resorteVel = 0f
    private var destello = 0f
    private var ultimoGolpe = -10.0
    private var ultimoLazo = -10.0
    private var pasos = 0L

    /**
     * Un paso: [t] en segundos, [dt] lo que pasó desde el anterior. [fx] y [fy] (0..1) son el punto de fuga.
     * [sentido] 1 o -1 cambia para qué lado gira el remolino.
     */
    fun paso(t: Double, dt: Float, graves: Float, medios: Float, agudos: Float, fx: Float, fy: Float, sentido: Float) {
        val f = (dt * TUNEL_REF_FPS).coerceIn(0.2f, 3f)
        val w = ancho.toFloat()
        val h = alto.toFloat()
        val menor = minOf(w, h)
        val cx = fx * w
        val cy = fy * h
        val tf = t.toFloat()

        // Golpes: los graves contra su propio promedio de los últimos segundos
        promedioGraves += (graves - promedioGraves) * (dt * 1.2f).coerceAtMost(1f)
        val golpe = graves > promedioGraves * 1.2f + 0.05f && t - ultimoGolpe > 0.22
        if (golpe) {
            ultimoGolpe = t
            val fuerza = ((graves - promedioGraves) * 3f).coerceIn(0.35f, 1f)
            resorteVel += 15f * fuerza
            if (graves > promedioGraves * 1.45f + 0.1f) destello = maxOf(destello, fuerza)
        }
        // Resorte: el golpe lo abre, se pasa un poco para el otro lado (se cierra) y se calma
        val sub = dt / 4f
        repeat(4) {
            val acel = -110f * resorte - 9f * resorteVel
            resorteVel += acel * sub
            resorte += resorteVel * sub
        }
        destello *= exp(-dt * 7f)

        // Color del momento: va y viene despacio entre rojo, rosa, magenta, violeta y azul (unos 5 minutos)
        hsvARgb((300.0 + 65.0 * cos(2 * PI * t / 300.0)).toFloat(), 0.9f, 1f, col)

        // 1) Lo anterior, deformado: más grande desde el punto de fuga, con remolino y bordes que ondulan
        val radioRef = 0.5f * maxOf(w, h)
        val zoom = 0.024f + 0.012f * medios + (0.028f * resorte).coerceAtLeast(-0.016f)
        val giro = 0.012f * sentido * (0.25f + 0.75f * sin(t * 0.13).toFloat())
        val ondaA = 0.012f + 0.016f * agudos
        var k = 0
        for (gy in 0 until ny) {
            val y = (gy * CELDA).toFloat()
            for (gx in 0 until nx) {
                val x = (gx * CELDA).toFloat()
                val rx = x - cx
                val ry = y - cy
                val r = sqrt(rx * rx + ry * ry) / radioRef
                val th = atan2(ry, rx)
                // Pétalos y anillos que ondulan más cuanto más lejos del centro
                val onda = ondaA * r * (sin(5f * th + 1.3f * tf) + 0.8f * sin(8f * r - 2.4f * tf + 2f * th))
                val z = 1f + f * (zoom + onda)
                // Remolino: gira más lejos del centro (las estelas quedan curvas)
                val phi = -f * giro * (0.4f + 1.8f * r)
                val c = cos(phi)
                val s = sin(phi)
                val ux = rx / z
                val uy = ry / z
                grillaX[k] = cx + ux * c - uy * s
                grillaY[k] = cy + ux * s + uy * c
                k++
            }
        }
        // Se apaga y se tiñe: lo blanco del centro, al alejarse, se vuelve del color del momento
        val apagado = 0.981f.pow(f)
        val tinte = (0.06f * f).coerceAtMost(0.6f)
        val mr = (256f * apagado * (1f - tinte * (1f - col[0]))).toInt()
        val mg = (256f * apagado * (1f - tinte * (1f - col[1]))).toInt()
        val mb = (256f * apagado * (1f - tinte * (1f - col[2]))).toInt()
        deformar(mr, mg, mb)

        val indice = (actual + 1) % 3
        val imagen = imagenes[indice]
        val lienzo = lienzos[indice]
        imagen.setPixels(nuevo, 0, ancho, 0, 0, ancho, alto)

        // 2) Resplandor del color del momento alrededor del centro: con el avance llena todo de color
        val abierto = resorte.coerceIn(-0.4f, 1.2f)
        val rResplandor = menor * (0.20f + 0.10f * graves + 0.08f * abierto.coerceAtLeast(0f))
        pincel.style = Paint.Style.FILL
        pincel.shader = RadialGradient(
            cx, cy, rResplandor,
            intArrayOf(conAlfa(colorDe(col, 0.3f), 0.10f + 0.15f * graves), conAlfa(colorDe(col), 0.05f + 0.07f * graves), 0),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        lienzo.drawCircle(cx, cy, rResplandor, pincel)

        // 3) Destello en los golpes fuertes
        if (destello > 0.03f) {
            val radio = menor * (0.25f + 0.35f * destello)
            pincel.shader = RadialGradient(
                cx, cy, radio,
                intArrayOf(conAlfa(ColorAndroid.WHITE, 0.6f * destello), conAlfa(colorDe(col, 0.4f), 0.35f * destello), 0),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
            )
            lienzo.drawCircle(cx, cy, radio, pincel)
        }
        pincel.shader = null

        // 4) Rayos finos que salen del centro (con el avance quedan como estelas rectas)
        val rMancha = menor * (0.07f + 0.11f * graves + 0.07f * abierto.coerceAtLeast(0f))
        val cuantos = ((4f + 10f * medios + 8f * abierto.coerceAtLeast(0f)) * f).toInt().coerceAtLeast(1)
        pincel.style = Paint.Style.STROKE
        pincel.strokeCap = Paint.Cap.ROUND
        for (i in 0 until cuantos) {
            val ang = azar.nextFloat() * 2f * PI.toFloat()
            val largo = menor * (0.10f + azar.nextFloat() * (0.20f + 0.35f * medios))
            val r0 = rMancha * (0.3f + 0.5f * azar.nextFloat())
            pincel.strokeWidth = 0.7f + 1.3f * azar.nextFloat()
            pincel.color = conAlfa(if (azar.nextFloat() < 0.3f) ColorAndroid.WHITE else colorDe(col, 0.25f + 0.5f * azar.nextFloat()), 0.3f + 0.6f * azar.nextFloat())
            val cA = cos(ang)
            val sA = sin(ang)
            lienzo.drawLine(cx + cA * r0, cy + sA * r0, cx + cA * (r0 + largo), cy + sA * (r0 + largo), pincel)
        }

        // 5) Lazos blancos: aparecen con los golpes (y de vez en cuando) y al agrandarse dejan estelas curvas
        if ((golpe && t - ultimoLazo > 0.25) || t - ultimoLazo > 0.5 + 0.5 * azar.nextFloat()) {
            ultimoLazo = t
            lazo(lienzo, cx, cy, menor * (0.10f + 0.16f * azar.nextFloat() + 0.12f * agudos), colorDe(col, 0.85f))
        }

        // 6) La mancha del centro: estalla con los graves, blanca en el medio y del color del momento afuera
        camino.rewind()
        val puntas = 30
        val giroMancha = tf * 0.7f * sentido
        for (i in 0 until puntas) {
            val a = giroMancha + i * 2f * PI.toFloat() / puntas
            // Borde de salpicadura: lóbulos que cambian despacio y puntas al azar
            val lobulo = 0.75f + 0.25f * sin(3f * a + 1.7f * tf) * sin(5f * a - 1.1f * tf)
            val rr = rMancha * lobulo * (if (i % 2 == 0) 0.8f + 0.6f * azar.nextFloat() else 0.45f + 0.25f * azar.nextFloat())
            val px = cx + cos(a) * rr
            val py = cy + sin(a) * rr
            if (i == 0) camino.moveTo(px, py) else camino.lineTo(px, py)
        }
        camino.close()
        pincel.style = Paint.Style.FILL
        pincel.color = ColorAndroid.WHITE
        pincel.shader = RadialGradient(
            cx, cy, rMancha * 1.4f,
            intArrayOf(ColorAndroid.WHITE, conAlfa(ColorAndroid.WHITE, 0.9f), conAlfa(colorDe(col, 0.5f), 0.5f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        lienzo.drawPath(camino, pincel)
        pincel.shader = null

        // Lo dibujado queda para el paso que viene
        imagen.getPixels(nuevo, 0, ancho, 0, 0, ancho, alto)
        val cambio = previo
        previo = nuevo
        nuevo = cambio
        actual = indice
        pasos++
        cuadro = pasos
    }

    /**
     * [nuevo] = [previo] deformado según la grilla (cada píxel toma el color de su punto de origen, mezclando
     * los cuatro vecinos) y multiplicado por [mr], [mg], [mb] (256 = igual). Afuera de la imagen, negro.
     */
    private fun deformar(mr: Int, mg: Int, mb: Int) {
        val src = previo
        val dst = nuevo
        val w = ancho
        val h = alto
        val maxX = (w - 1) shl 8
        val maxY = (h - 1) shl 8
        for (y in 0 until h) {
            val gy = y / CELDA
            val fy = (y % CELDA) / CELDA.toFloat()
            val gy1 = minOf(gy + 1, ny - 1)
            for (gx in 0 until nx) {
                val a = gy * nx + gx
                val b = gy1 * nx + gx
                filaX[gx] = grillaX[a] + (grillaX[b] - grillaX[a]) * fy
                filaY[gx] = grillaY[a] + (grillaY[b] - grillaY[a]) * fy
            }
            var o = y * w
            for (gx in 0 until nx - 1) {
                // Dentro de la celda, el origen avanza parejo: en punto fijo (8 bits de fracción)
                var u = (filaX[gx] * 256f).toInt()
                var v = (filaY[gx] * 256f).toInt()
                val du = ((filaX[gx + 1] - filaX[gx]) * 256f / CELDA).toInt()
                val dv = ((filaY[gx + 1] - filaY[gx]) * 256f / CELDA).toInt()
                for (i in 0 until CELDA) {
                    if (u < 0 || v < 0 || u >= maxX || v >= maxY) {
                        dst[o] = -0x1000000
                    } else {
                        val x0 = u shr 8
                        val y0 = v shr 8
                        val ax = u and 255
                        val ay = v and 255
                        val i0 = y0 * w + x0
                        val p00 = src[i0]
                        val p10 = src[i0 + 1]
                        val p01 = src[i0 + w]
                        val p11 = src[i0 + w + 1]
                        val bx = 256 - ax
                        val rbA = (((p00 and 0xFF00FF) * bx + (p10 and 0xFF00FF) * ax) ushr 8) and 0xFF00FF
                        val gA = (((p00 and 0xFF00) * bx + (p10 and 0xFF00) * ax) ushr 8) and 0xFF00
                        val rbB = (((p01 and 0xFF00FF) * bx + (p11 and 0xFF00FF) * ax) ushr 8) and 0xFF00FF
                        val gB = (((p01 and 0xFF00) * bx + (p11 and 0xFF00) * ax) ushr 8) and 0xFF00
                        val by = 256 - ay
                        val rb = ((rbA * by + rbB * ay) ushr 8) and 0xFF00FF
                        val g = ((gA * by + gB * ay) ushr 8) and 0xFF00
                        val r = ((rb ushr 16) * mr) shr 8
                        val gg = ((g ushr 8) * mg) shr 8
                        val bb = ((rb and 255) * mb) shr 8
                        dst[o] = -0x1000000 or (minOf(r, 255) shl 16) or (minOf(gg, 255) shl 8) or minOf(bb, 255)
                    }
                    o++
                    u += du
                    v += dv
                }
            }
        }
    }

/** Un lazo de línea fina (curva cerrada que se dobla sobre sí misma), corrido un poco del centro. */
    private fun lazo(lienzo: LienzoAndroid, cx: Float, cy: Float, radio: Float, color: Int) {
        val a = 1 + azar.nextInt(3)
        val b = a + 1 + azar.nextInt(2)
        val fase = azar.nextFloat() * 6.28f
        val estira = 0.5f + 0.6f * azar.nextFloat()
        val giro = azar.nextFloat() * 6.28f
        val corre = radio * 0.25f
        val ox = cx + (azar.nextFloat() - 0.5f) * corre
        val oy = cy + (azar.nextFloat() - 0.5f) * corre
        camino.rewind()
        val n = 120
        for (j in 0..n) {
            val u = j * 2f * PI.toFloat() / n
            val lx = radio * sin(a * u + fase)
            val ly = radio * estira * sin(b * u)
            val px = ox + lx * cos(giro) - ly * sin(giro)
            val py = oy + lx * sin(giro) + ly * cos(giro)
            if (j == 0) camino.moveTo(px, py) else camino.lineTo(px, py)
        }
        pincel.style = Paint.Style.STROKE
        pincel.strokeJoin = Paint.Join.ROUND
        pincel.strokeWidth = 1.6f
        pincel.color = conAlfa(color, 0.95f)
        lienzo.drawPath(camino, pincel)
    }
}

/** Color con la transparencia [alfa] (0..1). */
private fun conAlfa(color: Int, alfa: Float): Int =
    ColorAndroid.argb((alfa.coerceIn(0f, 1f) * 255).toInt(), ColorAndroid.red(color), ColorAndroid.green(color), ColorAndroid.blue(color))

/** El color [rgb] (0..1) mezclado con blanco en [blanco] (0 = el color puro). */
private fun colorDe(rgb: FloatArray, blanco: Float = 0f): Int {
    fun c(x: Float) = ((x + (1f - x) * blanco).coerceIn(0f, 1f) * 255).toInt()
    return ColorAndroid.rgb(c(rgb[0]), c(rgb[1]), c(rgb[2]))
}

/** Tono (0..360), saturación y valor a rojo, verde y azul (0..1) en [salida]. */
internal fun hsvARgb(tono: Float, sat: Float, valor: Float, salida: FloatArray) {
    val h = ((tono % 360f) + 360f) % 360f / 60f
    val i = h.toInt()
    val f = h - i
    val p = valor * (1f - sat)
    val q = valor * (1f - sat * f)
    val u = valor * (1f - sat * (1f - f))
    val (r, g, b) = when (i) {
        0 -> Triple(valor, u, p)
        1 -> Triple(q, valor, p)
        2 -> Triple(p, valor, u)
        3 -> Triple(p, q, valor)
        4 -> Triple(u, p, valor)
        else -> Triple(valor, p, q)
    }
    salida[0] = r; salida[1] = g; salida[2] = b
}

/**
 * Punto de fuga del túnel (0..1) en el instante [t]: pasea despacio para que el centro brillante nunca
 * quede quieto en el mismo lugar de la pantalla. [amplitud] es cuánto se aleja del medio.
 */
fun puntoDeFuga(t: Double, amplitud: Float): Punto {
    val x = 0.5f + amplitud * sin(2 * PI * t / 41.0).toFloat() * (0.75f + 0.25f * sin(2 * PI * t / 157.0).toFloat())
    val y = 0.5f + amplitud * 0.8f * sin(2 * PI * t / 29.0 + 1.0).toFloat()
    return Punto(x, y)
}

/**
 * El túnel a pantalla completa con la hora, el clima y la radio encima. Se dibuja en una imagen chica
 * (384 de lado largo) y se estira: lo borroso es parte del estilo y así anda fluido en un Chromecast.
 * El punto de fuga pasea siempre (el centro blanco es lo que más quemaría la pantalla); en "si" un poco menos.
 */
@Composable
internal fun SalvaTunel(c: Contenido, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    val context = LocalContext.current
    // projectM (TunelProjectM.kt) si hay OpenGL ES 3 y arranca; si no, el túnel dibujado de siempre
    var conProjectM by remember { mutableStateOf(TunelNativo.disponible(context)) }
    if (!conProjectM) {
        SalvaTunelDibujado(c, movimiento, variante, tiempo)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // projectM ya se mueve solo: no hace falta pasear nada; la hora va abajo o recorre en "movimiento"
        TunelGL(Modifier.fillMaxSize()) { conProjectM = false }
        val horizontal = maxWidth >= maxHeight
        val k = escalaChica(maxWidth.value, maxHeight.value)
        val mod = if (movimiento) Modifier.recorrer(Recorrido.LISSAJOUS, tiempo)
        else Modifier.align(Alignment.BottomCenter).padding(bottom = (14f * k).dp)
        BloqueChico(c, k, horizontal, mod)
    }
}

/** El túnel dibujado a mano (respaldo si projectM no puede andar). */
@Composable
private fun SalvaTunelDibujado(c: Contenido, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    val v = rememberNiveles()
    val sentido by rememberUpdatedState(if (variante % 2 == 0) 1f else -1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontal = maxWidth >= maxHeight
        val motor = remember(horizontal) { if (horizontal) MotorTunel(384, 216) else MotorTunel(216, 384) }
        // El centro blanco es lo que más quema: pasea siempre, en "si" un poco menos
        val amplitud = if (movimiento) 0.17f else 0.12f
        // El motor corre en otro hilo, a unos 60 pasos por segundo; la pantalla muestra el último listo
        LaunchedEffect(motor, amplitud) {
            withContext(Dispatchers.Default) {
                val inicio = System.nanoTime()
                var antes = inicio
                while (isActive) {
                    val ahora = System.nanoTime()
                    val dt = ((ahora - antes) / 1e9f).coerceIn(0.001f, 0.1f)
                    antes = ahora
                    val n = v.alto
                    val graves = (n[0] + n[1] + n[2] + n[3]) / 4f
                    var medios = 0f
                    for (i in 4..9) medios += n[i]
                    var agudos = 0f
                    for (i in 10..15) agudos += n[i]
                    val t = (ahora - inicio) / 1e9
                    val fuga = puntoDeFuga(t, amplitud)
                    motor.paso(
                        t, dt, graves.coerceIn(0f, 1f), (medios / 6f).coerceIn(0f, 1f), (agudos / 6f).coerceIn(0f, 1f),
                        fuga.x, fuga.y, sentido,
                    )
                    val tardo = (System.nanoTime() - ahora) / 1_000_000L
                    delay((16L - tardo).coerceAtLeast(2L))
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (motor.cuadro < 0L) return@Canvas
            drawImage(
                motor.imagen, srcOffset = IntOffset.Zero, srcSize = IntSize(motor.ancho, motor.alto),
                dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.Low,
            )
        }
        val k = escalaChica(maxWidth.value, maxHeight.value)
        val mod = if (movimiento) Modifier.recorrer(Recorrido.LISSAJOUS, tiempo)
        else Modifier.align(Alignment.BottomCenter).padding(bottom = (14f * k).dp)
        BloqueChico(c, k, horizontal, mod)
    }
}
