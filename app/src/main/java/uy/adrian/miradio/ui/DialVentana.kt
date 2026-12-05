package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import kotlin.math.exp
import kotlin.math.ln

/**
 * Skin "Ventana": como una radio de mesa antigua. Una ventana de vidrio con dos escalas
 * (FM arriba, AM abajo; la de la banda activa encendida) y una aguja roja que las cruza.
 * Se sintoniza arrastrando o tocando sobre la ventana; al soltar engancha la radio.
 * La perilla de sintonía va en su propio bloque (PerillaSintonia).
 * [margenLados] deja libre la franja de cada costado del vidrio (ahí van las flechas ‹ ›).
 */
@Composable
fun DialVentana(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    modifier: Modifier = Modifier,
    escalaNumeros: Float = 1f,
    margenLados: Dp = 0.dp,
    /** Ids que se dibujan apagados (en gris): canales de YouTube que no están en vivo. */
    apagadas: Set<String> = emptySet(),
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Todo el ancho del bloque; de alto hasta la mitad del ancho, así no queda una ventana cuadrada
        val altoVentana = minOf(maxHeight, maxWidth / 2.0f)
        VentanaEscala(banda, emisoras, valor, onMover, onSoltar, escalaNumeros, margenLados, apagadas, Modifier.fillMaxWidth().height(altoVentana))
    }
}

// ---------------------------------------------------------------- Ventana

/**
 * Lugar en la escala (0 a 1) de un valor. FM y WEB son parejas; AM va en escala logarítmica,
 * como las radios de válvulas (más abierta abajo, más apretada arriba), así entran todos los números.
 */
private fun fraccion(banda: Banda, v: Float, rango: ClosedFloatingPointRange<Float>): Float {
    val c = v.coerceIn(rango.start, rango.endInclusive)
    return if (banda == Banda.AM) (ln(c / rango.start) / ln(rango.endInclusive / rango.start))
    else (c - rango.start) / (rango.endInclusive - rango.start)
}

private fun valorDeFraccion(banda: Banda, t: Float, rango: ClosedFloatingPointRange<Float>): Float {
    val f = t.coerceIn(0f, 1f)
    return if (banda == Banda.AM) rango.start * exp(f * ln(rango.endInclusive / rango.start))
    else rango.start + f * (rango.endInclusive - rango.start)
}

/** Rótulo de la fila en el vidrio. */
private fun nombreFila(b: Banda): String = if (b == Banda.YT) "EN VIVO" else b.name

private data class Marca(val valor: Float, val texto: String?)

private fun escalaFm(): Pair<List<Float>, List<Marca>> {
    val rayas = (88..108).map { it.toFloat() }
    val numeros = listOf(88, 92, 96, 100, 104, 108).map { Marca(it.toFloat(), it.toString()) }
    return rayas to numeros
}

private fun escalaAm(): Pair<List<Float>, List<Marca>> {
    val rayas = (550..1700 step 50).map { it.toFloat() } + 530f
    // En decenas de kHz, como las radios viejas
    val numeros = listOf(530, 600, 700, 800, 1000, 1200, 1400, 1600).map { Marca(it.toFloat(), (it / 10).toString()) }
    return rayas to numeros
}

private fun escalaWeb(total: Int, pasoNumeros: Int): Pair<List<Float>, List<Marca>> {
    val n = total.coerceAtLeast(1)
    val cadaRaya = ((n + 59) / 60).coerceAtLeast(1)
    val rayas = (0 until n step cadaRaya).map { it.toFloat() }
    val numeros = (0 until n).filter { it == 0 || (it + 1) % pasoNumeros == 0 }.map { Marca(it.toFloat(), (it + 1).toString()) }
    return rayas to numeros
}

@Composable
private fun VentanaEscala(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    escalaNumeros: Float,
    margenLados: Dp,
    apagadas: Set<String>,
    modifier: Modifier,
) {
    val medidor = rememberTextMeasurer()
    val rango = rangoDial(banda, emisoras.size)
    val valorActual by rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)
    // Dónde quedó la escala al dibujar (x inicial y final), para que el dedo coincida
    val limites = remember { FloatArray(2) }

    fun aValor(x: Float): Float {
        val ancho = (limites[1] - limites[0]).coerceAtLeast(1f)
        val t = ((x - limites[0]) / ancho).coerceIn(0f, 1f)
        return valorDeFraccion(banda, t, rango)
    }

    Canvas(
        modifier
            .semantics { contentDescription = "Dial de sintonía" }
            .pointerInput(banda, emisoras.size) {
                detectTapGestures { soltar(aValor(it.x)) }
            }
            .pointerInput(banda, emisoras.size) {
                var v = valorActual
                detectHorizontalDragGestures(
                    onDragStart = { v = valorActual },
                    onDragEnd = { soltar(v) },
                    onDragCancel = { soltar(v) },
                ) { cambio, dx ->
                    cambio.consume()
                    val ancho = (limites[1] - limites[0]).coerceAtLeast(1f)
                    v = valorDeFraccion(banda, fraccion(banda, v, rango) + dx / ancho, rango)
                    mover(v)
                }
            },
    ) {
        dibujarVentana(medidor, banda, emisoras, valor, rango, escalaNumeros, limites, margenLados.toPx(), apagadas)
    }
}

private fun DrawScope.dibujarVentana(
    medidor: TextMeasurer,
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    rango: ClosedFloatingPointRange<Float>,
    escalaNumeros: Float,
    limites: FloatArray,
    reservaLados: Float,
    apagadas: Set<String>,
) {
    val w = size.width
    val h = size.height
    val lado = size.minDimension

    // Marco: del color del tema (más claro arriba, más oscuro abajo), con un bisel claro arriba
    val marco = (lado * 0.07f).coerceIn(5.dp.toPx(), 14.dp.toPx())
    val radioMarco = (lado * 0.12f).coerceIn(8.dp.toPx(), 18.dp.toPx())
    drawRoundRect(
        Brush.verticalGradient(listOf(Retro.marcoClaro, Retro.marcoOscuro)),
        cornerRadius = CornerRadius(radioMarco),
    )
    drawRoundRect(
        Color.White.copy(alpha = 0.10f), topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
        size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()), cornerRadius = CornerRadius(radioMarco),
        style = Stroke(1.dp.toPx()),
    )

    // Vidrio
    val radioVidrio = (radioMarco - marco * 0.5f).coerceAtLeast(4.dp.toPx())
    val vx0 = marco
    val vy0 = marco
    val vAncho = w - 2 * marco
    val vAlto = h - 2 * marco
    if (vAncho <= 0f || vAlto <= 0f) return
    drawRoundRect(Color.Black, Offset(vx0 - 1.5.dp.toPx(), vy0 - 1.5.dp.toPx()), Size(vAncho + 3.dp.toPx(), vAlto + 3.dp.toPx()), CornerRadius(radioVidrio + 1.5.dp.toPx()))
    drawRoundRect(Retro.visor, Offset(vx0, vy0), Size(vAncho, vAlto), CornerRadius(radioVidrio))
    // Sombra interior de arriba (el vidrio está hundido en el marco)
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), startY = vy0, endY = vy0 + vAlto * 0.25f),
        Offset(vx0, vy0), Size(vAncho, vAlto * 0.25f), CornerRadius(radioVidrio),
    )

    // Contenido: filas de escala
    val pad = (lado * 0.05f).coerceIn(4.dp.toPx(), 12.dp.toPx())
    // Rótulos y escala no entran en las franjas de las flechas
    val ix0 = maxOf(vx0 + pad, reservaLados)
    val ix1 = minOf(vx0 + vAncho - pad, w - reservaLados).coerceAtLeast(ix0 + 1f)
    val iy0 = vy0 + pad * 0.6f
    val iy1 = vy0 + vAlto - pad * 0.6f
    val filas = if (esDeLista(banda)) listOf(banda) else listOf(Banda.FM, Banda.AM)
    val altoFila = (iy1 - iy0) / filas.size

    // Rótulos chicos pegados a los bordes, para que la escala use casi todo el vidrio
    val nombres = filas.map { nombreFila(it) }
    val unidades = if (esDeLista(banda)) emptyList() else listOf("MHz", "kHz")
    val textoMasAncho = if (esDeLista(banda)) emisoras.size.coerceAtLeast(1).toString() else "108"

    // Letra: la que entre en el alto de la fila; si los números no caben a lo ancho, se achica
    // (saltear números queda como último recurso, más abajo)
    var letra = (minOf(altoFila * 0.40f, 34.dp.toPx()) * escalaNumeros).coerceAtLeast(8.dp.toPx())
    var estiloNumero = TextStyle()
    var estiloBanda = TextStyle()
    var estiloUnidad = TextStyle()
    var mitadNumero = 0f
    var x0 = 0f
    var x1 = 1f
    for (intento in 0 until 4) {
        estiloNumero = TextStyle(fontSize = letra.toSp(), fontWeight = FontWeight.Bold)
        estiloBanda = TextStyle(fontSize = (letra * 0.62f).toSp(), fontWeight = FontWeight.Black, letterSpacing = (letra * 0.04f).toSp())
        estiloUnidad = TextStyle(fontSize = (letra * 0.5f).toSp(), fontWeight = FontWeight.Bold)
        val anchoIzq = nombres.maxOf { medidor.measure(it, estiloBanda).size.width } + pad * 0.5f
        val anchoDer = (unidades.maxOfOrNull { medidor.measure(it, estiloUnidad).size.width } ?: 0) + pad * 0.4f
        mitadNumero = medidor.measure(textoMasAncho, estiloNumero).size.width / 2f
        // Un margencito más: el primer y el último número quedan adentro y la aguja no los tapa de lleno
        val margenInterno = letra * 0.3f
        x0 = ix0 + anchoIzq + mitadNumero + margenInterno
        x1 = (ix1 - anchoDer - mitadNumero - margenInterno).coerceAtLeast(x0 + 1f)
        if (esDeLista(banda)) break
        var factor = 1f
        listOf(escalaFm(), escalaAm()).zip(listOf(Banda.FM, Banda.AM)).forEach { (escala, fila) ->
            val r = rangoDial(fila, 0)
            val marcas = escala.second
            for (k in 1 until marcas.size) {
                val espacio = (fraccion(fila, marcas[k].valor, r) - fraccion(fila, marcas[k - 1].valor, r)) * (x1 - x0)
                val wa = medidor.measure(marcas[k - 1].texto ?: "", estiloNumero).size.width
                val wb = medidor.measure(marcas[k].texto ?: "", estiloNumero).size.width
                val necesita = (wa + wb) / 2f + letra * 0.3f
                factor = minOf(factor, espacio / necesita)
            }
        }
        if (factor >= 0.99f || letra <= 8.dp.toPx()) break
        letra = (letra * factor * 0.97f).coerceAtLeast(8.dp.toPx())
    }
    limites[0] = x0
    limites[1] = x1

    val altoNumero = medidor.measure("88", estiloNumero).size.height.toFloat()

    // Aguja DETRÁS de la escala (como en las radios de verdad, la escala está impresa en el vidrio)
    val ax = x0 + fraccion(banda, valor, rango) * (x1 - x0)
    val anchoAguja = (letra * 0.16f).coerceIn(2.5.dp.toPx(), 4.dp.toPx())
    val arriba = vy0 + pad * 0.5f
    val abajo = vy0 + vAlto - pad * 0.5f
    drawLine(Color.Black.copy(alpha = 0.45f), Offset(ax + 1.5.dp.toPx(), arriba + 1.5.dp.toPx()), Offset(ax + 1.5.dp.toPx(), abajo + 1.5.dp.toPx()), anchoAguja)
    drawLine(Retro.aguja.copy(alpha = 0.22f), Offset(ax, arriba), Offset(ax, abajo), anchoAguja * 3f, cap = StrokeCap.Round)
    drawLine(Retro.aguja, Offset(ax, arriba), Offset(ax, abajo), anchoAguja, cap = StrokeCap.Round)

    filas.forEachIndexed { i, fila ->
        val activa = fila == banda
        val ry = iy0 + i * altoFila
        val rangoFila = rangoDial(fila, emisoras.size)
        fun x(v: Float) = x0 + fraccion(fila, v, rangoFila) * (x1 - x0)

        val colorFuerte = if (activa) Retro.digito else Retro.digito.copy(alpha = 0.28f)
        val colorSuave = if (activa) Retro.digito.copy(alpha = 0.65f) else Retro.digito.copy(alpha = 0.20f)

        // Bloque de la fila: números, rayitas, línea base y puntitos, centrado en su alto
        val gap = 3.dp.toPx()
        val sobra = altoFila - altoNumero - gap - 8.dp.toPx()
        val largo = (sobra * 0.6f).coerceIn(4.dp.toPx(), 18.dp.toPx())
        val bloque = altoNumero + gap + largo + 8.dp.toPx()
        val by = ry + ((altoFila - bloque) / 2f).coerceAtLeast(0f)
        val yRayas = by + altoNumero + gap
        val yBase = yRayas + largo
        val yPuntos = yBase + 4.5.dp.toPx()

        // Luz de atrás en la fila encendida
        if (activa) {
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Retro.acento.copy(alpha = 0.10f), Color.Transparent),
                    startY = ry, endY = ry + altoFila,
                ),
                Offset(ix0, ry), Size(ix1 - ix0, altoFila),
            )
        }

        val (rayas, marcas) = when (fila) {
            Banda.FM -> escalaFm()
            Banda.AM -> escalaAm()
            Banda.WEB, Banda.YT -> {
                val n = emisoras.size.coerceAtLeast(1)
                val porRadio = (x1 - x0) / maxOf(1, n - 1)
                val necesita = mitadNumero * 2f * 1.6f
                val paso = listOf(1, 2, 5, 10, 20, 25, 50, 100, 200, 500, 1000)
                    .firstOrNull { it * porRadio >= necesita } ?: 1000
                escalaWeb(n, paso)
            }
        }
        val valoresConNumero = marcas.map { it.valor }.toSet()

        // Línea base y rayitas
        drawLine(colorSuave, Offset(x0, yBase), Offset(x1, yBase), 1.dp.toPx())
        rayas.forEach { v ->
            if (v < rangoFila.start || v > rangoFila.endInclusive) return@forEach
            val grande = v in valoresConNumero
            val l = if (grande) largo else largo * 0.5f
            drawLine(
                if (grande) colorFuerte else colorSuave,
                Offset(x(v), yBase - l), Offset(x(v), yBase),
                (if (grande) 2.dp else 1.2.dp).toPx(),
            )
        }
        marcas.forEach { m ->
            if (m.valor in valoresConNumero && rayas.none { it == m.valor }) {
                drawLine(colorFuerte, Offset(x(m.valor), yBase - largo), Offset(x(m.valor), yBase), 2.dp.toPx())
            }
        }

        // Números sin pisarse: se quedan siempre el primero y el último
        val estiloFila = estiloNumero.copy(color = colorFuerte)
        val medidos = marcas.map { it to medidor.measure(it.texto ?: "", estiloFila) }
        val minGap = letra * 0.2f
        val ultimo = medidos.lastOrNull()
        val izqUltimo = ultimo?.let { x(it.first.valor) - it.second.size.width / 2f } ?: Float.MAX_VALUE
        var derechaPrevia = -Float.MAX_VALUE
        medidos.forEachIndexed { k, (m, t) ->
            val izq = x(m.valor) - t.size.width / 2f
            val der = izq + t.size.width
            val esExtremo = k == 0 || k == medidos.lastIndex
            if (!esExtremo && (izq < derechaPrevia + minGap || der > izqUltimo - minGap)) return@forEachIndexed
            drawText(t, topLeft = Offset(izq, by))
            derechaPrevia = der
        }

        // Nombre de la banda a la izquierda y unidad a la derecha
        val nombre = medidor.measure(nombreFila(fila), estiloBanda.copy(color = if (activa) Retro.acento else Retro.digito.copy(alpha = 0.28f)))
        val centroFila = (by + yBase) / 2f
        drawText(nombre, topLeft = Offset(ix0, centroFila - nombre.size.height / 2f))
        val unidad = when (fila) {
            Banda.FM -> "MHz"
            Banda.AM -> "kHz"
            Banda.WEB, Banda.YT -> null
        }
        if (unidad != null) {
            val u = medidor.measure(unidad, estiloUnidad.copy(color = colorSuave))
            drawText(u, topLeft = Offset(ix1 - u.size.width, centroFila - u.size.height / 2f))
        }

        // Puntitos de las radios, solo en la fila encendida
        if (activa && (!esDeLista(fila) || emisoras.size <= 150)) {
            val radio = 1.4.dp.toPx()
            emisoras.forEach { e ->
                val px = x(posicionEnDial(e, emisoras))
                if (px < x0 - 1f || px > x1 + 1f) return@forEach
                val centro = Offset(px, yPuntos)
                if (e.tieneSenal && e.id !in apagadas) drawCircle(Retro.linea, radio, centro)
                else drawCircle(Retro.sinSenal, radio, centro, style = Stroke(0.8.dp.toPx()))
            }
        }

    }

    // Reflejo del vidrio: una franja suave en diagonal
    drawRoundRect(
        Brush.linearGradient(
            listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent),
            start = Offset(vx0, vy0), end = Offset(vx0 + vAncho * 0.6f, vy0 + vAlto),
        ),
        Offset(vx0, vy0), Size(vAncho, vAlto), CornerRadius(radioVidrio),
    )
}
