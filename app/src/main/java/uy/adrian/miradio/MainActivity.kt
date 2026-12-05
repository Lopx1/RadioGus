package uy.adrian.miradio

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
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
import uy.adrian.miradio.ui.DialogoCompartido
import uy.adrian.miradio.ui.DialogoRadioFlotante
import uy.adrian.miradio.ui.DialogoUsarArchivo
import uy.adrian.miradio.ui.EfectosDeAuto
import uy.adrian.miradio.ui.EstadoAudio
import uy.adrian.miradio.ui.PantallaAjustes
import uy.adrian.miradio.ui.PantallaEcualizador
import uy.adrian.miradio.ui.PantallaEmisoras
import uy.adrian.miradio.ui.PantallaRadio
import uy.adrian.miradio.ui.Retro
import uy.adrian.miradio.ui.TemaRadio

class MainActivity : ComponentActivity() {
    private companion object {
        const val REVISION_CADA_MS = 10 * 60_000L
        /** Cuándo empezó la última revisión de radios (elapsedRealtime; 0 = nunca en este proceso). */
        var ultimaRevision = 0L
    }

    private var futuro: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var audio by mutableStateOf(EstadoAudio())

    private val escucha = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = actualizar(player)
    }

    private fun actualizar(p: Player) {
        audio = EstadoAudio(
            quiereSonar = p.playWhenReady && p.playbackState != Player.STATE_IDLE,
            cargando = p.playbackState == Player.STATE_BUFFERING,
            error = p.playerError != null,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repositorio.iniciar(this)
        uy.adrian.miradio.ui.DisenoStore.cargar(uy.adrian.miradio.data.Prefs.of(this))
        volumeControlStream = AudioManager.STREAM_MUSIC
        revisarRadiosConLaAppALaVista()
        if (savedInstanceState == null) recibirArchivo(intent)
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
                Box(Modifier.fillMaxSize()) {
                // Android 15 dibuja detrás de las barras: dejamos el espacio
                Box(Modifier.fillMaxSize().background(Retro.barra).safeDrawingPadding()) {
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
                // Pantalla prendida y modo noche (según Ajustes); la capa no toma toques
                EfectosDeAuto(audio.quiereSonar)
                // "¿Usar el diseño y las memorias de este archivo?" (WhatsApp o Ajustes)
                DialogoUsarArchivo()
                // Radio flotante: explica y pide el permiso una sola vez, la primera vez que suena con la app a la vista
                DialogoRadioFlotante(sonando = audio.quiereSonar)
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
