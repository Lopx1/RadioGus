package uy.adrian.miradio.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import uy.adrian.miradio.ui.DisenoStore
import uy.adrian.miradio.ui.PresetsEq
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pasar la radio armada (diseño, favoritas, canales de YouTube, radios propias, presets del
 * ecualizador y opciones) a otro teléfono
 * en un archivo `.radiogus` que se manda por WhatsApp. Solo viaja lo de la lista blanca de abajo:
 * nada de historial, salud, actualizaciones, datos del aparato ni cachés.
 */
object Compartir {
    const val APP = "MiRadio"
    const val FORMATO = 1
    const val EXTENSION = "radiogus"
    /** Extra con el texto del archivo que le pasa AbrirArchivoActivity a MainActivity. */
    const val EXTRA_TEXTO = "uy.adrian.miradio.archivo_radio"
    /** Dentro de "datos": los presets propios del ecualizador, como lista [{nombre, niveles}]. */
    const val CLAVE_PRESETS = PresetsEq.CLAVE_PRESETS_PROPIOS
    private const val MAX_BYTES = 1_000_000

    /** Claves de texto que viajan (mismo nombre y formato que en el teléfono). */
    val TEXTOS = listOf(
        // Diseño (ver DisenoStore)
        "d_dial", "d_colores", Prefs.TIPO_PERILLA,
        "d_cajas_h2", "d_cajas_v3", "d_knob_h", "d_knob_v", "d_letras_h", "d_letras_v",
        // Favoritas = memorias, en orden (JSON)
        Prefs.FAVORITOS,
        // Canales de YouTube guardados y radios propias por enlace (JSON, como favoritas)
        Prefs.CANALES, Prefs.PROPIAS,
        // Ajustes y ecualizador
        Prefs.CALIDAD, Prefs.EQ_NIVELES, "eq_preset_nombre",
        Prefs.PAIS_CODIGO, Prefs.PAIS_NOMBRE,
    )

    /** Opciones sí/no de Ajustes y del ecualizador. "Arrancar sola" no viaja: pide permisos del aparato. */
    val SI_NO = listOf(
        Prefs.SINTONIA_SONIDO, Prefs.SINTONIA_VIBRAR, Prefs.VOLUMEN_PAREJO, Prefs.NO_QUEDAR_MUDA,
        Prefs.MODO_VOZ, Prefs.PANTALLA_PRENDIDA, Prefs.MODO_NOCHE, Prefs.REVISAR_RADIOS, Prefs.EQ_ACTIVO,
    )

    val ENTEROS = listOf(Prefs.BASS, Prefs.CONSUMO_AVISO_MB)

    /** Listas de emisoras en JSON: se revisa que sean una lista válida. */
    private val LISTAS = setOf(Prefs.FAVORITOS, Prefs.CANALES, Prefs.PROPIAS)

    /**
     * Claves que, si el archivo no las trae (archivos de antes de que existieran), se dejan como
     * están en vez de borrarlas.
     */
    private val SI_FALTAN_QUEDAN = setOf(Prefs.CANALES, Prefs.PROPIAS)

    /** Lo que se leyó de un archivo válido. */
    data class Paquete(
        val valores: Map<String, Any>,
        /** null si el archivo no traía presets (se dejan los de ahora). */
        val presets: List<Pair<String, List<Int>>>?,
        val creado: String,
    )

    // ------------------------------------------------ Puro (se prueba en la JVM)

    /** Arma el texto del archivo. Solo entran las claves de la lista blanca con el tipo correcto. */
    fun armar(valores: Map<String, Any?>, presets: List<Pair<String, List<Int>>>, creado: String): String {
        val datos = JSONObject()
        filtrar(valores).forEach { (k, v) -> datos.put(k, v) }
        datos.put(CLAVE_PRESETS, JSONArray().apply {
            presets.forEach { (nombre, niveles) ->
                put(JSONObject().put("nombre", nombre).put("niveles", JSONArray(niveles)))
            }
        })
        return JSONObject()
            .put("app", APP)
            .put("formato", FORMATO)
            .put("creado", creado)
            .put("datos", datos)
            .toString(2)
    }

    /** Lee el texto de un archivo. null si no es de Mi Radio o está roto. Lo desconocido se ignora. */
    fun leer(texto: String): Paquete? = runCatching {
        val o = JSONObject(texto)
        if (o.optString("app") != APP) return null
        val datos = o.optJSONObject("datos") ?: return null
        val crudos = mutableMapOf<String, Any?>()
        datos.keys().forEach { k -> if (k != CLAVE_PRESETS) crudos[k] = datos.opt(k) }
        val presets = datos.optJSONArray(CLAVE_PRESETS)?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val p = arr.optJSONObject(i) ?: return@mapNotNull null
                val nombre = p.optString("nombre").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val nv = p.optJSONArray("niveles") ?: return@mapNotNull null
                nombre to (0 until nv.length()).map { nv.getInt(it) }
            }
        }
        Paquete(filtrar(crudos), presets, o.optString("creado"))
    }.getOrNull()

    /** Se queda con las claves conocidas y del tipo correcto (los números de JSON se pasan a Int). */
    fun filtrar(valores: Map<String, Any?>): Map<String, Any> {
        val r = linkedMapOf<String, Any>()
        TEXTOS.forEach { k ->
            val v = valores[k]
            if (v is String && (k !in LISTAS || runCatching { JSONArray(v) }.isSuccess)) r[k] = v
        }
        SI_NO.forEach { k -> (valores[k] as? Boolean)?.let { r[k] = it } }
        ENTEROS.forEach { k ->
            val v = valores[k]
            if (v is Number && v.toDouble() == v.toInt().toDouble()) r[k] = v.toInt()
        }
        return r
    }

    // ------------------------------------------------ En el teléfono

    /** El archivo recibido que espera respuesta en el cartel "¿Usar…?" (lo muestra MainActivity). */
    val pendiente = mutableStateOf<Paquete?>(null)
    /** Sube cada vez que se usa un archivo: Ajustes lo usa para volver a leer sus opciones. */
    val version = mutableIntStateOf(0)

    /** Escribe el archivo en cacheDir/compartir y devuelve el pedido para el selector de Android. */
    fun intentMandar(context: Context): Intent {
        val p = Prefs.of(context)
        val ahora = Date()
        val creado = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(ahora)
        val texto = armar(p.all, PresetsEq.leer(p), creado)
        val dir = File(context.cacheDir, "compartir").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val archivo = File(dir, "MiRadio-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(ahora)}.$EXTENSION")
        archivo.writeText(texto)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.archivos", archivo)
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(archivo.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(enviar, "Enviar configuración")
    }

    /** Lee el texto de un archivo elegido o recibido (null si no se pudo o es demasiado grande). */
    fun leerTexto(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { s ->
            val bytes = s.readNBytesCompat(MAX_BYTES + 1)
            if (bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
        val buf = java.io.ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        while (buf.size() < n) {
            val leidos = read(tmp, 0, minOf(tmp.size, n - buf.size()))
            if (leidos < 0) break
            buf.write(tmp, 0, leidos)
        }
        return buf.toByteArray()
    }

    /**
     * Usa el archivo: reemplaza las claves de la lista blanca (las que el archivo no trae vuelven a
     * como venían) y recarga lo que está en pantalla.
     */
    fun aplicar(context: Context, paquete: Paquete) {
        val p = Prefs.of(context)
        val ed = p.edit()
        (TEXTOS + SI_NO + ENTEROS).forEach { k ->
            when (val v = paquete.valores[k]) {
                is String -> ed.putString(k, v)
                is Boolean -> ed.putBoolean(k, v)
                is Int -> ed.putInt(k, v)
                else -> if (k !in SI_FALTAN_QUEDAN) ed.remove(k)
            }
        }
        ed.commit()
        paquete.presets?.let { PresetsEq.guardar(p, it) }

        // Recargar lo que se ve
        DisenoStore.cargar(p)
        Repositorio.favoritos.value = Prefs.leerFavoritos(p)
        Repositorio.canales.value = Prefs.leerLista(p, Prefs.CANALES)
        Repositorio.propias.value = Prefs.leerLista(p, Prefs.PROPIAS)
        Repositorio.cambiarCalidad(
            runCatching { Calidad.valueOf(p.getString(Prefs.CALIDAD, "AUTO")!!) }.getOrDefault(Calidad.AUTO),
        )
        val codigo = p.getString(Prefs.PAIS_CODIGO, null)
        val nombre = p.getString(Prefs.PAIS_NOMBRE, null)
        if (codigo != null && nombre != null && codigo != Repositorio.pais.value.codigo) {
            Repositorio.cambiarPais(Pais(codigo, nombre, 0))
        }
        Consumo.refrescar(context)
        version.intValue++
    }
}
