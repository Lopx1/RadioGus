package uy.adrian.miradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ripple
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
    /** Solo para los segmentos "apagados" de fondo; nunca para información. */
    val segmentoApagado: Color get() = digito.copy(alpha = 0.13f)
    /** Radios que no se pueden escuchar por internet: tenue pero legible. */
    val sinSenal = Color(0xFF8A8A8A)
    val texto = Color(0xFFE0E0E0)
    val textoSuave = Color(0xFF9E9E9E)
    val boton = Color(0xFF4A4A4A)
    val botonOscuro = Color(0xFF3A3A3A)
    val acento = Color(0xFFFFB300)
    /** Avisos y la burbuja flotante al arrastrarla sobre el botón de cerrar. */
    val rojo = Color(0xFFE53935)
    /** Hueco oscuro de las llaves y de la ranura de los controles deslizantes. */
    val ranura = Color(0xFF151515)
    val vivo = Color(0xFF66BB6A)

    // Derivados del skin de colores, para que toda la pantalla principal siga al tema elegido
    /** Fondo de los bloques de las perillas y de las memorias vacías. */
    val bloque: Color get() = lerp(visor, Color.Black, 0.22f)
    /** Botones de memoria: normal y la que suena. */
    val memoria: Color get() = lerp(visor, Color.White, 0.07f)
    val memoriaElegida: Color get() = lerp(visor, Color.White, 0.17f)
    /** Marco de la ventana del dial (arriba más claro, abajo más oscuro). */
    val marcoClaro: Color get() = lerp(visor, Color.White, 0.10f)
    val marcoOscuro: Color get() = lerp(visor, Color.Black, 0.55f)
    /** Rayitas, aros y rótulos chicos: del color de los números, más tenue. */
    val escala: Color get() = digito.copy(alpha = 0.6f)
    /** Lo que se ilumina en las perillas (rayitas encendidas). */
    val acentoTema: Color get() = linea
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
    ) {
        // Botones con borde naranja grueso cuando los elige el control remoto de la tele (FocoTv.kt)
        val indicacion = remember { IndicacionTv(ripple()) }
        CompositionLocalProvider(LocalIndication provides indicacion, content = contenido)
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
                Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onVolver),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Retro.texto)
            }
            Text(titulo, color = Retro.texto, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Retro.linea))
    }
}

// ---------- Controles con estilo de radio (en vez de los de Material) ----------

/** Lucecita tipo LED: prendida = elegido. */
@Composable
fun Luz(prendida: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (prendida) Retro.acento else Color(0xFF1A1A1A))
            .border(1.dp, if (prendida) Retro.acento else Retro.textoSuave, androidx.compose.foundation.shape.CircleShape),
    )
}

/** Botón en bloque que se puede elegir: tiene su LED y mide al menos 48dp. */
@Composable
fun OpcionRetro(
    texto: String,
    modifier: Modifier = Modifier,
    elegida: Boolean = false,
    conLuz: Boolean = true,
    detalle: String? = null,
    colorTexto: Color = Color.White,
    icono: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (elegida) Retro.boton else Retro.botonOscuro)
            .border(1.5.dp, if (elegida) Retro.linea else Color.Transparent, RoundedCornerShape(5.dp))
            // Con luz es una opción que se elige: TalkBack dice si está elegida
            .then(
                if (conLuz) Modifier.selectable(selected = elegida, role = Role.RadioButton, onClick = onClick)
                else Modifier.clickable(role = Role.Button, onClick = onClick),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        // Centrado solo el botón de una línea; con detalle, el texto arranca siempre del mismo borde
        horizontalArrangement = if (conLuz || detalle != null) Arrangement.spacedBy(10.dp) else Arrangement.Center,
    ) {
        if (conLuz) Luz(elegida)
        if (icono != null) {
            Icon(icono, null, tint = colorTexto, modifier = Modifier.size(26.dp))
            if (!conLuz && detalle == null) Spacer(Modifier.width(10.dp))
        }
        Column {
            Text(
                texto, color = colorTexto, fontSize = 17.sp, fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (detalle != null) Text(detalle, color = Color(0xFFB8B8B8), fontSize = 14.sp)
        }
    }
}

/** Llave de encendido tipo radio vieja: dos posiciones con su texto. */
@Composable
fun InterruptorRetro(prendido: Boolean, onCambio: (Boolean) -> Unit) {
    Row(
        Modifier.height(48.dp).clip(RoundedCornerShape(6.dp)).background(Retro.ranura)
            .border(1.dp, Retro.boton, RoundedCornerShape(6.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(false to "APAGADO", true to "ENCENDIDO").forEach { (valor, texto) ->
            val elegido = prendido == valor
            Box(
                Modifier.fillMaxHeight().clip(RoundedCornerShape(4.dp))
                    .background(if (elegido) Retro.boton else Color.Transparent)
                    .selectable(selected = elegido, role = Role.RadioButton) { onCambio(valor) }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    texto, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = when { !elegido -> Retro.textoSuave; valor -> Retro.acento; else -> Color.White },
                )
            }
        }
    }
}

/** Campo para escribir, con el fondo del visor. */
@Composable
fun CampoRetro(valor: String, onCambio: (String) -> Unit, pista: String, modifier: Modifier = Modifier) {
    Row(
        // Con el control remoto, el borde naranja se prende cuando el foco está en el campo o en la cruz
        modifier.focoTv(RoundedCornerShape(6.dp), agrandar = 1f)
            .heightIn(min = 52.dp).clip(RoundedCornerShape(6.dp)).background(Retro.visor)
            .border(1.dp, Retro.boton, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = Retro.textoSuave)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            // La pista puede ir en dos líneas: así no se corta a la mitad de una palabra
            if (valor.isEmpty()) {
                Text(
                    pista, color = Retro.textoSuave, fontSize = 16.sp, lineHeight = 19.sp, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            BasicTextField(
                value = valor, onValueChange = onCambio, singleLine = true,
                textStyle = TextStyle(color = Retro.texto, fontSize = 17.sp),
                cursorBrush = SolidColor(Retro.linea),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (valor.isNotEmpty()) {
            Box(Modifier.size(48.dp).clickable { onCambio("") }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "Borrar", tint = Retro.textoSuave)
            }
        }
    }
}

@Composable
fun TituloSeccion(t: String, modifier: Modifier = Modifier) {
    Text(t, color = Retro.linea, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = modifier.padding(bottom = 8.dp))
}

@Composable
fun NotaChica(t: String, modifier: Modifier = Modifier) {
    Text(t, color = Retro.textoSuave, fontSize = 14.sp, modifier = modifier.padding(top = 6.dp))
}
