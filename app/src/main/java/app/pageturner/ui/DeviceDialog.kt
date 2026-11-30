package app.pageturner.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pageturner.HidKeyboard

/**
 * Dialog "Koppeln / Verbinden":
 * - Handy sichtbar machen (damit der Reader es beim Suchen findet)
 * - Liste der bereits gekoppelten Geräte – antippen = verbinden
 */
@SuppressLint("MissingPermission") // Berechtigung wird in MainActivity geprüft
@Composable
fun DeviceDialog(
    state: HidKeyboard.State,
    loadDevices: () -> List<BluetoothDevice>,
    ble: Boolean,
    onConnect: (BluetoothDevice) -> Unit,
    onDisconnect: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Liste neu laden, wenn sich der Status ändert (z. B. nach neuer Kopplung).
    val devices = remember(state.status) { loadDevices() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Koppeln / Verbinden") },
        text = {
            Column {
                StatusLine(state)
                state.message?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))

                if (state.status == HidKeyboard.Status.BLUETOOTH_OFF) {
                    Button(onClick = onEnableBluetooth, modifier = Modifier.fillMaxWidth()) {
                        Text("Bluetooth einschalten")
                    }
                } else {
                    OutlinedButton(onClick = onMakeDiscoverable, modifier = Modifier.fillMaxWidth()) {
                        Text(if (ble) "Erneut sichtbar machen" else "Handy sichtbar machen (2 Min.)")
                    }
                    Text(
                        if (ble) {
                            "Modus Bluetooth LE: Das Handy ist automatisch sichtbar, solange kein Reader " +
                                "verbunden ist. Am Reader unter Einstellungen → Bluetooth suchen, das Handy " +
                                "auswählen und die Kopplungsanfrage auf dem Handy bestätigen."
                        } else {
                            "Neu koppeln: Handy sichtbar machen, dann am Reader unter " +
                                "Einstellungen → Bluetooth nach Geräten suchen."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text("Gekoppelte Geräte", fontWeight = FontWeight.Bold)

                if (devices.isEmpty()) {
                    Text("Keine gekoppelten Geräte.", style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(devices, key = { it.address }) { device ->
                        val isCurrent = device.address == state.deviceAddress
                        val subtitle = when {
                            isCurrent && state.status == HidKeyboard.Status.CONNECTED -> "verbunden"
                            isCurrent && state.status == HidKeyboard.Status.CONNECTING -> "verbinde …"
                            else -> device.address
                        }
                        ListItem(
                            headlineContent = {
                                Text(
                                    device.name ?: "Unbekannt",
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                            supportingContent = { Text(subtitle) },
                            modifier = Modifier.clickable { onConnect(device) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Schließen") }
        },
        dismissButton = {
            if (state.status == HidKeyboard.Status.CONNECTED) {
                TextButton(onClick = onDisconnect) { Text("Trennen") }
            }
        },
    )
}
