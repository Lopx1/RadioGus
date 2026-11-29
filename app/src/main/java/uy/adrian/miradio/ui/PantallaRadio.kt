package uy.adrian.miradio.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Red
import uy.adrian.miradio.data.Repositorio
import java.util.Locale
import kotlin.math.abs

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
    val todas by Repositorio.emisoras.collectAsState()
    val banda by Repositorio.banda.collectAsState()
    val actual by Repositorio.actual.collectAsState()
    val stream by Repositorio.streamActual.collectAsState()
    val favoritos by Repositorio.favoritos.collectAsState()
    val pais by Repositorio.pais.collectAsState()
    val aviso by Repositorio.aviso.collectAsState()
    val cargandoLista by Repositorio.cargando.collectAsState()

    val deLaBanda = remember(todas, banda) { Repositorio.deBanda(banda, todas) }

    // Posición de la aguja: sigue a la radio actual, salvo mientras se arrastra
    var arrastrando by remember { mutableStateOf<Float?>(null) }
    val posicionActual = actual?.takeIf { it.banda == banda }?.let { posicionEnDial(it, deLaBanda) }
        ?: rangoDial(banda, deLaBanda.size).start
    val aguja = arrastrando ?: posicionActual

    // Lo que muestra el visor mientras se arrastra: la radio que se está "agarrando"
    val bajoAguja: Emisora? = arrastrando?.let { v ->
        masCercana(v, deLaBanda)?.takeIf {
            val tolerancia = when (banda) { Banda.FM -> 0.15f; Banda.AM -> 15f; Banda.WEB -> 0.5f }
            abs(posicionEnDial(it, deLaBanda) - v) <= tolerancia
        }
    }

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        // Barra de arriba, como "FM Radio-7"
        Row(
            Modifier.fillMaxWidth().background(Retro.barra).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Radio, null, tint = Retro.linea, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Mi Radio", color = Retro.texto, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(pais.nombre, color = Retro.textoSuave, fontSize = 13.sp)
            }
            val esFav = favoritos.any { it.id == actual?.id }
            IconoGrande(if (esFav) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (esFav) "Quitar de favoritas" else "Guardar en favoritas",
                tint = if (esFav) Retro.acento else Retro.texto) {
                actual?.let { Repositorio.alternarFavorita(it) }
            }
            IconoGrande(Icons.Filled.PowerSettingsNew, "Apagar") { player?.stop() }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Retro.linea))

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            SelectorBanda(banda, todas) { b ->
                Repositorio.cambiarBanda(b)
            }
            Spacer(Modifier.height(10.dp))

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
            )

            Spacer(Modifier.height(6.dp))
            Dial(
                banda = banda,
                emisoras = deLaBanda,
                valor = aguja,
                onMover = { arrastrando = it },
                onSoltar = { v ->
                    arrastrando = null
                    masCercana(v, deLaBanda)?.let { Reproductor.tocar(context, player, it) }
                },
            )
            if (deLaBanda.isEmpty()) {
                Text(
                    if (cargandoLista) "Buscando radios…" else "No hay radios en esta banda",
                    color = Retro.textoSuave, fontSize = 15.sp,
                )
            }

            Spacer(Modifier.height(10.dp))
            // Fila de botones como en la captura: ⏮ ‹ – ⏯ + › ⏭
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonBloque(Modifier.weight(1f), Icons.Filled.SkipPrevious, descripcion = "Favorita anterior") {
                    Reproductor.saltarFavorita(context, player, -1)
                }
                BotonBloque(Modifier.weight(1f), Icons.AutoMirrored.Filled.KeyboardArrowLeft, descripcion = "Radio anterior") {
                    Reproductor.saltar(context, player, -1)
                }
                BotonBloque(Modifier.weight(1f), Icons.Filled.Remove, descripcion = "Bajar volumen") {
                    Reproductor.volumen(context, false)
                }
                BotonBloque(
                    Modifier.weight(1.4f),
                    if (audio.quiereSonar) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    descripcion = if (audio.quiereSonar) "Pausa" else "Escuchar",
                ) { Reproductor.playPausa(context, player) }
                BotonBloque(Modifier.weight(1f), Icons.Filled.Add, descripcion = "Subir volumen") {
                    Reproductor.volumen(context, true)
                }
                BotonBloque(Modifier.weight(1f), Icons.AutoMirrored.Filled.KeyboardArrowRight, descripcion = "Radio siguiente") {
                    Reproductor.saltar(context, player, 1)
                }
                BotonBloque(Modifier.weight(1f), Icons.Filled.SkipNext, descripcion = "Favorita siguiente") {
                    Reproductor.saltarFavorita(context, player, 1)
                }
            }

            Spacer(Modifier.height(14.dp))
            Memorias(favoritos.take(6), actual) { Reproductor.tocar(context, player, it) }

            aviso?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = Retro.acento, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(12.dp))
        }

        // Abajo: las tres secciones
        Row(
            Modifier.fillMaxWidth().background(Retro.barra).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BotonAbajo(Modifier.weight(1f), Icons.AutoMirrored.Filled.List, "Emisoras", onEmisoras)
            BotonAbajo(Modifier.weight(1f), Icons.Filled.Equalizer, "Ecualizador", onEcualizador)
            BotonAbajo(Modifier.weight(1f), Icons.Filled.Settings, "Ajustes", onAjustes)
        }
    }
}

@Composable
private fun IconoGrande(
    icono: androidx.compose.ui.graphics.vector.ImageVector,
    descripcion: String,
    tint: Color = Retro.texto,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icono, descripcion, tint = tint, modifier = Modifier.size(30.dp)) }
}

@Composable
private fun SelectorBanda(banda: Banda, todas: List<Emisora>, onCambio: (Banda) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Banda.entries.forEach { b ->
            val cuantas = todas.count { it.banda == b }
            val elegida = b == banda
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (elegida) Retro.boton else Retro.botonOscuro)
                    .border(1.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(4.dp))
                    .clickable { onCambio(b) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    if (b == Banda.WEB) "ONLINE" else b.name,
                    color = when {
                        elegida -> Color.White
                        cuantas == 0 -> Retro.segmentoApagado
                        else -> Retro.textoSuave
                    },
                    fontSize = 17.sp, fontWeight = FontWeight.Bold,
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
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Retro.visor).padding(vertical = 14.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            emisora?.nombre ?: "—",
            color = Retro.digito, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))

        // Números de 7 segmentos con los segmentos "apagados" atrás, como un display de verdad
        val (fantasma, valor, unidad) = when (banda) {
            Banda.FM -> Triple("888.8", String.format(Locale.US, "%5.1f", posicion), "MHz")
            Banda.AM -> Triple("8888", String.format(Locale.US, "%4d", posicion.toInt()), "kHz")
            Banda.WEB -> Triple("888", String.format(Locale.US, "%3d", indiceWeb ?: 0), "Nº")
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Box {
                Text(fantasma, fontFamily = Segmentos, fontSize = 72.sp, color = Retro.segmentoApagado)
                Text(valor.replace(' ', '!'), fontFamily = Segmentos, fontSize = 72.sp, color = Retro.digito)
            }
            Spacer(Modifier.width(6.dp))
            Text(unidad, color = Retro.digito, fontSize = 18.sp, modifier = Modifier.padding(bottom = 8.dp))
        }

        Spacer(Modifier.height(8.dp))
        Text(
            sonando?.takeIf { it.isNotBlank() }?.let { "♪ $it" } ?: emisora?.let { listOf(it.etiqueta(), it.ciudad).filter { s -> s.isNotBlank() }.joinToString(" · ") } ?: " ",
            color = Retro.texto, fontSize = 16.sp, maxLines = 1,
            modifier = Modifier.fillMaxWidth().basicMarquee(),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(estado, color = if (enVivo) Retro.vivo else Retro.textoSuave, fontSize = 14.sp)
    }
}

@Composable
private fun Memorias(favoritas: List<Emisora>, actual: Emisora?, onTocar: (Emisora) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text("MEMORIAS", color = Retro.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        if (favoritas.isEmpty()) {
            Text(
                "Tocá la ★ de arriba para guardar la radio que está sonando.",
                color = Retro.textoSuave, fontSize = 14.sp,
            )
            return
        }
        for (fila in favoritas.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                fila.forEach { e ->
                    val elegida = e.id == actual?.id
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (elegida) Retro.boton else Retro.botonOscuro)
                            .border(1.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(4.dp))
                            .clickable { onTocar(e) }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(e.etiqueta(), color = Retro.digito, fontSize = 13.sp)
                        Text(e.nombre, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun BotonAbajo(
    modifier: Modifier,
    icono: androidx.compose.ui.graphics.vector.ImageVector,
    texto: String,
    onClick: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(6.dp)).background(Retro.panel).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icono, null, tint = Retro.texto, modifier = Modifier.size(26.dp))
        Text(texto, color = Retro.texto, fontSize = 14.sp)
    }
}
