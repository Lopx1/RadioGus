package uy.adrian.miradio

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.data.Compartir
import uy.adrian.miradio.data.Prefs

class CompartirTest {
    private val favoritas = """[
        {"id":"a","nombre":"Radio A","banda":"FM","frecuencia":93.9,"streams":[{"url":"https://radio-a.com.uy/vivo.mp3"}]},
        {"id":"b","nombre":"Radio B","banda":"WEB","streams":[{"url":"http://stream.radio-b.uy:8000/b"}]}
    ]"""
    private val valores = mapOf<String, Any?>(
        "d_dial" to "KNOB",
        "d_colores" to "VERDE",
        "tipo_perilla" to "CLASICA",
        "d_cajas_h2" to "VISOR:0.0,0.0,0.5,0.3;DIAL:0.0,0.3,1.0,0.3",
        "d_letras_h" to "VISOR_NUMERO:1.2",
        "favoritos" to favoritas,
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

    private fun ids(lista: Any?): List<String> = Prefs.parsearEmisoras(lista as String?).map { it.id }

    @Test
    fun idaYVuelta() {
        val texto = Compartir.armar(valores, presets, "2026-12-05T10:00:00")
        val p = Compartir.leer(texto)
        assertNotNull(p)
        p!!
        assertEquals("KNOB", p.valores["d_dial"])
        assertEquals(listOf("a", "b"), ids(p.valores["favoritos"]))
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
    fun armarEscribeSiempreLasListas() {
        val texto = Compartir.armar(mapOf("d_dial" to "KNOB"), emptyList(), "x")
        val datos = JSONObject(texto).getJSONObject("datos")
        listOf("favoritos", "canales", "propias").forEach { assertEquals(it, "[]", datos.getString(it)) }
    }

    @Test
    fun archivoInvalido() {
        assertNull(Compartir.leer("hola"))
        assertNull(Compartir.leer(""))
        assertNull(Compartir.leer("""{"app":"OtraApp","formato":1,"datos":{}}"""))
        assertNull(Compartir.leer("""{"app":"MiRadio","formato":1}"""))
        assertNull(Compartir.leer("[1,2,3]"))
        assertEquals(Compartir.TEXTO_INVALIDO, Compartir.mensajeError("hola"))
        assertEquals(Compartir.TEXTO_INVALIDO, Compartir.mensajeError(null))
    }

    @Test
    fun formatoMasNuevoSeRechaza() {
        val texto = """{"app":"MiRadio","formato":${Compartir.FORMATO + 1},"datos":{"d_dial":"REGLA"}}"""
        assertNull(Compartir.leer(texto))
        assertEquals(Compartir.Lectura.MasNueva, Compartir.revisar(texto))
        assertEquals(Compartir.TEXTO_MAS_NUEVO, Compartir.mensajeError(texto))
        // Sin "formato" se toma como el 1
        assertNotNull(Compartir.leer("""{"app":"MiRadio","datos":{"d_dial":"REGLA"}}"""))
        assertNull(Compartir.mensajeError("""{"app":"MiRadio","formato":1,"datos":{}}"""))
    }

    @Test
    fun clavesDesconocidasYTiposMalosSeIgnoran() {
        val texto = """
            {"app":"MiRadio","formato":1,"creado":"x","datos":{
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
    fun presetConNivelesMalosSeDescartaSolo() {
        val texto = """
            {"app":"MiRadio","formato":1,"datos":{"presets_propios_eq":[
              {"nombre":"Bien","niveles":[100,0,-100]},
              {"nombre":"Mal","niveles":[100,"mucho",0]},
              {"nombre":"Decimal","niveles":[1.5]},
              {"nombre":"","niveles":[0]},
              "no es objeto"
            ]}}
        """.trimIndent().replace("presets_propios_eq", Compartir.CLAVE_PRESETS)
        val p = Compartir.leer(texto)!!
        assertEquals(listOf("Bien" to listOf(100, 0, -100)), p.presets)
    }

    @Test
    fun importarSinFavoritasNoLasBorra() {
        // Archivo viejo: no trae favoritas, canales ni radios propias
        val p = Compartir.leer("""{"app":"MiRadio","formato":1,"datos":{"d_dial":"REGLA"}}""")!!
        val cambios = Compartir.cambios(p)
        listOf(Prefs.FAVORITOS, Prefs.CANALES, Prefs.PROPIAS).forEach { assertFalse(it, cambios.containsKey(it)) }
        assertEquals("REGLA", cambios["d_dial"])
        // Lo demás de la lista blanca que no vino vuelve a como venía (se borra)
        assertTrue(cambios.containsKey("calidad"))
        assertNull(cambios["calidad"])
        // El historial no viaja: nunca se toca
        assertFalse(cambios.containsKey(Prefs.HISTORIAL))

        // Con la lista vacía a propósito ("[]"), sí se reemplaza
        val vacio = Compartir.leer("""{"app":"MiRadio","formato":1,"datos":{"favoritos":"[]"}}""")!!
        assertEquals("[]", Compartir.cambios(vacio)[Prefs.FAVORITOS])
    }

    @Test
    fun filtrarDescartaUrlsLocalesYEntradasRotas() {
        val lista = JSONArray()
            .put(JSONObject().put("id", "ok").put("nombre", "Buena")
                .put("streams", JSONArray().put(JSONObject().put("url", "https://radio.com.uy/a.mp3"))))
            .put(JSONObject().put("id", "yt:UCabc_-1").put("nombre", "Canal").put("banda", "YT")
                .put("streams", JSONArray().put(JSONObject().put("url", "yt://UCabc_-1"))))
            .put(JSONObject().put("id", "loc").put("nombre", "Local")
                .put("streams", JSONArray().put(JSONObject().put("url", "http://192.168.0.1/admin"))))
            .put(JSONObject().put("id", "lh").put("nombre", "Localhost")
                .put("streams", JSONArray().put(JSONObject().put("url", "http://localhost:8080/x"))))
            .put(JSONObject().put("id", "ftp").put("nombre", "Otro esquema")
                .put("streams", JSONArray().put(JSONObject().put("url", "file:///sdcard/x.mp3"))))
            .put(JSONObject().put("id", "mixta").put("nombre", "Mixta")
                .put("avatar", "http://10.0.0.2/logo.png")
                .put("streams", JSONArray()
                    .put(JSONObject().put("url", "http://127.0.0.1/a"))
                    .put(JSONObject().put("url", "https://cdn.radio.uy/b.aac"))))
            .put(JSONObject().put("nombre", "Sin id"))
            .put(JSONObject().put("id", "x"))
            .put("texto suelto")
            .put(42)
        val p = Compartir.filtrar(mapOf("favoritos" to lista.toString(), "propias" to "no es json"))
        val quedan = Prefs.parsearEmisoras(p["favoritos"] as String)
        assertEquals(listOf("ok", "yt:UCabc_-1", "mixta"), quedan.map { it.id })
        val mixta = quedan.last()
        assertEquals(listOf("https://cdn.radio.uy/b.aac"), mixta.streams.map { it.url })
        assertNull(mixta.avatar)
        assertFalse(p.containsKey("propias"))
    }
}
