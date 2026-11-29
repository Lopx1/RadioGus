package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora

/** Rango del dial para cada banda. En WEB la "frecuencia" es la posición en la lista. */
fun rangoDial(banda: Banda, cantidadWeb: Int): ClosedFloatingPointRange<Float> = when (banda) {
    Banda.FM -> 87.5f..108f
    Banda.AM -> 530f..1710f
    Banda.WEB -> 0f..maxOf(1, cantidadWeb - 1).toFloat()
}

fun posicionEnDial(e: Emisora, lista: List<Emisora>): Float =
    if (e.banda == Banda.WEB) lista.indexOfFirst { it.id == e.id }.coerceAtLeast(0).toFloat()
    else (e.frecuencia ?: 0.0).toFloat()

/** La radio de [lista] más cerca de [valor] (solo las que se pueden escuchar). */
fun masCercana(valor: Float, lista: List<Emisora>): Emisora? =
    lista.filter { it.tieneSenal }.minByOrNull { kotlin.math.abs(posicionEnDial(it, lista) - valor) }

/**
 * Dial con rayitas, números arriba y abajo y la aguja roja.
 * Se arrastra con el dedo como una perilla; al soltar, engancha la radio más cercana.
 */
@Composable
fun Dial(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val medidor = rememberTextMeasurer()
    val rango = rangoDial(banda, emisoras.size)
    val valorActual by rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)
    val estiloNumero = TextStyle(color = Retro.digito, fontSize = 13.sp, fontWeight = FontWeight.Bold)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(120.dp)
            .pointerInput(banda, emisoras.size) {
                val ancho = size.width.toFloat()
                val margen = 20.dp.toPx()
                fun aValor(x: Float): Float {
                    val t = ((x - margen) / (ancho - 2 * margen)).coerceIn(0f, 1f)
                    return rango.start + t * (rango.endInclusive - rango.start)
                }
                detectTapGestures { soltar(aValor(it.x)) }
            }
            .pointerInput(banda, emisoras.size) {
                val ancho = size.width.toFloat()
                val margen = 20.dp.toPx()
                val porPixel = (rango.endInclusive - rango.start) / (ancho - 2 * margen)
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
        val margen = 20.dp.toPx()
        val ancho = size.width - 2 * margen
        val alto = size.height
        fun x(v: Float) = margen + (v - rango.start) / (rango.endInclusive - rango.start) * ancho
        val medio = alto / 2f
        val largoRaya = alto * 0.22f

        // Rayitas y números
        when (banda) {
            Banda.FM -> {
                var f = 88
                while (f <= 108) {
                    val px = x(f.toFloat())
                    drawLine(Retro.digito, Offset(px, medio - largoRaya), Offset(px, medio + largoRaya), 3f)
                    val texto = medidor.measure(f.toString(), estiloNumero)
                    val y = if (f % 2 == 0) medio - largoRaya - texto.size.height - 4f else medio + largoRaya + 4f
                    drawText(texto, topLeft = Offset(px - texto.size.width / 2f, y))
                    if (f < 108) {
                        val medioPx = x(f + 0.5f)
                        drawLine(Retro.textoSuave, Offset(medioPx, medio - largoRaya / 2), Offset(medioPx, medio + largoRaya / 2), 2f)
                    }
                    f++
                }
            }
            Banda.AM -> {
                var f = 550
                while (f <= 1700) {
                    val px = x(f.toFloat())
                    val grande = f % 100 == 0
                    val l = if (grande) largoRaya else largoRaya / 2
                    drawLine(if (grande) Retro.digito else Retro.textoSuave, Offset(px, medio - l), Offset(px, medio + l), if (grande) 3f else 2f)
                    if (grande) {
                        val texto = medidor.measure((f / 10).toString(), estiloNumero)
                        val y = if ((f / 100) % 2 == 0) medio - largoRaya - texto.size.height - 4f else medio + largoRaya + 4f
                        drawText(texto, topLeft = Offset(px - texto.size.width / 2f, y))
                    }
                    f += 50
                }
            }
            Banda.WEB -> {
                val total = emisoras.size.coerceAtLeast(1)
                val cada = when {
                    total <= 30 -> 1
                    total <= 150 -> 5
                    else -> 10
                }
                var i = 0
                while (i < total) {
                    val px = x(i.toFloat())
                    val grande = i % (cada * 5) == 0
                    val l = if (grande) largoRaya else largoRaya / 2
                    drawLine(if (grande) Retro.digito else Retro.textoSuave, Offset(px, medio - l), Offset(px, medio + l), if (grande) 3f else 2f)
                    if (grande) {
                        val texto = medidor.measure((i + 1).toString(), estiloNumero)
                        drawText(texto, topLeft = Offset(px - texto.size.width / 2f, medio - largoRaya - texto.size.height - 4f))
                    }
                    i += cada
                }
            }
        }

        // Puntitos de las radios: claros si se pueden escuchar, oscuros si no
        if (banda != Banda.WEB || emisoras.size <= 150) {
            emisoras.forEach { e ->
                val px = x(posicionEnDial(e, emisoras))
                drawCircle(
                    color = if (e.tieneSenal) Retro.linea else Retro.segmentoApagado,
                    radius = 3.5f.dp.toPx() / 1.5f,
                    center = Offset(px, alto - 8.dp.toPx()),
                )
            }
        }

        // Aguja
        val ax = x(valor.coerceIn(rango.start, rango.endInclusive))
        drawRect(Retro.aguja, topLeft = Offset(ax - 3.dp.toPx() / 2, 4.dp.toPx()), size = Size(3.dp.toPx(), alto - 8.dp.toPx()))
    }
}
