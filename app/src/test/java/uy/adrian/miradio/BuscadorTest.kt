package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.data.Banda
import uy.adrian.miradio.data.Buscador
import uy.adrian.miradio.data.Categoria
import uy.adrian.miradio.data.Emisora
import uy.adrian.miradio.data.Generos

class BuscadorTest {
    private fun radio(id: String, nombre: String, banda: Banda, f: Double?, ciudad: String = "Montevideo", tags: List<String> = emptyList()) =
        Emisora(id, nombre, banda, f, ciudad, "UY", emptyList(), tags = tags)

    private val sarandi = radio("s", "Sarandí 690", Banda.AM, 690.0)
    private val del = radio("d", "Del Sol", Banda.FM, 99.5)
    private val azul = radio("a", "Azul FM", Banda.FM, 101.9)
    private val urbana = radio("u", "Urbana", Banda.FM, 97.1, ciudad = "Paysandú")
    private val oceano = radio("o", "Océano FM", Banda.FM, 93.9)
    private val todas = listOf(del, azul, urbana, oceano, sarandi)

    private fun primero(q: String) = Buscador.buscar(todas, q).firstOrNull()?.id

    @Test fun nombreConYSinTildes() {
        assertEquals("s", primero("sarandi"))
        assertEquals("s", primero("Sarandí"))
        assertEquals("s", primero("sarandí 690"))
        assertEquals("o", primero("oceano"))
    }

    @Test fun erroresDeTipeo() {
        assertEquals("s", primero("sarnadi"))   // dos letras dadas vuelta
        assertEquals("s", primero("sarandy"))   // una cambiada
        assertEquals("o", primero("ocenao"))
        assertTrue(Buscador.buscar(todas, "xyzw").isEmpty())
    }

    @Test fun frecuencias() {
        assertEquals("u", primero("97.1"))
        assertEquals("u", primero("97,1"))
        assertEquals("u", primero("971"))
        assertEquals("s", primero("690"))
        assertEquals("a", primero("101.9"))
    }

    @Test fun ciudad() {
        assertEquals("u", primero("paysandu"))
    }

    @Test fun ordenPorRelevancia() {
        val lista = listOf(
            radio("1", "Radio Del Sol Uno", Banda.FM, 90.1),
            radio("2", "Sol", Banda.FM, 90.3),
            radio("3", "Solar", Banda.FM, 90.5),
        )
        assertEquals(listOf("2", "3", "1"), Buscador.buscar(lista, "sol").map { it.id })
    }

    @Test fun vacioDevuelveTodo() {
        assertEquals(todas, Buscador.buscar(todas, "  "))
    }

    @Test fun distancia() {
        assertEquals(0, Buscador.distancia("radio", "radio"))
        assertEquals(1, Buscador.distancia("sarnadi", "sarandi"))
        assertEquals(1, Buscador.distancia("radio", "radi"))
        assertEquals(2, Buscador.distancia("montevido", "montevideoo"))
        assertEquals(0, Buscador.tolerancia(3))
        assertEquals(1, Buscador.tolerancia(7))
        assertEquals(2, Buscador.tolerancia(8))
    }

    @Test fun palabrasCortasNoSeAproximan() {
        assertFalse(Buscador.seParece("sal", "sol"))
    }

    @Test fun generosPorTagsYNombre() {
        val noticias = radio("n", "Radio X", Banda.AM, 770.0, tags = listOf("news", "talk"))
        val tango = radio("t", "Tango FM", Banda.FM, 89.1)
        val sport = radio("p", "Sport 890", Banda.AM, 890.0)
        val rock = radio("r", "La Radio", Banda.WEB, null, tags = listOf("classic rock"))
        assertTrue(Generos.es(noticias, Categoria.NOTICIAS))
        assertTrue(Generos.es(tango, Categoria.TANGO))
        assertTrue(Generos.es(tango, Categoria.MUSICA))
        assertTrue(Generos.es(sport, Categoria.DEPORTES))
        assertTrue(Generos.es(rock, Categoria.ROCK))
        assertFalse(Generos.es(rock, Categoria.CLASICA))
        assertFalse(Generos.es(noticias, Categoria.MUSICA))
    }
}
