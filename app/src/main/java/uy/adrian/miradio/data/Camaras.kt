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
    LINEUP("Lineup", "https://lineup.surf/es"),
}

data class Camara(val id: String, val nombre: String, val fuente: FuenteCamara, val url: String, val grupo: Grupo)

/** Cámaras en vivo que sus dueños publican, gratis o gratis con cuenta. Nada pago, ni fotos quietas, ni SkylineWebcams (trae publicidad). */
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

    const val SEGUNDOS = 30

    fun elegidas(p: SharedPreferences): List<Camara> {
        val no = p.getStringSet(Prefs.CAMARAS_APAGADAS, emptySet()).orEmpty()
        return TODAS.filter { it.id !in no }
    }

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
enum class ResultadoCamara { LISTA, FALLO, PUBLICIDAD, SIN_SESION }

/**
 * El orden de las cámaras: al azar, sin repetir hasta haberlas pasado todas. La que falla o muestra
 * publicidad descansa un rato, y un sitio entero descansa si pide sesión o si falla varias veces seguidas.
 * Los tiempos llegan de afuera (en ms) para poder probarlo.
 */
class RondaCamaras(private val camaras: List<Camara>, private val azar: Random = Random.Default) {
    private val cola = ArrayDeque<Camara>()
    private val descansaCamara = HashMap<String, Long>()
    private val descansaGrupo = HashMap<Grupo, Long>()
    private val fallosSeguidos = HashMap<Grupo, Int>()

    private fun puede(c: Camara, ahora: Long) =
        (descansaCamara[c.id] ?: 0L) <= ahora && (descansaGrupo[c.grupo] ?: 0L) <= ahora

    /**
     * La cámara siguiente, distinta de [actual], o null si ahora no hay ninguna otra disponible. Sin [actual]
     * (pantalla vacía) van primero las que no necesitan abrir una página, que cargan enseguida.
     */
    fun siguiente(ahora: Long, actual: Camara? = null): Camara? {
        if (actual == null) {
            camaras.filter { it.fuente != FuenteCamara.WEB && puede(it, ahora) }.randomOrNull(azar)?.let { rapida ->
                cola.removeAll { it.id == rapida.id }
                return rapida
            }
        }
        repeat(2) {
            val i = cola.indexOfFirst { it.id != actual?.id && puede(it, ahora) }
            if (i >= 0) return cola.removeAt(i)
            cola.clear()
            cola.addAll(camaras.shuffled(azar))
        }
        return cola.indexOfFirst { it.id != actual?.id && puede(it, ahora) }.takeIf { it >= 0 }?.let { cola.removeAt(it) }
    }

    fun anotar(c: Camara, r: ResultadoCamara, ahora: Long) {
        when (r) {
            ResultadoCamara.LISTA -> fallosSeguidos[c.grupo] = 0
            ResultadoCamara.PUBLICIDAD -> descansaCamara[c.id] = ahora + DESCANSO_PUBLICIDAD_MS
            ResultadoCamara.SIN_SESION -> descansaGrupo[c.grupo] = ahora + DESCANSO_MS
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
    }
}
