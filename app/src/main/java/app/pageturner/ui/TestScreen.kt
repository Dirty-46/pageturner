package app.pageturner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pageturner.HidKeyboard
import app.pageturner.KeyAction

/**
 * Testmodus: ein Button pro Taste. Am Reader ein Buch öffnen, hier nacheinander
 * die Tasten antippen und schauen, bei welcher der Reader blättert.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestScreen(
    state: HidKeyboard.State,
    onSend: (KeyAction) -> Boolean,
    onBack: () -> Unit,
) {
    var lastResult by remember { mutableStateOf<String?>(null) }
    val log by HidKeyboard.log.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Testmodus") },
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
                .padding(horizontal = 8.dp),
        ) {
            StatusLine(state)
            Text(
                lastResult ?: "Buch am Reader öffnen, dann Tasten antippen. Die passende " +
                    "anschließend in den Einstellungen für Weiter/Zurück auswählen.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 6.dp),
            )

            LazyVerticalGrid(
                // Spaltenanzahl passt sich der Breite an (Außendisplay: meist 2 Spalten)
                columns = GridCells.Adaptive(minSize = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.4f),
            ) {
                items(KeyAction.entries) { key ->
                    FilledTonalButton(
                        onClick = {
                            val sent = onSend(key)
                            lastResult = if (sent) "Gesendet: ${key.label}" else "Nicht verbunden – nichts gesendet"
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp),
                    ) {
                        Text(key.label, textAlign = TextAlign.Center)
                    }
                }
            }

            // ---------- Diagnose-Protokoll ----------
            Text(
                "Protokoll (neueste oben)",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(8.dp),
            ) {
                if (log.isEmpty()) {
                    item { Text("Noch keine Einträge.", style = MaterialTheme.typography.bodySmall) }
                }
                items(log) { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
