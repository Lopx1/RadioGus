package uy.adrian.miradio.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * La red: qué conexión hay ([esMedida], [tipo]) y cuidados con las direcciones que llegan de
 * afuera (archivos .radiogus, Radio Browser): que no apunten al propio teléfono ni a la red de la
 * casa ([esHostPublico], puro: no consulta DNS).
 */
object Red {
    private val reIpv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    private val reHex = Regex("""^0x[0-9a-f]*$""")
    private val SUFIJOS_LOCALES = listOf(".lan", ".home.arpa", ".internal", ".localdomain")

    /**
     * true si el host de [url] es público: false si no se puede leer o si es localhost, una IP
     * privada (10/8, 172.16/12, 192.168/16), de enlace local (169.254/16, fe80::/10), de loopback
     * (127/8, ::1), 0.0.0.0, multicast, IPv6 única local (fc00::/7) o termina en .local.
     */
    fun esHostPublico(url: String?): Boolean {
        val host = hostDe(url) ?: return false
        return esNombrePublico(host)
    }

    /**
     * El host de [url]. URI.host da null con nombres que traen "_" (pasa en algunas radios), así
     * que en ese caso se saca de la autoridad a mano.
     */
    fun hostDe(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        uri.host?.let { return it }
        val autoridad = uri.rawAuthority?.substringAfterLast('@') ?: return null
        val host = if (autoridad.startsWith("[")) autoridad.substringBefore(']') + "]"
        else autoridad.substringBefore(':')
        return host.takeIf { it.isNotBlank() && it.none { c -> c == '%' || c == '\\' || c.isWhitespace() } }
    }

    /** True si el teléfono está usando datos (no Wi‑Fi). */
    fun esMedida(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    /** Si hay una red con salida a internet: sin ella, que algo no conteste no quiere decir que esté caído. */
    fun hayInternet(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun tipo(context: Context): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return ""
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Sin conexión"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cable"
            else -> "Conectado"
        }
    }

    /** true si [url] es http/https y su host es público. */
    fun esUrlPublica(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val esquema = runCatching { URI(url.trim()).scheme?.lowercase() }.getOrNull()
        return (esquema == "http" || esquema == "https") && esHostPublico(url)
    }

    /** Como [esHostPublico] pero con el host solo ("radio.com.uy", "10.0.0.1", "[::1]"). */
    fun esNombrePublico(hostCrudo: String): Boolean {
        val host = hostCrudo.trim().lowercase().removePrefix("[").removeSuffix("]").trimEnd('.')
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".localhost")) return false
        if (host.endsWith(".local")) return false
        // Con corchetes Java solo la lee como IPv6 escrita (nunca consulta DNS)
        if (':' in host) return ipPublica("[$host]")
        val v4 = reIpv4.matchEntire(host)
        if (v4 != null) {
            val crudos = v4.groupValues.drop(1)
            // "010" se lee distinto según quién (octal o decimal): mejor no aceptarlo
            if (crudos.any { it.length > 1 && it.startsWith("0") }) return false
            val octetos = crudos.map { it.toInt() }
            if (octetos.any { it > 255 }) return false
            if (octetos[0] == 0) return false
            return ipPublica(host)
        }
        // Formas raras de escribir una IP (127.1, 2130706433, 0x7f.0.0.1): Java las entiende como
        // IP. Un dominio de verdad nunca termina en una parte numérica, así que se rechazan.
        val ultima = host.substringAfterLast('.')
        if (ultima.isEmpty() || ultima.all { it.isDigit() } || reHex.matches(ultima)) return false
        // Sin punto ("router", "nas") es un nombre de la red de la casa
        if ('.' !in host) return false
        if (SUFIJOS_LOCALES.any { host.endsWith(it) }) return false
        return true
    }

    /** [literal] es una IP escrita (no se consulta DNS). */
    private fun ipPublica(literal: String): Boolean {
        val ip = runCatching { InetAddress.getByName(literal) }.getOrNull() ?: return false
        if (ip.isLoopbackAddress || ip.isAnyLocalAddress || ip.isLinkLocalAddress ||
            ip.isSiteLocalAddress || ip.isMulticastAddress
        ) return false
        if (ip is Inet6Address) {
            val b = ip.address
            if ((b[0].toInt() and 0xfe) == 0xfc) return false // fc00::/7
            if ((0 until 12).all { b[it].toInt() == 0 }) return false // ::a.b.c.d (IPv4 compatible)
        }
        return true
    }
}
