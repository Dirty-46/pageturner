package app.pageturner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pageturner.HidKeyboard

/**
 * Hauptscreen: oben eine schmale Statuszeile, darunter zwei riesige Buttons.
 * "Zurück" nimmt 1/3, "Weiter" 2/3 der Breite ein.
 *
 * Alle Größen ergeben sich aus dem verfügbaren Platz (weight/fillMax…). Auf kleinen
 * Displays (Außendisplay des Flip) werden Abstände und Schrift kleiner.
 */
@Composable
fun MainScreen(
    state: HidKeyboard.State,
    hasPermissions: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestPermissions: () -> Unit,
) {
    Scaffold { innerPadding ->
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // "Kompakt" = Außendisplay oder sehr kleines Fenster
            val compact = maxWidth < 400.dp || maxHeight < 450.dp
            val gap = if (compact) 6.dp else 12.dp

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(gap),
            ) {
                // ---------- Statuszeile ----------
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusLine(state, Modifier.weight(1f))
                    if (hasPermissions) {
                        TextButton(onClick = onOpenDevices) {
                            Text(if (state.status == HidKeyboard.Status.CONNECTED) "Geräte" else "Verbinden")
                        }
                    } else {
                        TextButton(onClick = onRequestPermissions) { Text("Erlauben") }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Einstellungen")
                    }
                }

                // Fehlermeldung (z. B. "andere Tastatur-App läuft noch")
                state.message?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                    )
                }
                if (!hasPermissions) {
                    Text(
                        "PageTurner braucht die Bluetooth-Berechtigung („Geräte in der Nähe“).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Spacer(Modifier.height(gap))

                // ---------- Die beiden großen Buttons ----------
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    BigButton(
                        symbol = "‹",
                        label = "Zurück",
                        compact = compact,
                        primary = false,
                        onClick = onPrevious,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    BigButton(
                        symbol = "›",
                        label = "Weiter",
                        compact = compact,
                        primary = true,
                        onClick = onNext,
                        modifier = Modifier
                            .weight(2f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun BigButton(
    symbol: String,
    label: String,
    compact: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(if (compact) 16.dp else 28.dp)
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                symbol,
                style = if (compact) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                label,
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
    if (primary) {
        Button(onClick = onClick, modifier = modifier, shape = shape, contentPadding = PaddingValues(4.dp)) {
            content()
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            contentPadding = PaddingValues(4.dp),
            colors = ButtonDefaults.filledTonalButtonColors(),
        ) {
            content()
        }
    }
}
