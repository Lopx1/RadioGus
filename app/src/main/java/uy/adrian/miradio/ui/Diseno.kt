package uy.adrian.miradio.ui

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/** Cómo se ve el dial. */
enum class TipoDial(val titulo: String) {
    REGLA("Regla"),
    RUEDA("Rueda"),
}

/** Juegos de colores del visor. */
enum class SkinColor(
    val titulo: String,
    val digito: Color,
    val linea: Color,
    val aguja: Color,
    val visor: Color,
) {
    GRIS("Gris clásico", Color(0xFFCBCBCB), Color(0xFF29B6F6), Color(0xFFD32F2F), Color(0xFF2A2A2A)),
    AMBAR("Ámbar", Color(0xFFFFB74D), Color(0xFFFF8F00), Color(0xFFFF5252), Color(0xFF2B2117)),
    VERDE("Verde LCD", Color(0xFF9CFF9C), Color(0xFF43A047), Color(0xFFFF5252), Color(0xFF15211A)),
    AZUL("Azul noche", Color(0xFF90CAF9), Color(0xFF42A5F5), Color(0xFFFF7043), Color(0xFF141C26)),
}

/** Skin elegido y el tamaño de cada bloque de la pantalla principal (1 = normal). */
data class Diseno(
    val dial: TipoDial = TipoDial.REGLA,
    val colores: SkinColor = SkinColor.GRIS,
    val visor: Float = 1f,
    val dialTam: Float = 1f,
    val botones: Float = 1f,
    val memorias: Float = 1f,
)

object DisenoStore {
    const val MIN = 0.6f
    const val MAX = 1.8f

    val estado = mutableStateOf(Diseno())

    fun cargar(p: SharedPreferences) {
        estado.value = Diseno(
            dial = runCatching { TipoDial.valueOf(p.getString("d_dial", "REGLA")!!) }.getOrDefault(TipoDial.REGLA),
            colores = runCatching { SkinColor.valueOf(p.getString("d_colores", "GRIS")!!) }.getOrDefault(SkinColor.GRIS),
            visor = p.getFloat("d_visor", 1f),
            dialTam = p.getFloat("d_dialtam", 1f),
            botones = p.getFloat("d_botones", 1f),
            memorias = p.getFloat("d_memorias", 1f),
        )
    }

    fun guardar(p: SharedPreferences, d: Diseno) {
        estado.value = d
        p.edit()
            .putString("d_dial", d.dial.name)
            .putString("d_colores", d.colores.name)
            .putFloat("d_visor", d.visor)
            .putFloat("d_dialtam", d.dialTam)
            .putFloat("d_botones", d.botones)
            .putFloat("d_memorias", d.memorias)
            .apply()
    }

    fun limitar(v: Float) = v.coerceIn(MIN, MAX)
}
