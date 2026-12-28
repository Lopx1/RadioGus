package uy.adrian.miradio

import android.content.SharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uy.adrian.miradio.ui.Novedades
import java.lang.reflect.Proxy

class NovedadesTest {
    /** Preferencias en memoria, solo con lo que usa el cartel. */
    private fun prefs(): SharedPreferences {
        val datos = HashMap<String, String?>()
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { _, m, a ->
            if (m.name == "putString") datos[a[0] as String] = a[1] as String?
            if (m.name == "apply") null else editor
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, a ->
            if (m.name == "edit") editor else datos[a[0]] ?: a[1]
        } as SharedPreferences
    }

    @Test
    fun saleUnaSolaVezAunqueNoToquenEntendido() {
        val p = prefs()
        assertTrue(Novedades.mostrar(p))
        assertTrue(Novedades.mostrar(p)) // giraron el teléfono con el cartel abierto: sigue
        Novedades.cerrar() // lo cerraron, o la app arrancó de nuevo
        assertFalse(Novedades.mostrar(p))
    }
}
