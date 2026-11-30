package app.pageturner

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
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
 * Macht das Handy zu einer Bluetooth-Tastatur.
 *
 * Ablauf:
 * 1. [start]: Android nach dem "HID Device"-Profil fragen (getProfileProxy).
 * 2. Sobald es da ist: unsere "App" mit dem Tastatur-Descriptor registrieren (registerApp).
 * 3. Ist die Registrierung bestätigt, kann der Reader sich mit uns verbinden – oder wir
 *    verbinden uns aktiv mit einem bereits gekoppelten Gerät ([connect]).
 * 4. [sendKey] schickt "Taste gedrückt" und kurz danach "Taste losgelassen".
 *
 * Wichtig: Es kann immer nur EINE App auf dem Handy als HID-Gerät registriert sein.
 * Läuft noch eine andere Tastatur-App, schlägt Schritt 2 fehl.
 *
 * Alle Bluetooth-Aufrufe brauchen die Berechtigung BLUETOOTH_CONNECT. Die prüfen wir in
 * [start]; deshalb unterdrücken wir mit @SuppressLint die Lint-Warnungen dazu.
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
        /** Registriert, aber kein Reader verbunden. */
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

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var appContext: Context? = null
    private var adapter: BluetoothAdapter? = null
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null

    /** Bluetooth-Rückmeldungen kommen auf diesem Hintergrund-Thread an. */
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    /** Tastendrücke werden nacheinander auf diesem Thread gesendet. */
    private val sendExecutor = Executors.newSingleThreadExecutor()

    // ------------------------------------------------------------------ Start / Stopp

    fun start(context: Context) {
        if (appContext != null) return // läuft schon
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

        appContext = ctx
        adapter = btAdapter
        setStatus(Status.STARTING)

        val ok = btAdapter.getProfileProxy(ctx, profileListener, BluetoothProfile.HID_DEVICE)
        if (!ok) {
            setStatus(Status.ERROR, "HID-Profil wird von diesem Handy nicht unterstützt")
            appContext = null
        }
    }

    fun stop() {
        val hid = hidDevice
        try {
            hid?.unregisterApp()
            if (hid != null) adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        } catch (e: Exception) {
            Log.w(TAG, "Fehler beim Beenden", e)
        }
        hidDevice = null
        connectedDevice = null
        adapter = null
        appContext = null
        _state.value = State(Status.STOPPED)
    }

    /** Nach Bluetooth an/aus: alles neu aufsetzen. */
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
        val hid = hidDevice ?: return
        // Mit einem anderen Gerät verbunden? Dann erst trennen.
        connectedDevice?.let { if (it.address != device.address) hid.disconnect(it) }
        _state.update {
            it.copy(
                status = Status.CONNECTING,
                deviceName = device.name,
                deviceAddress = device.address,
                message = null,
            )
        }
        if (!hid.connect(device)) {
            setStatus(Status.READY, "Verbindung konnte nicht gestartet werden")
        }
    }

    fun disconnect() {
        val device = connectedDevice ?: return
        hidDevice?.disconnect(device)
    }

    /** Verbindet sich mit dem zuletzt benutzten Reader, falls gerade nichts verbunden ist. */
    fun reconnectLastDevice() {
        if (_state.value.status != Status.READY) return
        val address = AppSettings.lastDeviceAddress ?: return
        val device = bondedDevices().firstOrNull { it.address == address } ?: return
        log("Automatisch neu verbinden mit ${device.name}")
        connect(device)
    }

    // ------------------------------------------------------------------ Senden

    /** Sendet einen Tastendruck. Gibt false zurück, wenn kein Reader verbunden ist. */
    fun sendKey(key: KeyAction): Boolean {
        val hid = hidDevice
        val device = connectedDevice
        if (hid == null || device == null) {
            log("${key.label}: nicht gesendet – kein Reader verbunden")
            return false
        }

        sendExecutor.execute {
            try {
                // sendReport() meldet true, wenn Android den Report an den Bluetooth-Stack übergeben hat.
                val (downOk, upOk) = when (key.kind) {
                    KeyAction.Kind.KEYBOARD -> {
                        val down = ByteArray(HidDescriptor.KEYBOARD_REPORT_SIZE)
                        down[0] = key.modifier.toByte()
                        down[2] = key.code.toByte()
                        val d = hid.sendReport(device, HidDescriptor.ID_KEYBOARD, down)
                        Thread.sleep(KEY_HOLD_MS)
                        // Alles 0 = alle Tasten losgelassen
                        val u = hid.sendReport(device, HidDescriptor.ID_KEYBOARD, ByteArray(HidDescriptor.KEYBOARD_REPORT_SIZE))
                        d to u
                    }
                    KeyAction.Kind.CONSUMER -> {
                        val down = byteArrayOf((key.code and 0xFF).toByte(), (key.code shr 8).toByte())
                        val d = hid.sendReport(device, HidDescriptor.ID_CONSUMER, down)
                        Thread.sleep(KEY_HOLD_MS)
                        val u = hid.sendReport(device, HidDescriptor.ID_CONSUMER, ByteArray(HidDescriptor.CONSUMER_REPORT_SIZE))
                        d to u
                    }
                }
                log("${key.label}: drücken ${okText(downOk)}, loslassen ${okText(upOk)}")
            } catch (e: Exception) {
                Log.w(TAG, "Senden fehlgeschlagen", e)
                log("${key.label}: FEHLER ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        return true
    }

    /** So lange (ms) bleibt eine Taste "gedrückt". Manche Geräte ignorieren zu kurze Drücke. */
    private const val KEY_HOLD_MS = 40L

    // ------------------------------------------------------------------ Rückmeldungen von Android

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            val hid = proxy as BluetoothHidDevice
            hidDevice = hid
            registerApp(hid)
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = null
            connectedDevice = null
            setStatus(Status.ERROR, "Bluetooth-HID-Dienst wurde beendet")
        }
    }

    private fun registerApp(hid: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "PageTurner",              // Name
            "Umblätter-Fernbedienung", // Beschreibung
            "PageTurner",              // Hersteller
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            HidDescriptor.DESCRIPTOR,
        )
        val ok = hid.registerApp(sdp, null, null, callbackExecutor, hidCallback)
        if (!ok) {
            setStatus(Status.ERROR, "Registrierung als Tastatur fehlgeschlagen")
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {

        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            log("Als Tastatur registriert: ${if (registered) "ja" else "NEIN"}")
            if (registered) {
                setStatus(Status.READY)
                // Android schlägt manchmal schon selbst ein Gerät vor ("plugged device").
                if (pluggedDevice != null) connect(pluggedDevice) else reconnectLastDevice()
            } else {
                connectedDevice = null
                setStatus(
                    Status.ERROR,
                    "Nicht als Tastatur registriert. Läuft noch eine andere Tastatur-App? " +
                        "Diese beenden und PageTurner neu starten.",
                )
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            log("Verbindung ${device.name ?: device.address}: ${stateText(state)}")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    AppSettings.lastDeviceAddress = device.address
                    _state.value = State(Status.CONNECTED, device.name, device.address)
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    _state.value = State(Status.CONNECTING, device.name, device.address)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice == null || connectedDevice?.address == device.address) {
                        connectedDevice = null
                        setStatus(Status.READY)
                    }
                }
            }
        }

        /** Der Reader fragt aktiv nach dem aktuellen Zustand – wir antworten "nichts gedrückt". */
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val size = if (id.toInt() == HidDescriptor.ID_CONSUMER) {
                HidDescriptor.CONSUMER_REPORT_SIZE
            } else {
                HidDescriptor.KEYBOARD_REPORT_SIZE
            }
            hidDevice?.replyReport(device, type, id, ByteArray(size))
        }

        /** Der Reader will etwas setzen (z. B. LEDs) – wir bestätigen einfach. */
        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            log("Reader: SetReport id=$id")
            hidDevice?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }

        /** Der Reader schaltet zwischen "Report"- (1) und einfachem "Boot"-Modus (0) um. */
        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            log("Reader: Protokoll = ${if (protocol.toInt() == 0) "BOOT" else "REPORT"} ($protocol)")
        }

        /** Daten vom Reader, z. B. Caps-Lock-LED. Kommen sie an, liest der Reader unser Gerät aktiv. */
        override fun onInterruptData(device: BluetoothDevice, reportId: Byte, data: ByteArray) {
            log("Reader: Daten id=$reportId ${data.joinToString(" ") { "%02X".format(it) }}")
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            log("Reader: Kopplung aufgehoben (virtual cable unplug)")
        }
    }

    // ------------------------------------------------------------------ Diagnose-Protokoll

    private val _log = MutableStateFlow<List<String>>(emptyList())
    /** Die letzten Ereignisse, neueste zuerst – wird im Testmodus angezeigt. */
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val timeFormat = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.GERMANY)

    fun log(message: String) {
        Log.i(TAG, message)
        val line = "${timeFormat.format(java.util.Date())}  $message"
        _log.update { (listOf(line) + it).take(40) }
    }

    private fun okText(ok: Boolean) = if (ok) "OK" else "ABGELEHNT"

    private fun stateText(state: Int) = when (state) {
        BluetoothProfile.STATE_CONNECTED -> "verbunden"
        BluetoothProfile.STATE_CONNECTING -> "verbinde"
        BluetoothProfile.STATE_DISCONNECTING -> "trenne"
        BluetoothProfile.STATE_DISCONNECTED -> "getrennt"
        else -> "Status $state"
    }

    // ------------------------------------------------------------------ Hilfsfunktionen

    private fun setStatus(status: Status, message: String? = null) {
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

    fun hasConnectPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
}
