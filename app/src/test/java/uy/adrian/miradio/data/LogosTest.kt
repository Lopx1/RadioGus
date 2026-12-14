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

    // ---- Logo mejor ----

    @Test
    fun reglaDeTamano() {
        assertTrue(Logos.esChico(32, 32))
        assertTrue(Logos.esChico(127, 60))
        assertFalse(Logos.esChico(128, 20))
        assertTrue(Logos.logoAceptable(180, 180))
        assertTrue(Logos.logoAceptable(128, 64))
        assertTrue(Logos.logoAceptable(64, 128))
        assertFalse(Logos.logoAceptable(100, 100))
        assertFalse(Logos.logoAceptable(1200, 400)) // muy apaisado
        assertFalse(Logos.logoAceptable(300, 100))
        assertFalse(Logos.logoAceptable(100, 300))
        assertFalse(Logos.logoAceptable(0, 200))
        // og:image tipico, 1200x630: relacion 1,9 pasa; 1500x500 no
        assertTrue(Logos.logoAceptable(1200, 630))
        assertFalse(Logos.logoAceptable(1500, 500))
    }

    @Test
    fun extraeCandidatosEnOrden() {
        val html = """
            <html><head>
            <meta charset="utf-8">
            <META PROPERTY="og:image" CONTENT="/img/banner.jpg?a=1&amp;b=2">
            <link rel='icon' sizes='192x192' href='icono-192.png'>
            <link href="/favicon.ico" rel="shortcut icon">
            <link rel="icon" href="/chico.png" sizes="32x32">
            <link rel="mask-icon" href="/mask.svg">
            <link sizes="180x180" href="https://cdn.ejemplo.com/apple.png" rel="apple-touch-icon">
            <link rel="apple-touch-icon-precomposed" href="//otro.com/a.png"/>
            <link rel=apple-touch-icon sizes=57x57 href=/viejo.png>
            </head></html>
        """.trimIndent()
        val c = Logos.extraerCandidatos(html, "https://radio.com.uy/inicio/index.html")
        assertEquals(
            listOf(
                Logos.CandidatoLogo("https://cdn.ejemplo.com/apple.png", Logos.Origen.APPLE),
                Logos.CandidatoLogo("https://radio.com.uy/viejo.png", Logos.Origen.APPLE),
                Logos.CandidatoLogo("https://otro.com/a.png", Logos.Origen.APPLE),
                Logos.CandidatoLogo("https://radio.com.uy/inicio/icono-192.png", Logos.Origen.ICONO),
                Logos.CandidatoLogo("https://radio.com.uy/img/banner.jpg?a=1&b=2", Logos.Origen.OG),
            ),
            c,
        )
    }

    @Test
    fun sinAppleProbaElDeLaRaiz() {
        val html = """<head><meta name="og:image" content="https://radio.com/og.png"></head>"""
        val c = Logos.extraerCandidatos(html, "http://radio.com:8080/x/y")
        assertEquals(
            listOf(
                Logos.CandidatoLogo("http://radio.com:8080/apple-touch-icon.png", Logos.Origen.APPLE),
                Logos.CandidatoLogo("https://radio.com/og.png", Logos.Origen.OG),
            ),
            c,
        )
        assertEquals(1, Logos.extraerCandidatos("", "https://a.com/").size)
    }

    @Test
    fun ignoraLoQueNoEsHttp() {
        val html = """<link rel="apple-touch-icon" href="data:image/png;base64,AAAA">
            <link rel="icon" sizes="256x256" href="javascript:alert(1)">"""
        val c = Logos.extraerCandidatos(html, "https://a.com/")
        assertEquals(listOf("https://a.com/apple-touch-icon.png"), c.map { it.url })
    }

    @Test
    fun origenYResolucion() {
        assertEquals("https://a.com/", Logos.origenDe("https://a.com/x/y.png?z=1"))
        assertEquals("http://a.com:81/", Logos.origenDe("http://a.com:81/x"))
        assertEquals(null, Logos.origenDe("ftp://a.com/x"))
        assertEquals("https://a.com/b/c.png", Logos.resolverUrl("https://a.com/b/", "c.png"))
        assertEquals("https://a.com/c.png", Logos.resolverUrl("https://a.com/b/", "/c.png"))
        assertEquals(null, Logos.resolverUrl("https://a.com/", "  "))
    }

    @Test
    fun soloSeLeeHtml() {
        assertTrue(Logos.tipoEsHtml("text/html; charset=utf-8"))
        assertTrue(Logos.tipoEsHtml("application/xhtml+xml"))
        assertFalse(Logos.tipoEsHtml("application/json"))
        assertFalse(Logos.tipoEsHtml("image/png"))
        assertFalse(Logos.tipoEsHtml(""))
    }
}
