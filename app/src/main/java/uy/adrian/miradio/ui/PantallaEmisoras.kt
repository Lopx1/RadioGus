package uy.adrian.miradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Pais
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.Texto
import java.util.Locale

private val ESPANOL = Locale("es", "UY")

/** Nombre del país en español ("Spain" → "España"). */
fun nombrePais(p: Pais): String =
    Locale("", p.codigo).getDisplayCountry(ESPANOL).takeIf { it.isNotBlank() && it != p.codigo } ?: p.nombre

private fun tituloBanda(b: Banda) = when (b) {
    Banda.FM -> "FM"
    Banda.AM -> "AM"
    Banda.WEB -> "WEB · solo por internet"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PantallaEmisoras(onVolver: () -> Unit, onElegir: (Emisora) -> Unit) {
    val todas by Repositorio.emisoras.collectAsState()
    val favoritos by Repositorio.favoritos.collectAsState()
    val actual by Repositorio.actual.collectAsState()
    val pais by Repositorio.pais.collectAsState()
    val cargando by Repositorio.cargando.collectAsState()
    val aviso by Repositorio.aviso.collectAsState()

    var soloFavoritas by remember { mutableStateOf(false) }
    var busqueda by remember { mutableStateOf("") }
    var elegirPais by remember { mutableStateOf(false) }

    val lista = remember(todas, favoritos, soloFavoritas, busqueda) {
        val base = if (soloFavoritas) favoritos else
            Repositorio.deBanda(Banda.FM, todas) + Repositorio.deBanda(Banda.AM, todas) + Repositorio.deBanda(Banda.WEB, todas)
        val q = Texto.normalizar(busqueda)
        (if (q.isBlank()) base else base.filter {
            Texto.normalizar("${it.nombre} ${it.ciudad} ${it.frecuenciaTexto()}").contains(q)
        }).distinctBy { it.id }
    }
    val grupos = remember(lista, soloFavoritas) {
        if (soloFavoritas) listOf<Pair<Banda?, List<Emisora>>>(null to lista)
        else Banda.entries.map { b -> b to lista.filter { it.banda == b } }.filter { it.second.isNotEmpty() }
    }

    if (elegirPais) {
        ElegirPais(
            onCerrar = { elegirPais = false },
            onElegir = {
                elegirPais = false
                Repositorio.cambiarPais(it.copy(nombre = nombrePais(it)))
            },
        )
        return
    }

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Emisoras", onVolver)

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val ancho = maxWidth > 600.dp
            val filaPais: @Composable (Modifier) -> Unit = { mod ->
                Row(
                    mod.heightIn(min = 52.dp).clip(RoundedCornerShape(6.dp)).background(Retro.panel)
                        .clickable { elegirPais = true }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Public, null, tint = Retro.linea)
                    Spacer(Modifier.width(10.dp))
                    Text(pais.nombre, color = Retro.texto, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(10.dp))
                    Text("Cambiar", color = Retro.linea, fontSize = 15.sp)
                }
            }
            val pestanias: @Composable (Modifier) -> Unit = { mod ->
                Row(mod, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpcionRetro("Todas (${todas.size})", Modifier.weight(1f), elegida = !soloFavoritas, conLuz = false) { soloFavoritas = false }
                    OpcionRetro("Favoritas (${favoritos.size})", Modifier.weight(1f), elegida = soloFavoritas, conLuz = false) { soloFavoritas = true }
                }
            }
            if (ancho) {
                // Acostado: todo en una sola fila, así la lista tiene más lugar
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    filaPais(Modifier.width(210.dp))
                    pestanias(Modifier.width(330.dp))
                    CampoRetro(busqueda, { busqueda = it }, "Buscar nombre, ciudad o frecuencia", Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filaPais(Modifier.fillMaxWidth())
                    pestanias(Modifier.fillMaxWidth())
                    CampoRetro(busqueda, { busqueda = it }, "Buscar nombre, ciudad o frecuencia", Modifier.fillMaxWidth())
                }
            }
        }

        when {
            cargando && todas.isEmpty() -> Box(Modifier.fillMaxWidth().padding(30.dp), Alignment.Center) {
                CircularProgressIndicator(color = Retro.linea)
            }
            lista.isEmpty() -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    aviso ?: when {
                        soloFavoritas && busqueda.isBlank() -> "Todavía no hay favoritas. Tocá la ★ de una radio para guardarla."
                        else -> "No encontré radios con \"$busqueda\"."
                    },
                    color = Retro.textoSuave, fontSize = 16.sp,
                )
                if (aviso != null) {
                    Spacer(Modifier.size(12.dp))
                    OpcionRetro("Reintentar", conLuz = false) { Repositorio.cargarEmisoras(true) }
                }
            }
            else -> LazyColumn(Modifier.weight(1f)) {
                grupos.forEach { (banda, filas) ->
                    if (banda != null) {
                        stickyHeader(key = "titulo-$banda") {
                            Text(
                                tituloBanda(banda), color = Retro.linea, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth().background(Retro.fondo).padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    items(filas, key = { it.id }) { e ->
                        FilaEmisora(
                            e = e,
                            sonando = e.id == actual?.id,
                            favorita = favoritos.any { it.id == e.id },
                            onTocar = { onElegir(e) },
                            onFavorita = { Repositorio.alternarFavorita(e) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaEmisora(e: Emisora, sonando: Boolean, favorita: Boolean, onTocar: () -> Unit, onFavorita: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (sonando) Retro.panel else Color.Transparent)
            .clickable(onClick = onTocar)
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // La frecuencia en segmentos, como en el visor
        Box(
            Modifier.width(104.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(5.dp)).background(Retro.visor)
                .border(1.5.dp, if (sonando) Retro.linea else Color.Transparent, RoundedCornerShape(5.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val color = if (e.tieneSenal) Retro.digito else Retro.sinSenal
            if (e.banda == Banda.WEB) {
                Text("WEB", color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(e.frecuenciaTexto(), fontFamily = Segmentos, color = color, fontSize = 22.sp, maxLines = 1)
                    Spacer(Modifier.width(3.dp))
                    Text(e.banda.name, color = color, fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(e.nombre, color = if (e.tieneSenal) Retro.texto else Retro.textoSuave, fontSize = 18.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detalle = listOf(e.ciudad, if (!e.tieneSenal) "no transmite por internet" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (detalle.isNotBlank()) Text(detalle, color = Retro.textoSuave, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)).clickable(onClick = onFavorita),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (favorita) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (favorita) "Quitar de favoritas" else "Guardar en favoritas",
                tint = if (favorita) Retro.acento else Retro.textoSuave,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Lista de países a pantalla completa, con los nombres en español. */
@Composable
private fun ElegirPais(onCerrar: () -> Unit, onElegir: (Pais) -> Unit) {
    val paises by Repositorio.paises.collectAsState()
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { Repositorio.cargarPaises() }
    BackHandler(onBack = onCerrar)
    val filtrados = remember(paises, q) {
        val n = Texto.normalizar(q)
        val uy = Pais("UY", "Uruguay", 0)
        (listOf(uy) + paises.filter { it.codigo != "UY" }.sortedBy { Texto.normalizar(nombrePais(it)) })
            .distinctBy { it.codigo }
            .filter { n.isBlank() || Texto.normalizar(nombrePais(it)).contains(n) || Texto.normalizar(it.nombre).contains(n) }
    }
    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Elegí un país", onCerrar)
        CampoRetro(q, { q = it }, "Buscar país (España, Argentina…)", Modifier.fillMaxWidth().padding(12.dp))
        if (paises.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(color = Retro.linea) }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(filtrados, key = { it.codigo }) { p ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onElegir(p) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(nombrePais(p), Modifier.weight(1f), color = Retro.texto, fontSize = 18.sp)
                    if (p.cantidad > 0) Text("${p.cantidad} radios", color = Retro.textoSuave, fontSize = 14.sp)
                }
            }
        }
    }
}
