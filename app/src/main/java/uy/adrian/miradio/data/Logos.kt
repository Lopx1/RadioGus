package uy.adrian.miradio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Un archivo del caché de logos, para decidir qué borrar. */
data class ArchivoLogo(val nombre: String, val tamano: Long, val modificado: Long)

/**
 * Baja los logos de las radios: caché en memoria (20) y en disco (5 MB), imágenes achicadas
 * a 512 px, redirecciones a mano (nunca https a http), reintentos y memoria de fallos.
 */
object Logos {
    private const val TAG = "Logos"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36"

    private const val LADO_MAX = 512
    /** Por debajo de este lado (original) un logo se ve pixelado en la tele: se busca uno mejor. */
    const val LADO_MIN_BUENO = 128
    private const val MAX_HTML = 1024 * 1024
    private const val MAX_CANDIDATOS = 6
    private const val VIGENCIA_SIN_MEJOR_MS = 30L * 24 * 3600 * 1000
    private const val VERSION = "v2"
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val TOPE_DISCO = 5L * 1024 * 1024
    private const val MAX_SALTOS = 3
    private const val TIMEOUT_MS = 15_000
    private const val MEMORIA_FALLO_MS = 10 * 60 * 1000L
    private const val MAX_EN_MEMORIA = 20
    private val ESPERAS_MS = longArrayOf(2_000L, 5_000L)

    private val enMemoria = object : LinkedHashMap<String, ImageBitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_EN_MEMORIA
    }
    private val fallos = ConcurrentHashMap<String, Long>()
    private val lockDisco = Any()
    @Volatile private var viejoBorrado = false
    @Volatile private var rb: RadioBrowser? = null

    private fun carpetaDeCache(context: Context): File {
        // La carpeta "logos" tenía imágenes de 256 px: se borra una vez
        if (!viejoBorrado) {
            viejoBorrado = true
            try { File(context.cacheDir, "logos").deleteRecursively() } catch (_: Exception) {}
        }
        return File(context.cacheDir, "logos2")
    }

    /** Logo de [url] o null si no hay, no se pudo bajar o no se puede decodificar. */
    suspend fun cargar(context: Context, url: String): ImageBitmap? {
        if (url.isBlank()) return null
        synchronized(enMemoria) { enMemoria[url] }?.let { return it }
        return withContext(Dispatchers.IO) {
            val carpeta = carpetaDeCache(context)
            val archivo = File(carpeta, nombreDeArchivo(url))

            leerDeDisco(archivo)?.let {
                synchronized(enMemoria) { enMemoria[url] = it }
                return@withContext it
            }

            val falloEn = fallos[url]
            if (falloEn != null) {
                if (System.currentTimeMillis() - falloEn < MEMORIA_FALLO_MS) return@withContext null
                fallos.remove(url)
            }

            val bmp = (bajar(url) as? Bajada.Ok)?.d?.bmp
            if (bmp == null) {
                fallos[url] = System.currentTimeMillis()
                return@withContext null
            }
            guardarEnDisco(carpeta, archivo, bmp)
            val img = bmp.asImageBitmap()
            synchronized(enMemoria) { enMemoria[url] = img }
            img
        }
    }

    /**
     * Como [cargar] pero, si el logo es chico (lado original < [LADO_MIN_BUENO]) o no hay, busca uno
     * mejor en la página web de la radio (apple-touch-icon, icono grande, og:image). El resultado
     * (o "no hay mejor") queda en caché. El [ImageBitmap] devuelto tiene su tamaño real.
     */
    suspend fun cargarMejor(context: Context, avatar: String?, rbUuid: String?): ImageBitmap? {
        val url = avatar?.trim().orEmpty()
        val uuid = rbUuid?.trim().orEmpty()
        if (url.isEmpty() && uuid.isEmpty()) return null
        val clave = "$VERSION|mejor|$url|$uuid"
        synchronized(enMemoria) { enMemoria[clave] }?.let { return it }
        val carpeta = withContext(Dispatchers.IO) { carpetaDeCache(context) }
        val archivo = File(carpeta, nombreDeArchivo(clave))
        val marcador = File(carpeta, archivo.name.removeSuffix(".png") + ".nm")
        withContext(Dispatchers.IO) { leerDeDisco(archivo) }?.let {
            synchronized(enMemoria) { enMemoria[clave] = it }
            return it
        }

        val original = if (url.isNotEmpty()) cargar(context, url) else null
        if (original != null && !esChico(original.width, original.height)) return original

        return withContext(Dispatchers.IO) {
            if (marcadorVigente(marcador)) return@withContext original
            val falloEn = fallos[clave]
            if (falloEn != null) {
                if (System.currentTimeMillis() - falloEn < MEMORIA_FALLO_MS) return@withContext original
                fallos.remove(clave)
            }
            val b = buscarMejor(context.cacheDir, url, uuid)
            val mejor = b.d?.bmp
            if (mejor != null) {
                guardarEnDisco(carpeta, archivo, mejor)
                val img = mejor.asImageBitmap()
                synchronized(enMemoria) { enMemoria[clave] = img }
                return@withContext img
            }
            // Sin mejor: solo es definitivo si el logo original bajó y no hubo errores de red
            if (b.errorRed || original == null) {
                fallos[clave] = System.currentTimeMillis()
            } else {
                dejarMarcador(carpeta, marcador)
            }
            original
        }
    }

    // ---- Lógica pura (con tests) ----

    /** true si el logo es chico para la tele: lado mayor original menor a [LADO_MIN_BUENO]. */
    fun esChico(ancho: Int, alto: Int): Boolean = maxOf(ancho, alto) < LADO_MIN_BUENO

    /** Un candidato sirve si su lado mayor es >= [LADO_MIN_BUENO] y no es muy apaisado (ancho/alto entre 0,5 y 2). */
    fun logoAceptable(ancho: Int, alto: Int): Boolean {
        if (ancho <= 0 || alto <= 0) return false
        if (maxOf(ancho, alto) < LADO_MIN_BUENO) return false
        val relacion = ancho.toDouble() / alto
        return relacion in 0.5..2.0
    }

    enum class Origen { APPLE, ICONO, OG }

    data class CandidatoLogo(val url: String, val origen: Origen)

    /** Solo el origen ("https://host[:puerto]/") de [url], o null si no es http(s). */
    fun origenDe(url: String): String? {
        if (esquemaDe(url) == null) return null
        return try {
            val u = URL(url)
            val puerto = if (u.port > 0 && u.port != u.defaultPort) ":${u.port}" else ""
            "${u.protocol.lowercase()}://${u.host}$puerto/"
        } catch (_: Exception) {
            null
        }
    }

    /** Resuelve [ref] (relativa o absoluta) contra [base]; null si no queda una URL http(s) válida. */
    fun resolverUrl(base: String, ref: String): String? {
        val limpia = ref.trim()
        if (limpia.isEmpty()) return null
        return try {
            val r = URL(URL(base), limpia).toString()
            if (esquemaDe(r) != null) r else null
        } catch (_: Exception) {
            null
        }
    }

    private val reEtiqueta = Regex("<(link|meta)\\b([^>]*)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val reAtributo = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))")

    private fun atributos(texto: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (a in reAtributo.findAll(texto)) {
            val nombre = a.groupValues[1].lowercase()
            val valor = a.groupValues[2].ifEmpty { a.groupValues[3] }.ifEmpty { a.groupValues[4] }
            if (nombre !in m) m[nombre] = valor.replace("&amp;", "&").trim()
        }
        return m
    }

    /** Lado mayor declarado en sizes="48x48 192x192" (0 si no hay o es "any"). */
    private fun ladoDeclarado(sizes: String?): Int =
        sizes.orEmpty().lowercase().split(Regex("\\s+")).mapNotNull { t ->
            val p = t.split('x')
            if (p.size == 2) maxOf(p[0].toIntOrNull() ?: 0, p[1].toIntOrNull() ?: 0) else null
        }.maxOrNull() ?: 0

    /**
     * Candidatos de logo de un HTML, en orden de preferencia: apple-touch-icon (el declarado más
     * grande primero; si no hay ninguno, "<origen>/apple-touch-icon.png"), iconos con sizes >= 128 y
     * og:image. Las URLs relativas se resuelven contra [base]. Sin repetidos.
     */
    fun extraerCandidatos(html: String, base: String): List<CandidatoLogo> {
        val apple = mutableListOf<Pair<Int, String>>()
        val iconos = mutableListOf<Pair<Int, String>>()
        val og = mutableListOf<String>()
        for (e in reEtiqueta.findAll(html)) {
            val attrs = atributos(e.groupValues[2])
            if (e.groupValues[1].equals("link", ignoreCase = true)) {
                val href = attrs["href"] ?: continue
                val rel = attrs["rel"].orEmpty().lowercase().split(Regex("\\s+"))
                val url = resolverUrl(base, href) ?: continue
                val lado = ladoDeclarado(attrs["sizes"])
                when {
                    "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel -> apple += lado to url
                    "icon" in rel && lado >= LADO_MIN_BUENO -> iconos += lado to url
                }
            } else {
                val clave = (attrs["property"] ?: attrs["name"]).orEmpty().lowercase()
                if (clave == "og:image" || clave == "og:image:url" || clave == "og:image:secure_url") {
                    resolverUrl(base, attrs["content"].orEmpty())?.let { og += it }
                }
            }
        }
        val salida = LinkedHashMap<String, Origen>()
        apple.sortedByDescending { it.first }.forEach { salida.putIfAbsent(it.second, Origen.APPLE) }
        if (apple.isEmpty()) {
            origenDe(base)?.let { salida.putIfAbsent(it + "apple-touch-icon.png", Origen.APPLE) }
        }
        iconos.sortedByDescending { it.first }.forEach { salida.putIfAbsent(it.second, Origen.ICONO) }
        og.forEach { salida.putIfAbsent(it, Origen.OG) }
        return salida.map { CandidatoLogo(it.key, it.value) }
    }

    /** Solo se lee HTML (nunca imágenes, JSON ni descargas) al buscar la página de la radio. */
    fun tipoEsHtml(tipo: String): Boolean {
        val t = tipo.trim().lowercase()
        return t.startsWith("text/html") || t.startsWith("application/xhtml")
    }

    // ---- Búsqueda de un logo mejor ----

    private class Busqueda(val d: Decodificado?, val errorRed: Boolean)

    /** Página de la radio -> HTML -> candidatos -> el primero que sirve. Bloqueante: va en IO. */
    private fun buscarMejor(cacheDir: File, avatar: String, uuid: String): Busqueda {
        var errorRed = false
        var pagina: String? = null
        if (uuid.isNotEmpty()) {
            try {
                val cliente = rb ?: RadioBrowser(cacheDir).also { rb = it }
                pagina = cliente.paginaWeb(uuid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                registrar("paginaWeb", e)
                errorRed = true
            }
        }
        if (pagina == null || esquemaDe(pagina) == null) pagina = if (avatar.isNotEmpty()) origenDe(avatar) else null
        if (pagina == null || !Red.esUrlPublica(pagina)) return Busqueda(null, errorRed)

        var base = pagina
        var html = ""
        when (val r = descargarUnaVez(
            pagina, "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5", ::tipoEsHtml, MAX_HTML, truncar = true, soloPublicas = true,
        )) {
            is Descarga.Datos -> {
                html = String(r.bytes, Charsets.UTF_8)
                base = r.urlFinal
            }
            Descarga.Reintentable -> errorRed = true
            Descarga.Definitivo -> {}
        }
        val candidatos = extraerCandidatos(html, base)
            .filter { it.url != avatar && Red.esUrlPublica(it.url) }
            .take(MAX_CANDIDATOS)
        for (c in candidatos) {
            when (val r = bajarUnaVez(c.url, soloPublicas = true)) {
                is Bajada.Ok -> {
                    if (logoAceptable(r.d.ancho, r.d.alto)) return Busqueda(r.d, errorRed)
                    r.d.bmp.recycle()
                }
                Bajada.ErrorRed -> errorRed = true
                Bajada.No -> {}
            }
        }
        return Busqueda(null, errorRed)
    }


    /** Solo http y https; http a http, http a https y https a https. Nunca https a http. */
    fun redireccionPermitida(de: String, a: String): Boolean {
        val origen = esquemaDe(de) ?: return false
        val destino = esquemaDe(a) ?: return false
        if (origen == "https" && destino == "http") return false
        return true
    }

    private fun esquemaDe(url: String): String? {
        val i = url.indexOf("://")
        if (i <= 0) return null
        val esquema = url.substring(0, i).lowercase()
        return if (esquema == "http" || esquema == "https") esquema else null
    }

    /**
     * Nombres de archivo a borrar para que el total quede dentro de [tope]:
     * primero los que hace más tiempo no se usan (lastModified más chico).
     */
    fun archivosABorrar(archivos: List<ArchivoLogo>, tope: Long): List<String> {
        var total = archivos.sumOf { it.tamano }
        if (total <= tope) return emptyList()
        val borrar = mutableListOf<String>()
        for (a in archivos.sortedBy { it.modificado }) {
            if (total <= tope) break
            borrar += a.nombre
            total -= a.tamano
        }
        return borrar
    }

    // ---- Disco ----

    private fun nombreDeArchivo(url: String): String =
        MessageDigest.getInstance("SHA-256").digest("$VERSION|$url".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) } + ".png"

    private fun leerDeDisco(archivo: File): ImageBitmap? = synchronized(lockDisco) {
        try {
            if (!archivo.isFile) return null
            val bmp = BitmapFactory.decodeFile(archivo.path)
            if (bmp == null) {
                archivo.delete()
                return null
            }
            archivo.setLastModified(System.currentTimeMillis())
            bmp.asImageBitmap()
        } catch (e: Exception) {
            registrar("leerDeDisco", e)
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun marcadorVigente(f: File): Boolean = synchronized(lockDisco) {
        try {
            f.isFile && System.currentTimeMillis() - f.lastModified() < VIGENCIA_SIN_MEJOR_MS
        } catch (_: Exception) {
            false
        }
    }

    /** Archivo vacío que dice "ya se buscó y no hay logo mejor". */
    private fun dejarMarcador(carpeta: File, f: File) = synchronized(lockDisco) {
        try {
            carpeta.mkdirs()
            f.writeBytes(ByteArray(0))
            f.setLastModified(System.currentTimeMillis())
        } catch (e: Exception) {
            registrar("dejarMarcador", e)
        }
    }

    private fun guardarEnDisco(carpeta: File, archivo: File, bmp: Bitmap) = synchronized(lockDisco) {
        try {
            carpeta.mkdirs()
            val tmp = File(carpeta, archivo.name + ".tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(archivo)) {
                tmp.delete()
                return@synchronized
            }
            val lista = carpeta.listFiles { f -> f.isFile && f.name.endsWith(".png") }.orEmpty()
                .map { ArchivoLogo(it.name, it.length(), it.lastModified()) }
            archivosABorrar(lista, TOPE_DISCO).forEach { File(carpeta, it).delete() }
        } catch (e: Exception) {
            registrar("guardarEnDisco", e)
        }
    }

    // ---- Red ----

    private sealed interface Descarga {
        class Datos(val bytes: ByteArray, val urlFinal: String) : Descarga
        /** Error de red o 5xx: vale la pena reintentar. */
        data object Reintentable : Descarga
        /** 404, 403, formato inválido, demasiado grande, https a http...: no reintentar. */
        data object Definitivo : Descarga
    }

    private sealed interface Bajada {
        class Ok(val d: Decodificado) : Bajada
        /** Error de red o 5xx. */
        data object ErrorRed : Bajada
        data object No : Bajada
    }

    private suspend fun bajar(url: String): Bajada {
        var ultimo: Bajada = Bajada.No
        for (intento in 0..ESPERAS_MS.size) {
            ultimo = bajarUnaVez(url, soloPublicas = false)
            if (ultimo != Bajada.ErrorRed) return ultimo
            if (intento < ESPERAS_MS.size) delay(ESPERAS_MS[intento])
        }
        return ultimo
    }

    private fun bajarUnaVez(url: String, soloPublicas: Boolean): Bajada =
        when (val r = descargarUnaVez(url, "image/*,*/*;q=0.8", { it.startsWith("image/") }, MAX_BYTES, false, soloPublicas)) {
            is Descarga.Datos -> decodificar(r.bytes)?.let { Bajada.Ok(it) } ?: Bajada.No
            Descarga.Definitivo -> Bajada.No
            Descarga.Reintentable -> Bajada.ErrorRed
        }

    /**
     * Un GET con redirecciones a mano. [tipoOk] decide si el Content-Type sirve (un tipo vacío pasa
     * en imágenes, que se validan al decodificar, pero no en HTML).
     * Con [truncar] se queda con los primeros [maxBytes] en vez de rechazar. Con [soloPublicas] ninguna
     * URL (ni redirección) puede apuntar a una red privada.
     */
    private fun descargarUnaVez(
        urlInicial: String,
        accept: String,
        tipoOk: (String) -> Boolean,
        maxBytes: Int,
        truncar: Boolean,
        soloPublicas: Boolean,
    ): Descarga {
        var actual = urlInicial
        var saltos = 0
        while (true) {
            var c: HttpURLConnection? = null
            try {
                if (esquemaDe(actual) == null) return Descarga.Definitivo
                if (soloPublicas && !Red.esUrlPublica(actual)) return Descarga.Definitivo
                c = URL(actual).openConnection() as HttpURLConnection
                c.connectTimeout = TIMEOUT_MS
                c.readTimeout = TIMEOUT_MS
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", USER_AGENT)
                c.setRequestProperty("Accept", accept)
                val codigo = c.responseCode
                when {
                    codigo in 300..399 && codigo != 304 -> {
                        val destino = c.getHeaderField("Location")?.trim().orEmpty()
                        if (destino.isEmpty() || saltos >= MAX_SALTOS) return Descarga.Definitivo
                        val siguiente = URL(URL(actual), destino).toString()
                        if (!redireccionPermitida(actual, siguiente)) return Descarga.Definitivo
                        actual = siguiente
                        saltos++
                    }
                    codigo in 200..299 -> {
                        val tipo = c.contentType?.trim()?.lowercase().orEmpty()
                        if (tipo.isEmpty()) { if (truncar) return Descarga.Definitivo } else if (!tipoOk(tipo)) return Descarga.Definitivo
                        if (!truncar && c.contentLengthLong > maxBytes) return Descarga.Definitivo
                        val bytes = leerAcotado(c, maxBytes, truncar) ?: return Descarga.Definitivo
                        return Descarga.Datos(bytes, actual)
                    }
                    codigo in 500..599 -> return Descarga.Reintentable
                    else -> return Descarga.Definitivo
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                registrar("descargar(${anonima(actual)})", e)
                return Descarga.Reintentable
            } catch (e: Exception) {
                registrar("descargar(${anonima(actual)})", e)
                return Descarga.Definitivo
            } finally {
                c?.disconnect()
            }
        }
    }

    /** Lee hasta [maxBytes]; si se pasa devuelve null (o, con [truncar], lo leído hasta ahí). */
    private fun leerAcotado(c: HttpURLConnection, maxBytes: Int, truncar: Boolean): ByteArray? {
        val salida = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        c.inputStream.use { entrada ->
            while (true) {
                val n = entrada.read(buf)
                if (n < 0) break
                if (salida.size() + n > maxBytes) {
                    if (!truncar) return null
                    salida.write(buf, 0, maxBytes - salida.size())
                    break
                }
                salida.write(buf, 0, n)
            }
        }
        return salida.toByteArray()
    }

    // ---- Decodificación ----

    /** [ancho] y [alto] son los del original, antes de achicar. */
    private class Decodificado(val bmp: Bitmap, val ancho: Int, val alto: Int)

    private fun decodificar(bytes: ByteArray): Decodificado? = try {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
        val ancho = medidas.outWidth
        val alto = medidas.outHeight
        if (ancho <= 0 || alto <= 0) {
            null
        } else {
            var muestra = 1
            while (maxOf(ancho, alto) / (muestra * 2) >= LADO_MAX) muestra *= 2
            val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
            if (bmp == null) {
                null
            } else {
                val lado = maxOf(bmp.width, bmp.height)
                if (lado > LADO_MAX) {
                    val f = LADO_MAX.toFloat() / lado
                    val chico = Bitmap.createScaledBitmap(
                        bmp,
                        maxOf(1, (bmp.width * f).toInt()),
                        maxOf(1, (bmp.height * f).toInt()),
                        true,
                    )
                    if (chico !== bmp) bmp.recycle()
                    Decodificado(chico, ancho, alto)
                } else {
                    Decodificado(bmp, ancho, alto)
                }
            }
        }
    } catch (e: Exception) {
        registrar("decodificar", e)
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    // ---- Registro ----

    /** Solo el host: la URL completa puede llevar claves o datos en la consulta. */
    private fun anonima(url: String): String =
        try { URL(url).host } catch (_: Exception) { "?" }

    private fun registrar(donde: String, e: Exception) {
        // En los tests de la PC android.util.Log no existe de verdad: se cae a println
        try {
            Log.w(TAG, "$donde: ${e.javaClass.simpleName}")
        } catch (_: RuntimeException) {
            println("[$TAG] $donde: ${e.javaClass.simpleName}")
        }
    }
}
