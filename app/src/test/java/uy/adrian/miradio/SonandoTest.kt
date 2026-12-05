package uy.adrian.miradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.audio.Sonando

class SonandoTest {
    private fun l(s: String?, radio: String? = "Radio Sarandí") = Sonando.limpiar(s, radio)

    @Test fun basuraEsNull() {
        assertNull(l(null))
        assertNull(l(""))
        assertNull(l("   "))
        assertNull(l("-"))
        assertNull(l(" - "))
        assertNull(l("Unknown"))
        assertNull(l("Unknown - Unknown"))
        assertNull(l("http://radio.com.uy/stream"))
        assertNull(l("www.sarandi.com.uy"))
        assertNull(l("Radio Sarandí"))
        assertNull(l("SARANDI 690"))
        assertNull(l("12345"))
    }

    @Test fun senalDePruebaSeDetecta() {
        assertTrue(Sonando.esSenalDePrueba("audiocheck.net whitenoise"))
        assertTrue(Sonando.esSenalDePrueba("StreamTitle='audiocheck.net whitenoise';"))
        assertTrue(Sonando.esSenalDePrueba("White Noise"))
        assertTrue(Sonando.esSenalDePrueba("White-Noise 10 min"))
        assertTrue(Sonando.esSenalDePrueba("PINK NOISE"))
        assertTrue(Sonando.esSenalDePrueba("Ruido Blanco"))
        assertTrue(Sonando.esSenalDePrueba("Señal de ruído blanco"))
        assertTrue(Sonando.esSenalDePrueba("Test Tone 1 kHz"))
        assertTrue(Sonando.esSenalDePrueba("Tono de prueba"))
        assertTrue(Sonando.esSenalDePrueba("Sine Sweep 20-20k"))
    }

    @Test fun senalDePruebaNoPisaMusicaNiBasura() {
        assertFalse(Sonando.esSenalDePrueba(null))
        assertFalse(Sonando.esSenalDePrueba(""))
        assertFalse(Sonando.esSenalDePrueba("   "))
        assertFalse(Sonando.esSenalDePrueba("Jaime Roos - Brindis por Pierrot"))
        assertFalse(Sonando.esSenalDePrueba("White Stripes - Seven Nation Army"))
        assertFalse(Sonando.esSenalDePrueba("Pink - Just Give Me a Reason"))
        assertFalse(Sonando.esSenalDePrueba("Unknown"))
    }

    @Test fun textoUtilQueda() {
        assertEquals("Jaime Roos - Brindis por Pierrot", l("Jaime Roos - Brindis por Pierrot"))
        assertEquals("Jaime Roos", l("Jaime Roos - "))
        assertEquals("Jaime Roos", l(" - Jaime Roos"))
        assertEquals("AC-DC - Thunderstruck", l("AC-DC - Thunderstruck"))
        assertEquals("Informativo central", l("StreamTitle='Informativo central';"))
        assertEquals("Los Olimareños", l("Los Olimareños - Unknown"))
    }
}
