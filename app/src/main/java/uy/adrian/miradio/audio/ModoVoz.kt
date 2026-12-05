package uy.adrian.miradio.audio

import android.content.SharedPreferences
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import uy.adrian.miradio.data.Prefs

/**
 * Modo voz: hace que se entienda mejor lo que se habla (informativos, fútbol, entrevistas).
 *
 * Usa DynamicsProcessing (Android 9 en adelante) sobre la misma sesión de audio que el ecualizador:
 * - Pre‑EQ: baja los graves de menos de 120 Hz, sube la zona de la voz (1 a 4 kHz) y baja un poco
 *   los agudos de arriba de 8 kHz (soplido y siseo).
 * - Compresor de una banda, suave (2,5:1), para que las voces bajitas no se pierdan.
 * - Limitador a -2 dB para que el realce no sature.
 *
 * Cómo convive con el ecualizador de la persona: son dos efectos distintos de Android en la misma
 * sesión, uno detrás del otro, y sus ganancias se suman. El modo voz no toca las bandas del
 * ecualizador ni el refuerzo de graves; si la persona sube graves en el ecualizador, el modo voz
 * igual los recorta un poco, que es lo que se busca. Apagar el modo voz deja el sonido como antes.
 * En Android 8 (sin DynamicsProcessing) el modo voz no hace nada.
 */
class ModoVoz(sesionAudio: Int, private val prefs: SharedPreferences) {

    private val dp: DynamicsProcessing? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) crear(sesionAudio) else null

    fun aplicar() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val d = dp ?: return
        runCatching { d.enabled = prefs.getBoolean(Prefs.MODO_VOZ, false) }
    }

    fun liberar() {
        runCatching { dp?.release() }
    }

    private fun crear(sesion: Int): DynamicsProcessing? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            // Bandas del pre‑EQ: frecuencia de corte (borde de arriba) y ganancia en dB
            val bandas = listOf(
                120f to -10f,
                250f to -4f,
                900f to -1f,
                1_800f to 2.5f,
                4_200f to 4f,
                8_000f to 1f,
                20_000f to -2f,
            )
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true, bandas.size,
                true, 1,
                false, 0,
                true,
            ).build()

            val eq = DynamicsProcessing.Eq(true, true, bandas.size)
            bandas.forEachIndexed { i, (corte, db) ->
                eq.setBand(i, DynamicsProcessing.EqBand(true, corte, db))
            }
            config.setPreEqAllChannelsTo(eq)

            val mbc = DynamicsProcessing.Mbc(true, true, 1)
            mbc.setBand(
                0,
                DynamicsProcessing.MbcBand(
                    true, 20_000f,
                    10f, 250f,       // ataque y suelta (ms)
                    2.5f, -24f, 6f,  // proporción, umbral (dB), rodilla (dB)
                    -90f, 1f,        // compuerta de ruido apagada
                    0f, 2f,          // ganancia antes y después (dB)
                ),
            )
            config.setMbcAllChannelsTo(mbc)

            config.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f),
            )
            DynamicsProcessing(0, sesion, config).also { it.enabled = false }
        }.getOrNull()
    }
}
