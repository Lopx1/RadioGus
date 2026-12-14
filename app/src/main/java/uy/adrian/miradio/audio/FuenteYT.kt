package uy.adrian.miradio.audio

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import uy.adrian.miradio.data.YouTube
import java.io.IOException

/**
 * Fuente de datos que entiende "yt://<canalId>": al cargar, la cambia por la URL real del vivo
 * (lista HLS de solo audio). La pregunta a YouTube es bloqueante, pero corre en el hilo de carga
 * del reproductor. Las URL resueltas se guardan 30 min (ver YouTube.resolverVivo).
 *
 * Si una URL ya resuelta falla con error HTTP (403/410: venció la firma), se olvida, se pide
 * otra y se prueba una vez más. Si el canal no está en vivo, la carga tira NoEstaEnVivo
 * (FileNotFoundException: el reproductor no reintenta y marca error; Transmision decide).
 *
 * Las demás URL (radios comunes, segmentos HLS) pasan sin cambios.
 */
@UnstableApi
object FuenteYT {

    fun envolver(upstream: DataSource.Factory): DataSource.Factory =
        ResolvingDataSource.Factory(ConReintentoFactory(upstream), Resolutor)

    private object Resolutor : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
            val canal = YouTube.canalDeUrl(dataSpec.uri.toString()) ?: return dataSpec
            return dataSpec.withUri(Uri.parse(YouTube.resolverVivo(canal)))
        }
    }

    private class ConReintentoFactory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = ConReintento(upstream.createDataSource())
    }

    /** Si falla la URL resuelta de un vivo, la vuelve a pedir a YouTube y prueba una vez más. */
    private class ConReintento(private val de: DataSource) : DataSource {
        override fun addTransferListener(transferListener: TransferListener) =
            de.addTransferListener(transferListener)

        /** De dónde se está leyendo ahora: la red ([de]) o el maestro recortado en memoria. */
        private var actual: DataSource = de

        override fun open(dataSpec: DataSpec): Long {
            // Maestro HLS de un vivo con video: se sirve ya recortado al tope de datos (480p), sin red
            YouTube.maestroLocalDe(dataSpec.uri.toString())?.let { texto ->
                val local = ByteArrayDataSource(texto.toByteArray(Charsets.UTF_8))
                actual = local
                return local.open(dataSpec)
            }
            actual = de
            try {
                return de.open(dataSpec)
            } catch (e: IOException) {
                val canal = YouTube.canalDeUrlResuelta(dataSpec.uri.toString()) ?: throw e
                YouTube.olvidarVivo(canal)
                // Sin respuesta HTTP (corte de red) no vale la pena reintentar ya: lo hace el reproductor
                if (e !is HttpDataSource.InvalidResponseCodeException) throw e
                runCatching { de.close() }
                val nueva = YouTube.resolverVivo(canal, forzar = true)
                return de.open(dataSpec.withUri(Uri.parse(nueva)))
            }
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = actual.read(buffer, offset, length)
        override fun getUri(): Uri? = actual.uri
        override fun getResponseHeaders(): Map<String, List<String>> = actual.responseHeaders
        override fun close() {
            val a = actual
            actual = de
            a.close()
        }
    }
}
