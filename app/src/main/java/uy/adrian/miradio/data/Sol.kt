package uy.adrian.miradio.data

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Si a esa hora ([ms] desde 1970) ya es de noche en Montevideo: el sol, 4 grados o más debajo del horizonte. */
internal fun esDeNocheEnMontevideo(ms: Long): Boolean = alturaDelSolEnMontevideo(ms) < -4

/** De 0 (hay luz) a 1 (noche cerrada), de a poco, para que el revelado de noche no entre de golpe. */
internal fun cuantaNocheEnMontevideo(ms: Long): Double = ((-3 - alturaDelSolEnMontevideo(ms)) / 5).coerceIn(0.0, 1.0)

/** A cuántos grados está el sol sobre el horizonte. */
internal fun alturaDelSolEnMontevideo(ms: Long): Double {
    val r = PI / 180
    val d = ms / 86_400_000.0 - 10_957.5 // días desde el 1/1/2000 al mediodía
    val g = (357.529 + 0.98560028 * d) * r
    val largo = (280.459 + 0.98564736 * d + 1.915 * sin(g) + 0.02 * sin(2 * g)) * r
    val eje = 23.439 * r
    val declinacion = asin(sin(eje) * sin(largo))
    val ascension = atan2(cos(eje) * sin(largo), cos(largo))
    val hora = (280.46062 + 360.98564737 * d - 56.19) * r - ascension
    val lat = -34.9 * r
    return asin(sin(lat) * sin(declinacion) + cos(lat) * cos(declinacion) * cos(hora)) / r
}
