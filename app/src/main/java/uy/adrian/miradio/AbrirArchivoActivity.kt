package uy.adrian.miradio

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import uy.adrian.miradio.data.Compartir

/**
 * Recibe un archivo de radio tocado en WhatsApp (u otra app), lo lee mientras tiene el permiso
 * (en otro hilo) y se lo pasa a MainActivity, que pregunta si usarlo. Es transparente y se cierra
 * apenas termina de leer.
 * También recibe "Compartir" con un enlace (por ejemplo un canal desde YouTube).
 */
class AbrirArchivoActivity : Activity() {
    companion object {
        /** Texto compartido (enlace de YouTube o de una radio) que se le pasa a MainActivity. */
        const val EXTRA_ENLACE = "uy.adrian.miradio.ENLACE"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Compartir desde YouTube (u otra app) un enlace: MainActivity pregunta "¿Agregar el canal X?"
        if (intent?.action == Intent.ACTION_SEND) {
            val enlace = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
            if (enlace == null) {
                Toast.makeText(applicationContext, "No se recibió ningún enlace.", Toast.LENGTH_LONG).show()
            } else {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .putExtra(EXTRA_ENLACE, enlace)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
            finish()
            return
        }
        val uri = intent?.data
        // Solo content:// de otra app: nada de file:// ni de los archivos propios de la app
        if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT || esDeLaApp(uri.authority)) {
            Toast.makeText(applicationContext, Compartir.TEXTO_INVALIDO, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        // Leer el archivo puede tardar (WhatsApp, nube): fuera del hilo principal. La actividad es
        // transparente y sigue viva mientras tanto, así no se pierde el permiso de lectura.
        Thread {
            val texto = Compartir.leerTexto(applicationContext, uri)
            val error = Compartir.mensajeError(texto)
            runOnUiThread {
                if (error != null || texto == null) {
                    Toast.makeText(applicationContext, error ?: Compartir.TEXTO_INVALIDO, Toast.LENGTH_LONG).show()
                } else if (!isFinishing && !isDestroyed) {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .putExtra(Compartir.EXTRA_TEXTO, texto)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                }
                finish()
            }
        }.start()
    }

    /** Autoridades de esta app (por ejemplo "uy.adrian.miradio.archivos" del FileProvider). */
    private fun esDeLaApp(autoridad: String?): Boolean =
        autoridad == null || autoridad == packageName || autoridad.startsWith("$packageName.")
}
