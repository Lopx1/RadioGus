package uy.adrian.miradio.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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

/** Más radios que esto en una lista (WEB / YT) y el dial no dibuja un puntito por radio. */
internal const val MAX_PUNTITOS_LISTA = 150

fun posicionEnDial(e: Emisora, lista: List<Emisora>): Float =
    if (esDeLista(e.banda)) lista.indexOfFirst { it.id == e.id }.coerceAtLeast(0).toFloat()
    else (e.frecuencia ?: 0.0).toFloat()

/**
 * Lugar de cada id dentro de [lista] (el de la primera que lo tenga), para no recorrer la lista
 * entera por cada radio. Vacío si ninguna es de lista (WEB / YT): ahí no hace falta.
 */
fun indicesPorId(lista: List<Emisora>): Map<String, Int> {
    if (lista.none { esDeLista(it.banda) }) return emptyMap()
    val indices = HashMap<String, Int>(lista.size * 2)
    for (i in lista.indices) indices.putIfAbsent(lista[i].id, i)
    return indices
}

/** Igual que [posicionEnDial] con la lista, pero con los lugares ya armados por [indicesPorId] (sin recorrer). */
fun posicionEnDial(e: Emisora, indices: Map<String, Int>): Float =
    if (esDeLista(e.banda)) (indices[e.id] ?: 0).toFloat()
    else (e.frecuencia ?: 0.0).toFloat()

/** La radio de [lista] más cerca de [valor] (solo las que se pueden escuchar). */
fun masCercana(valor: Float, lista: List<Emisora>): Emisora? = masCercana(valor, lista, indicesPorId(lista))

/** Como [masCercana], con los lugares de [indicesPorId] ya armados (para llamarla muchas veces con la misma lista). */
fun masCercana(valor: Float, lista: List<Emisora>, indices: Map<String, Int>): Emisora? =
    lista.filter { it.tieneSenal }.minByOrNull { kotlin.math.abs(posicionEnDial(it, indices) - valor) }

/** Dónde quedó la escala al dibujar (x inicial y final), para que el dedo coincida con la aguja. */
internal class LimitesEscala {
    var x0 = 0f
    var x1 = 0f

    val ancho: Float get() = (x1 - x0).coerceAtLeast(1f)

    /** De un x de pantalla a un lugar de la escala, de 0 a 1. */
    fun fraccionDe(x: Float): Float = ((x - x0) / ancho).coerceIn(0f, 1f)
}

/**
 * Gestos de todos los diales: un toque engancha ahí ([aValor] pasa del x tocado al valor) y arrastrar
 * en horizontal lo mueve ([arrastrar] da el valor nuevo a partir del anterior y el desplazamiento).
 * Mientras se arrastra avisa con [onMover]; al soltar (o cancelar), con [onSoltar].
 * Todo lo que se le pasa se lee actualizado: cambiar de lambda no reinicia el gesto, solo [banda] y [cantidad].
 */
@Composable
internal fun Modifier.gestosDial(
    banda: Banda,
    cantidad: Int,
    valor: State<Float>,
    aValor: (x: Float) -> Float,
    arrastrar: (v: Float, dx: Float) -> Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
): Modifier {
    val aValorS by rememberUpdatedState(aValor)
    val arrastrarS by rememberUpdatedState(arrastrar)
    val moverS by rememberUpdatedState(onMover)
    val soltarS by rememberUpdatedState(onSoltar)
    return this
        .pointerInput(banda, cantidad) {
            detectTapGestures { soltarS(aValorS(it.x)) }
        }
        .pointerInput(banda, cantidad) {
            var v = valor.value
            detectHorizontalDragGestures(
                onDragStart = { v = valor.value },
                onDragEnd = { soltarS(v) },
                onDragCancel = { soltarS(v) },
            ) { cambio, dx ->
                cambio.consume()
                v = arrastrarS(v, dx)
                moverS(v)
            }
        }
}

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
    // Lo que usa el dibujo fijo, como estados: si no cambia de verdad, el dibujo no se rearma
    val bandaS = rememberUpdatedState(banda)
    val emisorasS = rememberUpdatedState(emisoras)
    val apagadasS = rememberUpdatedState(apagadas)
    val escalaS = rememberUpdatedState(escalaNumeros)
    val margenS = rememberUpdatedState(margenLados)
    val limites = remember { LimitesEscala() }

    Spacer(
        modifier
            .gestosDial(
                banda, emisoras.size, valorActual,
                aValor = { x -> rango.start + limites.fraccionDe(x) * (rango.endInclusive - rango.start) },
                arrastrar = { v, dx ->
                    val porPixel = (rango.endInclusive - rango.start) / limites.ancho
                    (v + dx * porPixel).coerceIn(rango.start, rango.endInclusive)
                },
                onMover = onMover,
                onSoltar = onSoltar,
            )
            .drawWithCache {
                dibujoRegla(
                    medidor, bandaS.value, emisorasS.value, apagadasS.value, escalaS.value,
                    margenS.value.toPx(), limites,
                ) { valorActual.value }
            },
    )
}
