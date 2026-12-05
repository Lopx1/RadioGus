package uy.adrian.miradio.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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
        val ahora = System.currentTimeMillis()
        estado.update { viejo ->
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
        prefs?.let { guardar(it, estado.value) }
    }

    /**
     * Chequeo activo: pide cada radio (hasta 3 a la vez) y anota si anda.
     * Se salta las que se supieron hace muy poco. Corre en Dispatchers.IO.
     */
    suspend fun revisar(context: Context, radios: List<Emisora>) = withContext(Dispatchers.IO) {
        iniciar(context)
        val ahora = System.currentTimeMillis()
        val pendientes = radios.filter { it.tieneSenal }.distinctBy { it.id }
            .filter { e -> estado.value[e.id]?.let { ahora - it.cuando > RECIENTE_MS } ?: true }
        val cupo = Semaphore(3)
        coroutineScope {
            pendientes.map { e ->
                async {
                    cupo.withPermit {
                        // Prueba hasta dos transmisiones de la radio: alcanza con que una ande
                        val anda = e.streams.take(2).any { probar(it.url) }
                        marcar(context, e.id, anda)
                    }
                }
            }.awaitAll()
        }
    }

    /** true si la URL responde 2xx y manda bytes que parecen audio (o una lista HLS). */
    fun probar(url: String): Boolean = runCatching {
        var direccion = url
        repeat(4) {
            val c = URL(direccion).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = TIMEOUT_MS
                c.readTimeout = TIMEOUT_MS
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", Config.USER_AGENT)
                c.setRequestProperty("Icy-MetaData", "0")
                val codigo = c.responseCode
                if (codigo in 300..399) {
                    val destino = c.getHeaderField("Location") ?: return false
                    direccion = URL(URL(direccion), destino).toString()
                    return@repeat
                }
                if (codigo !in 200..299) return false
                val tipo = c.contentType.orEmpty().lowercase()
                if (tipo.startsWith("text/html")) return false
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
                    if (inicio.startsWith("#EXTM3U")) return true
                    if (inicio.trimStart().startsWith("<")) return false // una página web, no audio
                }
                return total >= MIN_BYTES
            } finally {
                c.disconnect()
            }
        }
        false
    }.getOrDefault(false)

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
