package app.couch.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * Remembers which item of a list had focus, so moving back into the list lands on it.
 *
 * This replaces Compose's focusRestorer, which holds on to ("pins") the last item and crashes with
 * "Release should only be called once" when the list's contents change while focus is elsewhere,
 * for example switching category on the Live tab, or a library refresh. This version only keeps a
 * focus handle for items that are on screen, so a vanished item just means the usual first item.
 */
class FocusMemory {
    internal var last: Any? = null
    internal val live = HashMap<Any, FocusRequester>()

    /** Forget the remembered item (when the list is replaced by a different one). */
    fun reset() {
        last = null
    }
}

@Composable
fun rememberFocusMemory(): FocusMemory = remember { FocusMemory() }

/** On the list: entering it goes back to the last focused item while that item is still there. */
fun Modifier.restoreFocus(mem: FocusMemory): Modifier = focusProperties {
    enter = { mem.last?.let { k -> mem.live[k] } ?: FocusRequester.Default }
}

/** On each item of the list. */
@Composable
fun Modifier.focusKey(mem: FocusMemory, key: Any): Modifier {
    val r = remember(key) { FocusRequester() }
    DisposableEffect(mem, key) {
        mem.live[key] = r
        onDispose { if (mem.live[key] === r) mem.live.remove(key) }
    }
    return focusRequester(r).onFocusChanged { if (it.hasFocus) mem.last = key }
}
