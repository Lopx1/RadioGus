package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.ui.Bloque
import uy.adrian.miradio.ui.CAJAS_HORIZONTAL
import uy.adrian.miradio.ui.CAJAS_KNOB_HORIZONTAL
import uy.adrian.miradio.ui.CAJAS_KNOB_VERTICAL
import uy.adrian.miradio.ui.CAJAS_VERTICAL
import uy.adrian.miradio.ui.Caja
import uy.adrian.miradio.ui.Diseno
import uy.adrian.miradio.ui.IMAN
import uy.adrian.miradio.ui.IMAN_TV
import uy.adrian.miradio.ui.LETRAS_FABRICA_H
import uy.adrian.miradio.ui.Letra
import uy.adrian.miradio.ui.MIN_H
import uy.adrian.miradio.ui.MIN_W
import uy.adrian.miradio.ui.MODO_LETRA
import uy.adrian.miradio.ui.MODO_MOVER
import uy.adrian.miradio.ui.PASO_TV
import uy.adrian.miradio.ui.TipoDial
import uy.adrian.miradio.ui.acomodar
import uy.adrian.miradio.ui.ayudaEdicion
import uy.adrian.miradio.ui.estirarHacia
import uy.adrian.miradio.ui.imantarMover
import uy.adrian.miradio.ui.medidaCartel
import uy.adrian.miradio.ui.moverPaso
import uy.adrian.miradio.ui.ubicarCarteles

class EdicionDisenoTest {
    private val tol = 1e-4f

    @Test
    fun elPasoDelControlNoQuedaPegadoPorElIman() {
        // El imán del control es menos de la mitad del paso
        assertTrue(IMAN_TV < PASO_TV / 2f)
        // Un bloque pegado a otro: un paso lo separa PASO_TV y el imán del control no lo vuelve a pegar
        val otra = Caja(0.5f, 0f, 0.3f, 0.3f)
        val pegado = Caja(0.2f, 0.5f, 0.3f, 0.2f) // borde derecho justo en 0.5
        val despues = imantarMover(moverPaso(pegado, -PASO_TV, 0f), listOf(otra), IMAN_TV)
        assertEquals(pegado.x - PASO_TV, despues.caja.x, tol)
        // Con el imán del dedo (igual al paso viejo de 0.02) sí se hubiera vuelto a pegar
        val viejo = imantarMover(moverPaso(pegado, -0.02f, 0f), listOf(otra), IMAN)
        assertEquals(pegado.x, viejo.caja.x, tol)
        // En cambio, a una distancia menor que el imán del control sí se pega (sirve para alinear)
        val cerca = imantarMover(Caja(0.2f + 0.005f, 0.5f, 0.3f, 0.2f), listOf(otra), IMAN_TV)
        assertEquals(0.2f, cerca.caja.x, tol)
    }

    @Test
    fun moverPasoNoSeSaleDelArea() {
        val c = moverPaso(Caja(0.01f, 0.9f, 0.3f, 0.1f), -PASO_TV, PASO_TV)
        assertEquals(0f, c.x, tol)
        assertEquals(0.9f, c.y, tol)
    }

    @Test
    fun estirarHaciaUsaElMismoMinimoQueElDedo() {
        var c = Caja(0.1f, 0.1f, 0.2f, 0.15f)
        repeat(20) { c = estirarHacia(c, -PASO_TV, -PASO_TV, porIzquierda = false, porArriba = false) }
        assertEquals(MIN_W, c.w, tol)
        assertEquals(MIN_H, c.h, tol)
        // Contra el borde derecho crece hacia la izquierda con el borde derecho fijo, y nunca se sale
        val borde = estirarHacia(Caja(0.8f, 0.2f, 0.2f, 0.2f), -PASO_TV, 0f, porIzquierda = true, porArriba = false)
        assertEquals(0.24f, borde.w, tol)
        assertEquals(1f, borde.x + borde.w, tol)
        // Una caja que ya ocupaba todo el ancho no explota
        val toda = estirarHacia(Caja(0f, 0f, 1f, 1f), PASO_TV, PASO_TV, porIzquierda = false, porArriba = false)
        assertEquals(1f, toda.w, tol)
    }

    @Test
    fun losPasosSeguidosDejanTodoSinEncimarse() {
        var cajas: Map<Bloque, Caja> = CAJAS_HORIZONTAL
        // Mover el visor a la derecha varios pasos, y estirar las memorias: siempre acomodado
        repeat(6) {
            val nueva = moverPaso(cajas.getValue(Bloque.VISOR), PASO_TV, 0f)
            cajas = acomodar(cajas + (Bloque.VISOR to imantarMover(nueva, cajas.filterKeys { it != Bloque.VISOR }.values, IMAN_TV).caja), Bloque.VISOR)
        }
        repeat(6) {
            val nueva = estirarHacia(cajas.getValue(Bloque.DIAL), PASO_TV, -PASO_TV, porIzquierda = false, porArriba = false)
            cajas = acomodar(cajas + (Bloque.DIAL to nueva), Bloque.DIAL)
        }
        val lista = cajas.values.toList()
        for (i in lista.indices) for (j in i + 1 until lista.size) {
            assertFalse(uy.adrian.miradio.ui.seEnciman(lista[i], lista[j], 1e-3f))
        }
        cajas.values.forEach { assertTrue(it.w >= MIN_W - tol && it.h >= MIN_H - tol) }
    }

    @Test
    fun restablecerTodoVuelveLosDosModosLasDosPosicionesYLasLetras() {
        val tocado = Diseno(
            dial = TipoDial.REGLA,
            horizontal = mapOf(Bloque.VISOR to Caja(0f, 0f, 0.3f, 0.3f)),
            vertical = mapOf(Bloque.VISOR to Caja(0f, 0f, 0.3f, 0.3f)),
            knobH = mapOf(Bloque.VISOR to Caja(0f, 0f, 0.3f, 0.3f)),
            knobV = mapOf(Bloque.VISOR to Caja(0f, 0f, 0.3f, 0.3f)),
            letrasH = mapOf(Letra.VISOR_NUMERO to 2.5f),
            letrasV = mapOf(Letra.MEMORIAS_NUMERO to 0.5f),
        )
        val r = tocado.reiniciadoTodo()
        assertEquals(CAJAS_HORIZONTAL, r.horizontal)
        assertEquals(CAJAS_VERTICAL, r.vertical)
        assertEquals(CAJAS_KNOB_HORIZONTAL, r.knobH)
        assertEquals(CAJAS_KNOB_VERTICAL, r.knobV)
        assertEquals(LETRAS_FABRICA_H, r.letrasH)
        assertTrue(r.letrasV.isEmpty())
        // Lo que no es lugar ni letra no cambia
        assertEquals(tocado.dial, r.dial)
        assertEquals(tocado.colores, r.colores)
        // "Reiniciar" de adentro de la edición, en cambio, toca solo lo que se está viendo
        val uno = tocado.reiniciado(horizontal = true)
        assertEquals(CAJAS_HORIZONTAL, uno.horizontal)
        assertNotEquals(CAJAS_VERTICAL, uno.vertical)
        assertEquals(tocado.knobH, uno.knobH)
    }

    @Test
    fun ayudaDeUnaLinea() {
        for (modo in 0..3) for (b in listOf<Bloque?>(null) + Bloque.entries) {
            val (a, b2) = ayudaEdicion(b, modo)
            assertTrue((a + b2).isNotBlank() && !(a + b2).contains('\n'))
        }
        assertTrue(ayudaEdicion(Bloque.VISOR, MODO_MOVER).first.contains("MOVER"))
        assertTrue(ayudaEdicion(Bloque.VISOR, MODO_LETRA).first.contains("LETRA"))
    }

    @Test
    fun cartelesSiempreAdentroYSinPisarse() {
        val ancho = 360f
        val alto = 600f
        // Cuatro bloques chicos pegados a los bordes y entre sí
        val centros = listOf(5f to 5f, 355f to 595f, 180f to 300f, 190f to 310f, 0f to 600f)
        val tamanos = centros.map { medidaCartel(2, 40f, 30f).let { m -> m.ancho to m.alto } }
        val r = ubicarCarteles(centros, tamanos, ancho, alto)
        r.forEach {
            assertTrue(it.x >= -tol && it.y >= -tol && it.x + it.w <= ancho + tol && it.y + it.h <= alto + tol)
        }
        for (i in r.indices) for (j in i + 1 until r.size) assertFalse("$i y $j", r[i].seEncima(r[j]))
    }

    @Test
    fun cartelUnaLetraSiempreEnFilasYDosElegiLoQueEntra() {
        assertFalse(medidaCartel(1, 500f, 500f).deLado)
        assertTrue(medidaCartel(2, 400f, 100f).deLado)
        assertFalse(medidaCartel(2, 180f, 300f).deLado)
    }
}
