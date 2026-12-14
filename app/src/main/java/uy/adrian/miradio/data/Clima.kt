package uy.adrian.miradio.data

import android.content.Context
import android.location.Location
import android.location.LocationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uy.adrian.miradio.audio.Velocidad
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Qué dibujo le toca a un código del clima. */
enum class TipoClima { DESPEJADO, SOL_NUBE, NUBE, NIEBLA, LLUVIA, NIEVE, TORMENTA }

/** Código WMO de Open-Meteo a dibujo: 0 despejado; 1-2 sol con nube; 3 nube; niebla; lluvia; nieve; tormenta. */
fun tipoDeCodigo(codigo: Int): TipoClima = when (codigo) {
    0 -> TipoClima.DESPEJADO
    1, 2 -> TipoClima.SOL_NUBE
    3 -> TipoClima.NUBE
    45, 48 -> TipoClima.NIEBLA
    in 51..67, in 80..82 -> TipoClima.LLUVIA
    in 71..77, 85, 86 -> TipoClima.NIEVE
    in 95..99 -> TipoClima.TORMENTA
    else -> TipoClima.NUBE
}

/** El clima de ahora y de los dos días (temperaturas en grados, redondeadas). */
data class DatosClima(
    val ahoraTemp: Int,
    val ahoraCodigo: Int,
    val esDeDia: Boolean,
    val hoyMax: Int,
    val hoyMin: Int,
    val hoyCodigo: Int,
    val mananaMax: Int,
    val mananaMin: Int,
    val mananaCodigo: Int,
    /** Cuándo se bajó (System.currentTimeMillis). */
    val cuando: Long,
    /** De dónde es (ya redondeado a 2 decimales): si cambia el lugar, esto ya no sirve. */
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

/** Una ciudad que devolvió la búsqueda. */
data class Ciudad(val nombre: String, val region: String, val pais: String, val lat: Double, val lon: Double) {
    /** "Montevideo, Uruguay" o "Salto, Salto, Uruguay" si la región no es igual al nombre. */
    fun etiqueta(): String = listOf(nombre, region.takeIf { it != nombre }, pais)
        .filterNotNull().filter { it.isNotBlank() }.joinToString(", ")
}

/**
 * El tiempo para la pantalla grande, de Open-Meteo (gratis, sin clave, sin cuenta).
 * Lugar: la ubicación del teléfono si ya hay permiso (nunca lo pide acá); si no, la ciudad elegida
 * en Ajustes; si no, Montevideo. Si falla la red se queda con lo último que bajó; nunca rompe.
 */
object Clima {
    private const val VIGENCIA_MS = 30 * 60_000L
    private const val TIMEOUT_MS = 8_000
    private const val MONTEVIDEO_LAT = -34.90
    private const val MONTEVIDEO_LON = -56.19

    private val _estado = MutableStateFlow<DatosClima?>(null)
    val estado: StateFlow<DatosClima?> = _estado

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var trabajando = false
    private var cacheLeido = false

    /** Baja el clima si lo que hay tiene más de 30 minutos (o es de otro lugar). Vuelve enseguida. */
    fun refrescar(ctx: Context) {
        val app = ctx.applicationContext
        if (trabajando) return
        trabajando = true
        alcance.launch {
            try {
                val prefs = Prefs.of(app)
                if (!cacheLeido) {
                    cacheLeido = true
                    if (_estado.value == null) {
                        _estado.value = runCatching { leerCache(prefs.getString(Prefs.CLIMA_CACHE, null)) }.getOrNull()
                    }
                }
                val (lat, lon) = ubicacion(app)
                val actual = _estado.value
                val mismoLugar = actual != null && abs(actual.lat - lat) < 0.005 && abs(actual.lon - lon) < 0.005
                if (actual != null && !mismoLugar) _estado.value = null
                if (mismoLugar && System.currentTimeMillis() - actual!!.cuando in 0 until VIGENCIA_MS) return@launch
                val texto = descargar(urlClima(lat, lon)) ?: return@launch
                val datos = parsearClima(texto, System.currentTimeMillis(), lat, lon) ?: return@launch
                _estado.value = datos
                prefs.edit().putString(Prefs.CLIMA_CACHE, aJson(datos).toString()).apply()
            } catch (_: Throwable) {
                // Sin red o respuesta rara: queda lo último
            } finally {
                trabajando = false
            }
        }
    }

    /** Ciudades que se llaman así (hasta 5), para elegir en Ajustes. Vacía si falla. */
    suspend fun buscarCiudades(nombre: String): List<Ciudad> = withContext(Dispatchers.IO) {
        val q = nombre.trim()
        if (q.length < 2) return@withContext emptyList()
        runCatching {
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
                URLEncoder.encode(q, "UTF-8") + "&count=5&language=es&format=json"
            parsearCiudades(descargar(url) ?: return@runCatching emptyList())
        }.getOrDefault(emptyList())
    }

    // ---------- Lugar ----------

    /** (latitud, longitud) redondeadas a 2 decimales, en el orden de la descripción del objeto. */
    private fun ubicacion(ctx: Context): Pair<Double, Double> {
        if (Velocidad.tienePermiso(ctx)) {
            ultimaUbicacion(ctx)?.let { return redondear(it.latitude) to redondear(it.longitude) }
        }
        val prefs = Prefs.of(ctx)
        if (!prefs.getString(Prefs.CLIMA_CIUDAD, null).isNullOrBlank() &&
            prefs.contains(Prefs.CLIMA_LAT) && prefs.contains(Prefs.CLIMA_LON)
        ) {
            return redondear(prefs.getFloat(Prefs.CLIMA_LAT, 0f).toDouble()) to
                redondear(prefs.getFloat(Prefs.CLIMA_LON, 0f).toDouble())
        }
        return MONTEVIDEO_LAT to MONTEVIDEO_LON
    }

    private fun ultimaUbicacion(ctx: Context): Location? {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    internal fun redondear(v: Double): Double = (v * 100).roundToInt() / 100.0

    // ---------- Red ----------

    internal fun urlClima(lat: Double, lon: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${formato(lat)}&longitude=${formato(lon)}" +
            "&current=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2"

    private fun formato(v: Double) = String.format(Locale.US, "%.2f", v)

    private fun descargar(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.requestMethod = "GET"
            if (c.responseCode !in 200..299) null
            else c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // ---------- Lectura de las respuestas (puras, con test) ----------

    internal fun parsearClima(texto: String, cuando: Long, lat: Double, lon: Double): DatosClima? = runCatching {
        val raiz = JSONObject(texto)
        val ahora = raiz.getJSONObject("current")
        val dia = raiz.getJSONObject("daily")
        val max = dia.getJSONArray("temperature_2m_max")
        val min = dia.getJSONArray("temperature_2m_min")
        val cod = dia.getJSONArray("weather_code")
        if (max.length() < 2 || min.length() < 2 || cod.length() < 2) return@runCatching null
        DatosClima(
            ahoraTemp = ahora.getDouble("temperature_2m").roundToInt(),
            ahoraCodigo = ahora.getInt("weather_code"),
            esDeDia = ahora.optInt("is_day", 1) != 0,
            hoyMax = max.getDouble(0).roundToInt(), hoyMin = min.getDouble(0).roundToInt(), hoyCodigo = cod.getInt(0),
            mananaMax = max.getDouble(1).roundToInt(), mananaMin = min.getDouble(1).roundToInt(), mananaCodigo = cod.getInt(1),
            cuando = cuando, lat = lat, lon = lon,
        )
    }.getOrNull()

    internal fun parsearCiudades(texto: String): List<Ciudad> = runCatching {
        val arr = JSONObject(texto).optJSONArray("results") ?: return@runCatching emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val nombre = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!o.has("latitude") || !o.has("longitude")) return@mapNotNull null
            Ciudad(nombre, o.optString("admin1"), o.optString("country"), o.getDouble("latitude"), o.getDouble("longitude"))
        }.take(5)
    }.getOrDefault(emptyList())

    private fun aJson(d: DatosClima) = JSONObject()
        .put("t", d.ahoraTemp).put("c", d.ahoraCodigo).put("d", d.esDeDia)
        .put("hM", d.hoyMax).put("hm", d.hoyMin).put("hc", d.hoyCodigo)
        .put("mM", d.mananaMax).put("mm", d.mananaMin).put("mc", d.mananaCodigo)
        .put("w", d.cuando).put("lat", d.lat).put("lon", d.lon)

    private fun leerCache(texto: String?): DatosClima? {
        if (texto.isNullOrBlank()) return null
        val o = JSONObject(texto)
        return DatosClima(
            o.getInt("t"), o.getInt("c"), o.getBoolean("d"),
            o.getInt("hM"), o.getInt("hm"), o.getInt("hc"),
            o.getInt("mM"), o.getInt("mm"), o.getInt("mc"),
            o.getLong("w"), o.getDouble("lat"), o.getDouble("lon"),
        )
    }

    /** Guarda la ciudad elegida en Ajustes; con null vuelve a "Automática". */
    fun elegirCiudad(ctx: Context, ciudad: Ciudad?) {
        val e = Prefs.of(ctx).edit()
        if (ciudad == null) e.remove(Prefs.CLIMA_CIUDAD).remove(Prefs.CLIMA_LAT).remove(Prefs.CLIMA_LON)
        else e.putString(Prefs.CLIMA_CIUDAD, ciudad.etiqueta())
            .putFloat(Prefs.CLIMA_LAT, ciudad.lat.toFloat()).putFloat(Prefs.CLIMA_LON, ciudad.lon.toFloat())
        e.apply()
    }
}
