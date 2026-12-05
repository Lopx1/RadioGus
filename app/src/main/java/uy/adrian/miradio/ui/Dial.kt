package uy.adrian.miradio.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.input.pointer.pointerInput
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
 * Skin "Regla": la escala de sintonía de una radio de mesa (dibujo en DialDibujo.kt): frente del
 * color del tema, teclas ‹ › a los costados, ventana de vidrio con luz de fondo, escala impresa con
 * números arriba y abajo, puntitos de las radios y la aguja roja.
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
    val valorActual = rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)
    // Lo que usa el dibujo fijo, como estados: si no cambia de verdad, el dibujo no se rearma
    val bandaS = rememberUpdatedState(banda)
    val emisorasS = rememberUpdatedState(emisoras)
    val apagadasS = rememberUpdatedState(apagadas)
    val escalaS = rememberUpdatedState(escalaNumeros)
    val margenS = rememberUpdatedState(margenLados)
    // Dónde quedó la escala al dibujar (x inicial y final), para que el dedo coincida con la aguja
    val limites = remember { FloatArray(2) }

    fun aValor(x: Float): Float {
        val ancho = (limites[1] - limites[0]).coerceAtLeast(1f)
        val t = ((x - limites[0]) / ancho).coerceIn(0f, 1f)
        return rango.start + t * (rango.endInclusive - rango.start)
    }

    Spacer(
        modifier
            .pointerInput(banda, emisoras.size) {
                detectTapGestures { soltar(aValor(it.x)) }
            }
            .pointerInput(banda, emisoras.size) {
                var v = valorActual.value
                detectHorizontalDragGestures(
                    onDragStart = { v = valorActual.value },
                    onDragEnd = { soltar(v) },
                    onDragCancel = { soltar(v) },
                ) { cambio, dx ->
                    cambio.consume()
                    val porPixel = (rango.endInclusive - rango.start) / (limites[1] - limites[0]).coerceAtLeast(1f)
                    v = (v + dx * porPixel).coerceIn(rango.start, rango.endInclusive)
                    mover(v)
                }
            }
            .drawWithCache {
                dibujoRegla(
                    medidor, bandaS.value, emisorasS.value, apagadasS.value, escalaS.value,
                    margenS.value.toPx(), limites,
                ) { valorActual.value }
            },
    )
}
