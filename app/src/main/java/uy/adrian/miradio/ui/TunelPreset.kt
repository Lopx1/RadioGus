package uy.adrian.miradio.ui

/*
 * Retoque general de los presets del Túnel (texto .milk) antes de pasárselos a projectM: que avance hacia
 * adelante todo el tiempo. El zoom nunca baja de un mínimo (siempre se acerca al centro, sin parar) y, con los
 * golpes de graves, avanza un poco más. Se agrega al final de las ecuaciones por cuadro, así pisa lo que el preset
 * decida sobre el zoom.
 * (El paseo del punto de fuga por la pantalla, para no quemar la tele, no se hace acá sino en tunel_jni.cpp.)
 */

private const val ZOOM_MINIMO = 1.004
private const val ZOOM_GOLPE = 0.004

/** La línea de ecuaciones por cuadro que se agrega, con su número. Empieza con ";" por si la anterior quedó sin cerrar. */
internal fun ecuacionDeAvance(numero: Int): String =
    "per_frame_$numero=; zoom = max(zoom, $ZOOM_MINIMO) + $ZOOM_GOLPE*min(1, max(0, bass - 0.9));"

/** Devuelve [preset] con el avance siempre hacia adelante agregado al final de sus ecuaciones por cuadro. */
internal fun conAvanceAdelante(preset: String): String {
    val salto = if (preset.contains("\r\n")) "\r\n" else "\n"
    val ultimo = Regex("(?m)^per_frame_(\\d+)=").findAll(preset).maxOfOrNull { it.groupValues[1].toInt() } ?: 0
    val base = if (preset.endsWith("\n")) preset else preset + salto
    return base + ecuacionDeAvance(ultimo + 1) + salto
}
