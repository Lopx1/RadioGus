package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.data.Camara
import uy.adrian.miradio.data.Camaras
import uy.adrian.miradio.data.FuenteCamara
import uy.adrian.miradio.data.Grupo
import uy.adrian.miradio.data.ResultadoCamara
import uy.adrian.miradio.data.RondaCamaras
import kotlin.random.Random

class CamarasTest {
    private fun cam(id: String, g: Grupo = Grupo.ANTEL) = Camara(id, id, FuenteCamara.WEB, "https://x/$id", g)

    @Test
    fun laListaNoRepiteYTieneLosTresGrupos() {
        assertEquals(Camaras.TODAS.size, Camaras.TODAS.map { it.id }.toSet().size)
        assertEquals(Camaras.TODAS.size, Camaras.TODAS.map { it.url }.toSet().size)
        assertEquals(mapOf(Grupo.LIBRES to 7, Grupo.ANTEL to 27, Grupo.LINEUP to 14), Camaras.TODAS.groupingBy { it.grupo }.eachCount())
    }

    @Test
    fun pasaTodasAntesDeRepetir() {
        val r = RondaCamaras((1..6).map { cam("c$it") }, Random(1))
        assertEquals(6, (1..6).map { r.siguiente(0)!!.id }.toSet().size)
    }

    @Test
    fun nuncaRepiteLaQueSeEstaViendo() {
        val r = RondaCamaras((1..3).map { cam("c$it") }, Random(2))
        var actual = r.siguiente(0)!!
        repeat(50) {
            val s = r.siguiente(0, actual)!!
            assertNotEquals(actual.id, s.id)
            actual = s
        }
    }

    @Test
    fun alternaAntelYLibresEmpezandoPorAntel() {
        val lista = (1..8).map { cam("a$it") } + (1..3).map { cam("l$it", Grupo.LIBRES) }
        repeat(10) { semilla ->
            val r = RondaCamaras(lista, Random(semilla))
            var actual: Camara? = null
            val vistas = (1..16).map { r.siguiente(0, actual)!!.also { c -> actual = c } }
            vistas.forEachIndexed { i, c -> assertEquals(if (i % 2 == 0) Grupo.ANTEL else Grupo.LIBRES, c.grupo) }
            assertEquals(8, vistas.filter { it.grupo == Grupo.ANTEL }.toSet().size) // pasan todas antes de repetir
            assertEquals(3, vistas.filter { it.grupo == Grupo.LIBRES }.take(3).toSet().size)
        }
    }

    @Test
    fun conLaPantallaVaciaEmpiezaPorUnaRapidaYDespuesAntel() {
        val rapida = Camara("r", "r", FuenteCamara.HLS, "https://x/r", Grupo.LIBRES)
        val lista = (1..8).map { cam("a$it") } + (1..5).map { cam("l$it", Grupo.LIBRES) } + rapida
        repeat(10) {
            val r = RondaCamaras(lista, Random(it))
            assertEquals(rapida, r.siguiente(0))
            assertEquals(Grupo.ANTEL, r.siguiente(0, rapida)!!.grupo)
        }
    }

    @Test
    fun siUnGrupoNoTieneSigueElOtro() {
        val antel = (1..3).map { cam("a$it") }
        assertEquals(Grupo.ANTEL, RondaCamaras(antel).siguiente(0, antel[0])!!.grupo)
        val libres = (1..3).map { cam("l$it", Grupo.LIBRES) }
        assertEquals(Grupo.LIBRES, RondaCamaras(libres).siguiente(0)!!.grupo)
    }

    /** Una noche y un día de cambios cada 90 s: devuelve cada cámara con el momento en que tocó. */
    private fun rotar(r: RondaCamaras, vueltas: Int): List<Pair<Long, Camara>> {
        var actual: Camara? = null
        return (0 until vueltas).map { i -> i * 90_000L to r.siguiente(i * 90_000L, actual)!!.also { actual = it } }
    }

    @Test
    fun lineupVaUnaCadaTantoYNuncaDosSeguidas() {
        repeat(10) { semilla ->
            val vistas = rotar(RondaCamaras(Camaras.TODAS, Random(semilla)), 400)
            assertTrue(vistas.zipWithNext().none { (a, b) -> a.second.grupo == Grupo.LINEUP && b.second.grupo == Grupo.LINEUP })
            val lineup = vistas.filter { it.second.grupo == Grupo.LINEUP }
            assertTrue(lineup.zipWithNext().all { (a, b) -> b.first - a.first >= RondaCamaras.CADA_LINEUP_MS })
            assertEquals(14, lineup.take(14).map { it.second.id }.toSet().size) // pasan todas, con Malvín, antes de repetir
        }
    }

    @Test
    fun deLineupSeEligenHastaTres() {
        val todas = Camaras.TODAS.filter { it.grupo == Grupo.LINEUP }.map { it.id }.toSet()
        assertEquals(Camaras.LINEUP_DE_ENTRADA, Camaras.soloLineup(null))
        assertTrue("lineup_53" in Camaras.soloLineup(null))
        assertEquals(emptySet<String>(), Camaras.soloLineup(emptySet()))
        assertEquals(3, Camaras.soloLineup(todas).size)
        assertEquals(setOf("lineup_70"), Camaras.soloLineup(setOf("lineup_70", "antel_2strc")))
    }

    @Test
    fun laQueNoTieneSenalDescansaSinCastigarAlSitio() {
        val antel = (1..4).map { cam("a$it") }
        val r = RondaCamaras(antel)
        antel.take(3).forEach { r.anotar(it, ResultadoCamara.SIN_SENAL, 0) }
        repeat(2) { assertEquals("a4", r.siguiente(1)!!.id) }
        assertNull(r.siguiente(RondaCamaras.DESCANSO_SIN_SENAL_MS - 1, antel[3]))
    }

    @Test
    fun lineupDescansaDeMadrugada() {
        assertEquals((1..7).toList(), (0..23).filterNot { Camaras.horaDeLineup(it) })
        assertTrue(rotar(RondaCamaras(Camaras.TODAS, Random(3)) { false }, 200).none { it.second.grupo == Grupo.LINEUP })
        assertNull(RondaCamaras(listOf(cam("u", Grupo.LINEUP))) { false }.siguiente(0))
    }

    @Test
    fun lineupNoSeApuraSiLaRondaEmpiezaDeNuevoNiSiEsLaUnica() {
        val lista = listOf(cam("u1", Grupo.LINEUP), cam("u2", Grupo.LINEUP), cam("a1"), cam("a2"))
        val r = RondaCamaras(lista, ultimaLineup = 0)
        assertEquals(Grupo.ANTEL, r.siguiente(RondaCamaras.CADA_LINEUP_MS - 1, cam("a1"))!!.grupo)
        assertEquals(Grupo.LINEUP, r.siguiente(RondaCamaras.CADA_LINEUP_MS, cam("a1"))!!.grupo)
        assertNull(RondaCamaras(lista.take(2)).siguiente(RondaCamaras.CADA_LINEUP_MS * 2, lista[0])) // se queda la que está
    }

    @Test
    fun siLineupNoDaVideoNoSeInsiste() {
        val u = (1..3).map { cam("u$it", Grupo.LINEUP) }
        val r = RondaCamaras(u + cam("a1") + cam("a2"))
        u.take(2).forEach { r.anotar(it, ResultadoCamara.FALLO, 0) }
        assertEquals(Grupo.ANTEL, r.siguiente(RondaCamaras.DESCANSO_LINEUP_MS - 1, cam("a1"))!!.grupo)
        assertEquals(Grupo.LINEUP, r.siguiente(RondaCamaras.DESCANSO_LINEUP_MS, cam("a1"))!!.grupo)
    }

    @Test
    fun conUnaSolaNoHayOtra() {
        val c = cam("sola")
        assertNull(RondaCamaras(listOf(c)).siguiente(0, c))
        assertNull(RondaCamaras(emptyList()).siguiente(0))
    }

    @Test
    fun laQueMuestraPublicidadDescansaYDespuesVuelve() {
        val a = cam("a")
        val r = RondaCamaras(listOf(a))
        r.anotar(a, ResultadoCamara.PUBLICIDAD, 0)
        assertNull(r.siguiente(RondaCamaras.DESCANSO_PUBLICIDAD_MS - 1))
        assertEquals(a, r.siguiente(RondaCamaras.DESCANSO_PUBLICIDAD_MS))
    }

    @Test
    fun sinSesionDescansaElSitioEntero() {
        val libre = cam("libre", Grupo.LIBRES)
        val r = RondaCamaras(listOf(cam("a"), cam("b"), libre))
        r.anotar(cam("a"), ResultadoCamara.SIN_SESION, 0)
        repeat(4) { assertEquals(libre, r.siguiente(1)) }
    }

    @Test
    fun tresFallosSeguidosDescansanElSitioPeroNoLasLibres() {
        val antel = (1..5).map { cam("a$it") }
        val r = RondaCamaras(antel)
        antel.take(3).forEach { r.anotar(it, ResultadoCamara.FALLO, 0) }
        assertNull(r.siguiente(1))

        val libres = (1..5).map { cam("l$it", Grupo.LIBRES) }
        val s = RondaCamaras(libres)
        libres.take(3).forEach { s.anotar(it, ResultadoCamara.FALLO, 0) }
        assertNotNull(s.siguiente(1))
    }

    @Test
    fun unaBuenaCortaLaCuentaDeFallos() {
        val antel = (1..5).map { cam("a$it") }
        val r = RondaCamaras(antel)
        r.anotar(antel[0], ResultadoCamara.FALLO, 0)
        r.anotar(antel[1], ResultadoCamara.FALLO, 0)
        r.anotar(antel[2], ResultadoCamara.LISTA, 0)
        r.anotar(antel[3], ResultadoCamara.FALLO, 0)
        assertTrue(r.siguiente(1)!!.id in setOf("a3", "a5"))
    }

    @Test
    fun leeLaDireccionDeIpcam() {
        val html = "var groupaddress = 'http://g2.x/'; var address = 'http://s5.x/';\nvar streamid = 'abc123';"
        assertEquals("http://s5.x/streams/abc123/stream.m3u8", Camaras.direccionIpcam(html))
        assertNull(Camaras.direccionIpcam("var address = 'http://s5.x/'; var streamid = '';"))
    }
}
