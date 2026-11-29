package uy.adrian.miradio.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Emisoras", onVolver)

        // País
        Row(
            Modifier.fillMaxWidth().clickable { elegirPais = true }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Public, null, tint = Retro.linea)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("País", color = Retro.textoSuave, fontSize = 13.sp)
                Text(pais.nombre, color = Retro.texto, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Text("Cambiar", color = Retro.linea, fontSize = 16.sp)
        }

        // Todas / Favoritas
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pestania("Todas (${todas.size})", !soloFavoritas) { soloFavoritas = false }
            Pestania("Favoritas (${favoritos.size})", soloFavoritas) { soloFavoritas = true }
        }
        OutlinedTextField(
            value = busqueda,
            onValueChange = { busqueda = it },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("Buscar por nombre, ciudad o frecuencia") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        )

        when {
            cargando && todas.isEmpty() -> Box(Modifier.fillMaxWidth().padding(30.dp), Alignment.Center) {
                CircularProgressIndicator()
            }
            lista.isEmpty() -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    aviso ?: if (soloFavoritas) "Todavía no hay favoritas." else "No encontré radios.",
                    color = Retro.textoSuave, fontSize = 16.sp,
                )
                if (aviso != null) TextButton(onClick = { Repositorio.cargarEmisoras(true) }) { Text("Reintentar") }
            }
            else -> LazyColumn(Modifier.weight(1f)) {
                items(lista, key = { it.id }) { e ->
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

    if (elegirPais) {
        DialogoPais(
            onCerrar = { elegirPais = false },
            onElegir = {
                elegirPais = false
                Repositorio.cambiarPais(it)
            },
        )
    }
}

@Composable
private fun Pestania(texto: String, elegida: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(4.dp))
            .background(if (elegida) Retro.boton else Retro.botonOscuro)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(texto, color = if (elegida) Color.White else Retro.textoSuave, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun FilaEmisora(e: Emisora, sonando: Boolean, favorita: Boolean, onTocar: () -> Unit, onFavorita: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (sonando) Retro.panel else Color.Transparent)
            .clickable(onClick = onTocar)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(86.dp).clip(RoundedCornerShape(4.dp)).background(Retro.visor).padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) { Text(e.etiqueta(), color = if (e.tieneSenal) Retro.digito else Retro.segmentoApagado, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.nombre, color = if (e.tieneSenal) Retro.texto else Retro.textoSuave, fontSize = 18.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detalle = listOf(e.ciudad, if (!e.tieneSenal) "sin señal por internet" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (detalle.isNotBlank()) Text(detalle, color = Retro.textoSuave, fontSize = 14.sp, maxLines = 1)
        }
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onFavorita),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (favorita) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (favorita) "Quitar de favoritas" else "Guardar en favoritas",
                tint = if (favorita) Retro.acento else Retro.textoSuave,
            )
        }
    }
}

@Composable
private fun DialogoPais(onCerrar: () -> Unit, onElegir: (Pais) -> Unit) {
    val paises by Repositorio.paises.collectAsState()
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { Repositorio.cargarPaises() }
    val filtrados = remember(paises, q) {
        val n = Texto.normalizar(q)
        val uy = Pais("UY", "Uruguay", 0)
        (listOf(uy) + paises.filter { it.codigo != "UY" })
            .filter { n.isBlank() || Texto.normalizar(it.nombre).contains(n) }
            .distinctBy { it.codigo }
    }
    AlertDialog(
        onDismissRequest = onCerrar,
        confirmButton = { TextButton(onClick = onCerrar) { Text("Cerrar") } },
        title = { Text("Elegí un país") },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text("Buscar país (en inglés: Spain, Argentina…)") })
                Spacer(Modifier.height(8.dp))
                if (paises.isEmpty()) CircularProgressIndicator(Modifier.padding(16.dp))
                LazyColumn(Modifier.height(360.dp)) {
                    items(filtrados, key = { it.codigo }) { p ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onElegir(p) }.padding(vertical = 12.dp),
                        ) {
                            Text(p.nombre, Modifier.weight(1f), fontSize = 17.sp)
                            if (p.cantidad > 0) Text("${p.cantidad}", color = Retro.textoSuave, fontSize = 14.sp)
                        }
                    }
                }
            }
        },
    )
}
