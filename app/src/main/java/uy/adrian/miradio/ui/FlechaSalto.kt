package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Flecha ‹ (direccion = -1) o › (+1) dibujada adentro de la pantallita del dial, en su borde:
 * un chevron fino del color de la escala, centrado en alto. El dibujo es chico pero el área
 * para tocar es toda la franja que se le dé (pensada de 48 dp de ancho y todo el alto).
 * Un toque = un paso. Si se deja apretada, sigue pasando: a los 450 ms y después cada 220 ms.
 */
@Composable
fun FlechaSalto(direccion: Int, onPaso: () -> Unit, modifier: Modifier = Modifier) {
    val paso by rememberUpdatedState(onPaso)
    val alcance = rememberCoroutineScope()
    var apretada by remember { mutableStateOf(false) }
    val descripcion = if (direccion < 0) "Radio anterior" else "Radio siguiente"

    Box(
        modifier
            .semantics {
                contentDescription = descripcion
                role = Role.Button
                onClick { paso(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    apretada = true
                    paso()
                    val repetir = alcance.launch {
                        delay(450)
                        while (true) {
                            paso()
                            delay(220)
                        }
                    }
                    try {
                        waitForUpOrCancellation()?.consume()
                    } finally {
                        repetir.cancel()
                        apretada = false
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            // Chico y fino: alto hasta 22 dp (menos si la franja es baja), la mitad de ancho
            val alto = minOf(22.dp.toPx(), size.height * 0.30f)
            val ancho = alto * 0.5f
            // Al apretarla se ilumina un poco, como una tecla de la pantallita
            if (apretada) {
                val r = alto * 0.95f
                drawCircle(Retro.digito.copy(alpha = 0.16f), r, c)
            }
            val sentido = if (direccion < 0) -1 else 1
            val punta = c.x + sentido * ancho / 2f
            val atras = c.x - sentido * ancho / 2f
            val flecha = Path().apply {
                moveTo(atras, c.y - alto / 2f)
                lineTo(punta, c.y)
                lineTo(atras, c.y + alto / 2f)
            }
            drawPath(
                flecha, Retro.digito.copy(alpha = if (apretada) 1f else 0.75f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
