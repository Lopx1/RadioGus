package uy.adrian.miradio.ui

import uy.adrian.miradio.BuildConfig
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import uy.adrian.miradio.data.Prefs
import java.util.Locale
import kotlin.math.abs

/** Cómo se ve el dial. */
enum class TipoDial(val titulo: String) {
    /** La regla de siempre: se desliza con el dedo. */
    REGLA("Dial"),
    /** "Perilla": ventana con las escalas FM/AM (DialVentana) y su propio bloque con la perilla de sintonía. */
    KNOB("Perilla"),
}

/** Cómo se ven las perillas de sintonía y de volumen. */
enum class TipoPerilla(val titulo: String) {
    /** Aluminio cepillado con aro cromado (de entrada). */
    METAL("Metal"),
    /** La oscura de baquelita de antes. */
    CLASICA("Clásica"),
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
    /** Solo en modo Perilla: la perilla de sintonía, aparte de la ventana. */
    SINTONIA("Perilla de sintonía"),
}

/** Lugar de un bloque, en proporción del área (0 a 1). */
data class Caja(val x: Float, val y: Float, val w: Float, val h: Float)

// Acostado: arriba el visor y el dial con sus flechas; abajo las memorias a lo ancho
// y la perilla de volumen en la esquina, casi cuadrada.
val CAJAS_HORIZONTAL = mapOf(
    // Copiado del diseño que armó Adrian en el X3 (2026-12-05): arriba visor | memorias,
    // abajo el dial a lo ancho y la perilla de volumen
    Bloque.VISOR to Caja(0f, 0f, 0.4461f, 0.5077f),
    Bloque.MEMORIAS to Caja(0.4461f, 0f, 0.5539f, 0.5077f),
    Bloque.DIAL to Caja(0f, 0.5077f, 0.80f, 0.4923f),
    Bloque.BOTONES to Caja(0.80f, 0.5077f, 0.20f, 0.4923f),
)

// Parado: todo a lo ancho; la perilla abajo, cerca del pulgar
val CAJAS_VERTICAL = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 1f, 0.27f),
    Bloque.DIAL to Caja(0f, 0.27f, 1f, 0.20f),
    Bloque.MEMORIAS to Caja(0f, 0.47f, 1f, 0.35f),
    Bloque.BOTONES to Caja(0f, 0.82f, 1f, 0.18f),
)

// Modo Perilla, acostado: como una radio de mesa. Arriba el visor y las memorias; abajo la ventana
// en el medio, entre la perilla de sintonía (izquierda) y la de volumen (derecha), las dos iguales.
/** Tamaños de letra de fábrica acostado (los que dejó Adrian en el X3). */
val LETRAS_FABRICA_H = mapOf(
    Letra.VISOR_NUMERO to 1.3f,
    Letra.VISOR_TEXTO to 1.1f,
    Letra.DIAL_NUMEROS to 0.7f,
)

val CAJAS_KNOB_HORIZONTAL = mapOf(
    // Copiado del diseño que armó Adrian en el X3 (2026-12-05): ventana grande arriba a la derecha,
    // abajo sintonía | memorias | volumen
    Bloque.VISOR to Caja(0f, 0f, 0.2848f, 0.50f),
    Bloque.DIAL to Caja(0.2848f, 0f, 0.7152f, 0.50f),
    Bloque.SINTONIA to Caja(0f, 0.50f, 0.2848f, 0.50f),
    Bloque.MEMORIAS to Caja(0.2848f, 0.50f, 0.5152f, 0.50f),
    Bloque.BOTONES to Caja(0.80f, 0.50f, 0.20f, 0.50f),
)

// Modo Perilla, parado: en una fila de tres la ventana quedaba muy chica, así que va a lo ancho
// y debajo las dos perillas, sintonía a la izquierda y volumen a la derecha.
val CAJAS_KNOB_VERTICAL = mapOf(
    Bloque.VISOR to Caja(0f, 0f, 1f, 0.25f),
    Bloque.MEMORIAS to Caja(0f, 0.25f, 1f, 0.33f),
    Bloque.DIAL to Caja(0f, 0.58f, 1f, 0.20f),
    Bloque.SINTONIA to Caja(0f, 0.78f, 0.5f, 0.22f),
    Bloque.BOTONES to Caja(0.5f, 0.78f, 0.5f, 0.22f),
)

/** Cajas de fábrica según el modo del dial y la posición del teléfono. */
fun cajasDeFabrica(dial: TipoDial, horizontal: Boolean): Map<Bloque, Caja> = when (dial) {
    TipoDial.REGLA -> if (horizontal) CAJAS_HORIZONTAL else CAJAS_VERTICAL
    TipoDial.KNOB -> if (horizontal) CAJAS_KNOB_HORIZONTAL else CAJAS_KNOB_VERTICAL
}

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

/**
 * Diseños armados para elegir en el modo edición. Se aplican solo a la posición del teléfono en que se está
 * y al modo del dial que se esté usando (el modo Perilla tiene su versión con la perilla de sintonía).
 */
enum class DisenoListo(
    val titulo: String,
    val detalle: String,
    val horizontal: Map<Bloque, Caja>,
    val vertical: Map<Bloque, Caja>,
    val knobHorizontal: Map<Bloque, Caja>,
    val knobVertical: Map<Bloque, Caja>,
    val letras: Map<Letra, Float> = emptyMap(),
) {
    COMO_VENIA(
        "Original", "El diseño predeterminado de la app",
        CAJAS_HORIZONTAL, CAJAS_VERTICAL, CAJAS_KNOB_HORIZONTAL, CAJAS_KNOB_VERTICAL,
    ),
    AUTO(
        "Auto", "Dial y memorias grandes, legibles de un vistazo al manejar",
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
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 0.34f, 0.46f),
            Bloque.MEMORIAS to Caja(0.34f, 0f, 0.66f, 0.46f),
            Bloque.SINTONIA to Caja(0f, 0.46f, 0.20f, 0.54f),
            Bloque.DIAL to Caja(0.20f, 0.46f, 0.60f, 0.54f),
            Bloque.BOTONES to Caja(0.80f, 0.46f, 0.20f, 0.54f),
        ),
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 1f, 0.20f),
            Bloque.MEMORIAS to Caja(0f, 0.20f, 1f, 0.36f),
            Bloque.DIAL to Caja(0f, 0.56f, 1f, 0.22f),
            Bloque.SINTONIA to Caja(0f, 0.78f, 0.5f, 0.22f),
            Bloque.BOTONES to Caja(0.5f, 0.78f, 0.5f, 0.22f),
        ),
    ),
    GIGANTES(
        "Números grandes", "La frecuencia en el mayor tamaño posible",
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
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 0.60f, 0.58f),
            Bloque.MEMORIAS to Caja(0.60f, 0f, 0.40f, 0.58f),
            Bloque.SINTONIA to Caja(0f, 0.58f, 0.20f, 0.42f),
            Bloque.DIAL to Caja(0.20f, 0.58f, 0.60f, 0.42f),
            Bloque.BOTONES to Caja(0.80f, 0.58f, 0.20f, 0.42f),
        ),
        mapOf(
            Bloque.VISOR to Caja(0f, 0f, 1f, 0.34f),
            Bloque.MEMORIAS to Caja(0f, 0.34f, 1f, 0.28f),
            Bloque.DIAL to Caja(0f, 0.62f, 1f, 0.18f),
            Bloque.SINTONIA to Caja(0f, 0.80f, 0.5f, 0.20f),
            Bloque.BOTONES to Caja(0.5f, 0.80f, 0.5f, 0.20f),
        ),
        // Menos texto alrededor así el número se luce
        mapOf(Letra.VISOR_TEXTO to 0.8f),
    ),
    ;

    fun cajas(horizontal: Boolean, dial: TipoDial): Map<Bloque, Caja> = when (dial) {
        TipoDial.REGLA -> if (horizontal) this.horizontal else vertical
        TipoDial.KNOB -> if (horizontal) knobHorizontal else knobVertical
    }
}

data class Diseno(
    val dial: TipoDial = TipoDial.KNOB,
    val colores: SkinColor = SkinColor.AZUL,
    val perilla: TipoPerilla = TipoPerilla.METAL,
    val horizontal: Map<Bloque, Caja> = CAJAS_HORIZONTAL,
    val vertical: Map<Bloque, Caja> = CAJAS_VERTICAL,
    /** Lugares del modo Perilla, guardados aparte (tienen la perilla de sintonía). */
    val knobH: Map<Bloque, Caja> = CAJAS_KNOB_HORIZONTAL,
    val knobV: Map<Bloque, Caja> = CAJAS_KNOB_VERTICAL,
    /** Tamaño de letra/números dentro de cada bloque (1 = automático), aparte acostado y parado. */
    val letrasH: Map<Letra, Float> = LETRAS_FABRICA_H,
    val letrasV: Map<Letra, Float> = emptyMap(),
) {
    fun letra(l: Letra, horizontal: Boolean) = letras(horizontal)[l] ?: 1f

    /** Las cajas que se ven: las del modo del dial en uso, en la posición indicada. */
    fun cajas(horizontal: Boolean, modo: TipoDial = dial): Map<Bloque, Caja> = when (modo) {
        TipoDial.REGLA -> if (horizontal) this.horizontal else vertical
        TipoDial.KNOB -> if (horizontal) knobH else knobV
    }
    fun letras(horizontal: Boolean) = if (horizontal) letrasH else letrasV

    /** Cambia lugares (del modo indicado) y tamaños de letra de una sola posición del teléfono. */
    fun con(horizontal: Boolean, cajas: Map<Bloque, Caja>, letras: Map<Letra, Float>, modo: TipoDial = dial): Diseno {
        val conCajas = when {
            modo == TipoDial.KNOB && horizontal -> copy(knobH = cajas)
            modo == TipoDial.KNOB -> copy(knobV = cajas)
            horizontal -> copy(horizontal = cajas)
            else -> copy(vertical = cajas)
        }
        return if (horizontal) conCajas.copy(letrasH = letras) else conCajas.copy(letrasV = letras)
    }

    /** Cambia un tamaño solo en la posición del teléfono indicada. */
    fun conLetra(l: Letra, v: Float, horizontal: Boolean) =
        if (horizontal) copy(letrasH = letrasH + (l to v)) else copy(letrasV = letrasV + (l to v))

    /** Vuelve a como venía solo la posición indicada (lugares del modo en uso y tamaños). */
    fun reiniciado(horizontal: Boolean) =
        con(horizontal, cajasDeFabrica(dial, horizontal), if (horizontal) LETRAS_FABRICA_H else emptyMap())

    /**
     * Vuelve TODO el diseño a como venía: los lugares de los dos modos (Dial y Perilla), en vertical y en
     * horizontal, y los tamaños de letra. No toca los colores ni el tipo de perilla.
     */
    fun reiniciadoTodo() = copy(
        horizontal = CAJAS_HORIZONTAL,
        vertical = CAJAS_VERTICAL,
        knobH = CAJAS_KNOB_HORIZONTAL,
        knobV = CAJAS_KNOB_VERTICAL,
        letrasH = LETRAS_FABRICA_H,
        letrasV = emptyMap(),
    )
}

/** Lo que se puede agrandar o achicar adentro de los bloques. */
enum class Letra(val bloque: Bloque, val titulo: String) {
    VISOR_NUMERO(Bloque.VISOR, "Número"),
    VISOR_TEXTO(Bloque.VISOR, "Texto"),
    DIAL_NUMEROS(Bloque.DIAL, "Números"),
    BOTONES_ICONOS(Bloque.BOTONES, "Perilla"),
    MEMORIAS_NUMERO(Bloque.MEMORIAS, "Número"),
    MEMORIAS_NOMBRE(Bloque.MEMORIAS, "Nombre"),
    SINTONIA_PERILLA(Bloque.SINTONIA, "Perilla"),
}

object DisenoStore {
    val estado = mutableStateOf(Diseno())

    /** Si la pantalla principal está en modo "acomodar" (se entra desde Ajustes). */
    val editando = mutableStateOf(false)

    /** Cómo estaba todo al entrar a editar: "Cancelar" vuelve a esto. Null fuera de la edición. */
    var foto: Diseno? = null
        private set

    /** Entra al modo edición sacando una foto del diseño (lugares y letras de todo; los colores no cambian al editar). */
    fun empezarEdicion() {
        olvidarDeshacer()
        foto = estado.value
        editando.value = true
    }

    /** Si lo que se ve ahora es distinto de la foto del principio. */
    fun hayCambiosDeEdicion(): Boolean = foto?.let { it != estado.value } ?: false

    /** "Listo": lo hecho ya está guardado; solo se sale. */
    fun terminarEdicion() {
        editando.value = false
        foto = null
        olvidarDeshacer()
    }

    /** "Cancelar": vuelve a la foto del principio y sale. */
    fun cancelarEdicion(p: SharedPreferences) {
        foto?.let { guardar(p, it) }
        terminarEdicion()
    }

    fun cargar(p: SharedPreferences) {
        estado.value = Diseno(
            dial = leerDial(p.getString("d_dial", null)),
            colores = runCatching { SkinColor.valueOf(p.getString("d_colores", "AZUL")!!) }.getOrDefault(SkinColor.AZUL),
            perilla = runCatching { TipoPerilla.valueOf(p.getString(Prefs.TIPO_PERILLA, "METAL")!!) }.getOrDefault(TipoPerilla.METAL),
            horizontal = leerCajas(p.getString("d_cajas_h2", null), CAJAS_HORIZONTAL, CAJAS_HORIZONTAL_VIEJAS),
            vertical = leerCajas(p.getString("d_cajas_v3", null), CAJAS_VERTICAL, CAJAS_VERTICAL_VIEJAS),
            // Claves nuevas: lo que estaba guardado en modo knob antes de la perilla aparte no se mezcla
            knobH = leerCajas(p.getString("d_knob_h", null), CAJAS_KNOB_HORIZONTAL),
            knobV = leerCajas(p.getString("d_knob_v", null), CAJAS_KNOB_VERTICAL),
            letrasH = p.getString("d_letras_h", null)?.let { leerLetras(it) } ?: LETRAS_FABRICA_H,
            letrasV = leerLetras(p.getString("d_letras_v", null)),
        )
    }

    fun guardar(p: SharedPreferences, d: Diseno = estado.value) {
        estado.value = d
        p.edit()
            .putString("d_dial", d.dial.name)
            .putString("d_colores", d.colores.name)
            .putString(Prefs.TIPO_PERILLA, d.perilla.name)
            .putString("d_cajas_h2", escribirCajas(d.horizontal))
            .putString("d_cajas_v3", escribirCajas(d.vertical))
            .putString("d_knob_h", escribirCajas(d.knobH))
            .putString("d_knob_v", escribirCajas(d.knobV))
            .putString("d_letras_h", escribirLetras(d.letrasH))
            .putString("d_letras_v", escribirLetras(d.letrasV))
            .apply()
        // Para poder copiar un diseño armado en el teléfono: queda entero en el logcat, en una línea (solo en debug)
        if (BuildConfig.DEBUG) runCatching { Log.i("MiRadioDiseno", aJson(d).toString()) }
    }

    /** El diseño completo (cajas de los dos modos y las dos posiciones, y tamaños de letra) en JSON. */
    private fun aJson(d: Diseno): JSONObject {
        fun cajas(m: Map<Bloque, Caja>) = JSONObject().apply {
            m.forEach { (b, c) ->
                put(b.name, JSONArray().put(c.x.toDouble()).put(c.y.toDouble()).put(c.w.toDouble()).put(c.h.toDouble()))
            }
        }
        fun letras(m: Map<Letra, Float>) = JSONObject().apply { m.forEach { (l, v) -> put(l.name, v.toDouble()) } }
        return JSONObject()
            .put("dial", d.dial.name)
            .put("colores", d.colores.name)
            .put("perilla", d.perilla.name)
            .put("dialH", cajas(d.horizontal))
            .put("dialV", cajas(d.vertical))
            .put("perillaH", cajas(d.knobH))
            .put("perillaV", cajas(d.knobV))
            .put("letrasH", letras(d.letrasH))
            .put("letrasV", letras(d.letrasV))
    }

    // La "Rueda" de antes ahora es el modo Perilla
    private fun leerDial(nombre: String?): TipoDial = when (nombre) {
        "RUEDA" -> TipoDial.KNOB
        null -> TipoDial.KNOB
        else -> runCatching { TipoDial.valueOf(nombre) }.getOrDefault(TipoDial.REGLA)
    }

    // ------------------------------------------------ Deshacer (solo mientras se edita)

    private data class Paso(val modo: TipoDial, val cajas: Map<Bloque, Caja>, val letras: Map<Letra, Float>)

    private const val MAX_DESHACER = 30
    private val pilaH = mutableStateListOf<Paso>()
    private val pilaV = mutableStateListOf<Paso>()
    private var ultimaLetra: Pair<Any, Boolean>? = null
    private var cuandoLetra = 0L

    private fun pila(horizontal: Boolean) = if (horizontal) pilaH else pilaV

    /** Guarda cómo está ahora la posición indicada, para poder volver con Deshacer. */
    fun anotar(horizontal: Boolean) {
        val d = estado.value
        val pila = pila(horizontal)
        val paso = Paso(d.dial, d.cajas(horizontal), d.letras(horizontal))
        if (pila.lastOrNull() != paso) pila.add(paso)
        while (pila.size > MAX_DESHACER) pila.removeAt(0)
        ultimaLetra = null
    }

    /** Como [anotar], pero tocar varias veces seguidas − o + de la misma letra cuenta como un solo paso. */
    fun anotarLetra(l: Letra, horizontal: Boolean) = anotarSeguido(l, horizontal)

    /** Igual, para cualquier gesto repetido (las flechas del control remoto sobre un bloque, por ejemplo). */
    fun anotarSeguido(clave: Any, horizontal: Boolean) {
        val ahora = System.currentTimeMillis()
        val seguida = ultimaLetra == (clave to horizontal) && ahora - cuandoLetra < 1500
        if (!seguida) anotar(horizontal)
        ultimaLetra = clave to horizontal
        cuandoLetra = ahora
    }

    fun puedeDeshacer(horizontal: Boolean) = pila(horizontal).isNotEmpty()

    fun deshacer(p: SharedPreferences, horizontal: Boolean) {
        val pila = pila(horizontal)
        if (pila.isEmpty()) return
        val paso = pila.removeAt(pila.lastIndex)
        ultimaLetra = null
        guardar(p, estado.value.con(horizontal, paso.cajas, paso.letras, paso.modo))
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
            kv.getOrNull(1)?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { l to it.coerceIn(0.5f, 2.5f) }
        }.toMap()

    private fun escribirCajas(m: Map<Bloque, Caja>) = m.entries.joinToString(";") { (b, c) ->
        String.format(Locale.US, "%s:%.4f,%.4f,%.4f,%.4f", b.name, c.x, c.y, c.w, c.h)
    }

    private fun leerCajas(
        texto: String?,
        porDefecto: Map<Bloque, Caja>,
        viejas: Map<Bloque, Caja> = emptyMap(),
    ): Map<Bloque, Caja> {
        if (texto.isNullOrBlank()) return porDefecto
        val leidas = texto.split(";").mapNotNull { parte ->
            val (nombre, numeros) = parte.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
            // Solo los bloques que tiene este modo (la Regla no tiene perilla de sintonía)
            val b = runCatching { Bloque.valueOf(nombre) }.getOrNull()?.takeIf { it in porDefecto } ?: return@mapNotNull null
            val n = numeros.split(",").mapNotNull { n -> n.toFloatOrNull()?.takeIf { it.isFinite() } }
            if (n.size != 4) null else b to Caja(n[0], n[1], n[2], n[3])
        }.toMap()
        // Si nunca lo tocó (quedó guardado el diseño de fábrica viejo), pasa al nuevo
        val sinTocar = viejas.isNotEmpty() && viejas.all { (b, v) ->
            val l = leidas[b] ?: return@all false
            abs(l.x - v.x) < 1e-3f && abs(l.y - v.y) < 1e-3f && abs(l.w - v.w) < 1e-3f && abs(l.h - v.h) < 1e-3f
        }
        if (sinTocar) return porDefecto
        // Lo guardado que haya quedado encimado o afuera se acomoda al cargar
        return acomodar(porDefecto + leidas, null)
    }
}
