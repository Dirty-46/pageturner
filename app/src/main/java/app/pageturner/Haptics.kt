package app.pageturner

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Kurzes Vibrieren als Rückmeldung – funktioniert auch bei ausgeschaltetem Bildschirm. */
object Haptics {

    /** Ein kurzer Impuls: Taste wurde gesendet. */
    fun tick(context: Context) {
        vibrate(context, VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Zweimal kurz: Taste konnte NICHT gesendet werden (nicht verbunden). */
    fun error(context: Context) {
        vibrate(context, VibrationEffect.createWaveform(longArrayOf(0, 50, 90, 50), -1))
    }

    private fun vibrate(context: Context, effect: VibrationEffect) {
        val vibrator = vibrator(context)
        if (vibrator == null || !vibrator.hasVibrator()) {
            HidKeyboard.log("Vibration: kein Vibrationsmotor gefunden")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // "Hardware-Rückmeldung" – passt zu einer Fernbedienung. Hängt bei Samsung an
            // Einstellungen → Töne und Vibration → Vibrationsintensität.
            vibrator.vibrate(
                effect,
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK),
            )
        } else {
            vibrator.vibrate(effect)
        }
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
}
