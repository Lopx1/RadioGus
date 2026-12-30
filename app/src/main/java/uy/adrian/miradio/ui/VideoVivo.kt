package uy.adrian.miradio.ui

import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.C
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import android.content.Context
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import uy.adrian.miradio.EstadoApp
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.YouTube

/** Tope de datos del video en el dial: alrededor de 480p. */
private const val VIDEO_MAX_BPS = YouTube.TOPE_VIDEO_BPS.toInt()

/**
 * El video del canal de YouTube que suena, dentro del bloque del dial (se llega deslizando hacia
 * arriba o abajo). La imagen la dibuja el reproductor del servicio en una TextureView (una
 * SurfaceView dentro del pager podía quedar tapada y se veía negro).
 */
@Composable
fun VideoVivo(player: Player?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vista = remember { TextureView(context) }
    // Proporción del video (ancho / alto); 0 = todavía no llegó el tamaño
    var proporcion by remember { mutableFloatStateOf(0f) }
    // true cuando el reproductor ya dibujó al menos un cuadro de la emisora actual
    var hayImagen by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        val p = player
        hayImagen = false
        val escucha = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                proporcion = if (videoSize.width > 0 && videoSize.height > 0) {
                    videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                } else 0f
            }

            override fun onRenderedFirstFrame() {
                hayImagen = true
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Otra emisora (o la misma vuelta a sintonizar): esperar su primer cuadro
                hayImagen = false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE) hayImagen = false
            }
        }
        if (p != null) {
            p.setVideoTextureView(vista)
            p.addListener(escucha)
            escucha.onVideoSizeChanged(p.videoSize)
        }
        onDispose {
            p?.removeListener(escucha)
            p?.clearVideoTextureView(vista)
        }
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { vista },
            modifier = if (proporcion > 0f) Modifier.aspectRatio(proporcion) else Modifier.fillMaxSize(),
        )
        if (!hayImagen) {
            // Si a los 12 s no hay primer cuadro, decir por qué (para saber qué arreglar)
            var demora by remember { mutableStateOf(false) }
            LaunchedEffect(player) {
                demora = false
                delay(12_000)
                demora = true
            }
            val detalle = if (!demora) null else {
                val tieneVideo = runCatching {
                    player?.currentTracks?.groups?.any { it.type == C.TRACK_TYPE_VIDEO } == true
                }.getOrDefault(false)
                val origen = YouTube.ultimoVideo ?: "no se pidió con video"
                if (tieneVideo) "Llega video pero no se dibuja ($origen)"
                else "La transmisión llegó sin imagen ($origen)"
            }
            Text(
                detalle ?: "Cargando el video…",
                color = Retro.textoSuave, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

/**
 * Pide los vivos de YouTube con imagen solo mientras el video está a la vista (página del dial y
 * app adelante); si no, solo audio para no gastar datos. Al cambiar, vuelve a sintonizar el canal.
 */
@Composable
fun ModoVideoDial(verVideo: Boolean, player: Player?, context: Context = LocalContext.current) {
    val aLaVista by EstadoApp.aLaVista.collectAsState()
    val quiere = verVideo && aLaVista
    val playerAhora by rememberUpdatedState(player)
    SideEffect { ControlRemoto.viendoVideo = verVideo }
    LaunchedEffect(quiere, player) {
        // Sin reproductor no se cambia nada: al conectarse vuelve a pasar por acá
        ponerVideo(context, player ?: return@LaunchedEffect, quiere)
    }
    // Al ir a Ajustes o a Emisoras el dial deja de estar
    DisposableEffect(Unit) {
        onDispose {
            ControlRemoto.viendoVideo = false
            sacarVideo(context, playerAhora)
        }
    }
}

/** Si estaba bajando el vivo con imagen, sigue solo con el audio. */
fun sacarVideo(context: Context, player: Player?) {
    if (YouTube.conVideo && player != null) ponerVideo(context, player, false)
}

private fun ponerVideo(context: Context, p: Player, quiere: Boolean) {
    // El tope se aplica siempre: el servicio puede haberse recreado sin él
    runCatching {
        val b = p.trackSelectionParameters.buildUpon()
        if (quiere) b.setMaxVideoBitrate(VIDEO_MAX_BPS).setMaxVideoSize(854, 480)
        else b.setMaxVideoBitrate(Int.MAX_VALUE).setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
        p.trackSelectionParameters = b.build()
    }
    if (YouTube.conVideo == quiere) return
    YouTube.conVideo = quiere
    val e = Repositorio.actual.value
    if (p.playWhenReady && e != null && YouTube.esYT(e)) Reproductor.tocar(context, p, e)
}
