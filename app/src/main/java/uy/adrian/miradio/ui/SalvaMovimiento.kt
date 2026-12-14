package uy.adrian.miradio.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Un punto de recorrido: cuánto correr el contenido desde su esquina de arriba a la izquierda (mismas unidades que el espacio libre). */
data class Punto(val x: Float, val y: Float)

/** Períodos (segundos) del recorrido tipo Lissajous: distintos en x e y y sin relación entera, así el dibujo nunca se repite igual. */
const val SALVA_PERIODO_X = 277.0
const val SALVA_PERIODO_Y = 193.0

/** Cada cuántos segundos se reacomodan los bloques en el modo "movimiento". */
const val SALVA_REACOMODO_SEG = 300L

/**
 * Posición del contenido en el instante [t] (segundos) siguiendo una curva continua de Lissajous
 * sobre el espacio libre ([libreX] x [libreY]): siempre queda entre 0 y el espacio libre.
 */
fun posicionLissajous(
    t: Double, libreX: Float, libreY: Float,
    periodoX: Double = SALVA_PERIODO_X, periodoY: Double = SALVA_PERIODO_Y,
    faseX: Double = 0.0, faseY: Double = 1.3,
): Punto {
    val u = 0.5 + 0.5 * sin(2 * PI * t / periodoX + faseX)
    val v = 0.5 + 0.5 * sin(2 * PI * t / periodoY + faseY)
    return Punto((u * libreX.coerceAtLeast(0f)).toFloat(), (v * libreY.coerceAtLeast(0f)).toFloat())
}

/** Onda triangular: sube de 0 a [largo] y vuelve, sin saltos (para rebotar contra los bordes). */
fun triangular(pos: Double, largo: Double): Double {
    if (largo <= 0.0) return 0.0
    val m = ((pos % (2 * largo)) + 2 * largo) % (2 * largo)
    return if (m <= largo) m else 2 * largo - m
}

/**
 * Rebote como el logo de los DVD: avanza en diagonal a [velocidad] (por segundo, en las unidades del
 * espacio libre) y rebota contra los bordes del espacio libre ([libreX] x [libreY]). El ángulo es
 * respecto de la horizontal; [inicioX] e [inicioY] (0..1) dicen dónde está en t = 0.
 */
fun reboteDvd(
    t: Double, libreX: Float, libreY: Float, velocidad: Float,
    anguloGrados: Float = 35f, inicioX: Float = 0.3f, inicioY: Float = 0.6f,
): Punto {
    val a = anguloGrados * PI / 180.0
    val lx = libreX.coerceAtLeast(0f).toDouble()
    val ly = libreY.coerceAtLeast(0f).toDouble()
    val x = triangular(inicioX * lx + velocidad * cos(a) * t, lx)
    val y = triangular(inicioY * ly + velocidad * sin(a) * t, ly)
    return Punto(x.toFloat(), y.toFloat())
}

/** Número de reacomodo (0, 1, 2...) que toca a los [t] segundos desde que apareció el salvapantallas. */
fun numeroDeReacomodo(t: Double, cadaSeg: Long = SALVA_REACOMODO_SEG): Int =
    if (t <= 0.0) 0 else (t / cadaSeg).toInt()

enum class Recorrido { LISSAJOUS, REBOTE }

/**
 * Hace que el contenido ocupe lo que mida y se pasee por toda la caja que le da el padre, siguiendo
 * [recorrido]. [tiempo] (segundos) se lee solo al dibujar, así que no recompone nada por cuadro.
 */
fun Modifier.recorrer(recorrido: Recorrido, tiempo: () -> Double, velocidadDp: Float = 20f): Modifier =
    layout { medible, restricciones ->
        val p = medible.measure(restricciones.copy(minWidth = 0, minHeight = 0))
        layout(restricciones.maxWidth, restricciones.maxHeight) {
            p.placeWithLayer(0, 0) {
                val libreX = (restricciones.maxWidth - p.width).coerceAtLeast(0).toFloat()
                val libreY = (restricciones.maxHeight - p.height).coerceAtLeast(0).toFloat()
                val punto = when (recorrido) {
                    Recorrido.LISSAJOUS -> posicionLissajous(tiempo(), libreX, libreY)
                    Recorrido.REBOTE -> reboteDvd(tiempo(), libreX, libreY, velocidadDp * density)
                }
                translationX = punto.x
                translationY = punto.y
            }
        }
    }
