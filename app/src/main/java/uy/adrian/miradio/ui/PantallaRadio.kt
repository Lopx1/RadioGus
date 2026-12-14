package uy.adrian.miradio.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import uy.adrian.miradio.data.YouTube
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import uy.adrian.miradio.audio.Medidor
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.audio.textoKbps
import uy.adrian.miradio.audio.SonidoSintonia
import uy.adrian.miradio.audio.Vibracion
import uy.adrian.miradio.audio.Velocidad
import uy.adrian.miradio.EstadoApp
import uy.adrian.miradio.R
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Consumo
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Red
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.Segmentos7
import uy.adrian.miradio.data.etiqueta
import uy.adrian.miradio.data.segmentos7
import uy.adrian.miradio.data.segmentosFrecuencia
import uy.adrian.miradio.data.VigiaVivos
import android.os.SystemClock
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

data class EstadoAudio(
    val quiereSonar: Boolean = false,
    val cargando: Boolean = false,
    /** Se agotaron los reintentos: la radio no conecta. */
    val error: Boolean = false,
)

/** Pasa un tamaño "en dp" a sp sin que lo agrande la letra grande del sistema (si no, se desborda). */
@Composable
private fun tam(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

@Composable
fun PantallaRadio(
    player: Player?,
    audio: EstadoAudio,
    onEmisoras: () -> Unit,
    onEcualizador: () -> Unit,
    onAjustes: () -> Unit,
    /** Hay una versión nueva de la app: se marca el botón Ajustes con un puntito. */
    hayVersionNueva: Boolean = false,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val todas by Repositorio.emisoras.collectAsState()
    val banda by Repositorio.banda.collectAsState()
    val actual by Repositorio.actual.collectAsState()
    // Dial o video del vivo (solo con un canal de YouTube puesto)
    val esCanalYT = YouTube.esYT(actual)
    val paginaDial = rememberPagerState(pageCount = { 2 })
    val alcancePager = rememberCoroutineScope()
    LaunchedEffect(esCanalYT) { if (!esCanalYT && paginaDial.currentPage != 0) paginaDial.scrollToPage(0) }
    ModoVideoDial(verVideo = esCanalYT && paginaDial.settledPage == 1, player = player, sonando = audio.quiereSonar)
    val stream by Repositorio.streamActual.collectAsState()
    // Lo que el reproductor baja de verdad (promedio de 5 s); null hasta la primera medición
    val kbpsMedido by Medidor.kbps.collectAsState()
    val favoritos by Repositorio.favoritos.collectAsState()
    val aviso by Repositorio.aviso.collectAsState()
    val cargandoLista by Repositorio.cargando.collectAsState()
    val senal by Repositorio.senal.collectAsState()
    val sonandoAhora by Repositorio.sonandoAhora.collectAsState()
    val reconectando by Repositorio.reconectando.collectAsState()
    val vivos by VigiaVivos.enVivo.collectAsState()
    val recienArranco by VigiaVivos.recienArranco.collectAsState()
    val diseno by DisenoStore.estado
    // Acostado o parado: cada posición guarda sus propios lugares y tamaños
    val config = LocalConfiguration.current
    val acostado = config.screenWidthDp > config.screenHeightDp
    var editando by DisenoStore.editando
    // El video del vivo está del lado de la pantalla que tiene más lugar: si el dial está en la mitad de arriba,
    // el video queda ARRIBA (flecha arriba o deslizar hacia abajo); si no, ABAJO
    val videoArriba = diseno.cajas(acostado)[Bloque.DIAL]?.let { it.y + it.h / 2f < 0.5f } ?: false
    var confirmarReinicio by rememberSaveable { mutableStateOf(false) }
    var elegirDiseno by rememberSaveable { mutableStateOf(false) }
    // Cartel grande que dura 2 segundos (memorias). Cada vez que se muestra, el plazo vuelve a empezar.
    var cartel by remember { mutableStateOf<String?>(null) }
    var cartelVez by remember { mutableStateOf(0) }
    val mostrarCartel: (String) -> Unit = { cartel = it; cartelVez++ }
    LaunchedEffect(cartelVez) {
        if (cartel != null) {
            delay(2_000)
            cartel = null
        }
    }
    // Control remoto: qué perilla o dial está "agarrado" con OK (‹ › hacen lo suyo; si no, solo mueven el foco).
    // Se suelta solo a los 6 s sin tocar nada (agarreVez reinicia el plazo), con Atrás, al editar o al perder el foco.
    var agarrado by remember { mutableStateOf<Bloque?>(null) }
    var agarreVez by remember { mutableStateOf(0) }
    LaunchedEffect(agarrado, agarreVez) {
        if (agarrado != null) {
            delay(6_000)
            agarrado = null
        }
    }
    LaunchedEffect(editando) { if (editando) agarrado = null }
    BackHandler(enabled = agarrado != null && !editando) { agarrado = null }
    // Aviso de arriba (4 s): dos OK cortos seguidos en una perilla o el dial
    var avisoPausa by remember { mutableStateOf(false) }
    var avisoPausaVez by remember { mutableStateOf(0) }
    LaunchedEffect(avisoPausaVez) {
        if (avisoPausa) {
            delay(4_000)
            avisoPausa = false
        }
    }
    // Recorrido con el control remoto (qué bloque, qué paso) y si es un aparato sin pantalla táctil
    val estadoEdicion = remember { EstadoEdicion() }
    val tv = remember { ControlRemoto.sinTactil(context) }
    val focosMarco = remember { Bloque.entries.associateWith { FocusRequester() } }
    var confirmarCancelar by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    // "Listo": todo ya está guardado, solo se sale
    val salirDeEdicion = {
        DisenoStore.guardar(prefs)
        DisenoStore.terminarEdicion()
    }
    // "Cancelar": vuelve a como estaba al entrar (si hubo cambios, antes se confirma)
    val cancelarEdicion = {
        if (DisenoStore.hayCambiosDeEdicion()) confirmarCancelar = true else DisenoStore.cancelarEdicion(prefs)
    }
    // Atrás: si hay un paso en marcha (mover, tamaño, letra) lo suelta; si no, es Listo
    BackHandler(enabled = editando) {
        if (estadoEdicion.modo != MODO_NADA) estadoEdicion.modo = MODO_NADA else salirDeEdicion()
    }

    // Velocímetro: tocar el visor alterna entre la frecuencia y los km/h (GPS solo a la vista y en km/h)
    var visorVelocidad by remember { mutableStateOf(prefs.getBoolean(Prefs.VISOR_VELOCIDAD, false)) }
    val kmh by Velocidad.kmh.collectAsState()
    val aLaVista by EstadoApp.aLaVista.collectAsState()
    DisposableEffect(aLaVista, visorVelocidad) {
        if (aLaVista && visorVelocidad) Velocidad.usar(context, "visor") else Velocidad.soltar("visor")
        onDispose { Velocidad.soltar("visor") }
    }
    val ponerVisorVelocidad: (Boolean) -> Unit = { si ->
        visorVelocidad = si
        prefs.edit().putBoolean(Prefs.VISOR_VELOCIDAD, si).apply()
    }
    var explicarVelocimetro by rememberSaveable { mutableStateOf(false) }
    val pedirUbicacion = rememberPedirUbicacion(onPermitido = { ponerVisorVelocidad(true) })
    if (explicarVelocimetro) {
        DialogoPermisoVelocidad(TEXTO_PERMISO_VISOR, onContinuar = pedirUbicacion, onCerrar = { explicarVelocimetro = false })
    }
    val tocarVisor: () -> Unit = {
        // En la tele no hay GPS: OK sobre el visor abre la pantalla grande en vez de pedir la ubicación
        if (ControlRemoto.sinTactil(context)) PantallaGrandePedido.mostrar()
        else if (visorVelocidad) ponerVisorVelocidad(false)
        else if (Velocidad.tienePermiso(context)) ponerVisorVelocidad(true)
        else explicarVelocimetro = true
    }

    val deLaBanda = remember(todas, banda) { Repositorio.deBanda(banda, todas) }

    // Posición de la aguja: sigue a la radio actual, salvo mientras se arrastra
    var arrastrando by remember { mutableStateOf<Float?>(null) }
    val posicionActual = actual?.takeIf { it.banda == banda }?.let { posicionEnDial(it, deLaBanda) }
        ?: rangoDial(banda, deLaBanda.size).start
    val aguja = arrastrando ?: posicionActual
    fun radioEn(v: Float): Emisora? = masCercana(v, deLaBanda)?.takeIf {
        val tolerancia = when (banda) { Banda.FM -> 0.15f; Banda.AM -> 15f; Banda.WEB, Banda.YT -> 0.5f }
        abs(posicionEnDial(it, deLaBanda) - v) <= tolerancia
    }
    val bajoAguja: Emisora? = arrastrando?.let { radioEn(it) }

    // Sintonía: estática mientras se arrastra y un toquecito al pasar por cada radio
    val ultimaPasada = remember { arrayOfNulls<String>(1) }
    // Cuándo se movió el dial o la perilla por última vez (para no tapar con carteles mientras se sintoniza)
    val ultimoMovimiento = remember { longArrayOf(0L) }
    val mover: (Float) -> Unit = { v ->
        ultimoMovimiento[0] = SystemClock.elapsedRealtime()
        if (arrastrando == null) {
            ultimaPasada[0] = radioEn(aguja)?.id
            if (prefs.getBoolean(Prefs.SINTONIA_SONIDO, true)) SonidoSintonia.empezar(context, player)
        }
        arrastrando = v
        val e = radioEn(v)
        if (e == null) {
            // Salió de la radio: si vuelve a la misma, vuelve a vibrar
            ultimaPasada[0] = null
        } else if (e.id != ultimaPasada[0]) {
            ultimaPasada[0] = e.id
            if (prefs.getBoolean(Prefs.SINTONIA_VIBRAR, true)) Vibracion.tic(context)
        }
    }
    // Al soltar el dial, la ventana o la perilla de sintonía: engancha la radio más cercana
    val soltar: (Float) -> Unit = { v ->
        ultimoMovimiento[0] = SystemClock.elapsedRealtime()
        arrastrando = null
        val destino = masCercana(v, deLaBanda)
        SonidoSintonia.terminar(haciaRadio = destino?.tieneSenal == true)
        destino?.let { Reproductor.tocar(context, player, it) }
    }
    val saltarCon: (Int) -> Unit = { paso ->
        if (prefs.getBoolean(Prefs.SINTONIA_SONIDO, true)) SonidoSintonia.rafaga(context)
        Reproductor.saltar(context, player, paso)
    }
    LaunchedEffect(Unit) { if (prefs.getBoolean(Prefs.SINTONIA_SONIDO, true)) SonidoSintonia.preparar(context) }

    // Control remoto de la tele: en un aparato sin pantalla táctil el dial arranca con el foco, y si llega
    // una flecha sin nada enfocado (MainActivity avisa), también va al dial
    val focoDial = remember { FocusRequester() }
    // A dónde saltar con el control cuando el foco de Compose no encuentra vecino (ver MoverFocoLogico)
    val focoVisor = remember { FocusRequester() }
    val focoVolumen = remember { FocusRequester() }
    val focoSintonia = remember { FocusRequester() }
    val focoMemorias = remember { FocusRequester() }
    val focosBloque = remember { mapOf(Bloque.VISOR to focoVisor, Bloque.DIAL to focoDial, Bloque.BOTONES to focoVolumen,
        Bloque.SINTONIA to focoSintonia, Bloque.MEMORIAS to focoMemorias) }
    // En qué bloque está el foco (null = en el riel de botones o en ninguno)
    val bloqueConFoco = remember { arrayOfNulls<Bloque>(1) }
    val focosRiel = remember { List(8) { FocusRequester() } }
    val alFocoBloque: (Bloque, Boolean) -> Unit = { b, tiene ->
        if (tiene) bloqueConFoco[0] = b else if (bloqueConFoco[0] == b) bloqueConFoco[0] = null
    }
    val hayFoco = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) {
        if (ControlRemoto.sinTactil(context)) {
            // Que el dial ya esté armado. Android puede darle el foco al primer botón (el visor) justo después,
            // por eso se mira dos veces: si no hay foco, o quedó en el visor sin que se apretara nada, va al dial
            repeat(2) {
                delay(if (it == 0) 150 else 500)
                if (!hayFoco[0] || bloqueConFoco[0] == Bloque.VISOR) runCatching { focoDial.requestFocus() }
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { ControlRemoto.pedidosDeFoco }.drop(1).collect {
            if (!hayFoco[0]) {
                // Editando, el foco va al primer bloque (el visor); si no, al dial
                if (DisenoStore.editando.value) runCatching { focosMarco.getValue(Bloque.VISOR).requestFocus() }
                else runCatching { focoDial.requestFocus() }
            }
        }
    }
    // Al entrar a editar con el control, el foco va al visor; al salir, vuelve al dial (en el teléfono, a nada)
    val primeraVez = remember { booleanArrayOf(true) }
    LaunchedEffect(editando) {
        val esPrimera = primeraVez[0]
        primeraVez[0] = false
        estadoEdicion.reiniciar()
        if (editando) {
            if (tv) repeat(25) {
                if (estadoEdicion.bloque != null) return@LaunchedEffect
                runCatching { focosMarco.getValue(Bloque.VISOR).requestFocus() }
                delay(60)
            }
        } else if (!esPrimera) {
            if (tv) {
                // Aunque el foco haya quedado en un botón del riel (el "Listo" apretado con OK), vuelve al dial
                repeat(3) {
                    delay(80)
                    runCatching { focoDial.requestFocus() }
                }
            } else focusManager.clearFocus(force = true)
        }
    }
    DisposableEffect(Unit) {
        ControlRemoto.radioALaVista = true
        onDispose { ControlRemoto.radioALaVista = false }
    }

    // Canales de YouTube: en vivo según el vigía, o porque está sonando bien ahora mismo
    val sonandoBien = audio.quiereSonar && !audio.cargando && !audio.error && !reconectando
    fun estaEnVivo(e: Emisora?): Boolean = e != null && (e.id in vivos || (e.id == actual?.id && sonandoBien))
    val apagadas = if (banda == Banda.YT) deLaBanda.filterNot { estaEnVivo(it) }.map { it.id }.toSet() else emptySet()

    // "Arrancó el vivo de X": solo con el dial quieto (sin arrastrar ni girar en los últimos 2 s); se va a los 10 s
    var cartelVivo by remember { mutableStateOf<Emisora?>(null) }
    LaunchedEffect(recienArranco) {
        val e = recienArranco
        if (e == null) {
            cartelVivo = null
            return@LaunchedEffect
        }
        while (arrastrando != null || SystemClock.elapsedRealtime() - ultimoMovimiento[0] < 2_000) delay(250)
        cartelVivo = e
        delay(10_000)
        cartelVivo = null
        VigiaVivos.visto()
    }
    DisposableEffect(Unit) { onDispose { SonidoSintonia.cancelarArrastre() } }

    val estado = when {
        arrastrando != null -> if (bajoAguja != null) "Soltá para escuchar" else "Sintonizando…"
        actual == null -> aviso ?: "Mové el dial o elegí una radio"
        actual?.tieneSenal == false -> "Esta radio no transmite por internet"
        audio.error -> "Error de conexión · tocá la perilla para reintentar"
        reconectando && audio.quiereSonar -> "Buscando señal…"
        audio.cargando && audio.quiereSonar -> "Conectando…"
        audio.quiereSonar -> buildString {
            append("● EN VIVO")
            // Lo medido si ya hay; si no, el valor guardado de la emisora (en canales de YouTube no:
            // el guardado es fijo y no es real, sobre todo con video)
            val kbps = kbpsMedido?.takeIf { it > 0 }
                ?: if (YouTube.esYT(actual)) null else stream?.bitrate?.takeIf { it > 0 }
            kbps?.let { append(" · ${textoKbps(it)}") }
            Red.tipo(context).takeIf { it.isNotBlank() }?.let { append(" · $it") }
        }
        else -> aviso ?: "En pausa"
    }

    // Agarrar con OK: lo mismo para el dial y las dos perillas
    @Composable
    fun Modifier.agarreBloque(b: Bloque, izquierda: () -> Boolean, derecha: () -> Boolean): Modifier = agarreTv(
        agarrada = agarrado == b,
        onAgarrar = { agarrado = b; agarreVez++ },
        onSoltar = { if (agarrado == b) agarrado = null },
        onIzquierda = izquierda,
        onDerecha = derecha,
        onOkLargo = { Reproductor.playPausa(context, player) },
        onDosOk = { avisoPausa = true; avisoPausaVez++ },
        onTecla = { agarreVez++ },
    )

    @Composable
    fun contenido(b: Bloque) {
        when (b) {
            Bloque.VISOR -> Visor(
                emisora = if (arrastrando != null) bajoAguja else actual,
                banda = banda,
                posicion = aguja,
                indiceWeb = if (esDeLista(banda)) aguja.toInt() + 1 else null,
                // Solo en EN VIVO: si el canal que se ve está en vivo ahora
                vivoYT = if (banda == Banda.YT) estaEnVivo(if (arrastrando != null) bajoAguja else actual?.takeIf { it.banda == Banda.YT }) else null,
                sonando = if (arrastrando == null && audio.quiereSonar && !audio.error) sonandoAhora?.takeIf { it.isNotBlank() } else null,
                estado = estado,
                enVivo = arrastrando == null && audio.quiereSonar && !audio.cargando && !audio.error && !reconectando,
                // Las rayitas de señal, solo en radios de internet que están sonando
                senal = if (arrastrando == null && audio.quiereSonar && !audio.cargando && !audio.error && !reconectando &&
                    actual?.tieneSenal == true
                ) senal.coerceIn(0, 4) else null,
                error = arrastrando == null && audio.error,
                escalaNumero = diseno.letra(Letra.VISOR_NUMERO, acostado),
                escalaTexto = diseno.letra(Letra.VISOR_TEXTO, acostado),
                velocidad = visorVelocidad,
                kmh = kmh,
                // Acomodando el diseño el toque es para mover el bloque, no para alternar
                onTocar = if (editando) null else tocarVisor,
                modifier = Modifier.focusRequester(focoVisor),
            )
            Bloque.DIAL -> BoxWithConstraints(
                Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Retro.visor).padding(4.dp),
            ) {
                // Flechas ‹ › chicas adentro de la pantallita, una en cada borde. La franja para tocar
                // es de 48 dp (o menos si el bloque es muy angosto) y la escala no entra ahí.
                val franja = minOf(48.dp, maxWidth * 0.2f)
                Box(
                    Modifier.fillMaxSize()
                        // Control remoto: OK agarra (‹ › cambian de radio, OK suelta) y OK mantenido pone pausa o play.
                        // Sin agarrar, las flechas solo mueven el foco a otro bloque
                        .focusRequester(focoDial)
                        .focoTv(RoundedCornerShape(6.dp), agrandar = 1f)
                        .agarreBloque(Bloque.DIAL, izquierda = { saltarCon(-1); true }, derecha = { saltarCon(1); true })
                        // Canal de YouTube: la flecha hacia el video (arriba o abajo, según dónde esté el dial) pasa al
                        // video y la contraria vuelve al dial (si no, el foco sigue de largo)
                        .onKeyEvent { ev ->
                            if (!esCanalYT || ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                            val haciaVideo = if (videoArriba) Key.DirectionUp else Key.DirectionDown
                            val haciaDial = if (videoArriba) Key.DirectionDown else Key.DirectionUp
                            when {
                                ev.key == haciaVideo && paginaDial.currentPage == 0 -> {
                                    agarrado = null
                                    alcancePager.launch { paginaDial.animateScrollToPage(1) }
                                    true
                                }
                                ev.key == haciaDial && paginaDial.currentPage == 1 -> {
                                    agarrado = null
                                    alcancePager.launch { paginaDial.animateScrollToPage(0) }
                                    true
                                }
                                else -> false
                            }
                        }
                        .focusable(enabled = !editando)
                        .semantics { contentDescription = "Dial. Arrastrá para cambiar de radio" },
                    contentAlignment = Alignment.Center,
                ) {
                    val contenidoDial: @Composable () -> Unit = {
                        when {
                            deLaBanda.isEmpty() -> Text(
                                when {
                                    banda == Banda.YT -> "Agregá canales de YouTube en Emisoras"
                                    cargandoLista -> "Cargando radios…"
                                    else -> "No hay radios en esta banda"
                                },
                                color = Retro.textoSuave, fontSize = 15.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = franja),
                            )
                            diseno.dial == TipoDial.KNOB ->
                                DialVentana(banda, deLaBanda, aguja, mover, soltar, Modifier.fillMaxSize(),
                                    diseno.letra(Letra.DIAL_NUMEROS, acostado), margenLados = franja, apagadas = apagadas)
                            else -> Dial(banda, deLaBanda, aguja, mover, soltar, Modifier.fillMaxSize(),
                                diseno.letra(Letra.DIAL_NUMEROS, acostado), margenLados = franja, apagadas = apagadas)
                        }
                    }
                    // Canal de YouTube: deslizando arriba/abajo se pasa del dial al video del vivo. Con el dial en la
                    // mitad de arriba el video está arriba: el pager va al revés y su página entra desde arriba
                    if (esCanalYT) {
                        VerticalPager(paginaDial, Modifier.fillMaxSize(), reverseLayout = videoArriba) { pagina ->
                            if (pagina == 0) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { contenidoDial() }
                            else VideoVivo(player, Modifier.fillMaxSize())
                        }
                    } else contenidoDial()
                    FlechaSalto(-1, { saltarCon(-1) }, Modifier.align(Alignment.CenterStart).width(franja).fillMaxHeight())
                    FlechaSalto(1, { saltarCon(1) }, Modifier.align(Alignment.CenterEnd).width(franja).fillMaxHeight())
                    if (agarrado == Bloque.DIAL) EtiquetaAgarre("‹ › sintonizar · OK soltar", Modifier.align(Alignment.BottomCenter))
                }
            }
            Bloque.BOTONES -> Box(Modifier.fillMaxSize()) {
                PerillaVolumen(
                    player, audio.quiereSonar, audio.error,
                    Modifier.fillMaxSize()
                        // Control remoto: OK agarra (‹ › bajan y suben el volumen, OK suelta); OK mantenido pone pausa o play
                        .focusRequester(focoVolumen)
                        .focoTv(RoundedCornerShape(6.dp), agrandar = 1f)
                        .agarreBloque(
                            Bloque.BOTONES,
                            izquierda = { Reproductor.volumen(context, subir = false); true },
                            derecha = { Reproductor.volumen(context, subir = true); true },
                        )
                        .focusable(enabled = !editando)
                        .clip(RoundedCornerShape(6.dp)).background(Retro.bloque).padding(6.dp),
                    escala = diseno.letra(Letra.BOTONES_ICONOS, acostado),
                    tipo = diseno.perilla,
                )
                if (agarrado == Bloque.BOTONES) EtiquetaAgarre("‹ › volumen · OK soltar", Modifier.align(Alignment.BottomCenter))
            }
            // Solo existe en las cajas del modo Perilla; gira por el mismo camino que el dial (estática, vibración)
            Bloque.SINTONIA -> Box(Modifier.fillMaxSize()) {
                PerillaSintonia(
                    banda, deLaBanda, aguja, mover, soltar,
                    Modifier.fillMaxSize()
                        // Control remoto: igual que el dial
                        .focusRequester(focoSintonia)
                        .focoTv(RoundedCornerShape(6.dp), agrandar = 1f)
                        .agarreBloque(Bloque.SINTONIA, izquierda = { saltarCon(-1); true }, derecha = { saltarCon(1); true })
                        .focusable(enabled = !editando)
                        .clip(RoundedCornerShape(6.dp)).background(Retro.bloque).padding(6.dp),
                    escala = diseno.letra(Letra.SINTONIA_PERILLA, acostado),
                    tipo = diseno.perilla,
                )
                if (agarrado == Bloque.SINTONIA) EtiquetaAgarre("‹ › sintonizar · OK soltar", Modifier.align(Alignment.BottomCenter))
            }
            Bloque.MEMORIAS -> Memorias(
                favoritos, actual, diseno.letra(Letra.MEMORIAS_NUMERO, acostado), diseno.letra(Letra.MEMORIAS_NOMBRE, acostado),
                focoPrimera = focoMemorias,
                onTocar = { Reproductor.tocar(context, player, it) },
                onTocarVacia = { mostrarCartel("Mantené presionado para guardar la radio actual") },
                onGuardar = { indice ->
                    val a = actual
                    if (a == null) {
                        mostrarCartel("Primero elegí una radio")
                    } else {
                        val n = Repositorio.guardarEnMemoria(indice, a)
                        Vibracion.tic(context)
                        mostrarCartel("Guardado en memoria $n")
                    }
                },
            )
        }
    }

    Box(
        Modifier.fillMaxSize().background(Retro.fondo).onFocusChanged { hayFoco[0] = it.hasFocus }
            // Control remoto, fuera de edición: arriba / abajo que ningún bloque usó. Primero lo de siempre (el foco
            // de Compose va al vecino de verdad); si no hay nadie arriba o abajo (el dial de un diseño en una sola
            // fila, por ejemplo, que usa ‹ › para cambiar de radio), arriba salta al bloque de su izquierda y abajo
            // al de su derecha, así ningún bloque queda sin poder alcanzarse.
            .onKeyEvent { ev ->
                if (editando || ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                val arriba = when (ev.key) {
                    Key.DirectionUp -> true
                    Key.DirectionDown -> false
                    else -> return@onKeyEvent false
                }
                if (focusManager.moveFocus(if (arriba) FocusDirection.Up else FocusDirection.Down)) return@onKeyEvent true
                val desde = bloqueConFoco[0] ?: return@onKeyEvent false
                val cajas = diseno.cajas(acostado)
                val hacia = bloqueDeLaFila(cajas, desde, izquierda = arriba)
                if (hacia != null) return@onKeyEvent runCatching { focosBloque.getValue(hacia).requestFocus() }.isSuccess
                // Abajo y nadie a la derecha (el volumen, que usa ‹ › para el volumen): se pasa al riel de botones,
                // al que está a la altura del bloque. Si no, con el diseño de fábrica no habría cómo llegar al riel.
                val yo = cajas[desde]
                if (arriba || yo == null || !acostado) return@onKeyEvent false
                val botones = if (editando) 5 else 6
                val i = ((yo.y + yo.h / 2f) * botones).toInt().coerceIn(0, botones - 1)
                runCatching { focosRiel[i].requestFocus() }.isSuccess
            },
    ) {
        val horizontal = acostado
        // Cada modo del dial tiene sus propias cajas (el modo Perilla suma la de sintonía)
        val cajas = diseno.cajas(horizontal)
        // Todo cambio del modo edición queda anotado para poder deshacerlo
        // Siempre sobre el diseño de AHORA (no el de la última composición): con las flechas del control
        // pueden llegar dos pasos antes de que la pantalla se rearme
        val aplicarCajas: (Map<Bloque, Caja>, Any?) -> Unit = { nuevas, gesto ->
            val d = DisenoStore.estado.value
            if (gesto != null) DisenoStore.anotarSeguido(gesto, horizontal) else DisenoStore.anotar(horizontal)
            DisenoStore.guardar(prefs, d.con(horizontal, nuevas, d.letras(horizontal)))
        }
        val cambiarLetra: (Letra, Float) -> Unit = { l, delta ->
            val d = DisenoStore.estado.value
            DisenoStore.anotarLetra(l, horizontal)
            val nuevo = Math.round((d.letra(l, horizontal) + delta).coerceIn(0.5f, 2.5f) * 100f) / 100f
            DisenoStore.guardar(prefs, d.conLetra(l, nuevo, horizontal))
        }
        val restablecer = {
            DisenoStore.anotar(horizontal)
            DisenoStore.guardar(prefs, DisenoStore.estado.value.reiniciado(horizontal))
        }
        val aplicarDiseno: (DisenoListo) -> Unit = { d ->
            DisenoStore.anotar(horizontal)
            DisenoStore.guardar(prefs, diseno.con(horizontal, d.cajas(horizontal, diseno.dial), d.letras))
        }

        val esFav = favoritos.any { it.id == actual?.id }
        val acciones = if (editando) {
            // Acomodando: terminar, cancelar (vuelve a como estaba al entrar), deshacer, elegir un diseño armado o reiniciar
            listOf(
                Accion(Icons.Filled.Check, "Listo", color = Retro.acento) { salirDeEdicion() },
                Accion(Icons.Filled.Close, "Cancelar") { cancelarEdicion() },
                Accion(Icons.AutoMirrored.Filled.Undo, "Deshacer", habilitada = DisenoStore.puedeDeshacer(horizontal)) {
                    DisenoStore.deshacer(prefs, horizontal)
                },
                Accion(Icons.Filled.Dashboard, "Diseños") { elegirDiseno = true },
                Accion(Icons.Filled.Refresh, "Reiniciar") { confirmarReinicio = true },
            )
        } else {
            listOf(
                Accion(Icons.AutoMirrored.Filled.List, "Emisoras", onClick = onEmisoras),
                Accion(null, "Banda", texto = banda.etiqueta) {
                    // Pasa a la siguiente banda que tenga radios. EN VIVO (YouTube) está siempre: sin canales
                    // muestra cómo agregarlos.
                    val orden = Banda.entries
                    val siguiente = (1..orden.size).map { orden[(orden.indexOf(banda) + it) % orden.size] }
                        .firstOrNull { b -> b == Banda.YT || todas.any { it.banda == b } } ?: banda
                    Repositorio.cambiarBanda(siguiente)
                },
                Accion(if (esFav) Icons.Filled.Star else Icons.Filled.StarBorder, "Favorita",
                    color = if (esFav) Retro.acento else Retro.texto, estado = if (esFav) "Es favorita" else "No es favorita") { actual?.let { Repositorio.alternarFavorita(it) } },
                Accion(Icons.Filled.Equalizer, "Ecualizar", onClick = onEcualizador),
                Accion(Icons.Filled.Settings, "Ajustes", punto = hayVersionNueva, onClick = onAjustes),
                Accion(Icons.Filled.PowerSettingsNew, "Apagar") { player?.stop() },
            )
        }

        if (confirmarReinicio) {
            AlertDialog(
                onDismissRequest = { confirmarReinicio = false },
                title = { Text("¿Reiniciar esta pantalla?") },
                text = {
                    Text(
                        "Vuelve esta pantalla a como venía: lugares y letras de lo que estás viendo " +
                            "(${diseno.dial.titulo}, ${if (acostado) "horizontal" else "vertical"}). Después podés Deshacer.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = { confirmarReinicio = false; restablecer() }, modifier = Modifier.focoTv()) { Text("Reiniciar") }
                },
                dismissButton = { TextButton(onClick = { confirmarReinicio = false }, modifier = Modifier.focoTv()) { Text("Seguir editando") } },
            )
        }

        if (confirmarCancelar && editando) {
            AlertDialog(
                onDismissRequest = { confirmarCancelar = false },
                title = { Text("¿Cancelar los cambios?") },
                text = { Text("Todo vuelve a como estaba cuando entraste a editar la pantalla.") },
                confirmButton = {
                    TextButton(onClick = { confirmarCancelar = false; DisenoStore.cancelarEdicion(prefs) }, modifier = Modifier.focoTv()) {
                        Text("Descartar cambios")
                    }
                },
                dismissButton = { TextButton(onClick = { confirmarCancelar = false }, modifier = Modifier.focoTv()) { Text("Seguir editando") } },
            )
        }

        if (elegirDiseno) {
            AlertDialog(
                onDismissRequest = { elegirDiseno = false },
                title = { Text("Diseños predefinidos") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Se aplica a la pantalla en ${if (horizontal) "horizontal" else "vertical"}. Para revertirlo, tocá Deshacer.",
                            color = Retro.textoSuave, fontSize = 14.sp,
                        )
                        DisenoListo.entries.forEach { d ->
                            OpcionRetro(
                                d.titulo, Modifier.fillMaxWidth(), detalle = d.detalle,
                                elegida = cajas == d.cajas(horizontal, diseno.dial) && diseno.letras(horizontal) == d.letras,
                            ) {
                                elegirDiseno = false
                                aplicarDiseno(d)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { elegirDiseno = false }, modifier = Modifier.focoTv()) { Text("Cerrar") } },
            )
        }

        if (horizontal) {
            Row(Modifier.fillMaxSize()) {
                AreaBloques(Modifier.weight(1f).fillMaxHeight(), cajas, editando, aplicarCajas, diseno, horizontal, cambiarLetra,
                    estadoEdicion, tv, focosMarco, salirDeEdicion, alFocoBloque) { contenido(it) }
                Riel(acciones, vertical = true, focosRiel, Modifier.width(76.dp).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                AreaBloques(Modifier.weight(1f).fillMaxWidth(), cajas, editando, aplicarCajas, diseno, horizontal, cambiarLetra,
                    estadoEdicion, tv, focosMarco, salirDeEdicion, alFocoBloque) { contenido(it) }
                Riel(acciones, vertical = false, focosRiel, Modifier.fillMaxWidth().height(64.dp))
            }
        }

        // Con el control remoto: barra fija de una línea abajo, sobre el contenido (sin tapar los botones)
        if (editando && tv) {
            BarraAyudaEdicion(
                estadoEdicion,
                Modifier.align(if (horizontal) Alignment.BottomStart else Alignment.BottomCenter).zIndex(12f)
                    .padding(end = if (horizontal) 76.dp else 0.dp, bottom = if (horizontal) 0.dp else 64.dp),
            )
        }

        cartel?.let { texto ->
            Box(
                Modifier.align(Alignment.Center).zIndex(10f).padding(24.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Retro.panel)
                    .border(2.dp, Retro.linea, RoundedCornerShape(14.dp))
                    .padding(horizontal = 32.dp, vertical = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(texto, color = Retro.texto, fontSize = tam(30f), fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, lineHeight = tam(36f))
            }
        }

        // Aviso de pausa: dos OK cortos seguidos en una perilla o el dial
        if (avisoPausa) {
            Box(
                Modifier.align(Alignment.TopCenter).zIndex(11.5f).padding(16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Retro.panel)
                    .border(2.dp, Retro.linea, RoundedCornerShape(14.dp))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Mantené OK para pausar", color = Retro.texto, fontSize = tam(26f), fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, lineHeight = tam(32f))
            }
        }

        // Aviso de un canal guardado que empezó a transmitir: tocarlo lo pone
        cartelVivo?.let { e ->
            Box(
                Modifier.align(Alignment.TopCenter).zIndex(11f).padding(16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Retro.panel)
                    .border(2.dp, Retro.linea, RoundedCornerShape(14.dp))
                    .clickable {
                        Reproductor.tocar(context, player, e)
                        cartelVivo = null
                        VigiaVivos.visto()
                    }
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("${e.nombre} está en vivo", color = Retro.texto, fontSize = tam(26f), fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, lineHeight = tam(32f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Cartelito pegado al borde de abajo de un bloque agarrado con OK: qué hacen las flechas y cómo soltarlo. */
@Composable
private fun EtiquetaAgarre(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto, color = Retro.texto, fontSize = tam(14f), fontWeight = FontWeight.Bold,
        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        modifier = modifier.padding(bottom = 8.dp, start = 10.dp, end = 10.dp)
            .clip(RoundedCornerShape(8.dp)).background(Retro.panel.copy(alpha = 0.92f))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/**
 * El bloque que está al lado en la misma fila (se pisan en vertical): el más cercano a la izquierda o a la derecha.
 * Sirve cuando arriba o abajo no hay nada y el bloque usa ‹ › para otra cosa.
 */
private fun bloqueDeLaFila(cajas: Map<Bloque, Caja>, desde: Bloque, izquierda: Boolean): Bloque? {
    val yo = cajas[desde] ?: return null
    return cajas.filter { (b, c) ->
        b != desde &&
            minOf(yo.y + yo.h, c.y + c.h) - maxOf(yo.y, c.y) > 0.25f * minOf(yo.h, c.h) &&
            if (izquierda) c.x + c.w / 2f < yo.x + yo.w / 2f else c.x + c.w / 2f > yo.x + yo.w / 2f
    }.minByOrNull { (_, c) -> abs((c.x + c.w / 2f) - (yo.x + yo.w / 2f)) }?.key
}

private class Accion(
    val icono: ImageVector?,
    val nombre: String,
    val texto: String? = null,
    val color: Color = Retro.texto,
    val punto: Boolean = false,
    val habilitada: Boolean = true,
    /** Lo que TalkBack agrega después del nombre (por ejemplo, si la radio ya es favorita). */
    val estado: String? = null,
    val onClick: () -> Unit,
)

/** Columna (acostado) o fila (parado) con todos los botones de la app. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Riel(acciones: List<Accion>, vertical: Boolean, focos: List<FocusRequester>, modifier: Modifier) {
    val item: @Composable (Int, Accion, Modifier) -> Unit = { i, a, mod ->
        Column(
            mod.clip(RoundedCornerShape(8.dp)).focusRequester(focos[i]).clickable(enabled = a.habilitada, role = Role.Button, onClick = a.onClick)
                .semantics { a.estado?.let { stateDescription = it } }
                .padding(2.dp)
                .graphicsLayer { alpha = if (a.habilitada) 1f else 0.35f },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (a.icono != null) {
                Box {
                    // El nombre ya está escrito abajo: el ícono no se lee dos veces
                    Icon(a.icono, null, tint = a.color, modifier = Modifier.size(28.dp))
                    if (a.punto) {
                        Box(
                            Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Retro.acento)
                                .border(1.5.dp, Retro.barra, CircleShape),
                        )
                    }
                }
            } else {
                Box(
                    Modifier.border(1.5.dp, Retro.linea, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    val t = a.texto ?: ""
                    Text(t, color = Color.White, fontSize = tam(if (t.length > 4) 10f else 14f), fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false)
                }
            }
            Text(a.nombre, color = Retro.texto, fontSize = tam(12f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    // Al riel se entra de costado (desde los bloques de al lado): con arriba o abajo desde un bloque, Compose
    // saltaba al botón del riel que queda "más arriba", lejos de donde se estaba
    val soloDeCostado = Modifier.focusProperties {
        enter = { d ->
            val cruza = if (vertical) d == FocusDirection.Up || d == FocusDirection.Down
            else d == FocusDirection.Left || d == FocusDirection.Right
            if (cruza) FocusRequester.Cancel else FocusRequester.Default
        }
    }.focusGroup()
    if (vertical) {
        Column(modifier.then(soloDeCostado).background(Retro.barra).padding(vertical = 4.dp)) {
            acciones.forEachIndexed { i, a -> item(i, a, Modifier.fillMaxWidth().weight(1f)) }
        }
    } else {
        Row(modifier.then(soloDeCostado).background(Retro.barra).padding(horizontal = 4.dp)) {
            acciones.forEachIndexed { i, a -> item(i, a, Modifier.fillMaxHeight().weight(1f)) }
        }
    }
}

/** Lo que se ve mientras se arrastra o estira un bloque: dónde va y cómo quedarían los demás. */
private class Arrastre(
    val bloque: Bloque,
    /** Cómo estaba todo al empezar. */
    val base: Map<Bloque, Caja>,
    /** Dónde está el bloque agarrado (ya pegado por el imán). */
    val mostrado: Caja,
    /** Cómo queda todo si se suelta ahora, sin nada encimado. */
    val propuesta: Map<Bloque, Caja>,
    val guiasX: List<Float>,
    val guiasY: List<Float>,
)

/**
 * Área donde van los bloques, cada uno en su caja. En modo edición se mueven y estiran:
 * el agarrado se ve semitransparente arriba de todo y los demás se corren en vivo a donde van a quedar.
 * Los carteles − + de la letra se dibujan acá, arriba de todo y dentro del área, no adentro de cada bloque.
 */
@Composable
private fun AreaBloques(
    modifier: Modifier,
    cajas: Map<Bloque, Caja>,
    editando: Boolean,
    onAplicar: (Map<Bloque, Caja>, Any?) -> Unit,
    diseno: Diseno,
    horizontal: Boolean,
    onLetra: (Letra, Float) -> Unit,
    estado: EstadoEdicion,
    tv: Boolean,
    focosMarco: Map<Bloque, FocusRequester>,
    onSalir: () -> Unit,
    /** Un bloque ganó o perdió el foco del control (fuera de edición). */
    onFoco: (Bloque, Boolean) -> Unit,
    contenido: @Composable (Bloque) -> Unit,
) {
    var arrastre by remember { mutableStateOf<Arrastre?>(null) }
    // Si se sale del modo edición o se gira el teléfono a mitad de un arrastre, no queda colgado
    LaunchedEffect(editando, horizontal) { arrastre = null }
    val aplicar by rememberUpdatedState(onAplicar)

    fun mover(b: Bloque, cruda: Caja, esquina: Esquina?, umbral: Float) {
        // Las cajas de AHORA (no las de la última composición): con el control pueden llegar dos pasos seguidos
        val base = arrastre?.takeIf { it.bloque == b }?.base ?: DisenoStore.estado.value.cajas(horizontal)
        val otras = base.filterKeys { it != b }.values
        val im = if (esquina == null) imantarMover(cruda, otras, umbral)
        else imantarEstirar(cruda, esquina.izquierda, esquina.arriba, otras, umbral)
        arrastre = Arrastre(b, base, im.caja, acomodar(base + (b to im.caja), b), im.guiasX, im.guiasY)
    }

    fun terminar(gesto: Any?) {
        val a = arrastre ?: return
        arrastre = null
        if (a.propuesta != a.base) aplicar(a.propuesta, gesto)
    }

    BoxWithConstraints(modifier.padding(8.dp)) {
        val anchoTotal = maxWidth
        val altoTotal = maxHeight
        val hueco = 6.dp
        val densidad = LocalDensity.current
        val anchoPx = with(densidad) { anchoTotal.toPx() }
        val altoPx = with(densidad) { altoTotal.toPx() }
        val a = arrastre

        // Dónde va cada bloque ahora (el agarrado sigue al dedo; los demás van y vienen con un resorte suave)
        val vivas = LinkedHashMap<Bloque, Caja>()
        Bloque.entries.forEach { b ->
            val fija = cajas[b] ?: return@forEach
            val agarrado = a?.bloque == b
            val objetivo = when {
                a == null -> fija
                agarrado -> a.mostrado
                else -> a.propuesta[b] ?: fija
            }
            vivas[b] = key(b) { animarCaja(objetivo, inmediato = agarrado || !editando) }
        }

        Bloque.entries.forEach { b ->
            val fija = cajas[b] ?: return@forEach
            val c = vivas.getValue(b)
            key(b) {
                val agarrado = a?.bloque == b
                val elegido = editando && estado.bloque == b
                Box(
                    Modifier
                        .zIndex(if (agarrado) 1f else if (elegido) 0.5f else 0f)
                        .offset(x = anchoTotal * c.x, y = altoTotal * c.y)
                        .size(
                            width = (anchoTotal * c.w - hueco).coerceAtLeast(20.dp),
                            height = (altoTotal * c.h - hueco).coerceAtLeast(20.dp),
                        )
                        .graphicsLayer { alpha = if (agarrado) 0.6f else 1f }
                        .then(if (editando) Modifier else Modifier.onFocusChanged { onFoco(b, it.hasFocus) }),
                ) {
                    // Editando, lo de adentro no toma el foco del control: lo toma el marco del bloque
                    CompositionLocalProvider(LocalEditandoDiseno provides editando) { contenido(b) }
                    if (editando) {
                        MarcoEdicion(
                            b, { DisenoStore.estado.value.cajas(horizontal)[b] ?: fija }, anchoPx, altoPx,
                            onMover = { cruda, esquina, umbral -> mover(b, cruda, esquina, umbral) },
                            onFin = { gesto -> terminar(gesto) },
                            estado, tv, focosMarco.getValue(b), onSalir,
                        )
                    }
                }
            }
        }

        // Carteles − + de la letra: arriba de todo (también de las esquinas de estirar), siempre dentro del área.
        // Con el control remoto solo está el del bloque que está en el paso "letra".
        if (editando) {
            val candidatos = Bloque.entries.filter { b ->
                b in vivas && a?.bloque != b && (!tv || (estado.bloque == b && estado.modo == MODO_LETRA))
            }
            val letrasDe = candidatos.map { b -> Letra.entries.filter { it.bloque == b } }
            val medidas = candidatos.mapIndexed { i, b ->
                val c = vivas.getValue(b)
                medidaCartel(letrasDe[i].size, anchoTotal.value * c.w - 6f, altoTotal.value * c.h - 6f)
            }
            val centros = candidatos.map { b ->
                val c = vivas.getValue(b)
                (anchoTotal.value * (c.x + c.w / 2f)) to (altoTotal.value * (c.y + c.h / 2f))
            }
            // Con la barra de ayuda abajo (tele) el cartel no se mete debajo de ella
            val reserva = if (tv) 40f else 0f
            val lugares = ubicarCarteles(centros, medidas.map { it.ancho to it.alto }, anchoTotal.value, altoTotal.value - reserva)
            candidatos.forEachIndexed { i, b ->
                key(b) {
                    CartelLetras(
                        b, letrasDe[i], medidas[i], onLetra, tv, estado, focosMarco.getValue(b),
                        Modifier.offset(x = lugares[i].x.dp, y = lugares[i].y.dp).zIndex(3f),
                    )
                }
            }
        }

        // Líneas guía del imán, mientras dure el arrastre
        if (a != null && (a.guiasX.isNotEmpty() || a.guiasY.isNotEmpty())) {
            Canvas(Modifier.matchParentSize().zIndex(2f)) {
                val grosor = 1.5.dp.toPx()
                val medio = hueco.toPx() / 2f
                // Entre dos bloques la guía va en el medio del hueco; en los bordes del área, pegada al borde
                fun lugar(v: Float, total: Float) = when {
                    v <= 0.001f -> grosor / 2f
                    v >= 0.999f -> total - medio * 2f + grosor / 2f
                    else -> v * total - medio
                }
                a.guiasX.forEach { v ->
                    val x = lugar(v, size.width)
                    drawLine(Retro.acento, Offset(x, 0f), Offset(x, size.height), grosor)
                }
                a.guiasY.forEach { v ->
                    val y = lugar(v, size.height)
                    drawLine(Retro.acento, Offset(0f, y), Offset(size.width, y), grosor)
                }
            }
        }
    }
}

/** Caja que va hacia [objetivo] con un resorte suave (o salta directo si [inmediato]). */
@Composable
private fun animarCaja(objetivo: Caja, inmediato: Boolean): Caja {
    val ax = remember { Animatable(objetivo.x) }
    val ay = remember { Animatable(objetivo.y) }
    val aw = remember { Animatable(objetivo.w) }
    val ah = remember { Animatable(objetivo.h) }
    LaunchedEffect(objetivo, inmediato) {
        if (inmediato) {
            ax.snapTo(objetivo.x); ay.snapTo(objetivo.y); aw.snapTo(objetivo.w); ah.snapTo(objetivo.h)
        } else {
            val resorte = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
            launch { ax.animateTo(objetivo.x, resorte) }
            launch { ay.animateTo(objetivo.y, resorte) }
            launch { aw.animateTo(objetivo.w, resorte) }
            launch { ah.animateTo(objetivo.h, resorte) }
        }
    }
    return if (inmediato) objetivo else Caja(ax.value, ay.value, aw.value, ah.value)
}

private enum class Esquina(val alineacion: Alignment, val izquierda: Boolean, val arriba: Boolean) {
    ARRIBA_IZQ(Alignment.TopStart, true, true),
    ARRIBA_DER(Alignment.TopEnd, false, true),
    ABAJO_IZQ(Alignment.BottomStart, true, false),
    ABAJO_DER(Alignment.BottomEnd, false, false),
}

/** Latido suave (0,45 a 1) mientras [activo]; si no, queda en 1 sin gastar cuadros. */
@Composable
internal fun pulsoEdicion(activo: Boolean): State<Float> {
    if (!activo) return remember { mutableStateOf(1f) }
    val t = rememberInfiniteTransition(label = "pulsoEdicion")
    return t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulso")
}

/**
 * Marco de un bloque en modo edición. Con el dedo: arrastrar el medio mueve el bloque y los círculos de las
 * esquinas lo estiran. Con el control remoto, todo con OK sobre el bloque enfocado: OK = mover (flechas),
 * OK = tamaño (flechas), OK = letra (el foco pasa a los − + del cartel), OK largo o Atrás = soltar el paso.
 * Sin paso, las flechas pasan de un bloque a otro y Atrás sale (Listo).
 */
@Composable
private fun BoxScope.MarcoEdicion(
    bloque: Bloque,
    cajaViva: () -> Caja,
    anchoPx: Float,
    altoPx: Float,
    onMover: (Caja, Esquina?, Float) -> Unit,
    /** Terminó un arrastre o un paso del control; el parámetro agrupa los pasos seguidos en un solo "Deshacer". */
    onFin: (Any?) -> Unit,
    estado: EstadoEdicion,
    tv: Boolean,
    focoMarco: FocusRequester,
    onSalir: () -> Unit,
) {
    val mover by rememberUpdatedState(onMover)
    val fin by rememberUpdatedState(onFin)
    val salir by rememberUpdatedState(onSalir)
    var enfocado by remember { mutableStateOf(false) }
    // En el paso "letra" el foco está en los botones del cartel, pero el bloque sigue siendo el elegido
    val elegido = estado.bloque == bloque && (enfocado || estado.modo == MODO_LETRA)
    val modo = if (elegido) estado.modo else MODO_NADA
    val enPaso = modo == MODO_MOVER || modo == MODO_TAMANO
    val pulso = pulsoEdicion(enPaso)
    val okAbajo = remember { booleanArrayOf(false) }
    val okLargo = remember { booleanArrayOf(false) }

    fun moverTv(dx: Float, dy: Float) {
        mover(moverPaso(cajaViva(), dx, dy), null, IMAN_TV)
        fin(bloque to "mover")
    }
    fun estirarTv(dw: Float, dh: Float) {
        // Crece hacia la flecha, por los lados que se fijaron al entrar al paso tamaño
        val izq = estado.tamanoIzq
        val arr = estado.tamanoArriba
        val esquina = when {
            izq && arr -> Esquina.ARRIBA_IZQ
            izq -> Esquina.ABAJO_IZQ
            arr -> Esquina.ARRIBA_DER
            else -> Esquina.ABAJO_DER
        }
        mover(estirarHacia(cajaViva(), dw, dh, izq, arr), esquina, IMAN_TV)
        fin(bloque to "estirar")
    }

    BoxWithConstraints(
        Modifier.matchParentSize()
            .drawBehind {
                val esquina = CornerRadius(6.dp.toPx())
                if (!elegido) {
                    // Sin foco: el borde naranja fino de siempre (se ve que se puede tocar y arrastrar)
                    val g = 2.dp.toPx()
                    drawRoundRect(Retro.acento.copy(alpha = 0.10f), cornerRadius = esquina)
                    drawRoundRect(Retro.acento, Offset(g / 2f, g / 2f), Size(size.width - g, size.height - g), esquina, style = Stroke(g))
                } else {
                    // Elegido: borde grueso del color del visor y relleno claro; en MOVER y TAMAÑO, además, un brillo que late
                    val p = if (enPaso) pulso.value else 1f
                    val g = 4.dp.toPx()
                    drawRoundRect(Color.White.copy(alpha = if (enPaso) 0.10f + 0.12f * p else 0.12f), cornerRadius = esquina)
                    if (enPaso) {
                        drawRoundRect(Retro.digito.copy(alpha = 0.35f * p), Offset.Zero, size, esquina, style = Stroke(12.dp.toPx()))
                    }
                    drawRoundRect(
                        Retro.digito.copy(alpha = if (enPaso) 0.55f + 0.45f * p else 1f),
                        Offset(g / 2f, g / 2f), Size(size.width - g, size.height - g), esquina, style = Stroke(g),
                    )
                }
            }
            .focusRequester(focoMarco)
            .onFocusChanged {
                enfocado = it.hasFocus
                if (it.hasFocus) {
                    estado.bloque = bloque
                } else if (estado.modo != MODO_LETRA && estado.bloque == bloque) {
                    // El foco se fue a otro lado: sin paso en marcha y sin bloque elegido
                    estado.bloque = null
                    estado.modo = MODO_NADA
                }
            }
            .onKeyEvent { ev ->
                val esOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
                when {
                    // Atrás: suelta el paso; sin paso, es Listo. Nunca hace falta apretarlo dos veces "en el vacío"
                    ev.key == Key.Back || ev.key == Key.Escape -> {
                        if (ev.type == KeyEventType.KeyDown) {
                            if (estado.modo != MODO_NADA) estado.modo = MODO_NADA else salir()
                        }
                        true
                    }
                    // OK corto pasa al paso siguiente (al soltarlo); OK largo suelta el paso
                    esOk -> {
                        when (ev.type) {
                            KeyEventType.KeyDown -> {
                                if (ev.nativeKeyEvent.repeatCount == 0) {
                                    okAbajo[0] = true
                                    okLargo[0] = false
                                } else if (okAbajo[0] && !okLargo[0]) {
                                    okLargo[0] = true
                                    estado.modo = MODO_NADA
                                }
                            }
                            KeyEventType.KeyUp -> {
                                if (okAbajo[0] && !okLargo[0]) {
                                    estado.modo = if (tv) minOf(estado.modo + 1, MODO_LETRA) else (estado.modo + 1) % MODO_LETRA
                                    if (estado.modo == MODO_TAMANO) {
                                        // Los lados por los que crece quedan fijos hasta salir del paso
                                        val c = cajaViva()
                                        estado.tamanoIzq = estiraPorIzquierda(c)
                                        estado.tamanoArriba = estiraPorArriba(c)
                                    }
                                }
                                okAbajo[0] = false
                                okLargo[0] = false
                            }
                            else -> {}
                        }
                        true
                    }
                    ev.type != KeyEventType.KeyDown -> false
                    else -> {
                        val (dx, dy) = when (ev.key) {
                            Key.DirectionLeft -> -1f to 0f
                            Key.DirectionRight -> 1f to 0f
                            Key.DirectionUp -> 0f to -1f
                            Key.DirectionDown -> 0f to 1f
                            else -> return@onKeyEvent false
                        }
                        when (estado.modo) {
                            MODO_MOVER -> { moverTv(dx * PASO_TV, dy * PASO_TV); true }
                            MODO_TAMANO -> { estirarTv(dx * PASO_TV, dy * PASO_TV); true }
                            else -> false // sin paso: el foco pasa a otro bloque
                        }
                    }
                }
            }
            .focusable()
            .semantics { contentDescription = "Bloque ${bloque.titulo}" }
            .pointerInput(bloque, anchoPx, altoPx) {
                // La caja "cruda" sigue al dedo; el imán y el acomodo se aplican afuera
                var c = cajaViva()
                detectDragGestures(onDragStart = { c = cajaViva() }, onDragEnd = { fin(null) }, onDragCancel = { fin(null) }) { cambio, d ->
                    cambio.consume()
                    c = c.copy(
                        x = (c.x + d.x / anchoPx).coerceIn(0f, 1f - c.w),
                        y = (c.y + d.y / altoPx).coerceIn(0f, 1f - c.h),
                    )
                    mover(c, null, IMAN)
                }
            },
    ) {
        // Círculos de las esquinas para estirar. La zona de toque es de 48 dp; en bloques muy chicos se achica
        // para que quede lugar en el medio para arrastrar. Con el control remoto solo están en el paso "tamaño".
        val zona = minOf(48.dp, maxOf(24.dp, minOf(maxWidth, maxHeight) * 0.45f))
        if (!tv || modo == MODO_TAMANO) {
            Esquina.entries.forEach { e ->
                Box(
                    Modifier.align(e.alineacion).size(zona)
                        .pointerInput(bloque, e, anchoPx, altoPx) {
                            var c = cajaViva()
                            detectDragGestures(onDragStart = { c = cajaViva() }, onDragEnd = { fin(null) }, onDragCancel = { fin(null) }) { cambio, d ->
                                cambio.consume()
                                c = estirarCaja(c, e.izquierda, e.arriba, d.x / anchoPx, d.y / altoPx)
                                mover(c, e, IMAN)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(if (modo == MODO_TAMANO) 28.dp else 22.dp).clip(CircleShape)
                            .background(if (modo == MODO_TAMANO) Retro.digito else Retro.acento)
                            .border(2.dp, Color.Black, CircleShape),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Visor(
    emisora: Emisora?,
    banda: Banda,
    posicion: Float,
    indiceWeb: Int?,
    /** Solo en la banda EN VIVO: si el canal está en vivo ahora (null en las otras bandas). */
    vivoYT: Boolean?,
    sonando: String?,
    estado: String,
    enVivo: Boolean,
    /** Rayitas encendidas (0..4), o null si no corresponde mostrarlas. */
    senal: Int?,
    error: Boolean,
    escalaNumero: Float,
    escalaTexto: Float,
    /** El número grande muestra la velocidad en km/h en lugar de la frecuencia. */
    velocidad: Boolean = false,
    /** Velocidad del GPS, o null si no hay dato. */
    kmh: Int? = null,
    /** Tocar el visor (alterna frecuencia y velocidad); null = no se puede tocar (acomodando el diseño). */
    onTocar: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val hora by horaActual()
    val gastoMucho by Consumo.pasoElTope.collectAsState()
    // Control remoto: mantener apretado OK abre la pantalla grande (como mantener el dedo); un OK corto alterna
    var okDesde by remember { mutableLongStateOf(0L) }
    var okMantenido by remember { mutableStateOf(false) }
    val tocable = if (onTocar != null) {
        Modifier
            .onPreviewKeyEvent { ev ->
                val esOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
                if (!esOk) return@onPreviewKeyEvent false
                when (ev.type) {
                    KeyEventType.KeyDown -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            okDesde = ev.nativeKeyEvent.eventTime
                            okMantenido = false
                            false
                        } else {
                            if (!okMantenido && okMantenidoYa(ev.nativeKeyEvent, okDesde)) {
                                okMantenido = true
                                PantallaGrandePedido.mostrar()
                            }
                            true
                        }
                    }
                    // Si ya abrió la pantalla grande, soltar OK no tiene que alternar la velocidad
                    KeyEventType.KeyUp -> okMantenido.also { okMantenido = false }
                    else -> false
                }
            }
            .combinedClickable(
                onClickLabel = if (velocidad) "Tocar para ver la frecuencia" else "Tocar para ver la velocidad",
                onLongClickLabel = "Abrir la pantalla grande",
                onClick = onTocar,
                onLongClick = { PantallaGrandePedido.mostrar() },
            )
    } else Modifier
    BoxWithConstraints(
        modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).then(tocable).background(Retro.visor),
    ) {
    // Bloque chico: menos margen, así queda lugar para lo que importa
    val margenH = if (maxWidth < 140.dp) 4.dp else 10.dp
    val margenV = if (maxHeight < 80.dp) 2.dp else 6.dp
    BoxWithConstraints(
        Modifier.fillMaxSize().padding(horizontal = margenH, vertical = margenV),
        contentAlignment = Alignment.Center,
    ) {
        // Todo se calcula según el lugar que tenga el visor
        val (digitos, unidad) = if (velocidad) {
            // Velocímetro: mismos segmentos, alineado a la derecha; sin dato del GPS, "--"
            segmentos7("888", if (kmh != null) String.format(Locale.US, "%3d", kmh.coerceIn(0, 999)) else " --") to "km/h"
        } else when (banda) {
            Banda.FM -> segmentosFrecuencia(banda, posicion.toDouble())!! to "MHz"
            Banda.AM -> segmentosFrecuencia(banda, posicion.toDouble())!! to "kHz"
            Banda.WEB -> segmentos7("888", String.format(Locale.US, "%3d", indiceWeb ?: 0)) to "Nº"
            // Como WEB (el número de la lista), con "EN VIVO" en lugar de la unidad
            Banda.YT -> segmentos7("888", String.format(Locale.US, "%3d", indiceWeb ?: 0)) to
                if (vivoYT == false && emisora != null) "Fuera del aire" else "EN VIVO"
        }
        val (fantasma, valor) = digitos
        val anchoDigitos = if (banda == Banda.WEB && !velocidad) 3.2f else 4.3f
        val alto = maxHeight.value * 0.96f   // un poco de margen: las líneas de texto no miden exacto
        val anchoV = maxWidth.value
        // Con la línea de "qué suena" hay una fila más: el número se achica un poco
        val base = minOf(maxHeight.value / 2.2f, anchoV / (anchoDigitos + 0.9f))
        // Bloque muy chico: solo la frecuencia (o los km/h), lo más grande que entre
        if (alto < 56f || anchoV < 100f) {
            val grande = minOf(alto / ALTO_LINEA_NUMERO, anchoV / anchoDigitos).coerceAtLeast(8f)
            Box {
                Text(fantasma, fontFamily = Segmentos, fontSize = tam(grande), color = Retro.segmentoApagado,
                    lineHeight = tam(grande * ALTO_LINEA_NUMERO), maxLines = 1, softWrap = false)
                Text(
                    valor, fontFamily = Segmentos, fontSize = tam(grande), lineHeight = tam(grande * ALTO_LINEA_NUMERO),
                    color = if (error) Retro.digito.copy(alpha = 0.45f) else Retro.digito, maxLines = 1, softWrap = false,
                )
            }
            return@BoxWithConstraints
        }
        var d = base * escalaNumero   // tamaño del número grande
        var t = base * escalaTexto    // tamaño del texto de alrededor
        // Con la letra al máximo nada se sale: si número + unidad no entran a lo ancho, todo se achica parejo
        val anchoUsado = d * anchoDigitos + 6f + t * 0.22f * 0.62f * minOf(unidad.length, 5)
        if (anchoUsado > anchoV) {
            val f = anchoV / anchoUsado
            d *= f; t *= f
        }
        // Reloj grande (4 veces el de antes) para leerlo de reojo, pero nunca más grande que el número.
        // "88:88" en segmentos mide 3,46 veces el tamaño de letra de ancho.
        val anchoReloj = 3.46f
        fun altoSinReloj() = t * 0.36f + d * 1.1f + t * 0.29f * 2
        val deseado = minOf(t * 0.8f, d * 0.7f, anchoV * 0.9f / anchoReloj)
        // Dos maneras: el reloj en su propia fila arriba a la derecha, o en la fila del nombre
        // (nombre a la izquierda, reloj a la derecha) si el visor es ancho y bajo. Gana la que deja el reloj más grande.
        val enFila = minOf(deseado, (alto - altoSinReloj()) / 1.05f)
        val conNombre = minOf(
            deseado, (anchoV * 0.5f - 8f) / anchoReloj,
            (alto - altoSinReloj() + t * 0.36f) / 1.05f,
        )
        var juntoAlNombre = conNombre > enFila * 1.1f
        var c = if (juntoAlNombre) conNombre else enFila
        if (c < deseado * 0.5f) {
            // No entra ni a la mitad: se achica todo el visor parejo (número incluido) en vez de cortarse
            val f = (alto / (altoSinReloj() + deseado * 0.5f * 1.05f)).coerceIn(0.1f, 1f)
            d *= f; t *= f
            juntoAlNombre = false
            c = deseado * 0.5f * f
        }
        val reloj: @Composable (Modifier) -> Unit = { mod ->
            Text(
                String.format(Locale.US, "%02d:%02d", hora.hour, hora.minute),
                fontFamily = Segmentos, color = Retro.digito.copy(alpha = 0.75f),
                fontSize = tam(c), lineHeight = tam(c * 1.05f), maxLines = 1, softWrap = false,
                modifier = mod,
            )
        }
        val nombreRadio: @Composable (Modifier, TextAlign) -> Unit = { mod, alinear ->
            Text(
                emisora?.nombre ?: stringResource(R.string.app_name),
                color = Retro.digito, fontSize = tam(t * 0.30f), fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = tam(t * 0.36f),
                textAlign = alinear, modifier = mod,
            )
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (juntoAlNombre) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    nombreRadio(Modifier.weight(1f).padding(end = 8.dp), TextAlign.Start)
                    reloj(Modifier)
                }
            } else {
                reloj(Modifier.align(Alignment.End))
            }
            Column(
                Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!juntoAlNombre) nombreRadio(Modifier, TextAlign.Center)
                Row(verticalAlignment = Alignment.Bottom) {
                    Box {
                        Text(fantasma, fontFamily = Segmentos, fontSize = tam(d), color = Retro.segmentoApagado, lineHeight = tam(d * 1.1f))
                        Text(
                            valor, fontFamily = Segmentos, fontSize = tam(d), lineHeight = tam(d * 1.1f),
                            color = if (error) Retro.digito.copy(alpha = 0.45f) else Retro.digito,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        unidad, fontSize = tam(t * 0.22f), modifier = Modifier.padding(bottom = (d * 0.1f).dp),
                        color = when (if (velocidad) null else vivoYT) { null -> Retro.digito; true -> Retro.vivo; false -> Retro.textoSuave },
                        fontWeight = if (vivoYT == true && !velocidad) FontWeight.Bold else FontWeight.Normal, maxLines = 1, softWrap = false,
                    )
                }
                // Lo que suena ahora, si la radio lo manda, va en lugar de "frecuencia · ciudad"
                // (la frecuencia ya está en el número grande): así el número nunca cambia de tamaño
                if (sonando != null) {
                    Text(
                        sonando,
                        color = Retro.digito, fontSize = tam(t * 0.24f), maxLines = 1, softWrap = false,
                        lineHeight = tam(t * 0.29f),
                        modifier = Modifier.fillMaxWidth().basicMarquee(
                            initialDelayMillis = 2_500, repeatDelayMillis = 2_500, velocity = 18.dp,
                        ),
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        emisora?.let {
                            // En un canal de YouTube el "En vivo" ya está al lado del número
                            if (it.banda == Banda.YT) "YouTube"
                            else listOf(it.etiqueta(), it.ciudad).filter { s -> s.isNotBlank() }.joinToString(" · ")
                        } ?: " ",
                        color = Retro.texto, fontSize = tam(t * 0.24f), maxLines = 1, lineHeight = tam(t * 0.29f),
                        modifier = Modifier.fillMaxWidth().basicMarquee(),
                        textAlign = TextAlign.Center,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (senal != null) {
                        RayitasDeSenal(senal, alto = (t * 0.22f).dp)
                        Spacer(Modifier.width((t * 0.12f).dp))
                    }
                    Text(
                        estado,
                        color = when { error -> Retro.acento; enVivo -> Retro.vivo; else -> Retro.textoSuave },
                        fontSize = tam(t * 0.24f), fontWeight = if (error) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = tam(t * 0.29f),
                    )
                }
            }
        }
        // Muchos datos móviles gastados este mes: iconito abajo a la izquierda (no tapa número ni reloj)
        if (gastoMucho) {
            DatosGastados(Modifier.align(Alignment.BottomStart).size((t * 0.26f).coerceIn(12f, 24f).dp))
        }
    }
    }
}

/** Flecha hacia abajo con un rayito, en rojo. Solo aviso: no se toca. */
@Composable
private fun DatosGastados(modifier: Modifier) {
    val rojo = Retro.rojo
    Canvas(modifier.semantics { contentDescription = "Se superó el límite de datos del mes" }) {
        val w = size.width
        val h = size.height
        val trazo = w * 0.13f
        // Flecha (lado izquierdo)
        val cx = w * 0.32f
        drawLine(rojo, Offset(cx, h * 0.08f), Offset(cx, h * 0.80f), strokeWidth = trazo)
        val punta = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx - w * 0.28f, h * 0.55f)
            lineTo(cx + w * 0.28f, h * 0.55f)
            lineTo(cx, h * 0.95f)
            close()
        }
        drawPath(punta, rojo)
        // Rayito (lado derecho)
        val rayo = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.86f, h * 0.05f)
            lineTo(w * 0.62f, h * 0.50f)
            lineTo(w * 0.78f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.92f)
            lineTo(w * 0.98f, h * 0.40f)
            lineTo(w * 0.82f, h * 0.40f)
            close()
        }
        drawPath(rayo, rojo)
    }
}

/** Cuatro rayitas crecientes, como la señal de un celu: se prenden tantas como diga `prendidas`. */
@Composable
private fun RayitasDeSenal(prendidas: Int, alto: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(alto * 0.14f), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            Box(
                Modifier.width(alto * 0.2f).height(alto * i / 4f)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (i <= prendidas) Retro.vivo else Retro.textoSuave.copy(alpha = 0.3f)),
            )
        }
    }
}

/**
 * Las memorias (las favoritas en orden): acostado 6 en fila; parado 3 arriba y 3 abajo. Las demás, deslizando
 * al costado. Los lugares que faltan (hasta 6, o hasta llenar la página) se ven vacíos con el número apagado.
 * Tocar suena esa radio; mantener apretado guarda ahí la que suena ([onGuardar] recibe el índice, 0 = memoria 1).
 */
@Composable
private fun Memorias(
    favoritas: List<Emisora>,
    actual: Emisora?,
    escalaNumero: Float,
    escalaNombre: Float,
    onTocar: (Emisora) -> Unit,
    onTocarVacia: () -> Unit,
    onGuardar: (Int) -> Unit,
    /** Lo toma la primera memoria: a ella salta el control cuando el foco de Compose no encuentra a dónde ir. */
    focoPrimera: FocusRequester = remember { FocusRequester() },
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val espacio = 5.dp
        // Según la forma de la caja: 6 en fila si es bien ancha y baja, 3 arriba y 3 abajo si es más cuadrada
        // (o 3 en fila si no da el alto; 2 o 1 si es muy chica). Con la letra al máximo el número nunca se sale
        // de su celda (ver medidasMemorias).
        val g = medidasMemorias(maxWidth.value, maxHeight.value, escalaNumero, escalaNombre, espacio.value)
        val porFila = g.porFila
        val ancho = g.ancho.dp
        val alto = g.alto.dp
        val hayNombre = g.hayNombre
        val numero = g.numero
        val nombre = g.nombre
        val nombreLista = g.nombreLista
        val porPagina = porFila * g.filas
        // Lugares: todas las memorias más los vacíos, como mínimo 6 y siempre páginas completas
        val lugares = (maxOf(favoritas.size, 6) + porPagina - 1) / porPagina * porPagina
        val paginas = (0 until lugares).chunked(porPagina)
        LazyRow(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(espacio)) {
            items(paginas.size) { p ->
                Column(Modifier.width(maxWidth).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(espacio)) {
                    paginas[p].chunked(porFila).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(espacio)) {
                            // Índice global: página * porPágina + posición, así coincide con la lista guardada
                            fila.forEach { i ->
                                val e = favoritas.getOrNull(i)
                                MemoriaBoton(
                                    if (i == 0) Modifier.focusRequester(focoPrimera) else Modifier,
                                    e, i + 1, e != null && e.id == actual?.id, ancho, alto, numero, nombre, nombreLista, hayNombre,
                                    onTocar = { if (e != null) onTocar(e) else onTocarVacia() },
                                    onMantener = { onGuardar(i) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MemoriaBoton(
    modifier: Modifier,
    /** null = lugar vacío: se ve solo el número de memoria, apagado. */
    e: Emisora?,
    numeroMemoria: Int,
    elegida: Boolean,
    ancho: Dp,
    alto: Dp,
    numero: Float,
    nombre: Float,
    nombreLista: Float,
    hayNombre: Boolean,
    onTocar: () -> Unit,
    onMantener: () -> Unit,
) {
    // Control remoto: mantener apretado OK (más de medio segundo) guarda la memoria, como el dedo
    var okDesde by remember { mutableLongStateOf(0L) }
    var okMantenido by remember { mutableStateOf(false) }
    Column(
        modifier.width(ancho).height(alto)
            .onPreviewKeyEvent { ev ->
                val esOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
                if (!esOk) return@onPreviewKeyEvent false
                when (ev.type) {
                    KeyEventType.KeyDown -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            okDesde = ev.nativeKeyEvent.eventTime
                            okMantenido = false
                            false
                        } else {
                            if (!okMantenido && okMantenidoYa(ev.nativeKeyEvent, okDesde)) {
                                okMantenido = true
                                onMantener()
                            }
                            true
                        }
                    }
                    // Si ya se guardó, soltar OK no tiene que poner la memoria a sonar
                    KeyEventType.KeyUp -> okMantenido.also { okMantenido = false }
                    else -> false
                }
            }
            .clip(RoundedCornerShape(5.dp))
            .background(if (elegida) Retro.memoriaElegida else Retro.memoria)
            .border(1.5.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(5.dp))
            .combinedClickable(enabled = !LocalEditandoDiseno.current, onClick = onTocar, onLongClick = onMantener)
            .semantics {
                contentDescription = if (e == null) "Memoria $numeroMemoria vacía. Mantené presionado para guardar la radio actual"
                else "Memoria $numeroMemoria: ${e.nombre}. Mantené presionado para guardar aquí la radio actual"
            }
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (e == null) {
            Text(numeroMemoria.toString(), fontFamily = Segmentos, fontSize = tam(numero), maxLines = 1, softWrap = false,
                lineHeight = tam(numero * ALTO_LINEA_NUMERO), color = Retro.digito.copy(alpha = 0.22f))
        } else if (esDeLista(e.banda)) {
            Text(e.nombre, color = Retro.digito, fontSize = tam(nombreLista), fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                lineHeight = tam(nombreLista * 1.15f))
        } else {
            // Mismo truco del visor: segmentos apagados atrás, así todos miden igual
            val (fantasma, valor) = segmentosFrecuencia(e.banda, e.frecuencia ?: 0.0) ?: Segmentos7("8888", "")
            Box {
                Text(fantasma, fontFamily = Segmentos, fontSize = tam(numero), color = Retro.segmentoApagado, maxLines = 1,
                    softWrap = false, lineHeight = tam(numero * ALTO_LINEA_NUMERO))
                Text(valor, fontFamily = Segmentos, fontSize = tam(numero), color = Retro.digito, maxLines = 1,
                    softWrap = false, lineHeight = tam(numero * ALTO_LINEA_NUMERO))
            }
            if (hayNombre) {
                Spacer(Modifier.height(2.dp))
                Text(e.nombre, color = Retro.texto, fontSize = tam(nombre),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = tam(nombre * 1.2f))
            }
        }
    }
}
