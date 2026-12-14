package uy.adrian.miradio.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import uy.adrian.miradio.audio.Reproductor
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Donde empieza el arco (abajo a la izquierda) y cuánto abarca, en grados de pantalla. */
private const val ARCO_INICIO = 135f
private const val ARCO_BARRIDO = 270f

/**
 * Perilla de volumen: arco de color con el volumen del teléfono, girarla con el dedo lo cambia
 * de a pasos y tocarla pone pausa o reproduce. En el centro, pausa / play / reintentar.
 */
@Composable
fun PerillaVolumen(
    player: Player?,
    quiereSonar: Boolean,
    error: Boolean,
    modifier: Modifier = Modifier,
    escala: Float = 1f,
    tipo: TipoPerilla = TipoPerilla.METAL,
) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val maximo = remember { (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1) }
    var volumen by remember { mutableIntStateOf(audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) }
    val reproductor by rememberUpdatedState(player)
    val volumenActual by rememberUpdatedState(volumen)

    fun leer() {
        volumen = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: volumen
    }
    fun poner(v: Int) {
        val nuevo = v.coerceIn(0, maximo)
        // Sin mostrar el panel del sistema; en "no molestar" algunos teléfonos no dejan
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, nuevo, 0) }
        leer()
    }

    // Si cambia con los botones del teléfono o desde otro lado, que se vea
    DisposableEffect(context) {
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) = leer()
        }
        val observador = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = leer()
        }
        ContextCompat.registerReceiver(
            context, receptor, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED,
        )
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observador)
        leer()
        onDispose {
            runCatching { context.unregisterReceiver(receptor) }
            context.contentResolver.unregisterContentObserver(observador)
        }
    }

    val porcentaje = (volumen * 100f / maximo).roundToInt()
    val accion = when {
        error -> "reintentar"
        quiereSonar -> "pausar"
        else -> "reproducir"
    }

    val medidor = rememberTextMeasurer()

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val medidas = medidasPerilla(medidor, "VOLUMEN", escala)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Spacer(
                Modifier
                    .size(medidas.lado)
                    .semantics {
                        contentDescription = "Volumen $porcentaje por ciento. Tocá para $accion"
                        role = Role.Button
                        progressBarRangeInfo = ProgressBarRangeInfo(volumen.toFloat(), 0f..maximo.toFloat(), maximo - 1)
                        onClick { Reproductor.playPausa(context, reproductor); true }
                        setProgress { v -> poner(v.roundToInt()); true }
                    }
                    .pointerInput(maximo) {
                        val centro = Offset(size.width / 2f, size.height / 2f)
                        val gradosPorPaso = ARCO_BARRIDO / maximo
                        awaitEachGesture {
                            val abajo = awaitFirstDown(requireUnconsumed = false)
                            var previo = anguloDesde(centro, abajo.position)
                            var acumulado = 0f
                            var girando = false
                            var recorrido = 0f
                            val base = volumenActual
                            var pasosDados = 0
                            while (true) {
                                val evento = awaitPointerEvent()
                                val cambio = evento.changes.firstOrNull { it.id == abajo.id } ?: break
                                if (!cambio.pressed) {
                                    cambio.consume()
                                    if (!girando) Reproductor.playPausa(context, reproductor)
                                    break
                                }
                                recorrido += cambio.positionChange().getDistance()
                                if (!girando && recorrido > viewConfiguration.touchSlop) girando = true
                                val p = cambio.position
                                val a = anguloDesde(centro, p)
                                // Cerca del centro el ángulo salta mucho: no contar ahí
                                if (hypot(p.x - centro.x, p.y - centro.y) > minOf(size.width, size.height) * 0.12f) {
                                    acumulado += diferenciaCorta(a - previo)
                                }
                                previo = a
                                if (girando) {
                                    cambio.consume()
                                    val pasos = (acumulado / gradosPorPaso).toInt()
                                    if (pasos != pasosDados) {
                                        pasosDados = pasos
                                        poner(base + pasos)
                                    }
                                }
                            }
                        }
                    }
                    .drawWithCache {
                        // Lo fijo se arma una vez (por tamaño, tema y estado del ícono); en cada cuadro solo se lee el volumen
                        val dibujo = prepararPerillaVolumen(maximo, quiereSonar, error, tipo, medidor)
                        onDrawBehind { dibujo(volumen) }
                    },
            )
            if (medidas.conRotulo) RotuloPerilla("VOLUMEN", medidas.letra)
        }
    }
}

/**
 * Arma lo fijo de la perilla de volumen (anillo de rayitas, MIN / MAX medidos, pinceles, íconos) y
 * devuelve la función que dibuja un cuadro a partir del volumen actual.
 */
private fun CacheDrawScope.prepararPerillaVolumen(
    maximo: Int,
    quiereSonar: Boolean,
    error: Boolean,
    tipo: TipoPerilla,
    medidor: TextMeasurer,
): DrawScope.(volumen: Int) -> Unit {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = minOf(size.width, size.height) / 2f

    // Rayitas del recorrido: se iluminan desde el mínimo hasta el volumen actual
    val rayitas = 28
    val anillo = prepararAnillo(rayitas, ARCO_INICIO, ARCO_BARRIDO, 9, cerrado = false)
    // MIN y MAX en el hueco de abajo, al lado de cada punta del recorrido
    val letraRotulo = (r * 0.12f).coerceIn(7.dp.toPx(), 12.dp.toPx())
    val rotuloMin = prepararRotulo(medidor, "MIN", punto(c, ARCO_INICIO - 22f, r * 0.90f), letraRotulo)
    val rotuloMax = prepararRotulo(medidor, "MAX", punto(c, ARCO_INICIO + ARCO_BARRIDO + 22f, r * 0.90f), letraRotulo)

    if (tipo == TipoPerilla.METAL) {
        val metal = prepararPerillaMetal()
        // Ícono oscuro y grabado en el metal (con un filo claro abajo, como hundido). Del tamaño justo para
        // leer play o pausa de reojo sin tocar la marca, que arranca en 0,30 de la cara.
        val t = r * CARA * 0.27f
        val oscuro = if (error) Retro.aguja else Color(0xFF2B2E31)
        val filo = IconoCentro(c + Offset(0f, 1.dp.toPx()), t, quiereSonar, error)
        val grabado = IconoCentro(c, t, quiereSonar, error)
        val colorFilo = Color.White.copy(alpha = 0.35f)
        val colorGrabado = oscuro.copy(alpha = 0.85f)
        return { volumen ->
            val fraccion = volumen.toFloat() / maximo
            anillo.dibujar(this) { k, _ -> volumen > 0 && k.toFloat() / (rayitas - 1) <= fraccion + 1e-4f }
            rotuloMin.dibujar(this)
            rotuloMax.dibujar(this)
            metal(ARCO_INICIO + ARCO_BARRIDO * fraccion)
            filo.dibujar(this, colorFilo)
            grabado.dibujar(this, colorGrabado)
        }
    }

    // Clásica: arco de color, cuerpo oscuro con estrías y el ícono claro en el medio
    val radioArco = r * 0.74f
    val grosor = (r * 0.06f).coerceAtLeast(3.dp.toPx())
    val arcoTopLeft = Offset(c.x - radioArco, c.y - radioArco)
    val arcoSize = Size(radioArco * 2, radioArco * 2)
    val trazoArco = Stroke(grosor, cap = StrokeCap.Round)
    val colorFondoArco = Retro.marcoOscuro
    val colorArco = Retro.acentoTema
    val rCuerpo = r * 0.62f
    val sombraCuerpo = Color.Black.copy(alpha = 0.45f)
    val centroSombra = c + Offset(0f, 2.dp.toPx())
    val cuerpo = Brush.radialGradient(
        listOf(Color(0xFF5A5A5A), Color(0xFF2C2C2C)),
        center = c + Offset(-rCuerpo * 0.3f, -rCuerpo * 0.35f), radius = rCuerpo * 1.5f,
    )
    val colorEstria = Color(0xFF1E1E1E)
    val anchoEstria = 1.5.dp.toPx()
    val centroTapa = Color(0xFF333333)
    val colorMarca = Retro.aguja
    val anchoMarca = (r * 0.05f).coerceAtLeast(2.5.dp.toPx())
    val icono = IconoCentro(c, rCuerpo * 0.36f, quiereSonar, error)
    val colorIcono = if (error) Retro.acento else Retro.texto
    return { volumen ->
        val fraccion = volumen.toFloat() / maximo
        val giro = ARCO_INICIO + ARCO_BARRIDO * fraccion
        anillo.dibujar(this) { k, _ -> volumen > 0 && k.toFloat() / (rayitas - 1) <= fraccion + 1e-4f }
        rotuloMin.dibujar(this)
        rotuloMax.dibujar(this)

        drawArc(colorFondoArco, ARCO_INICIO, ARCO_BARRIDO, false, arcoTopLeft, arcoSize, style = trazoArco)
        if (fraccion > 0f) {
            drawArc(colorArco, ARCO_INICIO, ARCO_BARRIDO * fraccion, false, arcoTopLeft, arcoSize, style = trazoArco)
        }
        drawCircle(sombraCuerpo, rCuerpo * 1.04f, centroSombra)
        drawCircle(cuerpo, rCuerpo, c)
        for (e in 0 until 32) {
            val ang = giro + e * (360f / 32)
            drawLine(colorEstria, punto(c, ang, rCuerpo * 0.88f), punto(c, ang, rCuerpo), anchoEstria)
        }
        drawCircle(centroTapa, rCuerpo * 0.80f, c)
        // Marquita que gira con el volumen, del color fuerte del tema
        drawLine(colorMarca, punto(c, giro, rCuerpo * 0.56f), punto(c, giro, rCuerpo * 0.97f), anchoMarca, cap = StrokeCap.Round)
        icono.dibujar(this, colorIcono)
    }
}

/** Pausa, play o reintentar, de tamaño [t], centrado en [c]. Las formas se arman una vez; [dibujar] pone el color. */
private class IconoCentro(private val c: Offset, private val t: Float, quiereSonar: Boolean, error: Boolean) {
    private val forma = when {
        error -> 0
        quiereSonar -> 1
        else -> 2
    }

    // Reintentar: arco casi completo con una puntita de flecha al final
    private val radioArco = t * 0.85f
    private val arcoTopLeft = Offset(c.x - radioArco, c.y - radioArco)
    private val arcoSize = Size(radioArco * 2, radioArco * 2)
    private val trazoArco = Stroke(t * 0.28f, cap = StrokeCap.Round)
    private val flecha: Path? = if (forma == 0) {
        val fin = punto(c, -60f, radioArco)
        Path().apply {
            moveTo(fin.x - t * 0.45f, fin.y - t * 0.10f)
            lineTo(fin.x + t * 0.30f, fin.y - t * 0.30f)
            lineTo(fin.x + t * 0.10f, fin.y + t * 0.45f)
            close()
        }
    } else null

    // Pausa: dos barras
    private val anchoBarra = t * 0.38f
    private val barraIzq = Offset(c.x - t * 0.55f, c.y - t * 0.75f)
    private val barraDer = Offset(c.x + t * 0.55f - anchoBarra, c.y - t * 0.75f)
    private val tamBarra = Size(anchoBarra, t * 1.5f)

    // Play: triángulo
    private val play: Path? = if (forma == 2) {
        Path().apply {
            moveTo(c.x - t * 0.45f, c.y - t * 0.8f)
            lineTo(c.x + t * 0.8f, c.y)
            lineTo(c.x - t * 0.45f, c.y + t * 0.8f)
            close()
        }
    } else null

    fun dibujar(ds: DrawScope, color: Color) {
        when (forma) {
            0 -> {
                ds.drawArc(color, -60f, 290f, false, arcoTopLeft, arcoSize, style = trazoArco)
                ds.drawPath(flecha!!, color)
            }
            1 -> {
                ds.drawRect(color, barraIzq, tamBarra)
                ds.drawRect(color, barraDer, tamBarra)
            }
            else -> ds.drawPath(play!!, color)
        }
    }
}
