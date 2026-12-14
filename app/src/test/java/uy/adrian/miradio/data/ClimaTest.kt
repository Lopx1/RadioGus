package uy.adrian.miradio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ClimaTest {
    @Test
    fun codigosDelClimaADibujo() {
        assertEquals(TipoClima.DESPEJADO, tipoDeCodigo(0))
        assertEquals(TipoClima.SOL_NUBE, tipoDeCodigo(1))
        assertEquals(TipoClima.SOL_NUBE, tipoDeCodigo(2))
        assertEquals(TipoClima.NUBE, tipoDeCodigo(3))
        assertEquals(TipoClima.NIEBLA, tipoDeCodigo(45))
        assertEquals(TipoClima.NIEBLA, tipoDeCodigo(48))
        listOf(51, 55, 61, 65, 67, 80, 82).forEach { assertEquals("codigo $it", TipoClima.LLUVIA, tipoDeCodigo(it)) }
        listOf(71, 75, 77, 85, 86).forEach { assertEquals("codigo $it", TipoClima.NIEVE, tipoDeCodigo(it)) }
        listOf(95, 96, 99).forEach { assertEquals("codigo $it", TipoClima.TORMENTA, tipoDeCodigo(it)) }
        // Lo desconocido se dibuja como nube
        assertEquals(TipoClima.NUBE, tipoDeCodigo(123))
    }

    @Test
    fun leeLaRespuestaDeOpenMeteo() {
        val texto = """{"current":{"temperature_2m":27.6,"weather_code":2,"is_day":0},
            "daily":{"weather_code":[3,61],"temperature_2m_max":[28.4,22.0],"temperature_2m_min":[19.5,15.2]}}"""
        val d = Clima.parsearClima(texto, 1000L, -34.9, -56.19)!!
        assertEquals(28, d.ahoraTemp)
        assertEquals(2, d.ahoraCodigo)
        assertEquals(false, d.esDeDia)
        assertEquals(28, d.hoyMax)
        assertEquals(20, d.hoyMin)
        assertEquals(3, d.hoyCodigo)
        assertEquals(22, d.mananaMax)
        assertEquals(15, d.mananaMin)
        assertEquals(61, d.mananaCodigo)
        assertEquals(1000L, d.cuando)
    }

    @Test
    fun unaRespuestaRotaNoRompe() {
        assertNull(Clima.parsearClima("no es json", 0L, 0.0, 0.0))
        assertNull(Clima.parsearClima("""{"current":{}}""", 0L, 0.0, 0.0))
        assertNull(
            Clima.parsearClima(
                """{"current":{"temperature_2m":1,"weather_code":0,"is_day":1},
                    "daily":{"weather_code":[0],"temperature_2m_max":[1],"temperature_2m_min":[0]}}""",
                0L, 0.0, 0.0,
            ),
        )
    }

    @Test
    fun leeLasCiudades() {
        val texto = """{"results":[
            {"name":"Salto","admin1":"Salto","country":"Uruguay","latitude":-31.38,"longitude":-57.96},
            {"name":"Salto","admin1":"Buenos Aires","country":"Argentina","latitude":-34.29,"longitude":-60.25},
            {"sin":"nombre"}]}"""
        val c = Clima.parsearCiudades(texto)
        assertEquals(2, c.size)
        assertEquals("Salto, Uruguay", c[0].etiqueta())
        assertEquals("Salto, Buenos Aires, Argentina", c[1].etiqueta())
        assertNotNull(c[0].lat)
        assertEquals(emptyList<Ciudad>(), Clima.parsearCiudades("""{"generationtime_ms":1}"""))
    }

    @Test
    fun redondeaA2Decimales() {
        assertEquals(-34.9, Clima.redondear(-34.9012), 0.0001)
        assertEquals(-56.19, Clima.redondear(-56.1851), 0.0001)
    }
}
