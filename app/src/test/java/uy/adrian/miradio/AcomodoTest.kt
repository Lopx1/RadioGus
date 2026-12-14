package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.ui.Bloque
import uy.adrian.miradio.ui.CAJAS_HORIZONTAL
import uy.adrian.miradio.ui.CAJAS_KNOB_HORIZONTAL
import uy.adrian.miradio.ui.CAJAS_KNOB_VERTICAL
import uy.adrian.miradio.ui.CAJAS_VERTICAL
import uy.adrian.miradio.ui.Caja
import uy.adrian.miradio.ui.DisenoListo
import uy.adrian.miradio.ui.MIN_H
import uy.adrian.miradio.ui.MIN_W
import uy.adrian.miradio.ui.TipoDial
import uy.adrian.miradio.ui.acomodar
import uy.adrian.miradio.ui.estirarHacia
import uy.adrian.miradio.ui.estiraPorArriba
import uy.adrian.miradio.ui.estiraPorIzquierda
import uy.adrian.miradio.ui.imantarEstirar
import uy.adrian.miradio.ui.imantarMover
import uy.adrian.miradio.ui.normalizar
import uy.adrian.miradio.ui.seEnciman
import kotlin.random.Random

class AcomodoTest {

    private val tol = 1e-3f

    private fun sinEncimar(m: Map<Bloque, Caja>, contexto: String = "") {
        val lista = m.entries.toList()
        for (i in lista.indices) for (j in i + 1 until lista.size) {
            val (a, ca) = lista[i]
            val (b, cb) = lista[j]
            assertFalse("$a y $b encimados: $ca / $cb $contexto", seEnciman(ca, cb, tol))
        }
    }

    private fun adentro(m: Map<Bloque, Caja>, contexto: String = "") {
        m.forEach { (b, c) ->
            assertTrue("$b fuera del área: $c $contexto",
                c.x >= -tol && c.y >= -tol && c.x + c.w <= 1 + tol && c.y + c.h <= 1 + tol && c.w > 0 && c.h > 0)
        }
    }

    private fun igual(a: Caja, b: Caja, msg: String = "") {
        assertEquals("x $msg", a.x, b.x, tol)
        assertEquals("y $msg", a.y, b.y, tol)
        assertEquals("w $msg", a.w, b.w, tol)
        assertEquals("h $msg", a.h, b.h, tol)
    }

    @Test
    fun loQueNoSeEncimaNoSeToca() {
        listOf(CAJAS_HORIZONTAL, CAJAS_VERTICAL, CAJAS_KNOB_HORIZONTAL, CAJAS_KNOB_VERTICAL).forEach { cajas ->
            val r = acomodar(cajas, null)
            cajas.forEach { (b, c) -> igual(c, r.getValue(b), b.name) }
            cajas.keys.forEach { m ->
                val r2 = acomodar(cajas, m)
                cajas.forEach { (b, c) -> igual(c, r2.getValue(b), "$b con $m mandando") }
            }
        }
    }

    @Test
    fun losDisenosListosNoSeEnciman() {
        val regla = Bloque.entries.toSet() - Bloque.SINTONIA
        DisenoListo.entries.forEach { d ->
            listOf(true, false).forEach { h ->
                // La Regla no tiene perilla de sintonía; el Knob tiene los 5 bloques
                assertEquals(regla, d.cajas(h, TipoDial.REGLA).keys)
                assertEquals(Bloque.entries.toSet(), d.cajas(h, TipoDial.KNOB).keys)
            }
            listOf(d.horizontal, d.vertical, d.knobHorizontal, d.knobVertical).forEach { cajas ->
                sinEncimar(cajas, d.name)
                adentro(cajas, d.name)
                cajas.values.forEach { assertTrue("${d.name} muy chico: $it", it.w >= MIN_W - tol && it.h >= MIN_H - tol) }
            }
        }
    }

    @Test
    fun elPisadoSeCorreLoMenosPosible() {
        // A a la izquierda, B a la derecha; A se estira 0.1 sobre B: B se corre a la derecha solo 0.1
        val cajas = mapOf(
            Bloque.VISOR to Caja(0f, 0f, 0.6f, 0.5f),
            Bloque.DIAL to Caja(0.5f, 0f, 0.3f, 0.5f),
        )
        val r = acomodar(cajas, Bloque.VISOR)
        igual(Caja(0f, 0f, 0.6f, 0.5f), r.getValue(Bloque.VISOR))
        igual(Caja(0.6f, 0f, 0.3f, 0.5f), r.getValue(Bloque.DIAL))
    }

    @Test
    fun cascada() {
        // Tres en fila tocándose; el primero se corre a la derecha y empuja a los otros dos
        val cajas = mapOf(
            Bloque.VISOR to Caja(0.05f, 0f, 0.3f, 0.3f),
            Bloque.DIAL to Caja(0.3f, 0f, 0.3f, 0.3f),
            Bloque.BOTONES to Caja(0.6f, 0f, 0.3f, 0.3f),
            Bloque.MEMORIAS to Caja(0f, 0.6f, 1f, 0.4f),
        )
        val r = acomodar(cajas, Bloque.VISOR)
        sinEncimar(r)
        adentro(r)
        igual(cajas.getValue(Bloque.VISOR), r.getValue(Bloque.VISOR))
        igual(cajas.getValue(Bloque.MEMORIAS), r.getValue(Bloque.MEMORIAS), "memorias no se tocan")
    }

    @Test
    fun siNoEntraSeAchica() {
        // El que manda ocupa casi todo el ancho y alto 0.9: el otro solo entra achicado abajo
        val cajas = mapOf(
            Bloque.VISOR to Caja(0f, 0f, 1f, 0.88f),
            Bloque.DIAL to Caja(0.2f, 0.5f, 0.5f, 0.4f),
        )
        val r = acomodar(cajas, Bloque.VISOR)
        sinEncimar(r)
        adentro(r)
        igual(cajas.getValue(Bloque.VISOR), r.getValue(Bloque.VISOR))
        val d = r.getValue(Bloque.DIAL)
        assertEquals(0.5f, d.w, tol)   // el ancho entra entero
        assertEquals(0.12f, d.h, tol)  // el alto se achica a lo que hay
        assertTrue(d.h >= MIN_H)
    }

    @Test
    fun elQueMandaTapaTodo() {
        val cajas = mapOf(
            Bloque.VISOR to Caja(0f, 0f, 1f, 1f),
            Bloque.DIAL to Caja(0.1f, 0.1f, 0.3f, 0.3f),
            Bloque.BOTONES to Caja(0.5f, 0.5f, 0.3f, 0.3f),
            Bloque.MEMORIAS to Caja(0f, 0.6f, 1f, 0.4f),
        )
        val r = acomodar(cajas, Bloque.VISOR)
        sinEncimar(r)
        adentro(r)
        r.values.forEach { assertTrue("muy chico: $it", it.w >= MIN_W - tol && it.h >= MIN_H - tol) }
    }

    @Test
    fun guardadoEncimadoSeArregla() {
        val cajas = mapOf(
            Bloque.VISOR to Caja(0f, 0f, 0.6f, 0.6f),
            Bloque.DIAL to Caja(0.1f, 0.1f, 0.6f, 0.6f),
            Bloque.BOTONES to Caja(0.2f, 0.2f, 0.6f, 0.6f),
            Bloque.MEMORIAS to Caja(0.3f, 0.3f, 0.6f, 0.6f),
        )
        val r = acomodar(cajas, null)
        sinEncimar(r)
        adentro(r)
    }

    @Test
    fun cajasRotasSeNormalizan() {
        val c = normalizar(Caja(Float.NaN, 2f, -1f, 5f))
        assertTrue(c.x >= 0f && c.y >= 0f && c.x + c.w <= 1f && c.y + c.h <= 1f)
        assertTrue(c.w >= MIN_W && c.h >= MIN_H)
    }

    @Test
    fun alAzar() {
        val azar = Random(20261205)
        repeat(800) { vuelta ->
            val cantidad = 2 + azar.nextInt(4)
            val bloques = Bloque.entries.shuffled(azar).take(cantidad)
            val cajas = bloques.associateWith {
                val w = 0.05f + azar.nextFloat() * 1.0f
                val h = 0.05f + azar.nextFloat() * 1.0f
                Caja(azar.nextFloat() * 1.1f - 0.05f, azar.nextFloat() * 1.1f - 0.05f, w, h)
            }
            val manda = if (azar.nextInt(4) == 0) null else bloques.random(azar)
            val r = acomodar(cajas, manda)
            val ctx = "(vuelta $vuelta, manda $manda, entrada $cajas, salida $r)"
            assertEquals(cajas.keys, r.keys)
            sinEncimar(r, ctx)
            adentro(r, ctx)
            if (manda != null) {
                // El que manda no se mueve, salvo que ocupe tanto que los demás no entren al costado
                val m = normalizar(cajas.getValue(manda))
                val hayCostado = m.x >= MIN_W || 1f - m.x - m.w >= MIN_W || m.y >= MIN_H || 1f - m.y - m.h >= MIN_H
                if (hayCostado) igual(m, r.getValue(manda), "manda se movió $ctx")
            }
        }
    }

    @Test
    fun alAzarDesdeDisenosValidos() {
        // Como en la pantalla: se parte de un diseño sin encimar y se arrastra o estira uno
        val azar = Random(7)
        repeat(600) { vuelta ->
            val base = listOf(
                CAJAS_HORIZONTAL, CAJAS_VERTICAL, DisenoListo.AUTO.horizontal, DisenoListo.GIGANTES.vertical,
                CAJAS_KNOB_HORIZONTAL, CAJAS_KNOB_VERTICAL, DisenoListo.AUTO.knobVertical, DisenoListo.GIGANTES.knobHorizontal,
            ).random(azar)
            val b = base.keys.random(azar)
            val c = base.getValue(b)
            val w = (c.w + azar.nextFloat() * 0.6f - 0.3f).coerceIn(MIN_W, 1f)
            val h = (c.h + azar.nextFloat() * 0.6f - 0.3f).coerceIn(MIN_H, 1f)
            val movida = Caja(azar.nextFloat() * (1f - w), azar.nextFloat() * (1f - h), w, h)
            val r = acomodar(base + (b to movida), b)
            val ctx = "(vuelta $vuelta, $b a $movida, salida $r)"
            sinEncimar(r, ctx)
            adentro(r, ctx)
            r.values.forEach { assertTrue("muy chico $ctx", it.w >= MIN_W * 0.5f - tol && it.h >= MIN_H * 0.5f - tol) }
        }
    }

    @Test
    fun cincoBloquesKnob() {
        // Arrastrar la perilla de sintonía encima de las memorias (fila de abajo): nada se encima
        val base = CAJAS_KNOB_HORIZONTAL
        val movida = Caja(0.45f, 0.55f, 0.2f, 0.45f)
        val r = acomodar(base + (Bloque.SINTONIA to movida), Bloque.SINTONIA)
        assertEquals(5, r.size)
        sinEncimar(r)
        adentro(r)
        igual(movida, r.getValue(Bloque.SINTONIA))
        // La fila de arriba (visor y ventana) no tiene por qué moverse
        igual(base.getValue(Bloque.VISOR), r.getValue(Bloque.VISOR))
        igual(base.getValue(Bloque.DIAL), r.getValue(Bloque.DIAL))
    }

    @Test
    fun cincoEncimadosSeArreglan() {
        val todos = Bloque.entries.associateWith { Caja(0.1f, 0.1f, 0.7f, 0.7f) }
        val r = acomodar(todos, null)
        sinEncimar(r)
        adentro(r)
        val r2 = acomodar(todos, Bloque.SINTONIA)
        sinEncimar(r2)
        adentro(r2)
        igual(Caja(0.1f, 0.1f, 0.7f, 0.7f), r2.getValue(Bloque.SINTONIA))
    }

    @Test
    fun imanAlMover() {
        val otra = Caja(0.5f, 0f, 0.3f, 0.3f)
        // Borde derecho a 0.015 del izquierdo de la otra: se pega
        val r = imantarMover(Caja(0.185f, 0.4f, 0.3f, 0.2f), listOf(otra))
        assertEquals(0.2f, r.caja.x, tol)
        assertTrue(r.guiasX.any { kotlin.math.abs(it - 0.5f) < tol })
        // Lejos de todo: no se toca
        val lejos = imantarMover(Caja(0.3f, 0.4f, 0.1f, 0.2f), listOf(otra))
        assertEquals(0.3f, lejos.caja.x, tol)
        assertTrue(lejos.guiasX.isEmpty())
        // Cerca del borde del área
        val borde = imantarMover(Caja(0.012f, 0.985f - 0.2f, 0.2f, 0.2f), emptyList())
        assertEquals(0f, borde.caja.x, tol)
        assertEquals(0.8f, borde.caja.y, tol)
    }

    @Test
    fun imanAlEstirar() {
        val otra = Caja(0.5f, 0f, 0.3f, 0.3f)
        val r = imantarEstirar(Caja(0.1f, 0.4f, 0.39f, 0.2f), izquierda = false, arriba = false, otras = listOf(otra))
        assertEquals(0.1f, r.caja.x, tol)
        assertEquals(0.4f, r.caja.w, tol)
        // El borde que no se mueve no se pega
        val r2 = imantarEstirar(Caja(0.51f, 0.4f, 0.2f, 0.2f), izquierda = false, arriba = false, otras = listOf(otra))
        assertEquals(0.51f, r2.caja.x, tol)
    }

    @Test
    fun estirarHaciaLaFlechaDesdeArribaYLaIzquierda() {
        val c = Caja(0.1f, 0.1f, 0.3f, 0.2f)
        val a = estirarHacia(c, 0.04f, 0.04f, porIzquierda = false, porArriba = false)
        assertEquals(0.1f, a.x, tol); assertEquals(0.1f, a.y, tol)
        assertEquals(0.34f, a.w, tol); assertEquals(0.24f, a.h, tol)
        val b = estirarHacia(c, -0.04f, -0.04f, porIzquierda = false, porArriba = false)
        assertEquals(0.26f, b.w, tol); assertEquals(0.16f, b.h, tol)
    }

    @Test
    fun estirarHaciaLaFlechaDesdeAbajoYLaDerecha() {
        val c = Caja(0.6f, 0.6f, 0.3f, 0.3f)
        // Flecha arriba / izquierda: agranda y el borde de abajo / derecha queda fijo
        val a = estirarHacia(c, -0.04f, -0.04f, porIzquierda = true, porArriba = true)
        assertEquals(0.56f, a.x, tol); assertEquals(0.34f, a.w, tol)
        assertEquals(0.56f, a.y, tol); assertEquals(0.34f, a.h, tol)
        assertEquals(0.9f, a.x + a.w, tol); assertEquals(0.9f, a.y + a.h, tol)
        // Flecha abajo / derecha: achica desde el borde de arriba / izquierdo
        val b = estirarHacia(c, 0.04f, 0.04f, porIzquierda = true, porArriba = true)
        assertEquals(0.64f, b.x, tol); assertEquals(0.26f, b.w, tol)
        assertEquals(0.64f, b.y, tol); assertEquals(0.26f, b.h, tol)
        assertEquals(0.9f, b.x + b.w, tol); assertEquals(0.9f, b.y + b.h, tol)
    }

    @Test
    fun losLadosSeDecidenPorLaMitadDelCentro() {
        assertFalse(estiraPorIzquierda(Caja(0.1f, 0f, 0.3f, 0.2f)))
        assertTrue(estiraPorIzquierda(Caja(0.6f, 0f, 0.3f, 0.2f)))
        assertFalse(estiraPorArriba(Caja(0f, 0.1f, 0.3f, 0.2f)))
        assertTrue(estiraPorArriba(Caja(0f, 0.6f, 0.3f, 0.2f)))
    }

    @Test
    fun estirarHaciaNoCambiaDeLadoAlCruzarElCentro() {
        // Con los lados fijos, un bloque que crece desde la izquierda sigue creciendo aunque su centro pase de 0.5
        var c = Caja(0f, 0f, 0.3f, 0.3f)
        repeat(10) { c = estirarHacia(c, 0.04f, 0.04f, porIzquierda = false, porArriba = false) }
        assertEquals(0f, c.x, tol); assertEquals(0f, c.y, tol)
        assertEquals(0.7f, c.w, tol); assertEquals(0.7f, c.h, tol)
    }

    @Test
    fun estirarHaciaRespetaMinimosYLimites() {
        // Abajo a la derecha: agranda hacia arriba y a la izquierda hasta el área
        var c = Caja(0.6f, 0.6f, 0.4f, 0.4f)
        repeat(30) { c = estirarHacia(c, -0.04f, -0.04f, porIzquierda = true, porArriba = true) }
        assertEquals(0f, c.x, tol); assertEquals(0f, c.y, tol)
        assertEquals(1f, c.w, tol); assertEquals(1f, c.h, tol)
        // Achicando no baja del mínimo y el borde fijo queda
        var d = Caja(0.6f, 0.6f, 0.4f, 0.4f)
        repeat(30) { d = estirarHacia(d, 0.04f, 0.04f, porIzquierda = true, porArriba = true) }
        assertEquals(MIN_W, d.w, tol); assertEquals(MIN_H, d.h, tol)
        assertEquals(1f, d.x + d.w, tol); assertEquals(1f, d.y + d.h, tol)
        // Arriba a la izquierda: llega al área completa y achica hasta el mínimo
        var e = Caja(0f, 0f, 0.3f, 0.3f)
        repeat(30) { e = estirarHacia(e, 0.04f, 0.04f, porIzquierda = false, porArriba = false) }
        assertEquals(1f, e.w, tol); assertEquals(1f, e.h, tol)
        repeat(30) { e = estirarHacia(e, -0.04f, -0.04f, porIzquierda = false, porArriba = false) }
        assertEquals(0f, e.x, tol); assertEquals(0f, e.y, tol)
        assertEquals(MIN_W, e.w, tol); assertEquals(MIN_H, e.h, tol)
    }

    @Test
    fun estirarHaciaSoloTocaUnEje() {
        val c = Caja(0.6f, 0.1f, 0.3f, 0.2f)
        val a = estirarHacia(c, -0.04f, 0f, porIzquierda = true, porArriba = false)
        assertEquals(0.56f, a.x, tol); assertEquals(0.34f, a.w, tol)
        assertEquals(0.1f, a.y, tol); assertEquals(0.2f, a.h, tol)
    }
}
