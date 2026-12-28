package uy.adrian.miradio.data

import android.content.SharedPreferences
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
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
    LINEUP("Lineup", "https://lineup.surf/es"),
}

/** [filtro]: corrección de color (filtro de CSS) para las que se ven lavadas; solo en las [FuenteCamara.WEB]. */
data class Camara(val id: String, val nombre: String, val fuente: FuenteCamara, val url: String, val grupo: Grupo, val filtro: String? = null)

/** Cámaras en vivo que sus dueños publican, gratis o gratis con cuenta. Nada pago, ni fotos quietas. */
object Camaras {
    private fun canelones(n: String, nombre: String) =
        Camara("canelones_$n", nombre, FuenteCamara.HLS, "https://camaras.imcanelones.gub.uy/camaras/cam$n.m3u8", Grupo.LIBRES)

    private fun web(id: String, nombre: String, url: String, grupo: Grupo) = Camara(id, nombre, FuenteCamara.WEB, url, grupo)

    val TODAS: List<Camara> = listOf(
        canelones("03", "Villa Argentina"),
        canelones("05", "Parque del Plata, arroyo Solís Chico"),
        canelones("06", "La Floresta, Prefectura"),
        canelones("07", "La Floresta, puente"),
        Camara(
            "tcp", "Puerto de Montevideo", FuenteCamara.IPCAM,
            "https://g2.ipcamlive.com/player/player.php?alias=669fb4b4675c1&autoplay=1&mute=1", Grupo.LIBRES,
        ),
        Camara(
            "skyline_lamano", "Punta del Este, La Mano", FuenteCamara.WEB,
            "https://www.skylinewebcams.com/es/webcam/uruguay/maldonado/punta-del-este/punta-del-este-uruguay.html", Grupo.LIBRES,
            filtro = "brightness(1.14) contrast(1.2) saturate(1.3)",
        ),
        Camara("radiomundo", "Plaza Independencia, Radiomundo", FuenteCamara.YOUTUBE, "UCuSw-epowLm6MF3hcWA3wqw", Grupo.LIBRES),

        web("antel_2strc", "Pocitos desde Kibón", "https://anteltv.com.uy/play/2strc", Grupo.ANTEL),
        web("antel_2sth7", "Arena de Pocitos", "https://anteltv.com.uy/play/2sth7", Grupo.ANTEL),
        web("antel_2st08", "Acal Náutico Club", "https://anteltv.com.uy/play/2st08", Grupo.ANTEL),
        web("antel_2sgqv", "Yacht Club, puerto del Buceo", "https://anteltv.com.uy/play/2sgqv", Grupo.ANTEL),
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

        web("lineup_53", "Malvín", "https://lineup.surf/es/spots/uruguay/montevideo/montevideo/malvin-nuevo/playa-malvin-53", Grupo.LINEUP),
        web("lineup_70", "El Pinar", "https://lineup.surf/es/spots/uruguay/canelones/el-pinar/el-pinar-70", Grupo.LINEUP),
        web("lineup_67", "Neptunia, arroyo Pando", "https://lineup.surf/es/spots/uruguay/canelones/neptunia/arroyo-pando-67", Grupo.LINEUP),
        web("lineup_1", "Atlántida, playa Brava", "https://lineup.surf/es/spots/uruguay/canelones/atlantida/playa-brava-1", Grupo.LINEUP),
        web("lineup_6", "Cuchilla Alta", "https://lineup.surf/es/spots/uruguay/canelones/cuchilla-alta/cuchilla-alta-6", Grupo.LINEUP),
        web("lineup_17", "Punta Colorada", "https://lineup.surf/es/spots/uruguay/maldonado/punta-colorada/punta-colorada-17", Grupo.LINEUP),
        web("lineup_20", "Punta Ballena, Punta del Chileno", "https://lineup.surf/es/spots/uruguay/maldonado/punta-ballena/punta-del-chileno-20", Grupo.LINEUP),
        web("lineup_23", "Punta del Este, El Emir", "https://lineup.surf/es/spots/uruguay/maldonado/punta-del-este/el-emir-23", Grupo.LINEUP),
        web("lineup_25", "Punta del Este, Los Dedos", "https://lineup.surf/es/spots/uruguay/maldonado/punta-del-este/los-dedos-25", Grupo.LINEUP),
        web("lineup_73", "Punta del Este, skatepark", "https://lineup.surf/es/spots/uruguay/maldonado/punta-del-este/los-dedos/skatepark-73", Grupo.LINEUP),
        web("lineup_76", "Punta del Este, La Olla", "https://lineup.surf/es/spots/uruguay/maldonado/punta-del-este/la-olla-76", Grupo.LINEUP),
        web("lineup_47", "La Paloma, La Aguada", "https://lineup.surf/es/spots/uruguay/rocha/la-paloma/la-aguada-47", Grupo.LINEUP),
        web("lineup_37", "Punta del Diablo, La Viuda", "https://lineup.surf/es/spots/uruguay/rocha/punta-del-diablo/la-viuda-37", Grupo.LINEUP),
        web("lineup_51", "Punta del Diablo, Los Pescadores", "https://lineup.surf/es/spots/uruguay/rocha/punta-del-diablo/los-pescadores-51", Grupo.LINEUP),
    )

    /** Cada cuánto cambia. Más seguido, abrir páginas sin que nadie toque nada parece un robot y el sitio puede cerrar la cuenta. */
    const val SEGUNDOS = 90
    const val MINIMO = 60

    /** Lo elegido en Ajustes; lo que quedó guardado de cuando se podía cambiar cada 15 o 30 segundos pasa a [SEGUNDOS]. */
    fun segundos(p: SharedPreferences): Int = p.getInt(Prefs.CAMARAS_SEG, SEGUNDOS).takeIf { it >= MINIMO } ?: SEGUNDOS

    /** De 1 a 8 de la mañana Lineup no se usa: nadie mira, y abrir páginas toda la noche es lo que hace un robot. */
    fun horaDeLineup(hora: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean = hora !in 1..7

    fun elegidas(p: SharedPreferences): List<Camara> {
        val no = p.getStringSet(Prefs.CAMARAS_APAGADAS, emptySet()).orEmpty()
        val lineup = lineupElegidas(p)
        return TODAS.filter { if (it.grupo == Grupo.LINEUP) it.id in lineup else it.id !in no }
    }

    /** De Lineup se ven pocas, para no cargarle el sitio: hasta [MAX_LINEUP], a elección. */
    const val MAX_LINEUP = 3
    internal val LINEUP_DE_ENTRADA = setOf("lineup_53", "lineup_23", "lineup_76")

    fun lineupElegidas(p: SharedPreferences): Set<String> = p.getStringSet(Prefs.CAMARAS_LINEUP, null).let(::soloLineup)

    internal fun soloLineup(guardadas: Set<String>?): Set<String> =
        TODAS.filter { it.grupo == Grupo.LINEUP && it.id in (guardadas ?: LINEUP_DE_ENTRADA) }.take(MAX_LINEUP).map { it.id }.toSet()

    /**
     * Bloqueante: la dirección del video para el reproductor. null si ahora no hay. Tira excepción sin red.
     * Las [FuenteCamara.WEB] no tienen: se ven en su página.
     */
    fun resolver(c: Camara): String? = when (c.fuente) {
        FuenteCamara.HLS -> c.url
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
 *
 * Lineup va aparte, para no cargarle el sitio: una sola cada [CADA_LINEUP_MS], nunca dos seguidas y solo si
 * [horaDeLineup]. [ultimaLineup]: cuándo se abrió la última, para que valga aunque la ronda empiece de nuevo.
 */
class RondaCamaras(
    private val camaras: List<Camara>,
    private val azar: Random = Random.Default,
    var ultimaLineup: Long? = null,
    private val horaDeLineup: () -> Boolean = { true },
) {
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
     * Cuando ya pasó su tiempo, en el lugar que sigue va una de Lineup; con la pantalla vacía, solo si no hay otra.
     */
    fun siguiente(ahora: Long, actual: Camara? = null): Camara? {
        if (actual == null) delGrupo(Grupo.LIBRES, ahora, null) { it.fuente != FuenteCamara.WEB }?.let { return it }
        val otras = if (actual?.grupo == Grupo.ANTEL) listOf(Grupo.LIBRES, Grupo.ANTEL) else listOf(Grupo.ANTEL, Grupo.LIBRES)
        val orden = when {
            !tocaLineup(ahora, actual) -> otras
            actual == null -> otras + Grupo.LINEUP
            else -> listOf(Grupo.LINEUP) + otras
        }
        return orden.firstNotNullOfOrNull { delGrupo(it, ahora, actual) }?.also { if (it.grupo == Grupo.LINEUP) ultimaLineup = ahora }
    }

    private fun tocaLineup(ahora: Long, actual: Camara?) =
        actual?.grupo != Grupo.LINEUP && horaDeLineup() && (ultimaLineup?.let { ahora - it >= CADA_LINEUP_MS } ?: true)

    private fun delGrupo(g: Grupo, ahora: Long, actual: Camara?, sirve: (Camara) -> Boolean = { true }): Camara? {
        val cola = colas.getOrPut(g) { ArrayDeque() }
        fun sacar() = cola.indexOfFirst { it.id != actual?.id && sirve(it) && puede(it, ahora) }.takeIf { it >= 0 }?.let { cola.removeAt(it) }
        sacar()?.let { return it }
        cola.clear()
        cola.addAll(camaras.filter { it.grupo == g }.shuffled(azar))
        return sacar()
    }

    fun anotar(c: Camara, r: ResultadoCamara, ahora: Long) {
        when (r) {
            ResultadoCamara.LISTA -> fallosSeguidos[c.grupo] = 0
            ResultadoCamara.PUBLICIDAD -> descansaCamara[c.id] = ahora + DESCANSO_PUBLICIDAD_MS
            ResultadoCamara.SIN_SENAL -> descansaCamara[c.id] = ahora + DESCANSO_SIN_SENAL_MS
            ResultadoCamara.SIN_SESION -> descansaGrupo[c.grupo] = ahora + descansoDelSitio(c.grupo)
            ResultadoCamara.FALLO -> {
                descansaCamara[c.id] = ahora + DESCANSO_MS
                val n = (fallosSeguidos[c.grupo] ?: 0) + 1
                fallosSeguidos[c.grupo] = n
                // Las libres son de sitios distintos: que falle una no dice nada de las otras
                if (n >= (if (c.grupo == Grupo.LINEUP) 2 else 3) && c.grupo != Grupo.LIBRES) {
                    descansaGrupo[c.grupo] = ahora + descansoDelSitio(c.grupo)
                    fallosSeguidos[c.grupo] = 0
                }
            }
        }
    }

    // Lineup no avisa que falta la cuenta: si no da video, no se insiste
    private fun descansoDelSitio(g: Grupo) = if (g == Grupo.LINEUP) DESCANSO_LINEUP_MS else DESCANSO_MS

    companion object {
        const val DESCANSO_MS = 10 * 60_000L
        const val DESCANSO_PUBLICIDAD_MS = 20 * 60_000L
        const val DESCANSO_SIN_SENAL_MS = 60 * 60_000L
        const val CADA_LINEUP_MS = 9 * 60_000L
        const val DESCANSO_LINEUP_MS = 3 * 60 * 60_000L
    }
}
