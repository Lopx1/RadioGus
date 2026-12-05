package uy.adrian.miradio.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.flow.collectLatest

/**
 * Arrastrar para ordenar en un LazyColumn (sin librerías): mantener apretada una fila y moverla.
 * Mientras se arrastra, [onMover] cambia el orden de la lista que se muestra; al soltar, [onSoltar]
 * recibe de dónde salió y dónde quedó, para guardarlo una sola vez.
 * La lista no puede tener otras filas (títulos, etc.): índice del LazyColumn = índice del elemento.
 */
class EstadoArrastre internal constructor(
    val lista: LazyListState,
    private val onMover: (Int, Int) -> Unit,
    private val onSoltar: (Int, Int) -> Unit,
) {
    var indiceArrastrado by mutableStateOf<Int?>(null)
        private set
    private var desde = -1
    private var movido by mutableFloatStateOf(0f)
    private var offsetInicial by mutableIntStateOf(0)

    private val infoArrastrado: LazyListItemInfo?
        get() = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.index == indiceArrastrado }

    /** Cuánto se corre la fila levantada respecto de su lugar. */
    val desplazamiento: Float
        get() = infoArrastrado?.let { offsetInicial + movido - it.offset } ?: 0f

    internal fun empezar(punto: Offset) {
        lista.layoutInfo.visibleItemsInfo
            .firstOrNull { punto.y.toInt() in it.offset..(it.offset + it.size) }
            ?.let {
                indiceArrastrado = it.index
                desde = it.index
                offsetInicial = it.offset
                movido = 0f
            }
    }

    internal fun terminar() {
        val hasta = indiceArrastrado
        if (hasta != null && desde >= 0 && hasta != desde) onSoltar(desde, hasta)
        indiceArrastrado = null
        desde = -1
        movido = 0f
        offsetInicial = 0
    }

    internal fun arrastrar(delta: Float) {
        movido += delta
        val actual = infoArrastrado ?: return
        val arriba = actual.offset + desplazamiento
        val abajo = arriba + actual.size
        val medio = (arriba + abajo) / 2f
        val destino = lista.layoutInfo.visibleItemsInfo.firstOrNull {
            it.index != actual.index && medio.toInt() in it.offset..(it.offset + it.size)
        }
        if (destino != null) {
            // Si se mueve la primera visible, que la lista no salte
            if (actual.index == lista.firstVisibleItemIndex || destino.index == lista.firstVisibleItemIndex) {
                lista.requestScrollToItem(lista.firstVisibleItemIndex, lista.firstVisibleItemScrollOffset)
            }
            onMover(actual.index, destino.index)
            indiceArrastrado = destino.index
        }
    }

    /** Píxeles por cuadro que se corre la lista sola cuando la fila levantada llega a un borde. */
    internal fun velocidadBorde(): Float {
        val actual = infoArrastrado ?: return 0f
        val arriba = actual.offset + desplazamiento
        val abajo = arriba + actual.size
        val inicio = lista.layoutInfo.viewportStartOffset
        val fin = lista.layoutInfo.viewportEndOffset
        val zona = actual.size / 2f
        return when {
            abajo > fin - zona && lista.canScrollForward -> ((abajo - (fin - zona)) / zona).coerceIn(0f, 1f) * 18f + 4f
            arriba < inicio + zona && lista.canScrollBackward -> -(((inicio + zona) - arriba) / zona).coerceIn(0f, 1f) * 18f - 4f
            else -> 0f
        }
    }
}

@Composable
fun rememberEstadoArrastre(
    lista: LazyListState,
    onMover: (Int, Int) -> Unit,
    onSoltar: (Int, Int) -> Unit,
): EstadoArrastre {
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)
    val estado = remember(lista) { EstadoArrastre(lista, { a, b -> mover(a, b) }, { a, b -> soltar(a, b) }) }
    // Mientras haya una fila levantada, cada cuadro mira si está en un borde y corre la lista
    LaunchedEffect(estado) {
        snapshotFlow { estado.indiceArrastrado != null }.collectLatest { arrastrando ->
            while (arrastrando) {
                withFrameMillis { }
                val v = estado.velocidadBorde()
                if (v != 0f) {
                    lista.scrollBy(v)
                    estado.arrastrar(0f)
                }
            }
        }
    }
    return estado
}

/** Va en el LazyColumn: mantener apretado y arrastrar mueve la fila. */
fun Modifier.arrastrable(estado: EstadoArrastre): Modifier = pointerInput(estado) {
    detectDragGesturesAfterLongPress(
        onDragStart = { estado.empezar(it) },
        onDrag = { cambio, delta -> cambio.consume(); estado.arrastrar(delta.y) },
        onDragEnd = { estado.terminar() },
        onDragCancel = { estado.terminar() },
    )
}
