package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.data.estiloSalvapantallas
import uy.adrian.miradio.data.modoSalvapantallas
import uy.adrian.miradio.ui.anchoSegmentos
import uy.adrian.miradio.ui.anchoSegmentosMaximo
import uy.adrian.miradio.ui.puntoDeFuga
import uy.adrian.miradio.ui.curva
import uy.adrian.miradio.ui.xDeMuestra
import uy.adrian.miradio.ui.numeroDeReacomodo
import uy.adrian.miradio.ui.posicionLissajous
import uy.adrian.miradio.ui.reboteDvd
import uy.adrian.miradio.ui.triangular

class SalvapantallasTest {
    @Test
    fun migraLaPrefVieja() {
        // Sin elección nueva: "nunca" apaga y todo lo demás es en movimiento
        assertEquals("no", modoSalvapantallas(null, "nunca"))
        assertEquals("movimiento", modoSalvapantallas(null, "siempre"))
        assertEquals("movimiento", modoSalvapantallas(null, "tele"))
        assertEquals("movimiento", modoSalvapantallas(null, null))
        // La elección nueva manda sobre la vieja
        assertEquals("si", modoSalvapantallas("si", "nunca"))
        assertEquals("no", modoSalvapantallas("no", "siempre"))
        assertEquals("movimiento", modoSalvapantallas("movimiento", "nunca"))
        // Un valor raro se trata como si no existiera
        assertEquals("movimiento", modoSalvapantallas("xyz", "siempre"))
    }

    @Test
    fun estiloValido() {
        listOf("tunel", "ondas", "reloj", "noche").forEach { assertEquals(it, estiloSalvapantallas(it)) }
        assertEquals("clasica", estiloSalvapantallas("clasica"))
        assertEquals("clasica", estiloSalvapantallas(null))
        assertEquals("clasica", estiloSalvapantallas("otro"))
    }

    @Test
    fun lissajousQuedaEnElEspacioLibreYEsContinuo() {
        var antes = posicionLissajous(0.0, 400f, 300f)
        var t = 0.0
        while (t < 1200.0) {
            val p = posicionLissajous(t, 400f, 300f)
            assertTrue(p.x in 0f..400f && p.y in 0f..300f)
            // Medio segundo: nunca salta más que unos pocos px (sin tirones)
            assertTrue("salto en t=$t", Math.abs(p.x - antes.x) < 4f && Math.abs(p.y - antes.y) < 4f)
            antes = p
            t += 0.5
        }
    }

    @Test
    fun lissajousRecorreTodoElEspacio() {
        var minX = Float.MAX_VALUE; var maxX = -1f; var minY = Float.MAX_VALUE; var maxY = -1f
        var t = 0.0
        while (t < 3000.0) {
            val p = posicionLissajous(t, 100f, 100f)
            minX = minOf(minX, p.x); maxX = maxOf(maxX, p.x); minY = minOf(minY, p.y); maxY = maxOf(maxY, p.y)
            t += 1.0
        }
        assertTrue(minX < 5f && maxX > 95f && minY < 5f && maxY > 95f)
    }

    @Test
    fun lissajousSinEspacioLibre() {
        val p = posicionLissajous(123.0, 0f, -5f)
        assertEquals(0f, p.x, 0f)
        assertEquals(0f, p.y, 0f)
    }

    @Test
    fun triangularRebota() {
        assertEquals(0.0, triangular(0.0, 10.0), 1e-9)
        assertEquals(7.0, triangular(7.0, 10.0), 1e-9)
        assertEquals(10.0, triangular(10.0, 10.0), 1e-9)
        assertEquals(8.0, triangular(12.0, 10.0), 1e-9)
        assertEquals(0.0, triangular(20.0, 10.0), 1e-9)
        assertEquals(3.0, triangular(23.0, 10.0), 1e-9)
        assertEquals(3.0, triangular(-3.0, 10.0), 1e-9)
        assertEquals(0.0, triangular(5.0, 0.0), 1e-9)
    }

    @Test
    fun reboteDvdVaEnDiagonalYRebotaContraLosBordes() {
        val vel = 20f
        val inicio = reboteDvd(0.0, 500f, 300f, vel)
        assertEquals(150f, inicio.x, 0.01f)
        assertEquals(180f, inicio.y, 0.01f)
        // Un segundo después avanzó en x e y a la vez (diagonal)
        val uno = reboteDvd(1.0, 500f, 300f, vel)
        assertTrue(uno.x != inicio.x && uno.y != inicio.y)
        // Siempre dentro, y la velocidad es constante: entre dos instantes cercanos el paso es el mismo (salvo en el rebote)
        var t = 0.0
        var rebotes = 0
        var antes = inicio
        while (t < 600.0) {
            val p = reboteDvd(t, 500f, 300f, vel)
            assertTrue(p.x in 0f..500f && p.y in 0f..300f)
            val paso = Math.hypot((p.x - antes.x).toDouble(), (p.y - antes.y).toDouble())
            assertTrue("paso $paso en t=$t", paso <= vel * 0.5 + 0.01)
            if (paso < vel * 0.5 - 0.5) rebotes++
            antes = p
            t += 0.5
        }
        assertTrue("tiene que rebotar alguna vez", rebotes > 0)
    }

    @Test
    fun reboteSinEspacioLibreQuedaQuieto() {
        val p = reboteDvd(50.0, 0f, 0f, 20f)
        assertEquals(0f, p.x, 0f)
        assertEquals(0f, p.y, 0f)
    }

    @Test
    fun reacomodoCadaCincoMinutos() {
        assertEquals(0, numeroDeReacomodo(0.0))
        assertEquals(0, numeroDeReacomodo(299.0))
        assertEquals(1, numeroDeReacomodo(300.0))
        assertEquals(3, numeroDeReacomodo(950.0))
    }

    @Test
    fun horaEnSegmentosConElUnoAngosto() {
        // "11:08" ya no deja el hueco del 1 de DSEG7: ocupa menos que "00:00" y nunca más
        assertTrue(anchoSegmentos("11:08") < anchoSegmentos("00:08"))
        assertEquals(anchoSegmentosMaximo("00:00"), anchoSegmentos("00:00"), 1e-6f)
        listOf("11:11", "12:34", "20:00", "09:59").forEach { assertTrue(anchoSegmentos(it) <= anchoSegmentosMaximo("00:00") + 1e-6f) }
        assertEquals(anchoSegmentos("10"), anchoSegmentos("01"), 1e-6f)
    }

    @Test
    fun puntoDeFugaPaseaSinSalirse() {
        var minX = 1f; var maxX = 0f
        var t = 0.0
        while (t < 600.0) {
            val p = puntoDeFuga(t, 0.17f)
            assertTrue(p.x in 0.3f..0.7f && p.y in 0.3f..0.7f)
            minX = minOf(minX, p.x); maxX = maxOf(maxX, p.x)
            t += 0.5
        }
        // Se mueve de verdad (el centro blanco no queda quieto)
        assertTrue(maxX - minX > 0.2f)
    }

    @Test
    fun ondasGravesALaIzquierdaYAgudosALaDerecha() {
        val ys = FloatArray(17 * 8 + 1)
        val graves = FloatArray(16).also { it[1] = 0.3f }
        curva(graves, 500f, 1000f, 400f, ys)
        val arriba = ys.indices.minByOrNull { ys[it] }!!
        // Sube (y menor) y del lado izquierdo; las puntas quedan en el medio
        assertTrue(ys[arriba] < 400f && xDeMuestra(arriba, ys.size - 1, 17) < 0.25f)
        assertEquals(500f, ys[0], 0.01f)
        assertEquals(500f, ys[ys.size - 1], 0.01f)
        val agudos = FloatArray(16).also { it[14] = -0.3f }
        curva(agudos, 500f, 1000f, 400f, ys)
        val abajo = ys.indices.maxByOrNull { ys[it] }!!
        assertTrue(ys[abajo] > 600f && xDeMuestra(abajo, ys.size - 1, 17) > 0.75f)
    }
}
