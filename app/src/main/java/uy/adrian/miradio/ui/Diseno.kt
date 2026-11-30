package uy.adrian.miradio.ui

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import java.util.Locale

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
    GRIS("Gris clásico", Color(0xFFCBCBCB), Color(0xFF29B6F6), Color(0xFFFF4A4A), Color(0xFF2A2A2A)),
    AMBAR("Ámbar", Color(0xFFFFB74D), Color(0xFFFF8F00), Color(0xFFFF5252), Color(0xFF2B2117)),
    VERDE("Verde LCD", Color(0xFF9CFF9C), Color(0xFF66BB6A), Color(0xFFFF5252), Color(0xFF15211A)),
    AZUL("Azul noche", Color(0xFF90CAF9), Color(0xFF42A5F5), Color(0xFFFF7043), Color(0xFF141C26)),
}

/** Las partes de la pantalla principal que se pueden mover y estirar. */
enum class Bloque(val titulo: String) {
    VISOR("Visor"),
    DIAL("Dial"),
    BOTONES("Botones"),
    MEMORIAS("Memorias"),
}

/** Lugar de un bloque, en proporción del área (0 a 1). */
data class Caja(val x: Float, val y: Float, val w: Float, val h: Float)

// Acostado: las favoritas abajo a lo ancho, así los números salen grandes
val CAJAS_HORIZONTAL = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 0.5f, 0.56f),
    Bloque.BOTONES to Caja(0.51f, 0f, 0.49f, 0.26f),
    Bloque.DIAL to Caja(0.51f, 0.27f, 0.49f, 0.29f),
    Bloque.MEMORIAS to Caja(0f, 0.58f, 1f, 0.42f),
)

val CAJAS_VERTICAL = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 1f, 0.30f),
    Bloque.DIAL to Caja(0f, 0.31f, 1f, 0.22f),
    Bloque.BOTONES to Caja(0f, 0.54f, 1f, 0.12f),
    Bloque.MEMORIAS to Caja(0f, 0.67f, 1f, 0.33f),
)

data class Diseno(
    val dial: TipoDial = TipoDial.REGLA,
    val colores: SkinColor = SkinColor.GRIS,
    val horizontal: Map<Bloque, Caja> = CAJAS_HORIZONTAL,
    val vertical: Map<Bloque, Caja> = CAJAS_VERTICAL,
    /** Tamaño de letra/números dentro de cada bloque (1 = automático), aparte acostado y parado. */
    val letrasH: Map<Letra, Float> = emptyMap(),
    val letrasV: Map<Letra, Float> = emptyMap(),
) {
    fun letra(l: Letra, horizontal: Boolean) = (if (horizontal) letrasH else letrasV)[l] ?: 1f

    /** Cambia un tamaño solo en la posición del teléfono indicada. */
    fun conLetra(l: Letra, v: Float, horizontal: Boolean) =
        if (horizontal) copy(letrasH = letrasH + (l to v)) else copy(letrasV = letrasV + (l to v))

    /** Vuelve a como venía solo la posición indicada (lugares y tamaños). */
    fun reiniciado(horizontal: Boolean) =
        if (horizontal) copy(horizontal = CAJAS_HORIZONTAL, letrasH = emptyMap())
        else copy(vertical = CAJAS_VERTICAL, letrasV = emptyMap())
}

/** Lo que se puede agrandar o achicar adentro de los bloques. */
enum class Letra(val bloque: Bloque, val titulo: String) {
    VISOR_NUMERO(Bloque.VISOR, "Número"),
    VISOR_TEXTO(Bloque.VISOR, "Texto"),
    DIAL_NUMEROS(Bloque.DIAL, "Números"),
    BOTONES_ICONOS(Bloque.BOTONES, "Íconos"),
    MEMORIAS_NUMERO(Bloque.MEMORIAS, "Número"),
    MEMORIAS_NOMBRE(Bloque.MEMORIAS, "Nombre"),
}

object DisenoStore {
    val estado = mutableStateOf(Diseno())

    /** Si la pantalla principal está en modo "acomodar" (se entra desde Ajustes). */
    val editando = mutableStateOf(false)

    fun cargar(p: SharedPreferences) {
        estado.value = Diseno(
            dial = runCatching { TipoDial.valueOf(p.getString("d_dial", "REGLA")!!) }.getOrDefault(TipoDial.REGLA),
            colores = runCatching { SkinColor.valueOf(p.getString("d_colores", "GRIS")!!) }.getOrDefault(SkinColor.GRIS),
            horizontal = leerCajas(p.getString("d_cajas_h2", null), CAJAS_HORIZONTAL),
            vertical = leerCajas(p.getString("d_cajas_v3", null), CAJAS_VERTICAL),
            letrasH = leerLetras(p.getString("d_letras_h", null)),
            letrasV = leerLetras(p.getString("d_letras_v", null)),
        )
    }

    /** Cambia lo que se ve (sin guardar): se usa mientras se arrastra. */
    fun mostrar(d: Diseno) {
        estado.value = d
    }

    fun guardar(p: SharedPreferences, d: Diseno = estado.value) {
        estado.value = d
        p.edit()
            .putString("d_dial", d.dial.name)
            .putString("d_colores", d.colores.name)
            .putString("d_cajas_h2", escribirCajas(d.horizontal))
            .putString("d_cajas_v3", escribirCajas(d.vertical))
            .putString("d_letras_h", escribirLetras(d.letrasH))
            .putString("d_letras_v", escribirLetras(d.letrasV))
            .apply()
    }

    private fun escribirLetras(m: Map<Letra, Float>) =
        m.entries.joinToString(";") { (l, v) -> String.format(Locale.US, "%s:%.2f", l.name, v) }

    private fun leerLetras(texto: String?): Map<Letra, Float> =
        texto.orEmpty().split(";").mapNotNull { parte ->
            val kv = parte.split(":")
            val l = runCatching { Letra.valueOf(kv[0]) }.getOrNull() ?: return@mapNotNull null
            kv.getOrNull(1)?.toFloatOrNull()?.let { l to it }
        }.toMap()

    private fun escribirCajas(m: Map<Bloque, Caja>) = m.entries.joinToString(";") { (b, c) ->
        String.format(Locale.US, "%s:%.4f,%.4f,%.4f,%.4f", b.name, c.x, c.y, c.w, c.h)
    }

    private fun leerCajas(texto: String?, porDefecto: Map<Bloque, Caja>): Map<Bloque, Caja> {
        if (texto.isNullOrBlank()) return porDefecto
        val leidas = texto.split(";").mapNotNull { parte ->
            val (nombre, numeros) = parte.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
            val b = runCatching { Bloque.valueOf(nombre) }.getOrNull() ?: return@mapNotNull null
            val n = numeros.split(",").mapNotNull { it.toFloatOrNull() }
            if (n.size != 4) null else b to Caja(n[0], n[1], n[2], n[3])
        }.toMap()
        return porDefecto + leidas
    }
}
