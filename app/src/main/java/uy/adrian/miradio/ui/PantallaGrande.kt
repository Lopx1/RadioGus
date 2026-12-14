package uy.adrian.miradio.ui

import android.os.SystemClock
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uy.adrian.miradio.audio.Espectro
import uy.adrian.miradio.audio.Velocidad
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Clima
import uy.adrian.miradio.data.DatosClima
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.estiloSalvapantallas
import uy.adrian.miradio.data.tipoDeCodigo
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Salvapantallas (antes "pantalla grande"): mientras suena y nadie toca nada, muestra uno de estos estilos:
 * radio clásica (logo, frecuencia enorme, nombre, lo que suena, hora, clima, velocidad y barras o línea que
 * se mueven con el sonido), túnel, ondas, reloj grande o noche. Se mira de lejos y de reojo. La saca el
 * primer toque o la primera tecla (lo maneja MainActivity). Con el diseño de pantalla apaisada o parada.
 *
 * Modo "si": todo se corre unos dp cada minuto. Modo "movimiento" (anti quemado): todo recorre la pantalla
 * entera despacio, cada 5 min los bloques cambian de lugar, no hay nada fijo y a los 30 min baja el brillo.
 */
@Composable
fun PantallaGrande(modifier: Modifier = Modifier) {
    val emisora by Repositorio.actual.collectAsState()
    val sonandoAhora by Repositorio.sonandoAhora.collectAsState()
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }

    val movimiento = remember { Prefs.leerSalvapantallas(prefs) == "movimiento" }
    val estiloSalva = remember { estiloSalvapantallas(prefs.getString(Prefs.SALVA_ESTILO, "clasica")) }

    // Las barras solo se calculan mientras esta pantalla está a la vista y el estilo las usa
    val usaEspectro = estiloSalva == "clasica" || estiloSalva == "ondas" || estiloSalva == "tunel"
    DisposableEffect(usaEspectro) {
        Espectro.mirando = usaEspectro
        onDispose {
            Espectro.mirando = false
            Espectro.apagar()
        }
    }

    // Velocidad: solo en el teléfono (el auto) y con el permiso de ubicación ya dado; nunca se pide acá
    val esTele = remember { ControlRemoto.sinTactil(context) }
    val conVelocidad = !esTele && Velocidad.tienePermiso(context)
    DisposableEffect(conVelocidad) {
        if (conVelocidad) Velocidad.usar(context, "grande")
        onDispose { Velocidad.soltar("grande") }
    }
    val kmhCrudo by Velocidad.kmh.collectAsState()
    val kmh = if (conVelocidad) kmhCrudo?.takeIf { it >= 5 } else null

    // Clima: se pide al aparecer y, mientras está, se revisa cada 5 min (Clima no baja de nuevo si hay menos de 30 min)
    val mostrarClima by prefSiNo(prefs, Prefs.CLIMA_MOSTRAR, true)
    LaunchedEffect(mostrarClima) {
        if (!mostrarClima) return@LaunchedEffect
        while (true) {
            Clima.refrescar(context)
            delay(5 * 60_000L)
        }
    }
    val clima by Clima.estado.collectAsState()

    // La radio guardada de antes puede no traer el logo: se busca en la lista cargada
    val lista by Repositorio.emisoras.collectAsState()
    val logo = emisora?.avatar ?: emisora?.let { e -> lista.firstOrNull { it.id == e.id }?.avatar }
    val estilo = remember { prefs.getString(Prefs.ESTILO_GRANDE, "barras") ?: "barras" }
    val hora by produceState(horaAhora()) {
        while (true) {
            delay(5_000)
            value = horaAhora()
        }
    }
    val c = Contenido(
        emisora = emisora,
        titulo = sonandoAhora?.takeIf { it.isNotBlank() },
        logo = imagenDeUrl(logo),
        hora = hora,
        clima = if (mostrarClima) clima else null,
        kmh = kmh,
        estilo = estilo,
    )

    // Modo "si", para cuidar la pantalla: todo se corre unos dp cada minuto, con una animación lenta
    val posiciones = remember { listOf(0f to 0f, 10f to -6f, -8f to 8f, 6f to 10f, -10f to -4f, 8f to -10f) }
    var paso by remember { mutableIntStateOf(0) }
    LaunchedEffect(movimiento) {
        if (movimiento) return@LaunchedEffect
        while (true) {
            delay(60_000L)
            paso = (paso + 1) % posiciones.size
        }
    }
    val corrimientoX by animateFloatAsState(posiciones[paso].first, tween(10_000, easing = LinearOutSlowInEasing), label = "grandeX")
    val corrimientoY by animateFloatAsState(posiciones[paso].second, tween(10_000, easing = LinearOutSlowInEasing), label = "grandeY")

    // Modo "movimiento": reloj de cuadros para los recorridos (se lee solo al dibujar), reacomodo cada 5 min
    // con fundido de 1 s, y brillo al 60% si pasan 30 min a la vista
    val nanos = remember { mutableLongStateOf(System.nanoTime()) }
    val tiempo = remember { { nanos.longValue / 1e9 } }
    var variante by remember { mutableIntStateOf(0) }
    val fundido = remember { Animatable(1f) }
    var atenuar by remember { mutableStateOf(false) }
    LaunchedEffect(movimiento) {
        if (!movimiento) return@LaunchedEffect
        while (true) withFrameNanos { nanos.longValue = it }
    }
    LaunchedEffect(movimiento) {
        if (!movimiento) return@LaunchedEffect
        while (true) {
            delay(SALVA_REACOMODO_SEG * 1_000L)
            fundido.animateTo(0f, tween(500))
            variante++
            fundido.animateTo(1f, tween(500))
        }
    }
    LaunchedEffect(movimiento) {
        if (!movimiento) return@LaunchedEffect
        delay(30 * 60_000L)
        atenuar = true
    }
    val capaNegra by animateFloatAsState(if (atenuar) 0.4f else 0f, tween(60_000), label = "grandeBrillo")

    val fondoTema = Retro.visor
    val fondo = when (estiloSalva) {
        "noche", "ondas", "tunel" -> Brush.verticalGradient(listOf(Color.Black, Color.Black))
        else -> Brush.verticalGradient(
            listOf(lerp(fondoTema, Color.Black, 0.75f), lerp(fondoTema, Color.Black, 0.55f), lerp(fondoTema, Color.Black, 0.85f)),
        )
    }
    Box(modifier.fillMaxSize()) {
        Box(
            // El fondo llega a los bordes, pero nada queda debajo de los botones de Android ni de la barra de arriba
            Modifier.fillMaxSize().background(fondo).safeDrawingPadding()
                .graphicsLayer { alpha = if (movimiento) fundido.value else 1f },
        ) {
            // En "si" todo se corre unos dp cada minuto; en "movimiento" cada estilo hace su recorrido
            val corrido = if (movimiento) Modifier else Modifier.offset { IntOffset(corrimientoX.dp.roundToPx(), corrimientoY.dp.roundToPx()) }
            Box(Modifier.fillMaxSize().then(corrido)) {
                when (estiloSalva) {
                    "reloj" -> SalvaReloj(c, noche = false, movimiento = movimiento, variante = variante, tiempo = tiempo)
                    "noche" -> SalvaReloj(c, noche = true, movimiento = movimiento, variante = variante, tiempo = tiempo)
                    "ondas" -> SalvaOndas(c, movimiento, variante, tiempo)
                    "tunel" -> SalvaTunel(c, movimiento, variante, tiempo)
                    else -> Clasica(c, movimiento, variante, tiempo)
                }
            }
        }
        // Brillo bajo: capa negra encima de todo (también de lo que queda bajo la barra de Android)
        if (movimiento) Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = capaNegra)) })
    }
}

/** Lo que muestra el salvapantallas, ya resuelto. */
internal class Contenido(
    val emisora: Emisora?,
    val titulo: String?,
    val logo: ImageBitmap?,
    val hora: String,
    val clima: DatosClima?,
    /** Velocidad en km/h solo si es de 5 para arriba y hay permiso; si no, null (no se muestra nada). */
    val kmh: Int?,
    /** Barras de la radio clásica: "barras" (LED) o "linea". */
    val estilo: String,
)

/**
 * Estilo radio clásica. En "si" ocupa todo con su relleno; en "movimiento" se dibuja en una caja de
 * 78% x 72% que recorre la pantalla, y cada reacomodo espeja izquierda/derecha y cambia las barras de arriba a abajo.
 */
@Composable
private fun Clasica(c: Contenido, movimiento: Boolean, variante: Int, tiempo: () -> Double) {
    if (!movimiento) {
        BoxWithConstraints(Modifier.fillMaxSize()) { ClasicaEn(c, movimiento = false, variante = 0) }
    } else {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.recorrer(Recorrido.LISSAJOUS, tiempo).fillMaxWidth(0.78f).fillMaxHeight(0.72f)) {
                BoxWithConstraints(Modifier.fillMaxSize()) { ClasicaEn(c, movimiento = true, variante = variante) }
            }
        }
    }
}

/** El dibujo de la radio clásica en el espacio que da el [BoxWithConstraints] de afuera. */
@Composable
private fun BoxWithConstraintsScope.ClasicaEn(c: Contenido, movimiento: Boolean, variante: Int) {
    val horizontal = maxWidth > maxHeight
    // Medida de todo: 1 = el diseño base (960x540 apaisado, 360x640 parado)
    val minimo = if (movimiento) 0.6f else 0.8f
    val k = if (horizontal) minOf(maxWidth.value / 960f, maxHeight.value / 540f).coerceIn(0.55f, 1.4f)
    else minOf(maxWidth.value / 360f, maxHeight.value / 640f).coerceIn(minimo, 2.2f)
    // El relleno es mayor que lo que se corre (12 dp), así nada se corta en los bordes
    val relleno = maxOf(16f, 24f * k).dp
    // Reacomodo: 0 normal, 1 espejo, 2 espejo y barras arriba, 3 barras arriba
    val v = variante.mod(4)
    val espejo = v == 1 || v == 2
    val arriba = v == 2 || v == 3
    Box(Modifier.fillMaxSize().padding(relleno)) {
        if (horizontal) Apaisada(c, k, espejo, arriba, movimiento) else Parada(c, k, espejo, arriba, movimiento)
    }
}

// ---------- Apaisada (tele y teléfono acostado) ----------

@Composable
private fun Apaisada(c: Contenido, k: Float, espejo: Boolean, arriba: Boolean, sinApagados: Boolean) {
    Column(Modifier.fillMaxSize()) {
        if (arriba) {
            VisorEspectro(c, Modifier.fillMaxWidth().height((120f * k).dp), sinApagados)
            Spacer(Modifier.height((16f * k).dp))
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val logo = minOf(maxHeight, maxWidth * 0.24f)
            val derecha = maxWidth * 0.29f
            // Espejado: la hora y el clima pasan a la izquierda y el logo a la derecha, con el texto alineado al borde de afuera
            val borde = if (espejo) Alignment.Start else Alignment.End
            val bordeTexto = if (espejo) TextAlign.Start else TextAlign.End
            val bloqueLogo: @Composable () -> Unit = { Logo(c, logo, k) }
            val bloqueCentro: @Composable (Modifier) -> Unit = { m ->
                Column(m, verticalArrangement = Arrangement.Center) {
                    Frecuencia(c, 120f * k, k, centrado = false)
                    Spacer(Modifier.height((10f * k).dp))
                    Nombre(c, 44f * k, TextAlign.Start)
                    Titulo(c, 26f * k, TextAlign.Start)
                }
            }
            val bloqueDerecha: @Composable () -> Unit = {
                Column(
                    Modifier.width(derecha).fillMaxHeight(),
                    horizontalAlignment = borde, verticalArrangement = Arrangement.Center,
                ) {
                    val conVelocidad = c.kmh != null
                    TextoQueEntra(
                        c.hora, (if (conVelocidad) 56f else 72f) * k, 24f, Retro.texto, Modifier.fillMaxWidth(),
                        fontFamily = Segmentos, alineacion = bordeTexto,
                    )
                    if (c.kmh != null) {
                        Spacer(Modifier.height((6f * k).dp))
                        BloqueVelocidad(c.kmh, 96f * k, k, enFila = false, alineacion = bordeTexto)
                    }
                    val clima = c.clima
                    if (clima != null) {
                        Spacer(Modifier.height((10f * k).dp))
                        // Con la velocidad (más importante en el auto) el clima pasa a una sola línea
                        if (conVelocidad) ClimaLinea(clima, k)
                        else {
                            ClimaActual(clima, k, alineacion = borde)
                            Spacer(Modifier.height((8f * k).dp))
                            ClimaDias(clima, k)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (espejo) {
                    bloqueDerecha()
                    Spacer(Modifier.width((24f * k).dp))
                    bloqueCentro(Modifier.weight(1f))
                    Spacer(Modifier.width((24f * k).dp))
                    bloqueLogo()
                } else {
                    bloqueLogo()
                    Spacer(Modifier.width((24f * k).dp))
                    bloqueCentro(Modifier.weight(1f))
                    Spacer(Modifier.width((24f * k).dp))
                    bloqueDerecha()
                }
            }
        }
        if (!arriba) {
            Spacer(Modifier.height((16f * k).dp))
            VisorEspectro(c, Modifier.fillMaxWidth().height((120f * k).dp), sinApagados)
        }
    }
}

// ---------- Parada (teléfono en la mano o en soporte vertical) ----------

@Composable
private fun Parada(c: Contenido, k: Float, espejo: Boolean, arriba: Boolean, sinApagados: Boolean) {
    // Reacomodo: "arriba" pone las barras arriba y la hora y el clima abajo; "espejo" cambia de lado hora y clima
    val cabecera: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val hora: @Composable () -> Unit = {
                Box(Modifier.weight(1f), contentAlignment = if (espejo) Alignment.CenterEnd else Alignment.CenterStart) {
                    TextoQueEntra(
                        c.hora, 56f * k, 24f, Retro.texto, Modifier, fontFamily = Segmentos,
                        alineacion = if (espejo) TextAlign.End else TextAlign.Start,
                    )
                }
            }
            val lado: @Composable () -> Unit = {
                Box(Modifier.weight(1f), contentAlignment = if (espejo) Alignment.CenterStart else Alignment.CenterEnd) {
                    when {
                        c.kmh != null -> BloqueVelocidad(c.kmh, 56f * k, k, enFila = true, alineacion = TextAlign.End)
                        c.clima != null -> ClimaActual(c.clima, k * 0.75f, alineacion = if (espejo) Alignment.Start else Alignment.End)
                    }
                }
            }
            if (espejo) { lado(); Spacer(Modifier.width((12f * k).dp)); hora() }
            else { hora(); Spacer(Modifier.width((12f * k).dp)); lado() }
        }
        val clima = c.clima
        if (clima != null) {
            Spacer(Modifier.height((8f * k).dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (c.kmh != null) ClimaLinea(clima, k) else ClimaDias(clima, k * 0.9f)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (arriba) {
            VisorEspectro(c, Modifier.fillMaxWidth().height((90f * k).dp), sinApagados)
            Spacer(Modifier.height((8f * k).dp))
        } else cabecera()
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val logo = minOf(maxWidth * 0.62f, maxHeight * 0.38f)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Logo(c, logo, k)
                Spacer(Modifier.height((10f * k).dp))
                Frecuencia(c, 96f * k, k, centrado = true)
                Spacer(Modifier.height((6f * k).dp))
                Nombre(c, 30f * k, TextAlign.Center)
                Titulo(c, 18f * k, TextAlign.Center)
            }
        }
        if (arriba) {
            Spacer(Modifier.height((8f * k).dp))
            cabecera()
        } else {
            Spacer(Modifier.height((8f * k).dp))
            VisorEspectro(c, Modifier.fillMaxWidth().height((90f * k).dp), sinApagados)
        }
    }
}

// ---------- Piezas ----------

/** El logo de la radio entero (sin recortar) dentro de un recuadro redondeado oscuro; si no hay, la inicial. */
@Composable
private fun Logo(c: Contenido, lado: Dp, k: Float) {
    Box(
        Modifier.size(lado).clip(RoundedCornerShape((22f * k).dp)).background(lerp(Retro.visor, Color.Black, 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        val imagen = c.logo
        if (imagen != null) {
            Image(
                imagen, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding((lado.value * 0.04f).dp),
            )
        } else {
            Text(
                c.emisora?.nombre?.trim()?.firstOrNull()?.uppercase() ?: "",
                color = Retro.digito, fontSize = (lado.value * 0.5f).aSp(), fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** La frecuencia en 7 segmentos con su banda; en una radio online sin frecuencia, su etiqueta. */
@Composable
private fun Frecuencia(c: Contenido, maxSp: Float, k: Float, centrado: Boolean) {
    val e = c.emisora
    val frecuencia = e?.frecuenciaTexto().orEmpty()
    val principal = Retro.digito
    if (frecuencia.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = if (centrado) Arrangement.Center else Arrangement.Start,
        ) {
            Box(Modifier.weight(1f, fill = false)) {
                TextoQueEntra(frecuencia, maxSp, 28f, principal, Modifier, fontFamily = Segmentos)
            }
            Spacer(Modifier.width((12f * k).dp))
            Text(
                if (e?.banda == Banda.AM) "AM" else "FM",
                color = principal, fontSize = (maxSp * 0.34f).aSp(), fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = (maxSp * 0.10f).dp),
            )
        }
    } else {
        TextoQueEntra(
            e?.etiqueta()?.uppercase().orEmpty(), maxSp * 0.45f, 20f, principal, Modifier.fillMaxWidth(),
            fontWeight = FontWeight.Bold, alineacion = if (centrado) TextAlign.Center else TextAlign.Start,
        )
    }
}

/** Nombre de la radio: hasta 2 líneas, achica la letra si no entra y termina en "…". */
@Composable
private fun Nombre(c: Contenido, maxSp: Float, alineacion: TextAlign) {
    TextoQueEntra(
        c.emisora?.nombre.orEmpty(), maxSp, 18f, Color.White, Modifier.fillMaxWidth(),
        maxLines = 2, fontWeight = FontWeight.Bold, alineacion = alineacion,
    )
}

/** Lo que suena (canción o programa), si la radio lo manda: más chico, debajo del nombre. */
@Composable
private fun Titulo(c: Contenido, maxSp: Float, alineacion: TextAlign) {
    val t = c.titulo ?: return
    Spacer(Modifier.height((maxSp * 0.3f).dp))
    TextoQueEntra(t, maxSp, 14f, Retro.textoSuave, Modifier.fillMaxWidth(), maxLines = 2, alineacion = alineacion)
}

/** La velocidad bien grande en 7 segmentos, con "km/h". */
@Composable
private fun BloqueVelocidad(kmh: Int, maxSp: Float, k: Float, enFila: Boolean, alineacion: TextAlign) {
    val color = Retro.digito
    if (enFila) {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f, fill = false)) {
                TextoQueEntra("$kmh", maxSp, 24f, color, Modifier, fontFamily = Segmentos)
            }
            Spacer(Modifier.width((6f * k).dp))
            Text("km/h", color = Retro.textoSuave, fontSize = (20f * k).aSp(), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = (4f * k).dp))
        }
    } else {
        TextoQueEntra("$kmh", maxSp, 24f, color, Modifier.fillMaxWidth(), fontFamily = Segmentos, alineacion = alineacion)
        Text("km/h", color = Retro.textoSuave, fontSize = (22f * k).aSp(), fontWeight = FontWeight.Bold)
    }
}

/** Temperatura de ahora, grande, con su dibujo (luna si es de noche). */
@Composable
private fun ClimaActual(clima: DatosClima, k: Float, alineacion: Alignment.Horizontal) {
    Row(
        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alineacion == Alignment.End) Arrangement.End else Arrangement.Start,
    ) {
        IconoClima(tipoDeCodigo(clima.ahoraCodigo), clima.esDeDia, Retro.digito, Modifier.size((64f * k).dp))
        Spacer(Modifier.width((10f * k).dp))
        Temperatura(clima.ahoraTemp, 64f * k, Retro.texto)
    }
}

/** "28°" en letra común gruesa (en 7 segmentos el 1 dejaba un hueco y se leía "2 1"). */
@Composable
internal fun Temperatura(valor: Int, sp: Float, color: Color) {
    Row(verticalAlignment = Alignment.Top) {
        Text("$valor", color = color, fontSize = (sp * 0.95f).aSp(), fontWeight = FontWeight.Bold, maxLines = 1)
        Text("\u00B0", color = color, fontSize = (sp * 0.6f).aSp(), fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Dos columnas chicas, "Hoy" y "Mañana": dibujo y máxima / mínima. */
@Composable
private fun ClimaDias(clima: DatosClima, k: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy((22f * k).dp), verticalAlignment = Alignment.Top) {
        DiaChico("Hoy", clima.hoyCodigo, clima.hoyMax, clima.hoyMin, k)
        DiaChico("Mañana", clima.mananaCodigo, clima.mananaMax, clima.mananaMin, k)
    }
}

@Composable
private fun DiaChico(titulo: String, codigo: Int, max: Int, min: Int, k: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(titulo, color = Retro.textoSuave, fontSize = (16f * k).aSp(), maxLines = 1)
        IconoClima(tipoDeCodigo(codigo), true, Retro.digito, Modifier.size((54f * k).dp))
        Text("$max\u00B0 / $min\u00B0", color = Retro.texto, fontSize = (19f * k).aSp(), fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** El clima en una sola línea: dibujo, temperatura de ahora y hoy / mañana (cuando falta lugar). */
@Composable
private fun ClimaLinea(clima: DatosClima, k: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        IconoClima(tipoDeCodigo(clima.ahoraCodigo), clima.esDeDia, Retro.digito, Modifier.size((30f * k).dp))
        Spacer(Modifier.width((8f * k).dp))
        Box(Modifier.weight(1f, fill = false)) {
            TextoQueEntra(
                "${clima.ahoraTemp}\u00B0  Hoy ${clima.hoyMax}\u00B0/${clima.hoyMin}\u00B0  Ma\u00F1ana ${clima.mananaMax}\u00B0/${clima.mananaMin}\u00B0",
                20f * k, 11f, Retro.texto, Modifier, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Las barras o la línea del espectro, según el estilo elegido en Ajustes. */
@Composable
private fun VisorEspectro(c: Contenido, modifier: Modifier, sinApagados: Boolean) {
    val niveles = rememberNiveles()
    if (c.estilo == "linea") Linea(niveles, modifier) else Barras(niveles, modifier, sinApagados)
}

/** sp que no crece con el tamaño de letra del sistema: acá el tamaño ya sale de la pantalla. */
@Composable
internal fun Float.aSp(): TextUnit {
    val escala = LocalDensity.current.fontScale
    return (this / escala).sp
}

/**
 * Texto que si no entra achica la letra (hasta [minSp]) y, si aun así no entra, termina en "…".
 * El interlineado sigue al tamaño, así que en 2 líneas no se encima consigo mismo.
 */
@Composable
internal fun TextoQueEntra(
    texto: String,
    maxSp: Float,
    minSp: Float,
    color: Color,
    modifier: Modifier,
    maxLines: Int = 1,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight? = null,
    alineacion: TextAlign = TextAlign.Start,
) {
    val minimo = minOf(minSp, maxSp)
    BoxWithConstraints(modifier) {
        val ancho = constraints.maxWidth
        var tam by remember(texto, maxSp, minimo, ancho, maxLines) { mutableFloatStateOf(maxSp) }
        Text(
            texto, color = color, fontSize = tam.aSp(), lineHeight = (tam * 1.15f).aSp(),
            maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            fontFamily = fontFamily, fontWeight = fontWeight, textAlign = alineacion,
            modifier = if (alineacion == TextAlign.Start) Modifier else Modifier.fillMaxWidth(),
            onTextLayout = { r -> if (r.hasVisualOverflow && tam > minimo) tam = maxOf(minimo, tam * 0.9f) },
        )
    }
}

/** Alturas animadas de cada barra (0..1) y sus picos, compartidas por los estilos. */
internal class Niveles(n: Int) {
    val alto = FloatArray(n)
    val objetivo = FloatArray(n)
    val pico = FloatArray(n)
    val picoEspera = FloatArray(n)
    /** Cambia en cada cuadro: leerlo al dibujar hace que se redibuje. */
    var cuadro by mutableLongStateOf(0L)
}

/** Sigue a [Espectro.nivelesAhora] cuadro a cuadro: sube de golpe y baja suave, como los equipos de antes. */
@Composable
internal fun rememberNiveles(): Niveles {
    val n = Espectro.BARRAS
    val v = remember { Niveles(n) }
    LaunchedEffect(Unit) {
        var antes = 0L
        while (true) {
            withFrameNanos { ahora ->
                val dt = if (antes == 0L) 0.016f else ((ahora - antes) / 1e9f).coerceIn(0f, 0.1f)
                antes = ahora
                // Lo que suena ahora por el parlante (las medidas llegan ~0,4 s antes)
                Espectro.nivelesAhora(v.objetivo, SystemClock.uptimeMillis())
                for (i in 0 until n) {
                    val objetivo = v.objetivo[i]
                    // Sube de golpe y baja rápido, así se ven los golpes de la música
                    v.alto[i] = if (objetivo > v.alto[i]) objetivo
                    else maxOf(objetivo, v.alto[i] - 2.4f * dt)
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
private fun Barras(v: Niveles, modifier: Modifier, sinApagados: Boolean = false) {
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
            // En movimiento no se dibujan los LED apagados de fondo (nada fijo que queme la pantalla)
            for (s in 0 until (if (sinApagados) minOf(prendidos, segmentos) else segmentos)) {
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

/** Pedido de abrir la pantalla grande ya (mantener apretado el visor). MainActivity mira [pedidos]. */
object PantallaGrandePedido {
    var pedidos by mutableIntStateOf(0)
        private set
    /** El último pedido que ya se atendió (sobrevive a girar la pantalla). */
    var atendidos = 0
    fun mostrar() { pedidos++ }
}
