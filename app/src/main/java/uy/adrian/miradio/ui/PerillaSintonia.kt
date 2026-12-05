package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Grados que gira la perilla por unidad: de punta a punta del dial son unas tres vueltas. */
private fun gradosPorUnidad(banda: Banda, cantidadWeb: Int): Float = when (banda) {
    Banda.FM -> 1080f / 20.5f
    Banda.AM -> 1080f / 1180f
    Banda.WEB -> (1080f / maxOf(1, cantidadWeb - 1)).coerceIn(6f, 30f)
}

/**
 * Perilla de sintonía del modo Knob, en su propio bloque: se gira con el dedo (a la derecha, la aguja
 * va a la derecha) y al soltar engancha la radio más cercana. Mide lo mismo que la de volumen
 * con la misma caja y la misma escala, para que las dos se vean iguales en las puntas.
 */
@Composable
fun PerillaSintonia(
    banda: Banda,
    emisoras: List<Emisora>,
    valor: Float,
    onMover: (Float) -> Unit,
    onSoltar: (Float) -> Unit,
    modifier: Modifier = Modifier,
    escala: Float = 1f,
) {
    val rango = rangoDial(banda, emisoras.size)
    val gpu = gradosPorUnidad(banda, emisoras.size)
    val valorActual by rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val densidad = LocalDensity.current
        val medidor = rememberTextMeasurer()
        // Misma cuenta que la perilla de volumen; solo si "SINTONÍA" no entra en el ancho, se achica la letra
        val letraBase = (12 * escala).coerceAtLeast(9f)
        val anchoTexto = medidor.measure(
            "SINTONÍA",
            TextStyle(fontSize = letraBase.sp, fontWeight = FontWeight.Bold, letterSpacing = (letraBase * 0.12f).sp),
        ).size.width
        val anchoDisponible = with(densidad) { maxWidth.toPx() } * 0.95f
        val letra = if (anchoTexto > anchoDisponible && anchoTexto > 0) letraBase * anchoDisponible / anchoTexto else letraBase
        val altoTexto = with(densidad) { (letraBase * 1.5f).sp.toDp() }
        val lado = minOf(maxWidth, maxHeight - altoTexto - 4.dp).coerceAtLeast(40.dp)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Canvas(
                Modifier
                    .size(lado)
                    .semantics { contentDescription = "Perilla de sintonía. Girala para cambiar de radio" }
                    .pointerInput(banda, emisoras.size) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        fun angulo(p: Offset): Float =
                            Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat()
                        var v = valorActual
                        var previo = 0f
                        detectDragGestures(
                            onDragStart = { p -> v = valorActual; previo = angulo(p) },
                            onDragEnd = { soltar(v) },
                            onDragCancel = { soltar(v) },
                        ) { cambio, _ ->
                            cambio.consume()
                            val p = cambio.position
                            val a = angulo(p)
                            // Muy cerca del centro el ángulo salta: ahí no se cuenta
                            if (hypot(p.x - c.x, p.y - c.y) > size.width * 0.10f) {
                                var d = a - previo
                                if (d > 180f) d -= 360f
                                if (d < -180f) d += 360f
                                v = (v + d / gpu).coerceIn(rango.start, rango.endInclusive)
                                mover(v)
                            }
                            previo = a
                        }
                    },
            ) {
                dibujarPerillaSintonia((valor - rango.start) * gpu)
            }
            Text(
                "SINTONÍA", color = Retro.textoSuave, fontSize = letra.sp, softWrap = false,
                fontWeight = FontWeight.Bold, letterSpacing = (letra * 0.12f).sp, maxLines = 1,
            )
        }
    }
}

/**
 * Rayitas fijas alrededor (como la escala de la de volumen) y adentro la perilla de baquelita
 * con estrías y una marquita que giran con el dial.
 */
private fun DrawScope.dibujarPerillaSintonia(giro: Float) {
    val c = center
    val r = size.minDimension / 2f
    fun punto(ang: Float, radio: Float): Offset {
        val rad = Math.toRadians(ang.toDouble())
        return Offset(c.x + radio * cos(rad).toFloat(), c.y + radio * sin(rad).toFloat())
    }

    // Escala fija alrededor: rayitas parejas, una más larga arriba
    val rayas = 36
    for (k in 0 until rayas) {
        val ang = -90f + k * (360f / rayas)
        val grande = k % 9 == 0
        drawLine(
            Retro.textoSuave.copy(alpha = if (grande) 0.85f else 0.5f),
            punto(ang, r * (if (grande) 0.84f else 0.88f)), punto(ang, r * 0.97f),
            (if (grande) 2.5f else 1.6f).dp.toPx(), cap = StrokeCap.Round,
        )
    }

    // Perilla
    val rp = r * 0.80f
    drawCircle(Color.Black.copy(alpha = 0.5f), rp, c + Offset(0f, 3.dp.toPx()))
    drawCircle(Color(0xFF151515), rp, c)

    // Borde con estrías que giran
    val rEstrias = rp * 0.94f
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFF555555), Color(0xFF262626)), center = c + Offset(-rp * 0.3f, -rp * 0.35f), radius = rp * 1.6f),
        rEstrias, c,
    )
    val estrias = 40
    for (k in 0 until estrias) {
        val ang = giro + k * (360f / estrias)
        drawLine(Color(0xFF1A1A1A), punto(ang, rEstrias * 0.84f), punto(ang, rEstrias), (rp * 0.035f).coerceAtLeast(1.5.dp.toPx()))
    }

    // Tapa del centro, un poco más clara arriba
    val rTapa = rEstrias * 0.80f
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFF4A4A4A), Color(0xFF2A2A2A)), center = c + Offset(-rTapa * 0.25f, -rTapa * 0.3f), radius = rTapa * 1.4f),
        rTapa, c,
    )
    drawCircle(Color.White.copy(alpha = 0.06f), rTapa, c, style = Stroke(1.dp.toPx()))

    // Marquita (arriba cuando el dial está al principio)
    val ang = giro - 90f
    drawLine(
        Color(0xFFE6E6E6), punto(ang, rTapa * 0.45f), punto(ang, rTapa * 0.90f),
        (rp * 0.07f).coerceIn(2.5.dp.toPx(), 6.dp.toPx()), cap = StrokeCap.Round,
    )
}
