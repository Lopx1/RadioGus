package uy.adrian.miradio.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import uy.adrian.miradio.data.CanalYT
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.ResultadoAgregar
import uy.adrian.miradio.data.VigiaVivos
import uy.adrian.miradio.data.YouTube

/** Lo que comparten la pantalla Agregar y el "Compartir" desde YouTube u otra app. */
object Agregar {
    /** Texto que llegó por Compartir (lo pone MainActivity); lo atiende [DialogoCompartido]. */
    val compartido = MutableStateFlow<String?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun yaGuardado(r: ResultadoAgregar): Boolean = when (r) {
        is ResultadoAgregar.Canal -> Repositorio.esCanalGuardado(r.e.id)
        is ResultadoAgregar.Radio -> Repositorio.propias.value.any { it.id == r.e.id }
        is ResultadoAgregar.Error -> false
    }

    /** Guarda lo encontrado y avisa "Agregado". Un canal nuevo se revisa enseguida (si está en vivo). */
    fun guardar(context: Context, r: ResultadoAgregar): Emisora? {
        val e = emisoraDe(r) ?: return null
        if (r is ResultadoAgregar.Canal) Repositorio.agregarCanal(e) else Repositorio.agregarPropia(e)
        Toast.makeText(context.applicationContext, "Agregado", Toast.LENGTH_SHORT).show()
        if (r is ResultadoAgregar.Canal) scope.launch { runCatching { VigiaVivos.revisar() } }
        return e
    }

    private const val ERROR_VERIFICAR = "No se pudo verificar el enlace. Revisá la conexión a internet."

    /** Texto del cartel cuando la búsqueda de canales falla (sin red): distinto de "no hay resultados". */
    const val ERROR_BUSCAR = "No se pudo buscar. Revisá la conexión a internet."

    /** Mira un enlace (pegado o compartido); si la consulta falla, devuelve un error para mostrar. */
    suspend fun analizar(context: Context, texto: String): ResultadoAgregar =
        runCatching { Repositorio.agregarPorEnlace(context, texto) }
            .getOrElse {
                if (it is CancellationException) throw it // se cerró o llegó otro enlace: este ya no importa
                ResultadoAgregar.Error(ERROR_VERIFICAR)
            }

    fun emisoraDe(r: ResultadoAgregar): Emisora? = when (r) {
        is ResultadoAgregar.Canal -> r.e
        is ResultadoAgregar.Radio -> r.e
        is ResultadoAgregar.Error -> null
    }

    fun yaLoTenes(context: Context) {
        Toast.makeText(context.applicationContext, "Ya está agregado", Toast.LENGTH_SHORT).show()
    }

    /** "https://www.youtube.com/@canal/live" → "youtube.com/@canal/live", cortado si es muy largo. */
    fun acortar(enlace: String): String {
        val sin = enlace.substringAfter("://").removePrefix("www.").removePrefix("m.")
        return if (sin.length > 34) sin.take(33) + "…" else sin
    }
}

/** Círculo con la inicial del canal (no hay librería de imágenes en el proyecto). */
@Composable
fun Inicial(nombre: String, tam: Int = 44) {
    Box(
        Modifier.size(tam.dp).clip(CircleShape).background(Retro.boton),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            nombre.trim().firstOrNull()?.uppercase() ?: "?",
            color = Color.White, fontSize = (tam * 0.45f).sp, fontWeight = FontWeight.Bold,
        )
    }
}

/** "¿Agregar el canal X?" / "¿Agregar la radio X?" con [Agregar] [Cancelar]. */
@Composable
fun DialogoConfirmarAgregar(r: ResultadoAgregar, onAgregar: () -> Unit, onCancelar: () -> Unit) {
    val (e, titulo) = when (r) {
        is ResultadoAgregar.Canal -> r.e to "¿Agregar el canal ${r.e.nombre}?"
        is ResultadoAgregar.Radio -> r.e to "¿Agregar la radio ${r.e.nombre}?"
        is ResultadoAgregar.Error -> return
    }
    // Aviso suave: si el vivo del canal no trae imagen. Nunca frena el agregado.
    var aviso by remember(e.id) { mutableStateOf<String?>(null) }
    if (r is ResultadoAgregar.Canal) {
        LaunchedEffect(e.id) {
            val canalId = YouTube.canalId(e) ?: return@LaunchedEffect
            aviso = runCatching { withContext(Dispatchers.IO) { YouTube.probarVideo(canalId) } }.getOrNull()
        }
    }
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo, fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Inicial(e.nombre, 48)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (r is ResultadoAgregar.Canal) "Se agrega a la banda EN VIVO y a la categoría En vivo."
                        else "Se agrega a la banda WEB y a la categoría Agregadas.",
                        color = Retro.textoSuave, fontSize = 16.sp,
                    )
                }
                aviso?.let {
                    Spacer(Modifier.height(10.dp))
                    Text("Aviso: $it", color = Retro.textoSuave, fontSize = 15.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAgregar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Agregar", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Retro.acento)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancelar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Cancelar", fontSize = 20.sp)
            }
        },
    )
}

@Composable
private fun DialogoBuscando(onCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Buscando…", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Retro.linea)
            }
        },
        confirmButton = {
            TextButton(onClick = onCancelar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) { Text("Cancelar", fontSize = 20.sp) }
        },
    )
}

@Composable
private fun DialogoError(mensaje: String, onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("No se pudo agregar", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = { Text(mensaje, fontSize = 17.sp) },
        confirmButton = {
            TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) { Text("Cerrar", fontSize = 20.sp) }
        },
    )
}

/** "¿Revisar este enlace?": lo compartido se muestra primero; recién al confirmar se consulta en internet. */
@Composable
private fun DialogoRevisarEnlace(enlace: String, onRevisar: () -> Unit, onCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("¿Revisar este enlace?", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(Agregar.acortar(enlace), color = Retro.texto, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.size(8.dp))
                Text("Se consulta en internet para ver si se puede agregar.", color = Retro.textoSuave, fontSize = 16.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = onRevisar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Revisar enlace", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Retro.acento)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancelar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) {
                Text("Cancelar", fontSize = 20.sp)
            }
        },
    )
}

/**
 * Texto que llegó por Compartir (por ejemplo desde YouTube): muestra el enlace y pregunta si revisarlo;
 * al confirmar lo busca, pregunta "¿Agregar el canal X?" y al confirmar lo guarda y llama a [onAgregado]
 * (la app abre la banda que corresponde).
 */
@Composable
fun DialogoCompartido(onAgregado: (Emisora) -> Unit) {
    val context = LocalContext.current
    val texto by Agregar.compartido.collectAsState()
    var buscando by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf<ResultadoAgregar?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Enlace que espera el "Revisar enlace" del usuario (null = nada pendiente)
    var porRevisar by remember { mutableStateOf<String?>(null) }
    // Enlace que se está consultando; al cambiar o borrarse, la consulta en curso se cancela sola
    var aRevisar by remember { mutableStateOf<String?>(null) }

    suspend fun revisar(t: String) {
        buscando = true
        val r = Agregar.analizar(context, t)
        buscando = false
        when {
            r is ResultadoAgregar.Error -> error = r.mensaje
            Agregar.yaGuardado(r) -> {
                Agregar.yaLoTenes(context)
                Agregar.compartido.value = null
                Agregar.emisoraDe(r)?.let(onAgregado)
            }
            else -> confirmar = r
        }
    }

    LaunchedEffect(texto) {
        val t = texto
        confirmar = null
        error = null
        buscando = false
        porRevisar = null
        aRevisar = null
        if (t == null) return@LaunchedEffect
        // Sin enlace en el texto no hay nada que consultar: el error sale enseguida, sin red
        if (YouTube.extraerEnlace(t) == null) aRevisar = t else porRevisar = t
    }
    LaunchedEffect(aRevisar) { aRevisar?.let { revisar(it) } }
    if (texto == null) return
    val cerrar = {
        Agregar.compartido.value = null
        buscando = false
        confirmar = null
        error = null
        porRevisar = null
        aRevisar = null
    }
    when {
        buscando -> DialogoBuscando(cerrar)
        error != null -> DialogoError(error!!, cerrar)
        confirmar != null -> DialogoConfirmarAgregar(
            confirmar!!,
            onAgregar = {
                val e = Agregar.guardar(context, confirmar!!)
                cerrar()
                e?.let(onAgregado)
            },
            onCancelar = cerrar,
        )
        porRevisar != null -> DialogoRevisarEnlace(
            YouTube.extraerEnlace(porRevisar!!) ?: porRevisar!!,
            onRevisar = {
                aRevisar = porRevisar
                porRevisar = null
            },
            onCancelar = cerrar,
        )
    }
}

/**
 * Pantalla "Agregar" (desde Emisoras): pegar un enlace de YouTube o de una radio, o buscar un canal
 * de YouTube por nombre. Siempre pregunta antes de guardar. [onAgregado] recibe lo guardado.
 */
@Composable
fun PantallaAgregar(onVolver: () -> Unit, onAgregado: (Emisora) -> Unit, enlaceInicial: String? = null) {
    val context = LocalContext.current
    val portapapeles = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onVolver)

    var enlace by remember { mutableStateOf("") }
    var copiado by remember { mutableStateOf<String?>(null) }
    var buscandoEnlace by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf<ResultadoAgregar?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var consulta by remember { mutableStateOf("") }
    var buscandoCanales by remember { mutableStateOf(false) }
    var canales by remember { mutableStateOf<List<CanalYT>?>(null) }
    var errorBusqueda by remember { mutableStateOf<String?>(null) }

    // Si al abrir hay un enlace copiado, se ofrece arriba
    LaunchedEffect(Unit) {
        copiado = runCatching { portapapeles.getText()?.text }.getOrNull()
            ?.let { YouTube.extraerEnlace(it) }
    }

    val analizar: (String) -> Unit = { t ->
        if (t.isNotBlank() && !buscandoEnlace) {
            scope.launch {
                error = null
                buscandoEnlace = true
                val r = Agregar.analizar(context, t)
                buscandoEnlace = false
                when {
                    r is ResultadoAgregar.Error -> error = r.mensaje
                    Agregar.yaGuardado(r) -> Agregar.yaLoTenes(context)
                    else -> confirmar = r
                }
            }
        }
    }
    // Enlace pegado en el buscador de Emisoras: se revisa al abrir
    LaunchedEffect(enlaceInicial) {
        enlaceInicial?.let {
            enlace = it
            analizar(it)
        }
    }
    val buscar: () -> Unit = {
        val q = consulta.trim()
        val enlacePegado = YouTube.extraerEnlace(q)
        if (enlacePegado != null) {
            // Pegaron un enlace en "Buscar un canal": se agrega por enlace, no se busca como texto
            enlace = enlacePegado
            analizar(enlacePegado)
        } else if (q.isNotEmpty() && !buscandoCanales) {
            scope.launch {
                buscandoCanales = true
                errorBusqueda = null
                // Fallar (sin red) no es lo mismo que no encontrar nada
                runCatching { YouTube.buscarCanales(q, 5) }
                    .onSuccess { canales = it.take(5) }
                    .onFailure { canales = null; errorBusqueda = Agregar.ERROR_BUSCAR }
                buscandoCanales = false
            }
        }
    }

    confirmar?.let { r ->
        DialogoConfirmarAgregar(
            r,
            onAgregar = {
                confirmar = null
                Agregar.guardar(context, r)?.let(onAgregado)
            },
            onCancelar = { confirmar = null },
        )
    }

    val conEnlace: @Composable ColumnScope.() -> Unit = {
        TituloSeccion("CON UN ENLACE")
        copiado?.let { c ->
            OpcionRetro("Usar enlace copiado: ${Agregar.acortar(c)}", Modifier.fillMaxWidth(), conLuz = false) {
                enlace = c
                analizar(c)
            }
            Spacer(Modifier.size(10.dp))
        }
        CampoRetro(enlace, { enlace = it; error = null }, "Pegá un enlace de YouTube o de una radio", Modifier.fillMaxWidth())
        Spacer(Modifier.size(10.dp))
        BotonGrande(if (buscandoEnlace) "Buscando…" else "Agregar", habilitado = enlace.isNotBlank() && !buscandoEnlace) {
            analizar(enlace)
        }
        error?.let {
            Spacer(Modifier.size(10.dp))
            Text(it, color = Retro.acento, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
    val conBusqueda: @Composable ColumnScope.() -> Unit = {
        TituloSeccion("BUSCAR UN CANAL DE YOUTUBE")
        CampoRetro(consulta, { consulta = it }, "Buscar un canal de YouTube", Modifier.fillMaxWidth())
        Spacer(Modifier.size(10.dp))
        BotonGrande(if (buscandoCanales) "Buscando…" else "Buscar", habilitado = consulta.isNotBlank() && !buscandoCanales) { buscar() }
        Spacer(Modifier.size(10.dp))
        val lista = canales
        when {
            buscandoCanales -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                CircularProgressIndicator(color = Retro.linea)
            }
            errorBusqueda != null ->
                Text(errorBusqueda!!, color = Retro.acento, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            lista != null && lista.isEmpty() ->
                Text("No se encontraron canales para \"${consulta.trim()}\".", color = Retro.textoSuave, fontSize = 16.sp)
            lista != null -> lista.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Retro.panel)
                        .clickable {
                            val r = ResultadoAgregar.Canal(YouTube.comoEmisora(c))
                            if (Agregar.yaGuardado(r)) Agregar.yaLoTenes(context) else confirmar = r
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Inicial(c.nombre)
                    Spacer(Modifier.width(12.dp))
                    Text(c.nombre, color = Retro.texto, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (Repositorio.esCanalGuardado(YouTube.comoEmisora(c).id)) {
                        Text("Agregado", color = Retro.textoSuave, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    // Acostado: enlace a la izquierda y búsqueda a la derecha, así el teclado no tapa todo
    val acostado = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Agregar", onVolver)
        if (acostado) {
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), content = conEnlace)
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), content = conBusqueda)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                conEnlace()
                Spacer(Modifier.size(24.dp))
                conBusqueda()
            }
        }
    }
}

/** Botón ancho y alto (56 dp), para tocar de una. */
@Composable
private fun BotonGrande(texto: String, habilitado: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(6.dp))
            .background(if (habilitado) Retro.boton else Retro.botonOscuro)
            .border(1.5.dp, if (habilitado) Retro.linea else Retro.boton, RoundedCornerShape(6.dp))
            .clickable(enabled = habilitado, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = if (habilitado) Color.White else Retro.textoSuave, fontSize = 20.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
