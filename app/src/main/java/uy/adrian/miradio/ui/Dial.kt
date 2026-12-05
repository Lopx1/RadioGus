package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora

/** Rango del dial para cada banda. En WEB la "frecuencia" es la posición en la lista. */
fun rangoDial(banda: Banda, cantidadWeb: Int): ClosedFloatingPointRange<Float> = when (banda) {
    Banda.FM -> 87.5f..108f
    Banda.AM -> 530f..1710f
    Banda.WEB, Banda.YT -> 0f..maxOf(1, cantidadWeb - 1).toFloat()
}

/** WEB y YT no tienen frecuencia: el dial es la lista en orden (Nº 1, 2, 3…). */
fun esDeLista(b: Banda): Boolean = b == Banda.WEB || b == Banda.YT

fun posicionEnDial(e: Emisora, lista: List<Emisora>): Float =
    if (esDeLista(e.banda)) lista.indexOfFirst { it.id == e.id }.coerceAtLeast(0).toFloat()
    else (e.frecuencia ?: 0.0).toFloat()

/** La radio de [lista] más cerca de [valor] (solo las que se pueden escuchar). */
fun masCercana(valor: Float, lista: List<Emisora>): Emisora? =
    lista.filter { it.tieneSenal }.minByOrNull { kotlin.math.abs(posicionEnDial(it, lista) - valor) }

/**
 * Skin "Regla": rayitas con números arriba y abajo, puntitos de las radios y la aguja roja.
 * Se arrastra con el dedo; al soltar engancha la radio más cercana. Se acomoda a cualquier alto.
 */
@Composable
fun Dial(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    modifier: Modifier = Modifier,
    escalaNumeros: Float = 1f,
    /** Lugar libre a cada costado de la escala (ahí van las flechas ‹ ›). */
    margenLados: Dp = 22.dp,
    /** Ids que se dibujan apagados (en gris): canales de YouTube que no están en vivo. */
    apagadas: Set<String> = emptySet(),
) {
    val medidor = rememberTextMeasurer()
    val rango = rangoDial(banda, emisoras.size)
    val valorActual by rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)

    Canvas(
        modifier
            .pointerInput(banda, emisoras.size, margenLados) {
                val margen = margenLados.toPx()
                fun aValor(x: Float): Float {
                    val t = ((x - margen) / (size.width - 2 * margen)).coerceIn(0f, 1f)
                    return rango.start + t * (rango.endInclusive - rango.start)
                }
                detectTapGestures { soltar(aValor(it.x)) }
            }
            .pointerInput(banda, emisoras.size, margenLados) {
                val margen = margenLados.toPx()
                val porPixel = (rango.endInclusive - rango.start) / (size.width - 2 * margen)
                var v = valorActual
                detectHorizontalDragGestures(
                    onDragStart = { v = valorActual },
                    onDragEnd = { soltar(v) },
                    onDragCancel = { soltar(v) },
                ) { cambio, dx ->
                    cambio.consume()
                    v = (v + dx * porPixel).coerceIn(rango.start, rango.endInclusive)
                    mover(v)
                }
            },
    ) {
        val margen = margenLados.toPx()
        val ancho = size.width - 2 * margen
        val alto = size.height
        fun x(v: Float) = margen + (v - rango.start) / (rango.endInclusive - rango.start) * ancho

        // Números: que no se pisen entre sí (dos MHz de separación entre los de arriba)
        val separacion = when (banda) {
            Banda.FM -> ancho * 2f / 20.5f
            Banda.AM -> ancho * 200f / 1180f
            Banda.WEB, Banda.YT -> ancho / 6f
        }
        val letra = (minOf(alto * 0.15f, separacion / 1.9f, 16.dp.toPx()) * escalaNumeros)
            .coerceAtLeast(8.dp.toPx())
        val estilo = TextStyle(color = Retro.digito, fontSize = letra.toSp(), fontWeight = FontWeight.Bold)
        val altoNumero = medidor.measure("88", estilo).size.height.toFloat()
        val numerosAbajo = !esDeLista(banda)

        // Rayitas de largo razonable; todo el conjunto queda centrado en la caja
        val largoMax = 18.dp.toPx()
        val sobra = alto - 2 * altoNumero - 16.dp.toPx()
        val largo = (sobra / 2f).coerceIn(4.dp.toPx(), largoMax)
        val altoConjunto = altoNumero * (if (numerosAbajo) 2 else 1) + 16.dp.toPx() + 2 * largo
        val arriba0 = ((alto - altoConjunto) / 2f).coerceAtLeast(0f)
        val yPuntos = arriba0 + altoNumero + 6.dp.toPx()
        val medioRayas = yPuntos + 6.dp.toPx() + largo
        val finRayas = medioRayas + largo
        val yNumerosArriba = arriba0
        val yNumerosAbajo = finRayas + 4.dp.toPx()

        // Fondo de la escala
        drawRect(Retro.visor, topLeft = Offset(0f, 0f), size = Size(size.width, alto))

        fun raya(v: Float, grande: Boolean) {
            val px = x(v)
            val l = if (grande) largo else largo * 0.55f
            drawLine(
                if (grande) Retro.digito else Retro.escala,
                Offset(px, medioRayas - l), Offset(px, medioRayas + l),
                if (grande) 2.5.dp.toPx() else 1.2.dp.toPx(),
            )
        }
        fun numero(v: Float, texto: String, arriba: Boolean) {
            val m = medidor.measure(texto, estilo)
            val y = if (arriba) yNumerosArriba else yNumerosAbajo
            drawText(m, topLeft = Offset(x(v) - m.size.width / 2f, y))
        }

        when (banda) {
            Banda.FM -> {
                var f = 88
                while (f <= 108) {
                    raya(f.toFloat(), true)
                    if (f < 108) raya(f + 0.5f, false)
                    numero(f.toFloat(), f.toString(), arriba = f % 2 == 0)
                    f++
                }
            }
            Banda.AM -> {
                var f = 550
                while (f <= 1700) {
                    val grande = f % 100 == 0
                    raya(f.toFloat(), grande)
                    if (grande) numero(f.toFloat(), (f / 10).toString(), arriba = (f / 100) % 2 == 0)
                    f += 50
                }
            }
            Banda.WEB, Banda.YT -> {
                val total = emisoras.size.coerceAtLeast(1)
                val cada = when {
                    total <= 30 -> 1
                    total <= 150 -> 5
                    else -> 10
                }
                var i = 0
                while (i < total) {
                    val grande = i % (cada * 5) == 0
                    raya(i.toFloat(), grande)
                    if (grande) numero(i.toFloat(), (i + 1).toString(), arriba = true)
                    i += cada
                }
            }
        }

        // Puntitos de las radios: celestes si se pueden escuchar
        if (!esDeLista(banda) || emisoras.size <= 150) {
            val radio = 2.5.dp.toPx()
            emisoras.forEach { e ->
                val centro = Offset(x(posicionEnDial(e, emisoras)), yPuntos)
                if (e.tieneSenal && e.id !in apagadas) drawCircle(Retro.linea, radio, centro)
                else drawCircle(Retro.sinSenal, radio * 0.8f, centro, style = Stroke(1.2.dp.toPx()))
            }
        }

        // Aguja
        val ax = x(valor.coerceIn(rango.start, rango.endInclusive))
        val anchoAguja = 3.dp.toPx()
        drawRect(
            Retro.aguja,
            topLeft = Offset(ax - anchoAguja / 2, yPuntos - 4.dp.toPx()),
            size = Size(anchoAguja, finRayas - yPuntos + 4.dp.toPx()),
        )
    }
}
