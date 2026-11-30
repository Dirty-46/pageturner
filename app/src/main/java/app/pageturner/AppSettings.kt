package app.pageturner

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Alle Einstellungen der App, dauerhaft gespeichert in SharedPreferences.
 *
 * Jede Einstellung ist zusätzlich ein [StateFlow]: Die Oberfläche und der Dienst
 * "beobachten" ihn und reagieren sofort, wenn sich etwas ändert.
 */
object AppSettings {
    private lateinit var prefs: SharedPreferences

    private val _nextKey = MutableStateFlow(KeyAction.ARROW_RIGHT)
    val nextKey: StateFlow<KeyAction> = _nextKey.asStateFlow()

    private val _prevKey = MutableStateFlow(KeyAction.ARROW_LEFT)
    val prevKey: StateFlow<KeyAction> = _prevKey.asStateFlow()

    private val _volumeKeys = MutableStateFlow(true)
    /** Lautstärketasten zum Blättern verwenden. */
    val volumeKeys: StateFlow<Boolean> = _volumeKeys.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(false)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _showOnLockScreen = MutableStateFlow(true)
    /** App auch über dem Sperrbildschirm anzeigen (praktisch fürs Außendisplay). */
    val showOnLockScreen: StateFlow<Boolean> = _showOnLockScreen.asStateFlow()

    private val _useBle = MutableStateFlow(true)
    /** true = Bluetooth LE (wie gekaufte Fernbedienungen), false = klassisches Bluetooth. */
    val useBle: StateFlow<Boolean> = _useBle.asStateFlow()

    /** MAC-Adresse des zuletzt verbundenen Geräts (für automatisches Neuverbinden). */
    var lastDeviceAddress: String?
        get() = prefs.getString(KEY_LAST_DEVICE, null)
        set(value) = prefs.edit { putString(KEY_LAST_DEVICE, value) }

    /** Wird einmal beim App-Start aufgerufen (siehe [PageTurnerApp]). */
    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _nextKey.value = KeyAction.fromName(prefs.getString(KEY_NEXT, null), KeyAction.ARROW_RIGHT)
        _prevKey.value = KeyAction.fromName(prefs.getString(KEY_PREV, null), KeyAction.ARROW_LEFT)
        _volumeKeys.value = prefs.getBoolean(KEY_VOLUME, true)
        _keepScreenOn.value = prefs.getBoolean(KEY_SCREEN_ON, false)
        _showOnLockScreen.value = prefs.getBoolean(KEY_LOCK_SCREEN, true)
        _useBle.value = prefs.getBoolean(KEY_USE_BLE, true)
    }

    fun setUseBle(enabled: Boolean) {
        _useBle.value = enabled
        prefs.edit { putBoolean(KEY_USE_BLE, enabled) }
    }

    fun setNextKey(key: KeyAction) {
        _nextKey.value = key
        prefs.edit { putString(KEY_NEXT, key.name) }
    }

    fun setPrevKey(key: KeyAction) {
        _prevKey.value = key
        prefs.edit { putString(KEY_PREV, key.name) }
    }

    fun setVolumeKeys(enabled: Boolean) {
        _volumeKeys.value = enabled
        prefs.edit { putBoolean(KEY_VOLUME, enabled) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _keepScreenOn.value = enabled
        prefs.edit { putBoolean(KEY_SCREEN_ON, enabled) }
    }

    fun setShowOnLockScreen(enabled: Boolean) {
        _showOnLockScreen.value = enabled
        prefs.edit { putBoolean(KEY_LOCK_SCREEN, enabled) }
    }

    private const val KEY_NEXT = "next_key"
    private const val KEY_PREV = "prev_key"
    private const val KEY_VOLUME = "volume_keys"
    private const val KEY_SCREEN_ON = "keep_screen_on"
    private const val KEY_LOCK_SCREEN = "show_on_lock_screen"
    private const val KEY_USE_BLE = "use_ble"
    private const val KEY_LAST_DEVICE = "last_device"
}
