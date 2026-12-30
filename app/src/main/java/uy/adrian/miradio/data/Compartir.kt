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
    /** Viaja de una pantalla a la otra en un Intent, que tiene tope: uno normal pesa menos de 50 KB. */
    private const val MAX_BYTES = 200_000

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
        Prefs.CALIDAD, Prefs.EQ_NIVELES, Prefs.EQ_PRESET_NOMBRE,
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
     * Claves que, si el archivo no las trae (archivos de antes de que existieran, o con la lista
     * rota), se dejan como están en vez de borrarlas: son cosas que el usuario armó a mano.
     * (El historial y los presets no se tocan nunca si no vienen: el historial no viaja y los
     * presets se reemplazan solo si el archivo los trae.)
     */
    private val SI_FALTAN_QUEDAN = setOf(Prefs.FAVORITOS, Prefs.CANALES, Prefs.PROPIAS)

    /** Para mostrar tal cual si el archivo es de una versión más nueva de la app. */
    const val TEXTO_MAS_NUEVO = "El archivo es de una versión más nueva de Radio Gus. Actualizá la app para usarlo."
    /** Para mostrar tal cual si el archivo no sirve. */
    const val TEXTO_INVALIDO = "El archivo no es una configuración de Radio Gus."

    /** Lo que se leyó de un archivo válido. */
    data class Paquete(
        val valores: Map<String, Any>,
        /** null si el archivo no traía presets (se dejan los de ahora). */
        val presets: List<Pair<String, List<Int>>>?,
        val creado: String,
    )

    /** Resultado de leer un archivo, para poder decir por qué no sirve. */
    sealed interface Lectura {
        data class Valida(val paquete: Paquete) : Lectura
        /** Archivo de una versión más nueva (campo "formato" mayor que [FORMATO]). */
        data object MasNueva : Lectura
        /** No es de la app o está roto. */
        data object Invalida : Lectura
    }

    // ------------------------------------------------ Puro (se prueba en la JVM)

    /** Arma el texto del archivo. Solo entran las claves de la lista blanca con el tipo correcto. */
    fun armar(valores: Map<String, Any?>, presets: List<Pair<String, List<Int>>>, creado: String): String {
        val datos = JSONObject()
        filtrar(valores).forEach { (k, v) -> datos.put(k, v) }
        // Las listas van siempre (aunque vacías): así "no tengo favoritas" no se confunde con un
        // archivo viejo que no las traía
        LISTAS.forEach { k -> if (!datos.has(k)) datos.put(k, "[]") }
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

    /** Lee el texto de un archivo. null si no es de la app, está roto o es de una versión más nueva. */
    fun leer(texto: String): Paquete? = (revisar(texto) as? Lectura.Valida)?.paquete

    /** null si el archivo sirve; si no, el texto para mostrarle al usuario. */
    fun mensajeError(texto: String?): String? = when (if (texto == null) Lectura.Invalida else revisar(texto)) {
        is Lectura.Valida -> null
        Lectura.MasNueva -> TEXTO_MAS_NUEVO
        Lectura.Invalida -> TEXTO_INVALIDO
    }

    /** Como [leer], pero dice por qué no sirve. Lo desconocido se ignora. */
    fun revisar(texto: String): Lectura = runCatching {
        val o = JSONObject(texto)
        if (o.optString("app") != APP) return Lectura.Invalida
        // Sin "formato" (o no numérico) se toma como el 1
        if (o.optInt("formato", 1) > FORMATO) return Lectura.MasNueva
        val datos = o.optJSONObject("datos") ?: return Lectura.Invalida
        val crudos = mutableMapOf<String, Any?>()
        datos.keys().forEach { k -> if (k != CLAVE_PRESETS) crudos[k] = datos.opt(k) }
        val presets = datos.optJSONArray(CLAVE_PRESETS)?.let { leerPresets(it) }
        Lectura.Valida(Paquete(filtrar(crudos), presets, o.optString("creado")))
    }.getOrDefault(Lectura.Invalida)

    /** Presets [{nombre, niveles}]: uno con nombre vacío o niveles que no son enteros se descarta solo. */
    private fun leerPresets(arr: JSONArray): List<Pair<String, List<Int>>> =
        (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val p = arr.optJSONObject(i) ?: return@mapNotNull null
                val nombre = p.optString("nombre").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val nv = p.optJSONArray("niveles") ?: return@mapNotNull null
                val niveles = (0 until nv.length()).map { j ->
                    val n = nv.get(j) as? Number ?: return@mapNotNull null
                    val d = n.toDouble()
                    if (d != Math.rint(d) || d !in -100_000.0..100_000.0) return@mapNotNull null
                    d.toInt()
                }
                nombre to niveles
            }.getOrNull()
        }

    /** Se queda con las claves conocidas y del tipo correcto (los números de JSON se pasan a Int). */
    fun filtrar(valores: Map<String, Any?>): Map<String, Any> {
        val r = linkedMapOf<String, Any>()
        TEXTOS.forEach { k ->
            val v = valores[k]
            if (v !is String) return@forEach
            if (k in LISTAS) {
                filtrarLista(v)?.let { r[k] = it }
            } else {
                r[k] = v
            }
        }
        SI_NO.forEach { k -> (valores[k] as? Boolean)?.let { r[k] = it } }
        ENTEROS.forEach { k ->
            val v = valores[k]
            if (v is Number && v.toDouble() == v.toInt().toDouble()) r[k] = v.toInt()
        }
        return r
    }

    /** Id de canal de YouTube en "yt://<canalId>". */
    private val reCanalYt = Regex("""^yt://[A-Za-z0-9_-]{1,64}$""")

    /** Transmisión aceptable: http/https a un host público, o un canal "yt://<canalId>". */
    fun esUrlDeStream(url: String?): Boolean =
        url != null && (reCanalYt.matches(url.trim()) || Red.esUrlPublica(url))

    /**
     * Revisa una lista de emisoras (JSON) que vino de afuera. Se quedan solo los elementos que son
     * objetos con id y nombre y cuyas transmisiones son http/https a un host público o "yt://":
     * las que apuntan al teléfono o a la red de la casa se sacan, y si a una emisora no le queda
     * ninguna, se descarta entera. Un avatar que no sea público se borra. null si no es una lista.
     */
    fun filtrarLista(texto: String): String? {
        val arr = runCatching { JSONArray(texto) }.getOrNull() ?: return null
        val salida = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.opt("id") as? String
            val nombre = o.opt("nombre") as? String
            if (id.isNullOrBlank() || nombre.isNullOrBlank()) continue
            val limpio = runCatching { JSONObject(o.toString()) }.getOrNull() ?: continue
            val streams = o.optJSONArray("streams")
            if (streams != null && streams.length() > 0) {
                val buenos = JSONArray()
                for (j in 0 until streams.length()) {
                    val s = streams.optJSONObject(j) ?: continue
                    if (esUrlDeStream(s.opt("url") as? String)) buenos.put(s)
                }
                if (buenos.length() == 0) continue
                limpio.put("streams", buenos)
            } else if (o.has("streams") && streams == null) {
                continue // "streams" que no es una lista: roto
            }
            val avatar = o.opt("avatar")
            if (avatar != null && avatar != JSONObject.NULL && !(avatar is String && Red.esUrlPublica(avatar))) {
                limpio.put("avatar", JSONObject.NULL)
            }
            // Que la app la pueda leer de verdad
            if (runCatching { Emisora.fromJson(limpio) }.isFailure) continue
            salida.put(limpio)
        }
        return salida.toString()
    }

    /**
     * Lo que [aplicar] le hace a las preferencias: clave → valor nuevo, o null para borrarla. Las
     * claves que no aparecen no se tocan. Puro, para probarlo en la JVM.
     */
    fun cambios(paquete: Paquete): Map<String, Any?> {
        val r = linkedMapOf<String, Any?>()
        (TEXTOS + SI_NO + ENTEROS).forEach { k ->
            val v = paquete.valores[k]
            if (v is String || v is Boolean || v is Int) {
                r[k] = v
            } else if (k !in SI_FALTAN_QUEDAN) {
                r[k] = null
            }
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
        cambios(paquete).forEach { (k, v) ->
            when (v) {
                is String -> ed.putString(k, v)
                is Boolean -> ed.putBoolean(k, v)
                is Int -> ed.putInt(k, v)
                else -> ed.remove(k)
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
        if (codigo?.length == 2 && nombre != null && codigo != Repositorio.pais.value.codigo) {
            Repositorio.cambiarPais(Pais(codigo, nombre, 0))
        }
        Consumo.refrescar(context)
        version.intValue++
    }
}
