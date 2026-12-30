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
import uy.adrian.miradio.data.esDeNocheEnMontevideo
import kotlin.random.Random

class CamarasTest {
    private fun cam(id: String, g: Grupo = Grupo.ANTEL) = Camara(id, id, FuenteCamara.WEB, "https://x/$id", g)

    @Test
    fun laListaNoRepiteYTieneLosDosGrupos() {
        assertEquals(Camaras.TODAS.size, Camaras.TODAS.map { it.id }.toSet().size)
        assertEquals(Camaras.TODAS.size, Camaras.TODAS.map { it.url }.toSet().size)
        assertEquals(mapOf(Grupo.LIBRES to 15, Grupo.ANTEL to 27), Camaras.TODAS.groupingBy { it.grupo }.eachCount())
    }

    @Test
    fun pasaTodasAntesDeRepetir() {
        val r = RondaCamaras((1..6).map { cam("c$it") }, Random(1))
        assertEquals(6, (1..6).map { r.siguiente(0)!!.id }.toSet().size)
    }

    @Test
    fun siSeRenuevaLaSesionAntelVuelveEnseguida() {
        val libre = cam("l", Grupo.LIBRES)
        val r = RondaCamaras(listOf(cam("a"), cam("b"), libre), Random(3))
        r.anotar(cam("a"), ResultadoCamara.SIN_SESION, 0)
        assertNull(r.siguiente(1_000, libre))
        r.despertar(Grupo.ANTEL)
        assertEquals(Grupo.ANTEL, r.siguiente(1_000, libre)!!.grupo)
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

    @Test
    fun laQueNoTieneSenalDescansaSinCastigarAlSitio() {
        val antel = (1..4).map { cam("a$it") }
        val r = RondaCamaras(antel)
        antel.take(3).forEach { r.anotar(it, ResultadoCamara.SIN_SENAL, 0) }
        repeat(2) { assertEquals("a4", r.siguiente(1)!!.id) }
        assertNull(r.siguiente(RondaCamaras.DESCANSO_SIN_SENAL_MS - 1, antel[3]))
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
        assertEquals(libre, r.siguiente(RondaCamaras.DESCANSO_SIN_SESION_MS - 1))
        assertEquals(Grupo.ANTEL, r.siguiente(RondaCamaras.DESCANSO_SIN_SESION_MS, libre)!!.grupo)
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
    fun sabeCuandoEsDeNocheEnMontevideo() {
        fun noche(cuando: String) = esDeNocheEnMontevideo(java.time.Instant.parse("$cuando:00-03:00".let { java.time.OffsetDateTime.parse(it).toInstant().toString() }).toEpochMilli())
        // Verano: el sol sale 5:30 y se pone 20:05. Invierno: 7:50 y 17:40
        assertEquals(listOf(true, false, false, false, true), listOf("04:45", "05:45", "13:00", "19:55", "20:45").map { noche("2026-12-27T$it") })
        assertEquals(listOf(true, false, false, false, true), listOf("07:10", "08:05", "13:00", "17:30", "18:20").map { noche("2026-06-21T$it") })
    }

    @Test
    fun leeLaDireccionDeIpcam() {
        val html = "var groupaddress = 'http://g2.x/'; var address = 'http://s5.x/';\nvar streamid = 'abc123';"
        assertEquals("http://s5.x/streams/abc123/stream.m3u8", Camaras.direccionIpcam(html))
        assertNull(Camaras.direccionIpcam("var address = 'http://s5.x/'; var streamid = '';"))
    }
}
