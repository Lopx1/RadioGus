package uy.adrian.miradio.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Red
import uy.adrian.miradio.data.Repositorio
import java.util.Locale
import kotlin.math.abs

data class EstadoAudio(
    val quiereSonar: Boolean = false,
    val cargando: Boolean = false,
    val sonando: String? = null,
    /** Se agotaron los reintentos: la radio no conecta. */
    val error: Boolean = false,
)

/** Pasa un tamaño "en dp" a sp sin que lo agrande la letra grande del sistema (si no, se desborda). */
@Composable
private fun tam(dp: Float): TextUnit = (dp / LocalDensity.current.fontScale).sp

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
    val stream by Repositorio.streamActual.collectAsState()
    val favoritos by Repositorio.favoritos.collectAsState()
    val aviso by Repositorio.aviso.collectAsState()
    val cargandoLista by Repositorio.cargando.collectAsState()
    val diseno by DisenoStore.estado
    // Acostado o parado: cada posición guarda sus propios lugares y tamaños
    val config = LocalConfiguration.current
    val acostado = config.screenWidthDp > config.screenHeightDp
    var editando by DisenoStore.editando
    var confirmarReinicio by remember { mutableStateOf(false) }
    // Atrás sale del modo acomodar en vez de cerrar la app
    BackHandler(enabled = editando) {
        editando = false
        DisenoStore.guardar(prefs)
    }

    val deLaBanda = remember(todas, banda) { Repositorio.deBanda(banda, todas) }

    // Posición de la aguja: sigue a la radio actual, salvo mientras se arrastra
    var arrastrando by remember { mutableStateOf<Float?>(null) }
    val posicionActual = actual?.takeIf { it.banda == banda }?.let { posicionEnDial(it, deLaBanda) }
        ?: rangoDial(banda, deLaBanda.size).start
    val aguja = arrastrando ?: posicionActual
    val bajoAguja: Emisora? = arrastrando?.let { v ->
        masCercana(v, deLaBanda)?.takeIf {
            val tolerancia = when (banda) { Banda.FM -> 0.15f; Banda.AM -> 15f; Banda.WEB -> 0.5f }
            abs(posicionEnDial(it, deLaBanda) - v) <= tolerancia
        }
    }

    val estado = when {
        arrastrando != null -> if (bajoAguja != null) "Soltá para escuchar" else "Sintonizando…"
        actual == null -> aviso ?: "Mové el dial o elegí una radio"
        actual?.tieneSenal == false -> "Esta radio no transmite por internet"
        audio.error -> "No conecta · tocá ▶ para reintentar"
        audio.cargando && audio.quiereSonar -> "Conectando…"
        audio.quiereSonar -> buildString {
            append("● EN VIVO")
            stream?.bitrate?.takeIf { it > 0 }?.let { append(" · $it kbps") }
            Red.tipo(context).takeIf { it.isNotBlank() }?.let { append(" · $it") }
        }
        else -> aviso ?: "En pausa"
    }

    @Composable
    fun contenido(b: Bloque) {
        when (b) {
            Bloque.VISOR -> Visor(
                emisora = if (arrastrando != null) bajoAguja else actual,
                banda = banda,
                posicion = aguja,
                indiceWeb = if (banda == Banda.WEB) aguja.toInt() + 1 else null,
                sonando = if (arrastrando == null) audio.sonando else null,
                estado = estado,
                enVivo = arrastrando == null && audio.quiereSonar && !audio.cargando && !audio.error,
                error = arrastrando == null && audio.error,
                escalaNumero = diseno.letra(Letra.VISOR_NUMERO, acostado),
                escalaTexto = diseno.letra(Letra.VISOR_TEXTO, acostado),
            )
            Bloque.DIAL -> BoxWithConstraints(
                Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Retro.visor)
                    .semantics { contentDescription = "Dial. Arrastrá para cambiar de radio" },
                contentAlignment = Alignment.Center,
            ) {
                val soltar: (Float) -> Unit = { v ->
                    arrastrando = null
                    masCercana(v, deLaBanda)?.let { Reproductor.tocar(context, player, it) }
                }
                when {
                    deLaBanda.isEmpty() -> Text(
                        if (cargandoLista) "Buscando radios…" else "No hay radios en esta banda",
                        color = Retro.textoSuave, fontSize = 15.sp,
                    )
                    diseno.dial == TipoDial.RUEDA ->
                        Rueda(banda, deLaBanda, aguja, { arrastrando = it }, soltar, Modifier.size(min(maxWidth, maxHeight)),
                            diseno.letra(Letra.DIAL_NUMEROS, acostado))
                    else -> Dial(banda, deLaBanda, aguja, { arrastrando = it }, soltar, Modifier.fillMaxSize(),
                        diseno.letra(Letra.DIAL_NUMEROS, acostado))
                }
            }
            Bloque.BOTONES -> Botones(player, audio.quiereSonar, audio.error, diseno.letra(Letra.BOTONES_ICONOS, acostado))
            Bloque.MEMORIAS -> Memorias(
                favoritos, actual, diseno.letra(Letra.MEMORIAS_NUMERO, acostado), diseno.letra(Letra.MEMORIAS_NOMBRE, acostado),
            ) { Reproductor.tocar(context, player, it) }
        }
    }

    Box(Modifier.fillMaxSize().background(Retro.fondo)) {
        val horizontal = acostado
        val cajas = if (horizontal) diseno.horizontal else diseno.vertical
        val cambiarCaja: (Bloque, Caja) -> Unit = { b, c ->
            val nuevas = cajas + (b to c)
            DisenoStore.mostrar(if (horizontal) diseno.copy(horizontal = nuevas) else diseno.copy(vertical = nuevas))
        }
        val guardar = { DisenoStore.guardar(prefs) }
        val cambiarLetra: (Letra, Float) -> Unit = { l, v ->
            DisenoStore.guardar(prefs, diseno.conLetra(l, v.coerceIn(0.5f, 2.5f), horizontal))
        }
        val restablecer = {
            DisenoStore.guardar(prefs, diseno.reiniciado(horizontal))
        }

        val esFav = favoritos.any { it.id == actual?.id }
        val acciones = if (editando) {
            // Acomodando: solo terminar o volver a como venía
            listOf(
                Accion(Icons.Filled.Check, "Listo", color = Retro.acento) {
                    editando = false
                    guardar()
                },
                Accion(Icons.Filled.Refresh, "Reiniciar") { confirmarReinicio = true },
            )
        } else {
            listOf(
                Accion(Icons.AutoMirrored.Filled.List, "Emisoras", onClick = onEmisoras),
                Accion(null, "Banda", texto = if (banda == Banda.WEB) "WEB" else banda.name) {
                    // Pasa a la siguiente banda que tenga radios
                    val orden = Banda.entries
                    val siguiente = (1..orden.size).map { orden[(orden.indexOf(banda) + it) % orden.size] }
                        .firstOrNull { b -> todas.any { it.banda == b } } ?: banda
                    Repositorio.cambiarBanda(siguiente)
                },
                Accion(if (esFav) Icons.Filled.Star else Icons.Filled.StarBorder, "Favorita",
                    color = if (esFav) Retro.acento else Retro.texto) { actual?.let { Repositorio.alternarFavorita(it) } },
                Accion(Icons.Filled.Equalizer, "Ecualizar", onClick = onEcualizador),
                Accion(Icons.Filled.Settings, "Ajustes", punto = hayVersionNueva, onClick = onAjustes),
                Accion(Icons.Filled.PowerSettingsNew, "Apagar") { player?.stop() },
            )
        }

        if (confirmarReinicio) {
            AlertDialog(
                onDismissRequest = { confirmarReinicio = false },
                title = { Text("¿Volver a como venía?") },
                text = { Text("Se pierde lo que moviste y agrandaste en esta posición del teléfono.") },
                confirmButton = {
                    TextButton(onClick = { confirmarReinicio = false; restablecer() }) { Text("Sí, volver") }
                },
                dismissButton = { TextButton(onClick = { confirmarReinicio = false }) { Text("Cancelar") } },
            )
        }

        if (horizontal) {
            Row(Modifier.fillMaxSize()) {
                AreaBloques(Modifier.weight(1f).fillMaxHeight(), cajas, editando, cambiarCaja, guardar, diseno, horizontal, cambiarLetra) { contenido(it) }
                Riel(acciones, vertical = true, Modifier.width(76.dp).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                AreaBloques(Modifier.weight(1f).fillMaxWidth(), cajas, editando, cambiarCaja, guardar, diseno, horizontal, cambiarLetra) { contenido(it) }
                Riel(acciones, vertical = false, Modifier.fillMaxWidth().height(64.dp))
            }
        }
    }
}

private class Accion(
    val icono: ImageVector?,
    val nombre: String,
    val texto: String? = null,
    val color: Color = Retro.texto,
    val punto: Boolean = false,
    val onClick: () -> Unit,
)

/** Columna (acostado) o fila (parado) con todos los botones de la app. */
@Composable
private fun Riel(acciones: List<Accion>, vertical: Boolean, modifier: Modifier) {
    val item: @Composable (Accion, Modifier) -> Unit = { a, mod ->
        Column(
            mod.clip(RoundedCornerShape(8.dp)).clickable(onClick = a.onClick).padding(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (a.icono != null) {
                Box {
                    Icon(a.icono, a.nombre, tint = a.color, modifier = Modifier.size(28.dp))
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
                ) { Text(a.texto ?: "", color = Color.White, fontSize = tam(14f), fontWeight = FontWeight.Bold) }
            }
            Text(a.nombre, color = Retro.texto, fontSize = tam(12f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (vertical) {
        Column(modifier.background(Retro.barra).padding(vertical = 4.dp)) {
            acciones.forEach { item(it, Modifier.fillMaxWidth().weight(1f)) }
        }
    } else {
        Row(modifier.background(Retro.barra).padding(horizontal = 4.dp)) {
            acciones.forEach { item(it, Modifier.fillMaxHeight().weight(1f)) }
        }
    }
}

/** Área donde van los bloques, cada uno en su caja. En modo edición se mueven y estiran. */
@Composable
private fun AreaBloques(
    modifier: Modifier,
    cajas: Map<Bloque, Caja>,
    editando: Boolean,
    onCambio: (Bloque, Caja) -> Unit,
    onFin: () -> Unit,
    diseno: Diseno,
    horizontal: Boolean,
    onLetra: (Letra, Float) -> Unit,
    contenido: @Composable (Bloque) -> Unit,
) {
    BoxWithConstraints(modifier.padding(8.dp)) {
        val anchoTotal = maxWidth
        val altoTotal = maxHeight
        val hueco = 6.dp
        Bloque.entries.forEach { b ->
            val c = cajas[b] ?: return@forEach
            Box(
                Modifier
                    .offset(x = anchoTotal * c.x, y = altoTotal * c.y)
                    .size(
                        width = (anchoTotal * c.w - hueco).coerceAtLeast(20.dp),
                        height = (altoTotal * c.h - hueco).coerceAtLeast(20.dp),
                    ),
            ) {
                contenido(b)
                if (editando) MarcoEdicion(b, c, anchoTotal, altoTotal, { onCambio(b, it) }, onFin, diseno, horizontal, onLetra)
            }
        }
    }
}

private enum class Esquina(val alineacion: Alignment) {
    ARRIBA_IZQ(Alignment.TopStart),
    ARRIBA_DER(Alignment.TopEnd),
    ABAJO_IZQ(Alignment.BottomStart),
    ABAJO_DER(Alignment.BottomEnd),
}

private const val MIN_W = 0.14f
private const val MIN_H = 0.10f

private fun estirar(c: Caja, e: Esquina, dx: Float, dy: Float): Caja {
    var x = c.x; var y = c.y; var w = c.w; var h = c.h
    val izquierda = e == Esquina.ARRIBA_IZQ || e == Esquina.ABAJO_IZQ
    val arriba = e == Esquina.ARRIBA_IZQ || e == Esquina.ARRIBA_DER
    if (izquierda) {
        val nx = (c.x + dx).coerceIn(0f, c.x + c.w - MIN_W)
        w = c.x + c.w - nx; x = nx
    } else {
        w = (c.w + dx).coerceIn(MIN_W, 1f - c.x)
    }
    if (arriba) {
        val ny = (c.y + dy).coerceIn(0f, c.y + c.h - MIN_H)
        h = c.y + c.h - ny; y = ny
    } else {
        h = (c.h + dy).coerceIn(MIN_H, 1f - c.y)
    }
    return Caja(x, y, w, h)
}

/** Borde naranja: arrastrar el medio mueve el bloque; los círculos de las esquinas lo estiran. */
@Composable
private fun BoxScope.MarcoEdicion(
    bloque: Bloque,
    caja: Caja,
    anchoTotal: Dp,
    altoTotal: Dp,
    onCambio: (Caja) -> Unit,
    onFin: () -> Unit,
    diseno: Diseno,
    horizontal: Boolean,
    onLetra: (Letra, Float) -> Unit,
) {
    val densidad = LocalDensity.current
    val anchoPx = with(densidad) { anchoTotal.toPx() }
    val altoPx = with(densidad) { altoTotal.toPx() }
    val cajaActual by rememberUpdatedState(caja)
    val cambiar by rememberUpdatedState(onCambio)
    val fin by rememberUpdatedState(onFin)

    Box(
        Modifier.matchParentSize()
            .border(2.dp, Retro.acento, RoundedCornerShape(6.dp))
            .background(Retro.acento.copy(alpha = 0.10f))
            .pointerInput(bloque, anchoPx, altoPx) {
                var c = cajaActual
                detectDragGestures(onDragStart = { c = cajaActual }, onDragEnd = { fin() }, onDragCancel = { fin() }) { cambio, d ->
                    cambio.consume()
                    c = c.copy(
                        x = (c.x + d.x / anchoPx).coerceIn(0f, 1f - c.w),
                        y = (c.y + d.y / altoPx).coerceIn(0f, 1f - c.h),
                    )
                    cambiar(c)
                }
            },
    ) {
        // En el medio: nombre del bloque y − + para el tamaño de lo de adentro
        Row(
            Modifier.align(Alignment.Center).clip(RoundedCornerShape(10.dp)).background(Color(0xF0141414))
                .border(1.dp, Retro.acento, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(bloque.titulo, color = Retro.acento, fontSize = tam(13f), fontWeight = FontWeight.Bold)
            Letra.entries.filter { it.bloque == bloque }.forEach { l ->
                val v = diseno.letra(l, horizontal)
                Text(l.titulo, color = Retro.texto, fontSize = tam(12f))
                BotonMini("−") { onLetra(l, v - 0.1f) }
                BotonMini("+") { onLetra(l, v + 0.1f) }
            }
        }
        Esquina.entries.forEach { e ->
            Box(
                Modifier.align(e.alineacion).size(48.dp)
                    .pointerInput(bloque, e, anchoPx, altoPx) {
                        var c = cajaActual
                        detectDragGestures(onDragStart = { c = cajaActual }, onDragEnd = { fin() }, onDragCancel = { fin() }) { cambio, d ->
                            cambio.consume()
                            c = estirar(c, e, d.x / anchoPx, d.y / altoPx)
                            cambiar(c)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(Retro.acento).border(2.dp, Color.Black, CircleShape))
            }
        }
    }
}

@Composable
private fun BotonMini(texto: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Retro.boton), contentAlignment = Alignment.Center) {
            Text(texto, color = Color.White, fontSize = tam(20f), fontWeight = FontWeight.Bold)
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
    sonando: String?,
    estado: String,
    enVivo: Boolean,
    error: Boolean,
    escalaNumero: Float,
    escalaTexto: Float,
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Retro.visor).padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Todo se calcula según el lugar que tenga el visor
        val (fantasma, valor, unidad) = when (banda) {
            Banda.FM -> Triple("888.8", String.format(Locale.US, "%5.1f", posicion), "MHz")
            Banda.AM -> Triple("8888", String.format(Locale.US, "%4d", posicion.toInt()), "kHz")
            Banda.WEB -> Triple("888", String.format(Locale.US, "%3d", indiceWeb ?: 0), "Nº")
        }
        val anchoDigitos = if (banda == Banda.WEB) 3.2f else 4.3f
        val base = minOf(maxHeight.value / 2.2f, maxWidth.value / (anchoDigitos + 0.9f))
        val d = base * escalaNumero   // tamaño del número grande
        val t = base * escalaTexto    // tamaño del texto de alrededor
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                emisora?.nombre ?: "Mi Radio",
                color = Retro.digito, fontSize = tam(t * 0.30f), fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = tam(t * 0.36f),
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Box {
                    Text(fantasma, fontFamily = Segmentos, fontSize = tam(d), color = Retro.segmentoApagado, lineHeight = tam(d * 1.1f))
                    Text(
                        valor.replace(' ', '!'), fontFamily = Segmentos, fontSize = tam(d), lineHeight = tam(d * 1.1f),
                        color = if (error) Retro.digito.copy(alpha = 0.45f) else Retro.digito,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(unidad, color = Retro.digito, fontSize = tam(t * 0.22f), modifier = Modifier.padding(bottom = (d * 0.1f).dp))
            }
            Text(
                sonando?.takeIf { it.isNotBlank() }?.let { "♪ $it" }
                    ?: emisora?.let { listOf(it.etiqueta(), it.ciudad).filter { s -> s.isNotBlank() }.joinToString(" · ") }
                    ?: " ",
                color = Retro.texto, fontSize = tam(t * 0.24f), maxLines = 1, lineHeight = tam(t * 0.29f),
                modifier = Modifier.fillMaxWidth().basicMarquee(),
                textAlign = TextAlign.Center,
            )
            Text(
                estado,
                color = when { error -> Retro.acento; enVivo -> Retro.vivo; else -> Retro.textoSuave },
                fontSize = tam(t * 0.24f), fontWeight = if (error) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = tam(t * 0.29f),
            )
        }
    }
}

@Composable
private fun Botones(player: Player?, quiereSonar: Boolean, error: Boolean, escala: Float) {
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 5 botones: entran grandes aunque el bloque sea angosto
        val icono = (minOf(maxHeight.value * 0.5f, maxWidth.value / 5.6f * 0.55f) * escala).dp
        val boton: @Composable (Modifier, ImageVector, String, Boolean, () -> Unit) -> Unit = { mod, ic, desc, favorita, accion ->
            Box(
                mod.fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Retro.boton).clickable(onClick = accion),
                contentAlignment = Alignment.Center,
            ) {
                Icon(ic, desc, tint = Color.White, modifier = Modifier.size(icono))
                // Los de las puntas saltan entre favoritas: llevan una estrellita para no confundirlos con ‹ ›
                if (favorita) {
                    Icon(
                        Icons.Filled.Star, null, tint = Retro.acento,
                        modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(icono * 0.42f),
                    )
                }
            }
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            boton(Modifier.weight(1f), Icons.Filled.SkipPrevious, "Favorita anterior", true) { Reproductor.saltarFavorita(context, player, -1) }
            boton(Modifier.weight(1f), Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Radio anterior", false) { Reproductor.saltar(context, player, -1) }
            boton(
                Modifier.weight(1.4f),
                when { error -> Icons.Filled.Refresh; quiereSonar -> Icons.Filled.Pause; else -> Icons.Filled.PlayArrow },
                when { error -> "Reintentar"; quiereSonar -> "Pausa"; else -> "Escuchar" }, false,
            ) { Reproductor.playPausa(context, player) }
            boton(Modifier.weight(1f), Icons.AutoMirrored.Filled.KeyboardArrowRight, "Radio siguiente", false) { Reproductor.saltar(context, player, 1) }
            boton(Modifier.weight(1f), Icons.Filled.SkipNext, "Favorita siguiente", true) { Reproductor.saltarFavorita(context, player, 1) }
        }
    }
}

/** Las favoritas: acostado 6 en fila; parado 3 arriba y 3 abajo. Las demás, deslizando al costado. */
@Composable
private fun Memorias(
    favoritas: List<Emisora>,
    actual: Emisora?,
    escalaNumero: Float,
    escalaNombre: Float,
    onTocar: (Emisora) -> Unit,
) {
    if (favoritas.isEmpty()) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(Retro.panel).padding(8.dp), contentAlignment = Alignment.Center) {
            Text("Tocá ★ Favorita para guardar la radio que suena.", color = Retro.textoSuave, fontSize = tam(14f), textAlign = TextAlign.Center)
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val espacio = 5.dp
        // Parado: 3 arriba y 3 abajo, bien anchas. Acostado: 6 en una fila. Las demás, deslizando al costado.
        val parado = maxWidth < 500.dp
        val porFila = if (parado) 3 else 6
        val filas = if (parado && maxHeight >= 110.dp) 2 else 1
        val ancho = (maxWidth - espacio * (porFila - 1)) / porFila
        val alto = (maxHeight - espacio * (filas - 1)) / filas
        val hayNombre = alto.value > 56f
        // Lo importante es el número; el nombre va chiquito abajo
        val numero = minOf(ancho.value / 4.0f, alto.value * (if (hayNombre) 0.55f else 0.7f)) * escalaNumero
        val nombre = minOf(ancho.value / 9f, alto.value * 0.12f) * escalaNombre
        val paginas = favoritas.chunked(porFila * filas)
        LazyRow(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(espacio)) {
            items(paginas.size) { p ->
                Column(Modifier.width(maxWidth).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(espacio)) {
                    paginas[p].chunked(porFila).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(espacio)) {
                            fila.forEach { e ->
                                MemoriaBoton(e, e.id == actual?.id, ancho, alto, numero, nombre, hayNombre) { onTocar(e) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoriaBoton(
    e: Emisora,
    elegida: Boolean,
    ancho: Dp,
    alto: Dp,
    numero: Float,
    nombre: Float,
    hayNombre: Boolean,
    onTocar: () -> Unit,
) {
    Column(
        Modifier.width(ancho).height(alto)
            .clip(RoundedCornerShape(5.dp))
            .background(if (elegida) Retro.boton else Retro.botonOscuro)
            .border(1.5.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(5.dp))
            .clickable(onClick = onTocar)
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (e.banda == Banda.WEB) {
            Text(e.nombre, color = Retro.digito, fontSize = tam(nombre * 1.4f), fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                lineHeight = tam(nombre * 1.6f))
        } else {
            // Mismo truco del visor: segmentos apagados atrás, así todos miden igual
            val (fantasma, valor) = if (e.banda == Banda.FM) {
                "888.8" to String.format(Locale.US, "%5.1f", e.frecuencia ?: 0.0)
            } else {
                "8888" to String.format(Locale.US, "%4d", (e.frecuencia ?: 0.0).toInt())
            }
            Box {
                Text(fantasma, fontFamily = Segmentos, fontSize = tam(numero), color = Retro.segmentoApagado, maxLines = 1)
                Text(valor.replace(' ', '!'), fontFamily = Segmentos, fontSize = tam(numero), color = Retro.digito, maxLines = 1)
            }
            if (hayNombre) {
                Spacer(Modifier.height(2.dp))
                Text(e.nombre, color = Retro.texto, fontSize = tam(nombre),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = tam(nombre * 1.2f))
            }
        }
    }
}
