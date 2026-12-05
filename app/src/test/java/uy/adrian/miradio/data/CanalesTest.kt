package uy.adrian.miradio.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Canales de YouTube como emisoras, enlaces y compartir (sin red). */
class CanalesTest {
    private val canal = CanalYT("UCSJ4gkVC6NrvII8umztf0Ow", "Lofi Girl", "https://www.youtube.com/channel/UCSJ4gkVC6NrvII8umztf0Ow", "https://yt3.test/a.jpg")

    @Test fun emisoraYtIdaYVuelta() {
        val e = YouTube.comoEmisora(canal)
        assertEquals("yt:UCSJ4gkVC6NrvII8umztf0Ow", e.id)
        assertEquals(Banda.YT, e.banda)
        assertEquals("En vivo", e.etiqueta())
        assertEquals("", e.frecuenciaTexto())
        assertEquals("yt://UCSJ4gkVC6NrvII8umztf0Ow", e.streams.single().url)
        assertTrue(e.streams.single().hls)
        val vuelta = Emisora.fromJson(JSONObject(e.toJson().toString()))
        assertEquals(e, vuelta)
        assertEquals("https://yt3.test/a.jpg", vuelta.avatar)
        assertTrue(YouTube.esYT(vuelta))
        assertEquals("UCSJ4gkVC6NrvII8umztf0Ow", YouTube.canalId(vuelta))
        assertEquals(canal.id, YouTube.canalDe(vuelta)?.id)
    }

    @Test fun sinAvatarQuedaNull() {
        val e = YouTube.comoEmisora(canal.copy(avatar = null))
        val vuelta = Emisora.fromJson(JSONObject(e.toJson().toString()))
        assertNull(vuelta.avatar)
        assertEquals(e, vuelta)
    }

    @Test fun jsonViejoSigueLeyendo() {
        val viejo = """{"id":"uy-FM-99.5-del sol","nombre":"Del Sol","banda":"FM","frecuencia":99.5,
            |"ciudad":"Montevideo","pais":"UY","rbUuid":null,
            |"streams":[{"url":"https://x.test/a.mp3","bitrate":128,"codec":"mp3","hls":false}],"tags":[]}""".trimMargin()
        val e = Emisora.fromJson(JSONObject(viejo))
        assertEquals(Banda.FM, e.banda)
        assertNull(e.avatar)
        assertFalse(YouTube.esYT(e))
        assertNull(YouTube.canalId(e))
        // Una banda desconocida cae en WEB
        val raro = Emisora.fromJson(JSONObject("""{"id":"x","nombre":"X","banda":"SW","frecuencia":null}"""))
        assertEquals(Banda.WEB, raro.banda)
    }

    @Test fun urlDeCanal() {
        assertEquals("UCabc", YouTube.canalDeUrl("yt://UCabc"))
        assertNull(YouTube.canalDeUrl("https://x.test/a.m3u8"))
        assertNull(YouTube.canalDeUrl("yt://"))
        assertNull(YouTube.canalDeUrl(null))
    }

    @Test fun extraerEnlace() {
        assertEquals("https://youtu.be/xxxx", YouTube.extraerEnlace("mirá esto https://youtu.be/xxxx"))
        assertEquals("https://youtu.be/xxxx", YouTube.extraerEnlace("mirá esto https://youtu.be/xxxx."))
        assertEquals("https://www.youtube.com/@LofiGirl", YouTube.extraerEnlace("(www.youtube.com/@LofiGirl)"))
        assertEquals("https://m.youtube.com/watch?v=abc", YouTube.extraerEnlace("Video: m.youtube.com/watch?v=abc"))
        assertEquals("http://radio.test:8000/stream", YouTube.extraerEnlace("escuchá http://radio.test:8000/stream, está buena"))
        assertNull(YouTube.extraerEnlace("no hay nada acá"))
        assertNull(YouTube.extraerEnlace(""))
    }

    @Test fun esEnlaceYouTube() {
        val texto = "mirá esto https://youtu.be/xxxx"
        assertTrue(YouTube.esEnlaceYouTube(YouTube.extraerEnlace(texto)!!))
        assertTrue(YouTube.esEnlaceYouTube("https://www.youtube.com/@UrbanaPlayFM"))
        assertTrue(YouTube.esEnlaceYouTube("https://m.youtube.com/channel/UCabc"))
        assertTrue(YouTube.esEnlaceYouTube("https://youtube.com/live/abc"))
        assertFalse(YouTube.esEnlaceYouTube("https://music.youtube.com/watch?v=abc"))
        assertTrue(YouTube.esEnlaceYouTubeMusic("https://music.youtube.com/watch?v=abc"))
        assertFalse(YouTube.esEnlaceYouTube("https://notyoutube.com/x"))
        assertFalse(YouTube.esEnlaceYouTube("https://radio.test/youtube.com"))
    }

    @Test fun compartirLlevaCanalesYPropias() {
        val canales = JSONArray().put(YouTube.comoEmisora(canal).toJson()).toString()
        val propias = """[{"id":"propia:1","nombre":"Mía","banda":"WEB","frecuencia":null,"streams":[]}]"""
        val texto = Compartir.armar(
            mapOf("canales" to canales, "propias" to propias, "favoritos" to "[]"), emptyList(), "2026-12-05",
        )
        val p = Compartir.leer(texto)
        assertNotNull(p)
        // Se vuelven a escribir al revisarlas: se compara lo que se lee, no el texto
        assertEquals(
            Prefs.parsearEmisoras(canales),
            Prefs.parsearEmisoras(p!!.valores["canales"] as String),
        )
        assertEquals(Prefs.parsearEmisoras(propias), Prefs.parsearEmisoras(p.valores["propias"] as String))
        // JSON roto no viaja
        assertFalse("canales" in Compartir.filtrar(mapOf("canales" to "{roto")))
    }

    @Test fun compartirArchivoViejoSinCanales() {
        val viejo = """{"app":"MiRadio","formato":1,"creado":"x","datos":{"favoritos":"[]","calidad":"ALTA"}}"""
        val p = Compartir.leer(viejo)
        assertNotNull(p)
        assertFalse("canales" in p!!.valores)
        assertFalse("propias" in p.valores)
        assertEquals("ALTA", p.valores["calidad"])
    }
}
