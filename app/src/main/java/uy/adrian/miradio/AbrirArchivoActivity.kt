package uy.adrian.miradio

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import uy.adrian.miradio.data.Compartir

/**
 * Recibe un archivo de radio tocado en WhatsApp (u otra app), lo lee mientras tiene el permiso
 * y se lo pasa a MainActivity, que pregunta si usarlo. No se ve: se cierra enseguida.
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
        val texto = intent?.data?.let { Compartir.leerTexto(this, it) }
        if (texto == null || Compartir.leer(texto) == null) {
            Toast.makeText(applicationContext, "El archivo no es una configuración de Mi Radio.", Toast.LENGTH_LONG).show()
        } else {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(Compartir.EXTRA_TEXTO, texto)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
        finish()
    }
}
