package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.data.SesionAntel
import uy.adrian.miradio.ui.Renovacion
import uy.adrian.miradio.ui.conResultado

class SesionAntelTest {
    private val hora = 60 * 60_000L
    private val t0 = 1_798_480_000_000L

    @Test
    fun sinSesionNoPideNada() = assertFalse(SesionAntel().tocaRenovar(t0))

    @Test
    fun recienIniciadaSeRenuevaYDespuesCadaDosHoras() {
        val s = SesionAntel().vista(t0, t0 + 8 * hora)
        assertTrue(s.tocaRenovar(t0))
        val r = s.renovo(t0 + 1, t0 + 8 * hora + 1)
        assertFalse(r.tocaRenovar(t0 + hora))
        assertTrue(r.tocaRenovar(t0 + 1 + 2 * hora))
        assertEquals(t0, r.desde)
    }

    @Test
    fun verLaMismaSesionNoCambiaNada() {
        val r = SesionAntel().vista(t0, t0 + 8 * hora).renovo(t0, t0 + 9 * hora)
        assertEquals(r, r.vista(t0 + hora, t0 + 9 * hora))
    }

    @Test
    fun siPideLaClaveNoInsisteHastaQueElUsuarioEntre() {
        val s = SesionAntel(t0, t0 + 8 * hora, t0).pideClave(t0 + hora)
        assertFalse(s.tocaRenovar(t0 + 20 * hora))
        assertTrue(s.vista(t0 + 21 * hora, t0 + 29 * hora).tocaRenovar(t0 + 21 * hora))
    }

    @Test
    fun hayQueEntrarSinSesionVencidaOSiPidioLaClave() {
        val s = SesionAntel(t0, t0 + 8 * hora, t0)
        assertTrue(SesionAntel().hayQueEntrar(t0))
        assertFalse(s.hayQueEntrar(t0 + hora))
        assertTrue(s.hayQueEntrar(t0 + 8 * hora))
        assertTrue(s.pideClave(t0 + hora).hayQueEntrar(t0 + 2 * hora))
        assertFalse(SesionAntel().renovo(t0, t0 + 8 * hora).hayQueEntrar(t0 + hora))
    }

    @Test
    fun siElRelojVuelveAtrasNoQuedaTrabada() = assertTrue(SesionAntel(t0, t0 + 8 * hora, t0).tocaRenovar(t0 - 48 * hora))

    @Test
    fun elResumenDiceComoEsta() {
        val s = SesionAntel(t0, t0 + 8 * hora, t0)
        assertEquals("Iniciar sesión en este aparato", SesionAntel().resumen(t0))
        assertEquals("Sesión abierta, se renueva sola", s.resumen(t0))
        assertEquals("Sesión vencida: entrar de nuevo", s.resumen(t0 + 9 * hora))
        assertEquals("Sesión abierta hace 5 h, se renueva sola", s.resumen(t0 + 5 * hora))
        val larga = SesionAntel(t0, t0 + 80 * hora, t0 + 72 * hora)
        assertEquals("Sesión abierta hace 3 días, se renueva sola", larga.resumen(t0 + 73 * hora))
        assertEquals("Sesión vencida (duró 3 días): entrar de nuevo", larga.pideClave(t0 + 74 * hora).resumen(t0 + 81 * hora))
    }

    @Test
    fun elResultadoDeRenovarQuedaAnotado() {
        val s = SesionAntel(t0, t0 + 8 * hora, t0)
        val ahora = t0 + 2 * hora
        assertEquals(SesionAntel(t0, ahora + 8 * hora, ahora), s.conResultado(Renovacion.RENOVADA, ahora, ahora + 8 * hora))
        assertEquals(s.pideClave(ahora), s.conResultado(Renovacion.PIDE_CLAVE, ahora, 0))
        assertEquals(s, s.conResultado(Renovacion.NO_SE_PUDO, ahora, 0))
        assertEquals(SesionAntel(), s.conResultado(Renovacion.SIN_SESION, ahora, 0))
    }
}
