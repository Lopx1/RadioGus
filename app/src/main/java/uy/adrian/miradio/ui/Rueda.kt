package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Cuántos grados gira la rueda por unidad (MHz, kHz o radio). */
private fun gradosPorUnidad(banda: Banda) = when (banda) {
    Banda.FM -> 24f
    Banda.AM -> 0.25f
    Banda.WEB -> 9f
}

/**
 * Skin "Rueda": una perilla grande con la escala alrededor. Se gira con el dedo;
 * la aguja roja queda fija arriba y al soltar engancha la radio más cercana.
 */
@Composable
fun Rueda(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    modifier: Modifier = Modifier,
    escalaNumeros: Float = 1f,
) {
    val medidor = rememberTextMeasurer()
    val rango = rangoDial(banda, emisoras.size)
    val gpu = gradosPorUnidad(banda)
    val valorActual by rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)

    Canvas(
        modifier.pointerInput(banda, emisoras.size) {
            fun angulo(p: Offset): Float =
                Math.toDegrees(atan2((p.y - size.height / 2f).toDouble(), (p.x - size.width / 2f).toDouble())).toFloat()
            var v = valorActual
            var previo = 0f
            detectDragGestures(
                onDragStart = { p -> v = valorActual; previo = angulo(p) },
                onDragEnd = { soltar(v) },
                onDragCancel = { soltar(v) },
            ) { cambio, _ ->
                cambio.consume()
                val a = angulo(cambio.position)
                var d = a - previo
                if (d > 180f) d -= 360f
                if (d < -180f) d += 360f
                previo = a
                // Girar la rueda a la derecha trae los números de la izquierda
                v = (v - d / gpu).coerceIn(rango.start, rango.endInclusive)
                mover(v)
            }
        },
    ) {
        val c = center
        val r = size.minDimension / 2f * 0.96f
        val estiloNumero = TextStyle(color = Retro.digito, fontSize = (r / 11f * escalaNumeros).toSp(), fontWeight = FontWeight.Bold)

        // Aro y fondo
        drawCircle(Color(0xFF111111), r, c)
        drawCircle(Retro.visor, r * 0.97f, c)

        fun anguloDe(x: Float) = -90f + (x - valor) * gpu
        fun visible(ang: Float) = abs(ang + 90f) <= 150f
        fun punto(ang: Float, radio: Float): Offset {
            val rad = Math.toRadians(ang.toDouble())
            return Offset(c.x + radio * cos(rad).toFloat(), c.y + radio * sin(rad).toFloat())
        }
        fun raya(x: Float, grande: Boolean) {
            val ang = anguloDe(x)
            if (!visible(ang)) return
            val adentro = if (grande) r * 0.80f else r * 0.86f
            drawLine(
                if (grande) Retro.digito else Retro.textoSuave,
                punto(ang, adentro), punto(ang, r * 0.94f),
                if (grande) 3.dp.toPx() else 1.5.dp.toPx(),
            )
        }
        fun numero(x: Float, texto: String) {
            val ang = anguloDe(x)
            if (!visible(ang)) return
            val medido = medidor.measure(texto, estiloNumero)
            val p = punto(ang, r * 0.68f)
            drawText(medido, topLeft = Offset(p.x - medido.size.width / 2f, p.y - medido.size.height / 2f))
        }

        when (banda) {
            Banda.FM -> {
                var f = 88
                while (f <= 108) {
                    raya(f.toFloat(), true)
                    if (f < 108) raya(f + 0.5f, false)
                    if (f % 2 == 0) numero(f.toFloat(), f.toString())
                    f++
                }
            }
            Banda.AM -> {
                var f = 550
                while (f <= 1700) {
                    raya(f.toFloat(), f % 100 == 0)
                    if (f % 100 == 0) numero(f.toFloat(), (f / 10).toString())
                    f += 50
                }
            }
            Banda.WEB -> {
                for (i in emisoras.indices) {
                    raya(i.toFloat(), i % 5 == 0)
                    if (i % 5 == 0) numero(i.toFloat(), (i + 1).toString())
                }
            }
        }

        // Puntitos de las radios
        emisoras.forEach { e ->
            val ang = anguloDe(posicionEnDial(e, emisoras))
            if (visible(ang)) {
                val centro = punto(ang, r * 0.975f)
                if (e.tieneSenal) drawCircle(Retro.linea, 3.dp.toPx(), centro)
                else drawCircle(Retro.sinSenal, 2.4.dp.toPx(), centro, style = Stroke(1.2.dp.toPx()))
            }
        }

        perilla(c, r, -(valor - rango.start) * gpu)

        // Aguja fija arriba
        drawLine(Retro.aguja, Offset(c.x, c.y - r * 0.99f), Offset(c.x, c.y - r * 0.56f), 4.dp.toPx())
        val punta = Path().apply {
            moveTo(c.x - 9.dp.toPx(), c.y - r - 4.dp.toPx())
            lineTo(c.x + 9.dp.toPx(), c.y - r - 4.dp.toPx())
            lineTo(c.x, c.y - r + 10.dp.toPx())
            close()
        }
        drawPath(punta, Retro.aguja)
    }
}

/** Perilla del centro con estrías que giran junto con la rueda. */
private fun DrawScope.perilla(c: Offset, r: Float, giro: Float) {
    drawCircle(Color(0xFF3C3C3C), r * 0.44f, c)
    for (k in 0 until 36) {
        val rad = Math.toRadians((giro + k * 10f).toDouble())
        val a = Offset(c.x + r * 0.37f * cos(rad).toFloat(), c.y + r * 0.37f * sin(rad).toFloat())
        val b = Offset(c.x + r * 0.44f * cos(rad).toFloat(), c.y + r * 0.44f * sin(rad).toFloat())
        drawLine(Color(0xFF262626), a, b, 2.dp.toPx())
    }
    drawCircle(Color(0xFF2E2E2E), r * 0.34f, c)
    val rad = Math.toRadians((giro - 90f).toDouble())
    drawLine(
        Color(0xFFBDBDBD),
        Offset(c.x + r * 0.10f * cos(rad).toFloat(), c.y + r * 0.10f * sin(rad).toFloat()),
        Offset(c.x + r * 0.30f * cos(rad).toFloat(), c.y + r * 0.30f * sin(rad).toFloat()),
        4.dp.toPx(),
    )
}
