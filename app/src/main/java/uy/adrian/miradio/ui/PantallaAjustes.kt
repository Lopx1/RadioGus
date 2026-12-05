package uy.adrian.miradio.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import uy.adrian.miradio.BuildConfig
import uy.adrian.miradio.audio.RadioFmTelefono
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.data.Actualizador
import uy.adrian.miradio.data.Calidad
import uy.adrian.miradio.data.Compartir
import uy.adrian.miradio.data.Consumo
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Repositorio
import java.text.DateFormat
import java.util.Date


/** Las secciones de Ajustes, en el orden en que aparecen en la grilla. */
private enum class Seccion(val titulo: String, val subtitulo: String) {
    DISENO("Diseño", "Pantalla, dial y colores"),
    SONIDO("Sonido", "Volumen, voces y dial"),
    AUTO("En el auto", "Arranque y cortes"),
    APAGAR("Apagar sola", "Temporizador"),
    DATOS("Datos", "Calidad y consumo"),
    RADIOS("Radios", "Lista, caídas y FM"),
    COMPARTIR("Compartir", "Pasar tu radio a otro teléfono"),
    VERSION("Versión", "Actualizaciones"),
}

@Composable
fun PantallaAjustes(player: Player?, onVolver: () -> Unit) {
    // La sección abierta vive acá afuera: al usar un archivo de radio no se vuelve a la grilla.
    var seccionElegida by rememberSaveable { mutableIntStateOf(-1) }
    val seccion = Seccion.entries.getOrNull(seccionElegida)
    // Al usar un archivo de radio cambian las opciones guardadas: se vuelven a leer
    key(Compartir.version.intValue) {
        ContenidoAjustes(player, onVolver, seccion) { seccionElegida = it?.ordinal ?: -1 }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContenidoAjustes(player: Player?, onVolver: () -> Unit, seccion: Seccion?, onSeccion: (Seccion?) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val calidad by Repositorio.calidad.collectAsState()
    val cargando by Repositorio.cargando.collectAsState()
    val diseno by DisenoStore.estado
    var confirmarReinicio by remember { mutableStateOf(false) }
    var sonidoDial by remember { mutableStateOf(prefs.getBoolean(Prefs.SINTONIA_SONIDO, true)) }
    var vibrarDial by remember { mutableStateOf(prefs.getBoolean(Prefs.SINTONIA_VIBRAR, true)) }
    var volumenParejo by remember { mutableStateOf(prefs.getBoolean(Prefs.VOLUMEN_PAREJO, true)) }
    var noQuedarMuda by remember { mutableStateOf(prefs.getBoolean(Prefs.NO_QUEDAR_MUDA, true)) }
    var arranqueSolo by remember { mutableStateOf(prefs.getBoolean(Prefs.ARRANQUE_SOLO, false)) }
    var pantallaPrendida by remember { mutableStateOf(prefs.getBoolean(Prefs.PANTALLA_PRENDIDA, false)) }
    var modoNoche by remember { mutableStateOf(prefs.getBoolean(Prefs.MODO_NOCHE, false)) }
    var modoVoz by remember { mutableStateOf(prefs.getBoolean(Prefs.MODO_VOZ, false)) }
    var revisarRadios by remember { mutableStateOf(prefs.getBoolean(Prefs.REVISAR_RADIOS, true)) }
    // Permisos que necesita "Arrancar sola" (Bluetooth cercano, etc.). La opción queda prendida aunque los rechace.
    val pedirPermisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    var apagarEn by remember { mutableLongStateOf(prefs.getLong(Prefs.APAGAR_EN, 0L)) }
    var minutosElegidos by remember { mutableIntStateOf(prefs.getInt("apagar_min", 0)) }
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            ahora = System.currentTimeMillis()
            apagarEn = prefs.getLong(Prefs.APAGAR_EN, 0L)
            delay(1_000)
        }
    }
    val temporizadorActivo = apagarEn > ahora

    // Datos del mes: se vuelven a contar mientras se mira
    val medidosMes by Consumo.medidosMes.collectAsState()
    val totalMes by Consumo.totalMes.collectAsState()
    var avisoMb by remember { mutableIntStateOf(Consumo.avisoMb(prefs)) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { Consumo.muestrear(context) }
            delay(5_000)
        }
    }

    val scope = rememberCoroutineScope()
    val abrirArchivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val paquete = withContext(Dispatchers.IO) { Compartir.leerTexto(context, uri)?.let { Compartir.leer(it) } }
            if (paquete == null) Toast.makeText(context, "Este archivo no es de Mi Radio", Toast.LENGTH_LONG).show()
            else Compartir.pendiente.value = paquete
        }
    }
    var estadoActualizacion by remember { mutableStateOf<EstadoActualizacion>(EstadoActualizacion.Reposo) }
    // Si al abrir la app ya se había visto una versión nueva (consulta como mucho cada 12 horas)
    var versionNuevaAlAbrir by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        versionNuevaAlAbrir = runCatching { Actualizador.hayNuevaAlAbrir(context) != null }.getOrDefault(false)
    }
    val hayVersionNueva = versionNuevaAlAbrir || estadoActualizacion is EstadoActualizacion.Nueva ||
        estadoActualizacion is EstadoActualizacion.PidioPermiso
    val acostado = LocalConfiguration.current.screenWidthDp > 600
    val columnas = if (acostado) 2 else 1

    // Dentro de una sección, atrás vuelve a la grilla (no sale de Ajustes)
    BackHandler(enabled = seccion != null) { onSeccion(null) }

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba(seccion?.titulo ?: "Ajustes") { if (seccion != null) onSeccion(null) else onVolver() }
        if (seccion == null) {
            val faltan = ((apagarEn - ahora) / 1000).coerceAtLeast(0)
            GrillaSecciones(
                acostado = acostado,
                subtituloDe = { s ->
                    when {
                        s == Seccion.APAGAR && temporizadorActivo -> "Se apaga en ${(faltan + 59) / 60} min"
                        s == Seccion.VERSION && hayVersionNueva -> "Hay una versión nueva"
                        else -> s.subtitulo
                    }
                },
                destacada = { s -> s == Seccion.VERSION && hayVersionNueva },
                onElegir = onSeccion,
            )
        } else {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = if (acostado) 1000.dp else 720.dp),
        ) {
            when (seccion) {
                Seccion.DISENO -> {
                    Opciones(columnas) {
                        OpcionRetro(
                            "Acomodar la pantalla", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Mové y agrandá cada parte. Tocá Listo al terminar.", icono = Icons.Filled.Edit,
                        ) {
                            DisenoStore.editando.value = true
                            onVolver()
                        }
                        OpcionRetro(
                            "Volver a como venía", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Deshace lo que acomodaste, parado y acostado.", icono = Icons.Filled.RestartAlt,
                        ) { confirmarReinicio = true }
                    }

                    Espacio()
                    Text("Dial", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TipoDial.entries.forEach { t ->
                            OpcionRetro(t.titulo, elegida = diseno.dial == t) { DisenoStore.guardar(prefs, diseno.copy(dial = t)) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Perilla", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TipoPerilla.entries.forEach { t ->
                            OpcionRetro(t.titulo, elegida = diseno.perilla == t) { DisenoStore.guardar(prefs, diseno.copy(perilla = t)) }
                        }
                    }
                    NotaChica("Vale para sintonía y volumen.")
                    Spacer(Modifier.height(18.dp))
                    Text("Colores del visor", color = Retro.texto, fontSize = 16.sp)
                    // En filas (no deslizable): parado se ven todos los colores, también el elegido
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SkinColor.entries.forEach { s ->
                            OpcionRetro(s.titulo, elegida = diseno.colores == s, colorTexto = s.digito) {
                                DisenoStore.guardar(prefs, diseno.copy(colores = s))
                            }
                        }
                    }

                    Espacio()
                    Opciones(columnas) {
                        Opcion("Modo noche", "De 20 a 7 h la pantalla se oscurece.", modoNoche) {
                            modoNoche = !modoNoche
                            prefs.edit().putBoolean(Prefs.MODO_NOCHE, modoNoche).apply()
                        }
                        Opcion("Pantalla siempre prendida", "No se apaga mientras suena la radio.", pantallaPrendida) {
                            pantallaPrendida = !pantallaPrendida
                            prefs.edit().putBoolean(Prefs.PANTALLA_PRENDIDA, pantallaPrendida).apply()
                        }
                    }
                }

                Seccion.SONIDO -> Opciones(columnas) {
                    Opcion("Volumen parejo", "Todas las radios suenan igual de fuerte.", volumenParejo) {
                        volumenParejo = !volumenParejo
                        prefs.edit().putBoolean(Prefs.VOLUMEN_PAREJO, volumenParejo).apply()
                    }
                    Opcion("Modo voz", "Voces más claras, para programas hablados.", modoVoz) {
                        modoVoz = !modoVoz
                        prefs.edit().putBoolean(Prefs.MODO_VOZ, modoVoz).apply()
                    }
                    Opcion("Sonido al mover el dial", "Estática suave al girar, como una radio de verdad.", sonidoDial) {
                        sonidoDial = !sonidoDial
                        prefs.edit().putBoolean(Prefs.SINTONIA_SONIDO, sonidoDial).apply()
                    }
                    Opcion("Vibrar en cada radio", "Un toque suave al pasar por una radio en el dial.", vibrarDial) {
                        vibrarDial = !vibrarDial
                        prefs.edit().putBoolean(Prefs.SINTONIA_VIBRAR, vibrarDial).apply()
                    }
                }

                Seccion.AUTO -> Opciones(columnas) {
                    Opcion("Arrancar sola en el auto", "Suena sola al conectar el Bluetooth del auto o el cargador.", arranqueSolo) {
                        arranqueSolo = !arranqueSolo
                        prefs.edit().putBoolean(Prefs.ARRANQUE_SOLO, arranqueSolo).apply()
                        if (arranqueSolo) {
                            val permisos = uy.adrian.miradio.audio.permisosArranqueSolo()
                            if (permisos.isNotEmpty()) pedirPermisos.launch(permisos)
                            // Android 12+: sin esto no puede arrancar con la app cerrada
                            uy.adrian.miradio.audio.pedidoBateriaArranqueSolo(context)?.let {
                                runCatching { context.startActivity(it) }
                            }
                        }
                    }
                    Opcion("No quedarse muda", "Si se corta, hace estática suave y vuelve a conectar sola.", noQuedarMuda) {
                        noQuedarMuda = !noQuedarMuda
                        prefs.edit().putBoolean(Prefs.NO_QUEDAR_MUDA, noQuedarMuda).apply()
                    }
                }

                Seccion.APAGAR -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 15, 30, 60, 90).forEach { min ->
                            val elegida = if (min == 0) !temporizadorActivo else temporizadorActivo && minutosElegidos == min
                            OpcionRetro(if (min == 0) "No" else "$min min", elegida = elegida) {
                                val valor = if (min == 0) 0L else System.currentTimeMillis() + min * 60_000L
                                prefs.edit().putLong(Prefs.APAGAR_EN, valor).putInt("apagar_min", min).apply()
                                apagarEn = valor
                                minutosElegidos = min
                            }
                        }
                    }
                    if (temporizadorActivo) {
                        val faltan = (apagarEn - ahora) / 1000
                        NotaChica("Se apaga en ${faltan / 60} min ${faltan % 60} s.")
                    }
                    NotaChica("La radio se apaga sola cuando termina el tiempo.")
                }

                Seccion.DATOS -> {
                    Text("Calidad", color = Retro.texto, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    Opciones(columnas) {
                        Calidad.entries.forEach { c ->
                            OpcionRetro(c.titulo, elegida = c == calidad, detalle = c.detalle) {
                                Repositorio.cambiarCalidad(c)
                                // Si está sonando, la vuelve a conectar con la calidad nueva
                                val actual = Repositorio.actual.value
                                if (player?.playWhenReady == true && actual != null) Reproductor.tocar(context, player, actual)
                            }
                        }
                    }
                    NotaChica("Si dejás la radio en pausa más de 30 segundos, se corta la conexión para no gastar datos.")

                    Espacio()
                    Text("Este mes", color = Retro.texto, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${Consumo.texto(medidosMes)} con datos móviles · ${Consumo.texto(totalMes)} en total",
                        color = Retro.texto, fontSize = 18.sp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Text("Avisar a partir de", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Consumo.OPCIONES_AVISO_MB.forEach { mb ->
                            val titulo = when {
                                mb == 0 -> "Nunca"
                                mb >= 1024 -> "${mb / 1024} GB"
                                else -> "$mb MB"
                            }
                            OpcionRetro(titulo, Modifier.heightIn(min = 56.dp), elegida = avisoMb == mb) {
                                avisoMb = mb
                                prefs.edit().putInt(Prefs.CONSUMO_AVISO_MB, mb).apply()
                                Consumo.refrescar(context)
                            }
                        }
                    }
                    NotaChica("Cuenta solo lo que gasta Mi Radio. Si pasás el tope con datos móviles, aparece una flechita roja en el visor.")
                }

                Seccion.RADIOS -> {
                    Opciones(1) {
                        Opcion(
                            "Marcar radios caídas",
                            "Las que no transmiten se ven en gris. Revisa al abrir la app y cada 10 minutos.",
                            revisarRadios,
                        ) {
                            revisarRadios = !revisarRadios
                            prefs.edit().putBoolean(Prefs.REVISAR_RADIOS, revisarRadios).apply()
                        }
                    }

                    Espacio()
                    OpcionRetro(
                        if (cargando) "Actualizando…" else "Actualizar la lista de radios",
                        Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false,
                    ) { Repositorio.cargarEmisoras(true) }
                    val ultima = prefs.getLong(Prefs.ULTIMA_ACTUALIZACION, 0L)
                    if (ultima > 0) {
                        NotaChica("Última vez: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ultima)))
                    }
                    NotaChica("Las radios salen de una lista propia de Uruguay y de Radio Browser, un directorio libre de radios del mundo.")

                    Espacio()
                    OpcionRetro("Abrir la radio FM del teléfono", Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false) {
                        player?.pause()
                        if (!RadioFmTelefono.abrir(context)) {
                            Toast.makeText(context, "Este teléfono no trae radio FM.", Toast.LENGTH_LONG).show()
                        }
                    }
                    NotaChica("Sin internet, con la radio que trae el teléfono (si la trae). Necesita auriculares con cable, que hacen de antena.")
                }

                Seccion.COMPARTIR -> {
                    Opciones(columnas) {
                        OpcionRetro(
                            "Mandar mi radio", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Diseño, memorias, canales y ajustes en un archivo para WhatsApp.",
                        ) {
                            runCatching { context.startActivity(Compartir.intentMandar(context)) }.onFailure {
                                Toast.makeText(context, "No se pudo armar el archivo.", Toast.LENGTH_LONG).show()
                            }
                        }
                        OpcionRetro(
                            "Abrir un archivo de radio", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Usa el diseño y las memorias de otro teléfono.",
                        ) {
                            runCatching { abrirArchivo.launch(arrayOf("*/*")) }
                        }
                    }
                    NotaChica("En el otro teléfono, tocá el archivo en WhatsApp y elegí Mi Radio.")
                }

                Seccion.VERSION -> {
                    Text("Versión instalada: ${BuildConfig.VERSION_NAME}", color = Retro.texto, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    val buscando = estadoActualizacion is EstadoActualizacion.Buscando
                    val bajando = estadoActualizacion is EstadoActualizacion.Bajando
                    OpcionRetro(
                        "Buscar actualización", Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false,
                    ) {
                        if (!buscando && !bajando) {
                            estadoActualizacion = EstadoActualizacion.Buscando
                            scope.launch {
                                estadoActualizacion = when (val r = Actualizador.buscar()) {
                                    is Actualizador.Resultado.Nueva -> EstadoActualizacion.Nueva(r)
                                    Actualizador.Resultado.AlDia -> EstadoActualizacion.AlDia
                                    is Actualizador.Resultado.Falla -> EstadoActualizacion.SinRed()
                                }
                            }
                        }
                    }
                    val nueva = when (val e = estadoActualizacion) {
                        is EstadoActualizacion.Nueva -> e.r
                        is EstadoActualizacion.PidioPermiso -> e.r
                        is EstadoActualizacion.SinRed -> e.r
                        else -> null
                    }
                    val mensaje = when (val e = estadoActualizacion) {
                        EstadoActualizacion.Reposo -> null
                        EstadoActualizacion.Buscando -> "Buscando…"
                        EstadoActualizacion.AlDia -> "Ya tenés la última versión."
                        is EstadoActualizacion.Nueva -> "Hay una versión nueva: ${e.r.version}"
                        is EstadoActualizacion.Bajando -> "Bajando… ${(e.avance * 100).toInt()} %"
                        is EstadoActualizacion.SinRed -> "No se pudo conectar. Probá de nuevo."
                        is EstadoActualizacion.PidioPermiso -> "Activá «Permitir de esta fuente» y volvé a tocar Actualizar."
                    }
                    if (mensaje != null) NotaChica(mensaje)
                    if (nueva != null) {
                        Spacer(Modifier.height(8.dp))
                        val mb = ((nueva.bytes + 524_288L) / 1_048_576L).coerceAtLeast(1L)
                        OpcionRetro(
                            if (nueva.bytes > 0) "Actualizar ($mb MB)" else "Actualizar",
                            Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            estadoActualizacion = EstadoActualizacion.Bajando(0f)
                            scope.launch {
                                val apk = Actualizador.bajar(context, nueva) { estadoActualizacion = EstadoActualizacion.Bajando(it) }
                                estadoActualizacion = when {
                                    apk == null -> EstadoActualizacion.SinRed(nueva)
                                    Actualizador.instalar(context, apk) == Actualizador.Instalacion.PIDIO_PERMISO ->
                                        EstadoActualizacion.PidioPermiso(nueva)
                                    else -> EstadoActualizacion.Nueva(nueva)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        }
    }

    if (confirmarReinicio) {
        AlertDialog(
            onDismissRequest = { confirmarReinicio = false },
            title = { Text("¿Volver a como venía?") },
            text = { Text("Se pierde lo que moviste y agrandaste, parado y acostado.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarReinicio = false
                    DisenoStore.guardar(
                        prefs,
                        diseno.reiniciado(horizontal = true).reiniciado(horizontal = false),
                    )
                }) { Text("Sí, volver") }
            },
            dismissButton = { TextButton(onClick = { confirmarReinicio = false }) { Text("Cancelar") } },
        )
    }
}

/** Los botones grandes de las secciones: 2 columnas parado, 4 acostado. */
@Composable
private fun GrillaSecciones(
    acostado: Boolean,
    subtituloDe: (Seccion) -> String,
    destacada: (Seccion) -> Boolean,
    onElegir: (Seccion) -> Unit,
) {
    val columnas = if (acostado) 4 else 2
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Seccion.entries.chunked(columnas).forEach { fila ->
            // Todos los botones de una fila con el mismo alto, aunque un subtítulo ocupe dos líneas
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { s ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 84.dp).clip(RoundedCornerShape(6.dp))
                            .background(Retro.botonOscuro)
                            .border(1.5.dp, if (destacada(s)) Retro.acento else Retro.boton, RoundedCornerShape(6.dp))
                            .clickable { onElegir(s) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            s.titulo, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            subtituloDe(s), color = if (destacada(s)) Retro.acento else Retro.textoSuave, fontSize = 14.sp,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Completa la última fila para que los botones no se estiren
                repeat(columnas - fila.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Opciones en una columna (parado) o en dos (acostado). Cada una ocupa su parte del ancho y las de una
 * misma fila miden lo mismo de alto: lo justo para el texto, sin aire de más.
 */
@Composable
private fun Opciones(columnas: Int, contenido: @Composable () -> Unit) {
    Layout(contenido, Modifier.fillMaxWidth()) { medibles, limites ->
        val separacion = 8.dp.roundToPx()
        val ancho = ((limites.maxWidth - separacion * (columnas - 1)) / columnas).coerceAtLeast(0)
        val filas = medibles.chunked(columnas)
        // El alto de la fila sale de la más alta; si alguna igual necesita más, la fila crece con ella
        val medidas = filas.map { fila ->
            val alto = fila.maxOf { it.maxIntrinsicHeight(ancho) }
            fila.map { it.measure(Constraints(minWidth = ancho, maxWidth = ancho, minHeight = alto)) }
        }
        val altos = medidas.map { fila -> fila.maxOf { it.height } }
        val total = altos.sum() + separacion * (filas.size - 1).coerceAtLeast(0)
        layout(limites.maxWidth, total) {
            var y = 0
            medidas.forEachIndexed { i, fila ->
                fila.forEachIndexed { j, p -> p.placeRelative(j * (ancho + separacion), y) }
                y += altos[i] + separacion
            }
        }
    }
}

/** Opción que se prende y se apaga, con su luz y una línea que dice qué hace. */
@Composable
private fun Opcion(titulo: String, detalle: String, prendida: Boolean, onClick: () -> Unit) {
    OpcionRetro(titulo, elegida = prendida, detalle = detalle, onClick = onClick)
}

/** En qué anda la búsqueda e instalación de una versión nueva. */
private sealed interface EstadoActualizacion {
    data object Reposo : EstadoActualizacion
    data object Buscando : EstadoActualizacion
    data object AlDia : EstadoActualizacion
    data class Nueva(val r: Actualizador.Resultado.Nueva) : EstadoActualizacion
    data class Bajando(val avance: Float) : EstadoActualizacion
    /** Si ya se sabía de la versión nueva, se puede volver a tocar Actualizar. */
    data class SinRed(val r: Actualizador.Resultado.Nueva? = null) : EstadoActualizacion
    data class PidioPermiso(val r: Actualizador.Resultado.Nueva) : EstadoActualizacion
}

@Composable
private fun Espacio() {
    Spacer(Modifier.fillMaxWidth().height(26.dp))
}

/** El cartel grande "¿Usar el diseño y las favoritas de este archivo?". Va encima de todo (MainActivity). */
@Composable
fun DialogoUsarArchivo() {
    val context = LocalContext.current
    val paquete = Compartir.pendiente.value ?: return
    val cerrar = { Compartir.pendiente.value = null }
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Archivo de Mi Radio", fontSize = 24.sp) },
        text = {
            Text("¿Usar el diseño y las favoritas de este archivo? Se reemplazan los de ahora.", fontSize = 22.sp, lineHeight = 28.sp)
        },
        confirmButton = {
            TextButton(onClick = {
                Compartir.aplicar(context, paquete)
                cerrar()
                Toast.makeText(context, "Listo", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Usar", fontSize = 22.sp) }
        },
        dismissButton = {
            TextButton(onClick = cerrar, modifier = Modifier.heightIn(min = 56.dp)) { Text("Cancelar", fontSize = 22.sp) }
        },
    )
}
