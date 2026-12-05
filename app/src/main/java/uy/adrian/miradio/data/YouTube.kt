package uy.adrian.miradio.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/** Un canal de YouTube (lo que se guarda para después preguntar si está en vivo). */
data class CanalYT(val id: String, val nombre: String, val url: String, val avatar: String?)

/** Un vivo que está sonando ahora: la URL ya se puede pasar al reproductor. */
data class VivoYT(
    val videoId: String,
    val titulo: String,
    val urlAudio: String,
    val soloAudio: Boolean,
    val esHls: Boolean,
)

/**
 * Vivos de YouTube con NewPipe Extractor. Solo capa de datos: todavía no lo usa la UI.
 * Todo corre en Dispatchers.IO y los errores se registran y devuelven null / lista vacía.
 */
object YouTube {
    private const val TAG = "YouTube"
    private val servicio get() = ServiceList.YouTube

    // --- Inicialización perezosa: NewPipe.init una sola vez ---
    private val iniciado: Unit by lazy {
        NewPipe.init(DescargadorYT, Localization("es", "UY"), ContentCountry("UY"))
    }

    private fun iniciar() = iniciado

    /**
     * Acepta youtube.com/@handle, /channel/UC..., /c/..., /user/..., un video (watch, live/, shorts/)
     * o youtu.be. Si es un video devuelve el canal que lo subió.
     */
    suspend fun resolverCanal(enlace: String): CanalYT? = withContext(Dispatchers.IO) {
        try {
            iniciar()
            var url = enlace.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
            val urlCanal = when {
                servicio.channelLHFactory.acceptUrl(url) -> url
                servicio.streamLHFactory.acceptUrl(url) -> canalDeVideo(url)
                else -> null
            } ?: return@withContext null
            val info = ChannelInfo.getInfo(servicio, urlCanal)
            CanalYT(
                id = info.id,
                nombre = info.name,
                url = "https://www.youtube.com/channel/${info.id}",
                avatar = elegirImagen(info.avatars),
            )
        } catch (e: Exception) {
            registrar("resolverCanal($enlace)", e)
            null
        }
    }

    /** URL del canal dueño de un video: primero oEmbed (barato), si falla el extractor completo. */
    private fun canalDeVideo(urlVideo: String): String? {
        try {
            val oembed = "https://www.youtube.com/oembed?format=json&url=" +
                URLEncoder.encode(urlVideo, "UTF-8")
            val r = DescargadorYT.get(oembed)
            if (r.responseCode() == 200) {
                val autor = JSONObject(r.responseBody()).optString("author_url")
                if (autor.isNotBlank()) return autor
            }
        } catch (e: Exception) {
            registrar("oEmbed($urlVideo)", e)
        }
        return StreamInfo.getInfo(servicio, urlVideo).uploaderUrl
    }

    /**
     * Si el canal está transmitiendo en vivo ahora devuelve el stream; si no, null.
     * Detección barata: youtube.com/channel/<id>/live redirige (canonical) al video del vivo
     * cuando hay uno; si no hay, el canonical es el propio canal.
     */
    suspend fun vivoActual(canal: CanalYT): VivoYT? = withContext(Dispatchers.IO) {
        try {
            iniciar()
            val pagina = DescargadorYT.get("https://www.youtube.com/channel/${canal.id}/live")
            if (pagina.responseCode() != 200) return@withContext null
            val videoId = Regex("""<link rel="canonical" href="https://www\.youtube\.com/watch\?v=([\w-]{11})"""")
                .find(pagina.responseBody())?.groupValues?.get(1)
                ?: return@withContext null

            // Un vivo programado (que todavía no empezó) tira excepción acá: es "no está en vivo"
            val info = StreamInfo.getInfo(servicio, "https://www.youtube.com/watch?v=$videoId")
            if (info.streamType != StreamType.LIVE_STREAM && info.streamType != StreamType.AUDIO_LIVE_STREAM) {
                return@withContext null
            }
            elegirStream(info, videoId)
        } catch (e: Exception) {
            registrar("vivoActual(${canal.nombre})", e)
            null
        }
    }

    /** Prefiere solo audio; si no hay, la variante HLS más liviana (con video). */
    private fun elegirStream(info: StreamInfo, videoId: String): VivoYT? {
        fun vivo(url: String, soloAudio: Boolean) = VivoYT(videoId, info.name, url, soloAudio, esHls = true)

        // 1) Streams de audio que NewPipe ya entrega como HLS
        info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.HLS }
            .minByOrNull { if (it.averageBitrate > 0) it.averageBitrate else Int.MAX_VALUE }
            ?.let { return vivo(it.content, soloAudio = true) }

        // 2) Leer el manifiesto HLS maestro: pista de solo audio o la variante más chica
        val maestro = info.hlsUrl?.takeIf { it.isNotBlank() } ?: return null
        val texto = DescargadorYT.get(maestro).takeIf { it.responseCode() == 200 }?.responseBody()
            ?: return vivo(maestro, soloAudio = false)
        val hls = leerMaestroHls(texto, maestro)
        hls.audioMasLiviano()?.let { return vivo(it, soloAudio = true) }
        hls.variantes.minByOrNull { it.anchoBanda }?.let { return vivo(it.url, soloAudio = false) }
        return vivo(maestro, soloAudio = false)
    }

    /** Una variante del maestro HLS (video+audio). */
    internal data class VarianteHls(val anchoBanda: Long, val url: String, val grupoAudio: String?)

    /** Lo mínimo de un manifiesto HLS maestro: pistas de solo audio (grupo → URI) y variantes. */
    internal class MaestroHls(val audios: Map<String, String>, val variantes: List<VarianteHls>) {
        /**
         * La pista de solo audio que usa la variante más liviana (en YouTube es la itag 233,
         * HE-AAC ~48 kbps; la 234 es AAC ~128 kbps). Si no se puede saber, la primera.
         */
        fun audioMasLiviano(): String? {
            val grupo = variantes.filter { it.grupoAudio in audios }.minByOrNull { it.anchoBanda }?.grupoAudio
            return audios[grupo] ?: audios.values.firstOrNull()
        }
    }

    internal fun leerMaestroHls(texto: String, base: String): MaestroHls {
        fun atributo(linea: String, nombre: String) =
            Regex("""(?<![-A-Z])$nombre=("([^"]*)"|[^,]*)""").find(linea)?.let { m ->
                m.groupValues[2].ifEmpty { m.groupValues[1] }
            }

        val audios = linkedMapOf<String, String>()
        val variantes = mutableListOf<VarianteHls>()
        val lineas = texto.lines().map { it.trim() }
        for ((i, linea) in lineas.withIndex()) {
            when {
                linea.startsWith("#EXT-X-MEDIA:") && "TYPE=AUDIO" in linea -> {
                    val uri = atributo(linea, "URI") ?: continue
                    val grupo = atributo(linea, "GROUP-ID") ?: uri
                    audios.putIfAbsent(grupo, resolver(base, uri))
                }
                linea.startsWith("#EXT-X-STREAM-INF:") -> {
                    val bw = atributo(linea, "BANDWIDTH")?.toLongOrNull() ?: Long.MAX_VALUE
                    val uri = lineas.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                    if (uri != null) variantes += VarianteHls(bw, resolver(base, uri), atributo(linea, "AUDIO"))
                }
            }
        }
        return MaestroHls(audios, variantes)
    }

    private fun resolver(base: String, uri: String): String =
        if (uri.startsWith("http")) uri else URI(base).resolve(uri).toString()

    /** Busca solo canales (nada de videos). */
    suspend fun buscarCanales(texto: String, max: Int = 5): List<CanalYT> = withContext(Dispatchers.IO) {
        try {
            iniciar()
            val extractor = servicio.getSearchExtractor(
                texto, listOf(YoutubeSearchQueryHandlerFactory.CHANNELS), "",
            )
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<ChannelInfoItem>()
                .mapNotNull { item ->
                    val id = item.url.substringAfter("/channel/", "").substringBefore('/').substringBefore('?')
                    if (id.isEmpty()) null
                    else CanalYT(id, item.name, "https://www.youtube.com/channel/$id", elegirImagen(item.thumbnails))
                }
                .distinctBy { it.id }
                .take(max)
        } catch (e: Exception) {
            registrar("buscarCanales($texto)", e)
            emptyList()
        }
    }

    /** Un avatar chico pero nítido (YouTube manda 88, 176 y 900 px). */
    private fun elegirImagen(imagenes: List<Image>): String? {
        if (imagenes.isEmpty()) return null
        val conAlto = imagenes.filter { it.height > 0 }.sortedBy { it.height }
        val url = (conAlto.firstOrNull { it.height >= 150 } ?: conAlto.lastOrNull() ?: imagenes.first()).url
        return if (url.startsWith("//")) "https:$url" else url
    }

    private fun registrar(donde: String, e: Exception) {
        // En los tests de la PC android.util.Log no existe de verdad: se cae a println
        try {
            Log.w(TAG, "$donde: ${e.message}", e)
        } catch (_: RuntimeException) {
            println("[$TAG] $donde: $e")
        }
    }
}

/** Descargador de NewPipe con HttpURLConnection (sin dependencias extra). */
internal object DescargadorYT : Downloader() {
    private const val AGENTE = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    private const val TIEMPO_MS = 15_000

    override fun execute(request: Request): Response {
        val c = URL(request.url()).openConnection() as HttpURLConnection
        try {
            c.requestMethod = request.httpMethod()
            c.connectTimeout = TIEMPO_MS
            c.readTimeout = TIEMPO_MS
            c.instanceFollowRedirects = true
            // Cabeceras por defecto; las que manda NewPipe las reemplazan
            val cabecerasPedido = request.headers().mapKeys { it.key.lowercase() }
            if ("user-agent" !in cabecerasPedido) c.setRequestProperty("User-Agent", AGENTE)
            // Evita la pantalla de consentimiento de cookies (Europa); en UY no molesta
            if ("cookie" !in cabecerasPedido) c.setRequestProperty("Cookie", "SOCS=CAE=")
            c.setRequestProperty("Accept-Encoding", "gzip")
            for ((nombre, valores) in request.headers()) {
                valores.forEachIndexed { i, v ->
                    if (i == 0) c.setRequestProperty(nombre, v) else c.addRequestProperty(nombre, v)
                }
            }
            request.dataToSend()?.let { datos ->
                c.doOutput = true
                c.setFixedLengthStreamingMode(datos.size)
                c.outputStream.use { it.write(datos) }
            }

            val codigo = c.responseCode
            if (codigo == 429) {
                c.disconnect()
                throw ReCaptchaException("YouTube pidió captcha (429)", request.url())
            }
            val entrada: InputStream? = if (codigo >= 400) c.errorStream else c.inputStream
            val cuerpo = entrada?.let { e ->
                val flujo = if ("gzip".equals(c.contentEncoding, ignoreCase = true)) GZIPInputStream(e) else e
                flujo.use { leerTodo(it) }
            } ?: ""
            val cabeceras = c.headerFields.filterKeys { it != null }
            return Response(codigo, c.responseMessage, cabeceras, cuerpo, c.url.toString())
        } finally {
            c.disconnect()
        }
    }

    private fun leerTodo(e: InputStream): String {
        val salida = ByteArrayOutputStream()
        e.copyTo(salida)
        return salida.toString("UTF-8")
    }
}
