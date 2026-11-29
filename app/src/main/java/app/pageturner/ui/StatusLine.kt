package app.pageturner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pageturner.HidKeyboard

/** Farbiger Punkt + Text: verbunden (grün), verbinde (gelb), getrennt (grau), Fehler (rot). */
@Composable
fun StatusLine(state: HidKeyboard.State, modifier: Modifier = Modifier) {
    val (color, text) = statusColorAndText(state)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(
            Modifier
                .size(12.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun statusColorAndText(state: HidKeyboard.State): Pair<Color, String> = when (state.status) {
    HidKeyboard.Status.CONNECTED -> Color(0xFF2E7D32) to (state.deviceName ?: "Verbunden")
    HidKeyboard.Status.CONNECTING -> Color(0xFFF9A825) to "Verbinde mit ${state.deviceName ?: "…"}"
    HidKeyboard.Status.READY -> Color(0xFF9E9E9E) to "Getrennt"
    HidKeyboard.Status.STARTING -> Color(0xFF9E9E9E) to "Startet …"
    HidKeyboard.Status.STOPPED -> Color(0xFF9E9E9E) to "Dienst beendet"
    HidKeyboard.Status.BLUETOOTH_OFF -> Color(0xFFC62828) to "Bluetooth aus"
    HidKeyboard.Status.NO_PERMISSION -> Color(0xFFC62828) to "Berechtigung fehlt"
    HidKeyboard.Status.ERROR -> Color(0xFFC62828) to "Fehler"
}
