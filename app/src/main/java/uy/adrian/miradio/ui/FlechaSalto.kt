package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
 * Flecha grande ‹ (direccion = -1) o › (+1) para ir pegada al costado del dial.
 * Un toque = un paso. Si se deja apretada, sigue pasando: a los 450 ms y después cada 220 ms.
 */
@Composable
fun FlechaSalto(direccion: Int, onPaso: () -> Unit, modifier: Modifier = Modifier) {
    val paso by rememberUpdatedState(onPaso)
    val alcance = rememberCoroutineScope()
    var apretada by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(10.dp)
    val descripcion = if (direccion < 0) "Radio anterior" else "Radio siguiente"

    Box(
        modifier
            .clip(forma)
            .background(if (apretada) Retro.botonOscuro else Retro.boton)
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
            val lado = size.minDimension
            val alto = lado * 0.42f
            val ancho = alto * 0.55f
            val c = center
            // Punta hacia donde va
            val punta = c.x + direccion.coerceIn(-1, 1).let { if (it == 0) 1 else it } * ancho / 2f
            val atras = c.x - (punta - c.x)
            val flecha = Path().apply {
                moveTo(atras, c.y - alto / 2f)
                lineTo(punta, c.y)
                lineTo(atras, c.y + alto / 2f)
            }
            drawPath(
                flecha, Retro.texto,
                style = Stroke(
                    width = (lado * 0.09f).coerceIn(3.dp.toPx(), 9.dp.toPx()),
                    cap = StrokeCap.Round, join = StrokeJoin.Round,
                ),
            )
            // Un brillito arriba, como tecla de plástico
            drawLine(
                Retro.texto.copy(alpha = 0.10f),
                Offset(size.width * 0.15f, 2.dp.toPx()), Offset(size.width * 0.85f, 2.dp.toPx()),
                1.5.dp.toPx(),
            )
        }
    }
}
