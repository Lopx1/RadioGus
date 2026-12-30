package uy.adrian.miradio.data

import android.content.SharedPreferences
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

/** De dónde sale el video de una cámara. */
enum class FuenteCamara {
    /** Lista HLS directa. */
    HLS,
    /** ipcamlive: la dirección del video cambia y se lee de su reproductor. */
    IPCAM,
    /** Vivo de un canal de YouTube ([Camara.url] es el id del canal). */
    YOUTUBE,
    /** Solo se ve en su propia página, con la sesión que el usuario abrió en este aparato. */
    WEB,
}

/** Cómo se accede. [entrada]: página donde se inicia sesión (null = no hace falta cuenta). */
enum class Grupo(val titulo: String, val entrada: String?) {
    LIBRES("Sin cuenta", null),
    ANTEL("Antel", "https://anteltv.com.uy/camaras"),
}

/** Corrección solo de noche: cuánto se multiplica cada color, la saturación (1 = igual) y cuánto se le suma a cada uno (0 a 1). */
data class Aclarado(
    val rojo: Float, val verde: Float, val azul: Float, val saturacion: Float,
    val masRojo: Float = 0f, val masVerde: Float = 0f, val masAzul: Float = 0f,
)

/**
 * [filtro]: corrección de color (filtro de CSS) para las que se ven lavadas; solo en las [FuenteCamara.WEB].
 * [noche]: para las que de noche se ven casi negras o teñidas; reemplaza a [filtro].
 * [revelado]: de noche saca el grano y levanta las sombras; [nivel]: color que se mide solo, reemplaza a [filtro]. Son los
 * mismos valores que en la app Cámaras de la PC (camaras.json) y los usa assets/camaras/imagen.js.
 */
data class Camara(val id: String, val nombre: String, val fuente: FuenteCamara, val url: String, val grupo: Grupo, val filtro: String? = null, val noche: Aclarado? = null, val revelado: String? = null, val nivel: String? = null)

/** Cámaras en vivo que sus dueños publican, gratis o gratis con cuenta. Nada pago, ni fotos quietas. */
object Camaras {
    private fun canelones(n: String, nombre: String) =
        Camara("canelones_$n", nombre, FuenteCamara.HLS, "https://camaras.imcanelones.gub.uy/camaras/cam$n.m3u8", Grupo.LIBRES)

    private fun web(id: String, nombre: String, url: String, grupo: Grupo) = Camara(id, nombre, FuenteCamara.WEB, url, grupo)

    val TODAS: List<Camara> = listOf(
        // Las 10 de la página de la Intendencia. Varias pasan épocas apagadas: se saltean solas y vuelven cuando las prenden
        canelones("01", "Lagomar, bajada 16"),
        canelones("02", "Villa Argentina, playa El Águila"),
        canelones("03", "Villa Argentina"),
        canelones("04", "Atlántida, playa Mansa"),
        canelones("05", "Parque del Plata, arroyo Solís Chico"),
        canelones("06", "La Floresta, Prefectura"),
        canelones("07", "La Floresta, puente"),
        canelones("08", "Cuchilla Alta"),
        canelones("09", "Costa Azul"),
        canelones("10", "Marindia"),
        Camara(
            "tcp", "Puerto de Montevideo", FuenteCamara.IPCAM,
            "https://g2.ipcamlive.com/player/player.php?alias=669fb4b4675c1&autoplay=1&mute=1", Grupo.LIBRES,
        ),
        Camara(
            "skyline_lamano", "Punta del Este, La Mano", FuenteCamara.WEB,
            "https://www.skylinewebcams.com/es/webcam/uruguay/maldonado/punta-del-este/punta-del-este-uruguay.html", Grupo.LIBRES,
            filtro = "brightness(1.14) contrast(1.2) saturate(1.3)",
            nivel = "[-0.05,0.012,0,-0.04,0,0.045,1.12]",
        ),
        web("skyline_piriapolis", "Piriápolis, playa Grande", "https://www.skylinewebcams.com/es/webcam/uruguay/maldonado/piriapolis/playa-grande.html", Grupo.LIBRES)
            .copy(revelado = """{"neg":[0,0,0.028],"sat":0.88,"sube":2.6,"hasta":0.16,"meta":0.17,"cuadros":10,"ruido":0.012,"liso":0.015,"detalle":0.3}"""),
        web("clima_laspiedras_ne", "Maldonado, aeropuerto Las Piedras", "https://www.climaaovivo.com.br/ma/maldonado/maldonado-aeroporto-las-piedras-nordeste", Grupo.LIBRES)
            .copy(
                noche = Aclarado(1.05f, 1.15f, 1.35f, 0.95f, -0.09f, -0.035f, -0.05f),
                revelado = """{"grano":true,"cuadros":48,"ruido":0.014}""",
            ),
        Camara("radiomundo", "Plaza Independencia, Radiomundo", FuenteCamara.YOUTUBE, "UCuSw-epowLm6MF3hcWA3wqw", Grupo.LIBRES, noche = Aclarado(3f, 2.4f, 2.5f, 1.15f)),

        web("antel_2strc", "Pocitos desde Kibón", "https://anteltv.com.uy/play/2strc", Grupo.ANTEL)
            .copy(revelado = """{"neg":[0.01,0.02,0.045],"sat":1.05,"sube":3,"hasta":0.12,"meta":0.25,"cuadros":24,"ruido":0.014,"liso":0.015,"detalle":0.35}"""),
        web("antel_2sth7", "Arena de Pocitos", "https://anteltv.com.uy/play/2sth7", Grupo.ANTEL),
        web("antel_2st08", "Acal Náutico Club", "https://anteltv.com.uy/play/2st08", Grupo.ANTEL),
        web("antel_2sgqv", "Yacht Club, puerto del Buceo", "https://anteltv.com.uy/play/2sgqv", Grupo.ANTEL)
            .copy(revelado = """{"velo":0.8,"sat":1.1,"sube":2.6,"hasta":0.12,"meta":0.24,"cuadros":24,"ruido":0.014,"liso":0.015,"detalle":0.35}"""),
        web("antel_2st0y", "Club de Pescadores", "https://anteltv.com.uy/play/2st0y", Grupo.ANTEL),
        web("antel_2sss23t6", "La Estacada", "https://anteltv.com.uy/play/2sss23t6", Grupo.ANTEL),
        web("antel_2st01", "Intendencia", "https://anteltv.com.uy/play/2st01", Grupo.ANTEL),
        web("antel_2st0r", "Plaza del Entrevero", "https://anteltv.com.uy/play/2st0r", Grupo.ANTEL),
        web("antel_2sth3", "Plaza Independencia", "https://anteltv.com.uy/play/2sth3", Grupo.ANTEL),
        web("antel_2st0z", "Peatonal Sarandí", "https://anteltv.com.uy/play/2st0z", Grupo.ANTEL),
        web("antel_2sths", "Teatro Solís", "https://anteltv.com.uy/play/2sths", Grupo.ANTEL),
        web("antel_2sthl", "Mercado del Puerto", "https://anteltv.com.uy/play/2sthl", Grupo.ANTEL),
        web("antel_2st0t", "Mercado Agrícola", "https://anteltv.com.uy/play/2st0t", Grupo.ANTEL),
        web("antel_2sth2", "Pista de atletismo", "https://anteltv.com.uy/play/2sth2", Grupo.ANTEL),
        web("antel_2st0p", "Terminal Río Branco", "https://anteltv.com.uy/play/2st0p", Grupo.ANTEL),
        web("antel_2st06", "Palacio Legislativo", "https://anteltv.com.uy/play/2st06", Grupo.ANTEL),
        web("antel_2sthx", "Plaza 1.º de Mayo", "https://anteltv.com.uy/play/2sthx", Grupo.ANTEL),
        web("antel_2sthq", "Antel Arena", "https://anteltv.com.uy/play/2sthq", Grupo.ANTEL),
        web("antel_2sthw", "Torre de Antel, norte", "https://anteltv.com.uy/play/2sthw", Grupo.ANTEL),
        web("antel_2st0k", "Torre de Antel, sur", "https://anteltv.com.uy/play/2st0k", Grupo.ANTEL),
        web("antel_2sth4", "Torre de Antel, este", "https://anteltv.com.uy/play/2sth4", Grupo.ANTEL),
        web("antel_2sthc", "Torre de Antel, oeste", "https://anteltv.com.uy/play/2sthc", Grupo.ANTEL),
        web("antel_2sth9", "Paso Molino", "https://anteltv.com.uy/play/2sth9", Grupo.ANTEL),
        web("antel_2st0g", "Viaducto de Paso Molino", "https://anteltv.com.uy/play/2st0g", Grupo.ANTEL),
        web("antel_2sth5", "Parque de Minas", "https://anteltv.com.uy/play/2sth5", Grupo.ANTEL),
        web("antel_2st0n", "Casapueblo, Punta Ballena", "https://anteltv.com.uy/play/2st0n", Grupo.ANTEL),
        web("antel_2sppf", "Playa del Rivero, Punta del Diablo", "https://anteltv.com.uy/play/2sppf", Grupo.ANTEL),
    )

    /** Cada cuánto cambia. Más seguido, abrir páginas sin que nadie toque nada parece un robot y el sitio puede cerrar la cuenta. */
    const val SEGUNDOS = 90
    const val MINIMO = 60

    /** Lo elegido en Ajustes; lo que quedó guardado de cuando se podía cambiar cada 15 o 30 segundos pasa a [SEGUNDOS]. */
    fun segundos(p: SharedPreferences): Int = p.getInt(Prefs.CAMARAS_SEG, SEGUNDOS).takeIf { it >= MINIMO } ?: SEGUNDOS

    fun elegidas(p: SharedPreferences): List<Camara> {
        val no = p.getStringSet(Prefs.CAMARAS_APAGADAS, emptySet()).orEmpty()
        return TODAS.filter { it.id !in no }
    }

    /**
     * Bloqueante: la dirección del video para el reproductor. null si ahora no hay. Tira excepción sin red.
     * Las [FuenteCamara.WEB] no tienen: se ven en su página.
     */
    fun resolver(c: Camara): String? = when (c.fuente) {
        // Las apagadas de Canelones igual contestan la lista general; la de una calidad, no: tira excepción y se pasa a otra enseguida
        FuenteCamara.HLS -> c.url.also { bajar(it.replace(".m3u8", "-854x480.m3u8")) }
        FuenteCamara.IPCAM -> direccionIpcam(bajar(c.url))
        FuenteCamara.YOUTUBE -> YouTube.videoDeCamara(c.url)
        FuenteCamara.WEB -> null
    }

    /** Lee del reproductor de ipcamlive el servidor y el número del video de este momento. */
    internal fun direccionIpcam(html: String): String? {
        fun valor(n: String) = Regex("""var\s+$n\s*=\s*'([^']*)'""").find(html)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
        val servidor = valor("address") ?: return null
        val video = valor("streamid") ?: return null
        return "${servidor.trimEnd('/')}/streams/$video/stream.m3u8"
    }

    private fun bajar(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 8_000
            con.readTimeout = 8_000
            return con.inputStream.bufferedReader().use { it.readText() }
        } finally {
            con.disconnect()
        }
    }
}

/** Cómo terminó el intento de mostrar una cámara. */
enum class ResultadoCamara {
    LISTA, FALLO, PUBLICIDAD, SIN_SESION,
    /** El sitio anda, pero en lugar de la cámara pasa el cartel de "señal no disponible". */
    SIN_SENAL,
}

/**
 * El orden de las cámaras: al azar, sin repetir hasta haberlas pasado todas. La que falla o muestra
 * publicidad descansa un rato, y un sitio entero descansa si pide sesión o si falla varias veces seguidas.
 * Los tiempos llegan de afuera (en ms) para poder probarlo.
 */
class RondaCamaras(private val camaras: List<Camara>, private val azar: Random = Random.Default) {
    private val colas = HashMap<Grupo, ArrayDeque<Camara>>()
    private val descansaCamara = HashMap<String, Long>()
    private val descansaGrupo = HashMap<Grupo, Long>()
    private val fallosSeguidos = HashMap<Grupo, Int>()

    private fun puede(c: Camara, ahora: Long) =
        (descansaCamara[c.id] ?: 0L) <= ahora && (descansaGrupo[c.grupo] ?: 0L) <= ahora

    /**
     * La cámara siguiente, distinta de [actual], o null si ahora no hay ninguna otra disponible. Se alternan los
     * grupos: después de una de Antel va una sin cuenta, y al revés. Con la pantalla vacía va primero una que carga
     * enseguida, y después Antel. Si el que toca no tiene ninguna, sigue el otro. Dentro de cada grupo pasan todas antes de repetir.
     */
    fun siguiente(ahora: Long, actual: Camara? = null): Camara? {
        if (actual == null) delGrupo(Grupo.LIBRES, ahora, null) { it.fuente != FuenteCamara.WEB }?.let { return it }
        val orden = if (actual?.grupo == Grupo.ANTEL) listOf(Grupo.LIBRES, Grupo.ANTEL) else listOf(Grupo.ANTEL, Grupo.LIBRES)
        return orden.firstNotNullOfOrNull { delGrupo(it, ahora, actual) }
    }

    private fun delGrupo(g: Grupo, ahora: Long, actual: Camara?, sirve: (Camara) -> Boolean = { true }): Camara? {
        val cola = colas.getOrPut(g) { ArrayDeque() }
        fun sacar() = cola.indexOfFirst { it.id != actual?.id && sirve(it) && puede(it, ahora) }.takeIf { it >= 0 }?.let { cola.removeAt(it) }
        sacar()?.let { return it }
        cola.clear()
        cola.addAll(camaras.filter { it.grupo == g }.shuffled(azar))
        return sacar()
    }

    /** El sitio volvió a andar (se renovó su sesión): deja de descansar. */
    fun despertar(g: Grupo) {
        descansaGrupo.remove(g)
        fallosSeguidos[g] = 0
    }

    fun anotar(c: Camara, r: ResultadoCamara, ahora: Long) {
        when (r) {
            ResultadoCamara.LISTA -> fallosSeguidos[c.grupo] = 0
            ResultadoCamara.PUBLICIDAD -> descansaCamara[c.id] = ahora + DESCANSO_PUBLICIDAD_MS
            ResultadoCamara.SIN_SENAL -> descansaCamara[c.id] = ahora + DESCANSO_SIN_SENAL_MS
            ResultadoCamara.SIN_SESION -> descansaGrupo[c.grupo] = ahora + DESCANSO_SIN_SESION_MS
            ResultadoCamara.FALLO -> {
                descansaCamara[c.id] = ahora + DESCANSO_MS
                val n = (fallosSeguidos[c.grupo] ?: 0) + 1
                fallosSeguidos[c.grupo] = n
                // Las libres son de sitios distintos: que falle una no dice nada de las otras
                if (n >= 3 && c.grupo != Grupo.LIBRES) {
                    descansaGrupo[c.grupo] = ahora + DESCANSO_MS
                    fallosSeguidos[c.grupo] = 0
                }
            }
        }
    }

    companion object {
        const val DESCANSO_MS = 10 * 60_000L
        const val DESCANSO_PUBLICIDAD_MS = 20 * 60_000L
        const val DESCANSO_SIN_SENAL_MS = 60 * 60_000L
        /** Hasta que el usuario entre no cambia nada, y al volver de Ajustes la ronda empieza de cero. */
        const val DESCANSO_SIN_SESION_MS = 60 * 60_000L
    }
}
