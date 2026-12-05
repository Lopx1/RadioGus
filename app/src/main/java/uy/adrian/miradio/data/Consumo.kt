package uy.adrian.miradio.data

import android.content.Context
import android.content.SharedPreferences
import android.net.TrafficStats
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cuántos datos gastó ESTA app en el mes (no todo el teléfono). Se lee por diferencias:
 * se guarda la última lectura y se suma lo que creció. Si la lectura bajó, el teléfono se
 * reinició y la cuenta de Android arrancó de cero: lo nuevo es la lectura entera.
 */
object Consumo {
    const val AVISO_DE_ENTRADA_MB = 500
    /** Opciones de "Avisar a partir de", en MB (0 = nunca). */
    val OPCIONES_AVISO_MB = listOf(500, 1024, 2048, 5120, 0)

    data class Estado(val mes: String, val ultima: Long, val total: Long, val medidos: Long)

    /** Bytes del mes con datos móviles y en total, para Ajustes y el visor. */
    val medidosMes = MutableStateFlow(0L)
    val totalMes = MutableStateFlow(0L)
    /** true si los datos móviles del mes pasaron el tope elegido (iconito rojo en el visor). */
    val pasoElTope = MutableStateFlow(false)

    /** Suma una lectura nueva a la cuenta. Puro, para poder probarlo. */
    fun sumar(e: Estado, lectura: Long, medida: Boolean, mes: String): Estado {
        val base = if (e.mes != mes) e.copy(mes = mes, total = 0L, medidos = 0L) else e
        if (lectura < 0) return base
        val delta = when {
            e.ultima < 0 -> 0L                // primera lectura: solo sirve de punto de partida
            lectura >= e.ultima -> lectura - e.ultima
            else -> lectura                   // se reinició el teléfono
        }
        return base.copy(
            ultima = lectura,
            total = base.total + delta,
            medidos = if (medida) base.medidos + delta else base.medidos,
        )
    }

    fun mesDe(ms: Long): String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date(ms))

    fun pasaElTope(medidos: Long, avisoMb: Int): Boolean =
        avisoMb > 0 && medidos >= avisoMb.toLong() * 1_048_576L

    /** Lee los bytes de la app y los suma. Barato: se puede llamar cada minuto. */
    @Synchronized
    fun muestrear(context: Context) {
        val app = context.applicationContext
        val p = Prefs.of(app)
        val uid = Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        val lectura = if (rx < 0 || tx < 0) -1L else rx + tx
        val nuevo = sumar(leer(p), lectura, runCatching { Red.esMedida(app) }.getOrDefault(true), mesDe(System.currentTimeMillis()))
        p.edit()
            .putString(Prefs.CONSUMO_MES, nuevo.mes)
            .putLong(Prefs.CONSUMO_ULTIMA, nuevo.ultima)
            .putLong(Prefs.CONSUMO_TOTAL, nuevo.total)
            .putLong(Prefs.CONSUMO_MEDIDOS, nuevo.medidos)
            .apply()
        publicar(p, nuevo)
    }

    /** Vuelve a mirar el tope (al cambiar "Avisar a partir de" o al usar un archivo de radio). */
    fun refrescar(context: Context) {
        val p = Prefs.of(context)
        val e = leer(p)
        // Si cambió el mes y todavía no se muestreó, se ve en 0
        publicar(p, if (e.mes != mesDe(System.currentTimeMillis())) e.copy(total = 0L, medidos = 0L) else e)
    }

    fun avisoMb(p: SharedPreferences): Int = p.getInt(Prefs.CONSUMO_AVISO_MB, AVISO_DE_ENTRADA_MB)

    private fun leer(p: SharedPreferences) = Estado(
        mes = p.getString(Prefs.CONSUMO_MES, "").orEmpty(),
        ultima = p.getLong(Prefs.CONSUMO_ULTIMA, -1L),
        total = p.getLong(Prefs.CONSUMO_TOTAL, 0L),
        medidos = p.getLong(Prefs.CONSUMO_MEDIDOS, 0L),
    )

    private fun publicar(p: SharedPreferences, e: Estado) {
        medidosMes.value = e.medidos
        totalMes.value = e.total
        pasoElTope.value = pasaElTope(e.medidos, avisoMb(p))
    }

    /** "123 MB" o "1,5 GB". */
    fun texto(bytes: Long): String {
        val mb = bytes / 1_048_576.0
        return if (mb >= 1024) String.format(Locale("es", "UY"), "%.1f GB", mb / 1024) else "${mb.toLong()} MB"
    }
}
