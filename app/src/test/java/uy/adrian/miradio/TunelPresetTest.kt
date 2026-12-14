package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.ui.conAvanceAdelante

class TunelPresetTest {
    @Test
    fun agregaElAvanceDespuesDeLaUltimaEcuacionPorCuadro() {
        val preset = "[preset00]\nzoom=1.0\nper_frame_init_1=q1=0;\nper_frame_1=rot=0.1;\nper_frame_2=zoom=1.02\nper_pixel_1=rad=rad;\n"
        val r = conAvanceAdelante(preset)
        assertTrue(r.startsWith(preset))
        val nuevas = r.removePrefix(preset).lines().filter { it.isNotEmpty() }
        assertEquals(1, nuevas.size)
        // Empieza con ";" porque la línea 2 quedó sin cerrar y projectM une todas las ecuaciones
        assertTrue(nuevas[0].startsWith("per_frame_3=; zoom = max(zoom,"))
    }

    @Test
    fun sinEcuacionesEmpiezaEnUnoYRespetaElFinDeLinea() {
        val r = conAvanceAdelante("[preset00]\r\nzoom=1.0")
        assertTrue(r.contains("[preset00]\r\nzoom=1.0\r\nper_frame_1=; zoom"))
        assertTrue(r.endsWith("\r\n"))
        assertTrue(!r.replace("\r\n", "").contains("\n"))
    }
}
