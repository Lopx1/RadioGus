package uy.adrian.miradio.ui

import uy.adrian.miradio.data.etiqueta
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
    // El valor va como estado: al arrastrar solo se redibuja la aguja, sin rearmar el resto de la ventana
    val valorS = rememberUpdatedState(valor)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Todo el ancho del bloque; de alto hasta la mitad del ancho, así no queda una ventana cuadrada
        val altoVentana = minOf(maxHeight, maxWidth / 2.0f)
        VentanaEscala(banda, emisoras, valorS, onMover, onSoltar, escalaNumeros, margenLados, apagadas, Modifier.fillMaxWidth().height(altoVentana))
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
private fun nombreFila(b: Banda): String = b.etiqueta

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

private val ESCALA_FM = escalaFm()
private val ESCALA_AM = escalaAm()

// OJO: el paso de la numeración WEB/YT acá se elige por el ancho que ocupa cada radio (ver pasoNumeros
// más abajo); DialDibujo lo decide por el total de radios (cada 1, 5 o 10). Son dos diseños: no se unifican.

@Composable
private fun VentanaEscala(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: State<Float>,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    escalaNumeros: Float,
    margenLados: Dp,
    apagadas: Set<String>,
    modifier: Modifier,
) {
    val medidor = rememberTextMeasurer()
    val rango = rangoDial(banda, emisoras.size)
    // Lo que usa el dibujo fijo, como estados: si no cambia de verdad, el dibujo no se rearma
    val bandaS = rememberUpdatedState(banda)
    val emisorasS = rememberUpdatedState(emisoras)
    val apagadasS = rememberUpdatedState(apagadas)
    val escalaS = rememberUpdatedState(escalaNumeros)
    val margenS = rememberUpdatedState(margenLados)
    // Dónde quedó la escala al dibujar (x inicial y final), para que el dedo coincida
    val limites = remember { LimitesEscala() }

    Spacer(
        modifier
            .semantics { contentDescription = "Dial de sintonía" }
            .gestosDial(
                banda, emisoras.size, valor,
                aValor = { x -> valorDeFraccion(banda, limites.fraccionDe(x), rango) },
                arrastrar = { v, dx -> valorDeFraccion(banda, fraccion(banda, v, rango) + dx / limites.ancho, rango) },
                onMover = onMover,
                onSoltar = onSoltar,
            )
            .drawWithCache {
                dibujoVentana(
                    medidor, bandaS.value, emisorasS.value, apagadasS.value, escalaS.value,
                    margenS.value.toPx(), limites,
                ) { valor.value }
            },
    )
}

/** Todo lo fijo de una fila de la escala (FM, AM o la lista), ya medido y calculado. */
private class FilaVentana(
    val ry: Float,
    val altoFila: Float,
    val luz: Brush?,
    val yBase: Float,
    val largo: Float,
    val colorFuerte: Color,
    val colorSuave: Color,
    val rayasX: FloatArray,
    val rayasGrande: BooleanArray,
    /** Marcas con número que no tienen raya propia: llevan una raya grande aparte. */
    val extrasX: FloatArray,
    /** Números que entran sin pisarse, con su lugar. */
    val numeros: List<Pair<TextLayoutResult, Offset>>,
    val nombre: TextLayoutResult,
    val nombrePos: Offset,
    val unidad: TextLayoutResult?,
    val unidadPos: Offset,
    val puntosX: FloatArray,
    val puntosOn: BooleanArray,
    val yPuntos: Float,
)

/**
 * La ventana entera. Todo lo que depende solo del tamaño, la banda, la lista y el tema (medir los textos,
 * las escalas, los pinceles, los puntitos) se arma una sola vez acá; en cada cuadro solo se lee [valor]
 * para mover la aguja.
 */
private fun CacheDrawScope.dibujoVentana(
    medidor: TextMeasurer,
    banda: Banda,
    emisoras: List<Emisora>,
    apagadas: Set<String>,
    escalaNumeros: Float,
    reservaLados: Float,
    limites: LimitesEscala,
    valor: () -> Float,
): DrawResult {
    val w = size.width
    val h = size.height
    val lado = minOf(w, h)
    val rango = rangoDial(banda, emisoras.size)
    val lista = esDeLista(banda)

    // Colores del tema: al leerlos acá, si cambia el tema se rearma el dibujo
    val marcoClaro = Retro.marcoClaro
    val marcoOscuro = Retro.marcoOscuro
    val visor = Retro.visor
    val digito = Retro.digito
    val aguja = Retro.aguja
    val linea = Retro.linea
    val acento = Retro.acento
    val sinSenal = Retro.sinSenal

    // Marco: del color del tema (más claro arriba, más oscuro abajo), con un bisel claro arriba
    val marco = (lado * 0.07f).coerceIn(5.dp.toPx(), 14.dp.toPx())
    val radioMarco = (lado * 0.12f).coerceIn(8.dp.toPx(), 18.dp.toPx())
    val esquinaMarco = CornerRadius(radioMarco)
    val pincelMarco = Brush.verticalGradient(listOf(marcoClaro, marcoOscuro))
    val colorBisel = Color.White.copy(alpha = 0.10f)
    val origenBisel = Offset(1.dp.toPx(), 1.dp.toPx())
    val tamBisel = Size(w - 2.dp.toPx(), h - 2.dp.toPx())
    val trazoBisel = Stroke(1.dp.toPx())

    fun DrawScope.pintarMarco() {
        drawRoundRect(pincelMarco, cornerRadius = esquinaMarco)
        drawRoundRect(colorBisel, topLeft = origenBisel, size = tamBisel, cornerRadius = esquinaMarco, style = trazoBisel)
    }

    // Vidrio
    val radioVidrio = (radioMarco - marco * 0.5f).coerceAtLeast(4.dp.toPx())
    val vx0 = marco
    val vy0 = marco
    val vAncho = w - 2 * marco
    val vAlto = h - 2 * marco
    if (vAncho <= 0f || vAlto <= 0f) return onDrawBehind { pintarMarco() }
    val origenVidrio = Offset(vx0, vy0)
    val tamVidrio = Size(vAncho, vAlto)
    val esquinaVidrio = CornerRadius(radioVidrio)
    val origenContorno = Offset(vx0 - 1.5.dp.toPx(), vy0 - 1.5.dp.toPx())
    val tamContorno = Size(vAncho + 3.dp.toPx(), vAlto + 3.dp.toPx())
    val esquinaContorno = CornerRadius(radioVidrio + 1.5.dp.toPx())
    // Sombra interior de arriba (el vidrio está hundido en el marco)
    val sombraInterior = Brush.verticalGradient(
        listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), startY = vy0, endY = vy0 + vAlto * 0.25f,
    )
    val tamSombraInterior = Size(vAncho, vAlto * 0.25f)

    // Contenido: filas de escala
    val pad = (lado * 0.05f).coerceIn(4.dp.toPx(), 12.dp.toPx())
    // Rótulos y escala no entran en las franjas de las flechas
    val ix0 = maxOf(vx0 + pad, reservaLados)
    val ix1 = minOf(vx0 + vAncho - pad, w - reservaLados).coerceAtLeast(ix0 + 1f)
    val iy0 = vy0 + pad * 0.6f
    val iy1 = vy0 + vAlto - pad * 0.6f
    val filas = if (lista) listOf(banda) else listOf(Banda.FM, Banda.AM)
    val altoFila = (iy1 - iy0) / filas.size

    // Rótulos chicos pegados a los bordes, para que la escala use casi todo el vidrio
    val nombres = filas.map { nombreFila(it) }
    val unidades = if (lista) emptyList() else listOf("MHz", "kHz")
    val textoMasAncho = if (lista) emisoras.size.coerceAtLeast(1).toString() else "108"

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
        if (lista) break
        var factor = 1f
        listOf(ESCALA_FM, ESCALA_AM).zip(listOf(Banda.FM, Banda.AM)).forEach { (escala, fila) ->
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
    limites.x0 = x0
    limites.x1 = x1

    val altoNumero = medidor.measure("88", estiloNumero).size.height.toFloat()

    // Aguja DETRÁS de la escala (como en las radios de verdad, la escala está impresa en el vidrio)
    val anchoAguja = (letra * 0.16f).coerceIn(2.5.dp.toPx(), 4.dp.toPx())
    val arriba = vy0 + pad * 0.5f
    val abajo = vy0 + vAlto - pad * 0.5f
    val corrSombra = 1.5.dp.toPx()
    val sombraAguja = Color.Black.copy(alpha = 0.45f)
    val haloAguja = aguja.copy(alpha = 0.22f)

    // Las filas
    val gap = 3.dp.toPx()
    val grosorBase = 1.dp.toPx()
    val grosorGrande = 2.dp.toPx()
    val grosorChico = 1.2.dp.toPx()
    val minGap = letra * 0.2f
    // Los puntitos de las radios: solo en la fila encendida (y en una lista, si no son demasiadas)
    val mostrarPuntos = !lista || emisoras.size <= MAX_PUNTITOS_LISTA
    val indices = if (mostrarPuntos) indicesPorId(emisoras) else emptyMap()
    val radioPunto = 1.4.dp.toPx()
    val trazoApagado = Stroke(0.8.dp.toPx())

    val datosFilas = filas.mapIndexed { i, fila ->
        val activa = fila == banda
        val ry = iy0 + i * altoFila
        val rangoFila = rangoDial(fila, emisoras.size)
        fun x(v: Float) = x0 + fraccion(fila, v, rangoFila) * (x1 - x0)

        val colorFuerte = if (activa) digito else digito.copy(alpha = 0.28f)
        val colorSuave = if (activa) digito.copy(alpha = 0.65f) else digito.copy(alpha = 0.20f)

        // Bloque de la fila: números, rayitas, línea base y puntitos, centrado en su alto
        val sobra = altoFila - altoNumero - gap - 8.dp.toPx()
        val largo = (sobra * 0.6f).coerceIn(4.dp.toPx(), 18.dp.toPx())
        val bloque = altoNumero + gap + largo + 8.dp.toPx()
        val by = ry + ((altoFila - bloque) / 2f).coerceAtLeast(0f)
        val yRayas = by + altoNumero + gap
        val yBase = yRayas + largo
        val yPuntos = yBase + 4.5.dp.toPx()

        // Luz de atrás en la fila encendida
        val luz = if (activa) {
            Brush.verticalGradient(
                listOf(Color.Transparent, acento.copy(alpha = 0.10f), Color.Transparent),
                startY = ry, endY = ry + altoFila,
            )
        } else null

        val (rayas, marcas) = when (fila) {
            Banda.FM -> ESCALA_FM
            Banda.AM -> ESCALA_AM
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

        // Rayitas dentro del rango de la fila (las con número, más grandes)
        val visibles = rayas.filter { it >= rangoFila.start && it <= rangoFila.endInclusive }
        val rayasX = FloatArray(visibles.size) { x(visibles[it]) }
        val rayasGrande = BooleanArray(visibles.size) { visibles[it] in valoresConNumero }
        val extrasX = marcas.filter { it.valor in valoresConNumero && rayas.none { r -> r == it.valor } }
            .map { x(it.valor) }.toFloatArray()

        // Números sin pisarse: se quedan siempre el primero y el último
        val estiloFila = estiloNumero.copy(color = colorFuerte)
        val medidos = marcas.map { it to medidor.measure(it.texto ?: "", estiloFila) }
        val ultimo = medidos.lastOrNull()
        val izqUltimo = ultimo?.let { x(it.first.valor) - it.second.size.width / 2f } ?: Float.MAX_VALUE
        var derechaPrevia = -Float.MAX_VALUE
        val numeros = ArrayList<Pair<TextLayoutResult, Offset>>()
        medidos.forEachIndexed { k, (m, t) ->
            val izq = x(m.valor) - t.size.width / 2f
            val der = izq + t.size.width
            val esExtremo = k == 0 || k == medidos.lastIndex
            if (!esExtremo && (izq < derechaPrevia + minGap || der > izqUltimo - minGap)) return@forEachIndexed
            numeros += t to Offset(izq, by)
            derechaPrevia = der
        }

        // Nombre de la banda a la izquierda y unidad a la derecha
        val nombre = medidor.measure(nombreFila(fila), estiloBanda.copy(color = if (activa) acento else digito.copy(alpha = 0.28f)))
        val centroFila = (by + yBase) / 2f
        val nombrePos = Offset(ix0, centroFila - nombre.size.height / 2f)
        val textoUnidad = when (fila) {
            Banda.FM -> "MHz"
            Banda.AM -> "kHz"
            Banda.WEB, Banda.YT -> null
        }
        val unidad = textoUnidad?.let { medidor.measure(it, estiloUnidad.copy(color = colorSuave)) }
        val unidadPos = if (unidad != null) Offset(ix1 - unidad.size.width, centroFila - unidad.size.height / 2f) else Offset.Zero

        // Puntitos de las radios, solo en la fila encendida
        val puntosX: FloatArray
        val puntosOn: BooleanArray
        if (activa && mostrarPuntos) {
            val xs = ArrayList<Float>()
            val ons = ArrayList<Boolean>()
            emisoras.forEach { e ->
                val px = x(posicionEnDial(e, indices))
                if (px < x0 - 1f || px > x1 + 1f) return@forEach
                xs += px
                ons += (e.tieneSenal && e.id !in apagadas)
            }
            puntosX = xs.toFloatArray()
            puntosOn = ons.toBooleanArray()
        } else {
            puntosX = FloatArray(0)
            puntosOn = BooleanArray(0)
        }

        FilaVentana(
            ry, altoFila, luz, yBase, largo, colorFuerte, colorSuave, rayasX, rayasGrande, extrasX,
            numeros, nombre, nombrePos, unidad, unidadPos, puntosX, puntosOn, yPuntos,
        )
    }

    // Reflejo del vidrio: una franja suave en diagonal
    val reflejo = Brush.linearGradient(
        listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent),
        start = Offset(vx0, vy0), end = Offset(vx0 + vAncho * 0.6f, vy0 + vAlto),
    )

    return onDrawBehind {
        pintarMarco()

        // Vidrio
        drawRoundRect(Color.Black, origenContorno, tamContorno, esquinaContorno)
        drawRoundRect(visor, origenVidrio, tamVidrio, esquinaVidrio)
        drawRoundRect(sombraInterior, origenVidrio, tamSombraInterior, esquinaVidrio)

        // Aguja (lo único que cambia al arrastrar)
        val ax = x0 + fraccion(banda, valor(), rango) * (x1 - x0)
        drawLine(sombraAguja, Offset(ax + corrSombra, arriba + corrSombra), Offset(ax + corrSombra, abajo + corrSombra), anchoAguja)
        drawLine(haloAguja, Offset(ax, arriba), Offset(ax, abajo), anchoAguja * 3f, cap = StrokeCap.Round)
        drawLine(aguja, Offset(ax, arriba), Offset(ax, abajo), anchoAguja, cap = StrokeCap.Round)

        for (f in datosFilas) {
            // Luz de atrás en la fila encendida
            if (f.luz != null) drawRect(f.luz, Offset(ix0, f.ry), Size(ix1 - ix0, f.altoFila))

            // Línea base y rayitas
            drawLine(f.colorSuave, Offset(x0, f.yBase), Offset(x1, f.yBase), grosorBase)
            for (i in f.rayasX.indices) {
                val grande = f.rayasGrande[i]
                val l = if (grande) f.largo else f.largo * 0.5f
                drawLine(
                    if (grande) f.colorFuerte else f.colorSuave,
                    Offset(f.rayasX[i], f.yBase - l), Offset(f.rayasX[i], f.yBase),
                    if (grande) grosorGrande else grosorChico,
                )
            }
            for (xe in f.extrasX) {
                drawLine(f.colorFuerte, Offset(xe, f.yBase - f.largo), Offset(xe, f.yBase), grosorGrande)
            }

            for ((t, pos) in f.numeros) drawText(t, topLeft = pos)
            drawText(f.nombre, topLeft = f.nombrePos)
            if (f.unidad != null) drawText(f.unidad, topLeft = f.unidadPos)

            for (i in f.puntosX.indices) {
                val centro = Offset(f.puntosX[i], f.yPuntos)
                if (f.puntosOn[i]) drawCircle(linea, radioPunto, centro)
                else drawCircle(sinSenal, radioPunto, centro, style = trazoApagado)
            }
        }

        drawRoundRect(reflejo, origenVidrio, tamVidrio, esquinaVidrio)
    }
}
