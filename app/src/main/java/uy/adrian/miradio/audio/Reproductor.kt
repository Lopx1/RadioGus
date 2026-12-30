package uy.adrian.miradio.audio

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import uy.adrian.miradio.PlaybackService
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Red
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.VigiaVivos

/** Lo que hacen los botones de la radio. */
object Reproductor {
    private const val ENTRE_SALTOS_MS = 200L

    fun tocar(context: Context, player: Player?, e: Emisora) {
        if (!e.tieneSenal) {
            Repositorio.marcarActual(e, null)
            apagar(player)
            return
        }
        val item = armarItem(context, e) ?: return
        player?.run {
            setMediaItem(item)
            prepare()
            play()
        }
        e.rbUuid?.let { Repositorio.registrarClic(it) }
    }

    /** Apaga de verdad: solo con stop() el player sigue "queriendo sonar" y la reconexión lo vuelve a prender. */
    fun apagar(player: Player?) {
        player?.pause()
        player?.stop()
    }

    /** El MediaItem de una radio (con sus transmisiones de repuesto), y la marca como la actual. */
    fun armarItem(context: Context, e: Emisora): MediaItem? {
        if (!e.tieneSenal) return null
        val streams = Repositorio.ordenarStreams(e, Red.esMedida(context))
        val principal = streams.first()
        Repositorio.marcarActual(e, principal)

        val extras = Bundle().apply {
            putStringArrayList(
                PlaybackService.EXTRA_ALTERNATIVAS,
                ArrayList(streams.drop(1).map { it.url }),
            )
        }
        val metadata = MediaMetadata.Builder()
            // Título = la radio: si no, la tele y Android muestran "Desconocido" (lo que suena llega aparte)
            .setTitle(e.nombre)
            .setDisplayTitle(e.nombre)
            .setStation(e.nombre)
            .setArtist(e.nombre)
            .setAlbumTitle(e.etiqueta())
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(extras)
            .build()
        val pedido = MediaItem.RequestMetadata.Builder()
            .setMediaUri(Uri.parse(principal.url))
            .setExtras(Bundle().apply { putBoolean(PlaybackService.EXTRA_HLS, principal.hls) })
            .build()
        return MediaItem.Builder()
            .setMediaId(e.id)
            .setUri(principal.url)
            .apply { if (principal.hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .setMediaMetadata(metadata)
            .setRequestMetadata(pedido)
            .build()
    }

    fun playPausa(context: Context, player: Player?) {
        val p = player ?: return
        val actual = Repositorio.actual.value
        when {
            // Si se está reconectando solo (estática de fondo), el botón es pausa: corta todo
            Repositorio.reconectando.value && p.playWhenReady -> p.pause()
            // Si falló la conexión, volver a probar desde cero (con todas las transmisiones)
            p.playerError != null || p.mediaItemCount == 0 || p.currentMediaItem?.mediaId != actual?.id ->
                actual?.let { tocar(context, p, it) }
            p.playWhenReady -> p.pause()
            else -> {
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                p.play()
            }
        }
    }

    private var ultimoSalto = Long.MIN_VALUE / 2

    /** Siguiente/anterior radio con señal en la banda que se está viendo. */
    fun saltar(context: Context, player: Player?, paso: Int) {
        // Una tecla mantenida se repite unas 20 veces por segundo, y cada salto abre una conexión
        val ahora = SystemClock.elapsedRealtime()
        if (ahora - ultimoSalto < ENTRE_SALTOS_MS) return
        ultimoSalto = ahora
        val banda = Repositorio.banda.value
        val todas = Repositorio.deBanda(banda).filter { it.tieneSenal }
        if (todas.isEmpty()) return
        if (banda != Banda.YT) {
            val i = todas.indexOfFirst { it.id == Repositorio.actual.value?.id }
            val sig = if (i < 0) (if (paso > 0) 0 else todas.lastIndex)
            else (i + paso + todas.size) % todas.size
            tocar(context, player, todas[sig])
            return
        }
        // Canales de YouTube: se saltean los que no están en vivo; si ninguno está, no se hace nada
        val vivos = VigiaVivos.enVivo.value
        if (todas.none { it.id in vivos }) return
        val i = todas.indexOfFirst { it.id == Repositorio.actual.value?.id }
        var k = if (i < 0) (if (paso > 0) -1 else todas.size) else i
        repeat(todas.size) {
            k = ((k + paso) % todas.size + todas.size) % todas.size
            if (todas[k].id in vivos && k != i) {
                tocar(context, player, todas[k])
                return
            }
        }
    }

    fun volumen(context: Context, subir: Boolean) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        am.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (subir) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI,
        )
    }
}

/**
 * Radio FM "de verdad" (sin internet). Android no deja que otras apps usen el chip de FM,
 * así que abrimos la app de radio que trae el teléfono, si la trae.
 * Usa los auriculares con cable como antena.
 */
object RadioFmTelefono {
    private val paquetes = listOf(
        "com.sec.android.app.fm",        // Samsung
        "com.samsung.android.app.fm",
        "com.android.fmradio",
        "com.caf.fmradio",
        "com.miui.fm",                   // Xiaomi
        "com.motorola.fmplayer",
        "com.huawei.android.FMRadio",
        "com.lge.fmradio",
        "com.sonyericsson.fmradio",
    )

    fun abrir(context: Context): Boolean {
        for (p in paquetes) {
            val intent = context.packageManager.getLaunchIntentForPackage(p) ?: continue
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        return false
    }
}
