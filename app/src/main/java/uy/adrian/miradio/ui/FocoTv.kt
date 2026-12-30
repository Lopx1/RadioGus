package uy.adrian.miradio.ui

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// ---------- Control remoto de la tele (D-pad): foco bien visible y teclas ----------

/** true dentro de los bloques mientras se edita el diseño: ahí los botones no toman el foco del control. */
val LocalEditandoDiseno = compositionLocalOf { false }

/** Grosor del borde de foco: se tiene que ver de lejos, desde el sillón. */
private val GROSOR_FOCO = 4.dp

/** Puente entre MainActivity (teclas que nadie usó) y la pantalla principal (que tiene el dial). */
object ControlRemoto {
    /** Cada vez que sube, la pantalla principal le da el foco al dial si nada lo tiene. */
    var pedidosDeFoco by mutableIntStateOf(0)
        private set

    /** true mientras se ve el video de YouTube en el dial: ahí no aparece la pantalla grande. */
    var viendoVideo by mutableStateOf(false)

    /** true mientras la pantalla principal está a la vista (la que sabe adónde mandar el foco). */
    var radioALaVista = false

    fun pedirFoco() {
        pedidosDeFoco++
    }

    /** Tele o aparato sin pantalla táctil: ahí se arranca con el foco puesto en el dial. */
    fun sinTactil(context: Context): Boolean {
        val tele = (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
        return tele || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }
}

/**
 * OK mantenido con el control: una repetición de la tecla cuando ya pasó medio segundo desde que se apretó
 * (o cuando Android la marcó como "mantenida", que es lo que manda `adb shell input keyevent --longpress`).
 */
fun okMantenidoYa(ev: android.view.KeyEvent, desde: Long): Boolean =
    ev.repeatCount > 0 && (ev.eventTime - desde >= 500L || (ev.flags and android.view.KeyEvent.FLAG_LONG_PRESS) != 0)

/**
 * Borde grueso del color del visor (y un poco más grande) cuando el elemento tiene el foco del control remoto.
 * Va ANTES de lo que toma el foco (focusable, clickable, un TextButton…): también se prende si el
 * foco lo tiene algo de adentro. Con el dedo no cambia nada: en el teléfono nunca hay foco.
 */
@Composable
fun Modifier.focoTv(
    forma: Shape = RoundedCornerShape(8.dp),
    /** Cuánto se agranda con el foco (1 = nada, para bloques grandes). */
    agrandar: Float = 1.05f,
    grosor: Dp = GROSOR_FOCO,
): Modifier {
    var enfocado by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(if (enfocado) agrandar else 1f, label = "focoTv")
    return this
        .onFocusChanged { enfocado = it.hasFocus }
        .graphicsLayer {
            scaleX = escala
            scaleY = escala
        }
        .then(
            if (enfocado) {
                Modifier.background(Color.White.copy(alpha = 0.08f), forma).border(grosor, Retro.digito, forma)
            } else Modifier,
        )
}

/**
 * Mantener apretado OK (más de medio segundo) hace lo mismo que mantener el dedo: `combinedClickable` no lo hace
 * con el control. Va ANTES de él. Solo cuenta con el foco puesto acá, no en un botón de adentro (la estrella).
 * [alSoltar]: espera a que se suelte. Es para lo que abre un cartel: si no, el soltar le tocaría un botón.
 */
@Composable
fun Modifier.okMantenido(alSoltar: Boolean = false, alMantener: (() -> Unit)?): Modifier {
    if (alMantener == null) return this
    val hacer by rememberUpdatedState(alMantener)
    // Cuándo se apretó OK (0 = no se vio), si ya se avisó y si el foco es de acá
    val desde = remember { longArrayOf(0L) }
    val avisado = remember { booleanArrayOf(false) }
    val propio = remember { booleanArrayOf(false) }
    return onFocusChanged {
        propio[0] = it.isFocused
        desde[0] = 0L
    }.onPreviewKeyEvent { ev ->
        val esOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
        if (!esOk || !propio[0]) return@onPreviewKeyEvent false
        when (ev.type) {
            KeyEventType.KeyDown -> if (ev.nativeKeyEvent.repeatCount == 0) {
                desde[0] = ev.nativeKeyEvent.eventTime
                avisado[0] = false
                false
            } else {
                // Sin haber visto cuándo se apretó no se hace nada: la tecla venía de otro lado
                if (desde[0] != 0L && !avisado[0] && okMantenidoYa(ev.nativeKeyEvent, desde[0])) {
                    avisado[0] = true
                    if (!alSoltar) hacer()
                }
                true
            }
            // Si ya se hizo lo de mantener, soltar OK no tiene que contar como un toque
            KeyEventType.KeyUp -> avisado[0].also {
                avisado[0] = false
                if (it && alSoltar) hacer()
            }
            else -> false
        }
    }
}

/** Tiempo máximo entre dos OK cortos para avisar que la pausa es con OK mantenido. */
private const val OK_DOBLE_MS = 1_500L

/**
 * "Agarrar con OK" para perillas y dial (solo control remoto). Sin agarrar, ‹ › ↑ ↓ no se usan: el foco
 * pasa a otro bloque. OK corto agarra o suelta; agarrada, ‹ › hacen lo suyo y ↑ ↓ no se escapan del bloque
 * (el dial de YouTube, que se las queda antes, es la excepción). OK mantenido llama a [onOkLargo] sin
 * cambiar el agarre. Dos OK cortos seguidos (menos de 1,5 s, sin ‹ › en el medio) llaman a [onDosOk].
 * Agarrada, el bloque se ve con un borde más grueso que late. Va DESPUÉS de [focoTv] y ANTES del focusable.
 * Perder el foco suelta. El plazo de 6 s sin tocar nada lo maneja quien guarda el estado ([onTecla] avisa).
 */
@Composable
fun Modifier.agarreTv(
    agarrada: Boolean,
    onAgarrar: () -> Unit,
    onSoltar: () -> Unit,
    onIzquierda: () -> Boolean,
    onDerecha: () -> Boolean,
    onOkLargo: () -> Unit,
    onDosOk: () -> Unit,
    /** Cualquier tecla usada con el bloque agarrado (para reiniciar el plazo de 6 s). */
    onTecla: () -> Unit,
): Modifier {
    val okAbajo = remember { booleanArrayOf(false) }
    val okLargo = remember { booleanArrayOf(false) }
    val okDesde = remember { longArrayOf(0L) }
    val ultimoCorto = remember { longArrayOf(0L) }
    val pulso = pulsoEdicion(agarrada)
    return this
        .onFocusChanged { if (!it.hasFocus) onSoltar() }
        .drawWithContent {
            drawContent()
            if (agarrada) {
                val p = pulso.value
                val esquina = CornerRadius(6.dp.toPx())
                val g = 10.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = 0.08f + 0.10f * p), cornerRadius = esquina)
                drawRoundRect(
                    Retro.digito.copy(alpha = 0.5f + 0.5f * p),
                    Offset(g / 2f, g / 2f), Size(size.width - g, size.height - g), esquina, style = Stroke(g),
                )
            }
        }
        .onKeyEvent { ev ->
            val esOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
            if (esOk) {
                val nativo = ev.nativeKeyEvent
                when (ev.type) {
                    KeyEventType.KeyDown -> {
                        if (nativo.repeatCount == 0) {
                            okDesde[0] = nativo.eventTime
                            okLargo[0] = false
                            okAbajo[0] = true
                        } else if (okAbajo[0] && !okLargo[0] && okMantenidoYa(nativo, okDesde[0])) {
                            okLargo[0] = true
                            if (agarrada) onTecla()
                            onOkLargo()
                        }
                        true
                    }
                    KeyEventType.KeyUp -> {
                        if (!okAbajo[0]) return@onKeyEvent false
                        okAbajo[0] = false
                        if (okLargo[0]) {
                            okLargo[0] = false
                        } else {
                            if (agarrada) onSoltar() else onAgarrar()
                            val ahora = nativo.eventTime
                            if (ultimoCorto[0] != 0L && ahora - ultimoCorto[0] < OK_DOBLE_MS) {
                                ultimoCorto[0] = 0L
                                onDosOk()
                            } else {
                                ultimoCorto[0] = ahora
                            }
                        }
                        true
                    }
                    else -> false
                }
            } else if (ev.type == KeyEventType.KeyDown && agarrada) {
                when (ev.key) {
                    Key.DirectionLeft -> { ultimoCorto[0] = 0L; onTecla(); onIzquierda() }
                    Key.DirectionRight -> { ultimoCorto[0] = 0L; onTecla(); onDerecha() }
                    // Agarrada, arriba y abajo no se escapan del bloque
                    Key.DirectionUp, Key.DirectionDown -> { onTecla(); true }
                    else -> false
                }
            } else false
        }
}

/**
 * Indicación de todos los botones de la app (clickable, selectable, combinedClickable): la onda de
 * siempre al tocar y, con el foco del control remoto, el borde naranja grueso y un poco más claro.
 * Se pone una sola vez en [TemaRadio].
 */
class IndicacionTv(private val base: IndicationNodeFactory) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        NodoFocoTv(interactionSource, base.create(interactionSource))

    override fun equals(other: Any?): Boolean = other is IndicacionTv && other.base == base

    override fun hashCode(): Int = base.hashCode()
}

private class NodoFocoTv(
    private val fuente: InteractionSource,
    onda: DelegatableNode,
) : DelegatingNode(), DrawModifierNode {
    private var enfocado = false

    init {
        // La onda al tocar queda igual que antes
        delegate(onda)
    }

    override fun onAttach() {
        coroutineScope.launch {
            val focos = mutableListOf<FocusInteraction.Focus>()
            fuente.interactions.collect { i ->
                when (i) {
                    is FocusInteraction.Focus -> focos.add(i)
                    is FocusInteraction.Unfocus -> focos.remove(i.focus)
                }
                val ahora = focos.isNotEmpty()
                if (ahora != enfocado) {
                    enfocado = ahora
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!enfocado) return
        val g = GROSOR_FOCO.toPx()
        val esquina = CornerRadius(8.dp.toPx())
        drawRoundRect(Color.White.copy(alpha = 0.12f), cornerRadius = esquina)
        drawRoundRect(
            Retro.digito,
            topLeft = Offset(g / 2f, g / 2f),
            size = Size(size.width - g, size.height - g),
            cornerRadius = esquina,
            style = Stroke(g),
        )
    }
}
