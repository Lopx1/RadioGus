package uy.adrian.miradio.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uy.adrian.miradio.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Busca en GitHub (repo Lopx1/RadioGus) si hay una versión nueva de la app y la baja e instala. */
object Actualizador {
    private const val URL_ULTIMA = "https://api.github.com/repos/Lopx1/RadioGus/releases/latest"
    /** De acá salen los APK: una dirección de otro lado no se baja. */
    private const val DESCARGAS = "https://github.com/Lopx1/RadioGus/releases/download/"
    private const val NOMBRE_APK = "MiRadio.apk"
    private const val CADA_MS = 12 * 3_600_000L
    private const val TIMEOUT_MS = 10_000

    sealed interface Resultado {
        data class Nueva(val version: String, val codigo: Int, val urlApk: String, val bytes: Long) : Resultado
        data object AlDia : Resultado
        data class Falla(val motivo: String) : Resultado
    }

    /** Qué pasó al tocar "instalar". */
    enum class Instalacion { INSTALANDO, PIDIO_PERMISO, NO_SE_PUDO }

    /** Busca y deja en el log el motivo si falla (la UI solo muestra "sin red"). */
    suspend fun buscar(): Resultado = buscarSinLog().also { r ->
        if (r is Resultado.Falla) runCatching { Log.w("Actualizador", "No se pudo buscar versión: ${r.motivo}") }
    }

    private suspend fun buscarSinLog(): Resultado = withContext(Dispatchers.IO) {
        try {
            val texto = Http.get(
                URL_ULTIMA, TIMEOUT_MS,
                mapOf("Accept" to "application/vnd.github+json", "User-Agent" to "MiRadio"),
            )
            val json = JSONObject(texto)
            val tag = json.optString("tag_name").removePrefix("v")
            val codigo = tag.substringAfterLast('.').toIntOrNull()
                ?: return@withContext Resultado.Falla("Versión ilegible: $tag")
            if (codigo <= BuildConfig.VERSION_CODE) return@withContext Resultado.AlDia
            val assets = json.optJSONArray("assets")
            var apk: JSONObject? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name") == NOMBRE_APK) { apk = a; break }
                }
            }
            val url = apk?.optString("browser_download_url").orEmpty()
            if (apk == null || !url.startsWith(DESCARGAS)) return@withContext Resultado.Falla("El release no trae $NOMBRE_APK")
            Resultado.Nueva(tag, codigo, url, apk.optLong("size", 0L))
        } catch (e: Exception) {
            Resultado.Falla(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Baja el APK a la caché. Devuelve null si falla. [progreso] va de 0 a 1. */
    suspend fun bajar(context: Context, r: Resultado.Nueva, progreso: (Float) -> Unit): File? =
        withContext(Dispatchers.IO) {
            val carpeta = File(context.cacheDir, "actualizacion")
            carpeta.deleteRecursively()
            carpeta.mkdirs()
            val destino = File(carpeta, NOMBRE_APK)
            var c: HttpURLConnection? = null
            try {
                c = URL(r.urlApk).openConnection() as HttpURLConnection
                c.connectTimeout = TIMEOUT_MS
                c.readTimeout = TIMEOUT_MS
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "MiRadio")
                if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else r.bytes
                var leidos = 0L
                progreso(0f)
                c.inputStream.use { entrada ->
                    destino.outputStream().use { salida ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = entrada.read(buffer)
                            if (n < 0) break
                            salida.write(buffer, 0, n)
                            leidos += n
                            if (total > 0) progreso((leidos.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                if (leidos == 0L || (total > 0 && leidos < total)) throw java.io.IOException("Descarga incompleta")
                progreso(1f)
                destino
            } catch (e: Exception) {
                // La cancelación tiene que seguir de largo
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w("Actualizador", "No se pudo bajar la versión ${r.version}", e)
                destino.delete()
                null
            } finally {
                c?.disconnect()
            }
        }

    /** Abre el instalador del sistema. Si falta el permiso de "fuentes desconocidas", abre esa pantalla. */
    fun instalar(context: Context, apk: File): Instalacion = try {
        abrirInstalador(context, apk)
    } catch (e: Exception) {
        // Hay teles y pantallas de auto sin esa pantalla de Android
        Log.w("Actualizador", "No se pudo abrir el instalador", e)
        Instalacion.NO_SE_PUDO
    }

    private fun abrirInstalador(context: Context, apk: File): Instalacion {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return Instalacion.PIDIO_PERMISO
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.archivos", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return Instalacion.INSTALANDO
    }

    /**
     * Para el aviso al abrir la app: consulta como mucho una vez cada 12 horas.
     * Entre consulta y consulta sigue avisando de la versión nueva ya encontrada.
     * Sin red o con error devuelve null, sin hacer ruido.
     */
    suspend fun hayNuevaAlAbrir(context: Context): Resultado.Nueva? {
        val prefs = Prefs.of(context)
        val ahora = System.currentTimeMillis()
        val ultima = prefs.getLong(Prefs.VERSION_CONSULTADA, 0L)
        if (ultima in 1..ahora && ahora - ultima < CADA_MS) return guardada(prefs.getString(Prefs.VERSION_NUEVA, null))
        return when (val r = buscar()) {
            is Resultado.Nueva -> {
                prefs.edit().putLong(Prefs.VERSION_CONSULTADA, ahora)
                    .putString(Prefs.VERSION_NUEVA, aJson(r)).apply()
                r
            }
            Resultado.AlDia -> {
                prefs.edit().putLong(Prefs.VERSION_CONSULTADA, ahora).remove(Prefs.VERSION_NUEVA).apply()
                null
            }
            is Resultado.Falla -> null
        }
    }

    private fun aJson(r: Resultado.Nueva) = JSONObject()
        .put("version", r.version).put("codigo", r.codigo).put("url", r.urlApk).put("bytes", r.bytes)
        .toString()

    /** La versión guardada, solo si sigue siendo más nueva que la instalada. */
    private fun guardada(texto: String?): Resultado.Nueva? = runCatching {
        val o = JSONObject(texto ?: return null)
        Resultado.Nueva(o.getString("version"), o.getInt("codigo"), o.getString("url"), o.optLong("bytes", 0L))
            .takeIf { it.codigo > BuildConfig.VERSION_CODE && it.urlApk.startsWith(DESCARGAS) }
    }.getOrNull()
}
