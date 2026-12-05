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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import uy.adrian.miradio.audio.Reproductor
import kotlin.math.atan2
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
        val densidad = LocalDensity.current
        val letra = (12 * escala).coerceAtLeast(9f)
        val altoTexto = with(densidad) { (letra * 1.5f).sp.toDp() }
        val lado = minOf(maxWidth, maxHeight - altoTexto - 4.dp).coerceAtLeast(40.dp)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Canvas(
                Modifier
                    .size(lado)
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
                        fun angulo(p: Offset) =
                            Math.toDegrees(atan2((p.y - centro.y).toDouble(), (p.x - centro.x).toDouble())).toFloat()
                        awaitEachGesture {
                            val abajo = awaitFirstDown(requireUnconsumed = false)
                            var previo = angulo(abajo.position)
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
                                val a = angulo(p)
                                // Cerca del centro el ángulo salta mucho: no contar ahí
                                if (hypot(p.x - centro.x, p.y - centro.y) > minOf(size.width, size.height) * 0.12f) {
                                    var d = a - previo
                                    if (d > 180f) d -= 360f
                                    if (d < -180f) d += 360f
                                    acumulado += d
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
                    },
            ) {
                dibujarPerillaVolumen(volumen, maximo, quiereSonar, error, tipo, medidor)
            }
            Text(
                "VOLUMEN", color = Retro.escala, fontSize = letra.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (letra * 0.12f).sp, maxLines = 1,
            )
        }
    }
}

private fun DrawScope.dibujarPerillaVolumen(
    volumen: Int,
    maximo: Int,
    quiereSonar: Boolean,
    error: Boolean,
    tipo: TipoPerilla,
    medidor: TextMeasurer,
) {
    val c = center
    val r = size.minDimension / 2f
    val fraccion = volumen.toFloat() / maximo
    val giro = ARCO_INICIO + ARCO_BARRIDO * fraccion

    // Rayitas del recorrido: se iluminan desde el mínimo hasta el volumen actual
    val rayitas = 28
    anilloRayitas(rayitas, ARCO_INICIO, ARCO_BARRIDO, 9, cerrado = false) { k, _ ->
        volumen > 0 && k.toFloat() / (rayitas - 1) <= fraccion + 1e-4f
    }
    // MIN y MAX en el hueco de abajo, al lado de cada punta del recorrido
    val letraRotulo = (r * 0.12f).coerceIn(7.dp.toPx(), 12.dp.toPx())
    rotulo(medidor, "MIN", punto(c, ARCO_INICIO - 22f, r * 0.90f), letraRotulo)
    rotulo(medidor, "MAX", punto(c, ARCO_INICIO + ARCO_BARRIDO + 22f, r * 0.90f), letraRotulo)

    if (tipo == TipoPerilla.METAL) {
        perillaMetal(giro)
        // Ícono oscuro y grabado en el metal (con un filo claro abajo, como hundido). Del tamaño justo para
        // leer play o pausa de reojo sin tocar la marca, que arranca en 0,30 de la cara.
        val t = r * CARA * 0.27f
        val oscuro = if (error) Retro.aguja else Color(0xFF2B2E31)
        iconoCentro(c + Offset(0f, 1.dp.toPx()), t, Color.White.copy(alpha = 0.35f), quiereSonar, error)
        iconoCentro(c, t, oscuro.copy(alpha = 0.85f), quiereSonar, error)
        return
    }

    // Clásica: arco de color, cuerpo oscuro con estrías y el ícono claro en el medio
    val radioArco = r * 0.74f
    val grosor = (r * 0.06f).coerceAtLeast(3.dp.toPx())
    val arcoTopLeft = Offset(c.x - radioArco, c.y - radioArco)
    val arcoSize = Size(radioArco * 2, radioArco * 2)
    drawArc(
        Retro.marcoOscuro, ARCO_INICIO, ARCO_BARRIDO, false, arcoTopLeft, arcoSize,
        style = Stroke(grosor, cap = StrokeCap.Round),
    )
    if (fraccion > 0f) {
        drawArc(
            Retro.acentoTema, ARCO_INICIO, ARCO_BARRIDO * fraccion, false, arcoTopLeft, arcoSize,
            style = Stroke(grosor, cap = StrokeCap.Round),
        )
    }
    val rCuerpo = r * 0.62f
    drawCircle(Color.Black.copy(alpha = 0.45f), rCuerpo * 1.04f, c + Offset(0f, 2.dp.toPx()))
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFF5A5A5A), Color(0xFF2C2C2C)),
            center = c + Offset(-rCuerpo * 0.3f, -rCuerpo * 0.35f), radius = rCuerpo * 1.5f,
        ),
        rCuerpo, c,
    )
    for (e in 0 until 32) {
        val ang = giro + e * (360f / 32)
        drawLine(Color(0xFF1E1E1E), punto(c, ang, rCuerpo * 0.88f), punto(c, ang, rCuerpo), 1.5.dp.toPx())
    }
    drawCircle(Color(0xFF333333), rCuerpo * 0.80f, c)
    // Marquita que gira con el volumen, del color fuerte del tema
    drawLine(
        Retro.aguja, punto(c, giro, rCuerpo * 0.56f), punto(c, giro, rCuerpo * 0.97f),
        (r * 0.05f).coerceAtLeast(2.5.dp.toPx()), cap = StrokeCap.Round,
    )
    iconoCentro(c, rCuerpo * 0.36f, if (error) Retro.acento else Retro.texto, quiereSonar, error)
}

/** Pausa, play o reintentar, de tamaño [t], centrado en [c]. */
private fun DrawScope.iconoCentro(c: Offset, t: Float, color: Color, quiereSonar: Boolean, error: Boolean) {
    when {
        error -> {
            val rr = t * 0.85f
            drawArc(
                color, -60f, 290f, false, Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2),
                style = Stroke(t * 0.28f, cap = StrokeCap.Round),
            )
            // Puntita de flecha al final del arco
            val fin = punto(c, -60f, rr)
            val flecha = Path().apply {
                moveTo(fin.x - t * 0.45f, fin.y - t * 0.10f)
                lineTo(fin.x + t * 0.30f, fin.y - t * 0.30f)
                lineTo(fin.x + t * 0.10f, fin.y + t * 0.45f)
                close()
            }
            drawPath(flecha, color)
        }
        quiereSonar -> {
            val anchoBarra = t * 0.38f
            drawRect(color, Offset(c.x - t * 0.55f, c.y - t * 0.75f), Size(anchoBarra, t * 1.5f))
            drawRect(color, Offset(c.x + t * 0.55f - anchoBarra, c.y - t * 0.75f), Size(anchoBarra, t * 1.5f))
        }
        else -> {
            val play = Path().apply {
                moveTo(c.x - t * 0.45f, c.y - t * 0.8f)
                lineTo(c.x + t * 0.8f, c.y)
                lineTo(c.x - t * 0.45f, c.y + t * 0.8f)
                close()
            }
            drawPath(play, color)
        }
    }
}
