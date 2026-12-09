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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Category
import app.couch.tv.data.EpgEntry
import app.couch.tv.data.Item
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Live TV: categories on the left, channels in the middle, what's on now and next on the right. */
@Composable
fun LiveScreen(app: CouchApp, nav: Nav) {
    var cats by remember { mutableStateOf(nav.liveCats ?: emptyList()) }
    var loaded by remember { mutableStateOf(nav.liveCats != null) }
    var selectedCat by remember { mutableStateOf(nav.liveCategory) }
    var pendingCat by remember { mutableStateOf(nav.liveCategory) }
    var channels by remember { mutableStateOf(nav.liveChannels?.takeIf { it.first == nav.liveCategory }?.second ?: emptyList()) }
    val lastChannel = remember { nav.focusMemory["live"] }
    val channelFocus = remember { FocusRequester() }
    var focusedCh by remember { mutableStateOf<Item?>(null) }
    var epg by remember { mutableStateOf<List<EpgEntry>>(emptyList()) }
    var catchupDays by remember { mutableStateOf(0) }
    var favNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val sync by app.sync.state.collectAsState()
    // The TV guide replaces the channel list and the details when switched on (remembered).
    var guide by remember { mutableStateOf(nav.liveGuide) }
    val catMemory = rememberFocusMemory()
    val chMemory = rememberFocusMemory()
    // Typing a channel number on the remote tunes straight in.
    val numbers = rememberNumberEntry { n ->
        val req = app.repo.liveByNumber(n)
        if (req != null) nav.play(req) else favNote = "No channel $n"
    }

    LaunchedEffect(sync.finishedAt) {
        cats = app.repo.liveCategories()
        nav.liveCats = cats
        loaded = true
        if (selectedCat == null || cats.none { it.id == selectedCat }) {
            selectedCat = cats.firstOrNull()?.id
            pendingCat = selectedCat
        }
    }
    LaunchedEffect(pendingCat) {
        delay(250)
        if (pendingCat != null) selectedCat = pendingCat
    }
    LaunchedEffect(selectedCat, sync.finishedAt) {
        val c = selectedCat ?: return@LaunchedEffect
        nav.liveCategory = c
        val list = app.repo.channels(c)
        channels = list
        nav.liveChannels = c to list
    }
    // Back from watching: put focus on the channel you were on.
    LaunchedEffect(channels.isNotEmpty()) {
        if (lastChannel != null && channels.any { it.id == lastChannel }) channelFocus.tryFocus(120)
    }
    LaunchedEffect(focusedCh?.id) {
        epg = emptyList()
        catchupDays = 0
        val ch = focusedCh ?: return@LaunchedEffect
        delay(400)
        epg = app.repo.epg(ch)
        catchupDays = app.repo.catchupDays(ch.id)
    }
    LaunchedEffect(favNote) {
        if (favNote != null) {
            delay(2000)
            favNote = null
        }
    }

    if (cats.isEmpty() && !loaded) {
        Centered { Spinner() }
        return
    }
    if (cats.isEmpty()) {
        MessageBox("No live channels", if (sync.running) "Still loading your library…" else "Your provider has no live TV, or it's hidden by the library filter.")
        return
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val d = digitOf(e.key)
            when {
                d != null -> {
                    numbers.type(d)
                    true
                }
                numbers.active && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) -> {
                    numbers.take()?.let { n -> scope.launchSafe { app.repo.liveByNumber(n)?.let { nav.play(it) } ?: run { favNote = "No channel $n" } } }
                    true
                }
                else -> false
            }
        },
    ) {
    Row(Modifier.fillMaxSize().padding(top = TopBarHeight + QrOverhang, start = ScreenPad, end = ScreenPad)) {
        LazyColumn(
            Modifier.width(if (guide) 180.dp else 230.dp).fillMaxHeight().restoreFocus(catMemory),
            state = nav.list("live-cats"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 30.dp),
        ) {
            item(key = "__guide") {
                ListRow(
                    text = if (guide) "☰  Channel list" else "▦  TV guide",
                    modifier = Modifier.focusKey(catMemory, "__guide"),
                    selected = false,
                    onFocus = {},
                    onClick = {
                        guide = !guide
                        nav.liveGuide = guide
                    },
                )
            }
            items(cats, key = { it.id }) { c ->
                ListRow(
                    text = c.name,
                    modifier = Modifier.focusKey(catMemory, c.id),
                    selected = c.id == selectedCat,
                    onFocus = { pendingCat = c.id },
                    onClick = { selectedCat = c.id },
                )
            }
        }
        Spacer(Modifier.width(18.dp))
        if (guide) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                GuideGrid(app, nav, channels, nav.list("guide-$selectedCat")) { favNote = it }
            }
            favNote?.let { Text(it, fontSize = 13.sp, color = Accent, modifier = Modifier.padding(start = 12.dp, top = 8.dp)) }
        } else {
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight().restoreFocus(chMemory),
            state = nav.list("live-ch-$selectedCat"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 30.dp),
        ) {
            items(channels, key = { it.id }) { ch ->
                ChannelRow(
                    ch = ch,
                    modifier = (if (ch.id == lastChannel) Modifier.focusRequester(channelFocus) else Modifier).focusKey(chMemory, ch.id),
                    onFocus = {
                        focusedCh = ch
                        nav.focusMemory["live"] = ch.id
                    },
                    onLongClick = {
                        scope.launchSafe {
                            val on = app.repo.toggleFavorite(ch.id)
                            favNote = if (on) "Added ${ch.title} to Favorites" else "Removed ${ch.title} from Favorites"
                        }
                    },
                    onClick = {
                        scope.launchSafe { app.repo.livePlay(ch.id, channels.map { it.id })?.let { nav.play(it) } }
                    },
                )
            }
        }
        Spacer(Modifier.width(22.dp))
        Column(Modifier.width(300.dp).fillMaxHeight().padding(top = 8.dp)) {
            val ch = focusedCh
            if (ch != null) {
                Box(Modifier.size(width = 120.dp, height = 68.dp).background(CardBg, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    if (ch.poster != null) {
                        AsyncImage(model = ch.poster, contentDescription = ch.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                    } else {
                        Text(ch.title.take(3), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(ch.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
                Spacer(Modifier.height(14.dp))
                if (epg.isEmpty()) {
                    Text("No guide information", fontSize = 13.sp, color = Faint)
                } else {
                    epg.take(4).forEachIndexed { i, e ->
                        Text(
                            (if (i == 0) "Now  " else "") + timeRange(e),
                            fontSize = 12.sp,
                            color = if (i == 0) Accent else Muted,
                            modifier = Modifier.padding(top = if (i == 0) 0.dp else 12.dp),
                        )
                        Text(e.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (i == 0 && e.description.isNotBlank()) {
                            Text(e.description, fontSize = 13.sp, color = Muted, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (catchupDays > 0) {
                    Text(
                        "⟲ Catch-up: the last ${if (catchupDays == 1) "day" else "$catchupDays days"} can be watched from the TV guide",
                        fontSize = 12.sp,
                        color = Muted,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                val numHint = if (ch.num > 0) " · Channel ${ch.num}, type the number to jump" else ""
                Text("Hold OK to add to Favorites$numHint", fontSize = 12.sp, color = Faint, modifier = Modifier.padding(bottom = 24.dp))
            }
            favNote?.let { Text(it, fontSize = 13.sp, color = Accent, modifier = Modifier.padding(bottom = 8.dp)) }
        }
        }
    }
    NumberOverlay(numbers, Modifier.align(Alignment.TopEnd).padding(top = TopBarHeight + QrOverhang, end = ScreenPad))
    }
}

private val hhmm = SimpleDateFormat("HH:mm", Locale.getDefault())

private fun timeRange(e: EpgEntry): String =
    if (e.start <= 0) "" else hhmm.format(Date(e.start * 1000)) + if (e.end > 0) " – " + hhmm.format(Date(e.end * 1000)) else ""

@Composable
private fun ListRow(text: String, selected: Boolean, modifier: Modifier = Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent,
            contentColor = if (selected) Color.White else Muted,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Text(
            text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ChannelRow(ch: Item, modifier: Modifier = Modifier, onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.05f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ch.num > 0) ch.num.toString() else "", fontSize = 13.sp, modifier = Modifier.width(42.dp))
            Box(Modifier.size(width = 54.dp, height = 32.dp), contentAlignment = Alignment.Center) {
                if (ch.poster != null) {
                    AsyncImage(model = ch.poster, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }
            Text(ch.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f))
            ch.quality?.let { Text(it, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp)) }
        }
    }
}
