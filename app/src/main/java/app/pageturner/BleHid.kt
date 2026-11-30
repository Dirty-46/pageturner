package app.pageturner

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import app.pageturner.HidKeyboard.Status
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Bluetooth Low Energy: das Handy als "HID over GATT"-Tastatur (HOGP).
 * So arbeiten auch gekaufte Umblätter-Fernbedienungen.
 *
 * Funktionsweise in Kurzform:
 * - Das Handy betreibt einen kleinen "GATT-Server" – eine Art Datentabelle mit
 *   "Services" und "Characteristics", die der Reader lesen kann:
 *     • HID-Service (0x1812): Report Map (= unser Descriptor), Info, Input-Reports
 *     • Battery-Service (0x180F): Akkustand (wird von vielen Hosts erwartet)
 *     • Device-Information (0x180A): Hersteller/Produkt-ID
 * - Das Handy "wirbt" (Advertising): "Ich bin ein HID-Gerät, verbinde dich mit mir".
 * - Der Reader verbindet sich, koppelt (verschlüsselt) und abonniert die Input-Reports.
 * - Ein Tastendruck = eine "Notification" auf dem Input-Report (gedrückt, dann losgelassen).
 */
@SuppressLint("MissingPermission")
internal object BleHid : HidKeyboard.Backend {

    // Standard-UUIDs aus der Bluetooth-Spezifikation (16 Bit, in 128 Bit eingebettet)
    private val HID_SERVICE = uuid16(0x1812)
    private val HID_INFORMATION = uuid16(0x2A4A)
    private val REPORT_MAP = uuid16(0x2A4B)
    private val HID_CONTROL_POINT = uuid16(0x2A4C)
    private val REPORT = uuid16(0x2A4D)
    private val PROTOCOL_MODE = uuid16(0x2A4E)
    private val REPORT_REFERENCE = uuid16(0x2908)
    private val CCCD = uuid16(0x2902) // "Client Characteristic Configuration": Abo an/aus

    private val BATTERY_SERVICE = uuid16(0x180F)
    private val BATTERY_LEVEL = uuid16(0x2A19)

    private val DEVICE_INFO_SERVICE = uuid16(0x180A)
    private val MANUFACTURER_NAME = uuid16(0x2A29)
    private val PNP_ID = uuid16(0x2A50)

    private fun uuid16(value: Int): UUID =
        UUID.fromString(String.format("%08X-0000-1000-8000-00805F9B34FB", value))

    // HID-Information: HID-Version 1.11, kein Ländercode, Flag "normally connectable"
    private val HID_INFO_VALUE = byteArrayOf(0x11, 0x01, 0x00, 0x02)

    // PnP-ID: Quelle USB-IF (0x02), Vendor 0x1D6B, Produkt 0x0246, Version 1.00 (Little Endian)
    private val PNP_ID_VALUE = byteArrayOf(0x02, 0x6B, 0x1D, 0x46, 0x02, 0x00, 0x01)

    private const val PERM_READ = BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED
    private const val PERM_WRITE = BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED

    private var context: Context? = null
    private var adapter: BluetoothAdapter? = null
    private var server: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertising = false

    private lateinit var keyboardInput: BluetoothGattCharacteristic
    private lateinit var consumerInput: BluetoothGattCharacteristic
    private lateinit var ledOutput: BluetoothGattCharacteristic

    /** Services werden nacheinander angelegt (Android erlaubt nur einen auf einmal). */
    private val pendingServices = ArrayDeque<BluetoothGattService>()

    /** Der verbundene Reader (hat unsere Tastatur abonniert). */
    private var host: BluetoothDevice? = null

    /** 1 = Report-Modus, 0 = Boot-Modus (setzt der Reader). */
    private var protocolMode: Byte = 1

    /** Wird freigegeben, sobald Android eine Notification verschickt hat. */
    private val notificationSent = Semaphore(0)

    // ------------------------------------------------------------------ Start / Stopp

    override fun start(context: Context, adapter: BluetoothAdapter) {
        this.context = context
        this.adapter = adapter

        val manager = context.getSystemService(BluetoothManager::class.java)
        val gattServer = manager.openGattServer(context, gattCallback)
        if (gattServer == null) {
            HidKeyboard.setStatus(Status.ERROR, "GATT-Server konnte nicht gestartet werden")
            return
        }
        server = gattServer

        advertiser = adapter.bluetoothLeAdvertiser
        if (advertiser == null) {
            HidKeyboard.setStatus(Status.ERROR, "Dieses Handy kann nicht als Bluetooth-LE-Gerät senden")
            return
        }

        pendingServices.clear()
        pendingServices.add(buildHidService())
        pendingServices.add(buildBatteryService())
        pendingServices.add(buildDeviceInfoService())
        addNextService()
    }

    override fun stop() {
        stopAdvertising()
        host?.let { server?.cancelConnection(it) }
        server?.clearServices()
        server?.close()
        server = null
        host = null
        advertiser = null
        adapter = null
        context = null
        pendingServices.clear()
    }

    private fun addNextService() {
        val gattServer = server ?: return
        val next = pendingServices.removeFirstOrNull()
        if (next == null) {
            // Alle Services sind da → jetzt für den Reader sichtbar werden.
            HidKeyboard.log("GATT-Server bereit")
            HidKeyboard.setStatus(Status.READY)
            startAdvertising()
            reconnectLastDevice()
            return
        }
        if (!gattServer.addService(next)) {
            HidKeyboard.setStatus(Status.ERROR, "Service ${next.uuid} konnte nicht angelegt werden")
        }
    }

    // ------------------------------------------------------------------ Services bauen

    private fun buildHidService(): BluetoothGattService {
        val service = BluetoothGattService(HID_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)

        service.addCharacteristic(
            BluetoothGattCharacteristic(HID_INFORMATION, BluetoothGattCharacteristic.PROPERTY_READ, PERM_READ),
        )
        service.addCharacteristic(
            BluetoothGattCharacteristic(REPORT_MAP, BluetoothGattCharacteristic.PROPERTY_READ, PERM_READ),
        )
        service.addCharacteristic(
            BluetoothGattCharacteristic(
                HID_CONTROL_POINT,
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                PERM_WRITE,
            ),
        )
        service.addCharacteristic(
            BluetoothGattCharacteristic(
                PROTOCOL_MODE,
                BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                PERM_READ or PERM_WRITE,
            ),
        )

        keyboardInput = inputReport()
        consumerInput = inputReport()
        ledOutput = BluetoothGattCharacteristic(
            REPORT,
            BluetoothGattCharacteristic.PROPERTY_READ or
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            PERM_READ or PERM_WRITE,
        ).apply { addDescriptor(BluetoothGattDescriptor(REPORT_REFERENCE, PERM_READ)) }

        service.addCharacteristic(keyboardInput)
        service.addCharacteristic(consumerInput)
        service.addCharacteristic(ledOutput)
        return service
    }

    /** Ein Input-Report: lesbar, abonnierbar (Notify), mit "Report Reference" (welche ID). */
    private fun inputReport() = BluetoothGattCharacteristic(
        REPORT,
        BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
        PERM_READ,
    ).apply {
        addDescriptor(BluetoothGattDescriptor(CCCD, PERM_READ or PERM_WRITE))
        addDescriptor(BluetoothGattDescriptor(REPORT_REFERENCE, PERM_READ))
    }

    private fun buildBatteryService() =
        BluetoothGattService(BATTERY_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(
                BluetoothGattCharacteristic(
                    BATTERY_LEVEL,
                    BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                    PERM_READ,
                ).apply { addDescriptor(BluetoothGattDescriptor(CCCD, PERM_READ or PERM_WRITE)) },
            )
        }

    private fun buildDeviceInfoService() =
        BluetoothGattService(DEVICE_INFO_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(
                BluetoothGattCharacteristic(MANUFACTURER_NAME, BluetoothGattCharacteristic.PROPERTY_READ, PERM_READ),
            )
            addCharacteristic(
                BluetoothGattCharacteristic(PNP_ID, BluetoothGattCharacteristic.PROPERTY_READ, PERM_READ),
            )
        }

    // ------------------------------------------------------------------ Advertising (sichtbar sein)

    private fun startAdvertising() {
        val adv = advertiser ?: return
        if (advertising) return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0) // unbegrenzt, bis verbunden
            .build()
        // Hauptpaket: "ich biete den HID-Service an"
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(HID_SERVICE))
            .build()
        // Antwort auf Suchanfragen: der Gerätename (wie in den Handy-Einstellungen)
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()
        try {
            adv.startAdvertising(settings, data, scanResponse, advertiseCallback)
            advertising = true
        } catch (e: Exception) {
            HidKeyboard.log("Advertising-Fehler: ${e.message}")
        }
    }

    private fun stopAdvertising() {
        if (!advertising) return
        try {
            advertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
        advertising = false
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            HidKeyboard.log("Sichtbar als BLE-Tastatur („${adapter?.name}“)")
        }

        override fun onStartFailure(errorCode: Int) {
            advertising = false
            val reason = when (errorCode) {
                ADVERTISE_FAILED_DATA_TOO_LARGE -> "Daten zu groß (Handy-Name zu lang?)"
                ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "zu viele andere Apps senden gerade"
                ADVERTISE_FAILED_ALREADY_STARTED -> "läuft schon"
                ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "vom Handy nicht unterstützt"
                else -> "interner Fehler"
            }
            HidKeyboard.log("Sichtbar machen fehlgeschlagen: $reason ($errorCode)")
            if (errorCode != ADVERTISE_FAILED_ALREADY_STARTED) {
                HidKeyboard.setStatus(Status.ERROR, "Sichtbar machen fehlgeschlagen: $reason")
            }
        }
    }

    override fun makeVisible() {
        HidKeyboard.log("Sichtbar machen (neu gestartet)")
        stopAdvertising()
        startAdvertising()
    }

    // ------------------------------------------------------------------ Verbinden

    override fun connect(device: BluetoothDevice) {
        // Bei BLE verbindet sich normalerweise der Reader mit uns. Wir können es aber
        // bei einem bereits gekoppelten Reader auch von unserer Seite aus versuchen.
        HidKeyboard.log("Verbindungsversuch zu ${device.name ?: device.address}")
        server?.connect(device, false)
    }

    override fun disconnect() {
        host?.let { server?.cancelConnection(it) }
    }

    override fun reconnectLastDevice() {
        val address = AppSettings.lastDeviceAddress ?: return
        val device = adapter?.bondedDevices?.firstOrNull { it.address == address } ?: return
        HidKeyboard.log("Versuche ${device.name} zu erreichen …")
        server?.connect(device, true) // true = verbinden, sobald in Reichweite
    }

    /** Ein Gerät gilt als "unser Reader", sobald es die Tastatur abonniert hat. */
    private fun setHost(device: BluetoothDevice, reason: String) {
        if (host?.address == device.address) return
        host = device
        HidKeyboard.log("Reader bereit: ${device.name ?: device.address} ($reason)")
        HidKeyboard.setConnected(device)
        stopAdvertising()
    }

    // ------------------------------------------------------------------ Senden

    override fun sendKey(key: KeyAction) {
        val gattServer = server ?: return
        val device = host ?: return
        val characteristic = if (key.kind == KeyAction.Kind.KEYBOARD) keyboardInput else consumerInput
        HidKeyboard.sendExecutor.execute {
            try {
                val down = notify(gattServer, device, characteristic, HidDescriptor.pressReport(key))
                Thread.sleep(HidKeyboard.KEY_HOLD_MS)
                val up = notify(gattServer, device, characteristic, HidDescriptor.releaseReport(key))
                HidKeyboard.log("${key.label}: drücken ${HidKeyboard.okText(down)}, loslassen ${HidKeyboard.okText(up)}")
            } catch (e: Exception) {
                HidKeyboard.log("${key.label}: FEHLER ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    /** Schickt eine Notification und wartet (max. 300 ms), bis Android sie verschickt hat. */
    @Suppress("DEPRECATION")
    private fun notify(
        gattServer: BluetoothGattServer,
        device: BluetoothDevice,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ): Boolean {
        notificationSent.drainPermits()
        val accepted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gattServer.notifyCharacteristicChanged(device, characteristic, false, value) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            characteristic.value = value
            gattServer.notifyCharacteristicChanged(device, characteristic, false)
        }
        if (accepted) notificationSent.tryAcquire(300, TimeUnit.MILLISECONDS)
        return accepted
    }

    // ------------------------------------------------------------------ GATT-Rückmeldungen

    private val gattCallback = object : BluetoothGattServerCallback() {

        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                HidKeyboard.setStatus(Status.ERROR, "Service ${service.uuid} fehlgeschlagen ($status)")
                return
            }
            addNextService()
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            val name = device.name ?: device.address
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    HidKeyboard.log("LE verbunden: $name (gekoppelt: ${bondText(device.bondState)})")
                    // Ein bereits gekoppelter Reader muss das Abo nicht neu anlegen –
                    // dann erkennen wir ihn an der gespeicherten Adresse.
                    if (device.bondState == BluetoothDevice.BOND_BONDED &&
                        device.address == AppSettings.lastDeviceAddress
                    ) {
                        setHost(device, "bekannter Reader")
                    } else if (host == null) {
                        HidKeyboard.setConnecting(device)
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    HidKeyboard.log("LE getrennt: $name")
                    if (host?.address == device.address) {
                        host = null
                        HidKeyboard.setStatus(Status.READY)
                    } else if (host == null) {
                        HidKeyboard.setStatus(Status.READY)
                    }
                    if (host == null) startAdvertising()
                }
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val value: ByteArray = when {
                characteristic.uuid == HID_INFORMATION -> HID_INFO_VALUE
                characteristic.uuid == REPORT_MAP -> {
                    if (offset == 0) HidKeyboard.log("Reader liest Tastatur-Beschreibung")
                    HidDescriptor.DESCRIPTOR
                }
                characteristic.uuid == PROTOCOL_MODE -> byteArrayOf(protocolMode)
                characteristic === keyboardInput -> ByteArray(HidDescriptor.KEYBOARD_REPORT_SIZE)
                characteristic === consumerInput -> ByteArray(HidDescriptor.CONSUMER_REPORT_SIZE)
                characteristic === ledOutput -> byteArrayOf(0)
                characteristic.uuid == BATTERY_LEVEL -> byteArrayOf(100)
                characteristic.uuid == MANUFACTURER_NAME -> "PageTurner".toByteArray()
                characteristic.uuid == PNP_ID -> PNP_ID_VALUE
                else -> ByteArray(0)
            }
            respondWithValue(device, requestId, offset, value)
        }

        override fun onDescriptorReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            descriptor: BluetoothGattDescriptor,
        ) {
            val parent = descriptor.characteristic
            val value: ByteArray = when (descriptor.uuid) {
                // Report Reference: [Report-ID, Typ (1 = Input, 2 = Output)]
                REPORT_REFERENCE -> when {
                    parent === keyboardInput -> byteArrayOf(HidDescriptor.ID_KEYBOARD.toByte(), 1)
                    parent === consumerInput -> byteArrayOf(HidDescriptor.ID_CONSUMER.toByte(), 1)
                    parent === ledOutput -> byteArrayOf(HidDescriptor.ID_KEYBOARD.toByte(), 2)
                    else -> byteArrayOf(0, 0)
                }
                CCCD -> byteArrayOf(if (host?.address == device.address) 1 else 0, 0)
                else -> ByteArray(0)
            }
            respondWithValue(device, requestId, offset, value)
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (descriptor.uuid == CCCD) {
                val enabled = value.isNotEmpty() && (value[0].toInt() and 0x01) != 0
                val parent = descriptor.characteristic
                val what = when {
                    parent === keyboardInput -> "Tastatur"
                    parent === consumerInput -> "Medientasten"
                    else -> "Akku"
                }
                HidKeyboard.log("Reader abonniert $what: ${if (enabled) "an" else "aus"}")
                if (enabled && (parent === keyboardInput || parent === consumerInput)) {
                    setHost(device, "Abo")
                }
            }
            if (responseNeeded) {
                server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            when (characteristic.uuid) {
                PROTOCOL_MODE -> {
                    if (value.isNotEmpty()) protocolMode = value[0]
                    HidKeyboard.log("Reader: Protokoll = ${if (protocolMode.toInt() == 0) "BOOT" else "REPORT"}")
                }
                HID_CONTROL_POINT -> HidKeyboard.log("Reader: ${if (value.firstOrNull()?.toInt() == 0) "Ruhemodus" else "aufgewacht"}")
                else -> Unit // z. B. Caps-Lock-LED – ignorieren
            }
            if (responseNeeded) {
                server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            notificationSent.release()
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            HidKeyboard.log("MTU: $mtu")
        }
    }

    /** Antwortet auf eine Leseanfrage; lange Werte werden stückweise (ab [offset]) gelesen. */
    private fun respondWithValue(device: BluetoothDevice, requestId: Int, offset: Int, value: ByteArray) {
        val gattServer = server ?: return
        if (offset > value.size) {
            gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
            return
        }
        gattServer.sendResponse(
            device, requestId, BluetoothGatt.GATT_SUCCESS, offset,
            value.copyOfRange(offset, value.size),
        )
    }

    private fun bondText(state: Int) = when (state) {
        BluetoothDevice.BOND_BONDED -> "ja"
        BluetoothDevice.BOND_BONDING -> "läuft"
        else -> "nein"
    }
}
