package uy.adrian.miradio.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * Velocidad del auto según el GPS del teléfono (sin Google Play Services).
 *
 * Gasta batería, así que pide el GPS SOLO mientras alguien lo necesita: quien lo usa llama a [usar]
 * con su nombre de dueño ("visor", "volumen", "fondo") y a [soltar] cuando ya no. Sin dueños no mide
 * y [kmh] queda en null. La ubicación no se guarda en ningún lado: solo se usa la velocidad.
 */
object Velocidad {
    /** Velocidad en km/h (menos de 3 cuenta como 0), o null si no hay GPS o no llegó una fijación hace rato. */
    val kmh = MutableStateFlow<Int?>(null)

    private const val CADA_MS = 1_000L
    private const val VENCE_MS = 5_000L
    private const val MINIMO_KMH = 3

    private val duenos = mutableSetOf<String>()
    private val handler = Handler(Looper.getMainLooper())
    private var manager: LocationManager? = null
    private var pidiendo = false
    private var anterior: Location? = null

    /** Si pasan 5 s sin una fijación nueva, ya no se sabe la velocidad. */
    private val vencer = Runnable { kmh.value = null }

    private val escucha = object : LocationListener {
        override fun onLocationChanged(location: Location) = alLlegar(location)
        // Versiones viejas de Android llaman a estos y sin cuerpo se caen
        @Deprecated("Android viejo")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) { kmh.value = null }
    }

    fun tienePermiso(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** [dueno] necesita la velocidad. Empieza a pedir el GPS si hay permiso y todavía no lo hacía. */
    fun usar(ctx: Context, dueno: String) {
        enPrincipal {
            duenos += dueno
            arrancar(ctx.applicationContext)
        }
    }

    /** [dueno] ya no la necesita. Sin dueños deja de pedir el GPS. */
    fun soltar(dueno: String) {
        enPrincipal {
            duenos -= dueno
            if (duenos.isEmpty()) parar()
        }
    }

    private fun enPrincipal(accion: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) accion() else handler.post(accion)
    }

    private fun arrancar(app: Context) {
        if (pidiendo || duenos.isEmpty() || !tienePermiso(app)) return
        val lm = manager ?: app.getSystemService(LocationManager::class.java)?.also { manager = it } ?: return
        pidiendo = runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, CADA_MS, 0f, escucha, Looper.getMainLooper())
            true
        }.getOrDefault(false)
    }

    private fun parar() {
        if (pidiendo) runCatching { manager?.removeUpdates(escucha) }
        pidiendo = false
        anterior = null
        handler.removeCallbacks(vencer)
        kmh.value = null
    }

    private fun alLlegar(l: Location) {
        val previa = anterior
        anterior = l
        val ms: Float? = when {
            l.hasSpeed() -> l.speed
            previa != null -> {
                val dt = (l.time - previa.time) / 1000f
                if (dt > 0f) previa.distanceTo(l) / dt else null
            }
            else -> null
        }
        if (ms != null) {
            val v = (ms * 3.6f).roundToInt().coerceAtLeast(0)
            kmh.value = if (v < MINIMO_KMH) 0 else v
        }
        handler.removeCallbacks(vencer)
        handler.postDelayed(vencer, VENCE_MS)
    }
}
