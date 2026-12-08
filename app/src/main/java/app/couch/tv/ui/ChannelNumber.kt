package app.couch.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** The digit on a number key of the remote, or null. */
fun digitOf(key: Key): Int? = when (key) {
    Key.Zero, Key.NumPad0 -> 0
    Key.One, Key.NumPad1 -> 1
    Key.Two, Key.NumPad2 -> 2
    Key.Three, Key.NumPad3 -> 3
    Key.Four, Key.NumPad4 -> 4
    Key.Five, Key.NumPad5 -> 5
    Key.Six, Key.NumPad6 -> 6
    Key.Seven, Key.NumPad7 -> 7
    Key.Eight, Key.NumPad8 -> 8
    Key.Nine, Key.NumPad9 -> 9
    else -> null
}

/** A channel number being typed on the remote. It goes to the channel after a short pause, or on OK. */
class NumberEntry {
    var text by mutableStateOf("")
        private set
    var presses by mutableIntStateOf(0)
        private set

    val active get() = text.isNotEmpty()

    fun type(d: Int) {
        if (text.length >= 4) text = ""
        text += d.toString()
        presses++
    }

    /** The typed number, clearing the entry. */
    fun take(): Int? = text.toIntOrNull()?.takeIf { it > 0 }.also { text = "" }
}

@Composable
fun rememberNumberEntry(onNumber: suspend (Int) -> Unit): NumberEntry {
    val entry = remember { NumberEntry() }
    val go by rememberUpdatedState(onNumber)
    LaunchedEffect(entry.presses) {
        if (!entry.active) return@LaunchedEffect
        delay(if (entry.text.length >= 4) 400 else 1_800)
        entry.take()?.let { go(it) }
    }
    return entry
}

/** The number being typed, big in the corner like a TV's own. */
@Composable
fun NumberOverlay(entry: NumberEntry, modifier: Modifier = Modifier) {
    if (!entry.active) return
    Box(
        modifier
            .background(PanelBg.copy(alpha = 0.95f), RoundedCornerShape(14.dp))
            .padding(horizontal = 22.dp, vertical = 10.dp),
    ) {
        Text(entry.text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
    }
}
