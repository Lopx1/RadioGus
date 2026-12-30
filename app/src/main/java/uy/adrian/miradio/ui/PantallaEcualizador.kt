package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.SharedPreferences
import androidx.compose.ui.text.style.TextOverflow
import org.json.JSONArray
import org.json.JSONObject
import uy.adrian.miradio.data.Prefs
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val nombresPresets = mapOf(
    "Normal" to "Normal", "Classical" to "Clásica", "Dance" to "Bailable", "Flat" to "Plano",
    "Folk" to "Folclore", "Heavy Metal" to "Metal", "Hip Hop" to "Hip hop", "Jazz" to "Jazz",
    "Pop" to "Pop", "Rock" to "Rock",
)

/** Preajustes propios pensados para radio hablada y música (en dB por zona). */
private val presetsPropios = listOf(
    "Voz clara" to listOf(-2f, -1f, 2f, 4f, 3f),
    "Más graves" to listOf(6f, 4f, 0f, 0f, 1f),
    "Tango y folclore" to listOf(2f, 1f, 2f, 3f, 1f),
)

/** Preajustes que el usuario guarda con nombre. Se guardan como JSON en las preferencias. */
object PresetsEq {
    const val CLAVE_PRESETS_PROPIOS = "eq_presets_propios"
    const val MAX_LETRAS = 20

    /** Lee los preajustes guardados: nombre y niveles (milibeles) por banda. Lo que venga roto se ignora. */
    fun leer(prefs: SharedPreferences): List<Pair<String, List<Int>>> = runCatching {
        val arr = JSONArray(prefs.getString(CLAVE_PRESETS_PROPIOS, "[]"))
        (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                val nombre = o.getString("nombre").trim()
                val n = o.getJSONArray("niveles")
                if (nombre.isEmpty()) null else nombre to (0 until n.length()).map { n.getInt(it) }
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    fun guardar(prefs: SharedPreferences, lista: List<Pair<String, List<Int>>>) {
        val arr = JSONArray()
        lista.forEach { (nombre, niveles) ->
            arr.put(JSONObject().put("nombre", nombre).put("niveles", JSONArray(niveles)))
        }
        prefs.edit().putString(CLAVE_PRESETS_PROPIOS, arr.toString()).apply()
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PantallaEcualizador(onVolver: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val info = remember { runCatching { JSONObject(prefs.getString(Prefs.EQ_INFO, "")!!) }.getOrNull() }

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Ecualizador", onVolver)
        if (info == null) {
            Text(
                "El ecualizador se activa cuando empieza a sonar una radio. Reproducí una y volvé a esta pantalla.\n\n" +
                    "Si sigue sin aparecer, este teléfono no permite ecualizar desde otras apps.",
                color = Retro.textoSuave, fontSize = 17.sp, modifier = Modifier.padding(20.dp),
            )
            return
        }

        val bandas = remember { info.getJSONArray("bandas").let { a -> (0 until a.length()).map { a.getInt(it) } } }
        val min = info.getInt("min")
        val max = info.getInt("max")
        val presets = remember {
            val n = info.getJSONArray("presets")
            val niv = info.getJSONArray("nivelesPresets")
            (0 until n.length()).map { i ->
                val arr = niv.getJSONArray(i)
                (nombresPresets[n.getString(i)] ?: n.getString(i)) to (0 until arr.length()).map { arr.getInt(it) }
            }
        }

        var activo by remember { mutableStateOf(prefs.getBoolean(Prefs.EQ_ACTIVO, false)) }
        val niveles = remember {
            mutableStateListOf<Int>().apply {
                val guardados = Prefs.nivelesEq(prefs)
                bandas.indices.forEach { add(guardados.getOrNull(it) ?: 0) }
            }
        }
        var graves by remember { mutableIntStateOf(prefs.getInt(Prefs.BASS, 0)) }

        fun guardar() = Prefs.guardarNivelesEq(prefs, niveles.toList())
        fun encender() {
            if (!activo) {
                activo = true
                prefs.edit().putBoolean(Prefs.EQ_ACTIVO, true).apply()
            }
        }
        fun usar(valores: List<Int>) {
            bandas.indices.forEach { niveles[it] = (valores.getOrNull(it) ?: 0).coerceIn(min, max) }
            guardar(); encender()
        }

        // "A mano" es el nombre que se guardaba antes para los niveles sueltos
        var presetElegido by remember {
            mutableStateOf((prefs.getString(Prefs.EQ_PRESET_NOMBRE, "Plano") ?: "Plano").let { if (it == "A mano") "Personalizado" else it })
        }
        fun elegirPreset(nombre: String, valores: List<Int>) {
            presetElegido = nombre
            prefs.edit().putString(Prefs.EQ_PRESET_NOMBRE, nombre).apply()
            usar(valores)
        }

        val encendido: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ecualizador", color = Retro.texto, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                InterruptorRetro(activo) {
                    activo = it
                    prefs.edit().putBoolean(Prefs.EQ_ACTIVO, it).apply()
                }
            }
        }
        val guardados = remember { mutableStateListOf<Pair<String, List<Int>>>().apply { addAll(PresetsEq.leer(prefs)) } }
        var guardando by remember { mutableStateOf(false) }
        var porBorrar by remember { mutableStateOf<String?>(null) }
        val deFabrica = listOf("Plano" to List(bandas.size) { 0 }) +
            presetsPropios.map { (nombre, db) -> nombre to repartir(db, bandas.size) } +
            presets.filter { it.first != "Plano" && it.first != "Normal" }
        val nombresFabrica = deFabrica.map { it.first }
        val traerElegido = remember { BringIntoViewRequester() }
        val preajustes: @Composable (Boolean) -> Unit = { enFilas ->
            TituloSeccion("PREAJUSTES")
            // En la fila deslizable, el elegido se trae a la vista al abrir (si no, podía quedar fuera de pantalla)
            fun marca(elegida: Boolean) =
                if (elegida && !enFilas) Modifier.bringIntoViewRequester(traerElegido) else Modifier
            val chips: @Composable () -> Unit = {
                deFabrica.forEach { (nombre, valores) ->
                    val elegida = presetElegido == nombre
                    OpcionRetro(nombre, Modifier.heightIn(min = 56.dp).then(marca(elegida)), elegida = elegida) { elegirPreset(nombre, valores) }
                }
                guardados.toList().forEach { (nombre, valores) ->
                    val elegida = presetElegido == nombre
                    ChipPropio(nombre, elegida = elegida, onClick = { elegirPreset(nombre, valores) }, onLarga = { porBorrar = nombre }, modifier = marca(elegida))
                }
            }
            if (enFilas) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
            } else {
                val desliza = rememberScrollState()
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    traerElegido.bringIntoView()
                }
                // Los bordes se esfuman y una flechita avisa que hay más preajustes para el costado
                Box(
                    Modifier.fillMaxWidth().drawWithContent {
                        drawContent()
                        val f = 44.dp.toPx()
                        if (desliza.canScrollForward) {
                            drawRect(
                                Brush.horizontalGradient(listOf(Color.Transparent, Retro.fondo), startX = size.width - f, endX = size.width),
                                topLeft = Offset(size.width - f, 0f), size = Size(f, size.height),
                            )
                        }
                        if (desliza.canScrollBackward) {
                            drawRect(
                                Brush.horizontalGradient(listOf(Retro.fondo, Color.Transparent), startX = 0f, endX = f),
                                size = Size(f, size.height),
                            )
                        }
                    },
                ) {
                    Row(Modifier.horizontalScroll(desliza), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
                    if (desliza.canScrollForward) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Retro.texto,
                            modifier = Modifier.align(Alignment.CenterEnd).size(28.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OpcionRetro("Guardar como…", Modifier.fillMaxWidth().heightIn(min = 56.dp), conLuz = false) { guardando = true }
            if (guardados.isNotEmpty()) NotaChica("Para borrar un preajuste guardado, mantenelo presionado.")
        }
        val refuerzo: @Composable () -> Unit = {
            TituloSeccion("REFUERZO DE GRAVES")
            // Cuatro partes iguales, sin lucecita, para que entren siempre en una fila
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "No", 350 to "Bajo", 650 to "Medio", 1000 to "Alto").forEach { (valor, texto) ->
                    OpcionRetro(texto, Modifier.weight(1f), elegida = graves == valor, conLuz = false) {
                        graves = valor
                        prefs.edit().putInt(Prefs.BASS, valor).apply()
                        if (valor > 0) encender()
                    }
                }
            }
            NotaChica("El efecto se nota más con auriculares o en el auto. Si distorsiona, bajá el nivel.")
        }
        val faders: @Composable (Modifier) -> Unit = { mod ->
            Column(mod.clip(RoundedCornerShape(6.dp)).background(Retro.visor).padding(vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                    bandas.forEachIndexed { i, hz ->
                        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                String.format(Locale.US, "%+.0f", niveles[i] / 100f),
                                color = if (activo) Retro.digito else Retro.textoSuave, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Fader(
                                nombre = "${textoHz(hz)} Hz", valor = niveles[i], min = min, max = max, encendido = activo,
                                modifier = Modifier.weight(1f),
                                onCambio = {
                                    niveles[i] = it
                                    presetElegido = "Personalizado"
                                    prefs.edit().putString(Prefs.EQ_PRESET_NOMBRE, "Personalizado").apply()
                                    guardar(); encender()
                                },
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(textoHz(hz), color = Retro.textoSuave, fontSize = 14.sp)
                        }
                    }
                }
                Text(
                    "Graves a la izquierda, agudos a la derecha",
                    color = Retro.textoSuave, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center,
                )
            }
        }

        if (guardando) {
            var nombre by remember { mutableStateOf("") }
            val limpio = nombre.trim()
            val choca = nombresFabrica.any { it.equals(limpio, ignoreCase = true) } || (limpio.equals("Personalizado", ignoreCase = true) || limpio.equals("A mano", ignoreCase = true))
            val puede = limpio.isNotEmpty() && !choca
            fun confirmar() {
                if (!puede) return
                val existente = guardados.indexOfFirst { it.first.equals(limpio, ignoreCase = true) }
                val nuevo = limpio to niveles.toList()
                if (existente >= 0) guardados[existente] = nuevo else guardados.add(nuevo)
                PresetsEq.guardar(prefs, guardados.toList())
                presetElegido = limpio
                prefs.edit().putString(Prefs.EQ_PRESET_NOMBRE, limpio).apply()
                guardando = false
            }
            AlertDialog(
                onDismissRequest = { guardando = false },
                title = { Text("Guardar como…") },
                text = {
                    Column {
                        Text("Se guardan los niveles actuales.")
                        Spacer(Modifier.height(12.dp))
                        CampoRetro(nombre, { nombre = it.take(PresetsEq.MAX_LETRAS) }, "Nombre (hasta ${PresetsEq.MAX_LETRAS} letras)", Modifier.fillMaxWidth())
                        if (choca) NotaChica("Ese nombre pertenece a un preajuste de la app.")
                        else if (guardados.any { it.first.equals(limpio, ignoreCase = true) } && limpio.isNotEmpty()) NotaChica("Ya existe un preajuste con ese nombre; se reemplazará.")
                    }
                },
                confirmButton = { TextButton({ confirmar() }, Modifier.heightIn(min = 56.dp).focoTv(), enabled = puede) { Text("Guardar", fontSize = 18.sp) } },
                dismissButton = { TextButton({ guardando = false }, Modifier.heightIn(min = 56.dp).focoTv()) { Text("Cancelar", fontSize = 18.sp) } },
            )
        }
        porBorrar?.let { nombreBorrar ->
            AlertDialog(
                onDismissRequest = { porBorrar = null },
                title = { Text("¿Borrar «$nombreBorrar»?") },
                confirmButton = {
                    TextButton({
                        guardados.removeAll { it.first == nombreBorrar }
                        PresetsEq.guardar(prefs, guardados.toList())
                        if (presetElegido == nombreBorrar) {
                            presetElegido = "Personalizado"
                            prefs.edit().putString(Prefs.EQ_PRESET_NOMBRE, "Personalizado").apply()
                        }
                        porBorrar = null
                    }, Modifier.heightIn(min = 56.dp).focoTv()) { Text("Borrar", fontSize = 18.sp) }
                },
                dismissButton = { TextButton({ porBorrar = null }, Modifier.heightIn(min = 56.dp).focoTv()) { Text("Cancelar", fontSize = 18.sp) } },
            )
        }

        // Sin scroll general: así arrastrar una perilla nunca mueve la pantalla
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(14.dp)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    faders(Modifier.weight(1.2f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        encendido()
                        Spacer(Modifier.height(14.dp))
                        preajustes(true)
                        Spacer(Modifier.height(14.dp))
                        refuerzo()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    encendido()
                    Spacer(Modifier.height(14.dp))
                    preajustes(false)
                    Spacer(Modifier.height(14.dp))
                    faders(Modifier.fillMaxWidth().weight(1f))
                    Spacer(Modifier.height(14.dp))
                    refuerzo()
                }
            }
        }
    }
}

/** Igual que OpcionRetro pero además responde a mantener apretado. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChipPropio(texto: String, elegida: Boolean, onClick: () -> Unit, onLarga: () -> Unit, modifier: Modifier = Modifier) {
    val forma = RoundedCornerShape(5.dp)
    Row(
        modifier.heightIn(min = 56.dp).clip(forma)
            .background(if (elegida) Retro.boton else Retro.botonOscuro)
            .border(1.5.dp, if (elegida) Retro.linea else Color.Transparent, forma)
            .okMantenido(alSoltar = true, onLarga)
            .combinedClickable(onClick = onClick, onLongClick = onLarga, role = Role.RadioButton, onLongClickLabel = "Borrar")
            .semantics { selected = elegida }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Luz(elegida)
        Text(
            texto, color = Color.White, fontSize = 17.sp, fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Pasa 5 valores en dB a la cantidad de bandas que tenga el teléfono, en milibeles. */
private fun repartir(db: List<Float>, cantidad: Int): List<Int> = List(cantidad) { i ->
    val pos = if (cantidad == 1) 0f else i * (db.size - 1f) / (cantidad - 1f)
    val a = pos.toInt().coerceAtMost(db.size - 1)
    val b = (a + 1).coerceAtMost(db.size - 1)
    val t = pos - a
    ((db[a] * (1 - t) + db[b] * t) * 100).roundToInt()
}

private fun textoHz(hz: Int): String =
    if (hz >= 1000) String.format(Locale.US, if (hz % 1000 == 0) "%.0fk" else "%.1fk", hz / 1000f) else "$hz"

/** Valor del fader según dónde se toca (de arriba a abajo); engancha en 0 cerca del centro. */
private fun valorDesdeY(y: Float, alto: Int, min: Int, max: Int): Int {
    val t = 1f - (y / alto).coerceIn(0f, 1f)
    val v = (min + t * (max - min)).roundToInt()
    return if (abs(v) < (max - min) * 0.04f) 0 else v
}

/** Fader vertical tipo consola vieja. */
@Composable
private fun Fader(nombre: String, valor: Int, min: Int, max: Int, encendido: Boolean, modifier: Modifier = Modifier, onCambio: (Int) -> Unit) {
    val cambiar by rememberUpdatedState(onCambio)
    val valorActual by rememberUpdatedState(valor)
    Canvas(
        modifier.width(56.dp).heightIn(min = 120.dp)
            // Control remoto: arriba / abajo suben y bajan 1 dB; en la punta la tecla sigue de largo
            // (así el foco puede salir del fader). Izquierda / derecha pasan al fader de al lado.
            .focoTv(RoundedCornerShape(8.dp), agrandar = 1f)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                val paso = when (ev.key) {
                    Key.DirectionUp -> 100
                    Key.DirectionDown -> -100
                    else -> return@onKeyEvent false
                }
                val nuevo = (valorActual + paso).coerceIn(min, max)
                if (nuevo == valorActual) return@onKeyEvent false
                cambiar(nuevo)
                true
            }
            .focusable()
            // TalkBack: se lee la zona y los dB, y se puede subir o bajar con los gestos de deslizar
            .semantics {
                contentDescription = nombre
                stateDescription = String.format(Locale.US, "%+.0f dB", valor / 100f)
                progressBarRangeInfo = ProgressBarRangeInfo(valor.toFloat(), min.toFloat()..max.toFloat(), ((max - min) / 100 - 1).coerceAtLeast(0))
                setProgress { v -> cambiar(v.roundToInt().coerceIn(min, max)); true }
            }
            .pointerInput(min, max) {
                detectTapGestures { cambiar(valorDesdeY(it.y, size.height, min, max)) }
            }
            .pointerInput(min, max) {
                detectVerticalDragGestures { cambio, _ ->
                    cambio.consume()
                    cambiar(valorDesdeY(cambio.position.y, size.height, min, max))
                }
            },
    ) {
        val cx = size.width / 2
        val margen = 10.dp.toPx()
        val alto = size.height - 2 * margen
        // Riel
        drawRoundRect(Retro.ranura, Offset(cx - 3.dp.toPx(), margen), Size(6.dp.toPx(), alto), CornerRadius(3.dp.toPx()))
        // Rayitas
        for (k in 0..8) {
            val y = margen + alto * k / 8f
            val l = if (k == 4) 14.dp.toPx() else 8.dp.toPx()
            drawLine(Retro.textoSuave, Offset(cx - l - 6.dp.toPx(), y), Offset(cx - 6.dp.toPx(), y), 1.dp.toPx())
        }
        // Perilla
        val t = (valor - min).toFloat() / (max - min)
        val y = margen + alto * (1 - t)
        val ancho = 34.dp.toPx()
        val altoPerilla = 18.dp.toPx()
        drawRoundRect(
            if (encendido) Color(0xFFBDBDBD) else Color(0xFF6A6A6A),
            Offset(cx - ancho / 2, y - altoPerilla / 2), Size(ancho, altoPerilla), CornerRadius(4.dp.toPx()),
        )
        drawLine(if (encendido) Retro.aguja else Color(0xFF444444), Offset(cx - ancho / 2 + 3.dp.toPx(), y), Offset(cx + ancho / 2 - 3.dp.toPx(), y), 2.5.dp.toPx())
    }
}
