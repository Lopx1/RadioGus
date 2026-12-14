package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import uy.adrian.miradio.data.TipoClima
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val SolCalido = Color(0xFFFFC233)
private val LunaClara = Color(0xFFFFE9A8)
private val RayoAmarillo = Color(0xFFFFD60A)

/**
 * Dibujo del clima hecho con Canvas (sin imágenes ni emojis): formas simples y gruesas para verse
 * de lejos. La nube y la niebla van en [color] (el del visor); el sol y el rayo, amarillos.
 * [esDeDia] solo cambia el sol por la luna.
 */
@Composable
fun IconoClima(tipo: TipoClima, esDeDia: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = minOf(size.width, size.height)
        val dx = (size.width - s) / 2f
        val dy = (size.height - s) / 2f
        translate(dx, dy) {
            when (tipo) {
                TipoClima.DESPEJADO ->
                    if (esDeDia) sol(Offset(s * 0.5f, s * 0.5f), s * 0.24f)
                    else luna(Offset(s * 0.5f, s * 0.5f), s * 0.34f)
                TipoClima.SOL_NUBE -> {
                    if (esDeDia) sol(Offset(s * 0.36f, s * 0.36f), s * 0.17f)
                    else luna(Offset(s * 0.36f, s * 0.36f), s * 0.25f)
                    nube(s * 0.22f, s * 0.38f, s * 0.74f, color)
                }
                TipoClima.NUBE -> nube(s * 0.06f, s * 0.24f, s * 0.88f, color)
                TipoClima.NIEBLA -> {
                    val g = s * 0.10f
                    val anchos = listOf(0.80f, 0.62f, 0.80f, 0.50f)
                    anchos.forEachIndexed { i, a ->
                        val y = s * (0.24f + i * 0.17f)
                        val x0 = if (i % 2 == 0) s * 0.10f else s * 0.28f
                        drawLine(color, Offset(x0, y), Offset(x0 + s * a, y), strokeWidth = g, cap = StrokeCap.Round)
                    }
                }
                TipoClima.LLUVIA -> {
                    nube(s * 0.08f, s * 0.08f, s * 0.84f, color)
                    val gota = lerp(color, Color.White, 0.6f)
                    for (i in 0..2) {
                        val x = s * (0.30f + i * 0.20f)
                        drawLine(gota, Offset(x + s * 0.05f, s * 0.68f), Offset(x - s * 0.03f, s * 0.86f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
                    }
                }
                TipoClima.NIEVE -> {
                    nube(s * 0.08f, s * 0.08f, s * 0.84f, color)
                    for (i in 0..2) {
                        val x = s * (0.30f + i * 0.20f)
                        drawCircle(Color.White, radius = s * 0.065f, center = Offset(x, if (i == 1) s * 0.86f else s * 0.75f))
                    }
                }
                TipoClima.TORMENTA -> {
                    nube(s * 0.08f, s * 0.06f, s * 0.84f, color)
                    val rayo = Path().apply {
                        moveTo(s * 0.54f, s * 0.58f)
                        lineTo(s * 0.34f, s * 0.80f)
                        lineTo(s * 0.48f, s * 0.80f)
                        lineTo(s * 0.40f, s * 0.97f)
                        lineTo(s * 0.68f, s * 0.72f)
                        lineTo(s * 0.54f, s * 0.72f)
                        lineTo(s * 0.62f, s * 0.58f)
                        close()
                    }
                    drawPath(rayo, RayoAmarillo)
                }
            }
        }
    }
}

/** Nube que ocupa de [x] a [x]+[w] de ancho y unos 0,62 de [w] de alto, desde [y]. */
private fun DrawScope.nube(x: Float, y: Float, w: Float, color: Color) {
    drawRoundRect(color, Offset(x, y + w * 0.30f), Size(w, w * 0.32f), CornerRadius(w * 0.16f))
    drawCircle(color, radius = w * 0.27f, center = Offset(x + w * 0.56f, y + w * 0.29f))
    drawCircle(color, radius = w * 0.20f, center = Offset(x + w * 0.29f, y + w * 0.40f))
}

private fun DrawScope.sol(centro: Offset, r: Float) {
    drawCircle(SolCalido, radius = r, center = centro)
    val grosor = r * 0.30f
    for (i in 0 until 8) {
        val a = i * PI.toFloat() / 4f
        val desde = Offset(centro.x + cos(a) * r * 1.40f, centro.y + sin(a) * r * 1.40f)
        val hasta = Offset(centro.x + cos(a) * r * 1.85f, centro.y + sin(a) * r * 1.85f)
        drawLine(SolCalido, desde, hasta, strokeWidth = grosor, cap = StrokeCap.Round)
    }
}

/** Luna creciente: un círculo al que se le resta otro corrido. */
private fun DrawScope.luna(centro: Offset, r: Float) {
    val entera = Path().apply { addOval(androidx.compose.ui.geometry.Rect(centro, r * 0.62f)) }
    val resta = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(Offset(centro.x + r * 0.42f, centro.y - r * 0.26f), r * 0.55f))
    }
    drawPath(Path.combine(PathOperation.Difference, entera, resta), LunaClara)
}
