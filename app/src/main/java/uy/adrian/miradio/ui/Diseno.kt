package uy.adrian.miradio.ui

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import java.util.Locale
import kotlin.math.abs

/** Cómo se ve el dial. */
enum class TipoDial(val titulo: String) {
    /** La regla de siempre: se desliza con el dedo. */
    REGLA("Dial"),
    /** Ventana con las escalas FM/AM y perilla de sintonía (DialVentana). */
    KNOB("Knob"),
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
    /** Antes era la fila de 5 botones; ahora es la perilla de volumen (el nombre queda por los diseños guardados). */
    BOTONES("Volumen"),
    MEMORIAS("Memorias"),
}

/** Lugar de un bloque, en proporción del área (0 a 1). */
data class Caja(val x: Float, val y: Float, val w: Float, val h: Float)

// Acostado: arriba el visor y el dial con sus flechas; abajo las memorias a lo ancho
// y la perilla de volumen en la esquina, casi cuadrada.
val CAJAS_HORIZONTAL = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 0.45f, 0.56f),
    Bloque.DIAL to Caja(0.45f, 0f, 0.55f, 0.56f),
    Bloque.MEMORIAS to Caja(0f, 0.56f, 0.80f, 0.44f),
    Bloque.BOTONES to Caja(0.80f, 0.56f, 0.20f, 0.44f),
)

// Parado: todo a lo ancho; la perilla abajo, cerca del pulgar
val CAJAS_VERTICAL = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 1f, 0.27f),
    Bloque.DIAL to Caja(0f, 0.27f, 1f, 0.20f),
    Bloque.MEMORIAS to Caja(0f, 0.47f, 1f, 0.35f),
    Bloque.BOTONES to Caja(0f, 0.82f, 1f, 0.18f),
)

// Los que venían antes de la perilla de volumen: si alguien los tiene guardados tal cual, pasa a los nuevos
private val CAJAS_HORIZONTAL_VIEJAS = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 0.5f, 0.56f),
    Bloque.BOTONES to Caja(0.51f, 0f, 0.49f, 0.26f),
    Bloque.DIAL to Caja(0.51f, 0.27f, 0.49f, 0.29f),
    Bloque.MEMORIAS to Caja(0f, 0.58f, 1f, 0.42f),
)

private val CAJAS_VERTICAL_VIEJAS = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 1f, 0.30f),
    Bloque.DIAL to Caja(0f, 0.31f, 1f, 0.22f),
    Bloque.BOTONES to Caja(0f, 0.54f, 1f, 0.12f),
    Bloque.MEMORIAS to Caja(0f, 0.67f, 1f, 0.33f),
)

/** Diseños armados para elegir en el modo edición. Se aplican solo a la posición del teléfono en que se está. */
enum class DisenoListo(
    val titulo: String,
    val detalle: String,
    val horizontal: Map<Bloque, Caja>,
    val vertical: Map<Bloque, Caja>,
    val letras: Map<Letra, Float> = emptyMap(),
) {
    COMO_VENIA("Como venía", "El diseño de fábrica", CAJAS_HORIZONTAL, CAJAS_VERTICAL),
    AUTO(
        "Auto", "Dial y memorias grandes, para mirar de reojo manejando",
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 0.36f, 0.46f),
            Bloque.DIAL to Caja(0.36f, 0f, 0.64f, 0.46f),
            Bloque.MEMORIAS to Caja(0f, 0.46f, 0.82f, 0.54f),
            Bloque.BOTONES to Caja(0.82f, 0.46f, 0.18f, 0.54f),
        ),
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 1f, 0.21f),
            Bloque.DIAL to Caja(0f, 0.21f, 1f, 0.24f),
            Bloque.MEMORIAS to Caja(0f, 0.45f, 1f, 0.40f),
            Bloque.BOTONES to Caja(0f, 0.85f, 1f, 0.15f),
        ),
    ),
    GIGANTES(
        "Números gigantes", "El número de la radio bien grande",
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 0.64f, 0.62f),
            Bloque.DIAL to Caja(0.64f, 0f, 0.36f, 0.62f),
            Bloque.MEMORIAS to Caja(0f, 0.62f, 0.82f, 0.38f),
            Bloque.BOTONES to Caja(0.82f, 0.62f, 0.18f, 0.38f),
        ),
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 1f, 0.36f),
            Bloque.DIAL to Caja(0f, 0.36f, 1f, 0.18f),
            Bloque.MEMORIAS to Caja(0f, 0.54f, 1f, 0.31f),
            Bloque.BOTONES to Caja(0f, 0.85f, 1f, 0.15f),
        ),
        // Menos texto alrededor así el número se luce
        mapOf(Letra.VISOR_TEXTO to 0.8f),
    ),
    ;

    fun cajas(horizontal: Boolean) = if (horizontal) this.horizontal else vertical
}

data class Diseno(
    val dial: TipoDial = TipoDial.REGLA,
    val colores: SkinColor = SkinColor.GRIS,
    val horizontal: Map<Bloque, Caja> = CAJAS_HORIZONTAL,
    val vertical: Map<Bloque, Caja> = CAJAS_VERTICAL,
    /** Tamaño de letra/números dentro de cada bloque (1 = automático), aparte acostado y parado. */
    val letrasH: Map<Letra, Float> = emptyMap(),
    val letrasV: Map<Letra, Float> = emptyMap(),
) {
    fun letra(l: Letra, horizontal: Boolean) = letras(horizontal)[l] ?: 1f

    fun cajas(horizontal: Boolean) = if (horizontal) this.horizontal else vertical
    fun letras(horizontal: Boolean) = if (horizontal) letrasH else letrasV

    /** Cambia lugares y tamaños de letra de una sola posición del teléfono. */
    fun con(horizontal: Boolean, cajas: Map<Bloque, Caja>, letras: Map<Letra, Float>) =
        if (horizontal) copy(horizontal = cajas, letrasH = letras) else copy(vertical = cajas, letrasV = letras)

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
    BOTONES_ICONOS(Bloque.BOTONES, "Perilla"),
    MEMORIAS_NUMERO(Bloque.MEMORIAS, "Número"),
    MEMORIAS_NOMBRE(Bloque.MEMORIAS, "Nombre"),
}

object DisenoStore {
    val estado = mutableStateOf(Diseno())

    /** Si la pantalla principal está en modo "acomodar" (se entra desde Ajustes). */
    val editando = mutableStateOf(false)

    fun cargar(p: SharedPreferences) {
        estado.value = Diseno(
            dial = leerDial(p.getString("d_dial", null)),
            colores = runCatching { SkinColor.valueOf(p.getString("d_colores", "GRIS")!!) }.getOrDefault(SkinColor.GRIS),
            horizontal = leerCajas(p.getString("d_cajas_h2", null), CAJAS_HORIZONTAL, CAJAS_HORIZONTAL_VIEJAS),
            vertical = leerCajas(p.getString("d_cajas_v3", null), CAJAS_VERTICAL, CAJAS_VERTICAL_VIEJAS),
            letrasH = leerLetras(p.getString("d_letras_h", null)),
            letrasV = leerLetras(p.getString("d_letras_v", null)),
        )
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

    // La "Rueda" de antes ahora es el Knob
    private fun leerDial(nombre: String?): TipoDial = when (nombre) {
        "RUEDA" -> TipoDial.KNOB
        null -> TipoDial.REGLA
        else -> runCatching { TipoDial.valueOf(nombre) }.getOrDefault(TipoDial.REGLA)
    }

    // ------------------------------------------------ Deshacer (solo mientras se edita)

    private data class Paso(val cajas: Map<Bloque, Caja>, val letras: Map<Letra, Float>)

    private const val MAX_DESHACER = 30
    private val pilaH = mutableStateListOf<Paso>()
    private val pilaV = mutableStateListOf<Paso>()
    private var ultimaLetra: Pair<Letra, Boolean>? = null
    private var cuandoLetra = 0L

    private fun pila(horizontal: Boolean) = if (horizontal) pilaH else pilaV

    /** Guarda cómo está ahora la posición indicada, para poder volver con Deshacer. */
    fun anotar(horizontal: Boolean) {
        val d = estado.value
        val pila = pila(horizontal)
        val paso = Paso(d.cajas(horizontal), d.letras(horizontal))
        if (pila.lastOrNull() != paso) pila.add(paso)
        while (pila.size > MAX_DESHACER) pila.removeAt(0)
        ultimaLetra = null
    }

    /** Como [anotar], pero tocar varias veces seguidas − o + de la misma letra cuenta como un solo paso. */
    fun anotarLetra(l: Letra, horizontal: Boolean) {
        val ahora = System.currentTimeMillis()
        val seguida = ultimaLetra == (l to horizontal) && ahora - cuandoLetra < 1500
        if (!seguida) anotar(horizontal)
        ultimaLetra = l to horizontal
        cuandoLetra = ahora
    }

    fun puedeDeshacer(horizontal: Boolean) = pila(horizontal).isNotEmpty()

    fun deshacer(p: SharedPreferences, horizontal: Boolean) {
        val pila = pila(horizontal)
        if (pila.isEmpty()) return
        val paso = pila.removeAt(pila.lastIndex)
        ultimaLetra = null
        guardar(p, estado.value.con(horizontal, paso.cajas, paso.letras))
    }

    fun olvidarDeshacer() {
        pilaH.clear()
        pilaV.clear()
        ultimaLetra = null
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

    private fun leerCajas(texto: String?, porDefecto: Map<Bloque, Caja>, viejas: Map<Bloque, Caja>): Map<Bloque, Caja> {
        if (texto.isNullOrBlank()) return porDefecto
        val leidas = texto.split(";").mapNotNull { parte ->
            val (nombre, numeros) = parte.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
            val b = runCatching { Bloque.valueOf(nombre) }.getOrNull() ?: return@mapNotNull null
            val n = numeros.split(",").mapNotNull { it.toFloatOrNull() }
            if (n.size != 4) null else b to Caja(n[0], n[1], n[2], n[3])
        }.toMap()
        // Si nunca lo tocó (quedó guardado el diseño de fábrica viejo), pasa al nuevo
        val sinTocar = viejas.all { (b, v) ->
            val l = leidas[b] ?: return@all false
            abs(l.x - v.x) < 1e-3f && abs(l.y - v.y) < 1e-3f && abs(l.w - v.w) < 1e-3f && abs(l.h - v.h) < 1e-3f
        }
        if (sinTocar) return porDefecto
        // Lo guardado que haya quedado encimado o afuera se acomoda al cargar
        return acomodar(porDefecto + leidas, null)
    }
}
