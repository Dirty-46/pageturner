package app.pageturner

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

/**
 * Macht das Handy zu einer Bluetooth-Tastatur – die zentrale Stelle für die ganze App.
 *
 * Es gibt zwei Wege ("Backends"), je nach Einstellung:
 * - [BleHid]: Bluetooth Low Energy ("HID over GATT"). So funktionieren gekaufte
 *   Umblätter-Fernbedienungen; der PocketBook erkennt nur solche als "Bluetooth-Tasten".
 * - [ClassicHid]: klassisches Bluetooth ("HID Device Profile").
 *
 * Diese Klasse kümmert sich um das Gemeinsame: Verbindungsstatus, Diagnose-Protokoll,
 * Start/Stopp und die Weitergabe von Tastendrücken an das aktive Backend.
 */
@SuppressLint("MissingPermission")
object HidKeyboard {

    private const val TAG = "HidKeyboard"

    enum class Status {
        /** Bluetooth-Berechtigung fehlt. */
        NO_PERMISSION,
        /** Bluetooth ist ausgeschaltet. */
        BLUETOOTH_OFF,
        /** Dienst startet / Registrierung läuft. */
        STARTING,
        /** Bereit, aber kein Reader verbunden. */
        READY,
        CONNECTING,
        CONNECTED,
        /** Etwas ist schiefgelaufen, Details in [State.message]. */
        ERROR,
        /** Dienst läuft nicht. */
        STOPPED,
    }

    data class State(
        val status: Status = Status.STOPPED,
        val deviceName: String? = null,
        val deviceAddress: String? = null,
        val message: String? = null,
    )

    /** Was jedes Backend können muss. */
    interface Backend {
        fun start(context: Context, adapter: BluetoothAdapter)
        fun stop()
        /** Taste senden; nur aufrufen, wenn verbunden. */
        fun sendKey(key: KeyAction)
        fun connect(device: BluetoothDevice)
        fun disconnect()
        fun reconnectLastDevice()
        /** Handy für den Reader auffindbar machen (nur BLE; klassisch über System-Dialog). */
        fun makeVisible() {}
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var backend: Backend? = null
    private var adapter: BluetoothAdapter? = null

    /** Bluetooth-Rückmeldungen (klassisch) kommen auf diesem Hintergrund-Thread an. */
    internal val callbackExecutor = Executors.newSingleThreadExecutor()

    /** Tastendrücke werden nacheinander auf diesem Thread gesendet. */
    internal val sendExecutor = Executors.newSingleThreadExecutor()

    /** So lange (ms) bleibt eine Taste "gedrückt". Manche Geräte ignorieren zu kurze Drücke. */
    internal const val KEY_HOLD_MS = 40L

    val isBle: Boolean get() = backend === BleHid

    // ------------------------------------------------------------------ Start / Stopp

    fun start(context: Context) {
        if (backend != null) return // läuft schon
        val ctx = context.applicationContext

        if (!hasConnectPermission(ctx)) {
            setStatus(Status.NO_PERMISSION, "Bluetooth-Berechtigung fehlt")
            return
        }
        val btAdapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (btAdapter == null) {
            setStatus(Status.ERROR, "Dieses Gerät hat kein Bluetooth")
            return
        }
        if (!btAdapter.isEnabled) {
            setStatus(Status.BLUETOOTH_OFF, "Bluetooth ist ausgeschaltet")
            return
        }

        val chosen: Backend = if (AppSettings.useBle.value) BleHid else ClassicHid
        adapter = btAdapter
        backend = chosen
        log("Start: ${if (chosen === BleHid) "Bluetooth LE" else "klassisches Bluetooth"}")
        setStatus(Status.STARTING)
        chosen.start(ctx, btAdapter)
    }

    fun stop() {
        try {
            backend?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Fehler beim Beenden", e)
        }
        backend = null
        adapter = null
        _state.value = State(Status.STOPPED)
    }

    /** Nach Bluetooth an/aus oder Wechsel der Verbindungsart: alles neu aufsetzen. */
    fun restart(context: Context) {
        stop()
        start(context)
    }

    // ------------------------------------------------------------------ Verbinden

    /** Alle Geräte, die mit dem Handy gekoppelt sind (aus den Bluetooth-Einstellungen). */
    fun bondedDevices(): List<BluetoothDevice> =
        try {
            adapter?.bondedDevices?.sortedBy { it.name ?: it.address } ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }

    fun connect(device: BluetoothDevice) {
        backend?.connect(device)
    }

    fun disconnect() {
        backend?.disconnect()
    }

    /** Verbindet sich mit dem zuletzt benutzten Reader, falls gerade nichts verbunden ist. */
    fun reconnectLastDevice() {
        if (_state.value.status != Status.READY) return
        backend?.reconnectLastDevice()
    }

    fun makeVisible() {
        backend?.makeVisible()
    }

    // ------------------------------------------------------------------ Senden

    /** Sendet einen Tastendruck. Gibt false zurück, wenn kein Reader verbunden ist. */
    fun sendKey(key: KeyAction): Boolean {
        val b = backend
        if (b == null || _state.value.status != Status.CONNECTED) {
            log("${key.label}: nicht gesendet – kein Reader verbunden")
            return false
        }
        b.sendKey(key)
        return true
    }

    // ------------------------------------------------------------------ Für die Backends

    internal fun setStatus(status: Status, message: String? = null) {
        _state.update { old ->
            val keepDevice = status == Status.CONNECTING || status == Status.CONNECTED
            State(
                status = status,
                deviceName = if (keepDevice) old.deviceName else null,
                deviceAddress = if (keepDevice) old.deviceAddress else null,
                message = message,
            )
        }
    }

    internal fun setConnecting(device: BluetoothDevice) {
        _state.value = State(Status.CONNECTING, device.name, device.address)
    }

    internal fun setConnected(device: BluetoothDevice) {
        AppSettings.lastDeviceAddress = device.address
        _state.value = State(Status.CONNECTED, device.name, device.address)
    }

    // ------------------------------------------------------------------ Diagnose-Protokoll

    private val _log = MutableStateFlow<List<String>>(emptyList())
    /** Die letzten Ereignisse, neueste zuerst – wird im Testmodus angezeigt. */
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val timeFormat = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.GERMANY)

    fun log(message: String) {
        Log.i(TAG, message)
        val line = "${timeFormat.format(java.util.Date())}  $message"
        _log.update { (listOf(line) + it).take(60) }
    }

    internal fun okText(ok: Boolean) = if (ok) "OK" else "ABGELEHNT"

    fun hasConnectPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
}
