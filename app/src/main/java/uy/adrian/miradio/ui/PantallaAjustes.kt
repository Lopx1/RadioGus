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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import uy.adrian.miradio.R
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
import uy.adrian.miradio.data.estiloSalvapantallas
import uy.adrian.miradio.data.Repositorio
import java.text.DateFormat
import java.util.Date


/** Las secciones de Ajustes, en el orden en que aparecen en la grilla. */
private enum class Seccion(val titulo: String, val subtitulo: String) {
    DISENO("Diseño", "Pantalla, dial y colores"),
    SONIDO("Sonido", "Volumen, voces y dial"),
    AUTO("En el auto", "Inicio, flotante y velocidad"),
    DATOS("Datos", "Calidad y consumo"),
    RADIOS("Radios", "Lista, estado y radio FM"),
    OTROS("Otros", "Temporizador y compartir"),
    ACERCA("Acerca de", "Versión y actualizaciones"),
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
    // Radio flotante: prendida en Ajustes y permiso "Mostrar sobre otras apps" (se vuelve a leer al volver a la app)
    var flotante by remember { mutableStateOf(prefs.getBoolean(Prefs.FLOTANTE, true)) }
    var salvapantallas by remember { mutableStateOf(Prefs.leerSalvapantallas(prefs, ControlRemoto.sinTactil(context))) }
    var salvaEstilo by remember { mutableStateOf(estiloSalvapantallas(prefs.getString(Prefs.SALVA_ESTILO, "clasica"))) }
    var pantallaGrandeSeg by remember { mutableIntStateOf(prefs.getInt(Prefs.PANTALLA_GRANDE_SEG, 20)) }
    var climaMostrar by remember { mutableStateOf(prefs.getBoolean(Prefs.CLIMA_MOSTRAR, true)) }
    var climaCiudad by remember { mutableStateOf(prefs.getString(Prefs.CLIMA_CIUDAD, "").orEmpty()) }
    var dialogoCiudad by remember { mutableStateOf(false) }
    var permisoFlotante by remember { mutableStateOf(puedeFlotar(context)) }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo) {
        val o = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_RESUME) permisoFlotante = puedeFlotar(context) }
        ciclo.addObserver(o)
        onDispose { ciclo.removeObserver(o) }
    }
    // Volumen según la velocidad: necesita permiso de ubicación (se prende recién cuando lo dan)
    var volumenVelocidad by remember {
        mutableStateOf(prefs.getBoolean(Prefs.VOLUMEN_VELOCIDAD, false) && uy.adrian.miradio.audio.Velocidad.tienePermiso(context))
    }
    var explicarVelocidad by remember { mutableStateOf(false) }
    val prenderVolumenVelocidad = {
        volumenVelocidad = true
        prefs.edit().putBoolean(Prefs.VOLUMEN_VELOCIDAD, true).apply()
    }
    val pedirUbicacion = rememberPedirUbicacion(onPermitido = prenderVolumenVelocidad)
    if (explicarVelocidad) {
        DialogoPermisoVelocidad(TEXTO_PERMISO_VOLUMEN, onContinuar = pedirUbicacion, onCerrar = { explicarVelocidad = false })
    }
    var revisarRadios by remember { mutableStateOf(prefs.getBoolean(Prefs.REVISAR_RADIOS, true)) }
    // Permisos que necesita "Arrancar sola" (Bluetooth cercano, etc.). La opción queda prendida aunque los rechace.
    val pedirPermisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    var apagarEn by remember {
        val guardado = prefs.getLong(Prefs.APAGAR_EN, 0L)
        mutableLongStateOf(if (guardado > System.currentTimeMillis()) guardado else 0L)
    }
    var minutosElegidos by remember { mutableIntStateOf(prefs.getInt(Prefs.APAGAR_MIN, 0)) }
    // Solo se relee lo guardado (y se descarta lo ya vencido): el reloj que corre cada segundo vive en
    // RelojApagado, así la pantalla no se recompone entera.
    LaunchedEffect(ciclo) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val guardado = prefs.getLong(Prefs.APAGAR_EN, 0L)
                val vigente = if (guardado > System.currentTimeMillis()) guardado else 0L
                if (vigente != apagarEn) apagarEn = vigente
                delay(1_000)
            }
        }
    }
    val temporizadorActivo = apagarEn > 0L
    // Cambia una vez por minuto: solo lo lee la grilla, que es la única que se redibuja
    val minutosFaltan = rememberMinutosParaApagar(apagarEn)

    // Datos del mes: se vuelven a contar mientras se mira
    val medidosMes by Consumo.medidosMes.collectAsState()
    val totalMes by Consumo.totalMes.collectAsState()
    var avisoMb by remember { mutableIntStateOf(Consumo.avisoMb(prefs)) }
    LaunchedEffect(ciclo) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                runCatching { Consumo.muestrear(context) }
                delay(5_000)
            }
        }
    }

    val scope = rememberCoroutineScope()
    val abrirArchivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val texto = withContext(Dispatchers.IO) { Compartir.leerTexto(context, uri) }
            val paquete = texto?.let { Compartir.leer(it) }
            if (paquete == null) Toast.makeText(context, Compartir.mensajeError(texto) ?: Compartir.TEXTO_INVALIDO, Toast.LENGTH_LONG).show()
            else Compartir.pendiente.value = paquete
        }
    }
    var estadoActualizacion by Actualizacion.estado
    val avisoLista by Repositorio.aviso.collectAsState()
    // Si al abrir la app ya se había visto una versión nueva (consulta como mucho cada 12 horas)
    var versionNuevaAlAbrir by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val conocida = runCatching { Actualizador.hayNuevaAlAbrir(context) }.getOrNull()
        versionNuevaAlAbrir = conocida != null
        // Si ya se sabe de una versión nueva, el botón de Acerca de ofrece actualizar directamente
        if (conocida != null && estadoActualizacion == EstadoActualizacion.Reposo) {
            estadoActualizacion = EstadoActualizacion.Nueva(conocida)
        }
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
            GrillaSecciones(
                acostado = acostado,
                subtituloDe = { s ->
                    when {
                        s == Seccion.OTROS && temporizadorActivo -> "Se apaga en ${minutosFaltan.value} min"
                        s == Seccion.ACERCA && hayVersionNueva -> "Versión nueva disponible"
                        else -> s.subtitulo
                    }
                },
                destacada = { s -> s == Seccion.ACERCA && hayVersionNueva },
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
                            "Editar la pantalla", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Mové y cambiá el tamaño de cada bloque. Tocá Listo para terminar o Cancelar para descartar.", icono = Icons.Filled.Edit,
                        ) {
                            DisenoStore.empezarEdicion()
                            onVolver()
                        }
                        OpcionRetro(
                            "Restablecer diseño", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Vuelve todo al diseño original: Dial y Perilla, en vertical y en horizontal, con los tamaños de letra.", icono = Icons.Filled.RestartAlt,
                        ) { confirmarReinicio = true }
                    }

                    Espacio()
                    Text("Modo de sintonía", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TipoDial.entries.forEach { t ->
                            OpcionRetro(t.titulo, elegida = diseno.dial == t) { DisenoStore.guardar(prefs, diseno.copy(dial = t)) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Estilo de perilla", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TipoPerilla.entries.forEach { t ->
                            OpcionRetro(t.titulo, elegida = diseno.perilla == t) { DisenoStore.guardar(prefs, diseno.copy(perilla = t)) }
                        }
                    }
                    NotaChica("Se aplica a la perilla de sintonía y a la de volumen.")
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

                    Spacer(Modifier.height(18.dp))
                    Text("Salvapantallas", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("no" to "Sin salvapantallas", "si" to "Con salvapantallas", "movimiento" to "En movimiento").forEach { (clave, titulo) ->
                            OpcionRetro(titulo, elegida = salvapantallas == clave) {
                                salvapantallas = clave
                                prefs.edit().putString(Prefs.SALVAPANTALLAS, clave).apply()
                            }
                        }
                    }
                    NotaChica("\"En movimiento\" cuida la pantalla de la tele: todo recorre la pantalla despacio, cada 5 minutos cambia de lugar y, a la media hora, baja el brillo.")
                    Text("Aparece después de", color = Retro.texto, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(20 to "20 s", 60 to "1 min", 180 to "3 min").forEach { (seg, titulo) ->
                            OpcionRetro(titulo, elegida = pantallaGrandeSeg == seg) {
                                pantallaGrandeSeg = seg
                                prefs.edit().putInt(Prefs.PANTALLA_GRANDE_SEG, seg).apply()
                            }
                        }
                    }
                    NotaChica("Aparece cuando suena la radio y no se toca nada. Un toque o una tecla la saca. En el teléfono, si está cargando, la pantalla no se apaga mientras se ve.")
                    Spacer(Modifier.height(10.dp))
                    Text("Estilo", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "clasica" to "Radio clásica", "tunel" to "Túnel", "ondas" to "Ondas", "circulo" to "Círculo",
                            "reloj" to "Reloj grande", "noche" to "Noche", "camaras" to "Cámaras",
                        ).forEach { (clave, titulo) ->
                            OpcionRetro(titulo, elegida = salvaEstilo == clave) {
                                salvaEstilo = clave
                                prefs.edit().putString(Prefs.SALVA_ESTILO, clave).apply()
                            }
                        }
                    }
                    NotaChica(
                        when (salvaEstilo) {
                            "tunel" -> "Túnel: un viaje de luces y colores que salta con la música."
                            "ondas" -> "Ondas: curvas de colores que crecen y se apagan con la música."
                            "circulo" -> "Círculo: barritas alrededor de la hora que saltan con la música."
                            "reloj" -> "Reloj grande: la hora bien grande, con la fecha, el clima y la radio."
                            "noche" -> "Noche: el reloj en rojo oscuro y con poca luz, para el dormitorio."
                            "camaras" -> "Cámaras: playas y lugares de Uruguay en vivo, sin sonido, pasando de una a otra."
                            else -> "Radio clásica: la radio que suena, la hora, el clima y las barras, con los colores del visor."
                        },
                    )
                    if (salvaEstilo == "camaras") AjustesCamaras(prefs)
                    Spacer(Modifier.height(10.dp))
                    Text("Clima en el salvapantallas", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(true to "Sí", false to "No").forEach { (valor, titulo) ->
                            OpcionRetro(titulo, elegida = climaMostrar == valor) {
                                climaMostrar = valor
                                prefs.edit().putBoolean(Prefs.CLIMA_MOSTRAR, valor).apply()
                            }
                        }
                    }
                    if (climaMostrar) {
                        Text("Ciudad del clima", color = Retro.texto, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
                        Spacer(Modifier.height(8.dp))
                        OpcionRetro(
                            "Ciudad del clima", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = climaCiudad.ifBlank { "Automática" },
                        ) { dialogoCiudad = true }
                        NotaChica("Automática usa la ubicación del teléfono si diste el permiso (en \"En el auto\"); si no, Montevideo.")
                    }
                    if (dialogoCiudad) {
                        DialogoCiudadClima(
                            onCerrar = { dialogoCiudad = false },
                            alElegir = { c ->
                                climaCiudad = c?.etiqueta().orEmpty()
                                dialogoCiudad = false
                            },
                        )
                    }

                    Espacio()
                    Opciones(columnas) {
                        OpcionRetro("Modo noche", elegida = modoNoche, detalle = "Oscurece la pantalla de 20 a 7 h.") {
                            modoNoche = !modoNoche
                            prefs.edit().putBoolean(Prefs.MODO_NOCHE, modoNoche).apply()
                        }
                        OpcionRetro("Pantalla siempre encendida", elegida = pantallaPrendida, detalle = "La pantalla no se apaga mientras suena la radio.") {
                            pantallaPrendida = !pantallaPrendida
                            prefs.edit().putBoolean(Prefs.PANTALLA_PRENDIDA, pantallaPrendida).apply()
                        }
                    }
                }

                Seccion.SONIDO -> Opciones(columnas) {
                    OpcionRetro("Nivelar volumen", elegida = volumenParejo, detalle = "Ajusta el volumen para que todas las radios suenen al mismo nivel.") {
                        volumenParejo = !volumenParejo
                        prefs.edit().putBoolean(Prefs.VOLUMEN_PAREJO, volumenParejo).apply()
                    }
                    OpcionRetro("Modo voz", elegida = modoVoz, detalle = "Realza las voces en programas hablados.") {
                        modoVoz = !modoVoz
                        prefs.edit().putBoolean(Prefs.MODO_VOZ, modoVoz).apply()
                    }
                    OpcionRetro("Sonido de sintonía", elegida = sonidoDial, detalle = "Reproduce estática suave al girar el dial.") {
                        sonidoDial = !sonidoDial
                        prefs.edit().putBoolean(Prefs.SINTONIA_SONIDO, sonidoDial).apply()
                    }
                    OpcionRetro("Vibración en el dial", elegida = vibrarDial, detalle = "Vibra brevemente al pasar por cada radio.") {
                        vibrarDial = !vibrarDial
                        prefs.edit().putBoolean(Prefs.SINTONIA_VIBRAR, vibrarDial).apply()
                    }
                }

                Seccion.AUTO -> Opciones(columnas) {
                    OpcionRetro("Inicio automático", elegida = arranqueSolo, detalle = "Empieza a sonar al conectar el Bluetooth del auto o el cargador.") {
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
                    OpcionRetro("Reconexión automática", elegida = noQuedarMuda, detalle = "Si la transmisión se corta, reproduce estática suave y vuelve a conectar.") {
                        noQuedarMuda = !noQuedarMuda
                        prefs.edit().putBoolean(Prefs.NO_QUEDAR_MUDA, noQuedarMuda).apply()
                    }
                    val faltaPermiso = flotante && !permisoFlotante
                    OpcionRetro(
                        "Radio flotante",
                        detalle = if (faltaPermiso) "Falta el permiso Mostrar sobre otras apps. Tocar para darlo."
                        else "Recuadro con la hora y lo que suena sobre Waze o Maps",
                        elegida = flotante && permisoFlotante,
                    ) {
                        if (faltaPermiso) {
                            pedirPermisoFlotante(context)
                        } else {
                            flotante = !flotante
                            prefs.edit().putBoolean(Prefs.FLOTANTE, flotante).apply()
                            if (flotante && !permisoFlotante) pedirPermisoFlotante(context)
                        }
                    }
                    OpcionRetro(
                        "Volumen según la velocidad",
                        detalle = "Sube un poco el volumen en ruta y lo vuelve a bajar al frenar",
                        elegida = volumenVelocidad,
                    ) {
                        if (volumenVelocidad) {
                            volumenVelocidad = false
                            prefs.edit().putBoolean(Prefs.VOLUMEN_VELOCIDAD, false).apply()
                        } else if (uy.adrian.miradio.audio.Velocidad.tienePermiso(context)) {
                            prenderVolumenVelocidad()
                        } else {
                            explicarVelocidad = true
                        }
                    }
                }

                Seccion.OTROS -> {
                    Text("Apagado automático", color = Retro.texto, fontSize = 16.sp)
                    FlowRow(
                        Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0, 15, 30, 60, 90).forEach { min ->
                            val elegida = if (min == 0) !temporizadorActivo else temporizadorActivo && minutosElegidos == min
                            OpcionRetro(if (min == 0) "Desactivado" else "$min min", elegida = elegida) {
                                val valor = if (min == 0) 0L else System.currentTimeMillis() + min * 60_000L
                                prefs.edit().putLong(Prefs.APAGAR_EN, valor).putInt(Prefs.APAGAR_MIN, min).apply()
                                apagarEn = valor
                                minutosElegidos = min
                            }
                        }
                    }
                    if (temporizadorActivo) {
                        RelojApagado(apagarEn)
                    }
                    NotaChica("La radio se detiene al terminar el tiempo elegido.")

                    Espacio()
                    Text("Compartir", color = Retro.texto, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    Opciones(columnas) {
                        OpcionRetro(
                            "Enviar configuración", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Guarda diseño, memorias, canales y ajustes en un archivo para enviar por WhatsApp.",
                        ) {
                            runCatching { context.startActivity(Compartir.intentMandar(context)) }.onFailure {
                                Toast.makeText(context, "No se pudo crear el archivo.", Toast.LENGTH_LONG).show()
                            }
                        }
                        OpcionRetro(
                            "Importar configuración", Modifier.heightIn(min = 56.dp), conLuz = false,
                            detalle = "Aplica el diseño y las memorias de otro teléfono.",
                        ) {
                            runCatching { abrirArchivo.launch(arrayOf("*/*")) }
                        }
                    }
                    NotaChica("En el otro teléfono, abrí el archivo desde WhatsApp y elegí ${context.getString(R.string.app_name)}.")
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
                    NotaChica("Tras 30 segundos en pausa, se cierra la conexión para ahorrar datos.")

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
                    NotaChica("Solo cuenta el consumo de ${context.getString(R.string.app_name)}. Al superar el límite con datos móviles, aparece una flecha roja en el visor.")
                }

                Seccion.RADIOS -> {
                    Opciones(1) {
                        OpcionRetro(
                            "Marcar radios sin señal",
                            detalle = "Muestra en gris las radios que no transmiten. Se revisa al abrir la app y cada 10 minutos.",
                            elegida = revisarRadios,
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
                    avisoLista?.let { NotaChica(it) }
                    val ultima = prefs.getLong(Prefs.ULTIMA_ACTUALIZACION, 0L)
                    if (ultima > 0) {
                        NotaChica("Última actualización: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ultima)))
                    }
                    NotaChica("Las radios provienen de un catálogo propio de Uruguay y de Radio Browser, un directorio abierto de radios del mundo.")

                    Espacio()
                    OpcionRetro("Abrir la radio FM del teléfono", Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false) {
                        player?.pause()
                        if (!RadioFmTelefono.abrir(context)) {
                            Toast.makeText(context, "Este teléfono no tiene radio FM.", Toast.LENGTH_LONG).show()
                        }
                    }
                    NotaChica("Usa la radio FM integrada del teléfono, sin internet. Requiere auriculares con cable, que funcionan como antena.")
                }

                Seccion.ACERCA -> {
                    Text("Versión instalada: ${BuildConfig.VERSION_NAME}", color = Retro.texto, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    // Un solo botón que cambia según el estado: buscar → actualizar → descargando
                    val nueva = when (val e = estadoActualizacion) {
                        is EstadoActualizacion.Nueva -> e.r
                        is EstadoActualizacion.PidioPermiso -> e.r
                        is EstadoActualizacion.SinRed -> e.r
                        is EstadoActualizacion.SinInstalador -> e.r
                        else -> null
                    }
                    val textoBoton = when (val e = estadoActualizacion) {
                        EstadoActualizacion.Buscando -> "Buscando…"
                        is EstadoActualizacion.Bajando -> "Descargando… ${(e.avance * 100).toInt()} %"
                        else -> if (nueva == null) "Buscar actualización" else {
                            val mb = ((nueva.bytes + 524_288L) / 1_048_576L).coerceAtLeast(1L)
                            if (nueva.bytes > 0) "Actualizar a ${nueva.version} ($mb MB)" else "Actualizar a ${nueva.version}"
                        }
                    }
                    OpcionRetro(
                        textoBoton, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        elegida = nueva != null, conLuz = false,
                    ) {
                        when {
                            estadoActualizacion is EstadoActualizacion.Buscando ||
                                estadoActualizacion is EstadoActualizacion.Bajando -> Unit
                            nueva != null -> {
                                estadoActualizacion = EstadoActualizacion.Bajando(0f)
                                Actualizacion.scope.launch {
                                    val apk = Actualizador.bajar(context, nueva) { estadoActualizacion = EstadoActualizacion.Bajando(it) }
                                    estadoActualizacion = if (apk == null) EstadoActualizacion.SinRed(nueva)
                                    else when (Actualizador.instalar(context, apk)) {
                                        Actualizador.Instalacion.PIDIO_PERMISO -> EstadoActualizacion.PidioPermiso(nueva)
                                        Actualizador.Instalacion.NO_SE_PUDO -> EstadoActualizacion.SinInstalador(nueva)
                                        Actualizador.Instalacion.INSTALANDO -> EstadoActualizacion.Nueva(nueva)
                                    }
                                }
                            }
                            else -> {
                                estadoActualizacion = EstadoActualizacion.Buscando
                                Actualizacion.scope.launch {
                                    estadoActualizacion = when (val r = Actualizador.buscar()) {
                                        is Actualizador.Resultado.Nueva -> EstadoActualizacion.Nueva(r)
                                        Actualizador.Resultado.AlDia -> EstadoActualizacion.AlDia
                                        is Actualizador.Resultado.Falla -> EstadoActualizacion.SinRed()
                                    }
                                }
                            }
                        }
                    }
                    val mensaje = when (estadoActualizacion) {
                        EstadoActualizacion.AlDia -> "Tenés la última versión."
                        is EstadoActualizacion.SinRed -> "No se pudo conectar. Intentá de nuevo."
                        is EstadoActualizacion.SinInstalador -> "Este aparato no dejó abrir el instalador."
                        is EstadoActualizacion.PidioPermiso -> "Activá «Permitir de esta fuente» y volvé a tocar Actualizar."
                        else -> null
                    }
                    if (mensaje != null) NotaChica(mensaje)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        }
    }

    if (confirmarReinicio) {
        AlertDialog(
            onDismissRequest = { confirmarReinicio = false },
            title = { Text("¿Restablecer el diseño?") },
            text = { Text("Se descartan todos los cambios de lugares y de tamaños de letra: Dial y Perilla, en vertical y en horizontal. Los colores y el tipo de perilla no cambian.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarReinicio = false
                    DisenoStore.guardar(prefs, diseno.reiniciadoTodo())
                }, modifier = Modifier.focoTv()) { Text("Restablecer") }
            },
            dismissButton = { TextButton(onClick = { confirmarReinicio = false }, modifier = Modifier.focoTv()) { Text("Cancelar") } },
        )
    }
}

/**
 * Los botones grandes de las secciones: 2 columnas en vertical, 4 en horizontal. Todos miden lo mismo
 * de ancho; si la última fila queda incompleta, sus botones van centrados.
 */
@Composable
private fun GrillaSecciones(
    acostado: Boolean,
    subtituloDe: (Seccion) -> String,
    destacada: (Seccion) -> Boolean,
    onElegir: (Seccion) -> Unit,
) {
    val columnas = if (acostado) 4 else 2
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val separacion = 8.dp
    val anchoBoton = (maxWidth - 20.dp - separacion * (columnas - 1)) / columnas
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(separacion),
    ) {
        Seccion.entries.chunked(columnas).forEach { fila ->
            // Todos los botones de una fila con el mismo alto, aunque un subtítulo ocupe dos líneas
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(separacion, Alignment.CenterHorizontally),
            ) {
                fila.forEach { s ->
                    Column(
                        Modifier.width(anchoBoton).fillMaxHeight().heightIn(min = 84.dp).clip(RoundedCornerShape(6.dp))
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
            }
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

/** Minutos que faltan para apagar, redondeados hacia arriba. Solo avisa cuando el número cambia. */
@Composable
private fun rememberMinutosParaApagar(apagarEn: Long): State<Long> {
    val ciclo = LocalLifecycleOwner.current.lifecycle
    fun calcular() = (((apagarEn - System.currentTimeMillis()) / 1000).coerceAtLeast(0) + 59) / 60
    return produceState(calcular(), apagarEn, ciclo) {
        if (apagarEn <= 0L) return@produceState
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = calcular()
                delay(1_000)
            }
        }
    }
}

/** "Se apaga en X min Y s.": el único que se redibuja cada segundo, y solo con la pantalla a la vista. */
@Composable
private fun RelojApagado(apagarEn: Long) {
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val ahora by produceState(System.currentTimeMillis(), ciclo) {
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }
    val faltan = ((apagarEn - ahora) / 1000).coerceAtLeast(0)
    NotaChica("Se apaga en ${faltan / 60} min ${faltan % 60} s.")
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
    data class SinInstalador(val r: Actualizador.Resultado.Nueva) : EstadoActualizacion
}

/** Fuera de la pantalla: la descarga sigue aunque se vuelva a la radio. */
private object Actualizacion {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val estado = mutableStateOf<EstadoActualizacion>(EstadoActualizacion.Reposo)
}

@Composable
private fun Espacio() {
    Spacer(Modifier.fillMaxWidth().height(26.dp))
}

/** El cartel grande "¿Usar el diseño y las memorias de este archivo?". Va encima de todo (MainActivity). */
@Composable
fun DialogoUsarArchivo() {
    val context = LocalContext.current
    val paquete = Compartir.pendiente.value ?: return
    val cerrar = { Compartir.pendiente.value = null }
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Importar configuración", fontSize = 24.sp) },
        text = {
            Text("¿Usar el diseño y las memorias de este archivo? Reemplazan a los actuales.", fontSize = 22.sp, lineHeight = 28.sp)
        },
        confirmButton = {
            TextButton(onClick = {
                Compartir.aplicar(context, paquete)
                cerrar()
                Toast.makeText(context, "Configuración aplicada", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.heightIn(min = 56.dp).focoTv()) { Text("Aplicar", fontSize = 22.sp) }
        },
        dismissButton = {
            TextButton(onClick = cerrar, modifier = Modifier.heightIn(min = 56.dp).focoTv()) { Text("Cancelar", fontSize = 22.sp) }
        },
    )
}
