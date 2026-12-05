package uy.adrian.miradio.data

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Buscador de radios por nombre, ciudad o frecuencia, que perdona errores de tipeo.
 * Funciones puras (sin Android), probadas en BuscadorTest.
 */
object Buscador {
    const val EXACTO = 4
    const val EMPIEZA = 3
    const val CONTIENE = 2
    const val PARECIDO = 1
    const val NADA = 0

    private val reDecimal = Regex("""(\d)[.,](\d)""")
    private val reEspacios = Regex(" +")
    private val reNumero = Regex("""^\d{2,5}$""")

    /** Minúsculas, sin tildes ni signos; "97.1" y "97,1" quedan "971". */
    fun normalizar(s: String): String =
        Texto.normalizar(reDecimal.replace(s, "$1$2"))
            .replace('.', ' ')
            .replace(reEspacios, " ")
            .trim()

    /** La frecuencia en dígitos: 97.1 FM → "971", 690 AM → "690", online → "". */
    fun digitosFrecuencia(e: Emisora): String = e.frecuenciaTexto().filter { it.isDigit() }

    /**
     * Lo que de una radio hace falta para buscarla, ya normalizado (normalizar con Normalizer + Regex
     * es lo caro: se hace una vez por radio y no en cada tecla). Se guarda con los datos de origen
     * para saber si la radio cambió.
     */
    private class Ficha(e: Emisora) {
        val nombreOrigen = e.nombre
        val ciudadOrigen = e.ciudad
        val banda = e.banda
        val frecuenciaOrigen = e.frecuencia
        val nombre = normalizar(e.nombre)
        val frec = digitosFrecuencia(e)
        val todo: String
        val palabrasTodo: List<String>
        val palabrasNombre: List<String>

        init {
            val ciudad = normalizar(e.ciudad)
            todo = listOf(nombre, ciudad, frec, e.banda.name.lowercase()).filter { it.isNotEmpty() }.joinToString(" ")
            palabrasTodo = todo.split(' ').filter { it.isNotEmpty() }
            palabrasNombre = nombre.split(' ').filter { it.isNotEmpty() }
        }

        fun esDe(e: Emisora) =
            e.nombre == nombreOrigen && e.ciudad == ciudadOrigen && e.banda == banda && e.frecuencia == frecuenciaOrigen
    }

    /** Fichas ya armadas por id (se usa desde varios hilos: la búsqueda corre en segundo plano). */
    private val fichas = ConcurrentHashMap<String, Ficha>()
    private const val MAX_FICHAS = 8000

    private fun ficha(e: Emisora): Ficha {
        val f = fichas[e.id]
        if (f != null && f.esDe(e)) return f
        val nueva = Ficha(e)
        if (fichas.size >= MAX_FICHAS) fichas.clear()
        fichas[e.id] = nueva
        return nueva
    }

    /** La búsqueda ya normalizada y partida: se arma una sola vez para todas las radios. */
    private class Consulta(val q: String) {
        val esNumero = reNumero.matches(q)
        val palabras = q.split(' ').filter { it.isNotEmpty() }
    }

    /** Qué tan bien encaja [e] con la búsqueda ya normalizada [q] (ver EXACTO…NADA). */
    fun puntaje(e: Emisora, q: String): Int {
        if (q.isBlank()) return NADA
        return puntaje(ficha(e), Consulta(q))
    }

    private fun puntaje(f: Ficha, c: Consulta): Int {
        val q = c.q
        val nombre = f.nombre
        val frec = f.frec

        if (c.esNumero && frec.isNotEmpty()) {
            if (frec == q) return EXACTO
            if (frec.startsWith(q)) return EMPIEZA
        }
        if (nombre == q) return EXACTO
        if (nombre.startsWith(q)) return EMPIEZA

        if (f.todo.contains(q)) return CONTIENE

        val palabrasQ = c.palabras
        val palabrasTodo = f.palabrasTodo
        // Todas las palabras de la búsqueda aparecen (en cualquier orden): "sarandi 690"
        if (palabrasQ.all { p -> palabrasTodo.any { it.contains(p) } }) return CONTIENE

        // Con errores de tipeo: cada palabra aparece o se parece a una palabra del nombre
        val palabrasNombre = f.palabrasNombre
        val parecido = palabrasQ.all { p ->
            palabrasTodo.any { it.contains(p) } || palabrasNombre.any { seParece(p, it) }
        }
        return if (parecido) PARECIDO else NADA
    }

    /** Las radios que encajan con [consulta], de la más a la menos parecida (a igual puntaje, en el orden de [lista]). */
    fun buscar(lista: List<Emisora>, consulta: String): List<Emisora> {
        val q = normalizar(consulta)
        if (q.isBlank()) return lista
        val c = Consulta(q)
        return lista.asSequence()
            .map { it to puntaje(ficha(it), c) }
            .filter { it.second > NADA }
            .sortedByDescending { it.second } // sortedBy es estable: respeta el orden de la lista
            .map { it.first }
            .distinctBy { it.id }
            .toList()
    }

    /** Errores permitidos: ninguno con menos de 4 letras, 1 con 4 a 7, 2 con 8 o más. */
    fun tolerancia(largo: Int): Int = when {
        largo < 4 -> 0
        largo < 8 -> 1
        else -> 2
    }

    /** [p] (de la búsqueda) se parece a [palabra]: entera, o al principio (mientras se escribe). */
    fun seParece(p: String, palabra: String): Boolean {
        if (p.any { it.isDigit() }) return false
        val k = tolerancia(p.length)
        if (k == 0) return false
        // La distancia nunca baja de la diferencia de largos: ni se calcula si ya no llega
        if (abs(p.length - palabra.length) <= k && distancia(p, palabra) <= k) return true
        return palabra.length > p.length && distancia(p, palabra.take(p.length)) <= k
    }

    /** Distancia de Damerau-Levenshtein (versión de alineación óptima): cambios, letras de más o de menos, y dos letras dadas vuelta. */
    fun distancia(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        if (n == 0) return m
        if (m == 0) return n
        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j
        for (i in 1..n) {
            for (j in 1..m) {
                val costo = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + costo)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = minOf(v, d[i - 2][j - 2] + 1)
                }
                d[i][j] = v
            }
        }
        return d[n][m]
    }
}

/** Las categorías de la pantalla Emisoras, en el orden de la grilla. */
enum class Categoria(val titulo: String) {
    HISTORIAL("Historial"),
    FAVORITAS("Favoritas"),
    /** Canales de YouTube guardados (banda EN VIVO). */
    EN_VIVO("En vivo"),
    /** Radios propias agregadas por enlace. */
    AGREGADAS("Agregadas"),
    URUGUAY("Uruguay"),
    ARGENTINA("Argentina"),
    NOTICIAS("Noticias"),
    MUSICA("Música"),
    TANGO("Tango"),
    FOLCLORE("Folclore"),
    DEPORTES("Deportes"),
    ROCK("Rock"),
    CLASICA("Clásica"),
    TODAS("Todas"),
}

/**
 * Géneros de una radio: salen de los tags de Radio Browser y, si no hay (catálogo propio),
 * de palabras del nombre. Todo se compara normalizado (sin tildes, minúsculas).
 */
object Generos {
    /** Tags de Radio Browser (frases enteras dentro del tag) por categoría. */
    private val porTag: Map<Categoria, List<String>> = mapOf(
        Categoria.NOTICIAS to listOf(
            "news", "noticias", "noticiero", "informativo", "informativa", "informacion", "talk",
            "actualidad", "politica", "periodismo", "public radio", "hablada",
        ),
        Categoria.TANGO to listOf("tango", "milonga", "2x4"),
        Categoria.FOLCLORE to listOf(
            "folklore", "folclore", "folk", "folklorica", "folclorica", "nativa", "musica nativa",
            "chamame", "criolla", "gaucha", "regional", "musica del litoral",
        ),
        Categoria.DEPORTES to listOf("sports", "sport", "deportes", "deporte", "deportiva", "deportivo", "futbol", "football", "soccer"),
        Categoria.ROCK to listOf(
            "rock", "classic rock", "hard rock", "rock nacional", "alternative", "alternativo", "indie",
            "metal", "punk", "grunge",
        ),
        Categoria.CLASICA to listOf(
            "classical", "clasica", "musica clasica", "orchestra", "orquesta", "opera", "symphonic",
            "sinfonica", "baroque", "barroco", "chamber music",
        ),
        Categoria.MUSICA to listOf(
            "music", "musica", "pop", "hits", "top 40", "top40", "adult contemporary", "contemporary",
            "dance", "electronic", "latin", "latina", "latino", "cumbia", "tropical", "reggaeton",
            "oldies", "retro", "80s", "90s", "70s", "romantica", "baladas", "jazz", "blues", "reggae",
            "salsa", "candombe", "murga", "cuarteto", "variety", "variedad", "chill", "lounge",
        ),
    )

    /** Palabras del nombre (para el catálogo propio, que no trae tags). */
    private val porNombre: Map<Categoria, List<String>> = mapOf(
        Categoria.NOTICIAS to listOf("noticias", "informativa", "informativo", "news"),
        Categoria.TANGO to listOf("tango", "milonga", "2x4"),
        Categoria.FOLCLORE to listOf("folclore", "folklore", "nativa", "criolla", "gaucha", "chamame", "folk"),
        Categoria.DEPORTES to listOf("sport", "sports", "deportes", "deportiva", "deportivo", "futbol"),
        Categoria.ROCK to listOf("rock"),
        Categoria.CLASICA to listOf("clasica", "classical", "sinfonica"),
        Categoria.MUSICA to listOf("hits", "musica", "music", "pop", "cumbia", "tropical", "romantica", "retro", "latina", "jazz"),
    )

    /** Géneros que también cuentan como Música. */
    private val musicales = setOf(Categoria.TANGO, Categoria.FOLCLORE, Categoria.ROCK, Categoria.CLASICA)

    /** Frase entera dentro de un texto ya normalizado (sin Regex: se llama miles de veces). */
    private fun frase(texto: String, clave: String) = " $texto ".contains(" $clave ")

    fun de(e: Emisora): Set<Categoria> {
        val salida = HashSet<Categoria>()
        val tags = e.tags // ya vienen normalizados (RbStation.listaTags)
        for ((cat, claves) in porTag) {
            if (tags.any { tag -> claves.any { frase(tag, it) } }) salida += cat
        }
        val nombre = Texto.normalizar(e.nombre)
        for ((cat, claves) in porNombre) {
            if (claves.any { frase(nombre, it) }) salida += cat
        }
        if (salida.any { it in musicales }) salida += Categoria.MUSICA
        return salida
    }

    fun es(e: Emisora, c: Categoria): Boolean = c in de(e)
}
