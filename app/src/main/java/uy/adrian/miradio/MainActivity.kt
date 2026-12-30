package uy.adrian.miradio

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableLongStateOf
import uy.adrian.miradio.ui.PantallaGrande
import uy.adrian.miradio.ui.PantallaGrandePedido
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.collectAsState
import uy.adrian.miradio.ui.DisenoStore
import uy.adrian.miradio.ui.prefEntera
import uy.adrian.miradio.ui.prefTexto
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import uy.adrian.miradio.data.Prefs
import uy.adrian.miradio.data.Salud
import uy.adrian.miradio.data.Actualizador
import uy.adrian.miradio.data.Compartir
import uy.adrian.miradio.data.Consumo
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import uy.adrian.miradio.audio.Reproductor
import uy.adrian.miradio.audio.SonidoSintonia
import uy.adrian.miradio.data.Repositorio
import uy.adrian.miradio.data.VigiaVivos
import uy.adrian.miradio.ui.Agregar
import uy.adrian.miradio.ui.ControlRemoto
import uy.adrian.miradio.ui.DialogoCompartido
import uy.adrian.miradio.ui.DialogoNovedades
import uy.adrian.miradio.ui.DialogoRadioFlotante
import uy.adrian.miradio.ui.DialogoUsarArchivo
import uy.adrian.miradio.ui.Novedades
import uy.adrian.miradio.ui.EfectosDeAuto
import uy.adrian.miradio.ui.EstadoAudio
import uy.adrian.miradio.ui.PantallaAjustes
import uy.adrian.miradio.ui.PantallaEcualizador
import uy.adrian.miradio.ui.PantallaEmisoras
import uy.adrian.miradio.ui.PantallaRadio
import uy.adrian.miradio.ui.Retro
import uy.adrian.miradio.ui.TemaRadio
import uy.adrian.miradio.ui.sacarVideo

class MainActivity : ComponentActivity() {
    private companion object {
        const val REVISION_CADA_MS = 10 * 60_000L
        /** Con la pantalla grande a la vista, estas teclas hacen lo suyo sin sacarla. */
        val TECLAS_QUE_NO_LA_SACAN = setOf(
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
        )
        /** Cuándo empezó la última revisión de radios (elapsedRealtime; 0 = nunca en este proceso). */
        var ultimaRevision = 0L
    }

    private var futuro: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var audio by mutableStateOf(EstadoAudio())

    // ---------- Pantalla grande de la tele ----------
    /** Última vez que se tocó la pantalla o una tecla (elapsedRealtime): cuenta para la pantalla grande. */
    private var ultimaActividad by mutableLongStateOf(SystemClock.elapsedRealtime())
    /** true mientras la pantalla grande está a la vista: la primera tecla o toque solo la saca. */
    private var grandeALaVista = false
    /** true desde el toque que cerró la pantalla grande hasta que se levanta el dedo: no llega a lo de abajo. */
    private var toqueCerroGrande = false
    /** La tecla que cerró la pantalla grande, hasta soltarla: tampoco llega a lo de abajo (0 = ninguna). */
    private var teclaCerroGrande = 0
    /** true desde que se pidió la pantalla grande con OK mantenido hasta soltar esa tecla (el soltar no la cierra). */
    private var soltandoTrasPedido = false
    private val esTele by lazy { ControlRemoto.sinTactil(this) }

    private val escucha = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = actualizar(player)
    }

    private fun actualizar(p: Player) {
        // Entre reintentos el reproductor está detenido (y con el error a la vista), pero la radio sigue prendida
        val reconectando = p.playWhenReady && Repositorio.reconectando.value
        audio = EstadoAudio(
            quiereSonar = p.playWhenReady && (reconectando || p.playbackState != Player.STATE_IDLE),
            cargando = p.playbackState == Player.STATE_BUFFERING,
            error = p.playerError != null && !reconectando,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repositorio.iniciar(this)
        uy.adrian.miradio.ui.DisenoStore.cargar(uy.adrian.miradio.data.Prefs.of(this))
        volumeControlStream = AudioManager.STREAM_MUSIC
        revisarRadiosConLaAppALaVista()
        lifecycleScope.launch { Repositorio.reconectando.collect { controller?.let(::actualizar) } }
        uy.adrian.miradio.ui.RenovarAntelDeFondo.programar(this)
        if (savedInstanceState == null) recibirArchivo(intent)
        if (savedInstanceState == null) mostrarUnaCamara(intent)
        if (savedInstanceState == null) sonarSiLaAbrioElAsistente()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        setContent {
            TemaRadio {
                var pantalla by rememberSaveable { mutableStateOf("radio") }
                // Aviso de versión nueva: puntito en Ajustes y un cartelito que se va solo
                var hayVersionNueva by remember { mutableStateOf(false) }
                var cartelito by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    if (Actualizador.hayNuevaAlAbrir(applicationContext) != null) {
                        hayVersionNueva = true
                        cartelito = true
                        delay(6_000)
                        cartelito = false
                    }
                }
                BackHandler(enabled = pantalla != "radio") { pantalla = "radio" }
                // Con el salvapantallas ya entero encima, la radio de abajo no se dibuja (en la tele la placa
                // de video no da para dibujar las dos pantallas en cada cuadro)
                var radioTapada by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize()) {
                // Android 15 dibuja detrás de las barras: dejamos el espacio
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (radioTapada) 0f else 1f }.background(Retro.barra).safeDrawingPadding()) {
                when (pantalla) {
                    "emisoras" -> PantallaEmisoras(
                        onVolver = { pantalla = "radio" },
                        onElegir = {
                            Reproductor.tocar(this@MainActivity, controller, it)
                            pantalla = "radio"
                        },
                    )
                    "ecualizador" -> PantallaEcualizador(onVolver = { pantalla = "radio" })
                    "ajustes" -> PantallaAjustes(controller, onVolver = { pantalla = "radio" })
                    else -> PantallaRadio(
                        player = controller,
                        audio = audio,
                        onEmisoras = { pantalla = "emisoras" },
                        onEcualizador = { pantalla = "ecualizador" },
                        onAjustes = { pantalla = "ajustes" },
                        hayVersionNueva = hayVersionNueva,
                    )
                }
                if (cartelito && pantalla == "radio") {
                    Text(
                        "Hay una versión nueva disponible en Ajustes.",
                        color = Color.White, fontSize = 15.sp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Retro.barra)
                            .border(1.5.dp, Retro.acento, RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                }
                // Salvapantallas: si suena y nadie toca nada un rato (según Ajustes: no, si o movimiento; en celu y tele por igual)
                val prefs = remember { Prefs.of(this@MainActivity) }
                val modoPorDefecto = remember { Prefs.leerSalvapantallas(prefs, esTele) }
                val modoGrande by prefTexto(prefs, Prefs.SALVAPANTALLAS, modoPorDefecto)
                val segundosGrande by prefEntera(prefs, Prefs.PANTALLA_GRANDE_SEG, 20)
                val editando by DisenoStore.editando
                val compartido by Agregar.compartido.collectAsState()
                // Lo nuevo de la versión, una sola vez al abrirla después de instalarla
                var novedades by remember { mutableStateOf(Novedades.mostrar(prefs)) }
                // Un cartel abierto (usar archivo, canal compartido, novedades) no se tapa con la pantalla grande
                val hayCartel = Compartir.pendiente.value != null || compartido != null || novedades
                val permitida = modoGrande != "no"
                val aLaVista by EstadoApp.aLaVista.collectAsState()
                var grande by remember { mutableStateOf(false) }
                val viendoVideo = ControlRemoto.viendoVideo
                val loDemas = listOf(permitida, segundosGrande, pantalla, ultimaActividad, viendoVideo, editando, hayCartel)
                val loDemasAntes = remember { arrayOf<Any?>(null) }
                LaunchedEffect(loDemas, audio.quiereSonar) {
                    val soloCambioElSonido = loDemasAntes[0] == loDemas
                    loDemasAntes[0] = loDemas
                    if (audio.quiereSonar) PlaybackService.apagadaPorReloj = false
                    // En la tele, si la radio se calla o vuelve, la pantalla grande (las cámaras) sigue a la vista;
                    // con el apagado automático no, así después el televisor pone su protector
                    if (esTele && grande && soloCambioElSonido && !PlaybackService.apagadaPorReloj) return@LaunchedEffect
                    grande = false
                    // Mirando el video de YouTube o editando el diseño no se tapa con la pantalla grande
                    if (permitida && audio.quiereSonar && pantalla == "radio" && !viendoVideo && !editando && !hayCartel) {
                        delay(segundosGrande * 1_000L)
                        grande = true
                    }
                }
                // Mantener apretado el visor la abre al instante (aunque no suene)
                val pedidos = PantallaGrandePedido.pedidos
                LaunchedEffect(pedidos) {
                    // Al girar la pantalla se vuelve a crear todo: un pedido ya atendido no la abre de nuevo
                    if (pedidos > PantallaGrandePedido.atendidos) {
                        PantallaGrandePedido.atendidos = pedidos
                        soltandoTrasPedido = esTele
                        grande = true
                    }
                }
                SideEffect {
                    grandeALaVista = grande
                    if (!grande) soltandoTrasPedido = false
                }
                AnimatedVisibility(grande, enter = fadeIn(tween(400)), exit = fadeOut(tween(400))) {
                    val entera = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
                    SideEffect { radioTapada = entera }
                    DisposableEffect(Unit) { onDispose { radioTapada = false } }
                    // Con la app en el fondo no se dibuja, ni se miden las barras, el clima o la velocidad para nadie
                    if (aLaVista) PantallaGrande(Modifier.fillMaxSize())
                }
                // Pantalla prendida y modo noche (según Ajustes); la capa no toma toques
                EfectosDeAuto(audio.quiereSonar, pantallaGrandeALaVista = grande)
                // "¿Usar el diseño y las memorias de este archivo?" (WhatsApp o Ajustes)
                DialogoUsarArchivo()
                // Radio flotante: explica y pide el permiso una sola vez, la primera vez que suena con la app a la vista
                // En la tele no: ahí no hay Waze ni Maps
                if (!esTele && !novedades) DialogoRadioFlotante(sonando = audio.quiereSonar)
                if (novedades) {
                    DialogoNovedades {
                        Novedades.cerrar()
                        novedades = false
                    }
                }
                // "¿Agregar el canal X?" (enlace compartido desde YouTube u otra app): al guardar, abre su banda
                DialogoCompartido { e ->
                    Repositorio.cambiarBanda(e.banda)
                    pantalla = "radio"
                }
                }
            }
        }
    }

    /**
     * Revisa si andan las favoritas y el historial: al abrir y cada 10 minutos, solo mientras la app
     * está a la vista (STARTED). En segundo plano no se revisa nada.
     */
    private fun revisarRadiosConLaAppALaVista() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    // Si se revisó hace poco (salir y volver a entrar), espera lo que falta
                    val falta = ultimaRevision + REVISION_CADA_MS - SystemClock.elapsedRealtime()
                    if (ultimaRevision > 0 && falta > 0) delay(falta)
                    ultimaRevision = SystemClock.elapsedRealtime()
                    if (Prefs.of(this@MainActivity).getBoolean(Prefs.REVISAR_RADIOS, true)) {
                        runCatching {
                            Salud.revisar(applicationContext, Repositorio.favoritos.value + Repositorio.historial.value)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sonarSiLaAbrioElAsistente()
        recibirArchivo(intent)
        mostrarUnaCamara(intent)
    }

    /** Para probar sin esperar el azar: `am start -n uy.adrian.miradio/.MainActivity --es camara <id>` la deja sola en pantalla. */
    private fun mostrarUnaCamara(i: Intent?) {
        val id = i?.getStringExtra("camara") ?: return
        i.removeExtra("camara")
        // Con `--es imagen fsr,deband,noche,nivel` (o `no`) van solo esas mejoras y se mide cuánto tardan
        uy.adrian.miradio.ui.pruebaImagen.value = i.getStringExtra("imagen")
        uy.adrian.miradio.ui.soloEstaCamara.value = uy.adrian.miradio.data.Camaras.TODAS.find { it.id == id } ?: return
        uy.adrian.miradio.ui.PantallaGrandePedido.mostrar()
    }

    /** Archivo de radio que llegó desde AbrirArchivoActivity: queda esperando el "¿Usar…?". */
    private fun recibirArchivo(i: Intent?) {
        i?.getStringExtra(AbrirArchivoActivity.EXTRA_ENLACE)?.let { enlace ->
            i.removeExtra(AbrirArchivoActivity.EXTRA_ENLACE)
            Agregar.compartido.value = enlace
            return
        }
        val texto = i?.getStringExtra(Compartir.EXTRA_TEXTO) ?: return
        i.removeExtra(Compartir.EXTRA_TEXTO)
        Compartir.leer(texto)?.let { Compartir.pendiente.value = it }
    }

    /**
     * "Ok Google, abrí Radio Gus": si la abrió el asistente (Gemini o Google) y no está sonando,
     * arranca la última radio. Gemini no le pasa a la app qué radio se pidió (probado 2026-12-05).
     */
    private fun sonarSiLaAbrioElAsistente() {
        if (!laAbrioElAsistente() || PlaybackService.sonando) return
        val ultima = uy.adrian.miradio.data.Prefs.leerUltima(uy.adrian.miradio.data.Prefs.of(this))
        if (ultima == null || !ultima.tieneSenal) return
        runCatching {
            ContextCompat.startForegroundService(
                this,
                PlaybackService.intentArrancarSola(this, PlaybackService.MOTIVO_ASISTENTE),
            )
        }
    }

    /**
     * true si la abrió el asistente. El referrer se puede falsear con los extras EXTRA_REFERRER o
     * EXTRA_REFERRER_NAME (getReferrer() los prefiere), así que si vienen no se le cree. Sin ellos,
     * el referrer lo pone el sistema con el paquete que la abrió. Además tiene que ser una apertura
     * común (como desde el ícono), sin datos. No es perfecto, pero ya no alcanza con un extra.
     */
    private fun laAbrioElAsistente(): Boolean = runCatching {
        val i = intent ?: return@runCatching false
        if (i.hasExtra(Intent.EXTRA_REFERRER) || i.hasExtra(Intent.EXTRA_REFERRER_NAME)) return@runCatching false
        if (i.action != Intent.ACTION_MAIN || i.data != null) return@runCatching false
        val r = referrer ?: return@runCatching false
        r.scheme == "android-app" && r.host in setOf(
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.bard",
            "com.google.android.apps.googleassistant",
        )
    }.getOrDefault(false)

    /** Cualquier tecla cuenta como actividad; con la pantalla grande a la vista, la primera solo la saca. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val abajo = event.action == KeyEvent.ACTION_DOWN
        // La tecla que cerró la pantalla grande no le llega a lo de abajo, ni mantenida ni al soltarla: si no, OK
        // tocaría el botón que quedó con el foco (o, mantenido, guardaría la radio encima de una memoria)
        if (teclaCerroGrande != 0 && event.keyCode == teclaCerroGrande) {
            if (!abajo) teclaCerroGrande = 0
            if (!abajo || event.repeatCount > 0) return true
        }
        val saca = grandeALaVista && event.keyCode !in TECLAS_QUE_NO_LA_SACAN
        // OK mantenido sobre el visor abre la pantalla grande: las repeticiones de esa misma tecla no la cierran
        if (saca && abajo && event.repeatCount > 0) return true
        if (saca && !abajo && soltandoTrasPedido) { soltandoTrasPedido = false; return true }
        if (abajo) {
            ultimaActividad = SystemClock.elapsedRealtime()
            if (saca) {
                grandeALaVista = false
                teclaCerroGrande = event.keyCode
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            ultimaActividad = SystemClock.elapsedRealtime()
            // Con la pantalla grande a la vista, el primer toque solo la cierra (en la tele las teclas, arriba)
            if (grandeALaVista && !esTele) {
                grandeALaVista = false
                toqueCerroGrande = true
                return true
            }
        }
        if (toqueCerroGrande) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) toqueCerroGrande = false
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    // ---------- Control remoto de la tele y teclas multimedia ----------
    // Solo llegan acá las teclas que la pantalla (Compose) no usó.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val primera = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> Reproductor.saltar(this, controller, 1)
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Reproductor.saltar(this, controller, -1)
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (primera) Reproductor.playPausa(this, controller)
            // Con error, aunque "quiera sonar" ya se agotaron los reintentos: se prueba de nuevo
            KeyEvent.KEYCODE_MEDIA_PLAY ->
                if (primera && (controller?.playWhenReady != true || audio.error)) Reproductor.playPausa(this, controller)
            KeyEvent.KEYCODE_MEDIA_PAUSE -> if (primera) controller?.pause()
            // Flecha u OK sin nada enfocado en la pantalla principal: el foco va al dial
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (!ControlRemoto.radioALaVista) return super.onKeyDown(keyCode, event)
                ControlRemoto.pedirFoco()
            }
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }
    // ---------- Fin del control remoto ----------

    override fun onStart() {
        super.onStart()
        runCatching { Consumo.muestrear(this) }
        // Canales de YouTube: cuáles están en vivo, solo mientras la app está a la vista
        VigiaVivos.arrancar("app")
        EstadoApp.aLaVista.value = true
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        futuro = f
        f.addListener({
            // Si ya pasó onStop, ese future se liberó: no se usa (y no se cuelga un listener de más)
            if (futuro !== f) return@addListener
            runCatching { f.get() }.getOrNull()?.let { c ->
                controller = c
                c.volume = 1f // por si quedó agachada por la estática del dial
                c.addListener(escucha)
                actualizar(c)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        // Si se va al fondo en medio de un arrastre, la estática se apaga y la radio vuelve a su volumen
        SonidoSintonia.callar()
        // El video del vivo se corta acá, con el controlador todavía conectado: después ya no se le puede pedir nada
        sacarVideo(this, controller)
        VigiaVivos.detener("app")
        EstadoApp.aLaVista.value = false
        runCatching { Consumo.muestrear(this) }
        controller?.removeListener(escucha)
        controller = null
        futuro?.let { MediaController.releaseFuture(it) }
        futuro = null
        super.onStop()
    }

    override fun onDestroy() {
        SonidoSintonia.liberar()
        super.onDestroy()
    }
}
