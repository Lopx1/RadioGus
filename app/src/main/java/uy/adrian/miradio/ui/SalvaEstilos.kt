package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.tipoDeCodigo

/*
 * Estilos del salvapantallas además de la radio clásica (PantallaGrande decide cuál dibujar): reloj grande
 * y noche, y el bloque chico de la hora que usan el túnel (SalvaTunel.kt) y las ondas (SalvaOndas.kt). En "movimiento" el bloque de texto recorre la pantalla
 * (rebote o Lissajous); en "si" queda en su lugar y PantallaGrande lo corre unos dp cada minuto.
 * [variante] cambia cada 5 minutos en "movimiento" y reacomoda lo que haga falta.
 */

/** Rojo muy oscuro del estilo Noche: nada blanco ni amarillo para no molestar en un cuarto a oscuras. */
private val ROJO_NOCHE = Color(0xFF8A1410).copy(alpha = 0.8f)
private val ROJO_NOCHE_SUAVE = Color(0xFF6A0E0C).copy(alpha = 0.75f)

// ---------- Hora en 7 segmentos, pareja ----------

/*
 * Medidas de DSEG7 por cada 1 de tamaño de letra: todos los dígitos avanzan 0,82 y el "1" se dibuja pegado
 * a la derecha de su lugar (tinta entre 0,59 y 0,72), por eso "11:08" se leía "1 1:08". Acá cada carácter
 * se dibuja suelto: el "1" ocupa un lugar angosto y queda a la misma distancia de sus vecinos que cualquier
 * otro dígito, y los dos puntos tienen aire a los costados.
 */
private const val SEG_DIGITO = 0.82f
private const val SEG_UNO = 0.33f
private const val SEG_UNO_CORRE = 0.49f
private const val SEG_DOS_PUNTOS = 0.34f
private const val SEG_DOS_PUNTOS_CORRE = 0.07f

/** Ancho (en tamaños de letra) que ocupa [texto] dibujado con [HoraSegmentos]. */
internal fun anchoSegmentos(texto: String): Float = texto.sumOf {
    when (it) {
        '1' -> SEG_UNO.toDouble()
        ':' -> SEG_DOS_PUNTOS.toDouble()
        else -> SEG_DIGITO.toDouble()
    }
}.toFloat()

/** Ancho más grande posible para un texto con la forma de [patron] ("00:00" o "00"). */
internal fun anchoSegmentosMaximo(patron: String): Float =
    anchoSegmentos(patron.map { if (it == ':') ':' else '0' }.joinToString(""))

private fun estiloSegmentos(tamDp: Float, fontScale: Float) = TextStyle(
    fontFamily = Segmentos, fontSize = (tamDp / fontScale).sp, letterSpacing = 0.sp,
)

/**
 * La hora en 7 segmentos de [tamDp] dp de alto. Ocupa siempre el ancho de "00:00" (o de [patron]) y el
 * texto va centrado adentro, así no corre lo de alrededor cuando cambian los minutos.
 */
@Composable
internal fun HoraSegmentos(texto: String, tamDp: Float, color: Color, modifier: Modifier = Modifier, patron: String = "00:00") {
    val densidad = LocalDensity.current
    val medidor = rememberTextMeasurer(cacheSize = 16)
    val estilo = remember(tamDp, densidad.fontScale) { estiloSegmentos(tamDp, densidad.fontScale) }
    val ancho = anchoSegmentosMaximo(patron) * tamDp
    Canvas(modifier.size(ancho.dp, tamDp.dp)) {
        val px = tamDp.dp.toPx()
        var x = (size.width - anchoSegmentos(texto) * px) / 2f
        for (ch in texto) {
            val r = medidor.measure(ch.toString(), estilo)
            // La tinta de DSEG7 va de la línea de arriba de la letra hasta la base: arriba del todo en 0
            val y = px - r.firstBaseline
            val corre = when (ch) {
                '1' -> -SEG_UNO_CORRE * px
                ':' -> SEG_DOS_PUNTOS_CORRE * px
                else -> 0f
            }
            drawText(r, color = color, topLeft = Offset(x + corre, y))
            x += px * when (ch) {
                '1' -> SEG_UNO
                ':' -> SEG_DOS_PUNTOS
                else -> SEG_DIGITO
            }
        }
    }
}

/**
 * La hora en 7 segmentos que ocupa todo el ancho que le dan, hasta [maxDp] de alto (si no entra, más chica),
 * pegada al lado que diga [alineacion]. Deja arriba y abajo el mismo aire que un texto común.
 */
@Composable
internal fun HoraQueEntra(texto: String, maxDp: Float, color: Color, alineacion: Alignment) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = alineacion) {
        val tam = minOf(maxDp, maxWidth.value / anchoSegmentosMaximo("00:00")).coerceAtLeast(8f)
        HoraSegmentos(texto, tam, color, Modifier.padding(vertical = (tam * 0.075f).dp))
    }
}

/** Ancho (en tamaños de letra) del bloque de [VelocidadSegmentos] con [digitos] dígitos: números más "km/h". */
internal fun anchoVelocidad(digitos: Int): Float = anchoSegmentosMaximo("0".repeat(digitos.coerceAtLeast(2))) + 0.76f

/**
 * La velocidad en 7 segmentos de [tamDp] dp de alto y, al lado y abajo, "km/h" chico. Ocupa el ancho de sus
 * dígitos (2 como mínimo), así no baila al pasar de una cifra a otra más que lo justo.
 */
@Composable
internal fun VelocidadSegmentos(kmh: Int, tamDp: Float, colorNumero: Color, colorUnidad: Color) {
    val fs = LocalDensity.current.fontScale
    val texto = kmh.toString()
    Row(verticalAlignment = Alignment.Bottom) {
        HoraSegmentos(texto, tamDp, colorNumero, patron = "0".repeat(texto.length.coerceAtLeast(2)))
        Spacer(Modifier.width((tamDp * 0.1f).dp))
        Text(
            "km/h", color = colorUnidad, fontSize = (tamDp * 0.3f / fs).sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.padding(bottom = (tamDp * 0.02f).dp),
        )
    }
}

// ---------- Reloj grande y Noche ----------

/**
 * Hora enorme en 7 segmentos (con el teléfono parado: horas arriba y minutos abajo); al lado de abajo (o de
 * arriba, según el reacomodo) la fecha y una línea con el clima y la radio. [noche]: todo en rojo oscuro
 * sobre negro y con poco brillo. En movimiento el bloque rebota como el logo de los DVD.
 */
@Composable
internal fun SalvaReloj(c: Contenido, noche: Boolean, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    val fs = LocalDensity.current.fontScale
    val colHora = if (noche) ROJO_NOCHE else Retro.digito
    val colTexto = if (noche) ROJO_NOCHE else Retro.texto
    val colSuave = if (noche) ROJO_NOCHE_SUAVE else Color.White.copy(alpha = 0.8f)
    BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
        val w = maxWidth.value
        val h = maxHeight.value
        val vertical = h > w * 1.1f
        // En movimiento la hora deja lugar para recorrer la pantalla también de costado
        val maxAncho = w * (if (movimiento) 0.8f else 0.92f)
        // Con velocidad (lo más importante en el auto) la hora cede lugar para que ella vaya grande abajo
        val kmh = c.kmh
        val cede = if (kmh == null) 1f else if (vertical) 0.82f else 0.74f
        val tam = cede * if (vertical) minOf(maxAncho / anchoSegmentosMaximo("00"), h * 0.27f)
        else minOf(maxAncho / anchoSegmentosMaximo("00:00"), h * (if (movimiento) 0.42f else 0.48f))
        val letra = (tam * (if (vertical) 0.16f else 0.2f)).coerceIn(18f, 52f)
        val icono = letra * 1.35f
        val infoArriba = movimiento && variante % 2 == 1
        val modificador = if (movimiento) Modifier.recorrer(Recorrido.REBOTE, tiempo) else Modifier.align(Alignment.Center)
        val colUnidad = if (noche) ROJO_NOCHE_SUAVE else Retro.textoSuave
        val velocidad: @Composable () -> Unit = {
            if (kmh != null) {
                val digitos = kmh.toString().length
                val tamKmh = minOf(tam * (if (vertical) 0.62f else 0.56f), maxAncho / anchoVelocidad(digitos))
                VelocidadSegmentos(kmh, tamKmh, colHora, colUnidad)
            }
        }
        val nombre: @Composable (Float) -> Unit = { parte ->
            Text(
                c.emisora?.nombre.orEmpty(), color = colSuave, fontSize = (letra * 0.85f / fs).sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = (maxAncho * parte).dp),
            )
        }
        val info: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(c.fecha, color = colTexto, fontSize = (letra / fs).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.height((letra * 0.3f).dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    c.clima?.let { clima ->
                        // En Noche el dibujito también va en rojo oscuro (nada amarillo ni blanco)
                        val tenido = if (noche) Modifier
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent { drawContent(); drawRect(colHora, blendMode = BlendMode.SrcIn) }
                        else Modifier
                        IconoClima(tipoDeCodigo(clima.ahoraCodigo), clima.esDeDia, colHora, Modifier.size(icono.dp).then(tenido))
                        Spacer(Modifier.width((letra * 0.25f).dp))
                        Temperatura(clima.ahoraTemp, letra * 1.05f, colTexto)
                        if (!vertical) Spacer(Modifier.width((letra * 0.9f).dp))
                    }
                    if (!vertical) nombre(0.55f)
                }
                // Parado no entra al lado del clima: va abajo, con todo el ancho
                if (vertical) nombre(1f)
            }
        }
        Column(modificador, horizontalAlignment = Alignment.CenterHorizontally) {
            if (infoArriba) {
                info()
                Spacer(Modifier.height((tam * 0.14f).dp))
            }
            if (vertical) {
                HoraSegmentos(c.hora.substringBefore(':'), tam, colHora, patron = "00")
                Spacer(Modifier.height((tam * 0.12f).dp))
                HoraSegmentos(c.hora.substringAfter(':'), tam, colHora, patron = "00")
            } else {
                HoraSegmentos(c.hora, tam, colHora)
            }
            if (kmh != null) {
                Spacer(Modifier.height((tam * 0.08f).dp))
                velocidad()
            }
            if (!infoArriba) {
                Spacer(Modifier.height((tam * 0.14f).dp))
                info()
            }
        }
    }
}

// ---------- Bloque chico (ondas y túnel) ----------

/** Medida del bloque chico: 1 = el diseño base (960x540 apaisado, 360x640 parado). */
internal fun escalaChica(w: Float, h: Float): Float =
    if (w > h) minOf(w / 960f, h / 540f).coerceIn(0.6f, 1.4f) else minOf(w / 360f, h / 640f).coerceIn(0.6f, 2.2f)

/**
 * Hora, clima y nombre de la radio, sobre un fondo oscuro translúcido para que se lean encima del dibujo.
 * Apaisado en una sola fila (ocupa poco alto); parado, uno debajo del otro.
 */
@Composable
internal fun BloqueChico(c: Contenido, k: Float, enFila: Boolean, modifier: Modifier) {
    val fs = LocalDensity.current.fontScale
    val kmh = c.kmh
    val fondo = modifier.clip(RoundedCornerShape((16f * k).dp)).background(Color.Black.copy(alpha = 0.55f))
        .padding(horizontal = (20f * k).dp, vertical = (12f * k).dp)
    val hora: @Composable (Float) -> Unit = { tam -> HoraSegmentos(c.hora, tam * k, Retro.digito) }
    val clima: @Composable () -> Unit = {
        c.clima?.let { cl ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconoClima(tipoDeCodigo(cl.ahoraCodigo), cl.esDeDia, Retro.digito, Modifier.size((40f * k).dp))
                Spacer(Modifier.width((8f * k).dp))
                Temperatura(cl.ahoraTemp, 38f * k, Retro.texto)
            }
        }
    }
    val nombre: @Composable (Float) -> Unit = { ancho ->
        Text(
            c.emisora?.nombre.orEmpty(), color = Color.White.copy(alpha = 0.88f), fontSize = (24f * k / fs).sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = (ancho * k).dp),
        )
    }
    // La velocidad va primero y bien grande; para que todo entre en la franja de las ondas, hora y nombre se achican
    val velocidad: @Composable (Float) -> Unit = { tam ->
        if (kmh != null) VelocidadSegmentos(kmh, tam * k, Retro.digito, Retro.textoSuave)
    }
    if (kmh != null) {
        if (enFila) {
            Row(fondo, verticalAlignment = Alignment.CenterVertically) {
                velocidad(66f)
                Spacer(Modifier.width((24f * k).dp))
                hora(48f)
                if (c.clima != null) {
                    Spacer(Modifier.width((24f * k).dp))
                    clima()
                }
                Spacer(Modifier.width((24f * k).dp))
                nombre(200f)
            }
        } else {
            Column(fondo, horizontalAlignment = Alignment.CenterHorizontally) {
                velocidad(64f)
                Spacer(Modifier.height((6f * k).dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    hora(46f)
                    if (c.clima != null) {
                        Spacer(Modifier.width((16f * k).dp))
                        clima()
                    }
                }
                Spacer(Modifier.height((4f * k).dp))
                nombre(300f)
            }
        }
    } else if (enFila) {
        Row(fondo, verticalAlignment = Alignment.CenterVertically) {
            hora(58f)
            if (c.clima != null) {
                Spacer(Modifier.width((26f * k).dp))
                clima()
            }
            Spacer(Modifier.width((26f * k).dp))
            nombre(320f)
        }
    } else {
        Column(fondo, horizontalAlignment = Alignment.CenterHorizontally) {
            hora(58f)
            if (c.clima != null) {
                Spacer(Modifier.height((8f * k).dp))
                clima()
            }
            Spacer(Modifier.height((6f * k).dp))
            nombre(320f)
        }
    }
}
