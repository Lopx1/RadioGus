package uy.adrian.miradio.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import uy.adrian.miradio.Config
import java.io.File
import kotlin.math.abs

data class EntradaCatalogo(
    val nombre: String,
    val banda: Banda,
    val frecuencia: Double?,
    val ciudad: String,
    val buscar: List<String>,
    val streams: List<Stream>,
)

/** Nuestra lista propia de radios uruguayas (ver Config.CATALOGO_URL). */
object Catalogo {
    fun cargar(context: Context, forzar: Boolean): List<EntradaCatalogo> {
        val texto = remoto(context, forzar)
            ?: context.assets.open("catalogo_uruguay.json").bufferedReader().use { it.readText() }
        return parsear(texto)
    }

    private fun remoto(context: Context, forzar: Boolean): String? {
        if (Config.CATALOGO_URL.isBlank()) return null
        val f = File(context.cacheDir, "catalogo_remoto.json")
        val vigente = f.exists() &&
            System.currentTimeMillis() - f.lastModified() < Config.CACHE_HORAS * 3_600_000L
        if (vigente && !forzar) return f.readText()
        return try {
            Http.get(Config.CATALOGO_URL).also { JSONObject(it); f.writeText(it) }
        } catch (e: Exception) {
            if (f.exists()) f.readText() else null
        }
    }

    private fun parsear(texto: String): List<EntradaCatalogo> {
        val arr = JSONObject(texto).getJSONArray("emisoras")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val buscar = o.optJSONArray("buscar") ?: JSONArray()
            val streams = o.optJSONArray("streams") ?: JSONArray()
            EntradaCatalogo(
                nombre = o.getString("nombre"),
                banda = runCatching { Banda.valueOf(o.getString("banda")) }.getOrDefault(Banda.WEB),
                frecuencia = if (o.has("frecuencia")) o.getDouble("frecuencia") else null,
                ciudad = o.optString("ciudad", ""),
                buscar = (0 until buscar.length()).map { buscar.getString(it) },
                streams = (0 until streams.length()).map { j ->
                    val s = streams.get(j)
                    if (s is JSONObject) Stream.fromJson(s) else Stream(s.toString(), 0, "", false)
                },
            )
        }
    }
}

/** Junta el catálogo propio con lo que hay en Radio Browser. */
object Combinar {

    fun uruguay(catalogo: List<EntradaCatalogo>, rb: List<RbStation>): List<Emisora> {
        val usados = HashSet<String>()
        val rbNorm = rb.map { it to Texto.normalizar(it.nombre) }
        val salida = ArrayList<Emisora>()

        for (e in catalogo) {
            val coincidencias = rbNorm.filter { (st, nombre) ->
                st.uuid !in usados &&
                    e.buscar.any { Texto.contieneFrase(nombre, it) } &&
                    frecuenciaCompatible(e, st.nombre)
            }.map { it.first }
            coincidencias.forEach { usados += it.uuid }

            val streams = (e.streams + coincidencias.map { it.aStream() }).distinctBy { it.url }
            salida += Emisora(
                id = "uy-${e.banda}-${e.frecuencia ?: 0}-${Texto.normalizar(e.nombre)}",
                nombre = e.nombre,
                banda = e.banda,
                frecuencia = e.frecuencia,
                ciudad = e.ciudad,
                pais = "UY",
                streams = streams,
                rbUuid = coincidencias.firstOrNull()?.uuid,
                tags = coincidencias.flatMap { it.listaTags() }.distinct(),
            )
        }
        salida += sueltas(rb.filter { it.uuid !in usados }, "UY")
        return salida
    }

    fun otroPais(rb: List<RbStation>, codigo: String): List<Emisora> = sueltas(rb, codigo)

    /** Agrupa las que tienen el mismo nombre (suele haber una entrada por calidad). */
    private fun sueltas(rb: List<RbStation>, pais: String): List<Emisora> =
        rb.groupBy { Texto.normalizar(it.nombre) }.values.map { grupo ->
            val primera = grupo.first()
            val f = Texto.frecuenciaDelNombre(primera.nombre)
            Emisora(
                id = "rb-${primera.uuid}",
                nombre = primera.nombre,
                banda = f?.first ?: Banda.WEB,
                frecuencia = f?.second,
                ciudad = primera.estado,
                pais = pais,
                streams = grupo.map { it.aStream() }.distinctBy { it.url },
                rbUuid = primera.uuid,
                tags = grupo.flatMap { it.listaTags() }.distinct(),
            )
        }

    /** Si el nombre online trae otra frecuencia (ej. la misma marca en otra ciudad), no es esta. */
    private fun frecuenciaCompatible(e: EntradaCatalogo, nombreOnline: String): Boolean {
        val f = Texto.frecuenciaDelNombre(nombreOnline) ?: return true
        val mia = e.frecuencia ?: return true
        if (f.first != e.banda) return false
        return abs(f.second - mia) < 0.05
    }
}
