package uy.adrian.miradio.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun PantallaAjustes(player: Player?, onVolver: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.of(context) }
    val calidad by Repositorio.calidad.collectAsState()
    val cargando by Repositorio.cargando.collectAsState()

    var apagarEn by remember { mutableLongStateOf(prefs.getLong(Prefs.APAGAR_EN, 0L)) }
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            ahora = System.currentTimeMillis()
            apagarEn = prefs.getLong(Prefs.APAGAR_EN, 0L)
            delay(1_000)
        }
    }

    Column(Modifier.fillMaxSize().background(Retro.fondo)) {
        BarraArriba("Ajustes", onVolver)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp)) {

            val diseno by DisenoStore.estado
            Titulo("APARIENCIA")
            Text("Dial", color = Retro.texto, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                TipoDial.entries.forEach { t ->
                    Opcion(t.titulo, elegida = diseno.dial == t) { DisenoStore.guardar(prefs, diseno.copy(dial = t)) }
                }
            }
            Text("Colores", color = Retro.texto, fontSize = 16.sp)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkinColor.entries.forEach { s ->
                    Opcion(s.titulo, elegida = diseno.colores == s, color = s.digito) {
                        DisenoStore.guardar(prefs, diseno.copy(colores = s))
                    }
                }
            }
            Opcion("Volver a acomodar todo como al principio") {
                DisenoStore.guardar(prefs, diseno.copy(horizontal = CAJAS_HORIZONTAL, vertical = CAJAS_VERTICAL))
            }
            Nota("Para mover o agrandar cada parte, tocá el lápiz en la pantalla de la radio: arrastrás para mover y estirás desde las esquinas.")

            Spacer(Modifier.height(20.dp))
            Titulo("CALIDAD DEL SONIDO Y DATOS")
            Calidad.entries.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        Repositorio.cambiarCalidad(c)
                        // Si está sonando, la vuelve a conectar con la calidad nueva
                        val actual = Repositorio.actual.value
                        if (player?.playWhenReady == true && actual != null) Reproductor.tocar(context, player, actual)
                    }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = c == calidad, onClick = null)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(c.titulo, color = Retro.texto, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(c.detalle, color = Retro.textoSuave, fontSize = 14.sp)
                    }
                }
            }
            Nota("Si ponés pausa más de 30 segundos, la app corta la conexión para no gastar datos. Las listas de radios se bajan comprimidas y se guardan 3 días.")

            Spacer(Modifier.height(20.dp))
            Titulo("APAGAR SOLA")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 15, 30, 60, 90).forEach { min ->
                    Opcion(if (min == 0) "No" else "$min min") {
                        val valor = if (min == 0) 0L else System.currentTimeMillis() + min * 60_000L
                        prefs.edit().putLong(Prefs.APAGAR_EN, valor).apply()
                        apagarEn = valor
                    }
                }
            }
            if (apagarEn > ahora) {
                val faltan = (apagarEn - ahora) / 1000
                Nota("Se apaga en ${faltan / 60} min ${faltan % 60} s.")
            }

            Spacer(Modifier.height(20.dp))
            Titulo("RADIO FM DEL TELÉFONO (SIN INTERNET)")
            Nota(
                "Android no deja que una app como esta use el chip de radio FM. " +
                    "Este botón abre la radio que trae el teléfono, si la trae. " +
                    "Necesita auriculares con cable enchufados: el cable hace de antena. No gasta datos.",
            )
            Spacer(Modifier.height(6.dp))
            Opcion("Abrir radio FM del teléfono") {
                player?.pause()
                if (!RadioFmTelefono.abrir(context)) {
                    Toast.makeText(context, "Este teléfono no trae radio FM.", Toast.LENGTH_LONG).show()
                }
            }

            Spacer(Modifier.height(20.dp))
            Titulo("LISTA DE RADIOS")
            val ultima = prefs.getLong(Prefs.ULTIMA_ACTUALIZACION, 0L)
            if (ultima > 0) Nota("Última vez: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ultima)))
            Spacer(Modifier.height(6.dp))
            Opcion(if (cargando) "Actualizando…" else "Actualizar ahora") { Repositorio.cargarEmisoras(true) }
            Nota("Las radios salen de un catálogo propio de Uruguay más Radio Browser, un directorio libre de radios por internet de todo el mundo.")
        }
    }
}

@Composable
private fun Titulo(t: String) {
    Text(t, color = Retro.linea, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Nota(t: String) {
    Text(t, color = Retro.textoSuave, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Opcion(texto: String, elegida: Boolean = false, color: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(4.dp))
            .background(if (elegida) Retro.boton else Retro.botonOscuro)
            .border(1.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) { Text(texto, color = color, fontSize = 16.sp) }
}
