package uy.adrian.miradio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Dibujo de las perillas de sintonía y volumen, para que las dos se vean iguales.
 * Ángulos en grados de pantalla: 0 = derecha, 90 = abajo, -90 = arriba.
 */

/** Medidas de una perilla dentro de su lienzo, en proporción del radio total. */
internal const val ANILLO_ADENTRO = 0.86f
internal const val ANILLO_LARGA = 0.80f
internal const val ANILLO_AFUERA = 0.98f
internal const val BISEL = 0.76f
internal const val CARA = 0.66f

internal fun DrawScope.punto(c: Offset, ang: Float, radio: Float): Offset {
    val rad = Math.toRadians(ang.toDouble())
    return Offset(c.x + radio * cos(rad).toFloat(), c.y + radio * sin(rad).toFloat())
}

/** Diferencia entre dos ángulos, de 0 a 180. */
internal fun distanciaAngular(a: Float, b: Float): Float {
    val d = abs(((a - b) % 360f + 540f) % 360f - 180f)
    return d
}

/**
 * Anillo de rayitas finas alrededor, más largas cada [cadaLarga]. [encendida] dice cuáles van con el
 * color acento del tema (las demás, tenues del color de la escala).
 */
internal fun DrawScope.anilloRayitas(
    rayitas: Int,
    inicio: Float,
    barrido: Float,
    cadaLarga: Int,
    cerrado: Boolean,
    encendida: (k: Int, angulo: Float) -> Boolean,
) {
    val c = center
    val r = size.minDimension / 2f
    val tramos = if (cerrado) rayitas else rayitas - 1
    for (k in 0 until rayitas) {
        val ang = inicio + barrido * k / tramos.coerceAtLeast(1)
        val larga = k % cadaLarga == 0 || (!cerrado && k == rayitas - 1)
        val prendida = encendida(k, ang)
        drawLine(
            if (prendida) Retro.acentoTema else Retro.escala.copy(alpha = if (larga) 0.75f else 0.45f),
            punto(c, ang, r * (if (larga) ANILLO_LARGA else ANILLO_ADENTRO)), punto(c, ang, r * ANILLO_AFUERA),
            (if (prendida) 2.4f else if (larga) 2f else 1.3f).dp.toPx(), cap = StrokeCap.Round,
        )
    }
}

/**
 * Perilla de aluminio cepillado: aro cromado biselado con sombra, cara con brillo cónico quieto
 * (dos brillos opuestos, como una cruz de luz) y rayitas circulares de cepillado. Lo único que gira
 * es la marca de color, que apunta a [anguloMarca].
 */
internal fun DrawScope.perillaMetal(anguloMarca: Float) {
    val c = center
    val r = size.minDimension / 2f
    val rBisel = r * BISEL
    val rCara = r * CARA

    // Sombra suave debajo (varias capas para que sea difusa)
    for (i in 4 downTo 1) {
        drawCircle(Color.Black.copy(alpha = 0.10f), rBisel + i * 1.6.dp.toPx(), c + Offset(0f, (1 + i).dp.toPx()))
    }

    // Aro cromado: brillo barrido, con la luz arriba a la izquierda
    drawCircle(
        Brush.sweepGradient(
            listOf(
                Color(0xFF6E7378), Color(0xFFDDE1E4), Color(0xFF8B9095), Color(0xFF4E5257),
                Color(0xFF8B9095), Color(0xFFF2F4F5), Color(0xFF8B9095), Color(0xFF4E5257), Color(0xFF6E7378),
            ),
            center = c,
        ),
        rBisel, c,
    )
    // Bisel: borde de afuera oscuro y uno de adentro claro arriba / oscuro abajo
    drawCircle(Color.Black.copy(alpha = 0.55f), rBisel, c, style = Stroke(1.2.dp.toPx()))
    drawCircle(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.55f)),
            start = Offset(c.x - rBisel, c.y - rBisel), end = Offset(c.x + rBisel, c.y + rBisel),
        ),
        rCara + 1.dp.toPx(), c, style = Stroke(1.6.dp.toPx()),
    )

    // Cara de aluminio con brillo cónico quieto: dos brillos opuestos (arriba-izq y abajo-der)
    drawCircle(
        Brush.sweepGradient(
            listOf(
                Color(0xFFA9AEB2), Color(0xFFEDEFF0), Color(0xFFA9AEB2), Color(0xFF6F7478),
                Color(0xFFA9AEB2), Color(0xFFF4F5F6), Color(0xFFA9AEB2), Color(0xFF6F7478), Color(0xFFA9AEB2),
            ),
            center = c,
        ),
        rCara, c,
    )
    // Cepillado: rayitas circulares finas, claras y oscuras alternadas
    val paso = 1.4.dp.toPx()
    var radio = paso
    var k = 0
    while (radio < rCara - paso * 0.5f) {
        drawCircle(
            if (k % 2 == 0) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f),
            radio, c, style = Stroke(0.6.dp.toPx()),
        )
        radio += paso
        k++
    }
    // Un velo apenas más oscuro abajo, para que tenga volumen
    drawCircle(
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), startY = c.y - rCara, endY = c.y + rCara),
        rCara, c,
    )

    // Marca: ranura oscura con el color fuerte del tema adentro, del centro casi hasta el borde
    val desde = punto(c, anguloMarca, rCara * 0.30f)
    val hasta = punto(c, anguloMarca, rCara * 0.93f)
    val grosor = (r * 0.075f).coerceIn(3.dp.toPx(), 7.dp.toPx())
    drawLine(Color.Black.copy(alpha = 0.65f), desde, hasta, grosor + 2.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Retro.aguja, desde, hasta, grosor, cap = StrokeCap.Round)
    // Brillito sobre la marca, del lado de la luz
    drawLine(Color.White.copy(alpha = 0.30f), desde, hasta, (grosor * 0.25f).coerceAtLeast(1f), cap = StrokeCap.Round)
}

/** Texto chico (MIN / MAX) centrado en un punto. */
internal fun DrawScope.rotulo(medidor: TextMeasurer, texto: String, centro: Offset, letraPx: Float) {
    val m = medidor.measure(
        texto,
        TextStyle(color = Retro.escala, fontSize = letraPx.toSp(), fontWeight = FontWeight.Bold),
    )
    drawText(m, topLeft = Offset(centro.x - m.size.width / 2f, centro.y - m.size.height / 2f))
}
