package uy.adrian.miradio.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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

@Composable
fun PantallaAjustes(player: Player?, onVolver: () -> Unit) {
    // Al usar un archivo de radio cambian las opciones guardadas: se vuelven a leer
    key(Compartir.version.intValue) { ContenidoAjustes(player, onVolver) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContenidoAjustes(player: Player?, onVolver: () -> Unit) {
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

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Ajustes", onVolver)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 720.dp),
        ) {
            TituloSeccion("APAGAR SOLA")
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

            Espacio()
            TituloSeccion("CALIDAD DEL SONIDO Y DATOS")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Calidad.entries.forEach { c ->
                    OpcionRetro(c.titulo, Modifier.fillMaxWidth(), elegida = c == calidad, detalle = c.detalle) {
                        Repositorio.cambiarCalidad(c)
                        // Si está sonando, la vuelve a conectar con la calidad nueva
                        val actual = Repositorio.actual.value
                        if (player?.playWhenReady == true && actual != null) Reproductor.tocar(context, player, actual)
                    }
                }
            }
            NotaChica("Si ponés pausa más de 30 segundos, la radio corta la conexión para no gastar datos.")

            Espacio()
            TituloSeccion("DATOS")
            Text(
                "Este mes: ${Consumo.texto(medidosMes)} con datos móviles · ${Consumo.texto(totalMes)} en total",
                color = Retro.texto, fontSize = 18.sp,
            )
            Spacer(Modifier.height(10.dp))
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
            NotaChica("Cuenta solo lo que gasta esta app. Si pasa del tope con datos móviles, aparece una flechita roja en el visor.")

            Espacio()
            TituloSeccion("SINTONÍA")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OpcionRetro("Sonido al mover el dial", Modifier.fillMaxWidth(), elegida = sonidoDial) {
                    sonidoDial = !sonidoDial
                    prefs.edit().putBoolean(Prefs.SINTONIA_SONIDO, sonidoDial).apply()
                }
                OpcionRetro("Vibrar al pasar por una radio", Modifier.fillMaxWidth(), elegida = vibrarDial) {
                    vibrarDial = !vibrarDial
                    prefs.edit().putBoolean(Prefs.SINTONIA_VIBRAR, vibrarDial).apply()
                }
            }
            NotaChica("Al girar el dial suena estática bajita, como una radio de verdad, y el teléfono vibra apenas en cada radio.")

            Espacio()
            TituloSeccion("PARA EL AUTO")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OpcionRetro(
                    "Volumen parejo entre radios", Modifier.fillMaxWidth(), elegida = volumenParejo,
                    detalle = "Para que ninguna radio suene mucho más fuerte que otra.",
                ) {
                    volumenParejo = !volumenParejo
                    prefs.edit().putBoolean(Prefs.VOLUMEN_PAREJO, volumenParejo).apply()
                }
                OpcionRetro(
                    "No quedarse muda", Modifier.fillMaxWidth(), elegida = noQuedarMuda,
                    detalle = "Si se corta la señal, suena una estática suave y reintenta sola.",
                ) {
                    noQuedarMuda = !noQuedarMuda
                    prefs.edit().putBoolean(Prefs.NO_QUEDAR_MUDA, noQuedarMuda).apply()
                }
                OpcionRetro(
                    "Arrancar sola en el auto", Modifier.fillMaxWidth(), elegida = arranqueSolo,
                    detalle = "Empieza a sonar al conectar el Bluetooth del auto o el cargador.",
                ) {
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
                OpcionRetro(
                    "Pantalla siempre prendida", Modifier.fillMaxWidth(), elegida = pantallaPrendida,
                    detalle = "Mientras suena la radio.",
                ) {
                    pantallaPrendida = !pantallaPrendida
                    prefs.edit().putBoolean(Prefs.PANTALLA_PRENDIDA, pantallaPrendida).apply()
                }
                OpcionRetro(
                    "Modo noche", Modifier.fillMaxWidth(), elegida = modoNoche,
                    detalle = "De 20 a 7 h la pantalla se oscurece para no encandilar.",
                ) {
                    modoNoche = !modoNoche
                    prefs.edit().putBoolean(Prefs.MODO_NOCHE, modoNoche).apply()
                }
                OpcionRetro(
                    "Modo voz", Modifier.fillMaxWidth(), elegida = modoVoz,
                    detalle = "Aclara las voces. Para programas hablados.",
                ) {
                    modoVoz = !modoVoz
                    prefs.edit().putBoolean(Prefs.MODO_VOZ, modoVoz).apply()
                }
                OpcionRetro(
                    "Revisar si las radios andan", Modifier.fillMaxWidth(), elegida = revisarRadios,
                    detalle = "Al abrir y cada 10 minutos con la app a la vista",
                ) {
                    revisarRadios = !revisarRadios
                    prefs.edit().putBoolean(Prefs.REVISAR_RADIOS, revisarRadios).apply()
                }
            }

            Espacio()
            TituloSeccion("CÓMO SE VE")
            Text("Dial", color = Retro.texto, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                TipoDial.entries.forEach { t ->
                    OpcionRetro(t.titulo, elegida = diseno.dial == t) { DisenoStore.guardar(prefs, diseno.copy(dial = t)) }
                }
            }
            // Vale para las dos perillas: la de sintonía (modo Perilla) y la de volumen
            Text("Tipo de perilla", color = Retro.texto, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                TipoPerilla.entries.forEach { t ->
                    OpcionRetro(t.titulo, elegida = diseno.perilla == t) { DisenoStore.guardar(prefs, diseno.copy(perilla = t)) }
                }
            }
            Text("Colores del visor", color = Retro.texto, fontSize = 16.sp)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SkinColor.entries.forEach { s ->
                    OpcionRetro(s.titulo, elegida = diseno.colores == s, colorTexto = s.digito) {
                        DisenoStore.guardar(prefs, diseno.copy(colores = s))
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OpcionRetro("Acomodar la pantalla", conLuz = false) {
                    DisenoStore.editando.value = true
                    onVolver()
                }
                OpcionRetro("Volver a como venía", conLuz = false) { confirmarReinicio = true }
            }
            NotaChica("En \"Acomodar\" arrastrás cada parte para moverla y la estirás desde las esquinas. Tocá Listo para terminar.")

            Espacio()
            TituloSeccion("COMPARTIR")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OpcionRetro(
                    "Mandar mi radio", Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false,
                    detalle = "Diseño, favoritas y ajustes en un archivo para WhatsApp",
                ) {
                    runCatching { context.startActivity(Compartir.intentMandar(context)) }.onFailure {
                        Toast.makeText(context, "No se pudo armar el archivo.", Toast.LENGTH_LONG).show()
                    }
                }
                OpcionRetro(
                    "Abrir un archivo de radio", Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false,
                ) {
                    runCatching { abrirArchivo.launch(arrayOf("*/*")) }
                }
            }
            NotaChica("En el otro teléfono, tocá el archivo en WhatsApp y elegí Mi Radio para abrirlo.")

            Espacio()
            TituloSeccion("RADIO FM DEL TELÉFONO (SIN INTERNET)")
            OpcionRetro("Abrir la radio FM del teléfono", conLuz = false) {
                player?.pause()
                if (!RadioFmTelefono.abrir(context)) {
                    Toast.makeText(context, "Este teléfono no trae radio FM.", Toast.LENGTH_LONG).show()
                }
            }
            NotaChica(
                "Usa la radio que trae el teléfono, si la trae. Necesita auriculares con cable enchufados " +
                    "(el cable hace de antena). No gasta datos.",
            )

            Espacio()
            TituloSeccion("LISTA DE RADIOS")
            OpcionRetro(if (cargando) "Actualizando…" else "Actualizar ahora", conLuz = false) { Repositorio.cargarEmisoras(true) }
            val ultima = prefs.getLong(Prefs.ULTIMA_ACTUALIZACION, 0L)
            if (ultima > 0) {
                NotaChica("Última vez: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ultima)))
            }
            NotaChica("Las radios salen de una lista propia de Uruguay y de Radio Browser, un directorio libre de radios de todo el mundo.")

            Espacio()
            TituloSeccion("ACTUALIZACIONES")
            Text("Versión instalada: ${BuildConfig.VERSION_NAME}", color = Retro.texto, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            val buscando = estadoActualizacion is EstadoActualizacion.Buscando
            val bajando = estadoActualizacion is EstadoActualizacion.Bajando
            OpcionRetro(
                "Buscar actualización", Modifier.fillMaxWidth(), conLuz = false,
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
                    Modifier.fillMaxWidth(),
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
            Spacer(Modifier.height(24.dp))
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
