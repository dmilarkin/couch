package app.couch.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.EpgEntry
import app.couch.tv.data.Item
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NameWidth = 150.dp
private val PerMinute = 3.dp
private const val WINDOW_MIN = 180

/**
 * The TV guide: channels down the side, three hours across, starting half an hour ago.
 * OK on what's on now tunes in; on a past programme with a recording (⟲) it plays from the start.
 */
@Composable
fun GuideGrid(app: CouchApp, nav: Nav, channels: List<Item>, state: LazyListState, onNote: (String) -> Unit) {
    // The window moves on by itself every minute.
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis() / 1000
        }
    }
    // Hours moved back (for catch-up) or forward from now.
    var shift by remember { mutableIntStateOf(nav.guideShift) }
    val windowStart = (now - 30 * 60) / 1800 * 1800 + shift * 3600L
    val windowEnd = windowStart + WINDOW_MIN * 60L
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val day = remember { SimpleDateFormat("EEE d MMM", Locale.getDefault()) }
    fun move(h: Int) {
        shift = (shift + h).coerceIn(-7 * 24, 24)
        nav.guideShift = shift
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GuideButton("◀  Earlier") { move(-2) }
            Spacer(Modifier.width(8.dp))
            GuideButton("Now", enabled = shift != 0) { move(-shift) }
            Spacer(Modifier.width(8.dp))
            GuideButton("Later  ▶") { move(2) }
            Spacer(Modifier.width(16.dp))
            Text(
                if (shift == 0) "On now" else day.format(Date(windowStart * 1000)),
                fontSize = 13.sp,
                color = Muted,
            )
            Spacer(Modifier.width(16.dp))
            Text("⟲ recorded, OK to watch from the start", fontSize = 12.sp, color = Faint)
        }
        Row(Modifier.padding(start = NameWidth, bottom = 6.dp)) {
            for (i in 0 until WINDOW_MIN / 30) {
                Text(
                    clock.format(Date((windowStart + i * 1800L) * 1000)),
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.width(PerMinute * 30),
                )
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().fillMaxHeight(),
            state = state,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 30.dp),
        ) {
            items(channels, key = { it.id }) { ch ->
                GuideRow(app, nav, ch, channels, windowStart, windowEnd, now, onNote)
            }
        }
    }
}

@Composable
private fun GuideRow(
    app: CouchApp,
    nav: Nav,
    ch: Item,
    channels: List<Item>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    onNote: (String) -> Unit,
) {
    var entries by remember(ch.id) { mutableStateOf<List<EpgEntry>?>(null) }
    var days by remember(ch.id) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // Loads as the row comes on screen; scrolling quickly past costs nothing.
    LaunchedEffect(ch.id) {
        delay(200)
        days = app.repo.catchupDays(ch.id)
        entries = app.repo.guide(ch)
    }
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    fun tuneIn() = scope.launchSafe { app.repo.livePlay(ch.id, channels.map { it.id })?.let { nav.play(it) } }

    Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(NameWidth).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ch.num > 0) Text(ch.num.toString(), fontSize = 12.sp, color = Faint, modifier = Modifier.width(34.dp))
            Text(ch.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
        }
        Box(Modifier.width(PerMinute * WINDOW_MIN).fillMaxHeight()) {
            val shown = entries.orEmpty().filter { it.end > windowStart && it.start < windowEnd && it.end > it.start }
            if (shown.isEmpty()) {
                GuideBlock(
                    text = if (entries == null) "…" else "No guide · press OK to watch",
                    x = 0.dp,
                    w = PerMinute * WINDOW_MIN,
                    now = true,
                    past = false,
                    recorded = false,
                ) { tuneIn() }
            } else {
                shown.forEach { e ->
                    val s = maxOf(e.start, windowStart)
                    val en = minOf(e.end, windowEnd)
                    val isNow = e.start <= now && e.end > now
                    val past = e.end <= now
                    val recorded = past && days > 0 && e.start > now - days * 86_400L && (e.archived || e.startLocal != null)
                    GuideBlock(
                        text = e.title.ifBlank { ch.title },
                        x = PerMinute * ((s - windowStart) / 60f),
                        w = PerMinute * ((en - s) / 60f) - 3.dp,
                        now = isNow,
                        past = past,
                        recorded = recorded,
                    ) {
                        when {
                            isNow -> tuneIn()
                            recorded -> scope.launchSafe { app.repo.catchupPlay(ch, e)?.let { nav.play(it) } }
                            past -> onNote("${ch.title} doesn't keep recordings of past programmes")
                            else -> onNote("${e.title} starts at ${clock.format(Date(e.start * 1000))}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = { if (enabled) onClick() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = if (enabled) 0.1f else 0.04f),
            contentColor = if (enabled) Color.White else Faint,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Text(text, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

@Composable
private fun GuideBlock(text: String, x: Dp, w: Dp, now: Boolean, past: Boolean, recorded: Boolean, onClick: () -> Unit) {
    if (w < 6.dp) return
    Surface(
        onClick = onClick,
        modifier = Modifier.offset(x = x).width(w).fillMaxHeight(),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                now -> Color.White.copy(alpha = 0.16f)
                past -> Color.White.copy(alpha = 0.04f)
                else -> Color.White.copy(alpha = 0.08f)
            },
            contentColor = if (past && !recorded) Faint else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (recorded) Text("⟲ ", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
            Spacer(Modifier.width(2.dp))
        }
    }
}
