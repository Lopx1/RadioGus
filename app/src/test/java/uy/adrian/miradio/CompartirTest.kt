package uy.adrian.miradio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.data.Compartir
import uy.adrian.miradio.data.Consumo

class CompartirTest {
    private val valores = mapOf<String, Any?>(
        "d_dial" to "KNOB",
        "d_colores" to "VERDE",
        "tipo_perilla" to "CLASICA",
        "d_cajas_h2" to "VISOR:0.0,0.0,0.5,0.3;DIAL:0.0,0.3,1.0,0.3",
        "d_letras_h" to "VISOR_NUMERO:1.2",
        "favoritos" to """[{"id":"a","nombre":"Radio A"},{"id":"b","nombre":"Radio B"}]""",
        "calidad" to "ALTA",
        "eq_niveles" to "300,0,-200,0,500",
        "sintonia_sonido" to false,
        "modo_noche" to true,
        "bass" to 600,
        "consumo_aviso_mb" to 1024,
        // Lo que no tiene que viajar
        "historial" to "[{\"id\":\"x\"}]",
        "salud" to "{}",
        "eq_info" to "{\"bandas\":5}",
        "ultima" to "{\"id\":\"a\"}",
        "apagar_en" to 12345L,
        "version_nueva" to "{}",
        "consumo_total" to 999L,
        "arranque_solo" to true,
    )
    private val presets = listOf("Ruta" to listOf(300, 100, 0, 200, 400), "Noche" to listOf(-100, 0, 0, 0, -300))

    @Test
    fun idaYVuelta() {
        val texto = Compartir.armar(valores, presets, "2026-12-05T10:00:00")
        val p = Compartir.leer(texto)
        assertNotNull(p)
        p!!
        assertEquals("KNOB", p.valores["d_dial"])
        assertEquals(valores["favoritos"], p.valores["favoritos"])
        assertEquals(false, p.valores["sintonia_sonido"])
        assertEquals(true, p.valores["modo_noche"])
        assertEquals(600, p.valores["bass"])
        assertEquals(1024, p.valores["consumo_aviso_mb"])
        assertEquals(presets, p.presets)
        assertEquals("2026-12-05T10:00:00", p.creado)
        // Nada fuera de la lista blanca
        listOf("historial", "salud", "eq_info", "ultima", "apagar_en", "version_nueva", "consumo_total", "arranque_solo")
            .forEach { assertFalse(it, p.valores.containsKey(it)) }
        val o = JSONObject(texto)
        assertEquals("MiRadio", o.getString("app"))
        assertEquals(1, o.getInt("formato"))
        assertFalse(o.getJSONObject("datos").has("historial"))
    }

    @Test
    fun archivoInvalido() {
        assertNull(Compartir.leer("hola"))
        assertNull(Compartir.leer(""))
        assertNull(Compartir.leer("""{"app":"OtraApp","formato":1,"datos":{}}"""))
        assertNull(Compartir.leer("""{"app":"MiRadio","formato":1}"""))
        assertNull(Compartir.leer("[1,2,3]"))
    }

    @Test
    fun clavesDesconocidasYTiposMalosSeIgnoran() {
        val texto = """
            {"app":"MiRadio","formato":7,"creado":"x","datos":{
              "d_dial":"REGLA","algo_nuevo":"si","historial":"[]",
              "bass":"mucho","modo_voz":"true","modo_noche":true,
              "favoritos":"esto no es json","consumo_aviso_mb":2048
            }}
        """.trimIndent()
        val p = Compartir.leer(texto)!!
        assertEquals(mapOf("d_dial" to "REGLA", "modo_noche" to true, "consumo_aviso_mb" to 2048), p.valores)
        assertNull(p.presets)
    }

    @Test
    fun consumoPorDeltas() {
        var e = Consumo.Estado(mes = "", ultima = -1, total = 0, medidos = 0)
        e = Consumo.sumar(e, 1_000, medida = true, mes = "2026-12")   // primera lectura: punto de partida
        assertEquals(0L, e.total)
        e = Consumo.sumar(e, 1_500, medida = true, mes = "2026-12")
        assertEquals(500L, e.total); assertEquals(500L, e.medidos)
        e = Consumo.sumar(e, 1_700, medida = false, mes = "2026-12")  // Wi-Fi: solo al total
        assertEquals(700L, e.total); assertEquals(500L, e.medidos)
        e = Consumo.sumar(e, 300, medida = true, mes = "2026-12")     // se reinició el teléfono
        assertEquals(1_000L, e.total); assertEquals(800L, e.medidos)
        e = Consumo.sumar(e, 400, medida = true, mes = "2027-01")     // mes nuevo: arranca de 0
        assertEquals(100L, e.total); assertEquals(100L, e.medidos); assertEquals("2027-01", e.mes)
        assertTrue(Consumo.pasaElTope(500L * 1_048_576L, 500))
        assertFalse(Consumo.pasaElTope(499L * 1_048_576L, 500))
        assertFalse(Consumo.pasaElTope(Long.MAX_VALUE, 0))
    }
}
