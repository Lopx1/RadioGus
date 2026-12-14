package uy.adrian.miradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * Piezas del modo edición de la pantalla principal que no son el marco de cada bloque:
 * el estado del recorrido con el control remoto, la barra de ayuda y el cartel − + de la letra.
 */

const val MODO_NADA = 0
const val MODO_MOVER = 1
const val MODO_TAMANO = 2
const val MODO_LETRA = 3

/** Qué bloque tiene el foco del control remoto y en qué paso del recorrido está (mover, tamaño, letra). */
@Stable
class EstadoEdicion {
    var bloque by mutableStateOf<Bloque?>(null)
    var modo by mutableIntStateOf(MODO_NADA)

    /** Cuál de los botones − + del cartel tiene el foco (en el paso de letra). */
    var boton by mutableIntStateOf(0)

    /**
     * Lados por los que crece el bloque en el paso tamaño, decididos al entrar al paso (no cambian hasta salir):
     * [tamanoIzq] es el borde izquierdo (queda fijo el derecho), [tamanoArriba] el de arriba (queda fijo el de abajo).
     */
    var tamanoIzq by mutableStateOf(false)
    var tamanoArriba by mutableStateOf(false)

    fun reiniciar() {
        tamanoIzq = false
        tamanoArriba = false
        bloque = null
        modo = MODO_NADA
        boton = 0
    }
}

/** Texto de la barra de ayuda: (etiqueta del bloque y paso, qué hace cada tecla). */
fun ayudaEdicion(bloque: Bloque?, modo: Int): Pair<String, String> {
    if (bloque == null) return "EDITAR" to "Flechas: elegir un bloque · OK: usarlo · Atrás: Listo"
    val nombre = bloque.titulo.uppercase()
    return when (modo) {
        MODO_MOVER -> "$nombre · MOVER" to "Flechas: mover · OK: tamaño · Atrás: soltar"
        MODO_TAMANO -> "$nombre · TAMAÑO" to "Flechas: estirar · OK: letra · Atrás: soltar"
        MODO_LETRA -> "$nombre · LETRA" to "‹ ›: elegir − o + · OK: apretar · OK largo o Atrás: soltar"
        else -> nombre to "OK: mover · Flechas: otro bloque · Atrás: Listo"
    }
}

@Composable
private fun sp(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

/** Barra fija de una línea abajo de la pantalla: dice qué bloque y qué paso, y qué hace cada tecla. */
@Composable
fun BarraAyudaEdicion(estado: EstadoEdicion, modifier: Modifier = Modifier) {
    val (etiqueta, resto) = ayudaEdicion(estado.bloque, estado.modo)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).background(Color(0xE6101010)),
        contentAlignment = Alignment.CenterStart,
    ) {
        // La letra más grande que entre en una sola línea (sin pasar de 22)
        val letras = etiqueta.length + resto.length + 4
        val tam = ((maxWidth.value - 24f) / (letras * 0.60f)).coerceIn(11f, 22f)
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                etiqueta, color = Retro.acento, fontSize = sp(tam), fontWeight = FontWeight.Bold,
                maxLines = 1, softWrap = false,
            )
            Text(
                "   $resto", color = Color.White, fontSize = sp(tam), maxLines = 1, softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

// ---------------------------------------------------------------- Cartel − + de la letra

/** Lado de cada botón del cartel: zona de toque de 48 dp. */
private val BOTON = 48.dp
private const val ANCHO_NOMBRE = 58f
private const val RELLENO = 12f

/** Tamaño (dp) del cartel y si va "de lado" (un grupo nombre arriba, − + abajo, al lado del otro) o en filas. */
class MedidaCartel(val ancho: Float, val alto: Float, val deLado: Boolean)

private fun medidaFilas(n: Int) = MedidaCartel(RELLENO + 48f * 2 + ANCHO_NOMBRE, 8f + 48f * n, false)
private fun medidaDeLado(n: Int) = MedidaCartel(RELLENO + 96f * n + 6f * (n - 1), 8f + 14f + 48f, true)

/** La forma del cartel para [n] letras: la que entre en el bloque; si ninguna, la que menos se sale. */
fun medidaCartel(n: Int, anchoBloque: Float, altoBloque: Float): MedidaCartel {
    val filas = medidaFilas(n)
    if (n < 2) return filas
    val lado = medidaDeLado(n)
    fun entra(m: MedidaCartel) = m.ancho <= anchoBloque && m.alto <= altoBloque
    fun sobra(m: MedidaCartel) = maxOf(0f, m.ancho - anchoBloque) + maxOf(0f, m.alto - altoBloque)
    return when {
        entra(lado) -> lado
        entra(filas) -> filas
        sobra(lado) <= sobra(filas) -> lado
        else -> filas
    }
}

/** Un rectángulo en dp (para acomodar carteles). */
class RectDp(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun seEncima(o: RectDp) = x < o.x + o.w - 0.5f && o.x < x + w - 0.5f && y < o.y + o.h - 0.5f && o.y < y + h - 0.5f
}

/**
 * Ubica carteles de tamaño ([RectDp.w] x [RectDp.h]) con el centro lo más cerca posible de [centros], siempre
 * adentro del área ([ancho] x [alto]) y sin pisarse entre sí si se puede. Devuelve la esquina de arriba a la izquierda.
 */
fun ubicarCarteles(centros: List<Pair<Float, Float>>, tamanos: List<Pair<Float, Float>>, ancho: Float, alto: Float): List<RectDp> {
    val colocados = ArrayList<RectDp>()
    centros.forEachIndexed { i, (cx, cy) ->
        val (w, h) = tamanos[i]
        fun fijar(x: Float, y: Float) = RectDp(x.entre(0f, ancho - w), y.entre(0f, alto - h), w, h)
        val ideal = fijar(cx - w / 2f, cy - h / 2f)
        val candidatos = ArrayList<RectDp>()
        candidatos.add(ideal)
        colocados.forEach { r ->
            candidatos.add(fijar(r.x + r.w + 4f, ideal.y))
            candidatos.add(fijar(r.x - w - 4f, ideal.y))
            candidatos.add(fijar(ideal.x, r.y + r.h + 4f))
            candidatos.add(fijar(ideal.x, r.y - h - 4f))
        }
        val libre = candidatos.filter { c -> colocados.none { it.seEncima(c) } }
            .minByOrNull { (it.x - ideal.x) * (it.x - ideal.x) + (it.y - ideal.y) * (it.y - ideal.y) }
        colocados.add(libre ?: ideal)
    }
    return colocados
}

/**
 * Cartel con − y + para cambiar el tamaño de la letra de un bloque. Se dibuja encima de todo (también de las
 * esquinas de estirar) y cada botón tiene su zona de toque de 48 dp. Con el control remoto ([tv]) solo existe
 * en el paso "letra": el foco entra a los botones, ‹ › eligen uno, OK aprieta, OK largo o Atrás vuelve al bloque.
 */
@Composable
fun CartelLetras(
    bloque: Bloque,
    letras: List<Letra>,
    medida: MedidaCartel,
    onCambiar: (Letra, Float) -> Unit,
    tv: Boolean,
    estado: EstadoEdicion,
    focoMarco: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val focos = remember(letras) { List(letras.size * 2) { FocusRequester() } }
    var tuvoFoco by remember { mutableStateOf(false) }
    var conFoco by remember { mutableStateOf(false) }
    // Pasar el foco de un botón a otro del cartel pasa un instante por "sin foco": no se sale del paso al instante,
    // se espera un momento y solo se sale si el foco de verdad no volvió
    var sinFoco by remember { mutableStateOf(false) }
    LaunchedEffect(sinFoco) {
        if (!sinFoco) return@LaunchedEffect
        delay(300)
        if (!conFoco && estado.modo == MODO_LETRA && estado.bloque == bloque) estado.modo = MODO_NADA
        sinFoco = false
    }
    val largo = remember { booleanArrayOf(false) }

    if (tv) {
        // Al aparecer, el foco entra al primer botón (si todavía no está armado, se reintenta un ratito)
        LaunchedEffect(bloque) {
            estado.boton = 0
            repeat(20) {
                if (conFoco) return@LaunchedEffect
                runCatching { focos[0].requestFocus() }
                delay(60)
            }
        }
    }

    fun volver() {
        runCatching { focoMarco.requestFocus() }
        estado.modo = MODO_NADA
    }

    fun irA(i: Int) {
        val destino = i.coerceIn(0, focos.size - 1)
        estado.boton = destino
        runCatching { focos[destino].requestFocus() }
    }

    val teclas = if (tv) {
        Modifier.onPreviewKeyEvent { ev ->
            val esOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
            when {
                ev.key == Key.Back || ev.key == Key.Escape -> {
                    if (ev.type == KeyEventType.KeyDown) volver()
                    true
                }
                esOk && ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount >= 1 -> {
                    // OK mantenido: sale del paso (y el OK que sigue cayendo no aprieta nada)
                    if (!largo[0]) {
                        largo[0] = true
                        volver()
                    }
                    true
                }
                esOk && ev.type == KeyEventType.KeyUp && largo[0] -> {
                    largo[0] = false
                    true
                }
                esOk -> false
                ev.type != KeyEventType.KeyDown -> false
                ev.key == Key.DirectionLeft || ev.key == Key.DirectionUp -> { irA(estado.boton - 1); true }
                ev.key == Key.DirectionRight || ev.key == Key.DirectionDown -> { irA(estado.boton + 1); true }
                else -> false
            }
        }
    } else Modifier

    val forma = RoundedCornerShape(10.dp)
    val base = modifier.size(medida.ancho.dp, medida.alto.dp)
        .then(teclas)
        .onFocusChanged {
            conFoco = it.hasFocus
            if (it.hasFocus) {
                tuvoFoco = true
                sinFoco = false
            } else if (tuvoFoco && estado.modo == MODO_LETRA && estado.bloque == bloque) sinFoco = true
        }
        .clip(forma)
        .background(Retro.barra.copy(alpha = 0.94f))
        .border(1.5.dp, Color(0xFFE6E6E6), forma)
        .padding(horizontal = 6.dp, vertical = 4.dp)

    if (!medida.deLado) {
        Column(base, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            letras.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonMini("−", "Achicar ${l.titulo}", focos[i * 2], { if (it) estado.boton = i * 2 }) { onCambiar(l, -0.1f) }
                    Text(
                        l.titulo, color = Retro.texto, fontSize = sp(12f), maxLines = 1, textAlign = TextAlign.Center,
                        modifier = Modifier.width(ANCHO_NOMBRE.dp),
                    )
                    BotonMini("+", "Agrandar ${l.titulo}", focos[i * 2 + 1], { if (it) estado.boton = i * 2 + 1 }) { onCambiar(l, 0.1f) }
                }
            }
        }
    } else {
        Row(base, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            letras.forEachIndexed { i, l ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l.titulo, color = Retro.texto, fontSize = sp(11f), maxLines = 1, modifier = Modifier.height(14.dp))
                    Row {
                        BotonMini("−", "Achicar ${l.titulo}", focos[i * 2], { if (it) estado.boton = i * 2 }) { onCambiar(l, -0.1f) }
                        BotonMini("+", "Agrandar ${l.titulo}", focos[i * 2 + 1], { if (it) estado.boton = i * 2 + 1 }) { onCambiar(l, 0.1f) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotonMini(
    texto: String,
    descripcion: String,
    foco: FocusRequester,
    alEnfocar: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(BOTON).focusRequester(foco).onFocusChanged { alEnfocar(it.hasFocus) }
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = descripcion },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Retro.boton), contentAlignment = Alignment.Center) {
            Text(texto, color = Color.White, fontSize = sp(22f), fontWeight = FontWeight.Bold)
        }
    }
}
