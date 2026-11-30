package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Text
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaEcualizador(onVolver: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val info = remember { runCatching { JSONObject(prefs.getString(Prefs.EQ_INFO, "")!!) }.getOrNull() }

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Ecualizador", onVolver)
        if (info == null) {
            Text(
                "Poné una radio una vez y volvé: el ecualizador se prepara cuando arranca el audio.\n\n" +
                    "Si igual no aparece, este teléfono no deja ecualizar desde otras apps.",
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

        var presetElegido by remember { mutableStateOf(prefs.getString("eq_preset_nombre", "Plano") ?: "Plano") }
        fun elegirPreset(nombre: String, valores: List<Int>) {
            presetElegido = nombre
            prefs.edit().putString("eq_preset_nombre", nombre).apply()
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
        val todosLosPresets = listOf("Plano" to List(bandas.size) { 0 }) +
            presetsPropios.map { (nombre, db) -> nombre to repartir(db, bandas.size) } +
            presets.filter { it.first != "Plano" && it.first != "Normal" }
        val preajustes: @Composable (Boolean) -> Unit = { enFilas ->
            TituloSeccion("PREAJUSTES")
            val chips: @Composable () -> Unit = {
                todosLosPresets.forEach { (nombre, valores) ->
                    OpcionRetro(nombre, elegida = presetElegido == nombre) { elegirPreset(nombre, valores) }
                }
            }
            if (enFilas) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
            }
        }
        val refuerzo: @Composable () -> Unit = {
            TituloSeccion("REFUERZO DE GRAVES")
            // Cuatro partes iguales, sin lucecita, para que entren siempre en una fila
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "No", 350 to "Poco", 650 to "Medio", 1000 to "Mucho").forEach { (valor, texto) ->
                    OpcionRetro(texto, Modifier.weight(1f), elegida = graves == valor, conLuz = false) {
                        graves = valor
                        prefs.edit().putInt(Prefs.BASS, valor).apply()
                        if (valor > 0) encender()
                    }
                }
            }
            NotaChica("Con auriculares o en el auto se nota más. Si suena raro, bajalo.")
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
                                valor = niveles[i], min = min, max = max, encendido = activo,
                                modifier = Modifier.weight(1f),
                                onCambio = {
                                    niveles[i] = it
                                    presetElegido = "A mano"
                                    prefs.edit().putString("eq_preset_nombre", "A mano").apply()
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

/** Fader vertical tipo consola vieja. */
@Composable
private fun Fader(valor: Int, min: Int, max: Int, encendido: Boolean, modifier: Modifier = Modifier, onCambio: (Int) -> Unit) {
    val cambiar by rememberUpdatedState(onCambio)
    Canvas(
        modifier.width(56.dp).heightIn(min = 120.dp)
            .pointerInput(min, max) {
                fun desdeY(y: Float): Int {
                    val t = 1f - (y / size.height).coerceIn(0f, 1f)
                    val v = (min + t * (max - min)).roundToInt()
                    return if (abs(v) < (max - min) * 0.04f) 0 else v // engancha en 0
                }
                detectTapGestures { cambiar(desdeY(it.y)) }
            }
            .pointerInput(min, max) {
                fun desdeY(y: Float): Int {
                    val t = 1f - (y / size.height).coerceIn(0f, 1f)
                    val v = (min + t * (max - min)).roundToInt()
                    return if (abs(v) < (max - min) * 0.04f) 0 else v
                }
                detectVerticalDragGestures { cambio, _ ->
                    cambio.consume()
                    cambiar(desdeY(cambio.position.y))
                }
            },
    ) {
        val cx = size.width / 2
        val margen = 10.dp.toPx()
        val alto = size.height - 2 * margen
        // Riel
        drawRoundRect(Color(0xFF151515), Offset(cx - 3.dp.toPx(), margen), Size(6.dp.toPx(), alto), CornerRadius(3.dp.toPx()))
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
