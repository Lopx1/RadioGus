package uy.adrian.miradio.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import kotlin.math.roundToInt

data class EstadoAudio(
    val quiereSonar: Boolean = false,
    val cargando: Boolean = false,
    val sonando: String? = null,
)

@Composable
fun PantallaRadio(
    player: Player?,
    audio: EstadoAudio,
    onEmisoras: () -> Unit,
    onEcualizador: () -> Unit,
    onAjustes: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val todas by Repositorio.emisoras.collectAsState()
    val banda by Repositorio.banda.collectAsState()
    val actual by Repositorio.actual.collectAsState()
    val stream by Repositorio.streamActual.collectAsState()
    val favoritos by Repositorio.favoritos.collectAsState()
    val pais by Repositorio.pais.collectAsState()
    val aviso by Repositorio.aviso.collectAsState()
    val cargandoLista by Repositorio.cargando.collectAsState()
    val diseno by DisenoStore.estado
    var editando by remember { mutableStateOf(false) }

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

    fun cambiar(d: Diseno) = DisenoStore.guardar(prefs, d)

    // ---------- Bloques de la pantalla ----------
    val bloqueVisor: @Composable (Modifier) -> Unit = { mod ->
        Editable(editando, "Visor", diseno.visor, { cambiar(diseno.copy(visor = it)) }, mod) {
            Visor(
                emisora = if (arrastrando != null) bajoAguja else actual,
                banda = banda,
                posicion = aguja,
                indiceWeb = if (banda == Banda.WEB) aguja.toInt() + 1 else null,
                sonando = if (arrastrando == null) audio.sonando else null,
                estado = when {
                    arrastrando != null -> if (bajoAguja != null) "Soltá para escuchar" else "Sintonizando…"
                    actual == null -> "Mové el dial o elegí una radio"
                    actual?.tieneSenal == false -> "Esta radio no transmite por internet"
                    audio.cargando && audio.quiereSonar -> "Conectando…"
                    audio.quiereSonar -> buildString {
                        append("● EN VIVO")
                        stream?.bitrate?.takeIf { it > 0 }?.let { append(" · $it kbps") }
                        Red.tipo(context).takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    }
                    else -> "En pausa"
                },
                enVivo = arrastrando == null && audio.quiereSonar && !audio.cargando,
                escala = diseno.visor,
            )
        }
    }

    val bloqueDial: @Composable (Modifier) -> Unit = { mod ->
        Editable(editando, "Dial", diseno.dialTam, { cambiar(diseno.copy(dialTam = it)) }, mod) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SelectorBanda(banda, todas) { Repositorio.cambiarBanda(it) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val soltar: (Float) -> Unit = { v ->
                    arrastrando = null
                    masCercana(v, deLaBanda)?.let { Reproductor.tocar(context, player, it) }
                }
                when {
                    deLaBanda.isEmpty() -> Text(
                        if (cargandoLista) "Buscando radios…" else "No hay radios en esta banda",
                        color = Retro.textoSuave, fontSize = 15.sp,
                    )
                    diseno.dial == TipoDial.RUEDA -> {
                        val lado: Dp = min(maxWidth, maxHeight) * (diseno.dialTam.coerceAtMost(1f))
                        Rueda(banda, deLaBanda, aguja, { arrastrando = it }, soltar, Modifier.size(lado))
                    }
                    else -> Dial(
                        banda, deLaBanda, aguja, { arrastrando = it }, soltar,
                        Modifier.height(min(maxHeight, (120 * diseno.dialTam).dp)),
                    )
                }
            }
        }
    }

    val bloqueBotones: @Composable (Modifier) -> Unit = { mod ->
        Editable(editando, "Botones", diseno.botones, { cambiar(diseno.copy(botones = it)) }, mod) {
            val e = diseno.botones
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonBloque(Modifier.weight(1f), Icons.Filled.SkipPrevious, descripcion = "Favorita anterior", escala = e) {
                    Reproductor.saltarFavorita(context, player, -1)
                }
                BotonBloque(Modifier.weight(1f), Icons.AutoMirrored.Filled.KeyboardArrowLeft, descripcion = "Radio anterior", escala = e) {
                    Reproductor.saltar(context, player, -1)
                }
                BotonBloque(Modifier.weight(1f), Icons.Filled.Remove, descripcion = "Bajar volumen", escala = e) {
                    Reproductor.volumen(context, false)
                }
                BotonBloque(
                    Modifier.weight(1.4f),
                    if (audio.quiereSonar) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    descripcion = if (audio.quiereSonar) "Pausa" else "Escuchar",
                    escala = e,
                ) { Reproductor.playPausa(context, player) }
                BotonBloque(Modifier.weight(1f), Icons.Filled.Add, descripcion = "Subir volumen", escala = e) {
                    Reproductor.volumen(context, true)
                }
                BotonBloque(Modifier.weight(1f), Icons.AutoMirrored.Filled.KeyboardArrowRight, descripcion = "Radio siguiente", escala = e) {
                    Reproductor.saltar(context, player, 1)
                }
                BotonBloque(Modifier.weight(1f), Icons.Filled.SkipNext, descripcion = "Favorita siguiente", escala = e) {
                    Reproductor.saltarFavorita(context, player, 1)
                }
            }
        }
    }

    val bloqueMemorias: @Composable (Modifier) -> Unit = { mod ->
        Editable(editando, "Memorias", diseno.memorias, { cambiar(diseno.copy(memorias = it)) }, mod) {
            Memorias(favoritos, actual, diseno.memorias) { Reproductor.tocar(context, player, it) }
        }
    }

    // ---------- Armado ----------
    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        Row(
            Modifier.fillMaxWidth().background(Retro.barra).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Radio, null, tint = Retro.linea, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Mi Radio", color = Retro.texto, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(pais.nombre, color = Retro.textoSuave, fontSize = 12.sp)
            }
            IconoGrande(
                if (editando) Icons.Filled.Check else Icons.Filled.Edit,
                if (editando) "Terminar de editar" else "Editar tamaños",
                tint = if (editando) Retro.acento else Retro.texto,
            ) { editando = !editando }
            val esFav = favoritos.any { it.id == actual?.id }
            IconoGrande(
                if (esFav) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (esFav) "Quitar de favoritas" else "Guardar en favoritas",
                tint = if (esFav) Retro.acento else Retro.texto,
            ) { actual?.let { Repositorio.alternarFavorita(it) } }
            IconoGrande(Icons.Filled.PowerSettingsNew, "Apagar") { player?.stop() }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Retro.linea))

        if (editando) {
            Text(
                "Modo edición: usá − y + en cada bloque. Tocá ✓ arriba para terminar.",
                color = Retro.acento, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().background(Retro.panel).padding(8.dp),
            )
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            val horizontal = maxWidth > maxHeight
            if (horizontal) {
                // Acostado: visor y dial a la izquierda, botones y memorias a la derecha
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bloqueVisor(Modifier.fillMaxWidth())
                        bloqueDial(Modifier.fillMaxWidth().weight(1f))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        bloqueBotones(Modifier.fillMaxWidth())
                        bloqueMemorias(Modifier.fillMaxWidth())
                        Spacer(Modifier.weight(1f))
                        Aviso(aviso)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    bloqueVisor(Modifier.fillMaxWidth())
                    bloqueDial(Modifier.fillMaxWidth().weight(1f))
                    bloqueBotones(Modifier.fillMaxWidth())
                    bloqueMemorias(Modifier.fillMaxWidth())
                    Aviso(aviso)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Retro.barra).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BotonAbajo(Modifier.weight(1f), Icons.AutoMirrored.Filled.List, "Emisoras", onEmisoras)
            BotonAbajo(Modifier.weight(1f), Icons.Filled.Equalizer, "Ecualizador", onEcualizador)
            BotonAbajo(Modifier.weight(1f), Icons.Filled.Settings, "Ajustes", onAjustes)
        }
    }
}

@Composable
private fun Aviso(aviso: String?) {
    if (aviso != null) {
        Text(aviso, color = Retro.acento, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** En modo edición muestra el nombre del bloque con − y + para achicarlo o agrandarlo. */
@Composable
private fun Editable(
    editando: Boolean,
    nombre: String,
    escala: Float,
    onEscala: (Float) -> Unit,
    modifier: Modifier,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.then(
            if (editando) Modifier.border(1.dp, Retro.acento, RoundedCornerShape(6.dp)).padding(4.dp) else Modifier,
        ),
    ) {
        if (editando) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(nombre, color = Retro.acento, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                BotonChico("−") { onEscala(DisenoStore.limitar(escala - 0.1f)) }
                Text("${(escala * 100).roundToInt()}%", color = Retro.texto, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp))
                BotonChico("+") { onEscala(DisenoStore.limitar(escala + 0.1f)) }
            }
            Spacer(Modifier.height(4.dp))
        }
        contenido()
    }
}

@Composable
private fun BotonChico(texto: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp, 32.dp).clip(RoundedCornerShape(4.dp)).background(Retro.boton).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(texto, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun IconoGrande(icono: ImageVector, descripcion: String, tint: Color = Retro.texto, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icono, descripcion, tint = tint, modifier = Modifier.size(28.dp)) }
}

@Composable
private fun SelectorBanda(banda: Banda, todas: List<Emisora>, onCambio: (Banda) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Banda.entries.forEach { b ->
            val cuantas = todas.count { it.banda == b }
            val elegida = b == banda
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (elegida) Retro.boton else Retro.botonOscuro)
                    .border(1.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(4.dp))
                    .clickable { onCambio(b) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(
                    if (b == Banda.WEB) "ONLINE" else b.name,
                    color = when {
                        elegida -> Color.White
                        cuantas == 0 -> Retro.segmentoApagado
                        else -> Retro.textoSuave
                    },
                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                )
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
    sonando: String?,
    estado: String,
    enVivo: Boolean,
    escala: Float,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Retro.visor)
            .padding(vertical = (10 * escala).dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            emisora?.nombre ?: "—",
            color = Retro.digito, fontSize = (24 * escala).sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Números de 7 segmentos con los segmentos "apagados" atrás, como un display de verdad
        val (fantasma, valor, unidad) = when (banda) {
            Banda.FM -> Triple("888.8", String.format(Locale.US, "%5.1f", posicion), "MHz")
            Banda.AM -> Triple("8888", String.format(Locale.US, "%4d", posicion.toInt()), "kHz")
            Banda.WEB -> Triple("888", String.format(Locale.US, "%3d", indiceWeb ?: 0), "Nº")
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Box {
                Text(fantasma, fontFamily = Segmentos, fontSize = (64 * escala).sp, color = Retro.segmentoApagado)
                Text(valor.replace(' ', '!'), fontFamily = Segmentos, fontSize = (64 * escala).sp, color = Retro.digito)
            }
            Spacer(Modifier.width(6.dp))
            Text(unidad, color = Retro.digito, fontSize = (16 * escala).sp, modifier = Modifier.padding(bottom = (8 * escala).dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            sonando?.takeIf { it.isNotBlank() }?.let { "♪ $it" }
                ?: emisora?.let { listOf(it.etiqueta(), it.ciudad).filter { s -> s.isNotBlank() }.joinToString(" · ") }
                ?: " ",
            color = Retro.texto, fontSize = (15 * escala).sp, maxLines = 1,
            modifier = Modifier.fillMaxWidth().basicMarquee(),
            textAlign = TextAlign.Center,
        )
        Text(estado, color = if (enVivo) Retro.vivo else Retro.textoSuave, fontSize = (13 * escala).sp)
    }
}

/** Las favoritas: 6 por fila; si hay más, se corre hacia el costado. El número va grande. */
@Composable
private fun Memorias(favoritas: List<Emisora>, actual: Emisora?, escala: Float, onTocar: (Emisora) -> Unit) {
    if (favoritas.isEmpty()) {
        Text(
            "Tocá la ★ de arriba para guardar la radio que está sonando.",
            color = Retro.textoSuave, fontSize = 14.sp,
        )
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val espacio = 5.dp
        val ancho = (maxWidth - espacio * 5) / 6
        // Que el número entre siempre en el ancho del botón
        val tamNumero = (ancho.value / 3.1f * escala).coerceAtMost(ancho.value / 2.9f).sp
        LazyRow(horizontalArrangement = Arrangement.spacedBy(espacio)) {
            items(favoritas, key = { it.id }) { e ->
                val elegida = e.id == actual?.id
                Column(
                    Modifier
                        .width(ancho)
                        .height((64 * escala).dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (elegida) Retro.boton else Retro.botonOscuro)
                        .border(1.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(4.dp))
                        .clickable { onTocar(e) }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (e.banda == Banda.WEB) {
                        Text(e.nombre, color = Retro.digito, fontSize = (13 * escala).sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, lineHeight = (14 * escala).sp)
                    } else {
                        Text(e.frecuenciaTexto(), fontFamily = Segmentos, color = Retro.digito, fontSize = tamNumero, maxLines = 1)
                        Text(e.nombre, color = Retro.textoSuave, fontSize = (10 * escala).sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun BotonAbajo(modifier: Modifier, icono: ImageVector, texto: String, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(Retro.panel).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icono, null, tint = Retro.texto, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(texto, color = Retro.texto, fontSize = 14.sp)
    }
}
