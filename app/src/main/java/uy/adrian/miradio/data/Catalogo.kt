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
        // Una entrada rota se salta sola: no se pierde todo el catálogo
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                val buscar = o.optJSONArray("buscar") ?: JSONArray()
                val streams = o.optJSONArray("streams") ?: JSONArray()
                val frecuencia = if (o.isNull("frecuencia")) null
                else o.optDouble("frecuencia").takeUnless { it.isNaN() }
                EntradaCatalogo(
                    nombre = o.getString("nombre"),
                    banda = runCatching { Banda.valueOf(o.getString("banda")) }.getOrDefault(Banda.WEB),
                    frecuencia = frecuencia,
                    ciudad = o.optString("ciudad", ""),
                    buscar = (0 until buscar.length()).mapNotNull { buscar.optString(it).ifBlank { null } },
                    streams = (0 until streams.length()).mapNotNull { j ->
                        runCatching {
                            val s = streams.get(j)
                            if (s is JSONObject) Stream.fromJson(s) else Stream(s.toString(), 0, "", false)
                        }.getOrNull()
                    },
                )
            }.getOrNull()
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
                    frecuenciaCompatible(e, st)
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
                avatar = coincidencias.firstNotNullOfOrNull { it.logo },
            )
        }
        salida += sueltas(rb.filter { it.uuid !in usados }, "UY")
        return salida
    }

    fun otroPais(rb: List<RbStation>, codigo: String): List<Emisora> = sueltas(rb, codigo)

    /**
     * Id fijo de un grupo de Radio Browser: el uuid menor en orden alfabético. Antes era el de la
     * más escuchada, que cambia con los clics y dejaba huérfanas a las favoritas.
     */
    private fun idDeGrupo(grupo: List<RbStation>): String = "rb-${grupo.minOf { it.uuid }}"

    /**
     * Para pasar ids guardados al formato fijo: "rb-<cualquier uuid del grupo>" → id del grupo
     * (solo los que cambian). Lo usa Repositorio con favoritas, historial y la última.
     */
    fun idsViejos(rb: List<RbStation>): Map<String, String> {
        val salida = HashMap<String, String>()
        rb.groupBy { Texto.normalizar(it.nombre) }.values.forEach { grupo ->
            val id = idDeGrupo(grupo)
            grupo.forEach { st -> "rb-${st.uuid}".let { viejo -> if (viejo != id) salida[viejo] = id } }
        }
        return salida
    }

    /** Agrupa las que tienen el mismo nombre (suele haber una entrada por calidad). */
    private fun sueltas(rb: List<RbStation>, pais: String): List<Emisora> =
        rb.groupBy { Texto.normalizar(it.nombre) }.values.map { grupo ->
            val primera = grupo.first()
            val f = Texto.frecuenciaDelNombre(primera.nombre)
            Emisora(
                id = idDeGrupo(grupo),
                nombre = primera.nombre,
                banda = f?.first ?: Banda.WEB,
                frecuencia = f?.second,
                ciudad = primera.estado,
                pais = pais,
                streams = grupo.map { it.aStream() }.distinctBy { it.url },
                rbUuid = primera.uuid,
                tags = grupo.flatMap { it.listaTags() }.distinct(),
                avatar = grupo.firstNotNullOfOrNull { it.logo },
            )
        }

    /**
     * Si el nombre online trae otra frecuencia (ej. la misma marca en otra ciudad), no es esta.
     * Si no trae frecuencia, tiene que coincidir el lugar (cuando los dos lo traen).
     */
    private fun frecuenciaCompatible(e: EntradaCatalogo, st: RbStation): Boolean {
        val f = Texto.frecuenciaDelNombre(st.nombre) ?: return lugarCompatible(e.ciudad, st.estado)
        val mia = e.frecuencia ?: return true
        if (f.first != e.banda) return false
        return abs(f.second - mia) < 0.05
    }

    /** Ciudades del catálogo que no se llaman como su departamento (Radio Browser trae el departamento). */
    private val DEPARTAMENTO = mapOf(
        "las piedras" to "canelones", "la paz" to "canelones", "atlantida" to "canelones",
        "san jose de carrasco" to "canelones", "el pinar" to "canelones", "ciudad de la costa" to "canelones",
        "pando" to "canelones", "piriapolis" to "maldonado", "punta del este" to "maldonado",
        "melo" to "cerro largo", "minas" to "lavalleja", "colonia del sacramento" to "colonia",
        "mercedes" to "soriano", "fray bentos" to "rio negro", "trinidad" to "flores",
        "durazno" to "durazno", "artigas" to "artigas", "chuy" to "rocha",
    )

    /**
     * La ciudad del catálogo y el "state" de Radio Browser hablan del mismo lugar. Si falta
     * alguno de los dos, no se puede saber y se acepta (como antes).
     */
    internal fun lugarCompatible(ciudad: String, estadoRb: String): Boolean {
        val c = Texto.normalizar(ciudad)
        val s = Texto.normalizar(estadoRb)
        if (c.isEmpty() || s.isEmpty()) return true
        val depto = DEPARTAMENTO[c] ?: c
        return Texto.contieneFrase(s, c) || Texto.contieneFrase(s, depto)
    }
}
