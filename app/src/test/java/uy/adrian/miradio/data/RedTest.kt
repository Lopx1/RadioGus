package uy.adrian.miradio.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedTest {
    @Test
    fun publicos() {
        listOf(
            "https://radio.com.uy/vivo.mp3",
            "http://stream.zeno.fm:8000/abc",
            "https://8.8.8.8/x",
            "http://172.32.0.1/x",
            "http://[2001:4860:4860::8888]/x",
            "http://radio_1.ejemplo.com/x", // con "_" URI.host da null
            "https://user@radio.com/x",
        ).forEach { assertTrue(it, Red.esHostPublico(it)) }
    }

    @Test
    fun privadosOLocales() {
        listOf(
            "http://localhost/x", "http://LOCALHOST:8080/x", "http://algo.localhost/x",
            "http://127.0.0.1/x", "http://127.8.9.10/x",
            "http://10.1.2.3/x", "http://172.16.0.1/x", "http://172.31.255.255/x",
            "http://192.168.0.1/x", "http://169.254.1.1/x", "http://0.0.0.0/x",
            "http://[::1]/x", "http://[fc00::1]/x", "http://[fd12:3456::1]/x", "http://[fe80::1]/x",
            "http://[::ffff:127.0.0.1]/x",
            "http://impresora.local/x", "http://router/x",
            "http://127.1/x", "http://2130706433/x", "http://0x7f.0.0.1/x", "http://010.0.0.1/x",
            "http://evil.com@127.0.0.1/x",
            "", "no es url", "http:///x",
        ).forEach { assertFalse(it, Red.esHostPublico(it)) }
        assertFalse(Red.esHostPublico(null))
    }

    @Test
    fun soloHttp() {
        assertTrue(Red.esUrlPublica("https://radio.com.uy/a"))
        assertFalse(Red.esUrlPublica("ftp://radio.com.uy/a"))
        assertFalse(Red.esUrlPublica("file:///sdcard/a.mp3"))
        assertFalse(Red.esUrlPublica("yt://UCabc"))
        assertFalse(Red.esUrlPublica("http://192.168.1.1/a"))
    }
}
