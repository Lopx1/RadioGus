package uy.adrian.miradio.ui

import uy.adrian.miradio.data.etiqueta
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import uy.adrian.miradio.data.VigiaVivos
import uy.adrian.miradio.data.YouTube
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import uy.adrian.miradio.data.Buscador
import uy.adrian.miradio.data.Categoria
import uy.adrian.miradio.data.EstadoRadio
import uy.adrian.miradio.data.Generos
import uy.adrian.miradio.data.Salud
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

private val ESPANOL = Locale("es", "UY")

/** Cuánto se espera sin teclas antes de buscar. */
private const val BUSQUEDA_ESPERA_MS = 200L
/** Lo mismo con un enlace escrito a mano, antes de pasar a Agregar. */
private const val ENLACE_ESPERA_MS = 1_500L

/** Nombre del país en español ("Spain" → "España"). */
fun nombrePais(p: Pais): String =
    Locale("", p.codigo).getDisplayCountry(ESPANOL).takeIf { it.isNotBlank() && it != p.codigo } ?: p.nombre

private fun tituloBanda(b: Banda) = when (b) {
    Banda.FM -> "FM"
    Banda.AM -> "AM"
    Banda.WEB -> "WEB · solo por internet"
    Banda.YT -> "EN VIVO · canales de YouTube"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PantallaEmisoras(onVolver: () -> Unit, onElegir: (Emisora) -> Unit) {
    val todas by Repositorio.emisoras.collectAsState()
    val favoritos by Repositorio.favoritos.collectAsState()
    val historial by Repositorio.historial.collectAsState()
    val actual by Repositorio.actual.collectAsState()
    val pais by Repositorio.pais.collectAsState()
    val cargando by Repositorio.cargando.collectAsState()
    val aviso by Repositorio.aviso.collectAsState()
    val salud by Salud.estado.collectAsState()
    val extra by Repositorio.extra.collectAsState()
    val cargandoExtra by Repositorio.cargandoExtra.collectAsState()
    val canales by Repositorio.canales.collectAsState()
    val propias by Repositorio.propias.collectAsState()
    val vivos by VigiaVivos.enVivo.collectAsState()

    // null = la grilla de categorías
    var categoria by remember { mutableStateOf<Categoria?>(null) }
    var busqueda by remember { mutableStateOf("") }
    // Lo último entró de golpe (pegado) y no letra por letra
    val pegado = remember { booleanArrayOf(false) }
    val alEscribir: (String) -> Unit = { pegado[0] = it.length - busqueda.length > 3; busqueda = it }
    var elegirPais by remember { mutableStateOf(false) }
    var agregando by remember { mutableStateOf(false) }
    /** Enlace pegado en el buscador: se abre Agregar con ese enlace ya puesto. */
    var enlacePegado by remember { mutableStateOf<String?>(null) }
    // "¿Quitar X?" al mantener apretado un canal o una radio agregada
    var quitar by remember { mutableStateOf<Emisora?>(null) }

    // Todo lo cargado, en el orden del dial (FM, AM, WEB); más favoritas e historial que no estén en la lista
    // Uruguay y Argentina siempre se ven en Emisoras: si el país elegido no las trae, se cargan aparte
    // (solo para esta pantalla y la búsqueda; el dial sigue con el país elegido)
    val faltan = remember(pais.codigo) {
        when (pais.codigo) {
            "UY" -> listOf("AR")
            "AR" -> listOf("UY")
            else -> listOf("UY", "AR")
        }
    }
    // Al abrir la grilla y al tocar Uruguay o Argentina (si antes falló, se reintenta)
    LaunchedEffect(faltan, categoria) { faltan.forEach { Repositorio.cargarExtra(it) } }
    val sumadas = remember(todas, extra, faltan) { todas + faltan.flatMap { extra[it].orEmpty() } }
    val ordenadas = remember(sumadas) {
        (Repositorio.deBanda(Banda.FM, sumadas) + Repositorio.deBanda(Banda.AM, sumadas) + Repositorio.deBanda(Banda.WEB, sumadas))
            .distinctBy { it.id }
    }
    // Los géneros de cada radio se calculan una vez (no una por categoría ni cada vez que cambian favoritas o historial)
    val generos = remember(ordenadas) { ordenadas.map { Generos.de(it) } }
    val porCategoria = remember(ordenadas, generos, favoritos, historial, canales, propias) {
        // Las listas usan el id como clave: nunca repetido (distinctBy), o la lista se cae
        Categoria.entries.associateWith { c ->
            when (c) {
                Categoria.HISTORIAL -> historial
                Categoria.FAVORITAS -> favoritos
                Categoria.EN_VIVO -> canales
                Categoria.AGREGADAS -> propias
                Categoria.URUGUAY -> ordenadas.filter { it.pais == "UY" }
                Categoria.ARGENTINA -> ordenadas.filter { it.pais == "AR" }
                Categoria.TODAS -> ordenadas
                else -> ordenadas.filterIndexed { i, _ -> c in generos[i] }
            }
        }.mapValues { (_, lista) -> lista.distinctBy { it.id } }
    }

    // La búsqueda no corre en cada tecla ni en el hilo de la pantalla: espera 200 ms sin teclas y
    // busca en segundo plano. Mientras tanto se siguen viendo los resultados anteriores.
    val fuenteBusqueda = remember(ordenadas, canales, favoritos, historial) {
        (ordenadas + canales + favoritos + historial).distinctBy { it.id }
    }
    var resultados by remember { mutableStateOf<List<Emisora>>(emptyList()) }
    // La búsqueda a la que corresponden [resultados] (distinta de la escrita mientras se espera)
    var busquedaResuelta by remember { mutableStateOf("") }
    LaunchedEffect(fuenteBusqueda, busqueda) {
        // Un enlace (de YouTube o de una radio) no es un nombre para buscar: va directo a Agregar
        val enlace = YouTube.extraerEnlace(busqueda)
        if (enlace != null) {
            // Escrito a mano, "http://r" ya parece un enlace: se espera a que termine
            if (!pegado[0]) delay(ENLACE_ESPERA_MS)
            enlacePegado = enlace
            busqueda = ""
            agregando = true
            return@LaunchedEffect
        }
        if (busqueda.isBlank()) {
            resultados = emptyList()
            busquedaResuelta = ""
            return@LaunchedEffect
        }
        delay(BUSQUEDA_ESPERA_MS)
        val encontrados = withContext(Dispatchers.Default) { Buscador.buscar(fuenteBusqueda, busqueda) }
        resultados = encontrados
        busquedaResuelta = busqueda
    }
    // Para pintar las filas sin recorrer las listas por cada una
    val idsCanales = remember(canales) { canales.mapTo(HashSet()) { it.id } }
    val idsAgregadas = remember(propias) { propias.mapTo(HashSet()) { it.id } }
    val idsFavoritas = remember(favoritos) { favoritos.mapTo(HashSet()) { it.id } }

    val volver: () -> Unit = {
        when {
            busqueda.isNotEmpty() -> busqueda = ""
            categoria != null -> categoria = null
            else -> onVolver()
        }
    }
    BackHandler(enabled = busqueda.isNotEmpty() || categoria != null) { volver() }

    if (agregando) {
        PantallaAgregar(
            enlaceInicial = enlacePegado,
            onVolver = { agregando = false; enlacePegado = null },
            onAgregado = { e ->
                // Queda a la vista en su categoría
                agregando = false
                enlacePegado = null
                busqueda = ""
                categoria = if (e.banda == Banda.YT) Categoria.EN_VIVO else Categoria.AGREGADAS
            },
        )
        return
    }

    quitar?.let { e ->
        AlertDialog(
            onDismissRequest = { quitar = null },
            title = { Text("¿Quitar ${e.nombre}?", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (Repositorio.esCanalGuardado(e.id)) Repositorio.quitarCanal(e.id) else Repositorio.quitarPropia(e.id)
                        quitar = null
                    },
                    modifier = Modifier.heightIn(min = 56.dp).focoTv(),
                ) { Text("Quitar", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Retro.acento) }
            },
            dismissButton = {
                TextButton(onClick = { quitar = null }, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                    Text("Cancelar", fontSize = 20.sp)
                }
            },
        )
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

    val fila: @Composable (Emisora, Boolean) -> Unit = { e, siempreSalud ->
        val esCanal = e.id in idsCanales
        val agregada = esCanal || e.id in idsAgregadas
        FilaEmisora(
            e = e,
            sonando = e.id == actual?.id,
            favorita = e.id in idsFavoritas,
            // Canales: verde = en vivo ahora (según el vigía), gris = no
            estado = if (e.id in vivos) EstadoRadio(true, System.currentTimeMillis()) else Salud.de(salud, e.id),
            siempreSalud = siempreSalud || esCanal,
            onTocar = { onElegir(e) },
            onFavorita = { Repositorio.alternarFavorita(e) },
            onMantener = if (agregada) ({ quitar = e }) else null,
        )
    }

    // Acostado: lo de arriba va en una sola fila para que la lista tenga lugar
    // (ancho > alto, como la pantalla principal: así también entra en un teléfono acostado de ~360 dp de alto)
    val configuracion = LocalConfiguration.current
    val acostado = configuracion.screenWidthDp > configuracion.screenHeightDp
    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba(if (busqueda.isBlank()) categoria?.titulo ?: "Emisoras" else "Buscar", volver)

        Box(Modifier.fillMaxWidth()) {
            val filaPais: @Composable (Modifier) -> Unit = { mod ->
                Row(
                    mod.heightIn(min = 56.dp).clip(RoundedCornerShape(6.dp)).background(Retro.panel)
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
            if (acostado) {
                // Acostado: todo en una sola fila, así la lista tiene más lugar
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // El nombre de la categoría ya está en la barra de arriba
                    if (categoria != null && busqueda.isBlank()) BotonCategorias { categoria = null }
                    filaPais(Modifier.width(230.dp))
                    CampoRetro(busqueda, alEscribir, "Buscar nombre, ciudad o frecuencia", Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filaPais(Modifier.fillMaxWidth())
                    CampoRetro(busqueda, alEscribir, "Buscar nombre, ciudad o frecuencia", Modifier.fillMaxWidth())
                }
            }
        }

        val cat = categoria
        when {
            cargando && todas.isEmpty() && (busqueda.isNotBlank() || cat == null || cat !in setOf(Categoria.FAVORITAS, Categoria.HISTORIAL, Categoria.EN_VIVO, Categoria.AGREGADAS)) ->
                Box(Modifier.fillMaxWidth().padding(30.dp), Alignment.Center) {
                    CircularProgressIndicator(color = Retro.linea)
                }

            busqueda.isNotBlank() -> {
                if (resultados.isEmpty()) {
                    // Esperando la búsqueda: no avisar "no se encontró" antes de tiempo
                    if (busquedaResuelta == busqueda) Vacio("No se encontraron radios para \"$busqueda\".")
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(resultados, key = { it.id }) { e -> fila(e, false) }
                    }
                }
            }

            cat == null -> {
                if (aviso != null && todas.isEmpty()) Vacio(aviso!!) { Repositorio.cargarEmisoras(true) }
                GrillaCategorias(
                    cantidades = porCategoria.mapValues { it.value.size },
                    onAgregar = { agregando = true },
                    cargandoCat = buildSet {
                        if ("UY" in cargandoExtra && "UY" in faltan) add(Categoria.URUGUAY)
                        if ("AR" in cargandoExtra && "AR" in faltan) add(Categoria.ARGENTINA)
                    },
                    onElegir = { categoria = it },
                    modifier = Modifier.weight(1f),
                )
            }

            else -> {
                if (!acostado) VolverACategorias(cat) { categoria = null }
                val lista = porCategoria[cat].orEmpty()
                when {
                    cat == Categoria.FAVORITAS && lista.isNotEmpty() ->
                        ListaFavoritas(lista, actual?.id, salud, onElegir, Modifier.weight(1f))
                    lista.isEmpty() -> Vacio(
                        when (cat) {
                            Categoria.FAVORITAS -> "No hay favoritas. Tocá la estrella de una radio para agregarla."
                            Categoria.HISTORIAL -> "El historial está vacío."
                            Categoria.EN_VIVO -> "No hay canales de YouTube. Tocá Agregar en Categorías."
                            Categoria.AGREGADAS -> "No hay radios agregadas. Tocá Agregar en Categorías."
                            Categoria.URUGUAY, Categoria.ARGENTINA ->
                                if (cargandoExtra.isNotEmpty()) "Cargando radios de ${cat.titulo}…"
                                else "No se pudo descargar la lista de radios de ${cat.titulo}. Revisá la conexión a internet."
                            else -> aviso ?: "No hay radios de ${cat.titulo} en la lista."
                        },
                        reintentar = {
                            Repositorio.cargarEmisoras(true)
                            faltan.forEach { Repositorio.cargarExtra(it) }
                        }.takeIf {
                            when (cat) {
                                Categoria.FAVORITAS, Categoria.HISTORIAL, Categoria.EN_VIVO, Categoria.AGREGADAS -> false
                                Categoria.URUGUAY, Categoria.ARGENTINA -> cargandoExtra.isEmpty()
                                else -> aviso != null
                            }
                        },
                    )
                    cat == Categoria.HISTORIAL -> LazyColumn(Modifier.weight(1f)) {
                        items(lista, key = { it.id }) { e -> fila(e, false) }
                    }
                    cat == Categoria.EN_VIVO || cat == Categoria.AGREGADAS -> Column(Modifier.weight(1f)) {
                        Text(
                            "Mantené presionado para quitar.",
                            color = Retro.textoSuave, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                        )
                        LazyColumn(Modifier.weight(1f)) {
                            items(lista, key = { it.id }) { e -> fila(e, cat == Categoria.EN_VIVO) }
                        }
                    }
                    else -> LazyColumn(Modifier.weight(1f)) {
                        Banda.entries.forEach { banda ->
                            val filas = lista.filter { it.banda == banda }
                            if (filas.isEmpty()) return@forEach
                            stickyHeader(key = "titulo-$banda") {
                                Text(
                                    tituloBanda(banda), color = Retro.linea, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.fillMaxWidth().background(Retro.fondo).padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(filas, key = { it.id }) { e -> fila(e, false) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Vacio(texto: String, reintentar: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(texto, color = Retro.textoSuave, fontSize = 16.sp)
        if (reintentar != null) {
            Spacer(Modifier.size(12.dp))
            OpcionRetro("Reintentar", conLuz = false, onClick = reintentar)
        }
    }
}

/** Botones grandes de categoría: acostado entran todos en dos filas. */
@Composable
private fun GrillaCategorias(
    cantidades: Map<Categoria, Int>,
    cargandoCat: Set<Categoria>,
    onElegir: (Categoria) -> Unit,
    onAgregar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columnas = (maxWidth / 125.dp).toInt().coerceIn(2, 6)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // "Agregar" va justo después de "Agregadas" (null = el botón Agregar)
            val botones: List<Categoria?> = Categoria.entries.flatMap { if (it == Categoria.AGREGADAS) listOf(it, null) else listOf(it) }
            botones.chunked(columnas).forEach { filaCats ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    filaCats.forEach { c ->
                        if (c == null) {
                            Column(
                                Modifier.weight(1f).heightIn(min = 72.dp).clip(RoundedCornerShape(6.dp))
                                    .background(Retro.botonOscuro)
                                    .border(1.5.dp, Retro.linea, RoundedCornerShape(6.dp))
                                    .clickable(onClick = onAgregar)
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text("Agregar", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("canal o radio", color = Retro.textoSuave, fontSize = 14.sp, maxLines = 1)
                            }
                            return@forEach
                        }
                        val n = cantidades[c] ?: 0
                        Column(
                            Modifier.weight(1f).heightIn(min = 72.dp).clip(RoundedCornerShape(6.dp))
                                .background(Retro.botonOscuro)
                                .border(1.5.dp, if (c == Categoria.FAVORITAS) Retro.acento else Retro.boton, RoundedCornerShape(6.dp))
                                .clickable { onElegir(c) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(c.titulo, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val cosa = if (c == Categoria.EN_VIVO) (if (n == 1) "canal" else "canales") else (if (n == 1) "radio" else "radios")
                            Text(if (c in cargandoCat && n == 0) "Cargando…" else "$n $cosa", color = Retro.textoSuave, fontSize = 14.sp, maxLines = 1)
                        }
                    }
                    // Completa la última fila para que los botones no se estiren
                    repeat(columnas - filaCats.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Fila para volver a la grilla, bien grande. */
@Composable
private fun VolverACategorias(cat: Categoria, onVolver: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BotonCategorias(onVolver)
        Text(cat.titulo, color = Retro.linea, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** Botón grande "← Categorías" para volver a la grilla. */
@Composable
private fun BotonCategorias(onVolver: () -> Unit) {
    Row(
        Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(5.dp)).background(Retro.botonOscuro)
            .clickable(onClick = onVolver).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Retro.texto)
        Spacer(Modifier.width(8.dp))
        Text("Categorías", color = Color.White, fontSize = 17.sp, maxLines = 1, softWrap = false)
    }
}

/** Favoritas con su número de memoria. Mantener apretada una y arrastrarla cambia el orden (y las memorias). */
@Composable
private fun ListaFavoritas(
    favoritos: List<Emisora>,
    actualId: String?,
    salud: Map<String, EstadoRadio>,
    onElegir: (Emisora) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Copia que se reordena mientras se arrastra; al soltar se guarda en el Repositorio
    var orden by remember(favoritos) { mutableStateOf(favoritos) }
    val estadoLista = rememberLazyListState()
    val arrastre = rememberEstadoArrastre(
        estadoLista,
        onMover = { a, b -> orden = orden.toMutableList().apply { add(b, removeAt(a)) } },
        onSoltar = { desde, hasta -> Repositorio.mover(desde, hasta) },
    )
    Column(modifier) {
        // Una sola línea chica, para no comerle lugar a la lista
        Text(
            "Mantené presionada una radio y arrastrala para reordenar. El número indica su memoria.",
            color = Retro.textoSuave, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
        )
        LazyColumn(Modifier.weight(1f).arrastrable(arrastre), state = estadoLista) {
            itemsIndexed(orden, key = { _, e -> e.id }) { i, e ->
                val levantada = arrastre.indiceArrastrado == i
                val mod = if (levantada) {
                    Modifier.zIndex(1f).graphicsLayer {
                        translationY = arrastre.desplazamiento
                        scaleX = 1.03f
                        scaleY = 1.03f
                        shadowElevation = 16f
                    }
                } else Modifier.animateItem()
                Box(mod) {
                    FilaEmisora(
                        e = e,
                        sonando = e.id == actualId,
                        favorita = true,
                        estado = Salud.de(salud, e.id),
                        siempreSalud = true,
                        numero = i + 1,
                        levantada = levantada,
                        onTocar = { onElegir(e) },
                        onFavorita = { Repositorio.alternarFavorita(e) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilaEmisora(
    e: Emisora,
    sonando: Boolean,
    favorita: Boolean,
    estado: EstadoRadio?,
    siempreSalud: Boolean,
    onTocar: () -> Unit,
    onFavorita: () -> Unit,
    numero: Int? = null,
    levantada: Boolean = false,
    /** Mantener apretado (canales y radios agregadas: "¿Quitar?"). */
    onMantener: (() -> Unit)? = null,
) {
    val caida = estado?.anda == false
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
            .background(
                when {
                    levantada -> Retro.boton
                    sonando -> Retro.panel
                    else -> Retro.fondo
                },
            )
            .then(if (levantada) Modifier.border(2.dp, Retro.acento) else Modifier)
            .okMantenido(alSoltar = true, onMantener)
            .combinedClickable(onClick = onTocar, onLongClick = onMantener)
            .padding(start = if (numero != null) 6.dp else 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (numero != null) {
            Text("$numero", color = Retro.acento, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(34.dp), maxLines = 1)
        }
        // La frecuencia en segmentos, como en el visor
        Box(
            Modifier.width(122.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(5.dp)).background(Retro.visor)
                .border(1.5.dp, if (sonando) Retro.linea else Color.Transparent, RoundedCornerShape(5.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val color = if (e.tieneSenal) Retro.digito else Retro.sinSenal
            if (esDeLista(e.banda)) {
                Text(e.banda.etiqueta, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    // Entra "108.9 FM" y "1600 AM" sin partir la unidad
                    Text(e.frecuenciaTexto(), fontFamily = Segmentos, color = color, fontSize = 20.sp,
                        maxLines = 1, softWrap = false)
                    Spacer(Modifier.width(3.dp))
                    Text(e.banda.name, color = color, fontSize = 11.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(bottom = 2.dp))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Puntito: verde si anda, gris si está caída (fuera de favoritas, solo las caídas)
                if (estado != null && (siempreSalud || caida)) {
                    Box(
                        Modifier.size(12.dp).clip(CircleShape)
                            .background(if (estado.anda) Retro.vivo else Retro.sinSenal),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    e.nombre,
                    color = if (e.tieneSenal && !caida) Retro.texto else Retro.textoSuave,
                    fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val detalle = listOf(
                e.ciudad,
                if (!e.tieneSenal) "no transmite por internet" else "",
                if (caida && e.tieneSenal) (if (e.banda == Banda.YT) "fuera del aire" else "sin señal ahora") else "",
            ).filter { it.isNotBlank() }.joinToString(" · ")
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
    val fallaron by Repositorio.fallaronPaises.collectAsState()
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
        if (fallaron) {
            Vacio("No se pudo descargar la lista de países. Revisá la conexión a internet.", reintentar = Repositorio::cargarPaises)
        } else if (paises.isEmpty()) {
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
