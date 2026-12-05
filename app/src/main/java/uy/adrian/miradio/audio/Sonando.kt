package uy.adrian.miradio.audio

import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import java.text.Normalizer
import java.util.Locale

/** Saca "lo que está sonando" de los metadatos de la transmisión (ICY en MP3/AAC, ID3 en HLS). */
object Sonando {

    /** Textos que mandan las radios cuando no hay nada útil. */
    private val basura = setOf(
        "unknown", "unknown artist", "unknown title", "desconocido", "sin titulo", "untitled",
        "n/a", "na", "null", "undefined", "none", "no title", "no name", "-", "live", "en vivo",
        "on air", "al aire", "online", "radio", "stream", "streaming", "advert", "advertisement",
        "publicidad", "commercial", "tanda", "spot", "jingle", "id", "station id",
    )

    /**
     * Lo que hay en [metadata], ya limpio, o null si no trae nada útil.
     * Devuelve `Pair(true, texto)` si el metadato era de "lo que suena" (aunque fuera basura),
     * y `Pair(false, null)` si no traía nada de eso (por ejemplo solo encabezados).
     */
    @UnstableApi
    fun desde(metadata: Metadata, nombreRadio: String?): Pair<Boolean, String?> {
        var habia = false
        var titulo: String? = null
        var artista: String? = null
        for (i in 0 until metadata.length()) {
            when (val e = metadata.get(i)) {
                is IcyInfo -> { habia = true; titulo = e.title }
                is TextInformationFrame -> when (e.id) {
                    "TIT2", "TT2" -> { habia = true; titulo = e.values.firstOrNull() }
                    "TPE1", "TP1" -> { habia = true; artista = e.values.firstOrNull() }
                }
            }
        }
        if (!habia) return false to null
        val a = limpiar(artista, nombreRadio)
        val t = limpiar(titulo, nombreRadio)
        val junto = when {
            a != null && t != null && !t.contains(a, ignoreCase = true) -> limpiar("$a - $t", nombreRadio)
            t != null -> t
            else -> a
        }
        return true to junto
    }

    /** Palabras (sin mayúsculas ni acentos) que delatan una señal de prueba en vez de una radio. */
    private val marcasDePrueba = listOf(
        "audiocheck", "whitenoise", "white noise", "pink noise", "ruido blanco",
        "test tone", "tono de prueba", "sine sweep",
    )

    /** true si [texto] (título o artista tal como llega, sin limpiar) dice que es una señal de prueba. */
    fun esSenalDePrueba(texto: String?): Boolean {
        if (texto.isNullOrBlank()) return false
        val n = normal(texto)
        return marcasDePrueba.any { n.contains(it) }
    }

    /** true si el título o el artista de [metadata] indican una señal de prueba (ruido blanco, tono...). */
    @UnstableApi
    fun esSenalDePrueba(metadata: Metadata): Boolean {
        for (i in 0 until metadata.length()) {
            when (val e = metadata.get(i)) {
                is IcyInfo -> if (esSenalDePrueba(e.title)) return true
                is TextInformationFrame -> when (e.id) {
                    "TIT2", "TT2", "TPE1", "TP1" -> if (e.values.any { esSenalDePrueba(it) }) return true
                }
            }
        }
        return false
    }

    /** Limpia un texto de "lo que suena". null si es basura, vacío, una URL o solo el nombre de la radio. */
    fun limpiar(texto: String?, nombreRadio: String?): String? {
        if (texto == null) return null
        var s = texto
            .replace(reStreamTitle, "")
            .replace(reControl, " ")
            .trim().trim('\'', '"', ';').trim()
        s = s.replace(reEspacios, " ")
        if (s.isEmpty()) return null
        if (reUrl.containsMatchIn(s)) return null

        // Partes separadas por " - ": se descartan las vacías o basura ("Artista - " → "Artista")
        val partes = s.split(reSeparador)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !esBasura(it) }
        if (partes.isEmpty()) return null
        // Si los dos lados dicen lo mismo ("Unknown - Unknown", "Radio X - Radio X") queda uno
        s = partes.distinctBy { normal(it) }.joinToString(" - ")

        if (esBasura(s)) return null
        val sinSignos = s.filter { it.isLetter() }
        if (sinSignos.length < 2) return null
        if (nombreRadio != null && esNombreDeRadio(s, nombreRadio)) return null
        return if (s.length > 120) s.take(117).trimEnd() + "..." else s
    }

    private fun esBasura(s: String): Boolean {
        val n = normal(s)
        return n.isEmpty() || n in basura || n.all { it.isDigit() || it == ' ' || it == '.' }
    }

    /** "Radio Sarandí 690", "SARANDI", "Sarandí AM" cuentan como el nombre de la radio. */
    private fun esNombreDeRadio(s: String, nombre: String): Boolean {
        val a = normal(s).replace(rePalabrasRadio, " ")
            .replace(reEspacios, " ").trim()
        val b = normal(nombre).replace(rePalabrasRadio, " ")
            .replace(reEspacios, " ").trim()
        if (a.isEmpty()) return true
        return a == b || (b.isNotEmpty() && (a == "$b $b"))
    }

    private fun normal(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(reAcentos, "")
            .lowercase(Locale.ROOT)
            .replace(reNoAlfanum, " ")
            .replace(reEspacios, " ")
            .trim()

    // Expresiones compiladas una sola vez (se usan con cada metadato que llega)
    private val reStreamTitle = Regex("(?i)^\\s*StreamTitle\\s*=\\s*")
    private val reControl = Regex("[\\u0000-\\u001F]")
    private val reEspacios = Regex("\\s+")
    private val reUrl = Regex("(?i)(https?://|www\\.|\\.(com|net|org|uy|ar|fm)(/|\\b))")
    private val reSeparador = Regex("\\s+[-–—|]\\s+|^\\s*[-–—|]\\s*|\\s*[-–—|]\\s*$")
    private val rePalabrasRadio = Regex("\\b(radio|fm|am|uy|uruguay|en vivo|online|\\d+([.,]\\d+)?)\\b")
    private val reAcentos = Regex("\\p{Mn}+")
    private val reNoAlfanum = Regex("[^a-z0-9/.,ñ ]")
}
