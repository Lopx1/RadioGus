package uy.adrian.miradio.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import kotlin.math.hypot

/** Grados que gira la perilla por unidad: de punta a punta del dial son unas tres vueltas. */
private fun gradosPorUnidad(banda: Banda, cantidadWeb: Int): Float = when (banda) {
    Banda.FM -> 1080f / 20.5f
    Banda.AM -> 1080f / 1180f
    Banda.WEB, Banda.YT -> (1080f / maxOf(1, cantidadWeb - 1)).coerceIn(6f, 30f)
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
    tipo: TipoPerilla = TipoPerilla.METAL,
) {
    val rango = rangoDial(banda, emisoras.size)
    val inicioRango = rango.start
    val finRango = rango.endInclusive
    val gpu = gradosPorUnidad(banda, emisoras.size)
    val valorActual = rememberUpdatedState(valor)
    val mover by rememberUpdatedState(onMover)
    val soltar by rememberUpdatedState(onSoltar)
    val medidor = rememberTextMeasurer()

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Misma cuenta que la perilla de volumen; solo si "SINTONÍA" no entra en el ancho, se achica la letra
        val medidas = medidasPerilla(medidor, "SINTONÍA", escala)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Spacer(
                Modifier
                    .size(medidas.lado)
                    .semantics { contentDescription = "Perilla de sintonía. Girala para cambiar de radio" }
                    .pointerInput(banda, emisoras.size) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        var v = valorActual.value
                        var previo = 0f
                        detectDragGestures(
                            onDragStart = { p -> v = valorActual.value; previo = anguloDesde(c, p) },
                            onDragEnd = { soltar(v) },
                            onDragCancel = { soltar(v) },
                        ) { cambio, _ ->
                            cambio.consume()
                            val p = cambio.position
                            val a = anguloDesde(c, p)
                            // Muy cerca del centro el ángulo salta: ahí no se cuenta
                            if (hypot(p.x - c.x, p.y - c.y) > size.width * 0.10f) {
                                v = (v + diferenciaCorta(a - previo) / gpu).coerceIn(inicioRango, finRango)
                                mover(v)
                            }
                            previo = a
                        }
                    }
                    .drawWithCache {
                        // Lo fijo se arma una vez; en cada cuadro solo se lee el valor y se dibuja
                        val rayitas = 36
                        val anillo = prepararAnillo(rayitas, -90f, 360f, 9, cerrado = true)
                        val metal = if (tipo == TipoPerilla.METAL) prepararPerillaMetal() else null
                        val clasica = if (tipo == TipoPerilla.METAL) null else prepararPerillaClasica()
                        onDrawBehind {
                            val giro = (valorActual.value - inicioRango) * gpu
                            // Rayitas fijas alrededor; se ilumina la que tiene enfrente la marca
                            val marca = giro - 90f
                            var apuntada = 0
                            var menor = Float.MAX_VALUE
                            for (k in 0 until rayitas) {
                                val d = distanciaAngular(-90f + k * 360f / rayitas, marca)
                                if (d < menor) {
                                    menor = d
                                    apuntada = k
                                }
                            }
                            anillo.dibujar(this) { k, _ -> k == apuntada }
                            if (metal != null) metal(marca) else clasica?.invoke(this, giro)
                        }
                    },
            )
            if (medidas.conRotulo) RotuloPerilla("SINTONÍA", medidas.letra)
        }
    }
}

/** La perilla oscura de baquelita de antes, con estrías y una marquita que giran con el dial. */
private fun CacheDrawScope.prepararPerillaClasica(): DrawScope.(giro: Float) -> Unit {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = minOf(size.width, size.height) / 2f

    // Perilla
    val rp = r * 0.78f
    val sombra = Color.Black.copy(alpha = 0.5f)
    val centroSombra = c + Offset(0f, 3.dp.toPx())
    val cuerpo = Retro.marcoOscuro

    // Borde con estrías que giran
    val rEstrias = rp * 0.94f
    val bordeEstrias = Brush.radialGradient(
        listOf(Color(0xFF555555), Color(0xFF262626)), center = c + Offset(-rp * 0.3f, -rp * 0.35f), radius = rp * 1.6f,
    )
    val estrias = 40
    val colorEstria = Color(0xFF1A1A1A)
    val anchoEstria = (rp * 0.035f).coerceAtLeast(1.5.dp.toPx())
    val radioEstriaAdentro = rEstrias * 0.84f

    // Tapa del centro, un poco más clara arriba
    val rTapa = rEstrias * 0.80f
    val tapa = Brush.radialGradient(
        listOf(Color(0xFF4A4A4A), Color(0xFF2A2A2A)), center = c + Offset(-rTapa * 0.25f, -rTapa * 0.3f), radius = rTapa * 1.4f,
    )
    val bordeTapa = Color.White.copy(alpha = 0.06f)
    val trazoTapa = Stroke(1.dp.toPx())

    // Marquita (arriba cuando el dial está al principio), del color fuerte del tema
    val colorMarca = Retro.aguja
    val anchoMarca = (rp * 0.07f).coerceIn(2.5.dp.toPx(), 6.dp.toPx())

    return { giro ->
        drawCircle(sombra, rp, centroSombra)
        drawCircle(cuerpo, rp, c)
        drawCircle(bordeEstrias, rEstrias, c)
        for (k in 0 until estrias) {
            val ang = giro + k * (360f / estrias)
            drawLine(colorEstria, punto(c, ang, radioEstriaAdentro), punto(c, ang, rEstrias), anchoEstria)
        }
        drawCircle(tapa, rTapa, c)
        drawCircle(bordeTapa, rTapa, c, style = trazoTapa)

        val ang = giro - 90f
        drawLine(colorMarca, punto(c, ang, rTapa * 0.40f), punto(c, ang, rEstrias * 0.98f), anchoMarca, cap = StrokeCap.Round)
    }
}
