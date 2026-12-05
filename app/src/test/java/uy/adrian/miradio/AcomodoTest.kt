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
        // Arrastrar la perilla de sintonía arriba, encima de las memorias: nada se encima
        val base = CAJAS_KNOB_HORIZONTAL
        val movida = Caja(0.5f, 0.05f, 0.2f, 0.45f)
        val r = acomodar(base + (Bloque.SINTONIA to movida), Bloque.SINTONIA)
        assertEquals(5, r.size)
        sinEncimar(r)
        adentro(r)
        igual(movida, r.getValue(Bloque.SINTONIA))
        // El visor y la fila de abajo no tienen por qué moverse
        igual(base.getValue(Bloque.VISOR), r.getValue(Bloque.VISOR))
        igual(base.getValue(Bloque.DIAL), r.getValue(Bloque.DIAL))
        igual(base.getValue(Bloque.BOTONES), r.getValue(Bloque.BOTONES))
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
}
