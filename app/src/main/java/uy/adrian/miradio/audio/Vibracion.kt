package uy.adrian.miradio.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Un toquecito suave en la mano, como el "clic" de una radio al pasar por una emisora. */
object Vibracion {
    fun tic(context: Context) {
        runCatching {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            } ?: return
            if (!v.hasVibrator()) return
            val efecto = if (Build.VERSION.SDK_INT >= 30 &&
                v.areAllEffectsSupported(VibrationEffect.EFFECT_TICK) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES
            ) {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            } else {
                // Sin efectos de fábrica (o Android viejo): un golpecito de 12 ms, bajito si se puede
                VibrationEffect.createOneShot(12, if (v.hasAmplitudeControl()) 60 else VibrationEffect.DEFAULT_AMPLITUDE)
            }
            v.vibrate(efecto)
        }
    }
}
