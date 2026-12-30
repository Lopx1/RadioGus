package uy.adrian.miradio.ui

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.SesionAntel

/**
 * En la tele, renueva la sesión de Antel también sin las cámaras a la vista: si no, vence a las 8 horas y hay que
 * escribir la clave de nuevo. Solo en la tele, que está siempre enchufada; en el teléfono gastaría batería y datos.
 */
class RenovarAntelDeFondo : JobService() {
    private var alcance: CoroutineScope? = null
    private var web: WebView? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = Prefs.of(this)
        val sesion = SesionAntel.leer(prefs)
        if (!sePuedeRenovar() || !hayQueSeguir(prefs.getString(Prefs.SALVA_ESTILO, null), sesion)) {
            getSystemService(JobScheduler::class.java).cancel(ID)
            return false
        }
        // Con las cámaras en pantalla ya se encarga el salvapantallas
        if (camarasALaVista) return false
        val pagina = runCatching { crearWeb(this, muda = true) }.getOrNull() ?: return false
        web = pagina
        // Sin ventana no tiene tamaño, y la página necesita uno para dibujar el botón que hay que tocar
        pagina.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
        pagina.layout(0, 0, 1280, 720)
        pagina.abrirParaEntrar()
        alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main).apply {
            launch {
                val (r, vence) = pagina.renovar(topeMs = 90_000)
                val ahora = System.currentTimeMillis()
                val nueva = sesion.conResultado(r, ahora, vence * 1_000)
                // Si mientras tanto se entró a mano, lo de la sesión vieja ya no vale
                if (SesionAntel.leer(prefs) == sesion) nueva.guardar(prefs)
                Log.i("Camaras", "sesión de Antel, de fondo: $r, abierta hace ${(ahora - nueva.desde) / 60_000} min, vence en ${(nueva.vence - ahora) / 60_000} min")
                cerrar()
                jobFinished(params, r == Renovacion.NO_SE_PUDO)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        alcance?.cancel()
        cerrar()
        return true
    }

    private fun cerrar() {
        CookieManager.getInstance().flush()
        web?.destroy()
        web = null
    }

    companion object {
        private const val ID = 4108

        /** Las cámaras están en pantalla: ahí la renovación la hace el salvapantallas. */
        @Volatile
        var camarasALaVista = false

        private fun hayQueSeguir(estilo: String?, s: SesionAntel) = estilo == "camaras" && s.vence > 0 && s.pidioClave == 0L

        /** La deja andando cada [SesionAntel.CADA_MS], también después de reiniciar la tele. Si ya está, no la toca. */
        fun programar(context: Context) {
            val prefs = Prefs.of(context)
            if (!ControlRemoto.sinTactil(context) || !hayQueSeguir(prefs.getString(Prefs.SALVA_ESTILO, null), SesionAntel.leer(prefs))) return
            val agenda = context.getSystemService(JobScheduler::class.java)
            if (agenda.getPendingJob(ID)?.intervalMillis == SesionAntel.CADA_MS) return
            agenda.schedule(
                JobInfo.Builder(ID, ComponentName(context, RenovarAntelDeFondo::class.java))
                    .setPeriodic(SesionAntel.CADA_MS, 30 * 60_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setBackoffCriteria(10 * 60_000L, JobInfo.BACKOFF_POLICY_LINEAR)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
