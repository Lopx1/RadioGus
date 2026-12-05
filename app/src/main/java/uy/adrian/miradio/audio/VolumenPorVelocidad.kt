package uy.adrian.miradio.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import uy.adrian.miradio.data.Prefs

/**
 * "Volumen según la velocidad": sube el volumen del sistema uno, dos o tres pasos en ruta
 * (desde 60, 80 y 100 km/h) y lo vuelve a bajar al frenar (con 10 km/h de margen para no ir y venir).
 * Cambia como mucho un paso cada 3 s. Si el usuario mueve el volumen, eso pasa a ser la nueva base.
 *
 * Está activa solo con la radio sonando, la opción prendida y permiso de ubicación. El servicio de la
 * radio llama a [actualizar] cuando cambia algo de eso, y [alCambiarActiva] le avisa para arrancar o
 * parar el servicio de ubicación (GPS con la app en el fondo).
 */
class VolumenPorVelocidad(ctx: Context, private val prefs: SharedPreferences) {
    private val app = ctx.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    /** Se llama con true al activarse y con false al desactivarse. */
    var alCambiarActiva: ((Boolean) -> Unit)? = null

    var activa = false
        private set

    /** Volumen que eligió el usuario (sin el refuerzo). */
    private var base = 0
    /** Pasos de refuerzo que se quieren ahora (0..3). */
    private var refuerzo = 0
    /** Último volumen que puso esta clase (para saber si el usuario lo tocó). */
    private var ultimoPuesto = -1
    private var ultimoCambio = 0L

    private val vuelta = object : Runnable {
        override fun run() {
            revisar()
            handler.postDelayed(this, 1_000L)
        }
    }

    /** Vuelve a calcular si debe estar activa. */
    fun actualizar(sonando: Boolean) {
        val debe = sonando && prefs.getBoolean(Prefs.VOLUMEN_VELOCIDAD, false) && Velocidad.tienePermiso(app)
        if (debe == activa) return
        activa = debe
        if (debe) {
            val actual = volumen()
            base = actual
            ultimoPuesto = actual
            refuerzo = 0
            ultimoCambio = 0L
            Velocidad.usar(app, "volumen")
            handler.removeCallbacks(vuelta)
            handler.postDelayed(vuelta, 1_000L)
        } else {
            handler.removeCallbacks(vuelta)
            Velocidad.soltar("volumen")
            volverABase()
        }
        alCambiarActiva?.invoke(debe)
    }

    /** El servicio se va: vuelve a la base (si el usuario no tocó) y suelta el GPS. */
    fun liberar() {
        if (activa) {
            activa = false
            handler.removeCallbacks(vuelta)
            Velocidad.soltar("volumen")
            volverABase()
            alCambiarActiva?.invoke(false)
        }
        handler.removeCallbacksAndMessages(null)
    }

    private fun volumen(): Int = runCatching { audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0 }.getOrDefault(0)
    private fun maximo(): Int = runCatching { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15 }.getOrDefault(15)

    private fun poner(v: Int) {
        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
        ultimoPuesto = v
    }

    /** Si el volumen no es el que puso esta clase, lo movió el usuario: eso (sin el refuerzo puesto) es la nueva base. */
    private fun mirarSiTocoElUsuario(actual: Int) {
        if (ultimoPuesto >= 0 && actual != ultimoPuesto) {
            val puesto = (ultimoPuesto - base).coerceAtLeast(0)
            base = (actual - puesto).coerceAtLeast(0)
            ultimoPuesto = actual
        }
    }

    private fun revisar() {
        if (!activa) return
        val v = Velocidad.kmh.value ?: return // sin dato no se cambia nada
        val actual = volumen()
        mirarSiTocoElUsuario(actual)

        // Para subir: 60 / 80 / 100. Para bajar: 50 / 70 / 90 (histéresis de 10 km/h)
        val subir = (if (v >= 60) 1 else 0) + (if (v >= 80) 1 else 0) + (if (v >= 100) 1 else 0)
        val sostener = (if (v >= 50) 1 else 0) + (if (v >= 70) 1 else 0) + (if (v >= 90) 1 else 0)
        val objetivo = if (subir > refuerzo) subir else minOf(refuerzo, sostener)

        val ahora = SystemClock.elapsedRealtime()
        if (objetivo != refuerzo && ahora - ultimoCambio >= 3_000L) {
            refuerzo += if (objetivo > refuerzo) 1 else -1
            ultimoCambio = ahora
        }
        val deseado = (base + refuerzo).coerceAtMost(maximo())
        if (deseado != actual) poner(deseado)
    }

    /** Al desactivarse: vuelve a la base solo si el usuario no tocó el volumen. */
    private fun volverABase() {
        val actual = volumen()
        if (ultimoPuesto >= 0 && actual == ultimoPuesto && actual != base) poner(base)
        refuerzo = 0
        ultimoPuesto = -1
    }
}
