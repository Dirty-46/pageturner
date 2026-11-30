package app.pageturner

/**
 * Der "HID Report Descriptor" beschreibt dem Reader, welche Art Gerät wir sind
 * und wie unsere Datenpakete ("Reports") aufgebaut sind.
 *
 * Wir melden zwei Geräte in einem:
 *
 * Report-ID 1 – Standard-Tastatur, 8 Byte:
 *   [0] Modifier-Bits (Shift, Strg, …)
 *   [1] reserviert (immer 0)
 *   [2..7] bis zu 6 gleichzeitig gedrückte Tasten
 *
 * Report-ID 2 – Consumer Control (Medien-Tasten), 2 Byte:
 *   [0..1] Usage-Code als 16-Bit-Zahl (Little Endian), 0 = losgelassen
 */
object HidDescriptor {
    const val ID_KEYBOARD = 1
    const val ID_CONSUMER = 2

    const val KEYBOARD_REPORT_SIZE = 8
    const val CONSUMER_REPORT_SIZE = 2

    val DESCRIPTOR: ByteArray = bytes(
        // ---------- Tastatur ----------
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x06,       // Usage (Keyboard)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_KEYBOARD, //   Report ID (1)
        // Modifier-Byte: 8 Bits für die 8 Modifier-Tasten (0xE0..0xE7)
        0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
        0x19, 0xE0,       //   Usage Minimum (Left Control)
        0x29, 0xE7,       //   Usage Maximum (Right GUI)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x75, 0x01,       //   Report Size (1 Bit)
        0x95, 0x08,       //   Report Count (8)
        0x81, 0x02,       //   Input (Data, Variable, Absolute)
        // Reserviertes Byte
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x08,       //   Report Size (8)
        0x81, 0x01,       //   Input (Constant)
        // LEDs (Num/Caps/Scroll Lock …) – Ausgabe vom Reader an uns, wir ignorieren sie
        0x95, 0x05,       //   Report Count (5)
        0x75, 0x01,       //   Report Size (1)
        0x05, 0x08,       //   Usage Page (LEDs)
        0x19, 0x01,       //   Usage Minimum (1)
        0x29, 0x05,       //   Usage Maximum (5)
        0x91, 0x02,       //   Output (Data, Variable, Absolute)
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x03,       //   Report Size (3) – Auffüllen auf ein ganzes Byte
        0x91, 0x01,       //   Output (Constant)
        // 6 Tasten-Bytes
        0x95, 0x06,       //   Report Count (6)
        0x75, 0x08,       //   Report Size (8)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x65,       //   Logical Maximum (101)
        0x05, 0x07,       //   Usage Page (Keyboard/Keypad)
        0x19, 0x00,       //   Usage Minimum (0)
        0x29, 0x65,       //   Usage Maximum (101)
        0x81, 0x00,       //   Input (Data, Array)
        0xC0,             // End Collection

        // ---------- Medien-Tasten ----------
        0x05, 0x0C,       // Usage Page (Consumer)
        0x09, 0x01,       // Usage (Consumer Control)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_CONSUMER, //   Report ID (2)
        0x15, 0x00,       //   Logical Minimum (0)
        0x26, 0xFF, 0x03, //   Logical Maximum (1023)
        0x19, 0x00,       //   Usage Minimum (0)
        0x2A, 0xFF, 0x03, //   Usage Maximum (1023)
        0x75, 0x10,       //   Report Size (16)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x00,       //   Input (Data, Array)
        0xC0,             // End Collection
    )

    /** Report-ID, unter der eine Taste gesendet wird. */
    fun reportId(key: KeyAction): Int =
        if (key.kind == KeyAction.Kind.KEYBOARD) ID_KEYBOARD else ID_CONSUMER

    /** Datenpaket "Taste gedrückt" (ohne Report-ID-Byte). */
    fun pressReport(key: KeyAction): ByteArray = when (key.kind) {
        KeyAction.Kind.KEYBOARD -> ByteArray(KEYBOARD_REPORT_SIZE).also {
            it[0] = key.modifier.toByte()
            it[2] = key.code.toByte()
        }
        KeyAction.Kind.CONSUMER -> byteArrayOf((key.code and 0xFF).toByte(), (key.code shr 8).toByte())
    }

    /** Datenpaket "alle Tasten losgelassen" (nur Nullen). */
    fun releaseReport(key: KeyAction): ByteArray = ByteArray(
        if (key.kind == KeyAction.Kind.KEYBOARD) KEYBOARD_REPORT_SIZE else CONSUMER_REPORT_SIZE,
    )

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
