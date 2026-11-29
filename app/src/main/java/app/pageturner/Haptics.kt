package app.pageturner

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Kurzes Vibrieren als Rückmeldung – funktioniert auch bei ausgeschaltetem Bildschirm. */
object Haptics {

    /** Ein kurzer "Klick": Taste wurde gesendet. */
    fun tick(context: Context) {
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator(context)?.vibrate(effect)
    }

    /** Zweimal kurz: Taste konnte NICHT gesendet werden (nicht verbunden). */
    fun error(context: Context) {
        vibrator(context)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 40, 80, 40), -1))
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
}
