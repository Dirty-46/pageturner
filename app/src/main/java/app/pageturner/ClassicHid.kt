package app.pageturner

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import app.pageturner.HidKeyboard.Status

/**
 * Klassisches Bluetooth: das Handy als Tastatur über das "HID Device Profile".
 *
 * Ablauf:
 * 1. Android nach dem HID-Device-Profil fragen (getProfileProxy).
 * 2. Unsere "App" mit dem Tastatur-Descriptor registrieren (registerApp).
 * 3. Danach verbindet sich der Reader mit uns – oder wir mit ihm ([connect]).
 *
 * Es kann immer nur EINE App auf dem Handy so registriert sein.
 */
@SuppressLint("MissingPermission")
internal object ClassicHid : HidKeyboard.Backend {

    private var adapter: BluetoothAdapter? = null
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null

    override fun start(context: Context, adapter: BluetoothAdapter) {
        this.adapter = adapter
        if (!adapter.getProfileProxy(context, profileListener, BluetoothProfile.HID_DEVICE)) {
            HidKeyboard.setStatus(Status.ERROR, "HID-Profil wird von diesem Handy nicht unterstützt")
        }
    }

    override fun stop() {
        val hid = hidDevice
        hid?.unregisterApp()
        if (hid != null) adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        hidDevice = null
        connectedDevice = null
        adapter = null
    }

    override fun connect(device: BluetoothDevice) {
        val hid = hidDevice ?: return
        // Mit einem anderen Gerät verbunden? Dann erst trennen.
        connectedDevice?.let { if (it.address != device.address) hid.disconnect(it) }
        HidKeyboard.setConnecting(device)
        if (!hid.connect(device)) {
            HidKeyboard.setStatus(Status.READY, "Verbindung konnte nicht gestartet werden")
        }
    }

    override fun disconnect() {
        val device = connectedDevice ?: return
        hidDevice?.disconnect(device)
    }

    override fun reconnectLastDevice() {
        val address = AppSettings.lastDeviceAddress ?: return
        val device = adapter?.bondedDevices?.firstOrNull { it.address == address } ?: return
        HidKeyboard.log("Automatisch neu verbinden mit ${device.name}")
        connect(device)
    }

    override fun sendKey(key: KeyAction) {
        val hid = hidDevice ?: return
        val device = connectedDevice ?: return
        val id = HidDescriptor.reportId(key)
        HidKeyboard.sendExecutor.execute {
            try {
                // sendReport() meldet true, wenn Android den Report an den Bluetooth-Stack übergeben hat.
                val down = hid.sendReport(device, id, HidDescriptor.pressReport(key))
                Thread.sleep(HidKeyboard.KEY_HOLD_MS)
                val up = hid.sendReport(device, id, HidDescriptor.releaseReport(key))
                HidKeyboard.log("${key.label}: drücken ${HidKeyboard.okText(down)}, loslassen ${HidKeyboard.okText(up)}")
            } catch (e: Exception) {
                HidKeyboard.log("${key.label}: FEHLER ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    // ------------------------------------------------------------------ Rückmeldungen von Android

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            val hid = proxy as BluetoothHidDevice
            if (adapter == null) {
                // Inzwischen gestoppt – nichts mehr tun.
                return
            }
            hidDevice = hid
            registerApp(hid)
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hidDevice = null
            connectedDevice = null
            if (adapter != null) HidKeyboard.setStatus(Status.ERROR, "Bluetooth-HID-Dienst wurde beendet")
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
        if (!hid.registerApp(sdp, null, null, HidKeyboard.callbackExecutor, hidCallback)) {
            HidKeyboard.setStatus(Status.ERROR, "Registrierung als Tastatur fehlgeschlagen")
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {

        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            HidKeyboard.log("Als Tastatur registriert: ${if (registered) "ja" else "NEIN"}")
            if (registered) {
                HidKeyboard.setStatus(Status.READY)
                // Android schlägt manchmal schon selbst ein Gerät vor ("plugged device").
                if (pluggedDevice != null) connect(pluggedDevice) else reconnectLastDevice()
            } else {
                connectedDevice = null
                HidKeyboard.setStatus(
                    Status.ERROR,
                    "Nicht als Tastatur registriert. Läuft noch eine andere Tastatur-App? " +
                        "Diese beenden und PageTurner neu starten.",
                )
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            HidKeyboard.log("Verbindung ${device.name ?: device.address}: ${stateText(state)}")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    HidKeyboard.setConnected(device)
                }
                BluetoothProfile.STATE_CONNECTING -> HidKeyboard.setConnecting(device)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connectedDevice == null || connectedDevice?.address == device.address) {
                        connectedDevice = null
                        HidKeyboard.setStatus(Status.READY)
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
            HidKeyboard.log("Reader: SetReport id=$id")
            hidDevice?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }

        /** Der Reader schaltet zwischen "Report"- (1) und einfachem "Boot"-Modus (0) um. */
        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            HidKeyboard.log("Reader: Protokoll = ${if (protocol.toInt() == 0) "BOOT" else "REPORT"} ($protocol)")
        }

        override fun onInterruptData(device: BluetoothDevice, reportId: Byte, data: ByteArray) {
            HidKeyboard.log("Reader: Daten id=$reportId ${data.joinToString(" ") { "%02X".format(it) }}")
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            HidKeyboard.log("Reader: Kopplung aufgehoben (virtual cable unplug)")
        }
    }

    private fun stateText(state: Int) = when (state) {
        BluetoothProfile.STATE_CONNECTED -> "verbunden"
        BluetoothProfile.STATE_CONNECTING -> "verbinde"
        BluetoothProfile.STATE_DISCONNECTING -> "trenne"
        BluetoothProfile.STATE_DISCONNECTED -> "getrennt"
        else -> "Status $state"
    }
}
