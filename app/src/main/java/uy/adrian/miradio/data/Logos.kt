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
 * a 256 px, redirecciones a mano (nunca https a http), reintentos y memoria de fallos.
 */
object Logos {
    private const val TAG = "Logos"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36"

    private const val LADO_MAX = 256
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

    /** Logo de [url] o null si no hay, no se pudo bajar o no se puede decodificar. */
    suspend fun cargar(context: Context, url: String): ImageBitmap? {
        if (url.isBlank()) return null
        synchronized(enMemoria) { enMemoria[url] }?.let { return it }
        return withContext(Dispatchers.IO) {
            val carpeta = File(context.cacheDir, "logos")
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

            val bmp = bajar(url)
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

    // ---- Lógica pura (con tests) ----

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
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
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
        class Datos(val bytes: ByteArray) : Descarga
        /** Error de red o 5xx: vale la pena reintentar. */
        data object Reintentable : Descarga
        /** 404, 403, formato inválido, demasiado grande, https a http...: no reintentar. */
        data object Definitivo : Descarga
    }

    private suspend fun bajar(url: String): Bitmap? {
        for (intento in 0..ESPERAS_MS.size) {
            when (val r = descargarUnaVez(url)) {
                is Descarga.Datos -> return decodificar(r.bytes)
                Descarga.Definitivo -> return null
                Descarga.Reintentable -> if (intento < ESPERAS_MS.size) delay(ESPERAS_MS[intento])
            }
        }
        return null
    }

    private fun descargarUnaVez(urlInicial: String): Descarga {
        var actual = urlInicial
        var saltos = 0
        while (true) {
            var c: HttpURLConnection? = null
            try {
                if (esquemaDe(actual) == null) return Descarga.Definitivo
                c = URL(actual).openConnection() as HttpURLConnection
                c.connectTimeout = TIMEOUT_MS
                c.readTimeout = TIMEOUT_MS
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", USER_AGENT)
                c.setRequestProperty("Accept", "image/*,*/*;q=0.8")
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
                        if (tipo.isNotEmpty() && !tipo.startsWith("image/")) return Descarga.Definitivo
                        if (c.contentLengthLong > MAX_BYTES) return Descarga.Definitivo
                        val bytes = leerAcotado(c) ?: return Descarga.Definitivo
                        return Descarga.Datos(bytes)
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

    /** Lee hasta [MAX_BYTES]; si se pasa devuelve null. */
    private fun leerAcotado(c: HttpURLConnection): ByteArray? {
        val salida = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        c.inputStream.use { entrada ->
            while (true) {
                val n = entrada.read(buf)
                if (n < 0) break
                if (salida.size() + n > MAX_BYTES) return null
                salida.write(buf, 0, n)
            }
        }
        return salida.toByteArray()
    }

    // ---- Decodificación ----

    private fun decodificar(bytes: ByteArray): Bitmap? = try {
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
                    chico
                } else {
                    bmp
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
