package uy.adrian.miradio

import kotlinx.coroutines.flow.MutableStateFlow

/** Estado de la app que el servicio de audio necesita saber (por ejemplo, si la pantalla está a la vista). */
object EstadoApp {
    /** true mientras MainActivity está a la vista (de onStart a onStop). */
    val aLaVista = MutableStateFlow(false)
}
