package uy.adrian.miradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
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

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ecualizador encendido", color = Retro.texto, fontSize = 19.sp, modifier = Modifier.weight(1f))
                Switch(checked = activo, onCheckedChange = {
                    activo = it
                    prefs.edit().putBoolean(Prefs.EQ_ACTIVO, it).apply()
                })
            }
            Spacer(Modifier.height(12.dp))

            Text("PREAJUSTES", color = Retro.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Plano") { usar(List(bandas.size) { 0 }) }
                presetsPropios.forEach { (nombre, db) ->
                    Chip(nombre) { usar(repartir(db, bandas.size)) }
                }
                presets.forEach { (nombre, valores) -> Chip(nombre) { usar(valores) } }
            }

            Spacer(Modifier.height(18.dp))
            // Perillas deslizantes, una por banda
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Retro.visor).padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                bandas.forEachIndexed { i, hz ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            String.format(Locale.US, "%+.0f", niveles[i] / 100f),
                            color = if (activo) Retro.digito else Retro.textoSuave, fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        Fader(
                            valor = niveles[i], min = min, max = max, encendido = activo,
                            onCambio = { niveles[i] = it; guardar(); encender() },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(textoHz(hz), color = Retro.textoSuave, fontSize = 13.sp)
                    }
                }
            }
            Text(
                "dB arriba · Hz abajo. Izquierda = graves, derecha = agudos.",
                color = Retro.textoSuave, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )

            Spacer(Modifier.height(20.dp))
            Text("Refuerzo de graves", color = Retro.texto, fontSize = 18.sp)
            Slider(
                value = graves.toFloat(),
                onValueChange = {
                    graves = it.roundToInt()
                    prefs.edit().putInt(Prefs.BASS, graves).apply()
                    encender()
                },
                valueRange = 0f..1000f,
                colors = SliderDefaults.colors(thumbColor = Retro.acento, activeTrackColor = Retro.acento),
            )
            Text(
                "Con auriculares Bluetooth se nota más. Si suena raro, bajalo.",
                color = Retro.textoSuave, fontSize = 13.sp,
            )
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

@Composable
private fun Chip(texto: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(4.dp)).background(Retro.boton).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { Text(texto, color = Color.White, fontSize = 15.sp) }
}

/** Fader vertical tipo consola vieja. */
@Composable
private fun Fader(valor: Int, min: Int, max: Int, encendido: Boolean, onCambio: (Int) -> Unit) {
    val cambiar by rememberUpdatedState(onCambio)
    Canvas(
        Modifier.width(46.dp).height(210.dp)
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
        drawRoundRect(Color(0xFF151515), Offset(cx - 3.dp.toPx(), margen), Size(6.dp.toPx(), alto), CornerRadius(3f, 3f))
        // Rayitas
        for (k in 0..8) {
            val y = margen + alto * k / 8f
            val l = if (k == 4) 14.dp.toPx() else 8.dp.toPx()
            drawLine(Retro.textoSuave, Offset(cx - l - 6.dp.toPx(), y), Offset(cx - 6.dp.toPx(), y), 2f)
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
        drawLine(if (encendido) Retro.aguja else Color(0xFF444444), Offset(cx - ancho / 2 + 4, y), Offset(cx + ancho / 2 - 4, y), 3f)
    }
}
