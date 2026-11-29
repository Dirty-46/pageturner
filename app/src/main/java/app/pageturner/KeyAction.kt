package app.pageturner

/**
 * Alle Tasten, die PageTurner an den Reader senden kann.
 *
 * - [Kind.KEYBOARD]: normale Tastatur-Taste. [code] ist der "HID Usage Code"
 *   aus der USB-HID-Tabelle "Keyboard/Keypad Page (0x07)".
 *   [modifier] ist ein Bitfeld für Umschalt/Strg/... (0x02 = linke Shift-Taste).
 * - [Kind.CONSUMER]: Medien-Taste ("Consumer Control", z. B. Lautstärke).
 *   [code] ist der Usage Code aus der "Consumer Page (0x0C)".
 */
enum class KeyAction(
    val label: String,
    val kind: Kind,
    val code: Int,
    val modifier: Int = 0,
) {
    ARROW_RIGHT("Pfeil rechts →", Kind.KEYBOARD, 0x4F),
    ARROW_LEFT("Pfeil links ←", Kind.KEYBOARD, 0x50),
    ARROW_DOWN("Pfeil runter ↓", Kind.KEYBOARD, 0x51),
    ARROW_UP("Pfeil hoch ↑", Kind.KEYBOARD, 0x52),
    PAGE_DOWN("Page Down", Kind.KEYBOARD, 0x4E),
    PAGE_UP("Page Up", Kind.KEYBOARD, 0x4B),
    SPACE("Leertaste", Kind.KEYBOARD, 0x2C),
    SHIFT_SPACE("Shift + Leertaste", Kind.KEYBOARD, 0x2C, modifier = 0x02),
    ENTER("Enter", Kind.KEYBOARD, 0x28),
    VOLUME_UP("Lauter (Media-Taste)", Kind.CONSUMER, 0xE9),
    VOLUME_DOWN("Leiser (Media-Taste)", Kind.CONSUMER, 0xEA);

    enum class Kind { KEYBOARD, CONSUMER }

    companion object {
        /** Liest einen gespeicherten Namen zurück; bei Unsinn wird [default] genommen. */
        fun fromName(name: String?, default: KeyAction): KeyAction =
            entries.firstOrNull { it.name == name } ?: default
    }
}
