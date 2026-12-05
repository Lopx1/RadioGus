package uy.adrian.miradio

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import uy.adrian.miradio.data.Compartir

/**
 * Recibe un archivo de radio tocado en WhatsApp (u otra app), lo lee mientras tiene el permiso
 * y se lo pasa a MainActivity, que pregunta si usarlo. No se ve: se cierra enseguida.
 */
class AbrirArchivoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texto = intent?.data?.let { Compartir.leerTexto(this, it) }
        if (texto == null || Compartir.leer(texto) == null) {
            Toast.makeText(applicationContext, "Este archivo no es de Mi Radio", Toast.LENGTH_LONG).show()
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
