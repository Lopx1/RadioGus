package uy.adrian.miradio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogosTest {
    @Test
    fun redireccionesPermitidas() {
        assertTrue(Logos.redireccionPermitida("http://a.com/x.png", "http://b.com/x.png"))
        assertTrue(Logos.redireccionPermitida("http://a.com/x.png", "https://a.com/x.png"))
        assertTrue(Logos.redireccionPermitida("https://a.com/x.png", "https://b.com/y.png"))
        assertTrue(Logos.redireccionPermitida("HTTP://a.com/x.png", "HTTPS://a.com/x.png"))
    }

    @Test
    fun nuncaDeHttpsAHttp() {
        assertFalse(Logos.redireccionPermitida("https://a.com/x.png", "http://a.com/x.png"))
        assertFalse(Logos.redireccionPermitida("HTTPS://a.com/x.png", "http://b.com/x.png"))
    }

    @Test
    fun otrosEsquemasNo() {
        assertFalse(Logos.redireccionPermitida("http://a.com/x", "file:///etc/passwd"))
        assertFalse(Logos.redireccionPermitida("https://a.com/x", "ftp://a.com/x"))
        assertFalse(Logos.redireccionPermitida("http://a.com/x", "//a.com/x"))
        assertFalse(Logos.redireccionPermitida("", "http://a.com/x"))
        assertFalse(Logos.redireccionPermitida("http://a.com/x", ""))
    }

    @Test
    fun dentroDelTopeNoSeBorraNada() {
        val l = listOf(ArchivoLogo("a", 100, 1), ArchivoLogo("b", 100, 2))
        assertEquals(emptyList<String>(), Logos.archivosABorrar(l, 200))
        assertEquals(emptyList<String>(), Logos.archivosABorrar(emptyList(), 0))
    }

    @Test
    fun borraLosMasViejosHastaEntrar() {
        val l = listOf(
            ArchivoLogo("nuevo", 100, 30),
            ArchivoLogo("viejo", 100, 10),
            ArchivoLogo("medio", 100, 20),
        )
        assertEquals(listOf("viejo"), Logos.archivosABorrar(l, 200))
        assertEquals(listOf("viejo", "medio"), Logos.archivosABorrar(l, 100))
        assertEquals(listOf("viejo", "medio", "nuevo"), Logos.archivosABorrar(l, 0))
    }

    @Test
    fun unArchivoGrandeSacaVariosChicos() {
        val l = listOf(
            ArchivoLogo("a", 10, 1),
            ArchivoLogo("b", 10, 2),
            ArchivoLogo("grande", 90, 3),
        )
        assertEquals(listOf("a", "b"), Logos.archivosABorrar(l, 90))
    }
}
