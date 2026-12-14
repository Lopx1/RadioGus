package uy.adrian.miradio.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Enlaces de canal como los copia la app de YouTube del teléfono (sin red). */
class LimpiarEnlaceTest {

    private fun limpio(url: String) = YouTube.limpiarEnlaceCanal(url)

    @Test fun conSiDeLaApp() =
        assertEquals("https://www.youtube.com/@UrbanaPlayFM", limpio("https://youtube.com/@UrbanaPlayFM?si=AbCd123"))

    @Test fun movilConPestana() =
        assertEquals("https://www.youtube.com/@UrbanaPlayFM", limpio("https://m.youtube.com/@UrbanaPlayFM/streams"))

    @Test fun pestanaLive() =
        assertEquals("https://www.youtube.com/@UrbanaPlayFM", limpio("https://www.youtube.com/@UrbanaPlayFM/live?si=x"))

    @Test fun channelConFeature() =
        assertEquals(
            "https://www.youtube.com/channel/UC1234567890123456789012",
            limpio("https://youtube.com/channel/UC1234567890123456789012?feature=shared"),
        )

    @Test fun videoQuedaIgual() {
        val v = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        assertEquals(v, limpio(v))
    }

    @Test fun youtuBeQuedaIgual() {
        val v = "https://youtu.be/dQw4w9WgXcQ?si=abc"
        assertEquals(v, limpio(v))
    }
}
