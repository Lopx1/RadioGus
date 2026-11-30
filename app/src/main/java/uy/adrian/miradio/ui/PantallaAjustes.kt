package uy.adrian.miradio.ui

import android.widget.Toast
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import uy.adrian.miradio.audio.RadioFmTelefono
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.data.Calidad
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Repositorio
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaAjustes(player: Player?, onVolver: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val calidad by Repositorio.calidad.collectAsState()
    val cargando by Repositorio.cargando.collectAsState()
    val diseno by DisenoStore.estado
    var confirmarReinicio by remember { mutableStateOf(false) }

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
            TituloSeccion("CÓMO SE VE")
            Text("Dial", color = Retro.texto, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                TipoDial.entries.forEach { t ->
                    OpcionRetro(t.titulo, elegida = diseno.dial == t) { DisenoStore.guardar(prefs, diseno.copy(dial = t)) }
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OpcionRetro("Acomodar la pantalla", conLuz = false) {
                    DisenoStore.editando.value = true
                    onVolver()
                }
                OpcionRetro("Volver a como venía", conLuz = false) { confirmarReinicio = true }
            }
            NotaChica("En \"Acomodar\" arrastrás cada parte para moverla y la estirás desde las esquinas. Tocá Listo para terminar.")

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
                        diseno.copy(horizontal = CAJAS_HORIZONTAL, vertical = CAJAS_VERTICAL, letras = emptyMap()),
                    )
                }) { Text("Sí, volver") }
            },
            dismissButton = { TextButton(onClick = { confirmarReinicio = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Espacio() {
    Spacer(Modifier.fillMaxWidth().height(26.dp))
}
