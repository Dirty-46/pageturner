package app.pageturner

import android.content.Context

/**
 * Die "Fernbedienung": eine zentrale Stelle für Weiter/Zurück.
 * Wird von den Buttons, den Lautstärketasten und der Benachrichtigung benutzt.
 */
object Remote {

    fun next(context: Context): Boolean = send(context, AppSettings.nextKey.value)

    fun previous(context: Context): Boolean = send(context, AppSettings.prevKey.value)

    /** Sendet eine Taste und vibriert passend. Gibt zurück, ob gesendet wurde. */
    fun send(context: Context, key: KeyAction): Boolean {
        val sent = HidKeyboard.sendKey(key)
        if (sent) Haptics.tick(context) else Haptics.error(context)
        return sent
    }
}
