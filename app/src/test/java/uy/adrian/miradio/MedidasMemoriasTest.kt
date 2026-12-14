package uy.adrian.miradio

import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.ui.ALTO_LINEA_NUMERO
import uy.adrian.miradio.ui.NUMERO_MIN_LEGIBLE
import uy.adrian.miradio.ui.medidasMemorias

class MedidasMemoriasTest {
    private val cajas = listOf(
        400f to 170f, 320f to 170f, 340f to 200f, 340f to 120f, 1000f to 400f, 98f to 34f, 48f to 60f, 120f to 50f, 700f to 300f,
    )

    @Test
    fun conLaLetraAlMaximoNadaSeSaleDeLaCelda() {
        for ((w, h) in cajas) for (escala in listOf(0.5f, 1f, 1.5f, 2.5f)) for (escalaNombre in listOf(1f, 2.5f)) {
            val m = medidasMemorias(w, h, escala, escalaNombre)
            val ctx = "caja ${w}x$h escala $escala nombre $escalaNombre"
            // El número (4 dígitos) entra a lo ancho
            assertTrue("ancho $ctx", m.numero * 4f <= m.ancho + 0.01f || m.numero <= 6.01f)
            // Número y nombre entran juntos a lo alto
            val alto = m.numero * ALTO_LINEA_NUMERO + (if (m.hayNombre) m.nombre * 1.2f + 2f else 0f)
            assertTrue("alto $ctx: $alto > ${m.alto}", alto <= m.alto + 0.01f || m.numero <= 6.01f)
            // El nombre de las radios de lista (2 renglones) también entra
            assertTrue("lista $ctx", m.nombreLista * 2.3f <= m.alto + 0.01f || m.nombreLista <= 6.01f)
        }
    }

    @Test
    fun enLaLetraDeFabricaSeVeComoAntes() {
        // Bien ancha y baja: 6 en fila; más cuadrada: 3 y 3 (la misma cuenta de siempre)
        val h = medidasMemorias(1000f, 70f, 1f, 1f)
        assertTrue(h.porFila == 6 && h.filas == 1)
        val v = medidasMemorias(340f, 200f, 1f, 1f)
        assertTrue(v.porFila == 3 && v.filas == 2)
    }

    @Test
    fun alMinimoQuedanMenosMemoriasPeroLegibles() {
        val m = medidasMemorias(98f, 34f, 1f, 1f)
        assertTrue(m.numero >= NUMERO_MIN_LEGIBLE - 0.01f)
        assertTrue(m.porFila <= 2)
    }
}
