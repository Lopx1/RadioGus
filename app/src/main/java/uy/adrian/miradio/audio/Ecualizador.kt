package uy.adrian.miradio.audio

import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import org.json.JSONArray
import org.json.JSONObject
import uy.adrian.miradio.data.Prefs

/**
 * Ecualizador del propio Android, enganchado al audio de la radio.
 * Escribe en Prefs.EQ_INFO cuántas bandas tiene el teléfono, para que la pantalla las dibuje.
 */
class Ecualizador(sesionAudio: Int, private val prefs: SharedPreferences) {
    private var eq: Equalizer? = null
    private var graves: BassBoost? = null

    init {
        try {
            val e = Equalizer(0, sesionAudio)
            eq = e
            val bandas = JSONArray()
            for (b in 0 until e.numberOfBands) bandas.put(e.getCenterFreq(b.toShort()) / 1000) // mHz → Hz
            val rango = e.bandLevelRange
            val nombres = JSONArray()
            val nivelesPresets = JSONArray()
            for (p in 0 until e.numberOfPresets) {
                nombres.put(e.getPresetName(p.toShort()))
                e.usePreset(p.toShort())
                val niveles = JSONArray()
                for (b in 0 until e.numberOfBands) niveles.put(e.getBandLevel(b.toShort()).toInt())
                nivelesPresets.put(niveles)
            }
            val info = JSONObject()
                .put("bandas", bandas)
                .put("min", rango[0].toInt())
                .put("max", rango[1].toInt())
                .put("presets", nombres)
                .put("nivelesPresets", nivelesPresets)
            prefs.edit().putString(Prefs.EQ_INFO, info.toString()).apply()
        } catch (e: Exception) {
            // Si se llegó a crear, se suelta: si no, el efecto queda tomado
            eq?.let { runCatching { it.release() } }
            eq = null
            prefs.edit().putString(Prefs.EQ_INFO, "").apply()
        }
        graves = try { BassBoost(0, sesionAudio) } catch (e: Exception) { null }
    }

    fun aplicar() {
        val activo = prefs.getBoolean(Prefs.EQ_ACTIVO, false)
        eq?.let { e ->
            runCatching {
                if (activo) {
                    val niveles = Prefs.nivelesEq(prefs)
                    for (b in 0 until e.numberOfBands) {
                        e.setBandLevel(b.toShort(), (niveles.getOrNull(b) ?: 0).toShort())
                    }
                }
                e.enabled = activo
            }
        }
        graves?.let { g ->
            runCatching {
                val fuerza = prefs.getInt(Prefs.BASS, 0).coerceIn(0, 1000)
                if (g.strengthSupported) g.setStrength(fuerza.toShort())
                g.enabled = activo && fuerza > 0
            }
        }
    }

    fun liberar() {
        runCatching { eq?.release() }
        runCatching { graves?.release() }
    }
}
