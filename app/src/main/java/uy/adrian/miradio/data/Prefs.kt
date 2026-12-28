package uy.adrian.miradio.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Todo lo que se guarda en el teléfono. La app y el servicio de audio leen de acá. */
object Prefs {
    const val CALIDAD = "calidad"
    const val FAVORITOS = "favoritos"
    const val ULTIMA = "ultima"
    const val BANDA = "banda"
    const val PAIS_CODIGO = "pais_codigo"
    const val PAIS_NOMBRE = "pais_nombre"
    const val EQ_ACTIVO = "eq_activo"
    const val EQ_NIVELES = "eq_niveles"
    /** Nombre del preset del ecualizador elegido ("Plano", "Personalizado" o uno propio). */
    const val EQ_PRESET_NOMBRE = "eq_preset_nombre"
    const val EQ_INFO = "eq_info"
    const val BASS = "bass"
    const val APAGAR_EN = "apagar_en"
    /** Minutos elegidos para el apagado automático (0 = no). */
    const val APAGAR_MIN = "apagar_min"
    const val ULTIMA_ACTUALIZACION = "ultima_actualizacion"
    /** Hora de la última consulta de versión nueva de la app (para no preguntar más de una vez cada 12 h). */
    const val VERSION_CONSULTADA = "version_consultada"
    /** Última versión nueva encontrada, en JSON (para seguir avisando entre consultas). */
    const val VERSION_NUEVA = "version_nueva"
    /** Estática al mover el dial y al saltar con ‹ › (de entrada, sí). */
    const val SINTONIA_SONIDO = "sintonia_sonido"
    /** Vibración cortita al pasar por una radio arrastrando el dial (de entrada, sí). */
    const val SINTONIA_VIBRAR = "sintonia_vibrar"
    /** Volumen parejo entre radios (de entrada, sí). */
    const val VOLUMEN_PAREJO = "volumen_parejo"
    /** Si se corta la señal: estática suave y reintento solo (de entrada, sí). */
    const val NO_QUEDAR_MUDA = "no_quedar_muda"
    /** Modo voz: realza las voces (de entrada, no). */
    const val MODO_VOZ = "modo_voz"
    /** Arrancar sola al conectar el Bluetooth del auto o el cargador (de entrada, no). */
    const val ARRANQUE_SOLO = "arranque_solo"
    /** Pantalla siempre prendida mientras suena (de entrada, no). */
    const val PANTALLA_PRENDIDA = "pantalla_prendida"
    /** Modo noche: pantalla más oscura de noche (de entrada, no). */
    const val MODO_NOCHE = "modo_noche"
    /** Cómo se ven las perillas de sintonía y volumen: "METAL" (de entrada) o "CLASICA". */
    const val TIPO_PERILLA = "tipo_perilla"
    /** Últimas radios que sonaron (hasta 10, la más reciente primero), mismo formato JSON que favoritos. */
    const val HISTORIAL = "historial"
    /** Estado de las radios: JSON {id: {"a": anda, "t": cuándo}}. Lo maneja Salud. */
    const val SALUD = "salud"
    /** Revisar si las radios andan al abrir y cada 10 min con la app a la vista (de entrada, sí). */
    const val REVISAR_RADIOS = "revisar_radios"
    /** Datos gastados por la app: mes de la cuenta ("aaaa-mm"). Lo maneja Consumo. */
    const val CONSUMO_MES = "consumo_mes"
    /** Última lectura de bytes (bajados + subidos) de la app; -1 = todavía no se leyó. */
    const val CONSUMO_ULTIMA = "consumo_ultima"
    /** Bytes gastados en el mes, en cualquier red. */
    const val CONSUMO_TOTAL = "consumo_total"
    /** Bytes gastados en el mes con red medida (datos móviles). */
    const val CONSUMO_MEDIDOS = "consumo_medidos"
    /** Avisar en el visor a partir de estos MB con datos móviles en el mes (de entrada 500; 0 = nunca). */
    const val CONSUMO_AVISO_MB = "consumo_aviso_mb"

    /** Radio flotante: recuadro con la hora y lo que suena sobre otras apps, como Waze o Maps (de entrada, sí). */
    const val FLOTANTE = "flotante"
    /** Vieja: cuándo aparece la pantalla grande ("siempre", "tele" o "nunca"). Solo se lee para migrar a [SALVAPANTALLAS]. */
    const val PANTALLA_GRANDE = "pantalla_grande"
    /** Salvapantallas: "no", "si" (corrimiento chico) o "movimiento" (de entrada; recorre toda la pantalla). */
    const val SALVAPANTALLAS = "salvapantallas"
    /** Estilo del salvapantallas: "clasica" (de entrada), "tunel", "ondas", "circulo", "reloj", "noche" o "camaras". */
    const val SALVA_ESTILO = "salva_estilo"
    /** Cámaras que no se quieren ver en el salvapantallas (ids de [Camaras.TODAS]). */
    const val CAMARAS_APAGADAS = "camaras_apagadas"
    /** Las de Lineup, al revés: las que sí se ven, hasta [Camaras.MAX_LINEUP]. */
    const val CAMARAS_LINEUP = "camaras_lineup"
    /** Cada cuántos segundos pasa a la cámara siguiente. */
    const val CAMARAS_SEG = "camaras_seg"
    /** Segundos sin tocar nada hasta que aparece la pantalla grande: 20 (de entrada), 60 o 180. */
    const val PANTALLA_GRANDE_SEG = "pantalla_grande_seg"
    /** Clima en la pantalla grande (de entrada, sí). */
    const val CLIMA_MOSTRAR = "clima_mostrar"
    /** Ciudad elegida para el clima ("" = la del teléfono) y sus coordenadas. */
    const val CLIMA_CIUDAD = "clima_ciudad"
    const val CLIMA_LAT = "clima_lat"
    const val CLIMA_LON = "clima_lon"
    /** Último clima bajado, en JSON (lo maneja Clima). */
    const val CLIMA_CACHE = "clima_cache"
    /** Ya se explicó el permiso de la radio flotante (se pregunta una sola vez). */
    const val FLOTANTE_PREGUNTADO = "flotante_preguntado"
    /** Cuáles fueron las últimas novedades que se mostraron (Novedades.ID). */
    const val NOVEDADES_VISTAS = "novedades_vistas"
    /** Posición del recuadro flotante en píxeles, esquina de arriba a la izquierda (-1 = la de fábrica). */
    const val FLOTANTE_X = "flotante_x"
    const val FLOTANTE_Y = "flotante_y"

    /** El visor muestra la velocidad del auto (km/h, por GPS) en lugar de la frecuencia (de entrada, no). */
    const val VISOR_VELOCIDAD = "visor_velocidad"
    /** Volumen según la velocidad: sube un poco en ruta y baja al frenar (de entrada, no). */
    const val VOLUMEN_VELOCIDAD = "volumen_velocidad"

    /** Canales de YouTube guardados (banda YT), en orden, mismo formato JSON que favoritos. */
    const val CANALES = "canales"
    /** Radios propias agregadas por enlace (banda WEB), mismo formato JSON que favoritos. */
    const val PROPIAS = "propias"

    /** Modo del salvapantallas ya resuelto (con la migración de la pref vieja); de fábrica depende de si es la tele. */
    fun leerSalvapantallas(p: SharedPreferences, esTele: Boolean): String =
        modoSalvapantallas(p.getString(SALVAPANTALLAS, null), p.getString(PANTALLA_GRANDE, null), esTele)

    fun of(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("mi_radio", Context.MODE_PRIVATE)

    /**
     * Lista de emisoras en JSON. Una entrada rota se salta sola (no se pierden las demás); si el
     * texto entero no es una lista, vacía.
     */
    fun parsearEmisoras(texto: String?): List<Emisora> {
        val arr = runCatching { JSONArray(texto ?: "[]") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { Emisora.fromJson(arr.getJSONObject(i)) }.getOrNull()
        }
    }

    fun leerFavoritos(p: SharedPreferences): List<Emisora> = parsearEmisoras(p.getString(FAVORITOS, "[]"))

    fun guardarFavoritos(p: SharedPreferences, lista: List<Emisora>) {
        val arr = JSONArray().apply { lista.forEach { put(it.toJson()) } }
        p.edit().putString(FAVORITOS, arr.toString()).apply()
    }

    /** Lee una lista de emisoras guardada como JSON en [clave] (vacía si no hay o está rota). */
    fun leerLista(p: SharedPreferences, clave: String): List<Emisora> = parsearEmisoras(p.getString(clave, "[]"))

    fun guardarLista(p: SharedPreferences, clave: String, lista: List<Emisora>) {
        val arr = JSONArray().apply { lista.forEach { put(it.toJson()) } }
        p.edit().putString(clave, arr.toString()).apply()
    }

    fun leerHistorial(p: SharedPreferences): List<Emisora> = parsearEmisoras(p.getString(HISTORIAL, "[]"))

    fun guardarHistorial(p: SharedPreferences, lista: List<Emisora>) {
        val arr = JSONArray().apply { lista.forEach { put(it.toJson()) } }
        p.edit().putString(HISTORIAL, arr.toString()).apply()
    }

    fun leerUltima(p: SharedPreferences): Emisora? = runCatching {
        p.getString(ULTIMA, null)?.let { Emisora.fromJson(JSONObject(it)) }
    }.getOrNull()

    fun guardarUltima(p: SharedPreferences, e: Emisora) {
        p.edit().putString(ULTIMA, e.toJson().toString()).apply()
    }

    /** Niveles del ecualizador en milibeles, uno por banda. */
    fun nivelesEq(p: SharedPreferences): List<Int> =
        p.getString(EQ_NIVELES, "").orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }

    fun guardarNivelesEq(p: SharedPreferences, niveles: List<Int>) {
        p.edit().putString(EQ_NIVELES, niveles.joinToString(",")).apply()
    }
}

/**
 * Modo del salvapantallas: [nuevo] es la pref nueva (null si nunca se eligió) y [viejo] la de antes
 * ("siempre", "tele" o "nunca"). Sin elección nueva: "nunca" pasa a "no"; si no, de fábrica es "movimiento"
 * en la tele (anti quemado) y "si" (quieto) en el teléfono.
 */
fun modoSalvapantallas(nuevo: String?, viejo: String?, esTele: Boolean = true): String =
    if (nuevo == "no" || nuevo == "si" || nuevo == "movimiento") nuevo
    else if (viejo == "nunca") "no"
    else if (esTele) "movimiento"
    else "si"

/** Estilo del salvapantallas válido: lo desconocido o vacío es la radio clásica. */
fun estiloSalvapantallas(valor: String?): String =
    if (valor == "tunel" || valor == "ondas" || valor == "circulo" || valor == "reloj" || valor == "noche" || valor == "camaras") valor else "clasica"
