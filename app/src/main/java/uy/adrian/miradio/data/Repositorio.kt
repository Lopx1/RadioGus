package uy.adrian.miradio.data

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado de la app: qué país, qué banda, qué radios hay y cuál suena. */
object Repositorio {
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var rb: RadioBrowser
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val emisoras = MutableStateFlow<List<Emisora>>(emptyList())
    val cargando = MutableStateFlow(false)
    val aviso = MutableStateFlow<String?>(null)
    val pais = MutableStateFlow(Pais("UY", "Uruguay", 0))
    val banda = MutableStateFlow(Banda.FM)
    val actual = MutableStateFlow<Emisora?>(null)
    val streamActual = MutableStateFlow<Stream?>(null)
    val favoritos = MutableStateFlow<List<Emisora>>(emptyList())
    val calidad = MutableStateFlow(Calidad.AUTO)
    val paises = MutableStateFlow<List<Pais>>(emptyList())

    /** Calidad de la señal online, de 0 (sin señal) a 4 (perfecta). La escribe el servicio de audio. */
    val senal = MutableStateFlow(0)
    /** Lo que está sonando según la radio (tema o programa), o null si no manda nada útil. */
    val sonandoAhora = MutableStateFlow<String?>(null)
    /** true mientras el servicio está reintentando por un corte (estática suave de fondo). */
    val reconectando = MutableStateFlow(false)

    fun iniciar(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = Prefs.of(app)
        rb = RadioBrowser(app.cacheDir)
        favoritos.value = Prefs.leerFavoritos(prefs)
        calidad.value = runCatching { Calidad.valueOf(prefs.getString(Prefs.CALIDAD, "AUTO")!!) }
            .getOrDefault(Calidad.AUTO)
        pais.value = Pais(
            prefs.getString(Prefs.PAIS_CODIGO, "UY")!!,
            prefs.getString(Prefs.PAIS_NOMBRE, "Uruguay")!!, 0,
        )
        banda.value = runCatching { Banda.valueOf(prefs.getString(Prefs.BANDA, "FM")!!) }
            .getOrDefault(Banda.FM)
        actual.value = Prefs.leerUltima(prefs)
        cargarEmisoras(false)
    }

    fun cargarEmisoras(forzar: Boolean) {
        scope.launch {
            cargando.value = true
            aviso.value = null
            val codigo = pais.value.codigo
            try {
                val lista = withContext(Dispatchers.IO) {
                    if (codigo == "UY") {
                        val online = runCatching { rb.emisorasDePais("UY", forzar) }.getOrElse { emptyList() }
                        if (online.isEmpty()) {
                            withContext(Dispatchers.Main) {
                                aviso.value = "Sin conexión: se ven las radios pero no se pueden escuchar."
                            }
                        }
                        Combinar.uruguay(Catalogo.cargar(app, forzar), online)
                    } else {
                        Combinar.otroPais(rb.emisorasDePais(codigo, forzar), codigo)
                    }
                }
                emisoras.value = lista
                prefs.edit().putLong(Prefs.ULTIMA_ACTUALIZACION, System.currentTimeMillis()).apply()
                if (lista.none { it.banda == banda.value }) {
                    cambiarBanda(lista.firstOrNull()?.banda ?: Banda.WEB)
                }
            } catch (e: Exception) {
                aviso.value = "No se pudo bajar la lista de radios. ¿Hay internet?"
            } finally {
                cargando.value = false
            }
        }
    }

    fun cargarPaises() {
        if (paises.value.isNotEmpty()) return
        scope.launch {
            paises.value = withContext(Dispatchers.IO) { runCatching { rb.paises() }.getOrDefault(emptyList()) }
        }
    }

    fun cambiarPais(p: Pais) {
        pais.value = p
        prefs.edit().putString(Prefs.PAIS_CODIGO, p.codigo).putString(Prefs.PAIS_NOMBRE, p.nombre).apply()
        emisoras.value = emptyList()
        cargarEmisoras(false)
    }

    fun cambiarBanda(b: Banda) {
        banda.value = b
        prefs.edit().putString(Prefs.BANDA, b.name).apply()
    }

    fun cambiarCalidad(c: Calidad) {
        calidad.value = c
        prefs.edit().putString(Prefs.CALIDAD, c.name).apply()
    }

    /** Radios de una banda, en el orden del dial. */
    fun deBanda(b: Banda, lista: List<Emisora> = emisoras.value): List<Emisora> {
        val filtradas = lista.filter { it.banda == b }
        return if (b == Banda.WEB) filtradas else filtradas.sortedBy { it.frecuencia ?: 0.0 }
    }

    fun esFavorita(e: Emisora?): Boolean = e != null && favoritos.value.any { it.id == e.id }

    fun alternarFavorita(e: Emisora) {
        val nueva = if (esFavorita(e)) favoritos.value.filterNot { it.id == e.id } else favoritos.value + e
        favoritos.value = nueva
        Prefs.guardarFavoritos(prefs, nueva)
    }

    fun marcarActual(e: Emisora, stream: Stream?) {
        actual.value = e
        streamActual.value = stream
        Prefs.guardarUltima(prefs, e)
        if (e.banda != banda.value && emisoras.value.any { it.id == e.id }) cambiarBanda(e.banda)
        // Actualiza la copia guardada en favoritos (por si cambió la URL)
        if (esFavorita(e)) {
            val nueva = favoritos.value.map { if (it.id == e.id) e else it }
            favoritos.value = nueva
            Prefs.guardarFavoritos(prefs, nueva)
        }
    }

    fun registrarClic(uuid: String) {
        scope.launch(Dispatchers.IO) { rb.registrarClic(uuid) }
    }

    /**
     * Ordena las transmisiones de una radio según la calidad elegida.
     * La primera es la que se usa; las demás quedan de repuesto si falla.
     */
    fun ordenarStreams(e: Emisora, datosMoviles: Boolean): List<Stream> {
        val efectiva = when (calidad.value) {
            Calidad.AUTO -> if (datosMoviles) Calidad.AHORRO else Calidad.ALTA
            else -> calidad.value
        }
        val tope = when (efectiva) {
            Calidad.AHORRO -> 64
            Calidad.NORMAL -> 128
            else -> Int.MAX_VALUE
        }
        fun kbps(s: Stream) = if (s.bitrate <= 0) 128 else s.bitrate
        val entran = e.streams.filter { kbps(it) <= tope }.sortedByDescending { kbps(it) }
        val noEntran = e.streams.filter { kbps(it) > tope }.sortedBy { kbps(it) }
        return entran + noEntran
    }
}

object Red {
    /** True si el teléfono está usando datos (no Wi‑Fi). */
    fun esMedida(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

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
}
