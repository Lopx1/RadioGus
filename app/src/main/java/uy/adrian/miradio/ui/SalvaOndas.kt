package uy.adrian.miradio.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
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
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import android.graphics.Canvas as LienzoAndroid
import android.graphics.Path as CaminoAndroid

/*
 * Ondas, al estilo de la onda de Siri (iOS 9): varias curvas de colores, semitransparentes y superpuestas,
 * que se suman como luz (donde se cruzan se aclara). Cada curva es simétrica arriba y abajo de una línea
 * en el medio y está hecha de "campanas": un seno que corre (A * |sen(k x - fase)|) apagado por una
 * campana de Gauss alrededor de un centro. Cada campana nace, crece, se apaga y renace en otro lugar, así
 * el dibujo nunca se repite y se mueve a saltos suaves.
 *
 * Sigue la música como las barras: las 16 zonas se juntan en 4 grupos (graves, medios graves, medios
 * agudos y agudos) y cada grupo tiene 2 curvas de su color. Graves: campanas anchas y lentas, más bien a la
 * izquierda; agudos: finitas y rápidas, a la derecha; los medios en el medio, cada uno con su dispersión.
 * La altura de las curvas de un grupo es el nivel de ese grupo (suavizado apenas, con un empujón extra en
 * los golpes). Sin sonido queda una línea suave en el medio.
 *
 * Rendimiento (el Chromecast tiene una placa de video floja): el relleno se dibuja en otro hilo en una
 * imagen chica (un tercio) y otra más chica para el resplandor; estiradas quedan suaves. Encima van los
 * bordes de cada curva como líneas de un píxel, que la placa hace muy rápido.
 */

/** Grupos de zonas (de graves a agudos) y curvas por grupo. */
internal const val ONDAS_GRUPOS = 4
private const val CURVAS_POR_GRUPO = 2
private const val CAMPANAS_POR_CURVA = 2
internal const val ONDAS_CURVAS = ONDAS_GRUPOS * CURVAS_POR_GRUPO

/** Los agudos suenan más bajo que los graves: se les da un poco más de alto para que se vean parejos. */
private val GANANCIA = floatArrayOf(1f, 1.05f, 1.15f, 1.3f)

/** Muestras a lo ancho de cada curva. */
private const val MUESTRAS = 176

/** Colores por curva (dos por grupo): graves magenta y violeta, azules, cian y verde agua, amarillo y naranja. */
private val COLORES = listOf(
    Color(0xFFFF2BD0), Color(0xFF9A4BFF),
    Color(0xFF2E62FF), Color(0xFF38A6FF),
    Color(0xFF14E4FF), Color(0xFF2BFFB4),
    Color(0xFFFFD320), Color(0xFFFF8E2A),
)

/** Qué zonas (de las 16) van a cada grupo: partes iguales de graves a agudos. */
internal fun zonasDeGrupo(g: Int, zonas: Int = Espectro.BARRAS, grupos: Int = ONDAS_GRUPOS): IntRange {
    val desde = g * zonas / grupos
    val hasta = (g + 1) * zonas / grupos - 1
    return desde..hasta
}

/** Nivel de cada grupo: el promedio de sus zonas tirando al más fuerte (para que un golpe en una zona se note). */
internal fun nivelesPorGrupo(niveles: FloatArray, destino: FloatArray) {
    for (g in destino.indices) {
        val r = zonasDeGrupo(g, niveles.size, destino.size)
        var suma = 0f
        var max = 0f
        for (i in r) {
            suma += niveles[i]
            max = maxOf(max, niveles[i])
        }
        destino[g] = 0.5f * suma / (r.last - r.first + 1) + 0.5f * max
    }
}

/** Interpola entre el valor de los graves y el de los agudos según el grupo [g]. */
private fun segunGrupo(g: Int, graves: Float, agudos: Float) = graves + (agudos - graves) * g / (ONDAS_GRUPOS - 1f)

/**
 * Las campanas de todas las curvas. x va de -1 (izquierda) a 1 (derecha). Se actualiza en el hilo de la
 * pantalla; el hilo del relleno solo lee (si lee una campana a medio renacer, dura un cuadro y no se nota).
 */
internal class OndasSiri(private val azar: Random = Random(System.nanoTime())) {
    private val n = ONDAS_CURVAS * CAMPANAS_POR_CURVA
    val centro = FloatArray(n)
    val ancho = FloatArray(n)
    val k = FloatArray(n)
    val fase = FloatArray(n)
    val velocidad = FloatArray(n)
    val edad = FloatArray(n)
    val vida = FloatArray(n)
    val fuerza = FloatArray(n)

    /** Altura de cada curva (0 = plana, 1 = golpe fuerte); ya suavizada. */
    val altura = FloatArray(ONDAS_CURVAS)
    private val nivelGrupo = FloatArray(ONDAS_GRUPOS)
    private val suave = FloatArray(ONDAS_GRUPOS)
    private val promedio = FloatArray(ONDAS_GRUPOS) { 0.4f }

    init {
        for (b in 0 until n) {
            nacer(b)
            edad[b] = azar.nextFloat() * vida[b] // que no nazcan todas juntas
        }
    }

    private fun Random.entre(a: Float, b: Float) = a + nextFloat() * (b - a)

    fun grupoDe(b: Int) = b / CAMPANAS_POR_CURVA / CURVAS_POR_GRUPO

    /** La campana [b] renace con medidas nuevas según su grupo (graves anchas, lentas y a la izquierda). */
    fun nacer(b: Int) {
        val g = grupoDe(b)
        centro[b] = (segunGrupo(g, -0.6f, 0.6f) + azar.entre(-0.3f, 0.3f)).coerceIn(-0.88f, 0.88f)
        ancho[b] = segunGrupo(g, 0.30f, 0.10f) * azar.entre(0.75f, 1.3f)
        k[b] = segunGrupo(g, 5f, 24f) * azar.entre(0.8f, 1.25f)
        velocidad[b] = segunGrupo(g, 1.6f, 7f) * azar.entre(0.7f, 1.3f) * (if (azar.nextBoolean()) 1f else -1f)
        vida[b] = segunGrupo(g, 7f, 2.2f) * azar.entre(0.7f, 1.3f)
        fuerza[b] = azar.entre(0.55f, 1f)
        fase[b] = azar.entre(0f, 2f * PI.toFloat())
        edad[b] = 0f
    }

    fun actualizar(niveles: FloatArray, dt: Float) {
        nivelesPorGrupo(niveles, nivelGrupo)
        for (g in 0 until ONDAS_GRUPOS) {
            val objetivo = nivelGrupo[g]
            // Sube rápido y baja un poco más despacio: no tiembla, pero el golpe se ve
            val tau = if (objetivo > suave[g]) 0.05f else 0.18f
            suave[g] += (objetivo - suave[g]) * (dt / tau).coerceAtMost(1f)
            promedio[g] += (suave[g] - promedio[g]) * (dt / 3f).coerceAtMost(1f)
            val a = alturaDeNivel(suave[g], promedio[g]) * GANANCIA[g]
            for (c in 0 until CURVAS_POR_GRUPO) altura[g * CURVAS_POR_GRUPO + c] = a
        }
        for (b in 0 until n) {
            edad[b] += dt
            fase[b] += velocidad[b] * dt
            if (edad[b] >= vida[b]) nacer(b)
        }
    }

    /** Cuánto pesa la campana [b] ahora: nace en 0, crece, se apaga y vuelve a 0. */
    fun vivo(b: Int): Float {
        val s = sin(PI.toFloat() * (edad[b] / vida[b]).coerceIn(0f, 1f))
        return s * fuerza[b]
    }

    /**
     * Llena [ys] con el alto de la curva [c] (0 = la línea del medio, 1 = muy alto) en [ys].size muestras
     * de izquierda a derecha.
     */
    fun curva(c: Int, ys: FloatArray) {
        val total = ys.size - 1
        val alto = altura[c] + 0.012f // sin sonido, apenas una ondulación
        val primera = c * CAMPANAS_POR_CURVA
        for (s in 0..total) {
            val x = 2f * s / total - 1f
            var y = 0f
            for (b in primera until primera + CAMPANAS_POR_CURVA) {
                val d = (x - centro[b]) / ancho[b]
                if (d > 3f || d < -3f) continue
                y += abs(sin(k[b] * (x - centro[b]) - fase[b])) * exp(-d * d) * vivo(b)
            }
            ys[s] = y * alto * bordes(x)
        }
    }
}

/**
 * Altura de un grupo según su nivel (0..1) y su promedio de los últimos segundos: con poco sonido casi
 * nada, y un empujón cuando suena más fuerte que el promedio (así salta con los golpes).
 */
internal fun alturaDeNivel(nivel: Float, promedio: Float): Float {
    val base = ((nivel - 0.12f) / 0.8f).coerceIn(0f, 1f)
    val golpe = (nivel - promedio).coerceAtLeast(0f) * 2.2f
    return (0.75f * base * base + golpe).coerceAtMost(1.15f)
}

/** Las curvas se aplanan contra los bordes de la pantalla (x de -1 a 1). */
private fun bordes(x: Float): Float {
    val u = ((1f - abs(x)) / 0.08f).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

/** Pasa un alto de curva (0..~2) a píxeles con un tope suave: los golpes enormes se achatan sin quedar planos. */
private fun aPixeles(y: Float, escala: Float, limite: Float): Float {
    val p = y * escala
    return p / (1f + p / limite)
}

/** El relleno de las curvas (y su resplandor) en imágenes chicas, dibujadas en otro hilo. Tres que se turnan. */
private class MotorRelleno(val ancho: Int, val alto: Int) {
    private val imagenes = Array(3) { Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888) }
    private val lienzos = imagenes.map { LienzoAndroid(it) }
    private val brillos = Array(3) { Bitmap.createBitmap(maxOf(2, ancho / 4), maxOf(2, alto / 4), Bitmap.Config.ARGB_8888) }
    private val lienzosBrillo = brillos.map { LienzoAndroid(it) }
    private val paraCompose: List<ImageBitmap> = imagenes.map { it.asImageBitmap() }
    private val brilloCompose: List<ImageBitmap> = brillos.map { it.asImageBitmap() }
    @Volatile private var actual = 0
    val imagen: ImageBitmap get() = paraCompose[actual]
    val brillo: ImageBitmap get() = brilloCompose[actual]
    val anchoBrillo = brillos[0].width
    val altoBrillo = brillos[0].height

    private val camino = CaminoAndroid()
    private val ys = FloatArray(MUESTRAS)
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val copia = Paint(Paint.FILTER_BITMAP_FLAG)
    private val origen = Rect(0, 0, ancho, alto)
    private val destino = Rect(0, 0, brillos[0].width, brillos[0].height)
    private val colores = COLORES.map { it.copy(alpha = 0.34f).toArgb() }

    fun paso(ondas: OndasSiri, cy: Float, escala: Float, limite: Float) {
        val i = (actual + 1) % 3
        val lienzo = lienzos[i]
        imagenes[i].eraseColor(android.graphics.Color.BLACK)
        val w = ancho.toFloat()
        val h = alto.toFloat()
        val total = MUESTRAS - 1
        for (c in 0 until ONDAS_CURVAS) {
            ondas.curva(c, ys)
            camino.rewind()
            for (s in 0..total) {
                val x = s * w / total
                val y = h * cy - aPixeles(ys[s], h * escala, h * limite)
                if (s == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
            }
            for (s in total downTo 0) camino.lineTo(s * w / total, h * cy + aPixeles(ys[s], h * escala, h * limite))
            camino.close()
            pincel.color = colores[c]
            lienzo.drawPath(camino, pincel)
        }
        // El resplandor: la misma imagen achicada (al estirarla queda borrosa)
        brillos[i].eraseColor(android.graphics.Color.BLACK)
        lienzosBrillo[i].drawBitmap(imagenes[i], origen, destino, copia)
        actual = i
    }
}

/**
 * Ondas a pantalla completa con la hora, el clima y la radio. En "si" las ondas quedan arriba del bloque de
 * la hora; en "movimiento" la línea del medio sube y baja despacio y el bloque recorre la pantalla.
 */
@Composable
internal fun SalvaOndas(c: Contenido, movimiento: Boolean, tiempo: () -> Double) {
    val v = rememberNiveles()
    val inicio = remember { System.nanoTime() }
    val ondas = remember { OndasSiri() }
    val ultimo = remember { LongArray(1) }
    val camino = remember { Path() }
    val ys = remember { FloatArray(MUESTRAS) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontal = maxWidth >= maxHeight
        val anchoPx = constraints.maxWidth
        val altoPx = constraints.maxHeight
        // Altura de la línea del medio (0..1) en el instante t
        val medio: (Float) -> Float = { t ->
            if (movimiento) 0.4f + 0.05f * sin(2 * PI * t / SALVA_PERIODO_Y).toFloat()
            else 0.42f
        }
        // Alto de una curva por cada 1 de altura y tope, en fracción del alto de la pantalla
        val escala = if (horizontal) 1f else 0.5f
        val limite = if (horizontal) 0.45f else 0.3f
        val relleno = remember(anchoPx, altoPx) { MotorRelleno(maxOf(2, anchoPx / 3), maxOf(2, altoPx / 3)) }
        LaunchedEffect(relleno, movimiento, horizontal) {
            withContext(Dispatchers.Default) {
                while (isActive) {
                    val ahora = System.nanoTime()
                    relleno.paso(ondas, medio(((ahora - inicio) / 1e9).toFloat()), escala, limite)
                    val tardo = (System.nanoTime() - ahora) / 1_000_000L
                    delay((33L - tardo).coerceAtLeast(4L))
                }
            }
        }
        val linea = remember(anchoPx) {
            Brush.horizontalGradient(
                0f to Color.Transparent, 0.2f to Color.White.copy(alpha = 0.5f), 0.8f to Color.White.copy(alpha = 0.5f),
                1f to Color.Transparent, startX = 0f, endX = anchoPx.toFloat(),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val cuadro = v.cuadro // leer el cuadro hace que se redibuje en cada uno
            val dt = if (ultimo[0] == 0L) 0.016f else ((cuadro - ultimo[0]) / 1e9f).coerceIn(0f, 0.1f)
            ultimo[0] = cuadro
            // Lo que suena ahora por el parlante, zona por zona (lo mismo que mueve las barras)
            ondas.actualizar(v.alto, dt)
            val t = ((System.nanoTime() - inicio) / 1e9).toFloat()
            val w = size.width
            val h = size.height
            val dst = IntSize(w.toInt(), h.toInt())
            // Primero el resplandor borroso, después el relleno y por último los bordes finos
            drawImage(
                relleno.brillo, srcOffset = IntOffset.Zero, srcSize = IntSize(relleno.anchoBrillo, relleno.altoBrillo),
                dstOffset = IntOffset.Zero, dstSize = dst, filterQuality = FilterQuality.Low, alpha = 0.75f, blendMode = BlendMode.Plus,
            )
            drawImage(
                relleno.imagen, srcOffset = IntOffset.Zero, srcSize = IntSize(relleno.ancho, relleno.alto),
                dstOffset = IntOffset.Zero, dstSize = dst, filterQuality = FilterQuality.Low, blendMode = BlendMode.Plus,
            )
            val cy = h * medio(t)
            drawLine(linea, Offset(0f, cy), Offset(w, cy), strokeWidth = Stroke.HairlineWidth, blendMode = BlendMode.Plus)
            val hilo = Stroke(width = Stroke.HairlineWidth)
            val total = MUESTRAS - 1
            for (k in 0 until ONDAS_CURVAS) {
                ondas.curva(k, ys)
                camino.rewind()
                for (s in 0..total) {
                    val x = s * w / total
                    val y = cy - aPixeles(ys[s], h * escala, h * limite)
                    if (s == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
                }
                for (s in 0..total) {
                    val x = s * w / total
                    val y = cy + aPixeles(ys[s], h * escala, h * limite)
                    if (s == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
                }
                drawPath(camino, COLORES[k], alpha = 0.75f, style = hilo, blendMode = BlendMode.Plus)
            }
        }
        val k = escalaChica(maxWidth.value, maxHeight.value)
        if (movimiento) {
            // El bloque recorre la franja de abajo, debajo de las ondas (si pasara por encima las taparía)
            Box(Modifier.fillMaxWidth().fillMaxHeight(if (horizontal) 0.24f else 0.3f).align(Alignment.BottomCenter)) {
                BloqueChico(c, k, horizontal, Modifier.recorrer(Recorrido.LISSAJOUS, tiempo))
            }
        } else {
            BloqueChico(c, k, horizontal, Modifier.align(Alignment.BottomCenter).padding(bottom = (14f * k).dp))
        }
    }
}
