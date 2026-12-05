package uy.adrian.miradio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsumoTest {
    @Test
    fun consumoPorDeltas() {
        var e = Consumo.Estado(mes = "2026-12", ultima = -1, total = 0, medidos = 0)
        e = Consumo.sumar(e, 1_000, medida = true, mes = "2026-12")   // primera lectura: punto de partida
        assertEquals(0L, e.total)
        e = Consumo.sumar(e, 1_500, medida = true, mes = "2026-12")
        assertEquals(500L, e.total); assertEquals(500L, e.medidos)
        e = Consumo.sumar(e, 1_700, medida = false, mes = "2026-12")  // Wi-Fi: solo al total
        assertEquals(700L, e.total); assertEquals(500L, e.medidos)
        e = Consumo.sumar(e, 300, medida = true, mes = "2026-12")     // se reinició el teléfono
        assertEquals(1_000L, e.total); assertEquals(800L, e.medidos)
    }

    @Test
    fun alCambiarDeMesSeCortaLaLectura() {
        var e = Consumo.Estado(mes = "2026-12", ultima = 300, total = 1_000, medidos = 800)
        // Lo que creció desde la última lectura (pudo ser del mes pasado) no va al mes nuevo
        e = Consumo.sumar(e, 400, medida = true, mes = "2027-01")
        assertEquals("2027-01", e.mes); assertEquals(0L, e.total); assertEquals(0L, e.medidos)
        assertEquals(400L, e.ultima)
        e = Consumo.sumar(e, 500, medida = true, mes = "2027-01")
        assertEquals(100L, e.total); assertEquals(100L, e.medidos)
    }

    @Test
    fun tope() {
        assertTrue(Consumo.pasaElTope(500L * 1_048_576L, 500))
        assertFalse(Consumo.pasaElTope(499L * 1_048_576L, 500))
        assertFalse(Consumo.pasaElTope(Long.MAX_VALUE, 0))
    }
}
