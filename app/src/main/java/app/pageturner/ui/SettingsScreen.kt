package app.pageturner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pageturner.AppSettings
import app.pageturner.KeyAction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenTest: () -> Unit) {
    val nextKey by AppSettings.nextKey.collectAsState()
    val prevKey by AppSettings.prevKey.collectAsState()
    val volumeKeys by AppSettings.volumeKeys.collectAsState()
    val keepScreenOn by AppSettings.keepScreenOn.collectAsState()
    val showOnLock by AppSettings.showOnLockScreen.collectAsState()
    val useBle by AppSettings.useBle.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Einstellungen") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            KeyPicker("Taste für „Weiter“", nextKey, AppSettings::setNextKey)
            KeyPicker("Taste für „Zurück“", prevKey, AppSettings::setPrevKey)

            Button(
                onClick = onOpenTest,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) { Text("Testmodus: welche Taste versteht der Reader?") }

            HorizontalDivider()

            SwitchRow(
                title = "Bluetooth LE (empfohlen)",
                description = "An: Handy meldet sich wie eine gekaufte Umblätter-Fernbedienung " +
                    "(nötig für PocketBook). Aus: klassische Bluetooth-Tastatur. " +
                    "Nach dem Umschalten am Reader neu koppeln.",
                checked = useBle,
                onChange = AppSettings::setUseBle,
            )
            SwitchRow(
                title = "Lautstärketasten",
                description = "Lauter = Weiter, Leiser = Zurück. Funktioniert auch bei " +
                    "ausgeschaltetem Bildschirm (solange PageTurner läuft).",
                checked = volumeKeys,
                onChange = AppSettings::setVolumeKeys,
            )
            SwitchRow(
                title = "Bildschirm anlassen",
                description = "Der Bildschirm geht nicht aus, solange PageTurner geöffnet ist.",
                checked = keepScreenOn,
                onChange = AppSettings::setKeepScreenOn,
            )
            SwitchRow(
                title = "Auf Sperrbildschirm anzeigen",
                description = "PageTurner bleibt sichtbar, ohne das Handy zu entsperren – " +
                    "praktisch auf dem Außendisplay.",
                checked = showOnLock,
                onChange = AppSettings::setShowOnLockScreen,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Zeile mit aktueller Taste; antippen öffnet eine Auswahlliste. */
@Composable
private fun KeyPicker(title: String, selected: KeyAction, onSelect: (KeyAction) -> Unit) {
    var open by remember { mutableStateOf(false) }

    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(selected.label, color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { open = true },
    )

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    KeyAction.entries.forEach { key ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = key == selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        onSelect(key)
                                        open = false
                                    },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = key == selected, onClick = null)
                            Text(key.label, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}
