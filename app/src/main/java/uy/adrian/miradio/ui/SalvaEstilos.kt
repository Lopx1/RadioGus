package uy.adrian.miradio.ui

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.audio.Espectro
import uy.adrian.miradio.data.tipoDeCodigo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import androidx.compose.ui.graphics.Canvas as CanvasGrafico

/*
 * Estilos nuevos del salvapantallas (PantallaGrande decide cuál dibujar): reloj grande, noche, ondas y túnel.
 * En "movimiento" el bloque de texto recorre la pantalla (rebote o Lissajous); en "si" queda centrado o abajo
 * y PantallaGrande lo corre unos dp cada minuto. [variante] cambia cada 5 minutos y reacomoda los bloques.
 */

/** Rojo muy oscuro del estilo Noche: nada blanco para no molestar en un cuarto a oscuras. */
private val ROJO_NOCHE = Color(0xFF7A1010).copy(alpha = 0.85f)

/** Orden de los bloques (H = hora, C = clima, N = nombre de la radio) según el reacomodo. */
internal fun ordenBloques(variante: Int): List<Char> =
    listOf("HCN", "NHC", "CNH", "NCH")[variante.mod(4)].toList()

/** Texto de 7 segmentos de [tamDp] dp de alto de letra; el interlineado es fijo para poder calcular medidas. */
private fun estiloSegmentos(tamDp: Float, fontScale: Float, color: Color = Color.Unspecified) = TextStyle(
    fontFamily = Segmentos, fontSize = (tamDp / fontScale).sp, lineHeight = (tamDp * 1.05f / fontScale).sp,
    letterSpacing = 0.sp, color = color,
)

/** Medida de todo el bloque chico: 1 = el diseño base (960x540 apaisado, 360x640 parado). */
private fun escalaChica(w: Float, h: Float): Float =
    if (w > h) minOf(w / 960f, h / 540f).coerceIn(0.6f, 1.4f) else minOf(w / 360f, h / 640f).coerceIn(0.6f, 2.2f)

// ---------- Reloj grande y Noche ----------

/**
 * Hora enorme en 7 segmentos (parada: horas arriba y minutos abajo), debajo el clima y en chico el nombre
 * de la radio. [noche]: todo en rojo oscuro sobre negro. En movimiento rebota como el logo de los DVD.
 */
@Composable
internal fun SalvaReloj(c: Contenido, noche: Boolean, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    val densidad = LocalDensity.current
    val fs = densidad.fontScale
    val medidor = rememberTextMeasurer()
    // Ancho de "00:00" y de "00" por cada dp de tamaño de letra
    val anchos = remember(medidor, fs, densidad.density) {
        val d = densidad.density
        fun ancho(t: String) = medidor.measure(t, estiloSegmentos(100f, fs)).size.width / d / 100f
        ancho("00:00") to ancho("00")
    }
    val colHora = if (noche) ROJO_NOCHE else Retro.digito
    val colTexto = if (noche) ROJO_NOCHE else Retro.texto
    val colNombre = if (noche) ROJO_NOCHE.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.85f)
    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
        val w = maxWidth.value
        val h = maxHeight.value
        val vertical = h > w
        // En movimiento la hora deja lugar para recorrer la pantalla también de costado
        val maxAncho = w * (if (movimiento) 0.78f else 0.9f)
        val tam = if (vertical) minOf(0.5f * h / 2.1f, maxAncho / anchos.second)
        else minOf(0.42f * h / 1.05f, maxAncho / anchos.first)
        val anchoHora = tam * (if (vertical) anchos.second else anchos.first)
        val columna = maxOf(anchoHora, w * 0.6f).coerceAtMost(w)
        val icono = (h * 0.09f).coerceIn(28f, 72f)
        val modificador = if (movimiento) Modifier.recorrer(Recorrido.REBOTE, tiempo) else Modifier.align(Alignment.Center)
        val bloques = ordenBloques(variante).filter { it != 'C' || c.clima != null }
        Column(modificador.width(columna.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            bloques.forEachIndexed { i, b ->
                if (i > 0) Spacer(Modifier.height((h * 0.03f).dp))
                when (b) {
                    'H' -> if (vertical) {
                        Text(c.hora.substringBefore(':'), style = estiloSegmentos(tam, fs, colHora), maxLines = 1, softWrap = false)
                        Text(c.hora.substringAfter(':'), style = estiloSegmentos(tam, fs, colHora), maxLines = 1, softWrap = false)
                    } else {
                        Text(c.hora, style = estiloSegmentos(tam, fs, colHora), maxLines = 1, softWrap = false)
                    }
                    'C' -> c.clima?.let { clima ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // En Noche el dibujito también va en rojo oscuro (nada amarillo ni blanco)
                            val tenido = if (noche) Modifier
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent { drawContent(); drawRect(colHora, blendMode = BlendMode.SrcIn) }
                            else Modifier
                            IconoClima(tipoDeCodigo(clima.ahoraCodigo), clima.esDeDia, colHora, Modifier.size(icono.dp).then(tenido))
                            Spacer(Modifier.width((icono * 0.2f).dp))
                            Temperatura(clima.ahoraTemp, icono, colTexto)
                        }
                    }
                    else -> Text(
                        c.emisora?.nombre.orEmpty(), color = colNombre, fontSize = (icono * 0.5f / fs).sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ---------- Bloque chico (ondas y túnel) ----------

/** Hora, clima y nombre de la radio, chicos, sobre un fondo oscuro translúcido para que se lean sobre el dibujo. */
@Composable
private fun BloqueChico(c: Contenido, k: Float, variante: Int, modifier: Modifier) {
    val fs = LocalDensity.current.fontScale
    val bloques = ordenBloques(variante).filter { it != 'C' || c.clima != null }
    Column(
        modifier.clip(RoundedCornerShape((14f * k).dp)).background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = (18f * k).dp, vertical = (10f * k).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        bloques.forEachIndexed { i, b ->
            if (i > 0) Spacer(Modifier.height((6f * k).dp))
            when (b) {
                'H' -> Text(c.hora, style = estiloSegmentos(56f * k, fs, Retro.digito), maxLines = 1, softWrap = false)
                'C' -> c.clima?.let { clima ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconoClima(tipoDeCodigo(clima.ahoraCodigo), clima.esDeDia, Retro.digito, Modifier.size((34f * k).dp))
                        Spacer(Modifier.width((8f * k).dp))
                        Temperatura(clima.ahoraTemp, 34f * k, Retro.texto)
                    }
                }
                else -> Text(
                    c.emisora?.nombre.orEmpty(), color = Color.White.copy(alpha = 0.85f), fontSize = (20f * k / fs).sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = (300f * k).dp),
                )
            }
        }
    }
}

/** Nivel (0..1) en la posición [u] (0..1) del espectro, de graves a agudos, interpolado suave entre barras. */
private fun nivelEn(alto: FloatArray, u: Float): Float {
    val f = u.coerceIn(0f, 1f) * (alto.size - 1)
    val i0 = floor(f).toInt().coerceIn(0, alto.size - 1)
    val i1 = minOf(i0 + 1, alto.size - 1)
    val x = f - i0
    val s = x * x * (3f - 2f * x)
    return alto[i0] + (alto[i1] - alto[i0]) * s
}

// ---------- Ondas ----------

/**
 * Cinta de líneas finas brillantes: unas 24 ondas apiladas muy juntas, con la fase corrida entre sí
 * (forman una cinta con volumen), degradé rojo, violeta, azul, rojo y brillo. La amplitud sale del
 * espectro (graves a la izquierda, agudos a la derecha) y se apaga hacia los bordes. La fase avanza siempre;
 * en movimiento la cinta sube y baja despacio y el bloque de hora recorre la pantalla.
 */
@Composable
internal fun SalvaOndas(c: Contenido, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    val v = rememberNiveles()
    val camino = remember { Path() }
    val degrade = remember {
        listOf(Color(0xFFFF5A1F), Color(0xFFFF2D55), Color(0xFFB02BE8), Color(0xFF3A5BFF), Color(0xFFB02BE8), Color(0xFFFF3030))
    }
    val espejo = variante % 2 == 1
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            if (v.cuadro < 0L) return@Canvas // leer el cuadro hace que se redibuje en cada uno
            val t = v.cuadro / 1e9
            val w = size.width
            val h = size.height
            val lineas = 28
            val segmentos = 72
            val cy = h / 2f + if (movimiento) h * 0.12f * sin(2 * PI * t / SALVA_PERIODO_Y).toFloat() else 0f
            val fase1 = ((t * 0.9) % (2 * PI)).toFloat() * if (espejo) -1f else 1f
            val fase2 = ((t * 0.6) % (2 * PI)).toFloat()
            val pincel = Brush.horizontalGradient(degrade, startX = 0f, endX = w)
            val fino = 1.4f * density
            val ancho = 6f * density
            for (i in 0 until lineas) {
                val s = i / (lineas - 1f) - 0.5f
                camino.rewind()
                for (j in 0..segmentos) {
                    val u = j / segmentos.toFloat()
                    val nivel = nivelEn(v.alto, if (espejo) 1f - u else u)
                    val envolvente = sin(PI * u).toFloat().coerceAtLeast(0f).pow(1.3f)
                    // Más alta y con las líneas más abiertas entre sí, para que se vea como una cinta con volumen
                    val amp = h * (0.10f + 0.32f * nivel) * envolvente
                    val onda = sin(2 * PI * 1.3 * u + fase1 + 3.2 * s) + 0.5 * sin(2 * PI * 2.7 * u - fase2 + 5.0 * s)
                    val abierta = h * 0.07f * s * envolvente * (0.6f + nivel)
                    val y = cy + amp * (onda / 1.5).toFloat() + abierta
                    if (j == 0) camino.moveTo(u * w, y) else camino.lineTo(u * w, y)
                }
                // Brillo: la misma línea ancha y casi transparente, y encima la fina y fuerte
                drawPath(camino, pincel, alpha = 0.10f, style = Stroke(ancho, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
                drawPath(camino, pincel, alpha = 0.80f, style = Stroke(fino, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
            }
        }
        val k = escalaChica(maxWidth.value, maxHeight.value)
        val mod = if (movimiento) Modifier.recorrer(Recorrido.LISSAJOUS, tiempo)
        else Modifier.align(Alignment.BottomCenter).padding(bottom = (16f * k).dp)
        BloqueChico(c, k, variante, mod)
    }
}

// ---------- Túnel ----------

/**
 * Dos imágenes chicas que se turnan: en cada paso la anterior se dibuja encima de la nueva, más grande, con
 * un leve giro y más apagada (así lo viejo se aleja y se va), y en el centro se agregan rayos, una estrella
 * que late con los graves y lazos de línea fina que se abren con los medios y agudos.
 */
private class Tunel(val ancho: Int, val alto: Int) {
    private val a = ImageBitmap(ancho, alto)
    private val b = ImageBitmap(ancho, alto)
    private val lienzoA = CanvasGrafico(a)
    private val lienzoB = CanvasGrafico(b)
    private val dibujador = CanvasDrawScope()
    private val lazo = Path()
    private var actualEsA = true
    private var pasos = 0L
    /** Cambia en cada paso: leerlo al dibujar hace que se redibuje. */
    var cuadro by mutableLongStateOf(0L)
    val actual: ImageBitmap get() = if (actualEsA) a else b

    fun paso(t: Double, graves: Float, medios: Float, agudos: Float, sentido: Float) {
        val previo = actual
        val lienzo = if (actualEsA) lienzoB else lienzoA
        dibujador.draw(Density(1f), LayoutDirection.Ltr, lienzo, Size(ancho.toFloat(), alto.toFloat())) {
            dibujarPaso(previo, t, graves, medios, agudos, sentido)
        }
        actualEsA = !actualEsA
        pasos++
        cuadro = pasos
    }

    private fun DrawScope.dibujarPaso(previo: ImageBitmap, t: Double, graves: Float, medios: Float, agudos: Float, sentido: Float) {
        val centro = Offset(size.width / 2f, size.height / 2f)
        val menor = minOf(size.width, size.height)
        drawRect(Color.Black, blendMode = BlendMode.Src)
        // Lo anterior, más grande (más con los graves), girado un poco y apagado
        val zoom = 1.025f + 0.04f * graves
        withTransform({
            scale(zoom, zoom, centro)
            rotate(0.45f * sentido, centro)
        }) {
            drawImage(previo, alpha = 0.93f, filterQuality = FilterQuality.Low)
        }
        // Color que va girando despacio: rojo, magenta, azul, verde... en un minuto
        val tono = (((360.0 - 6.0 * t) % 360.0 + 360.0) % 360.0).toFloat()
        val color = Color.hsv(tono, 0.85f, 1f)
        // Rayos
        val rayos = 14
        val largo = menor * (0.07f + 0.30f * (0.4f * graves + 0.6f * medios))
        for (i in 0 until rayos) {
            val ang = (i * 2 * PI / rayos + t * 0.3 * sentido).toFloat()
            val dx = cos(ang)
            val dy = sin(ang)
            drawLine(
                Color.hsv((tono + i * 9f) % 360f, 0.8f, 1f), centro + Offset(dx, dy) * 4f, centro + Offset(dx, dy) * (4f + largo),
                strokeWidth = 1.6f, alpha = 0.9f,
            )
        }
        // Lazos: se abren y se cierran con los medios y los agudos
        val radio = menor * (0.12f + 0.16f * medios)
        val forma = 0.25f + 0.5f * agudos
        for (n in 0 until 2) {
            val k = if (n == 0) 3 else 5
            val giro = (t * (if (n == 0) 0.7 else -0.5)).toFloat()
            lazo.rewind()
            val pasosLazo = 90
            for (j in 0..pasosLazo) {
                val th = (2 * PI * j / pasosLazo).toFloat()
                val r = radio * (1f + forma * sin(k * th + giro * 2f)) * (if (n == 0) 1f else 0.62f)
                val p = centro + Offset(cos(th + giro * 0.3f), sin(th + giro * 0.3f)) * r
                if (j == 0) lazo.moveTo(p.x, p.y) else lazo.lineTo(p.x, p.y)
            }
            drawPath(lazo, Color.hsv((tono + 120f + n * 80f) % 360f, 0.7f, 1f), alpha = 0.9f, style = Stroke(1.3f, join = StrokeJoin.Round))
        }
        // Estrella del centro: late con los graves, blanca en el medio
        val estrella = menor * (0.05f + 0.12f * graves)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White, Color.White.copy(alpha = 0.85f), color.copy(alpha = 0.55f), Color.Transparent),
                center = centro, radius = estrella * 2.4f,
            ),
            radius = estrella * 2.4f, center = centro,
        )
    }
}

/**
 * Túnel: sensación de ir siempre hacia adelante, al estilo de aquel visualizador del Windows Media Player.
 * Se dibuja en una imagen de baja resolución (320x180 o 180x320) a unos 30 pasos por segundo y se estira
 * a toda la pantalla: lo borroso es parte del estilo y así anda fluido en un Chromecast.
 */
@Composable
internal fun SalvaTunel(c: Contenido, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    val v = rememberNiveles()
    val sentido by rememberUpdatedState(if (variante % 2 == 0) 1f else -1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontal = maxWidth > maxHeight
        val tunel = remember(horizontal) { if (horizontal) Tunel(320, 180) else Tunel(180, 320) }
        LaunchedEffect(tunel) {
            var ultimo = 0L
            while (true) {
                withFrameNanos { ahora ->
                    if (ultimo == 0L || ahora - ultimo >= 30_000_000L) {
                        ultimo = ahora
                        val n = v.alto
                        val graves = (n[0] + n[1] + n[2] + n[3]) / 4f
                        var medios = 0f
                        for (i in 4..9) medios += n[i]
                        var agudos = 0f
                        for (i in 10..15) agudos += n[i]
                        tunel.paso(ahora / 1e9, graves.coerceIn(0f, 1f), (medios / 6f).coerceIn(0f, 1f), (agudos / 6f).coerceIn(0f, 1f), sentido)
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (tunel.cuadro < 0L) return@Canvas
            drawImage(
                tunel.actual, srcOffset = IntOffset.Zero, srcSize = IntSize(tunel.ancho, tunel.alto),
                dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.Low,
            )
        }
        val k = escalaChica(maxWidth.value, maxHeight.value)
        val mod = if (movimiento) Modifier.recorrer(Recorrido.LISSAJOUS, tiempo)
        else Modifier.align(Alignment.BottomCenter).padding(bottom = (16f * k).dp)
        BloqueChico(c, k, variante, mod)
    }
}
