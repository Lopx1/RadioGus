package uy.adrian.miradio.ui

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * Dibujo de las perillas de sintonía y volumen, para que las dos se vean iguales.
 * Ángulos en grados de pantalla: 0 = derecha, 90 = abajo, -90 = arriba.
 *
 * Todo lo que no cambia al girar (pinceles, medidas, textos medidos, rayitas) se arma una sola vez
 * en un drawWithCache (las funciones "preparar…" de acá, que se llaman adentro del bloque del caché);
 * en cada cuadro solo se dibuja, leyendo el valor actual adentro de onDrawBehind.
 */

/** Medidas de una perilla dentro de su lienzo, en proporción del radio total. */
internal const val ANILLO_ADENTRO = 0.86f
internal const val ANILLO_LARGA = 0.80f
internal const val ANILLO_AFUERA = 0.98f
internal const val BISEL = 0.76f
internal const val CARA = 0.66f

internal fun punto(c: Offset, ang: Float, radio: Float): Offset {
    val rad = Math.toRadians(ang.toDouble())
    return Offset(c.x + radio * cos(rad).toFloat(), c.y + radio * sin(rad).toFloat())
}

/** Diferencia entre dos ángulos, de 0 a 180. */
internal fun distanciaAngular(a: Float, b: Float): Float {
    val d = abs(((a - b) % 360f + 540f) % 360f - 180f)
    return d
}

/** Ángulo (en grados de pantalla) del punto [p] visto desde el centro [c]. */
internal fun anguloDesde(c: Offset, p: Offset): Float =
    Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat()

/** Lleva una diferencia de ángulos al rango -180 a 180 (el camino corto), para sumar vueltas sin saltos. */
internal fun diferenciaCorta(d: Float): Float {
    var r = d
    if (r > 180f) r -= 360f
    if (r < -180f) r += 360f
    return r
}

// ---------------------------------------------------------------- Medidas y rótulo de abajo

/**
 * Lado del lienzo cuadrado de la perilla, tamaño de la letra de su rótulo (en sp) y si el rótulo se muestra.
 * En un bloque tan chico que no entran perilla y rótulo, queda solo la perilla (chica pero entera).
 */
internal class MedidasPerilla(val lado: Dp, val letra: Float, val conRotulo: Boolean = true)

/**
 * Las medidas de una perilla con su rótulo abajo, iguales para sintonía y volumen: la letra es
 * (12 × [escala]) sp, sin pasar de lo que deja el alto del bloque, y solo si [texto] no entra en el ancho se
 * achica. El texto se mide una sola vez (no en cada cuadro del giro). Con la letra al máximo la perilla no
 * desaparece ni se sale del bloque: antes se saca el rótulo.
 */
@Composable
internal fun BoxWithConstraintsScope.medidasPerilla(medidor: TextMeasurer, texto: String, escala: Float): MedidasPerilla {
    val densidad = LocalDensity.current
    val letraBase = (12 * escala).coerceAtMost(maxHeight.value * 0.2f).coerceAtLeast(9f)
    val anchoTexto = remember(medidor, texto, letraBase) {
        medidor.measure(
            texto,
            TextStyle(fontSize = letraBase.sp, fontWeight = FontWeight.Bold, letterSpacing = (letraBase * 0.12f).sp),
        ).size.width
    }
    val anchoDisponible = with(densidad) { maxWidth.toPx() } * 0.95f
    val letra = if (anchoTexto > anchoDisponible && anchoTexto > 0) letraBase * anchoDisponible / anchoTexto else letraBase
    val altoTexto = with(densidad) { (letraBase * 1.5f).sp.toDp() }
    val ladoConRotulo = minOf(maxWidth, maxHeight - altoTexto - 4.dp)
    return if (ladoConRotulo >= 36.dp) {
        MedidasPerilla(ladoConRotulo, letra)
    } else {
        // No entra el rótulo: solo la perilla, del tamaño que dé el bloque
        MedidasPerilla(minOf(maxWidth, maxHeight).coerceAtLeast(16.dp), letra, conRotulo = false)
    }
}

/** El rótulo de abajo de una perilla ("SINTONÍA", "VOLUMEN"), con la letra de [medidasPerilla]. */
@Composable
internal fun RotuloPerilla(texto: String, letra: Float) {
    Text(
        texto, color = Retro.escala, fontSize = letra.sp, softWrap = false,
        fontWeight = FontWeight.Bold, letterSpacing = (letra * 0.12f).sp, maxLines = 1,
    )
}

// ---------------------------------------------------------------- Anillo de rayitas

/**
 * Anillo de rayitas finas alrededor, más largas cada [cadaLarga]. Se arma con [prepararAnillo] y
 * se dibuja con [dibujar]: ahí [encendida] dice cuáles van con el color acento del tema (las demás,
 * tenues del color de la escala).
 */
internal class AnilloRayitas(
    private val desde: Array<Offset>,
    private val hasta: Array<Offset>,
    private val angulos: FloatArray,
    private val larga: BooleanArray,
    private val colorAcento: Color,
    private val colorLarga: Color,
    private val colorCorta: Color,
    private val anchoAcento: Float,
    private val anchoLarga: Float,
    private val anchoCorta: Float,
) {
    fun dibujar(ds: DrawScope, encendida: (k: Int, angulo: Float) -> Boolean) {
        for (k in desde.indices) {
            val prendida = encendida(k, angulos[k])
            ds.drawLine(
                if (prendida) colorAcento else if (larga[k]) colorLarga else colorCorta,
                desde[k], hasta[k],
                if (prendida) anchoAcento else if (larga[k]) anchoLarga else anchoCorta,
                cap = StrokeCap.Round,
            )
        }
    }
}

internal fun CacheDrawScope.prepararAnillo(
    rayitas: Int,
    inicio: Float,
    barrido: Float,
    cadaLarga: Int,
    cerrado: Boolean,
): AnilloRayitas {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = minOf(size.width, size.height) / 2f
    val tramos = if (cerrado) rayitas else rayitas - 1
    val angulos = FloatArray(rayitas) { inicio + barrido * it / tramos.coerceAtLeast(1) }
    val larga = BooleanArray(rayitas) { it % cadaLarga == 0 || (!cerrado && it == rayitas - 1) }
    val desde = Array(rayitas) { punto(c, angulos[it], r * (if (larga[it]) ANILLO_LARGA else ANILLO_ADENTRO)) }
    val hasta = Array(rayitas) { punto(c, angulos[it], r * ANILLO_AFUERA) }
    val escala = Retro.escala
    return AnilloRayitas(
        desde, hasta, angulos, larga,
        colorAcento = Retro.acentoTema,
        colorLarga = escala.copy(alpha = 0.75f),
        colorCorta = escala.copy(alpha = 0.45f),
        anchoAcento = 2.4f.dp.toPx(), anchoLarga = 2f.dp.toPx(), anchoCorta = 1.3f.dp.toPx(),
    )
}

// ---------------------------------------------------------------- Rótulos chicos (MIN / MAX)

/** Texto chico ya medido y puesto en su lugar. Se arma con [prepararRotulo]. */
internal class RotuloMedido(private val texto: TextLayoutResult, private val arribaIzq: Offset) {
    fun dibujar(ds: DrawScope) = ds.drawText(texto, topLeft = arribaIzq)
}

/** Texto chico (MIN / MAX) centrado en [centro]; se mide acá, una sola vez, no en cada cuadro. */
internal fun CacheDrawScope.prepararRotulo(medidor: TextMeasurer, texto: String, centro: Offset, letraPx: Float): RotuloMedido {
    val m = medidor.measure(
        texto,
        TextStyle(color = Retro.escala, fontSize = letraPx.toSp(), fontWeight = FontWeight.Bold),
    )
    return RotuloMedido(m, Offset(centro.x - m.size.width / 2f, centro.y - m.size.height / 2f))
}

// ---------------------------------------------------------------- Perilla de metal

/**
 * Perilla de aluminio cepillado: aro cromado biselado con sombra, cara con brillo cónico quieto
 * (dos brillos opuestos, como una cruz de luz) y rayitas circulares de cepillado. Lo único que gira
 * es la marca de color, que apunta al ángulo que se le da al dibujar.
 *
 * Se llama dentro de un drawWithCache: arma pinceles y medidas una vez (por tamaño y tema) y devuelve
 * la función que dibuja cada cuadro, que solo calcula la marca.
 */
internal fun CacheDrawScope.prepararPerillaMetal(): DrawScope.(anguloMarca: Float) -> Unit {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = minOf(size.width, size.height) / 2f
    val rBisel = r * BISEL
    val rCara = r * CARA

    // Sombra suave debajo (varias capas para que sea difusa)
    val colorSombra = Color.Black.copy(alpha = 0.10f)
    val radiosSombra = FloatArray(4) { rBisel + (4 - it) * 1.6.dp.toPx() }
    val centrosSombra = Array(4) { c + Offset(0f, (1 + (4 - it)).dp.toPx()) }

    // Aro cromado: brillo barrido, con la luz arriba a la izquierda
    val aro = Brush.sweepGradient(
        listOf(
            Color(0xFF6E7378), Color(0xFFDDE1E4), Color(0xFF8B9095), Color(0xFF4E5257),
            Color(0xFF8B9095), Color(0xFFF2F4F5), Color(0xFF8B9095), Color(0xFF4E5257), Color(0xFF6E7378),
        ),
        center = c,
    )
    // Bisel: borde de afuera oscuro y uno de adentro claro arriba / oscuro abajo
    val bordeBisel = Color.Black.copy(alpha = 0.55f)
    val trazoBordeBisel = Stroke(1.2.dp.toPx())
    val biselAdentro = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.55f)),
        start = Offset(c.x - rBisel, c.y - rBisel), end = Offset(c.x + rBisel, c.y + rBisel),
    )
    val radioBiselAdentro = rCara + 1.dp.toPx()
    val trazoBiselAdentro = Stroke(1.6.dp.toPx())

    // Cara de aluminio con brillo cónico quieto: dos brillos opuestos (arriba-izq y abajo-der)
    val cara = Brush.sweepGradient(
        listOf(
            Color(0xFFA9AEB2), Color(0xFFEDEFF0), Color(0xFFA9AEB2), Color(0xFF6F7478),
            Color(0xFFA9AEB2), Color(0xFFF4F5F6), Color(0xFFA9AEB2), Color(0xFF6F7478), Color(0xFFA9AEB2),
        ),
        center = c,
    )
    // Cepillado: rayitas circulares finas, claras y oscuras alternadas (radios y colores ya listos)
    val paso = 1.4.dp.toPx()
    val radiosCepillo = ArrayList<Float>()
    run {
        var radio = paso
        while (radio < rCara - paso * 0.5f) {
            radiosCepillo += radio
            radio += paso
        }
    }
    val radiosCepilloArr = radiosCepillo.toFloatArray()
    val cepilloClaro = Color.White.copy(alpha = 0.07f)
    val cepilloOscuro = Color.Black.copy(alpha = 0.06f)
    val trazoCepillo = Stroke(0.6.dp.toPx())
    // Un velo apenas más oscuro abajo, para que tenga volumen
    val velo = Brush.verticalGradient(
        listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), startY = c.y - rCara, endY = c.y + rCara,
    )

    // Marca: ranura oscura con el color fuerte del tema adentro, del centro casi hasta el borde
    val grosor = (r * 0.075f).coerceIn(3.dp.toPx(), 7.dp.toPx())
    val ranura = Color.Black.copy(alpha = 0.65f)
    val anchoRanura = grosor + 2.dp.toPx()
    val colorMarca = Retro.aguja
    // Brillito sobre la marca, del lado de la luz
    val brilloMarca = Color.White.copy(alpha = 0.30f)
    val anchoBrillo = (grosor * 0.25f).coerceAtLeast(1f)
    val radioDesde = rCara * 0.30f
    val radioHasta = rCara * 0.93f

    return { anguloMarca ->
        for (i in 0 until 4) drawCircle(colorSombra, radiosSombra[i], centrosSombra[i])
        drawCircle(aro, rBisel, c)
        drawCircle(bordeBisel, rBisel, c, style = trazoBordeBisel)
        drawCircle(biselAdentro, radioBiselAdentro, c, style = trazoBiselAdentro)
        drawCircle(cara, rCara, c)
        for (k in radiosCepilloArr.indices) {
            drawCircle(if (k % 2 == 0) cepilloClaro else cepilloOscuro, radiosCepilloArr[k], c, style = trazoCepillo)
        }
        drawCircle(velo, rCara, c)

        val desde = punto(c, anguloMarca, radioDesde)
        val hasta = punto(c, anguloMarca, radioHasta)
        drawLine(ranura, desde, hasta, anchoRanura, cap = StrokeCap.Round)
        drawLine(colorMarca, desde, hasta, grosor, cap = StrokeCap.Round)
        drawLine(brilloMarca, desde, hasta, anchoBrillo, cap = StrokeCap.Round)
    }
}
