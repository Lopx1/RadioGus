package uy.adrian.miradio.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Alto máximo del chevron (dp) y qué parte del alto de la franja puede ocupar; el ancho es la mitad del alto. */
internal const val FLECHA_ALTO_DP = 22f
internal const val FLECHA_PROPORCION_ALTO = 0.30f
internal const val FLECHA_PROPORCION_ANCHO = 0.5f

/** Alto del chevron en una franja de [altoDisponible] píxeles. */
internal fun Density.altoChevron(altoDisponible: Float): Float =
    minOf(FLECHA_ALTO_DP.dp.toPx(), altoDisponible * FLECHA_PROPORCION_ALTO)

/**
 * El chevron ‹ (sentido = -1) o › (+1) centrado en ([cx], [cy]), de alto [alto]. Lo usan la flecha
 * de [FlechaSalto] y la ranura grabada que dibuja el dial debajo, para que coincidan.
 */
internal fun chevronPath(cx: Float, cy: Float, alto: Float, sentido: Int): Path {
    val ancho = alto * FLECHA_PROPORCION_ANCHO
    val punta = cx + sentido * ancho / 2f
    val atras = cx - sentido * ancho / 2f
    return Path().apply {
        moveTo(atras, cy - alto / 2f)
        lineTo(punta, cy)
        lineTo(atras, cy + alto / 2f)
    }
}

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
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                // Chico y fino: alto hasta 22 dp (menos si la franja es baja), la mitad de ancho
                val c = Offset(size.width / 2f, size.height / 2f)
                val alto = altoChevron(size.height)
                val sentido = if (direccion < 0) -1 else 1
                val flecha = chevronPath(c.x, c.y, alto, sentido)
                val digito = Retro.digito
                val colorIluminada = digito.copy(alpha = 0.16f)
                val colorApretada = digito
                val colorSuelta = digito.copy(alpha = 0.75f)
                val trazo = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    // Al apretarla se ilumina un poco, como una tecla de la pantallita
                    if (apretada) drawCircle(colorIluminada, alto * 0.95f, c)
                    drawPath(flecha, if (apretada) colorApretada else colorSuelta, style = trazo)
                }
            },
        )
    }
}
