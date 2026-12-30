package uy.adrian.miradio.ui

import android.os.SystemClock
import android.util.Log
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.TextureView
import android.view.View
import android.webkit.WebView
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uy.adrian.miradio.EstadoApp
import uy.adrian.miradio.data.Aclarado
import uy.adrian.miradio.data.Camara
import uy.adrian.miradio.data.Camaras
import uy.adrian.miradio.data.FuenteCamara
import uy.adrian.miradio.data.Grupo
import uy.adrian.miradio.data.SesionAntel
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Red
import uy.adrian.miradio.data.ResultadoCamara
import uy.adrian.miradio.data.RondaCamaras
import uy.adrian.miradio.data.esDeNocheEnMontevideo

/** Cuánto antes del cambio se empieza a cargar la que sigue. */
private const val ANTICIPO_MS = 12_000L
/** Lo máximo que se espera a que una cámara dé imagen. */
private const val ESPERA_MS = 25_000L
/** Las que abren una página entera tardan más, sobre todo en la tele, y pueden pasar un aviso antes. */
private const val ESPERA_WEB_MS = 75_000L
/** Sin avanzar este rato, la cámara que se está viendo se da por cortada. */
private const val TRABADA_MS = 12_000L

/** Si lo que dijo la página ([jsCamara]) es que está pasando un aviso. */
private fun esAviso(dice: String) = dice.substringBefore('|').let { it == "publicidad" || it == "anuncio" }

/** Para probar: si no es null, la pantalla grande muestra solo esta cámara. Se pide desde MainActivity. */
internal val soloEstaCamara = mutableStateOf<Camara?>(null)

/** Una cámara en pantalla o cargándose abajo. [estado] null = todavía carga. */
private class Capa(val n: Int, val camara: Camara) {
    var estado by mutableStateOf<ResultadoCamara?>(null)
    val opacidad = Animatable(1f)
    /** Ya dio imagen: si después se traba, queda quieta la última en vez de una pantalla negra. */
    var yaSeVio by mutableStateOf(false)
    /** Lo último que dijo la página, para el registro. */
    var detalle = ""
    /** El sitio pide entrar y en este aparato ya se había entrado. */
    var vencida = false
}

private const val REINTENTO_SESION_MS = 10 * 60_000L

/**
 * Estilo Cámaras: una cámara en vivo a pantalla completa y sin sonido, que pasa a otra cada tanto con un
 * fundido. La siguiente se carga debajo de la que se ve; si falla o trae publicidad, se prueba con otra sin
 * que se note. Con la app fuera de la vista no se baja nada.
 */
@Composable
internal fun SalvaCamaras(c: Contenido, modifier: Modifier, esTele: Boolean) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val sola by soloEstaCamara
    val elegidas = remember(sola) { sola?.let(::listOf) ?: Camaras.elegidas(prefs) }
    DisposableEffect(Unit) {
        onDispose {
            soloEstaCamara.value = null
            pruebaImagen.value = null
        }
    }
    val cadaMs = remember { Camaras.segundos(prefs) * 1_000L }
    val aLaVista by EstadoApp.aLaVista.collectAsState()
    // La primera es la de abajo; la última, la que se ve
    val capas = remember { mutableStateListOf<Capa>() }
    var vuelta by remember { mutableIntStateOf(0) }
    var hayAlguna by remember { mutableStateOf(true) }
    var antelVencida by remember { mutableStateOf(false) }
    val rondaActual = remember { arrayOfNulls<RondaCamaras>(1) }

    LaunchedEffect(aLaVista, sola) {
        capas.clear()
        if (!aLaVista) return@LaunchedEffect
        val ronda = RondaCamaras(elegidas).also { rondaActual[0] = it }
        var n = 0

        fun anotar(capa: Capa, r: ResultadoCamara) {
            ronda.anotar(capa.camara, r, SystemClock.elapsedRealtime())
            if (capa.camara.grupo == Grupo.ANTEL) {
                if (r == ResultadoCamara.LISTA) antelVencida = false
                else if (r == ResultadoCamara.SIN_SESION) antelVencida = capa.vencida
            }
        }

        // Carga cámaras debajo hasta que una dé imagen
        suspend fun traer(): Capa {
            while (true) {
                // Sin internet ninguna tiene la culpa: queda la última imagen y se espera, sin anotarles la falla
                val camara = if (!Red.hayInternet(context)) null
                else ronda.siguiente(SystemClock.elapsedRealtime(), capas.lastOrNull()?.camara) ?: run {
                    // La que se ve se cortó y no hay otra: se saca, así se puede volver a cargar
                    capas.lastOrNull()?.takeIf { it.estado != ResultadoCamara.LISTA }?.let { capas.remove(it) }
                    null
                }
                if (camara == null) {
                    hayAlguna = capas.isNotEmpty()
                    delay(5_000)
                    continue
                }
                hayAlguna = true
                val capa = Capa(n++, camara)
                capas.add(0, capa)
                val r = withTimeoutOrNull(if (camara.fuente == FuenteCamara.WEB) ESPERA_WEB_MS else ESPERA_MS) { snapshotFlow { capa.estado }.first { it != null } }
                    ?: if (esAviso(capa.detalle)) ResultadoCamara.PUBLICIDAD else ResultadoCamara.FALLO
                Log.i("Camaras", "${camara.id}: $r ${capa.detalle}")
                anotar(capa, r)
                if (r == ResultadoCamara.LISTA) {
                    capa.yaSeVio = true
                    return capa
                }
                capas.remove(capa)
            }
        }

        var actual = traer()
        while (true) {
            // Se ve hasta que toque cambiar, o hasta que se corte o aparezca publicidad
            withTimeoutOrNull(cadaMs - ANTICIPO_MS) { snapshotFlow { actual.estado }.first { it != ResultadoCamara.LISTA } }
            val desde = SystemClock.elapsedRealtime()
            val proxima = traer()
            val falta = ANTICIPO_MS - (SystemClock.elapsedRealtime() - desde)
            if (falta > 0) withTimeoutOrNull(falta) { snapshotFlow { actual.estado }.first { it != ResultadoCamara.LISTA } }
            actual.estado?.takeIf { it != ResultadoCamara.LISTA && proxima.camara.id != actual.camara.id }?.let {
                Log.i("Camaras", "${actual.camara.id} se cortó: $it ${actual.detalle}")
                anotar(actual, it)
            }
            vuelta++
            actual.opacidad.animateTo(0f, tween(900))
            capas.remove(actual)
            actual = proxima
        }
    }

    // La sesión de Antel dura 8 horas: mientras se ven las cámaras se pide otra cada tanto, antes de que venza
    var sesion by remember { mutableStateOf(SesionAntel.leer(prefs)) }
    fun guardar(s: SesionAntel) {
        if (s == sesion) return
        sesion = s
        s.guardar(prefs)
        RenovarAntelDeFondo.programar(context)
    }
    DisposableEffect(aLaVista) {
        // Sin ninguna de Antel elegida acá no se renueva (abajo): sigue la tarea de fondo
        RenovarAntelDeFondo.camarasALaVista = aLaVista && elegidas.any { it.grupo == Grupo.ANTEL }
        // Pudo renovarse de fondo mientras no se veían
        if (aLaVista) sesion = SesionAntel.leer(prefs)
        onDispose { RenovarAntelDeFondo.camarasALaVista = false }
    }
    var renovando by remember { mutableStateOf(false) }
    LaunchedEffect(aLaVista) {
        renovando = false
        if (!aLaVista || elegidas.none { it.grupo == Grupo.ANTEL }) return@LaunchedEffect
        // Primero que arranque la cámara, y sin insistir enseguida si no se pudo
        delay(20_000)
        while (true) {
            val toca = sesion.tocaRenovar(System.currentTimeMillis())
            if (toca) renovando = true
            delay(if (toca) REINTENTO_SESION_MS else 30_000)
        }
    }

    val arriba = capas.lastOrNull()
    val seVe = arriba != null && (arriba.estado == ResultadoCamara.LISTA || (arriba.estado == ResultadoCamara.FALLO && arriba.yaSeVio))
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        // Acostado llena la pantalla (corta un poco los bordes); parado se ve entera
        val recorta = maxWidth > maxHeight
        if (renovando) RenovarAntel { r, vence ->
            val ahora = System.currentTimeMillis()
            Log.i("Camaras", "sesión de Antel: $r, abierta hace ${(ahora - sesion.desde) / 60_000} min, vence en ${(vence * 1_000 - ahora) / 60_000} min")
            guardar(sesion.conResultado(r, ahora, vence * 1_000))
            if (r == Renovacion.RENOVADA) {
                // Si ya había vencido, las de Antel estaban descansando: vuelven enseguida
                if (antelVencida) rondaActual[0]?.despertar(Grupo.ANTEL)
                antelVencida = false
            }
            renovando = false
        }
        capas.forEachIndexed { i, capa ->
            // La de arriba, y la que aparece detrás cuando la de arriba se empieza a ir
            val aLaVistaYa = i == capas.lastIndex || capas[i + 1].opacidad.targetValue < 1f
            key(capa.n) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = capa.opacidad.value }.background(Color.Black)) {
                    if (capa.camara.fuente == FuenteCamara.WEB) CamaraWeb(
                        capa.camara, recorta, aLaVistaYa, capas.size == 1, esTele,
                        alDecir = {
                            capa.detalle = it
                            if (it == "sesion|vencida") capa.vencida = true
                        },
                        alVencer = { guardar(sesion.vista(System.currentTimeMillis(), it * 1_000)) },
                    ) { capa.estado = it }
                    else CamaraDirecta(capa.camara, recorta, esTele) { capa.estado = it }
                }
            }
        }
        // Mientras no hay ninguna para mostrar (al empezar, o si la que se veía pasó un aviso)
        if (!seVe) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        elegidas.isEmpty() -> "No hay cámaras elegidas. Se eligen en Ajustes, Diseño."
                        hayAlguna -> "Buscando cámaras…"
                        else -> "Ahora no se puede ver ninguna cámara. Se vuelve a probar sola."
                    },
                    color = Retro.textoSuave, fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp),
                )
            }
        }
        // El cartel cambia de esquina con cada cámara: nada queda fijo en la pantalla
        val esquina = listOf(Alignment.BottomStart, Alignment.BottomEnd, Alignment.TopEnd, Alignment.TopStart)[vuelta % 4]
        val nombre = (if ((arriba?.opacidad?.targetValue ?: 1f) < 1f) capas.getOrNull(capas.size - 2) ?: arriba else arriba)?.camara?.nombre
        CartelCamara(c, nombre.takeIf { seVe }, antelVencida, Modifier.align(esquina).safeDrawingPadding().padding(16.dp))
    }
}

/** Hora, clima, velocidad, qué radio suena y qué cámara es, sobre una placa oscura para que se lea siempre. */
@Composable
private fun CartelCamara(c: Contenido, camara: String?, antelVencida: Boolean, modifier: Modifier) {
    Column(
        modifier.widthIn(max = 420.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            HoraSegmentos(c.hora, 38f, Color.White)
            c.clima?.let { Text("${it.ahoraTemp}\u00B0", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
            c.kmh?.let { Text("$it km/h", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
        }
        if (camara != null) {
            Text(camara, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        c.emisora?.let {
            Text(it.nombre, color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (antelVencida) {
            Text("Sesión de Antel vencida", color = Color(0xFFFFC857), fontSize = 16.sp)
        }
    }
}

private fun pincel(a: Aclarado) = Paint().apply {
    colorFilter = ColorMatrixColorFilter(
        ColorMatrix().apply {
            setSaturation(a.saturacion)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        a.rojo, 0f, 0f, 0f, a.masRojo * 255,
                        0f, a.verde, 0f, 0f, a.masVerde * 255,
                        0f, 0f, a.azul, 0f, a.masAzul * 255,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        },
    )
}

/** Una cámara con dirección de video propia, en un reproductor aparte del de la radio y sin pista de audio. */
@OptIn(UnstableApi::class)
@Composable
private fun CamaraDirecta(camara: Camara, recorta: Boolean, esTele: Boolean, alCambiar: (ResultadoCamara) -> Unit) {
    val context = LocalContext.current
    var proporcion by remember { mutableFloatStateOf(16f / 9f) }
    val dioImagen = remember { booleanArrayOf(false) }
    val vista = remember { TextureView(context) }
    val reproductor = remember {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                // En el teléfono alcanza con 480p; en la tele, hasta 720p
                .setMaxVideoSize(if (esTele) 1280 else 854, if (esTele) 720 else 480)
                .build()
            setVideoTextureView(vista)
        }
    }
    DisposableEffect(Unit) {
        val escucha = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    proporcion = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }

            override fun onRenderedFirstFrame() {
                dioImagen[0] = true
                alCambiar(ResultadoCamara.LISTA)
            }

            override fun onPlayerError(error: PlaybackException) = alCambiar(ResultadoCamara.FALLO)
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) alCambiar(ResultadoCamara.FALLO)
            }
        }
        reproductor.addListener(escucha)
        onDispose { reproductor.release() }
    }
    LaunchedEffect(Unit) {
        val url = try {
            withContext(Dispatchers.IO) { Camaras.resolver(camara) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (url == null) {
            alCambiar(ResultadoCamara.FALLO)
            return@LaunchedEffect
        }
        reproductor.setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        reproductor.prepare()
        reproductor.play()
        // Se trabó después de verse: se da por cortada. Si todavía no arrancó, corre el plazo de quien la carga (ESPERA_MS)
        var ultima = -1L
        var quieta = 0L
        var aclarada = false
        while (true) {
            if (camara.noche != null && esDeNocheEnMontevideo(System.currentTimeMillis()) != aclarada) {
                aclarada = !aclarada
                vista.setLayerType(View.LAYER_TYPE_HARDWARE, if (aclarada) pincel(camara.noche) else null)
            }
            delay(1_000)
            val p = reproductor.currentPosition
            quieta = if (p != ultima) 0L else quieta + 1_000
            ultima = p
            if (dioImagen[0] && quieta >= TRABADA_MS) alCambiar(ResultadoCamara.FALLO)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val porAncho = maxWidth / proporcion
        val usarAncho = if (recorta) porAncho >= maxHeight else porAncho <= maxHeight
        val ancho = if (usarAncho) maxWidth else maxHeight * proporcion
        AndroidView(factory = { vista }, modifier = Modifier.requiredSize(ancho, ancho / proporcion))
    }
}

/** Una cámara que solo se ve en su página: se abre con la sesión de este aparato y se agranda el video. */
@Composable
private fun CamaraWeb(
    camara: Camara, recorta: Boolean, ve: Boolean, sola: Boolean, esTele: Boolean, alDecir: (String) -> Unit, alVencer: (Long) -> Unit, alCambiar: (ResultadoCamara) -> Unit,
) {
    val context = LocalContext.current
    val web: WebView? = remember {
        // Sin WebView instalado (o actualizándose) crearlo tira excepción
        runCatching {
            crearWeb(context, muda = true, alMorir = { alCambiar(ResultadoCamara.FALLO) }).apply {
                isFocusable = false
                loadUrl(camara.url)
            }
        }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            web?.stopLoading()
            web?.destroy()
        }
    }
    var conImagen by remember { mutableStateOf(false) }
    LaunchedEffect(recorta, ve, sola, conImagen) {
        if (web == null || !conImagen) return@LaunchedEffect
        val codigo = withContext(Dispatchers.IO) { context.assets.open("camaras/imagen.js").bufferedReader().use { it.readText() } }
        // El chip de la tele no llega con la versión completa: arranca un escalón más abajo
        val minimo = if (esTele) 1 else 0
        var antes = ""
        while (true) {
            web.evaluateJavascript(jsImagen(camara, recorta, ve, sola, minimo, System.currentTimeMillis())) { r ->
                val dice = r?.trim('"').orEmpty()
                if (dice == "falta") web.evaluateJavascript(codigo, null)
                dice.split('|').getOrNull(1)?.toIntOrNull()?.let { escalonImagen[camara.id] = maxOf(escalonImagen[camara.id] ?: 0, it) }
                if (dice != antes) Log.i("Camaras", "${camara.id} imagen: $dice")
                antes = dice
            }
            delay(1_000)
        }
    }
    LaunchedEffect(recorta) {
        if (web == null) {
            alCambiar(ResultadoCamara.FALLO)
            return@LaunchedEffect
        }
        val noche = camara.noche?.takeIf { esDeNocheEnMontevideo(System.currentTimeMillis()) }
        // El color de noche va sobre la capa y no como filtro de la página: el navegador de la tele lo dibujaba corrido
        web.setLayerType(View.LAYER_TYPE_HARDWARE, noche?.let(::pincel))
        val js = jsCamara(recorta, if (noche == null) camara.filtro else null)
        var ultimoBien = 0L
        var seguidas = 0
        var pideSesion = 0
        var probeEntrar = false
        var avisoDesde = 0L
        var ultimoAviso = ""
        while (true) {
            delay(1_000)
            web.evaluateJavascript(js) { r ->
                val ahora = SystemClock.elapsedRealtime()
                val dice = r?.trim('"').orEmpty()
                alDecir(dice)
                // Para el registro: cuánto duró cada aviso y si se llegó a tocar el botón de saltear
                if (esAviso(dice)) {
                    if (avisoDesde == 0L) avisoDesde = ahora
                    ultimoAviso = dice
                } else if (avisoDesde > 0L) {
                    Log.i("Camaras", "${camara.id}: pasó un aviso de ${(ahora - avisoDesde) / 1000} s, $ultimoAviso")
                    avisoDesde = 0L
                }
                when (dice.substringBefore('|')) {
                    "bien" -> {
                        seguidas++
                        ultimoBien = ahora
                        // Dos veces seguidas avanzando: ya hay imagen de verdad
                        if (seguidas == 2) {
                            conImagen = true
                            alCambiar(ResultadoCamara.LISTA)
                            if (camara.grupo == Grupo.ANTEL) web.evaluateJavascript(JS_CUANDO_VENCE) { v -> v?.toLongOrNull()?.let(alVencer) }
                        }
                    }
                    // Antes de mostrarla se espera escondida a que termine (el botón de saltear se toca solo); si ya se veía, se pasa a otra
                    "publicidad", "anuncio" -> if (seguidas >= 2) alCambiar(ResultadoCamara.PUBLICIDAD) else seguidas = 0
                    "sinsenal" -> alCambiar(ResultadoCamara.SIN_SENAL)
                    "sesion" -> if (++pideSesion >= 6) {
                        // Una sola vez por cámara: si el sitio todavía lo recuerda, entra sin pedir la clave
                        if (!probeEntrar && dice == "sesion|vencida") {
                            probeEntrar = true
                            pideSesion = -6
                            web.evaluateJavascript(JS_VOLVER_A_ENTRAR) { Log.i("Camaras", "${camara.id}: vuelve a entrar, $it") }
                        } else alCambiar(ResultadoCamara.SIN_SESION)
                    }
                    else -> {
                        pideSesion = 0
                        if (ultimoBien > 0 && ahora - ultimoBien > TRABADA_MS) alCambiar(ResultadoCamara.FALLO)
                    }
                }
            }
        }
    }
    if (web != null) AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
}
