package uy.adrian.miradio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {
    /** Un archivo compartido con la frecuencia rota: antes cerraba la app al tocar esa radio. */
    @Test
    fun unaFrecuenciaQueNoEsNumeroSeIgnora() {
        val e = Emisora.fromJson(org.json.JSONObject("""{"id":"a","nombre":"A","banda":"FM","frecuencia":"abc","streams":[]}"""))
        org.junit.Assert.assertNull(e.frecuencia)
        e.toJson()
    }

    @Test
    fun unaEntradaMalaNoVaciaLaLista() {
        val texto = """[
            {"id":"a","nombre":"Radio A","banda":"FM","frecuencia":93.9,"streams":[{"url":"https://a.uy/x"}]},
            {"nombre":"sin id"},
            "texto suelto",
            {"id":"c","nombre":"Radio C","streams":[{"sin":"url"}]},
            {"id":"b","nombre":"Radio B"}
        ]"""
        assertEquals(listOf("a", "b"), Prefs.parsearEmisoras(texto).map { it.id })
    }

    @Test
    fun textoRotoOVacio() {
        assertTrue(Prefs.parsearEmisoras("esto no es json").isEmpty())
        assertTrue(Prefs.parsearEmisoras(null).isEmpty())
        assertTrue(Prefs.parsearEmisoras("[]").isEmpty())
    }
}
