package uy.adrian.miradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uy.adrian.miradio.R

/** Colores sacados de las capturas que le gustaron a tu padre (FM Radio-7). */
object Retro {
    val fondo = Color(0xFF1E1E1E)
    val barra = Color(0xFF141414)
    val panel = Color(0xFF262626)
    // Estos cuatro cambian con el skin de colores elegido
    val visor: Color get() = DisenoStore.estado.value.colores.visor
    val linea: Color get() = DisenoStore.estado.value.colores.linea
    val digito: Color get() = DisenoStore.estado.value.colores.digito
    val aguja: Color get() = DisenoStore.estado.value.colores.aguja
    val segmentoApagado: Color get() = digito.copy(alpha = 0.13f)
    val texto = Color(0xFFE0E0E0)
    val textoSuave = Color(0xFF9E9E9E)
    val boton = Color(0xFF4A4A4A)
    val botonOscuro = Color(0xFF3A3A3A)
    val acento = Color(0xFFFFB300)
    val vivo = Color(0xFF66BB6A)
}

val Segmentos = FontFamily(Font(R.font.dseg7_bold))

@Composable
fun TemaRadio(contenido: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Retro.linea,
            secondary = Retro.acento,
            background = Retro.fondo,
            surface = Retro.panel,
            onSurface = Retro.texto,
            onBackground = Retro.texto,
        ),
        content = contenido,
    )
}

/** Botón gris en bloque, como los de la radio de las capturas. */
@Composable
fun BotonBloque(
    modifier: Modifier = Modifier,
    icono: ImageVector? = null,
    texto: String? = null,
    resaltado: Boolean = false,
    descripcion: String? = null,
    escala: Float = 1f,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height((56 * escala).dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (resaltado) Retro.boton.copy(alpha = 1f) else Retro.boton)
            .border(1.dp, if (resaltado) Retro.linea else Color.Transparent, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icono != null) {
            Icon(icono, contentDescription = descripcion ?: texto, tint = Color.White, modifier = Modifier.size((30 * escala).dp))
        } else if (texto != null) {
            Text(texto, color = Color.White, fontSize = (26 * escala).sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun BarraArriba(titulo: String, onVolver: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().background(Retro.barra).padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClick = onVolver),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Retro.texto)
            }
            Text(titulo, color = Retro.texto, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Retro.linea))
    }
}
