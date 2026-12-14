package uy.adrian.miradio.ui

import uy.adrian.miradio.data.Prefs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uy.adrian.miradio.audio.Espectro
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Repositorio
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla grande de la tele: mientras suena y nadie toca el control, muestra la foto de la radio,
 * la frecuencia enorme, lo que está sonando y barras que se mueven con el sonido (estilo equipo de
 * música de antes). Cualquier tecla la saca (lo maneja MainActivity).
 */
@Composable
fun PantallaGrande(modifier: Modifier = Modifier) {
    val emisora by Repositorio.actual.collectAsState()
    val sonandoAhora by Repositorio.sonandoAhora.collectAsState()

    // Las barras solo se calculan mientras esta pantalla está a la vista
    DisposableEffect(Unit) {
        Espectro.mirando = true
        onDispose {
            Espectro.mirando = false
            Espectro.apagar()
        }
    }

    // La radio guardada de antes puede no traer el logo: se busca en la lista cargada
    val lista by Repositorio.emisoras.collectAsState()
    val logo = emisora?.avatar ?: emisora?.let { e -> lista.firstOrNull { it.id == e.id }?.avatar }
    val imagen = imagenDeUrl(logo)
    val context = LocalContext.current
    val estilo = remember { Prefs.of(context).getString(Prefs.ESTILO_GRANDE, "barras") ?: "barras" }
    // Colores del skin elegido en Ajustes (los mismos del visor)
    val principal = Retro.digito
    val fondoTema = Retro.visor
    val hora by produceState(horaAhora()) {
        while (true) {
            delay(5_000)
            value = horaAhora()
        }
    }

    Box(
        modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(lerp(fondoTema, Color.Black, 0.75f), lerp(fondoTema, Color.Black, 0.55f), lerp(fondoTema, Color.Black, 0.85f)),
            ),
        ),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 36.dp)) {
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                // Foto de la radio (o la inicial grande si no hay)
                Box(
                    Modifier.fillMaxHeight(0.9f).aspectRatio(1f).clip(RoundedCornerShape(24.dp))
                        .background(Retro.panel),
                    contentAlignment = Alignment.Center,
                ) {
                    if (imagen != null) {
                        Image(imagen, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(
                            emisora?.nombre?.trim()?.firstOrNull()?.uppercase() ?: "",
                            color = principal, fontSize = 120.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.width(48.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    val e = emisora
                    val frecuencia = e?.frecuenciaTexto().orEmpty()
                    if (frecuencia.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(frecuencia, color = principal, fontFamily = Segmentos, fontSize = 110.sp, maxLines = 1)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                if (e?.banda == Banda.AM) "AM" else "FM",
                                color = principal, fontSize = 40.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 14.dp),
                            )
                        }
                    } else {
                        Text(
                            e?.etiqueta()?.uppercase().orEmpty(),
                            color = principal, fontSize = 48.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        e?.nombre.orEmpty(), color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    sonandoAhora?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = Retro.textoSuave, fontSize = 30.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(
                    hora, color = Retro.textoSuave, fontFamily = Segmentos, fontSize = 40.sp,
                    modifier = Modifier.align(Alignment.Top),
                )
            }
            Spacer(Modifier.height(28.dp))
            val niveles = rememberNiveles()
            if (estilo == "linea") Linea(niveles, Modifier.fillMaxWidth().height(200.dp))
            else Barras(niveles, Modifier.fillMaxWidth().height(200.dp))
        }
    }
}

/** Alturas animadas de cada barra (0..1) y sus picos, compartidas por los estilos. */
private class Niveles(n: Int) {
    val alto = FloatArray(n)
    val pico = FloatArray(n)
    val picoEspera = FloatArray(n)
    /** Cambia en cada cuadro: leerlo al dibujar hace que se redibuje. */
    var cuadro by mutableLongStateOf(0L)
}

/** Sigue a [Espectro.niveles] cuadro a cuadro: sube rápido y baja suave, como los equipos de antes. */
@Composable
private fun rememberNiveles(): Niveles {
    val n = Espectro.BARRAS
    val v = remember { Niveles(n) }
    LaunchedEffect(Unit) {
        var antes = 0L
        while (true) {
            withFrameNanos { ahora ->
                val dt = if (antes == 0L) 0.016f else ((ahora - antes) / 1e9f).coerceIn(0f, 0.1f)
                antes = ahora
                for (i in 0 until n) {
                    val objetivo = Espectro.niveles[i]
                    v.alto[i] = if (objetivo > v.alto[i]) v.alto[i] + (objetivo - v.alto[i]) * 0.6f
                    else maxOf(objetivo, v.alto[i] - 1.6f * dt)
                    if (v.alto[i] >= v.pico[i]) {
                        v.pico[i] = v.alto[i]
                        v.picoEspera[i] = 0.5f
                    } else if (v.picoEspera[i] > 0f) {
                        v.picoEspera[i] -= dt
                    } else {
                        v.pico[i] = maxOf(v.alto[i], v.pico[i] - 0.5f * dt)
                    }
                }
                v.cuadro = ahora
            }
        }
    }
    return v
}

/**
 * Barras de LED: cuadraditos del color del visor que, arriba de todo, pasan al color de la aguja;
 * una rayita blanca marca el pico y cae despacio.
 */
@Composable
private fun Barras(v: Niveles, modifier: Modifier) {
    val n = Espectro.BARRAS
    val bajo = Retro.digito
    val alto = Retro.aguja
    Canvas(modifier) {
        if (v.cuadro < 0L) return@Canvas // leer el cuadro hace que se redibuje en cada uno
        val segmentos = 18
        val hueco = size.width * 0.012f
        val anchoBarra = (size.width - hueco * (n - 1)) / n
        val altoSeg = size.height / segmentos
        val separacion = altoSeg * 0.22f
        for (i in 0 until n) {
            val x = i * (anchoBarra + hueco)
            val prendidos = (v.alto[i] * segmentos).toInt()
            for (s in 0 until segmentos) {
                val y = size.height - (s + 1) * altoSeg
                val f = s / (segmentos - 1f)
                val color = if (f < 0.8f) bajo else alto
                drawRoundRect(
                    color = if (s < prendidos) color else color.copy(alpha = 0.12f),
                    topLeft = Offset(x, y + separacion / 2),
                    size = Size(anchoBarra, altoSeg - separacion),
                    cornerRadius = CornerRadius(3f, 3f),
                )
            }
            val sPico = (v.pico[i] * segmentos).toInt().coerceIn(0, segmentos - 1)
            if (v.pico[i] > 0.02f) {
                val y = size.height - (sPico + 1) * altoSeg
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(x, y + separacion / 2),
                    size = Size(anchoBarra, (altoSeg - separacion) * 0.35f),
                    cornerRadius = CornerRadius(3f, 3f),
                )
            }
        }
    }
}

/**
 * Línea que se mueve: una curva suave que pasa por el nivel de cada zona (graves a la izquierda,
 * agudos a la derecha), con brillo y el área de abajo apenas pintada.
 */
@Composable
private fun Linea(v: Niveles, modifier: Modifier) {
    val n = Espectro.BARRAS
    val color = Retro.digito
    Canvas(modifier) {
        if (v.cuadro < 0L) return@Canvas
        val margen = size.height * 0.06f
        val util = size.height - 2 * margen
        // Puntos: uno por zona, más los extremos pegados abajo
        val xs = FloatArray(n + 2)
        val ys = FloatArray(n + 2)
        xs[0] = 0f; ys[0] = size.height - margen
        for (i in 0 until n) {
            xs[i + 1] = size.width * (i + 0.5f) / n
            ys[i + 1] = size.height - margen - v.alto[i] * util
        }
        xs[n + 1] = size.width; ys[n + 1] = size.height - margen
        val curva = Path().apply {
            moveTo(xs[0], ys[0])
            for (k in 0 until n + 1) {
                // Curva por puntos medios: pasa suave sin pasarse de los picos
                val mx = (xs[k] + xs[k + 1]) / 2f
                val my = (ys[k] + ys[k + 1]) / 2f
                quadraticBezierTo(xs[k], ys[k], mx, my)
            }
            lineTo(xs[n + 1], ys[n + 1])
        }
        val area = Path().apply {
            addPath(curva)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), Color.Transparent)))
        // Brillo: la misma línea más gruesa y transparente abajo
        drawPath(curva, color.copy(alpha = 0.18f), style = Stroke(width = 18f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(curva, color.copy(alpha = 0.35f), style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(curva, color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Picos: puntitos blancos que caen despacio
        for (i in 0 until n) {
            if (v.pico[i] > 0.02f) {
                drawCircle(Color.White.copy(alpha = 0.8f), radius = 5f,
                    center = Offset(xs[i + 1], size.height - margen - v.pico[i] * util))
            }
        }
    }
}

/** Baja la imagen de la radio (chica, una vez por URL). null mientras baja o si no hay. */
@Composable
private fun imagenDeUrl(url: String?): ImageBitmap? {
    val estado by produceState<ImageBitmap?>(null, url) {
        value = null
        if (url.isNullOrBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 8_000
                    c.readTimeout = 8_000
                    c.instanceFollowRedirects = true
                    c.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                } finally {
                    c.disconnect()
                }
            }.getOrNull()
        }
    }
    return estado
}

private fun horaAhora(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())
