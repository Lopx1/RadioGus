package uy.adrian.miradio.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** YT = canales de YouTube en vivo (se portan como WEB: sin frecuencia). */
enum class Banda { FM, AM, WEB, YT }

/** Rótulo de la tecla de banda: YT se muestra como "EN VIVO", el resto por su nombre. */
val Banda.etiqueta: String get() = if (this == Banda.YT) "EN VIVO" else name

/**
 * Texto para la fuente de 7 segmentos: [fantasma] son los segmentos apagados de atrás y
 * [valor] el número, con los espacios como '!' (en DSEG es "segmento apagado").
 */
data class Segmentos7(val fantasma: String, val valor: String)

/** Dígitos para [fantasma] ("888", "888.8"…) con [valor] ya formateado (con espacios a la izquierda). */
fun segmentos7(fantasma: String, valor: String) = Segmentos7(fantasma, valor.replace(' ', '!'))

/** Frecuencia en segmentos: "888.8" para FM (MHz), "8888" para AM (kHz); null para WEB y YT. */
fun segmentosFrecuencia(banda: Banda, frecuencia: Double): Segmentos7? = when (banda) {
    Banda.FM -> segmentos7("888.8", String.format(Locale.US, "%5.1f", frecuencia))
    Banda.AM -> segmentos7("8888", String.format(Locale.US, "%4d", frecuencia.toInt()))
    Banda.WEB, Banda.YT -> null
}

enum class Calidad(val titulo: String, val detalle: String) {
    AUTO("Automática", "Máxima con Wi‑Fi; ahorro con datos móviles."),
    AHORRO("Ahorro", "Hasta 64 kbps · unos 29 MB por hora"),
    NORMAL("Normal", "Hasta 128 kbps · unos 58 MB por hora"),
    ALTA("Alta", "La máxima disponible · puede superar 100 MB por hora"),
}

data class Stream(val url: String, val bitrate: Int, val codec: String, val hls: Boolean) {
    fun toJson(): JSONObject = JSONObject()
        .put("url", url).put("bitrate", bitrate).put("codec", codec).put("hls", hls)

    companion object {
        fun fromJson(o: JSONObject) = Stream(
            url = o.getString("url"),
            bitrate = o.optInt("bitrate", 0),
            codec = o.optString("codec", ""),
            hls = o.optBoolean("hls", false),
        )
    }
}

data class Emisora(
    val id: String,
    val nombre: String,
    val banda: Banda,
    /** MHz en FM, kHz en AM, null en WEB y YT. */
    val frecuencia: Double?,
    val ciudad: String,
    val pais: String,
    val streams: List<Stream>,
    val rbUuid: String? = null,
    /** Géneros de Radio Browser ("news", "tango"…), normalizados. Vacío en el catálogo propio. */
    val tags: List<String> = emptyList(),
    /** Imagen de la radio o del canal (URL), si hay. */
    val avatar: String? = null,
) {
    val tieneSenal: Boolean get() = streams.isNotEmpty()

    fun frecuenciaTexto(): String = when (banda) {
        Banda.FM -> frecuencia?.let { String.format(Locale.US, "%.1f", it) } ?: ""
        Banda.AM -> frecuencia?.toInt()?.toString() ?: ""
        Banda.WEB, Banda.YT -> ""
    }

    fun etiqueta(): String = when (banda) {
        Banda.FM -> "${frecuenciaTexto()} FM"
        Banda.AM -> "${frecuenciaTexto()} AM"
        Banda.WEB -> "Online"
        Banda.YT -> "En vivo"
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("nombre", nombre).put("banda", banda.name)
        .put("frecuencia", frecuencia ?: JSONObject.NULL)
        .put("ciudad", ciudad).put("pais", pais)
        .put("rbUuid", rbUuid ?: JSONObject.NULL)
        .put("streams", JSONArray().apply { streams.forEach { put(it.toJson()) } })
        .put("tags", JSONArray().apply { tags.forEach { put(it) } })
        .put("avatar", avatar ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject): Emisora {
            val arr = o.optJSONArray("streams") ?: JSONArray()
            return Emisora(
                id = o.getString("id"),
                nombre = o.getString("nombre"),
                banda = runCatching { Banda.valueOf(o.getString("banda")) }.getOrDefault(Banda.WEB),
                frecuencia = if (o.isNull("frecuencia")) null else o.optDouble("frecuencia").takeIf { it.isFinite() },
                ciudad = o.optString("ciudad", ""),
                pais = o.optString("pais", ""),
                streams = (0 until arr.length()).map { Stream.fromJson(arr.getJSONObject(it)) },
                rbUuid = if (o.isNull("rbUuid")) null else o.optString("rbUuid"),
                tags = o.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.optString(it) } }.orEmpty(),
                avatar = if (o.isNull("avatar")) null else o.optString("avatar").ifBlank { null },
            )
        }
    }
}

data class Pais(val codigo: String, val nombre: String, val cantidad: Int)

object Texto {
    private val reMarcas = Regex("\\p{Mn}+")
    private val reSignos = Regex("[^a-z0-9.]+")

    fun normalizar(s: String): String {
        val sinTildes = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(reMarcas, "")
        return sinTildes.replace(reSignos, " ").trim()
    }

    /** True si [clave] aparece como palabra/frase entera dentro de [nombreNormalizado]. */
    fun contieneFrase(nombreNormalizado: String, clave: String): Boolean {
        val c = normalizar(clave)
        if (c.isEmpty()) return false
        return Regex("(^| )" + Regex.escape(c) + "( |$)").containsMatchIn(nombreNormalizado)
    }

    private val reFm = Regex("""(?<![\d.])(8[7-9]|9\d|10[0-8])[.,](\d)(?![\d])""")
    private val reAmDespues = Regex("""(?<!\d)(5[3-9]\d|[6-9]\d\d|1[0-6]\d\d|1700|1710)\s*(am|khz)\b""", RegexOption.IGNORE_CASE)
    private val reAmAntes = Regex("""\bam\s*(5[3-9]\d|[6-9]\d\d|1[0-6]\d\d|1700|1710)(?!\d)""", RegexOption.IGNORE_CASE)

    /** Saca la frecuencia del nombre: "Océano FM 93.9" → FM 93.9, "Oriental AM 770" → AM 770. */
    fun frecuenciaDelNombre(nombre: String): Pair<Banda, Double>? {
        reFm.find(nombre)?.let {
            val f = "${it.groupValues[1]}.${it.groupValues[2]}".toDouble()
            if (f in 87.5..108.0) return Banda.FM to f
        }
        reAmDespues.find(nombre)?.let { return Banda.AM to it.groupValues[1].toDouble() }
        reAmAntes.find(nombre)?.let { return Banda.AM to it.groupValues[1].toDouble() }
        return null
    }
}
