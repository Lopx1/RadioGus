package uy.adrian.miradio.data

import android.content.SharedPreferences

/**
 * Lo que se sabe de la sesión de Antel en este aparato: solo horas (en ms, 0 = no se sabe). Ni la clave ni el
 * permiso que da Antel pasan por acá. Antel la da por 8 horas; se pide otra cada [CADA_MS] mientras se ven las cámaras.
 */
data class SesionAntel(
    /** Cuándo se vio por primera vez después de iniciar sesión a mano. */
    val desde: Long = 0,
    val vence: Long = 0,
    val renovada: Long = 0,
    /** Cuándo Antel pidió la clave al renovar: desde ahí no se insiste hasta que el usuario entre de nuevo. */
    val pidioClave: Long = 0,
) {
    fun tocaRenovar(ahora: Long): Boolean = vence > 0 && pidioClave == 0L && (ahora - renovada >= CADA_MS || ahora < renovada)

    /** No hay sesión, venció o Antel ya no la renueva sola: el usuario tiene que entrar. */
    fun hayQueEntrar(ahora: Long): Boolean = vence <= ahora || pidioClave > 0

    /** Una cámara de Antel dio imagen y su sesión vence a esa hora: si no es la que ya se conocía, entró el usuario. */
    fun vista(ahora: Long, venceAhora: Long): SesionAntel =
        if (venceAhora <= 0 || venceAhora == vence) this else SesionAntel(desde = ahora, vence = venceAhora)

    fun renovo(ahora: Long, venceAhora: Long): SesionAntel =
        copy(desde = if (desde == 0L) ahora else desde, vence = venceAhora, renovada = ahora, pidioClave = 0)

    fun pideClave(ahora: Long): SesionAntel = copy(pidioClave = ahora)

    fun resumen(ahora: Long): String = when {
        vence == 0L -> "Iniciar sesión en este aparato"
        vence <= ahora -> "Sesión vencida: entrar de nuevo"
        pidioClave > 0 -> "Sesión abierta, vence pronto"
        else -> "Sesión abierta, se renueva sola"
    }

    fun guardar(p: SharedPreferences) = p.edit().putString(Prefs.ANTEL_SESION, "$desde,$vence,$renovada,$pidioClave").apply()

    companion object {
        const val CADA_MS = 60 * 60_000L

        fun leer(p: SharedPreferences): SesionAntel = deTexto(p.getString(Prefs.ANTEL_SESION, null))

        internal fun deTexto(t: String?): SesionAntel {
            val n = t?.split(',')?.mapNotNull { it.toLongOrNull() }
            return if (n?.size == 4) SesionAntel(n[0], n[1], n[2], n[3]) else SesionAntel()
        }
    }
}
