package uy.adrian.miradio.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Prueba con red real contra YouTube (Tanda 6). Imprime lo que encuentra.
 * Si YouTube cambia algo, esto es lo primero que se rompe.
 */
class YouTubeTest {

    @Test fun urbanaPlay() = runBlocking {
        val canal = YouTube.resolverCanal("https://www.youtube.com/@UrbanaPlayFM")
        assertNotNull("no resolvió @UrbanaPlayFM", canal)
        println("[Urbana] canal: ${canal!!.nombre} (${canal.id}) avatar=${canal.avatar != null}")
        assertTrue(canal.id.startsWith("UC"))
        val vivo = YouTube.vivoActual(canal)
        if (vivo == null) println("[Urbana] no está en vivo")
        else println("[Urbana] EN VIVO: ${vivo.titulo} soloAudio=${vivo.soloAudio} esHls=${vivo.esHls} host=${URI(vivo.urlAudio).host}")
    }

    @Test fun lofiGirlEnVivo() = runBlocking {
        val canal = YouTube.resolverCanal("https://www.youtube.com/@LofiGirl")
        assertNotNull("no resolvió @LofiGirl", canal)
        println("[Lofi] canal: ${canal!!.nombre} (${canal.id})")
        val vivo = YouTube.vivoActual(canal)
        assertNotNull("Lofi Girl debería estar en vivo", vivo)
        println("[Lofi] vivo: ${vivo!!.titulo} (${vivo.videoId})")
        println("[Lofi] soloAudio=${vivo.soloAudio} esHls=${vivo.esHls} host=${URI(vivo.urlAudio).host}")

        // El manifiesto (o la URL directa) tiene que responder 200 y traer segmentos
        val (codigo, cuerpo) = bajar(vivo.urlAudio, 4 * 1024 * 1024)
        println("[Lofi] GET urlAudio -> HTTP $codigo, ${cuerpo.size} bytes")
        assertEquals(200, codigo)
        assertTrue(cuerpo.isNotEmpty())
        if (vivo.esHls) {
            val texto = String(cuerpo)
            assertTrue("no es un m3u8", texto.startsWith("#EXTM3U"))
            val segmentos = texto.lines().filter { it.isNotBlank() && !it.startsWith("#") }
            println("[Lofi] segmentos en la lista: ${segmentos.size}; cabecera: " +
                texto.lines().filter { it.startsWith("#EXT-X-") && !it.startsWith("#EXT-X-PROGRAM") }.take(4))
            assertTrue(segmentos.isNotEmpty())
            // Bajar el último segmento para ver que de verdad llegan bytes de audio
            val seg = segmentos.last().let { if (it.startsWith("http")) it else URI(vivo.urlAudio).resolve(it).toString() }
            val (cSeg, bSeg) = bajar(seg, 2 * 1024 * 1024)
            val duracion = texto.lines().firstOrNull { it.startsWith("#EXTINF:") }
                ?.substringAfter(":")?.substringBefore(",")?.toDoubleOrNull()
            println("[Lofi] segmento -> HTTP $cSeg, ${bSeg.size} bytes, dura ${duracion}s" +
                (duracion?.let { ", ~${(bSeg.size * 8 / it / 1000).toInt()} kbps" } ?: ""))
            assertEquals(200, cSeg)
            assertTrue(bSeg.size > 1000)
        }
    }

    @Test fun resolverUrlYtDeLofiGirl() {
        // Lo que hace FuenteYT al cargar "yt://<canalId>": tiene que dar una lista HLS que responda 200
        val canal = runBlocking { YouTube.resolverCanal("https://www.youtube.com/@LofiGirl") }
        assertNotNull("no resolvió @LofiGirl", canal)
        val e = YouTube.comoEmisora(canal!!)
        val url = e.streams.single().url
        val id = YouTube.canalDeUrl(url)
        assertEquals(canal.id, id)
        val real = YouTube.resolverVivo(id!!)
        println("[yt://] $url -> host=${URI(real).host}")
        val (codigo, cuerpo) = bajar(real, 1024 * 1024)
        assertEquals(200, codigo)
        assertTrue("no es un m3u8", String(cuerpo).startsWith("#EXTM3U"))
        // La segunda vez sale de la caché (misma URL); forzando se vuelve a pedir
        assertEquals(real, YouTube.resolverVivo(id))
        assertEquals(id, YouTube.canalDeUrlResuelta(real))
        assertTrue(YouTube.resolverVivo(id, forzar = true).startsWith("https://"))
        assertEquals(true, YouTube.estaEnVivo(canal))
    }

    @Test fun resolverDesdeVideo() = runBlocking {
        // Un video cualquiera (Rick Astley): tiene que devolver el canal
        val canal = YouTube.resolverCanal("https://youtu.be/dQw4w9WgXcQ")
        println("[youtu.be] canal: ${canal?.nombre} (${canal?.id})")
        assertNotNull(canal)
    }

    @Test fun buscar() = runBlocking {
        val canales = YouTube.buscarCanales("urbana play")
        println("[Buscar] ${canales.size} canales: " + canales.joinToString(" | ") { "${it.nombre} (${it.id})" })
        assertTrue(canales.size in 1..5)
    }

    @Test fun maestroHls() {
        // Sin pistas de solo audio: la variante más liviana
        val sinAudio = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=300000,CODECS="mp4a.40.5,avc1.4d400c"
            https://x.test/91/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=150000,AVERAGE-BANDWIDTH=90000
            sub/92.m3u8
        """.trimIndent()
        val r = YouTube.leerMaestroHls(sinAudio, "https://x.test/master/a.m3u8")
        assertEquals(null, r.audioMasLiviano())
        assertEquals("https://x.test/master/sub/92.m3u8", r.variantes.minByOrNull { it.anchoBanda }?.url)

        // Como lo manda YouTube: elige la pista de audio de la variante más liviana (233)
        val conAudio = """
            #EXTM3U
            #EXT-X-MEDIA:URI="https://x.test/itag/234/a.m3u8",TYPE=AUDIO,GROUP-ID="234",NAME="Default",DEFAULT=YES
            #EXT-X-MEDIA:URI="https://x.test/itag/233/a.m3u8",TYPE=AUDIO,GROUP-ID="233",NAME="Default",DEFAULT=YES
            #EXT-X-STREAM-INF:BANDWIDTH=630239,CODECS="avc1.4D4015,mp4a.40.2",AUDIO="234"
            https://x.test/v/230.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=290288,CODECS="avc1.42C00B,mp4a.40.5",AUDIO="233"
            https://x.test/v/160.m3u8
        """.trimIndent()
        assertEquals("https://x.test/itag/233/a.m3u8", YouTube.leerMaestroHls(conAudio, "https://x.test/m.m3u8").audioMasLiviano())
    }

    @Test fun recortarMaestroAlTopeDeDatos() {
        // Maestro real de un vivo de YouTube (Todo Noticias), con las URL acortadas
        val maestro = """
            #EXTM3U
            #EXT-X-INDEPENDENT-SEGMENTS
            #EXT-X-MEDIA:URI="https://x.test/itag/233/a.m3u8",TYPE=AUDIO,GROUP-ID="233",NAME="Default",DEFAULT=YES
            #EXT-X-MEDIA:URI="https://x.test/itag/234/a.m3u8",TYPE=AUDIO,GROUP-ID="234",NAME="Default",DEFAULT=YES
            #EXT-X-STREAM-INF:BANDWIDTH=507418,CODECS="avc1.4D4015,mp4a.40.5",RESOLUTION=426x240,AUDIO="233"
            https://x.test/itag/133/v.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=962461,CODECS="avc1.4D401E,mp4a.40.2",RESOLUTION=640x360,AUDIO="234"
            https://x.test/itag/134/v.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1282517,CODECS="avc1.4D401F,mp4a.40.2",RESOLUTION=854x480,AUDIO="234"
            https://x.test/itag/135/v.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2447970,CODECS="avc1.4D401F,mp4a.40.2",RESOLUTION=1280x720,AUDIO="234"
            https://x.test/itag/136/v.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4561186,CODECS="avc1.640028,mp4a.40.2",RESOLUTION=1920x1080,AUDIO="234"
            https://x.test/itag/137/v.m3u8
        """.trimIndent()
        val r = YouTube.recortarMaestro(maestro, YouTube.TOPE_VIDEO_BPS)
        val variantes = YouTube.leerMaestroHls(r, "https://x.test/m.m3u8").variantes
        assertEquals(listOf(507418L, 962461L, 1282517L), variantes.map { it.anchoBanda })
        assertEquals("https://x.test/itag/135/v.m3u8", variantes.maxByOrNull { it.anchoBanda }?.url)
        assertEquals(2, YouTube.leerMaestroHls(r, "https://x.test/m.m3u8").audios.size) // los audios quedan
        assertTrue(r.startsWith("#EXTM3U"))
        assertTrue("1080p tendría que haberse ido", "4561186" !in r && "itag/137" !in r)

        // Si ninguna entra en el tope, queda la más chica
        val soloGrandes = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2447970,RESOLUTION=1280x720
            b.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4561186,RESOLUTION=1920x1080
            a.m3u8
        """.trimIndent()
        val g = YouTube.leerMaestroHls(YouTube.recortarMaestro(soloGrandes, 1_300_000), "https://x.test/m.m3u8").variantes
        assertEquals(listOf(2447970L), g.map { it.anchoBanda })
        // Sin variantes: igual
        assertEquals("#EXTM3U", YouTube.recortarMaestro("#EXTM3U", 1_300_000))
    }

    private fun bajar(url: String, max: Int): Pair<Int, ByteArray> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
        return try {
            val codigo = c.responseCode
            val bytes = if (codigo == 200) c.inputStream.use { it.readNBytes(max) } else ByteArray(0)
            codigo to bytes
        } finally {
            c.disconnect()
        }
    }
}
