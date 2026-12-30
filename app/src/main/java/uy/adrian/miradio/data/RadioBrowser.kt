package uy.adrian.miradio.data

import org.json.JSONArray
import uy.adrian.miradio.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

object Http {
    /** Tope de lo que se acepta de una respuesta, ya descomprimida (las listas pesan ~1 MB). */
    const val MAX_BYTES = 8 * 1024 * 1024

    /**
     * GET simple con gzip (las listas llegan ~5 veces más chicas). Tira IOException si la
     * respuesta (descomprimida) pasa de [maxBytes].
     */
    fun get(
        url: String,
        timeoutMs: Int = 12_000,
        cabeceras: Map<String, String> = emptyMap(),
        maxBytes: Int = MAX_BYTES,
    ): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", Config.USER_AGENT)
        c.setRequestProperty("Accept-Encoding", "gzip")
        cabeceras.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            val entrada = if ("gzip".equals(c.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(c.inputStream)
            } else c.inputStream
            return entrada.use { leerConTope(it, maxBytes) }
        } finally {
            c.disconnect()
        }
    }

    /** Lee todo [entrada] como UTF-8; IOException si pasa de [maxBytes]. */
    fun leerConTope(entrada: InputStream, maxBytes: Int): String {
        val salida = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = entrada.read(buf)
            if (n < 0) break
            if (salida.size().toLong() + n > maxBytes) throw IOException("Respuesta demasiado grande")
            salida.write(buf, 0, n)
        }
        return salida.toString("UTF-8")
    }
}

/** Una estación tal como la devuelve Radio Browser. */
data class RbStation(
    val uuid: String,
    val nombre: String,
    val url: String,
    val bitrate: Int,
    val codec: String,
    val hls: Boolean,
    val pais: String,
    val estado: String,
    /** Géneros separados por coma, tal como vienen ("news,talk,tango"). */
    val tags: String = "",
    /** Logo de la radio (URL), si Radio Browser lo tiene. */
    val logo: String? = null,
) {
    fun listaTags(): List<String> =
        tags.split(',').map { Texto.normalizar(it) }.filter { it.isNotBlank() }

    fun aStream() = Stream(url, bitrate, codec, hls)
}

/**
 * Cliente de https://www.radio-browser.info: directorio libre y comunitario de radios por internet.
 * No pide clave. Guarda las respuestas en caché para no gastar datos.
 */
class RadioBrowser(private val cacheDir: File) {
    private val servidores = listOf(
        "de1.api.radio-browser.info",
        "nl1.api.radio-browser.info",
        "at1.api.radio-browser.info",
        "de2.api.radio-browser.info",
        "fi1.api.radio-browser.info",
    )
    @Volatile private var servidorBueno: String? = null

    private fun pedir(ruta: String): String {
        val orden = (listOfNotNull(servidorBueno) + servidores.shuffled()).distinct()
        var ultimo: Exception? = null
        for (s in orden) {
            try {
                val texto = Http.get("https://$s$ruta")
                servidorBueno = s
                return texto
            } catch (e: Exception) {
                ultimo = e
            }
        }
        throw ultimo ?: IOException("Sin servidores")
    }

    /** Las respuestas de la API son listas JSON: si no lo son (portal cautivo, error), no se guardan. */
    private fun conCache(archivo: String, forzar: Boolean, cargar: () -> String): String {
        val f = File(cacheDir, archivo)
        val vigente = f.exists() &&
            System.currentTimeMillis() - f.lastModified() < Config.CACHE_HORAS * 3_600_000L
        val guardado = { if (f.exists()) f.readText().takeIf { it.trimEnd().endsWith("]") } else null }
        if (vigente && !forzar) guardado()?.let { return it }
        return try {
            cargar().also {
                JSONArray(it)
                // Primero aparte: si el auto corta la energía en el medio, no queda una lista por la mitad
                val nuevo = File(cacheDir, "$archivo.nuevo")
                nuevo.writeText(it)
                if (!nuevo.renameTo(f)) f.writeText(it)
            }
        } catch (e: Exception) {
            guardado() ?: throw e
        }
    }

    /** Cuándo se bajó de verdad la lista guardada de un país (0 = nunca). */
    fun fechaDe(codigo: String): Long = File(cacheDir, "rb_$codigo.json").lastModified()

    fun emisorasDePais(codigo: String, forzar: Boolean = false): List<RbStation> {
        val texto = conCache("rb_$codigo.json", forzar) {
            pedir("/json/stations/bycountrycodeexact/$codigo?hidebroken=true&order=clickcount&reverse=true&limit=800")
        }
        val arr = JSONArray(texto)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }
            if (url.isBlank()) return@mapNotNull null
            // Radio Browser es comunitario: nada que apunte al teléfono o a la red de la casa
            if (!Red.esUrlPublica(url)) return@mapNotNull null
            val uuid = o.optString("stationuuid").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            RbStation(
                uuid = uuid,
                nombre = o.optString("name").trim(),
                url = url,
                bitrate = o.optInt("bitrate", 0),
                codec = o.optString("codec", ""),
                hls = o.optInt("hls", 0) == 1,
                pais = o.optString("countrycode", codigo),
                estado = o.optString("state", ""),
                tags = o.optString("tags", ""),
                logo = o.optString("favicon").trim()
                    .takeIf { (it.startsWith("https://") || it.startsWith("http://")) && Red.esUrlPublica(it) },
            )
        }
    }

    fun paises(): List<Pais> {
        val texto = conCache("rb_paises.json", forzar = false) { pedir("/json/countries?hidebroken=true") }
        val arr = JSONArray(texto)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Pais(o.optString("iso_3166_1"), o.optString("name"), o.optInt("stationcount", 0))
        }.filter { it.codigo.length == 2 && it.cantidad > 0 }
            .sortedBy { Texto.normalizar(it.nombre) }
    }

    /** Página web (homepage) de la estación [uuid], o null si no tiene una http(s). Tira excepción si falla la red. */
    fun paginaWeb(uuid: String): String? {
        val arr = JSONArray(pedir("/json/stations/byuuid/" + java.net.URLEncoder.encode(uuid, "UTF-8")))
        val h = arr.optJSONObject(0)?.optString("homepage")?.trim().orEmpty()
        return h.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }

    /** Le avisa a Radio Browser que alguien escuchó la radio (así suben las populares). */
    fun registrarClic(uuid: String) {
        runCatching { pedir("/json/url/$uuid") }
    }
}
