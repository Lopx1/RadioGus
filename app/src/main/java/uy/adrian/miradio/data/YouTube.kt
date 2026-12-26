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
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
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
    /** Si no es null, el maestro HLS ya recortado al tope de datos: se sirve en lugar de bajar urlAudio. */
    val maestroLocal: String? = null,
)

/** El canal no está en vivo. Es FileNotFoundException para que el reproductor no reintente la carga. */
class NoEstaEnVivo : FileNotFoundException("El canal no está en vivo ahora")

/**
 * Vivos de YouTube con NewPipe Extractor.
 * Las funciones suspend corren en Dispatchers.IO y los errores se registran y devuelven null / lista vacía.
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
        var url = enlace.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        val limpio = limpiarEnlaceCanal(url)
        try {
            iniciar()
            val urlCanal = when {
                servicio.channelLHFactory.acceptUrl(limpio) -> limpio
                servicio.streamLHFactory.acceptUrl(url) -> canalDeVideo(url)
                else -> null
            }
            if (urlCanal != null) {
                val info = ChannelInfo.getInfo(servicio, urlCanal)
                return@withContext CanalYT(
                    id = info.id,
                    nombre = info.name,
                    url = "https://www.youtube.com/channel/${info.id}",
                    avatar = elegirImagen(info.avatars),
                )
            }
        } catch (e: Exception) {
            registrar("resolverCanal($enlace)", e)
        }
        // Plan B: leer la página del canal (por si el extractor no entiende el enlace o YouTube cambió algo)
        try {
            if (esEnlaceDeCanal(limpio)) canalDesdePagina(limpio) else null
        } catch (e: Exception) {
            registrar("canalDesdePagina($limpio)", e)
            null
        }
    }

    /** Pestañas de un canal que se sacan del final del enlace (".../@canal/streams" → ".../@canal"). */
    private val pestanas = setOf(
        "featured", "videos", "streams", "live", "shorts", "playlists", "community",
        "about", "podcasts", "releases", "store", "posts", "search",
    )

    /**
     * Deja el enlace de un canal como lo entiende el extractor: sin "?si=..." ni otros parámetros, sin
     * "#", sin la pestaña del final y con "www.youtube.com". El de la app de YouTube viene así:
     * "https://youtube.com/@UrbanaPlayFM?si=AbCd" o "https://m.youtube.com/@UrbanaPlayFM/streams".
     * Si no es un enlace de canal (un video, por ejemplo) lo devuelve tal cual.
     */
    internal fun limpiarEnlaceCanal(url: String): String {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return url
        val h = uri.host?.lowercase() ?: return url
        if (h !in setOf("youtube.com", "www.youtube.com", "m.youtube.com")) return url
        val partes = (uri.rawPath ?: "").split('/').filter { it.isNotEmpty() }
        if (partes.isEmpty()) return url
        val largo = when {
            partes[0].startsWith("@") -> 1
            partes[0] in setOf("channel", "c", "user") && partes.size >= 2 -> 2
            else -> return url
        }
        val resto = partes.drop(largo)
        if (resto.isNotEmpty() && resto[0].lowercase() !in pestanas) return url
        return "https://www.youtube.com/" + partes.take(largo).joinToString("/")
    }

    private fun esEnlaceDeCanal(url: String): Boolean {
        val ruta = runCatching { URI(url).path }.getOrNull().orEmpty()
        return ruta.startsWith("/@") || ruta.startsWith("/channel/") || ruta.startsWith("/c/") || ruta.startsWith("/user/")
    }

    private val reIdCanal = Regex(""""(?:externalId|channelId|browseId)"\s*:\s*"(UC[\w-]{22})"""")
    private val reCanonical = Regex("""<link rel="canonical" href="https://www\.youtube\.com/channel/(UC[\w-]{22})"""")
    private val reTitulo = Regex("""<meta property="og:title" content="([^"]*)"""")
    private val reImagen = Regex("""<meta property="og:image" content="([^"]*)"""")

    /** Canal leyendo la página: el id sale del enlace canónico o de los datos de la página. */
    private fun canalDesdePagina(urlCanal: String): CanalYT? {
        val r = DescargadorYT.get(urlCanal)
        if (r.responseCode() != 200) return null
        val html = r.responseBody()
        val id = reCanonical.find(html)?.groupValues?.get(1)
            ?: reIdCanal.find(html)?.groupValues?.get(1)
            ?: return null
        val nombre = reTitulo.find(html)?.groupValues?.get(1)?.let { desescapar(it) }
            ?.takeIf { it.isNotBlank() }
            ?: URI(urlCanal).path.trim('/').removePrefix("@")
        val avatar = reImagen.find(html)?.groupValues?.get(1)?.let { desescapar(it) }?.takeIf { it.isNotBlank() }
        return CanalYT(id, nombre, "https://www.youtube.com/channel/$id", avatar)
    }

    private fun desescapar(t: String): String = t
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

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
            buscarVivo(canal.id)
        } catch (e: Exception) {
            registrar("vivoActual(${canal.nombre})", e)
            null
        }
    }

    /**
     * Bloqueante. null si el canal no está en vivo. Tira excepción si no se pudo saber (sin red,
     * captcha, error de YouTube): así se distingue "no está en vivo" de "no sé".
     */
    private fun buscarVivo(canalId: String, video: Boolean = false): VivoYT? {
        val (info, videoId) = infoDelVivo(canalId) ?: return null
        return if (video) elegirConVideo(info, videoId) ?: elegirStream(info, videoId) else elegirStream(info, videoId)
    }

    /**
     * Lo del video en vivo del canal, o null si seguro no hay vivo ahora. Si no se puede saber
     * (sin red, captcha, YouTube con error de servidor, cambio en la página) tira excepción:
     * IOException, ReCaptchaException u otra. Solo "contenido no disponible" (vivo programado que
     * no empezó, privado, etc.) cuenta como "no está en vivo".
     */
    private fun infoDelVivo(canalId: String): Pair<StreamInfo, String>? {
        iniciar()
        val pagina = DescargadorYT.get("https://www.youtube.com/channel/$canalId/live")
        val codigo = pagina.responseCode()
        // 5xx (o 429, aunque el descargador ya lo convierte en captcha): YouTube falló, no se sabe
        if (codigo >= 500 || codigo == 429) throw IOException("YouTube respondió $codigo")
        if (codigo != 200) return null
        val videoId = Regex("""<link rel="canonical" href="https://www\.youtube\.com/watch\?v=([\w-]{11})"""")
            .find(pagina.responseBody())?.groupValues?.get(1)
            ?: return null
        return try {
            val info = StreamInfo.getInfo(servicio, "https://www.youtube.com/watch?v=$videoId")
            if (info.streamType != StreamType.LIVE_STREAM && info.streamType != StreamType.AUDIO_LIVE_STREAM) {
                null
            } else {
                info to videoId
            }
        } catch (e: ContentNotAvailableException) {
            // Un vivo programado (que todavía no empezó) tira esto: es "no está en vivo"
            registrar("infoDelVivo($canalId)", e)
            null
        }
    }

    /**
     * Bloqueante (llamar desde Dispatchers.IO). Si el canal está en vivo ahora, sin bajar audio.
     * null si no se pudo saber (sin red o YouTube pidió captcha).
     */
    fun estaEnVivo(canal: CanalYT): Boolean? = try {
        infoDelVivo(canal.id) != null
    } catch (e: Exception) {
        registrar("estaEnVivo(${canal.nombre})", e)
        null
    }

    /**
     * Bloqueante (llamar desde Dispatchers.IO). Prueba si el vivo del canal trae imagen. null si
     * sí (o si no se pudo decidir con seguridad); si no, un texto corto con el motivo. No toca
     * conVideo, ultimoVideo ni las URL resueltas: no afecta lo que suena.
     */
    fun probarVideo(canalId: String): String? {
        val (info, _) = try {
            infoDelVivo(canalId)
        } catch (e: Exception) {
            registrar("probarVideo($canalId)", e)
            return "No se pudo preguntar a YouTube"
        } ?: return "No está en vivo ahora: el video no se puede probar"
        return try {
            val conSonido = info.videoStreams.any {
                it.isUrl && !it.isVideoOnly && it.deliveryMethod == DeliveryMethod.HLS
            }
            if (conSonido) return null
            val maestro = info.hlsUrl?.takeIf { it.isNotBlank() }
                ?: return "Este vivo no trae imagen (solo audio)"
            val texto = DescargadorYT.get(maestro).takeIf { it.responseCode() == 200 }?.responseBody()
                ?: return null
            if (leerMaestroHls(texto, maestro).variantes.isEmpty()) "Este vivo no trae imagen (solo audio)" else null
        } catch (e: Exception) {
            registrar("probarVideo($canalId)", e)
            "No se pudo preguntar a YouTube"
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Reproducción: la URL "yt://<canalId>" se traduce a la del vivo recién al cargar (FuenteYT)

    /** Esquema de las URL de canal que entiende el reproductor. */
    const val ESQUEMA = "yt"
    /** Cuánto vale una URL de vivo ya resuelta (YouTube las firma y vencen en unas horas). */
    private const val VENCE_MS = 30 * 60_000L

    private class Resuelta(val url: String, val cuando: Long, val conVideo: Boolean, val maestroLocal: String?)

    /**
     * true mientras se mira el video del vivo en el dial: los vivos se piden con imagen (variante
     * liviana, ~480p). Con false, solo audio (lo de siempre, gasta poco). Lo cambia la pantalla.
     */
    @Volatile var conVideo = false

    /** Qué se consiguió la última vez que se pidió el vivo con video (para el cartel si no hay imagen). */
    @Volatile var ultimoVideo: String? = null
    private val resueltas = ConcurrentHashMap<String, Resuelta>()

    /** "yt://<canalId>" para un canal. */
    fun urlDeCanal(canalId: String): String = "$ESQUEMA://$canalId"

    /** El canalId de una URL "yt://<canalId>", o null si no es de canal. */
    fun canalDeUrl(url: String?): String? {
        if (url == null || !url.startsWith("$ESQUEMA://")) return null
        return url.removePrefix("$ESQUEMA://").substringBefore('/').substringBefore('?').ifBlank { null }
    }

    /**
     * Bloqueante (corre en el hilo de carga del reproductor): la URL de audio del vivo del canal.
     * Usa la guardada si tiene menos de 30 min (salvo [forzar]). Si al volver a pedirla no hay
     * red, sigue con la vieja. Tira [NoEstaEnVivo] si el canal no está en vivo, o IOException
     * si no hay internet y no había ninguna guardada.
     */
    fun resolverVivo(canalId: String, forzar: Boolean = false): String {
        val ahora = System.currentTimeMillis()
        val video = conVideo
        val guardada = resueltas[canalId]?.takeIf { it.conVideo == video }
        if (!forzar && guardada != null && ahora - guardada.cuando < VENCE_MS) return guardada.url
        val vivo = try {
            buscarVivo(canalId, video)
        } catch (e: Exception) {
            if (!forzar && guardada != null) return guardada.url
            throw if (e is IOException) e else IOException("No se pudo preguntar a YouTube", e)
        } ?: run {
            resueltas.remove(canalId)
            throw NoEstaEnVivo()
        }
        resueltas[canalId] = Resuelta(vivo.urlAudio, System.currentTimeMillis(), video, vivo.maestroLocal)
        return vivo.urlAudio
    }

    /**
     * Bloqueante: el vivo del canal con imagen, para las cámaras del salvapantallas. No toca lo que suena
     * ni las URL guardadas. null si no está en vivo o si vino sin imagen.
     */
    fun videoDeCamara(canalId: String): String? =
        buscarVivo(canalId, video = true)?.takeIf { !it.soloAudio }?.urlAudio

    /** Si [url] es una URL de vivo ya resuelta, el canal al que pertenece. */
    fun canalDeUrlResuelta(url: String): String? =
        resueltas.entries.firstOrNull { it.value.url == url }?.key

    /**
     * Si [url] es el maestro HLS de un vivo pedido con video, el texto ya recortado a [TOPE_VIDEO_BPS]
     * (FuenteYT lo sirve desde memoria: así el reproductor no puede elegir una variante más pesada).
     */
    fun maestroLocalDe(url: String): String? =
        resueltas.values.firstOrNull { it.url == url && it.maestroLocal != null }?.maestroLocal

    /** Olvida la URL resuelta del canal (falló o venció): la próxima carga la vuelve a pedir. */
    fun olvidarVivo(canalId: String) {
        resueltas.remove(canalId)
    }

    // ---------------------------------------------------------------------------------------------
    // Canales como emisoras

    /** Prefijo del id de las emisoras que son canales: "yt:<canalId>". */
    const val PREFIJO_ID = "yt:"

    /**
     * Un canal como Emisora de banda YT: así favoritas, memorias, historial y reproductor andan igual.
     * Tiene una sola transmisión "yt://<canalId>" (HLS ~48 kbps) que se resuelve al sonar.
     */
    fun comoEmisora(c: CanalYT): Emisora = Emisora(
        id = PREFIJO_ID + c.id,
        nombre = c.nombre,
        banda = Banda.YT,
        frecuencia = null,
        ciudad = "",
        pais = "",
        streams = listOf(Stream(urlDeCanal(c.id), 48, "aac", hls = true)),
        avatar = c.avatar,
    )

    fun esYT(e: Emisora?): Boolean = e != null && (e.banda == Banda.YT || e.id.startsWith(PREFIJO_ID))

    /** El id de canal de YouTube (UC...) de una emisora YT, o null si no es un canal. */
    fun canalId(e: Emisora): String? {
        if (!esYT(e)) return null
        return e.id.removePrefix(PREFIJO_ID).ifBlank { null }
            ?: e.streams.firstNotNullOfOrNull { canalDeUrl(it.url) }
    }

    /** El CanalYT de una emisora YT (para preguntar si está en vivo). */
    fun canalDe(e: Emisora): CanalYT? = canalId(e)?.let {
        CanalYT(it, e.nombre, "https://www.youtube.com/channel/$it", e.avatar)
    }

    // ---------------------------------------------------------------------------------------------
    // Enlaces pegados o compartidos (puro: se prueba en la PC)

    private val reConEsquema = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val reYouTubeSinEsquema = Regex(
        """(?<![\w.])((www\.|m\.|music\.)?youtube\.com/[^\s<>"']*|youtu\.be/[^\s<>"']+)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * El primer enlace de un texto ("mirá esto https://youtu.be/xxxx" → "https://youtu.be/xxxx").
     * Acepta enlaces de YouTube sin "https://". null si no hay ninguno.
     */
    fun extraerEnlace(texto: String): String? {
        val crudo = reConEsquema.find(texto)?.value
            ?: reYouTubeSinEsquema.find(texto)?.value?.let { "https://$it" }
            ?: return null
        return crudo.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '>', '"', '\'').ifBlank { null }
    }

    private fun host(url: String): String? = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull()

    /** youtube.com, www./m.youtube.com o youtu.be. YouTube Music no cuenta. */
    fun esEnlaceYouTube(url: String): Boolean =
        host(url) in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be", "www.youtu.be")

    /** music.youtube.com (no sirve: ahí no hay canales con vivos). */
    fun esEnlaceYouTubeMusic(url: String): Boolean = host(url) == "music.youtube.com"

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

    /**
     * Para ver el vivo en el dial: una variante HLS con imagen y sonido, la más cercana a ~1,2 Mbps
     * por debajo (en YouTube suele ser 480p), así no se gastan datos de más. null si no hay maestro.
     */
    private fun elegirConVideo(info: StreamInfo, videoId: String): VivoYT? {
        // 1) Video con sonido que NewPipe ya entrega como HLS: el más grande hasta 480p
        val conSonido = info.videoStreams.filter { it.isUrl && !it.isVideoOnly && it.deliveryMethod == DeliveryMethod.HLS }
        val muxeado = conSonido.filter { it.height in 1..480 }.maxByOrNull { it.height }
            ?: conSonido.minByOrNull { if (it.height > 0) it.height else Int.MAX_VALUE }
        if (muxeado != null) {
            ultimoVideo = "video ${muxeado.height}p"
            return VivoYT(videoId, info.name, muxeado.content, soloAudio = false, esHls = true)
        }
        // 2) El maestro HLS del vivo
        val maestro = info.hlsUrl?.takeIf { it.isNotBlank() }
        if (maestro == null) {
            ultimoVideo = "YouTube no mandó video para este vivo"
            return null
        }
        ultimoVideo = "maestro HLS"
        val texto = DescargadorYT.get(maestro).takeIf { it.responseCode() == 200 }?.responseBody()
            ?: return VivoYT(videoId, info.name, maestro, soloAudio = false, esHls = true)
        val variantes = leerMaestroHls(texto, maestro).variantes
        if (variantes.isEmpty()) {
            return VivoYT(videoId, info.name, maestro, soloAudio = false, esHls = true)
        }
        // Se recorta el maestro (sin las variantes que pasan el tope) y FuenteYT lo sirve desde memoria.
        // Antes se pasaba entero (con 720p/1080p, hasta 4,5 Mbps) y el tope dependía de setMaxVideoBitrate
        // desde la pantalla, que no llegaba a aplicarse. Se mantienen los grupos de audio aparte.
        val recortado = recortarMaestro(texto, TOPE_VIDEO_BPS)
        ultimoVideo = "maestro HLS (tope ${TOPE_VIDEO_BPS / 1000} kbps)"
        return VivoYT(videoId, info.name, maestro, soloAudio = false, esHls = true, maestroLocal = recortado)
    }

    /** Tope de datos del video en el dial (video + audio): alrededor de 480p. */
    const val TOPE_VIDEO_BPS = 1_300_000L

    /**
     * Deja del maestro HLS solo las variantes con BANDWIDTH <= [tope]; si ninguna entra, la más
     * chica. El resto (EXT-X-MEDIA de audio, cabeceras) queda igual.
     */
    internal fun recortarMaestro(texto: String, tope: Long): String {
        val lineas = texto.lines()
        val reBw = Regex("""(?<![-A-Z])BANDWIDTH=(\d+)""")
        fun bw(linea: String) = reBw.find(linea)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE
        fun esVariante(linea: String) = linea.trim().startsWith("#EXT-X-STREAM-INF:")
        val anchos = lineas.filter(::esVariante).map(::bw)
        if (anchos.isEmpty()) return texto
        val limite = if (anchos.any { it <= tope }) tope else anchos.min()
        val salida = ArrayList<String>(lineas.size)
        var i = 0
        while (i < lineas.size) {
            val linea = lineas[i]
            if (esVariante(linea)) {
                // La variante es la línea de atributos más la URI que sigue (puede haber # o vacías en el medio)
                var j = i + 1
                while (j < lineas.size && (lineas[j].isBlank() || lineas[j].trim().startsWith("#"))) j++
                if (bw(linea) <= limite) for (k in i..minOf(j, lineas.lastIndex)) salida += lineas[k]
                i = j + 1
            } else {
                salida += linea
                i++
            }
        }
        return salida.joinToString("\n")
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

    /**
     * Busca solo canales (nada de videos). Lista vacía = YouTube no encontró nada; si no se pudo
     * buscar (sin red, captcha, error de YouTube) tira la excepción para que la UI lo diga.
     */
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
            throw e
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
