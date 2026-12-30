package uy.adrian.miradio.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI
import java.security.MessageDigest

/** Lo que encontró [Repositorio.agregarPorEnlace]. Nada se guarda solo: la UI pregunta y guarda. */
sealed interface ResultadoAgregar {
    /** Un canal de YouTube (banda YT). Para guardarlo: Repositorio.agregarCanal(e). */
    data class Canal(val e: Emisora) : ResultadoAgregar
    /** Una radio por internet que suena (banda WEB). Para guardarla: Repositorio.agregarPropia(e). */
    data class Radio(val e: Emisora) : ResultadoAgregar
    /** No se encontró nada que sirva; [mensaje] es para mostrar tal cual. */
    data class Error(val mensaje: String) : ResultadoAgregar
}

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
    /** Últimas radios que sonaron, la más reciente primero (sin repetidas, hasta [MAX_HISTORIAL]). */
    val historial = MutableStateFlow<List<Emisora>>(emptyList())
    /** Canales de YouTube guardados (banda YT), en el orden en que se agregaron. */
    val canales = MutableStateFlow<List<Emisora>>(emptyList())
    /** Radios propias agregadas por enlace (banda WEB); salen en la banda WEB junto con las demás. */
    val propias = MutableStateFlow<List<Emisora>>(emptyList())
    val calidad = MutableStateFlow(Calidad.AUTO)
    val paises = MutableStateFlow<List<Pais>>(emptyList())

    /** Calidad de la señal online, de 0 (sin señal) a 4 (perfecta). La escribe el servicio de audio. */
    val senal = MutableStateFlow(0)
    /** Lo que está sonando según la radio (tema o programa), o null si no manda nada útil. */
    val sonandoAhora = MutableStateFlow<String?>(null)
    /** true mientras el servicio está reintentando por un corte (estática suave de fondo). */
    val reconectando = MutableStateFlow(false)

    /** No se pudo bajar la lista de países (sin red y sin nada guardado). */
    val fallaronPaises = MutableStateFlow(false)
    private const val MAX_HISTORIAL = 10

    /** País donde está el teléfono: red celular, después el chip; si no hay ninguno (tele, tablet), Uruguay. */
    private fun paisDelTelefono(context: Context): Pais {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        val codigo = listOfNotNull(
            runCatching { tm?.networkCountryIso }.getOrNull(),
            runCatching { tm?.simCountryIso }.getOrNull(),
        ).map { it.trim().uppercase() }.firstOrNull { it.length == 2 } ?: "UY"
        val nombre = java.util.Locale("", codigo).getDisplayCountry(java.util.Locale("es"))
            .takeIf { it.isNotBlank() && it != codigo } ?: if (codigo == "UY") "Uruguay" else codigo
        return Pais(codigo, nombre, 0)
    }

    fun iniciar(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = Prefs.of(app)
        rb = RadioBrowser(app.cacheDir)
        favoritos.value = Prefs.leerFavoritos(prefs)
        historial.value = Prefs.leerHistorial(prefs)
        canales.value = Prefs.leerLista(prefs, Prefs.CANALES)
        propias.value = Prefs.leerLista(prefs, Prefs.PROPIAS)
        Salud.iniciar(app)
        calidad.value = runCatching { Calidad.valueOf(prefs.getString(Prefs.CALIDAD, "AUTO")!!) }
            .getOrDefault(Calidad.AUTO)
        // Sin país guardado (instalación nueva): el país donde está el teléfono. Si había uno, se respeta.
        // El dial muestra solo el país elegido (el "UY+AR" de versiones de prueba también pasa al del teléfono).
        val guardado = prefs.getString(Prefs.PAIS_CODIGO, null)
        pais.value = if (guardado?.length == 2) Pais(
            guardado,
            prefs.getString(Prefs.PAIS_NOMBRE, "Uruguay")!!, 0,
        ) else paisDelTelefono(app)
        banda.value = runCatching { Banda.valueOf(prefs.getString(Prefs.BANDA, "FM")!!) }
            .getOrDefault(Banda.FM)
        actual.value = Prefs.leerUltima(prefs)
        cargarEmisoras(false)
    }

    /** La carga de la lista que está en curso: si se pide otra (otro país), esta se cancela. */
    private var cargaEmisoras: Job? = null

    fun cargarEmisoras(forzar: Boolean) {
        cargaEmisoras?.cancel()
        val codigo = pais.value.codigo
        val pedida = System.currentTimeMillis()
        cargaEmisoras = scope.launch {
            cargando.value = true
            aviso.value = null
            var avisoSinRed: String? = null
            try {
                val (lista, alias) = withContext(Dispatchers.IO) {
                    if (codigo == "UY") {
                        val online = runCatching { rb.emisorasDePais("UY", forzar) }.getOrElse { emptyList() }
                        if (online.isEmpty()) {
                            avisoSinRed = "Sin conexión a internet: la lista está disponible, pero no se puede reproducir."
                        }
                        Combinar.uruguay(Catalogo.cargar(app, forzar), online) to Combinar.idsViejos(online)
                    } else {
                        val rbPais = rb.emisorasDePais(codigo, forzar)
                        Combinar.otroPais(rbPais, codigo) to Combinar.idsViejos(rbPais)
                    }
                }
                // Si mientras tanto se eligió otro país, esta lista ya no sirve
                if (pais.value.codigo != codigo) return@launch
                // Sin red se usa la guardada: se dice, y la fecha sigue siendo la de esa lista
                val bajada = withContext(Dispatchers.IO) { rb.fechaDe(codigo) }
                if (forzar && avisoSinRed == null && bajada < pedida - 5_000) {
                    avisoSinRed = "No se pudo actualizar la lista de radios. Revisá la conexión a internet."
                }
                aviso.value = avisoSinRed
                emisoras.value = lista
                val ids = lista.mapTo(HashSet()) { it.id }
                migrarIds(alias.filterValues { it in ids })
                if (bajada > 0) prefs.edit().putLong(Prefs.ULTIMA_ACTUALIZACION, bajada).apply()
                // EN VIVO (YouTube) no depende del país: sin canales se queda y muestra cómo agregarlos
                if (banda.value != Banda.YT && deBanda(banda.value, lista).isEmpty()) {
                    cambiarBanda(lista.firstOrNull()?.banda ?: Banda.WEB)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (pais.value.codigo == codigo) {
                    aviso.value = "No se pudo descargar la lista de radios. Revisá la conexión a internet."
                }
            } finally {
                // Solo la última carga pedida apaga el "cargando" (una cancelada no lo toca)
                if (cargaEmisoras == coroutineContext[Job]) cargando.value = false
            }
        }
    }

    /**
     * Las radios de Radio Browser antes tenían de id el uuid de la más escuchada del grupo, que
     * cambiaba con los clics. Ahora es fijo (ver Combinar.idsViejos): las favoritas, el historial y
     * la última guardados con un id viejo se pasan al nuevo para que se sigan reconociendo.
     */
    private fun migrarIds(alias: Map<String, String>) {
        if (alias.isEmpty()) return
        fun pasar(lista: List<Emisora>): List<Emisora>? {
            if (lista.none { it.id in alias }) return null
            return lista.map { e -> alias[e.id]?.let { e.copy(id = it) } ?: e }.distinctBy { it.id }
        }
        pasar(favoritos.value)?.let { favoritos.value = it; Prefs.guardarFavoritos(prefs, it) }
        pasar(historial.value)?.let { historial.value = it; Prefs.guardarHistorial(prefs, it) }
        actual.value?.let { e ->
            alias[e.id]?.let { nuevo ->
                val migrada = e.copy(id = nuevo)
                actual.value = migrada
                Prefs.guardarUltima(prefs, migrada)
            }
        }
    }

    fun cargarPaises() {
        if (paises.value.isNotEmpty()) return
        fallaronPaises.value = false
        scope.launch {
            val lista = withContext(Dispatchers.IO) { runCatching { rb.paises() }.getOrDefault(emptyList()) }
            paises.value = lista
            fallaronPaises.value = lista.isEmpty()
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

    /**
     * Radios de una banda, en el orden del dial. WEB suma al final las propias (agregadas por enlace)
     * y YT son los canales guardados, en su orden.
     */
    fun deBanda(b: Banda, lista: List<Emisora> = emisoras.value): List<Emisora> {
        val filtradas = lista.filter { it.banda == b }
        return when (b) {
            Banda.WEB -> (filtradas + propias.value).distinctBy { it.id }
            Banda.YT -> (canales.value + filtradas).distinctBy { it.id }
            else -> filtradas.sortedBy { it.frecuencia ?: 0.0 }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Canales de YouTube y radios propias

    fun esCanalGuardado(id: String?): Boolean = id != null && canales.value.any { it.id == id }

    /** Guarda el canal (banda YT) al final, sin duplicar (si ya estaba, actualiza nombre y avatar). */
    fun agregarCanal(e: Emisora) {
        val nueva = if (esCanalGuardado(e.id)) canales.value.map { if (it.id == e.id) e else it }
        else canales.value + e
        canales.value = nueva
        Prefs.guardarLista(prefs, Prefs.CANALES, nueva)
    }

    /** Saca el canal de los guardados y también de las favoritas (memorias). */
    fun quitarCanal(id: String) {
        val nueva = canales.value.filterNot { it.id == id }
        canales.value = nueva
        Prefs.guardarLista(prefs, Prefs.CANALES, nueva)
        quitarDeFavoritas(id)
    }

    /** Guarda una radio propia (banda WEB) al final, sin duplicar. */
    fun agregarPropia(e: Emisora) {
        val nueva = if (propias.value.any { it.id == e.id }) propias.value.map { if (it.id == e.id) e else it }
        else propias.value + e
        propias.value = nueva
        Prefs.guardarLista(prefs, Prefs.PROPIAS, nueva)
    }

    /** Saca la radio propia y también de las favoritas (memorias). */
    fun quitarPropia(id: String) {
        val nueva = propias.value.filterNot { it.id == id }
        propias.value = nueva
        Prefs.guardarLista(prefs, Prefs.PROPIAS, nueva)
        quitarDeFavoritas(id)
    }

    private fun quitarDeFavoritas(id: String) {
        if (favoritos.value.none { it.id == id }) return
        val nueva = favoritos.value.filterNot { it.id == id }
        favoritos.value = nueva
        Prefs.guardarFavoritos(prefs, nueva)
    }

    /**
     * Mira un texto pegado o compartido y dice qué hay: un canal de YouTube, una radio por internet
     * que suena, o un error para mostrar. No guarda nada (la UI pregunta y llama a agregarCanal o
     * agregarPropia). Tarda unos segundos (pregunta a YouTube o prueba la radio); no necesita Main.
     */
    suspend fun agregarPorEnlace(context: Context, texto: String): ResultadoAgregar = withContext(Dispatchers.IO) {
        val enlace = YouTube.extraerEnlace(texto)
            ?: return@withContext ResultadoAgregar.Error("No se encontró un enlace en el texto.")
        when {
            YouTube.esEnlaceYouTubeMusic(enlace) -> ResultadoAgregar.Error(
                "Los enlaces de YouTube Music no son compatibles. Usá el enlace del canal en YouTube.",
            )
            YouTube.esEnlaceYouTube(enlace) -> {
                val canal = YouTube.resolverCanal(enlace)
                if (canal == null) ResultadoAgregar.Error("No se encontró un canal de YouTube en ese enlace.")
                else ResultadoAgregar.Canal(YouTube.comoEmisora(canal))
            }
            else -> {
                val sondeo = Salud.sondear(enlace)
                if (!sondeo.anda) {
                    ResultadoAgregar.Error("No se encontró una transmisión válida en ese enlace.")
                } else {
                    Salud.marcar(context, idPropia(enlace), anda = true)
                    ResultadoAgregar.Radio(armarPropia(enlace, sondeo))
                }
            }
        }
    }

    /** Id estable de una radio propia: "propia:" + parte del SHA-1 de la URL. */
    fun idPropia(url: String): String {
        val hash = MessageDigest.getInstance("SHA-1").digest(url.trim().toByteArray())
        return "propia:" + hash.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun armarPropia(url: String, sondeo: Salud.Sondeo): Emisora {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().removePrefix("www.")
        val ruta = runCatching { URI(url).path }.getOrNull().orEmpty().lowercase()
        val codec = when {
            "mpeg" in sondeo.tipo || ruta.endsWith(".mp3") -> "mp3"
            "aac" in sondeo.tipo || ruta.endsWith(".aac") -> "aac"
            "ogg" in sondeo.tipo -> "ogg"
            else -> ""
        }
        return Emisora(
            id = idPropia(url),
            nombre = sondeo.nombre ?: host.ifBlank { url },
            banda = Banda.WEB,
            frecuencia = null,
            ciudad = "",
            pais = "",
            streams = listOf(Stream(url.trim(), sondeo.kbps, codec, hls = ruta.endsWith(".m3u8"))),
        )
    }

    fun esFavorita(e: Emisora?): Boolean = e != null && favoritos.value.any { it.id == e.id }

    fun alternarFavorita(e: Emisora) {
        val nueva = if (esFavorita(e)) favoritos.value.filterNot { it.id == e.id } else favoritos.value + e
        favoritos.value = nueva
        Prefs.guardarFavoritos(prefs, nueva)
    }

    /**
     * Guarda [e] en la memoria [indice] (0 = memoria 1). Las memorias son las favoritas en orden.
     * Si [e] ya estaba en otra memoria, las dos se intercambian; si [indice] está más allá del final, va al final.
     * Devuelve el número de memoria (1..) donde quedó.
     */
    fun guardarEnMemoria(indice: Int, e: Emisora): Int {
        val lista = favoritos.value.toMutableList()
        val donde = lista.indexOfFirst { it.id == e.id }
        val destino = indice.coerceIn(0, lista.size)
        when {
            donde == destino -> return destino + 1
            donde >= 0 && destino < lista.size -> { lista[donde] = lista[destino]; lista[destino] = e }
            donde >= 0 -> { lista.removeAt(donde); lista.add(e) }
            destino < lista.size -> lista[destino] = e
            else -> lista.add(e)
        }
        favoritos.value = lista
        Prefs.guardarFavoritos(prefs, lista)
        return lista.indexOfFirst { it.id == e.id } + 1
    }

    /**
     * Mueve la favorita de la posición [desde] a [hasta] (las dos desde 0) y la guarda.
     * Las favoritas en orden son las memorias 1, 2, 3… de la pantalla principal.
     */
    fun mover(desde: Int, hasta: Int) {
        val lista = favoritos.value.toMutableList()
        if (desde !in lista.indices || desde == hasta) return
        val e = lista.removeAt(desde)
        lista.add(hasta.coerceIn(0, lista.size), e)
        favoritos.value = lista
        Prefs.guardarFavoritos(prefs, lista)
    }

    fun marcarActual(e: Emisora, stream: Stream?) {
        actual.value = e
        streamActual.value = stream
        Prefs.guardarUltima(prefs, e)
        if (e.tieneSenal) {
            val nuevo = (listOf(e) + historial.value.filterNot { it.id == e.id }).take(MAX_HISTORIAL)
            historial.value = nuevo
            Prefs.guardarHistorial(prefs, nuevo)
        }
        if (e.banda != banda.value && deBanda(e.banda).any { it.id == e.id }) cambiarBanda(e.banda)
        // Actualiza la copia guardada en favoritos (por si cambió la URL)
        if (esFavorita(e)) {
            val nueva = favoritos.value.map { if (it.id == e.id) e else it }
            favoritos.value = nueva
            Prefs.guardarFavoritos(prefs, nueva)
        }
    }

    /**
     * Radios de Uruguay o Argentina cargadas aparte, para las categorías y la búsqueda de Emisoras
     * cuando el país elegido no las incluye. No van al dial (que sigue con [emisoras]).
     */
    val extra = MutableStateFlow<Map<String, List<Emisora>>>(emptyMap())
    /** Códigos ("UY", "AR") que se están cargando para [extra]. */
    val cargandoExtra = MutableStateFlow<Set<String>>(emptySet())

    /** Las de [extra] que quedaron solo con el catálogo propio, por falta de red: se vuelven a pedir. */
    private val extraIncompleta = HashSet<String>()

    /** Carga en segundo plano las radios de [codigo] ("UY" o "AR") en [extra], con la caché de siempre. */
    fun cargarExtra(codigo: String) {
        if ((extra.value.containsKey(codigo) && codigo !in extraIncompleta) || codigo in cargandoExtra.value) return
        cargandoExtra.value = cargandoExtra.value + codigo
        scope.launch {
            try {
                var completa = true
                val lista = withContext(Dispatchers.IO) {
                    runCatching {
                        if (codigo == "UY") {
                            val online = runCatching { rb.emisorasDePais("UY", false) }.getOrElse { emptyList() }
                            completa = online.isNotEmpty()
                            Combinar.uruguay(Catalogo.cargar(app, false), online)
                        } else {
                            Combinar.otroPais(rb.emisorasDePais(codigo, false), codigo)
                        }
                    }.getOrNull()
                }
                if (completa) extraIncompleta -= codigo else extraIncompleta += codigo
                // Si falló no se guarda nada: la próxima vez que se abra la grilla se reintenta
                if (lista != null) extra.value = extra.value + (codigo to lista)
            } finally {
                cargandoExtra.value = cargandoExtra.value - codigo
            }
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
