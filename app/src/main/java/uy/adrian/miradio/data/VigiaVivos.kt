package uy.adrian.miradio.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Vigía de los canales de YouTube guardados (Repositorio.canales): cuáles están en vivo ahora
 * y aviso cuando uno arranca.
 *
 * Gasta datos (dos pedidos chicos a YouTube por canal en cada vuelta, sin bajar audio), así que
 * debe correr SOLO con la app a la vista o mientras suena: quien lo usa llama a [arrancar] al
 * aparecer la pantalla (o al empezar a sonar) y a [detener] al irse (cada uno con su nombre de dueño). Revisa al arrancar y cada 5 min.
 */
object VigiaVivos {
    private const val CADA_MS = 5 * 60_000L

    /** Ids ("yt:<canalId>") de los canales guardados que están en vivo, según la última revisión. */
    val enVivo = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Un canal guardado que pasó de no estar en vivo a estar en vivo (para avisar "Arrancó X").
     * La primera revisión de la sesión no lo pone (solo llena [enVivo]). La UI lo limpia con [visto].
     */
    val recienArranco = MutableStateFlow<Emisora?>(null)

    /** Canales que ya se revisaron al menos una vez (para no avisar de uno recién agregado). */
    private val revisados = mutableSetOf<String>()
    private var trabajo: Job? = null

    /** Scope propio: el vigía lo usan la pantalla y el servicio, ninguno es dueño del trabajo. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val duenos = mutableSetOf<String>()

    /**
     * Empieza a vigilar a pedido de [dueno] ("app", "servicio"). Si ya estaba andando por otro dueño,
     * solo lo anota. Corre mientras quede al menos un dueño.
     */
    fun arrancar(dueno: String) {
        duenos += dueno
        if (trabajo?.isActive == true) return
        trabajo = scope.launch {
            while (isActive) {
                revisar()
                delay(CADA_MS)
            }
        }
    }

    /** [dueno] ya no lo necesita. Deja de vigilar solo si no queda ningún dueño. Lo ya sabido queda en [enVivo]. */
    fun detener(dueno: String) {
        duenos -= dueno
        if (duenos.isEmpty()) {
            trabajo?.cancel()
            trabajo = null
        }
    }

    /** La UI ya mostró el aviso de [recienArranco]. */
    fun visto() {
        recienArranco.value = null
    }

    /** Una vuelta: pregunta por cada canal guardado (hasta 3 a la vez). */
    suspend fun revisar() {
        val canales = Repositorio.canales.value
        if (canales.isEmpty()) {
            enVivo.value = emptySet()
            return
        }
        val resultados: List<Pair<Emisora, Boolean?>> = withContext(Dispatchers.IO) {
            val cupo = Semaphore(3)
            coroutineScope {
                canales.map { e ->
                    async {
                        cupo.withPermit { e to YouTube.canalDe(e)?.let { YouTube.estaEnVivo(it) } }
                    }
                }.awaitAll()
            }
        }
        val antes = enVivo.value
        val ahora = linkedSetOf<String>()
        var nuevo: Emisora? = null
        for ((e, vivo) in resultados) {
            // Si no se pudo saber (sin red), queda lo que se sabía
            val esta = vivo ?: (e.id in antes)
            if (esta) ahora += e.id
            if (vivo != null) {
                Salud.marcar(e.id, vivo)
                if (vivo && e.id !in antes && e.id in revisados && nuevo == null) nuevo = e
                revisados += e.id
            }
        }
        enVivo.value = ahora
        if (nuevo != null) recienArranco.value = nuevo
    }
}
