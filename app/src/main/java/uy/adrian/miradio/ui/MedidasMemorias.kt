package uy.adrian.miradio.ui

/*
 * Medidas de las memorias (todo en dp, sin Android, así se prueba en MedidasMemoriasTest).
 * Lo que importa: con el tamaño de letra al máximo el contenido NUNCA se sale de su celda ni se encima.
 */

/** Número más chico (dp) que todavía se lee; por debajo se prefieren menos memorias por fila. */
const val NUMERO_MIN_LEGIBLE = 11f

/** Alto de línea de los dígitos de segmentos, como múltiplo de su tamaño (se fija en el Text para que sea previsible). */
const val ALTO_LINEA_NUMERO = 1.1f

class MedidasMemorias(
    val porFila: Int,
    val filas: Int,
    val ancho: Float,
    val alto: Float,
    val hayNombre: Boolean,
    /** Tamaño del número de frecuencia, ya con la letra del usuario y topado para que entre en la celda. */
    val numero: Float,
    /** Tamaño del nombre chico de abajo (solo si [hayNombre]). */
    val nombre: Float,
    /** Tamaño del nombre cuando es lo único que se muestra (radios de lista, hasta 2 renglones). */
    val nombreLista: Float,
)

private class Grilla(val porFila: Int, val filas: Int, val ancho: Float, val alto: Float, val hayNombre: Boolean, val numero: Float)

private fun grilla(total: Pair<Float, Float>, espacio: Float, porFila: Int, filas: Int): Grilla {
    val an = (total.first - espacio * (porFila - 1)) / porFila
    val al = (total.second - espacio * (filas - 1)) / filas
    val conNombre = al > 56f
    // Lo importante es el número; el nombre va chiquito abajo
    return Grilla(porFila, filas, an, al, conNombre, minOf(an / 4.0f, al * (if (conNombre) 0.55f else 0.7f)))
}

fun medidasMemorias(
    anchoTotal: Float,
    altoTotal: Float,
    escalaNumero: Float,
    escalaNombre: Float,
    espacio: Float = 5f,
): MedidasMemorias {
    val medida = anchoTotal to altoTotal
    // Según la forma de la caja: 6 en fila si es bien ancha y baja, 3 arriba y 3 abajo si es más cuadrada
    // (o 3 en fila si no da el alto). Gana la que deja el número más grande.
    var g = listOf(grilla(medida, espacio, 6, 1), grilla(medida, espacio, 3, 2), grilla(medida, espacio, 3, 1))
        .maxWith(compareBy<Grilla> { it.numero }.thenBy { it.porFila * it.filas })
    if (g.numero < NUMERO_MIN_LEGIBLE) {
        // Bloque muy chico: menos memorias pero legibles (la primera que alcance; si ninguna, la de número más grande)
        val chicas = listOf(grilla(medida, espacio, 2, 1), grilla(medida, espacio, 1, 1))
        g = chicas.firstOrNull { it.numero >= NUMERO_MIN_LEGIBLE } ?: (chicas + g).maxBy { it.numero }
    }
    val nombreBase = minOf(g.ancho / 9f, g.alto * 0.12f)
    val reservaNombre = if (g.hayNombre) nombreBase * 1.2f + 2f else 0f
    // El número nunca pasa del ancho de la celda (4 dígitos) ni del alto que deja el nombre
    val numeroTope = minOf(g.ancho / 4.0f, (g.alto - reservaNombre - 2f) / ALTO_LINEA_NUMERO).coerceAtLeast(6f)
    val numero = minOf(g.numero * escalaNumero, numeroTope)
    val nombre = (nombreBase * escalaNombre)
        .coerceAtMost((g.alto - numero * ALTO_LINEA_NUMERO - 2f) / 1.2f)
        .coerceAtLeast(0f)
    val hayNombre = g.hayNombre && nombre >= 6f
    // Dos renglones de alto 1,15 veces la letra tienen que entrar en la celda
    val nombreLista = minOf(nombreBase * escalaNombre * 1.4f, (g.alto - 4f) / 2.3f).coerceAtLeast(6f)
    return MedidasMemorias(g.porFila, g.filas, g.ancho, g.alto, hayNombre, numero, nombre, nombreLista)
}
