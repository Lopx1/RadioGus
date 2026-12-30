package uy.adrian.miradio.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uy.adrian.miradio.Config
import java.net.HttpURLConnection
import java.net.URL

/** Si una radio anda o está caída, y cuándo se supo (System.currentTimeMillis). */
data class EstadoRadio(val anda: Boolean, val cuando: Long)

/**
 * Estado de las radios: si andan o están caídas. Se sabe de dos formas:
 * - al sonar (lo avisa audio/Transmision), y
 * - con un chequeo activo de favoritas + historial (ver [revisar]), solo con la app a la vista.
 * En los canales de YouTube (banda YT) "anda" quiere decir "está en vivo ahora" (sin bajar audio).
 * Se guarda en Prefs.SALUD para que los puntitos sigan al volver a abrir.
 */
object Salud {
    /** Pasado este tiempo, lo que se sabía ya no vale (no se muestra puntito). */
    private const val VIGENCIA_MS = 24 * 3_600_000L
    private const val MAX_GUARDADAS = 300
    private const val TIMEOUT_MS = 6_000
    private const val MAX_BYTES = 16 * 1024
    private const val MIN_BYTES = 2 * 1024
    /** Si se supo hace menos que esto (por ejemplo, porque sonó), no se vuelve a pedir. */
    private const val RECIENTE_MS = 5 * 60_000L

    val estado = MutableStateFlow<Map<String, EstadoRadio>>(emptyMap())
    private var prefs: SharedPreferences? = null

    fun iniciar(context: Context) {
        if (prefs != null) return
        val p = Prefs.of(context)
        prefs = p
        estado.value = leer(p)
    }

    /** Lo que se sabe de la radio [id], o null si no se sabe (o es viejo). */
    fun de(mapa: Map<String, EstadoRadio>, id: String, ahora: Long = System.currentTimeMillis()): EstadoRadio? =
        mapa[id]?.takeIf { ahora - it.cuando < VIGENCIA_MS }

    fun marcar(context: Context, id: String?, anda: Boolean) {
        if (id.isNullOrBlank()) return
        iniciar(context)
        marcar(id, anda)
    }

    /** Como [marcar] pero sin contexto: se guarda solo si Salud ya se inició (lo hace Repositorio). */
    internal fun marcar(id: String, anda: Boolean) {
        val ahora = System.currentTimeMillis()
        val guardado = estado.updateAndGet { viejo ->
            val nuevo = LinkedHashMap(viejo)
            nuevo.remove(id)
            nuevo[id] = EstadoRadio(anda, ahora)
            // Que no crezca sin fin: se tiran las más viejas
            if (nuevo.size > MAX_GUARDADAS) {
                nuevo.entries.sortedBy { it.value.cuando }.take(nuevo.size - MAX_GUARDADAS)
                    .forEach { nuevo.remove(it.key) }
            }
            nuevo
        }
        prefs?.let { guardar(it, guardado) }
    }

    /**
     * Chequeo activo: pide cada radio (hasta 3 a la vez) y anota si anda.
     * Se salta las que se supieron hace muy poco. Corre en Dispatchers.IO.
     */
    suspend fun revisar(context: Context, radios: List<Emisora>) = withContext(Dispatchers.IO) {
        iniciar(context)
        // Sin internet ninguna contesta, y no por eso están caídas
        if (!Red.hayInternet(context)) return@withContext
        val ahora = System.currentTimeMillis()
        val pendientes = radios.filter { it.tieneSenal }.distinctBy { it.id }
            .filter { e -> estado.value[e.id]?.let { ahora - it.cuando > RECIENTE_MS } ?: true }
        val cupo = Semaphore(3)
        coroutineScope {
            pendientes.map { e ->
                async {
                    cupo.withPermit {
                        val canal = YouTube.canalDe(e)
                        if (canal != null) {
                            // Canal de YouTube: anda = está en vivo. Si no hay red no se anota nada.
                            YouTube.estaEnVivo(canal)?.let { marcar(context, e.id, it) }
                        } else {
                            // Prueba hasta dos transmisiones de la radio: alcanza con que una ande.
                            // Las que apuntan al teléfono o a la red de la casa no se piden.
                            val publicas = e.streams.filter { Red.esUrlPublica(it.url) }.take(2)
                            if (publicas.isNotEmpty()) {
                                val anda = publicas.any { probar(it.url) }
                                // Se pudo cortar la red en el medio
                                if (anda || Red.hayInternet(context)) marcar(context, e.id, anda)
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    /** true si la URL responde 2xx y manda bytes que parecen audio (o una lista HLS). */
    fun probar(url: String): Boolean = sondear(url).anda

    /** Lo que se supo al pedir una URL: si anda y, si la radio lo manda, su nombre (icy-name) y kbps. */
    data class Sondeo(val anda: Boolean, val nombre: String? = null, val kbps: Int = 0, val tipo: String = "")

    /** Como [probar], pero además devuelve las cabeceras útiles. Bloqueante. */
    fun sondear(url: String): Sondeo = runCatching {
        var direccion = url
        repeat(4) {
            // Ni la primera ni las redirecciones pueden ir al teléfono o a la red de la casa
            if (!Red.esUrlPublica(direccion)) return Sondeo(false)
            val c = URL(direccion).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = TIMEOUT_MS
                c.readTimeout = TIMEOUT_MS
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", Config.USER_AGENT)
                c.setRequestProperty("Icy-MetaData", "0")
                val codigo = c.responseCode
                if (codigo in 300..399) {
                    val destino = c.getHeaderField("Location") ?: return Sondeo(false)
                    direccion = URL(URL(direccion), destino).toString()
                    return@repeat
                }
                if (codigo !in 200..299) return Sondeo(false)
                val tipo = c.contentType.orEmpty().lowercase()
                if (tipo.startsWith("text/html")) return Sondeo(false)
                val nombre = c.getHeaderField("icy-name")?.trim()?.takeIf { it.isNotEmpty() }
                val kbps = c.getHeaderField("icy-br")?.substringBefore(',')?.trim()?.toIntOrNull() ?: 0
                fun sondeo(anda: Boolean) = Sondeo(anda, nombre, kbps, tipo)
                val buffer = ByteArray(4096)
                var total = 0
                c.inputStream.use { entrada ->
                    val primeros = ByteArray(16)
                    var cuantosPrimeros = 0
                    while (total < MAX_BYTES) {
                        val n = entrada.read(buffer, 0, minOf(buffer.size, MAX_BYTES - total))
                        if (n <= 0) break
                        if (cuantosPrimeros < primeros.size) {
                            val k = minOf(n, primeros.size - cuantosPrimeros)
                            System.arraycopy(buffer, 0, primeros, cuantosPrimeros, k)
                            cuantosPrimeros += k
                        }
                        total += n
                    }
                    val inicio = String(primeros, 0, cuantosPrimeros, Charsets.ISO_8859_1)
                    // Una lista HLS es texto corto: si empieza bien, se da por buena
                    if (inicio.startsWith("#EXTM3U")) return sondeo(true)
                    if (inicio.trimStart().startsWith("<")) return sondeo(false) // una página web, no audio
                }
                return sondeo(total >= MIN_BYTES)
            } finally {
                c.disconnect()
            }
        }
        Sondeo(false)
    }.getOrDefault(Sondeo(false))

    private fun leer(p: SharedPreferences): Map<String, EstadoRadio> = runCatching {
        val o = JSONObject(p.getString(Prefs.SALUD, "{}") ?: "{}")
        val salida = LinkedHashMap<String, EstadoRadio>()
        o.keys().forEach { k ->
            val v = o.getJSONObject(k)
            salida[k] = EstadoRadio(v.optBoolean("a", false), v.optLong("t", 0L))
        }
        salida as Map<String, EstadoRadio>
    }.getOrDefault(emptyMap())

    private fun guardar(p: SharedPreferences, mapa: Map<String, EstadoRadio>) {
        val o = JSONObject()
        mapa.forEach { (k, v) -> o.put(k, JSONObject().put("a", v.anda).put("t", v.cuando)) }
        p.edit().putString(Prefs.SALUD, o.toString()).apply()
    }
}
