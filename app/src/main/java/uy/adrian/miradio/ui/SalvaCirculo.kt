package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.tipoDeCodigo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Círculo: barritas finas que salen del borde de un círculo hacia afuera, como un ecualizador redondo. Los
 * graves arriba y, dando la vuelta por los dos lados (espejado, así queda parejo), los agudos abajo. Cada
 * barrita tiene además un temblor propio y lento para que el borde no sea una curva lisa. En el medio, la
 * hora y la radio. En "movimiento" el círculo entero recorre la pantalla.
 */

/** Cuántas barritas alrededor del círculo. */
internal const val CIRCULO_BARRAS = 112

/**
 * Nivel (0..1) de la barrita [i] de [total], empezando arriba y en el sentido del reloj: arriba los graves,
 * abajo los agudos, igual del lado izquierdo y del derecho. Entre zona y zona se interpola.
 */
internal fun nivelEnCirculo(niveles: FloatArray, i: Int, total: Int): Float {
    val a = ((i % total + total) % total).toFloat() / total
    val f = if (a <= 0.5f) a * 2f else (1f - a) * 2f // 0 arriba, 1 abajo
    val p = f * (niveles.size - 1)
    val j = minOf(p.toInt(), niveles.size - 2)
    val t = p - j
    val s = t * t * (3f - 2f * t)
    return niveles[j] + (niveles[j + 1] - niveles[j]) * s
}

/** Largo de una barrita (en partes del radio) según su nivel: casi nada en silencio, bien larga en los golpes. */
internal fun largoEnCirculo(nivel: Float): Float {
    val n = ((nivel - 0.2f) / 0.8f).coerceIn(0f, 1f)
    return 0.03f + 0.85f * n * n
}

/** Desde qué largo (en partes del radio) la punta de la barrita cambia al color de la aguja. */
private const val PUNTA = 0.55f

@Composable
internal fun SalvaCirculo(c: Contenido, movimiento: Boolean, tiempo: () -> Double) {
    val v = rememberNiveles()
    val inicio = remember { System.nanoTime() }
    // Temblor de cada barrita: velocidad y punto de partida fijos, distintos a cada lado
    val temblor = remember {
        val azar = kotlin.random.Random(7)
        FloatArray(CIRCULO_BARRAS * 2) { if (it % 2 == 0) 0.8f + azar.nextFloat() * 2.2f else azar.nextFloat() * 6.3f }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val diametro = minOf(maxWidth.value, maxHeight.value) * 0.94f
        val fs = LocalDensity.current.fontScale
        val bajo = Retro.digito
        val alto = Retro.aguja
        val mod = if (movimiento) Modifier.recorrer(Recorrido.LISSAJOUS, tiempo) else Modifier.align(Alignment.Center)
        Box(mod.size(diametro.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                if (v.cuadro < 0L) return@Canvas // leer el cuadro hace que se redibuje en cada uno
                val t = ((System.nanoTime() - inicio) / 1e9).toFloat()
                val centro = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.27f
                val grueso = (2f * PI.toFloat() * r / CIRCULO_BARRAS) * 0.36f
                // Un anillo tenue marca el borde del círculo
                drawCircle(bajo.copy(alpha = 0.18f), radius = r - grueso * 1.5f, center = centro, style = Stroke(1f))
                for (i in 0 until CIRCULO_BARRAS) {
                    val nivel = nivelEnCirculo(v.alto, i, CIRCULO_BARRAS)
                    val vel = temblor[i * 2]
                    val fase = temblor[i * 2 + 1]
                    val detalle = 0.8f + 0.2f * sin(t * vel + fase)
                    // Los agudos (abajo) suenan más bajo: un poco más de largo para que se vean parejos
                    val ayuda = 1f + 0.25f * (1f - abs(2f * i / CIRCULO_BARRAS - 1f))
                    val largo = r * largoEnCirculo(nivel * detalle * ayuda)
                    val ang = 2f * PI.toFloat() * i / CIRCULO_BARRAS - PI.toFloat() / 2f
                    val dx = cos(ang)
                    val dy = sin(ang)
                    val desde = Offset(centro.x + dx * r, centro.y + dy * r)
                    val hasta = Offset(centro.x + dx * (r + largo), centro.y + dy * (r + largo))
                    // Como las barras de LED: del color del visor y, en los golpes, la punta del color de la aguja
                    drawLine(bajo, desde, hasta, strokeWidth = grueso, cap = StrokeCap.Round)
                    if (largo > r * PUNTA) {
                        val p = r + r * PUNTA
                        drawLine(alto, Offset(centro.x + dx * p, centro.y + dy * p), hasta, strokeWidth = grueso, cap = StrokeCap.Round)
                    }
                }
            }
            // Todo el centro tiene que entrar dentro del anillo (radio 0,27 del diámetro): con velocidad, ella manda
            val kmh = c.kmh
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (kmh != null) {
                    val tamKmh = minOf(diametro * 0.12f, diametro * 0.4f / anchoVelocidad(kmh.toString().length))
                    VelocidadSegmentos(kmh, tamKmh, Retro.digito, Retro.textoSuave)
                    Spacer(Modifier.height((diametro * 0.015f).dp))
                }
                HoraSegmentos(c.hora, diametro * (if (kmh != null) 0.07f else 0.1f), Retro.digito)
                c.clima?.let { cl ->
                    Spacer(Modifier.height((diametro * 0.015f).dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconoClima(tipoDeCodigo(cl.ahoraCodigo), cl.esDeDia, Retro.digito, Modifier.size((diametro * 0.06f).dp))
                        Spacer(Modifier.width((diametro * 0.012f).dp))
                        Temperatura(cl.ahoraTemp, diametro * 0.05f, Retro.texto)
                    }
                }
                Spacer(Modifier.height((diametro * 0.015f).dp))
                Text(
                    c.emisora?.nombre.orEmpty(), color = Color.White.copy(alpha = 0.8f), fontSize = (diametro * 0.032f / fs).sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = (diametro * 0.4f).dp),
                )
            }
        }
    }
}
