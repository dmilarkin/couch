package app.couch.tv.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.EpgEntry
import app.couch.tv.data.Item
import app.couch.tv.data.PlayRequest
import app.couch.tv.data.Repo
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
private fun hhmm(s: Long) = clock.format(Date(s * 1000))

/** How far into a programme we are, 0 to 1. */
private fun progressOf(e: EpgEntry): Float {
    val now = System.currentTimeMillis() / 1000
    if (e.end <= e.start) return 0f
    return ((now - e.start).toFloat() / (e.end - e.start)).coerceIn(0f, 1f)
}

/**
 * What a TV shows when you change channel: number, logo and name, what's on now with how far
 * along it is, and what's next. Disappears on its own after a few seconds.
 */
@Composable
fun ChannelBanner(item: Item?, name: String, category: String?, now: EpgEntry?, next: EpgEntry?, catchup: Boolean, modifier: Modifier = Modifier) {
    // One calm card: who you're watching, what's on, and what's next. Nothing else.
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
            .padding(start = ScreenPad, end = ScreenPad, top = 60.dp, bottom = 30.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xE6101014), RoundedCornerShape(20.dp))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(width = 96.dp, height = 56.dp).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (item?.poster != null) {
                    AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                } else {
                    Text(name.take(2).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Muted)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if ((item?.num ?: 0) > 0) {
                        Text(item!!.num.toString(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.padding(end = 10.dp))
                    }
                    Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (!category.isNullOrBlank()) Text("  ·  $category", fontSize = 13.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    now?.title ?: "No guide for this channel",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (now != null) Color.White else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (now != null && now.end > now.start) {
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(hhmm(now.start), fontSize = 12.sp, color = Faint)
                        Box(Modifier.padding(horizontal = 10.dp).weight(1f).height(3.dp).background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(2.dp))) {
                            Box(Modifier.fillMaxWidth(progressOf(now).coerceAtLeast(0.01f)).fillMaxHeight().background(Color.White, RoundedCornerShape(2.dp)))
                        }
                        Text(hhmm(now.end), fontSize = 12.sp, color = Faint)
                    }
                }
            }
            Spacer(Modifier.width(28.dp))
            Column(Modifier.width(300.dp), horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (catchup) Text("Catch-up", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(end = 10.dp))
                    Box(Modifier.background(Danger, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (next != null) {
                    Text("Next at ${hhmm(next.start)}", fontSize = 12.sp, color = Faint, modifier = Modifier.padding(top = 10.dp))
                    Text(next.title, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                }
            }
        }
    }
}

private enum class ListSource { Current, Favorites, MostWatched }

/**
 * The channel list over live TV: the list you're zapping through, your Favorites, and Most
 * watched (picked for you from what you watch). Left and Right switch lists, OK tunes in, holding
 * OK adds or removes a Favorite.
 */
@Composable
fun ChannelListOverlay(
    app: CouchApp,
    current: PlayRequest,
    onPick: (Item, List<Item>) -> Unit,
    onToggleFavorite: (Item) -> Unit,
    onClose: () -> Unit,
) {
    var lists by remember { mutableStateOf<Map<ListSource, List<Item>>?>(null) }
    var src by remember { mutableStateOf(ListSource.Current) }
    var favTick by remember { mutableStateOf(0) }
    LaunchedEffect(favTick) {
        val ids = current.channels.ifEmpty { listOf(current.itemId) }
        val byId = ids.chunked(400).flatMap { app.db.items().getAll(it) }.associateBy { it.id }
        lists = mapOf(
            ListSource.Current to ids.mapNotNull { byId[it] },
            ListSource.Favorites to app.repo.channels(Repo.FAV_CAT),
            ListSource.MostWatched to app.repo.mostWatched(),
        )
    }
    BackHandler { onClose() }

    val available = lists?.filter { it.key == ListSource.Current || it.value.isNotEmpty() }?.keys?.toList() ?: listOf(ListSource.Current)
    fun label(s: ListSource) = when (s) {
        ListSource.Current -> current.subtitle?.takeIf { it.isNotBlank() } ?: "This list"
        ListSource.Favorites -> "★ Favorites"
        ListSource.MostWatched -> "◷ Most watched"
    }
    val shown = lists?.get(src).orEmpty()
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val currentIndex = shown.indexOfFirst { it.id == current.itemId }.coerceAtLeast(0)
    LaunchedEffect(src, lists != null) {
        if (shown.isEmpty()) return@LaunchedEffect
        listState.scrollToItem((currentIndex - 3).coerceAtLeast(0))
        focus.tryFocus(80)
    }

    Row(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val dir = when (e.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                else -> 0
            }
            if (dir == 0 || available.size < 2) return@onPreviewKeyEvent dir != 0
            val i = available.indexOf(src).coerceAtLeast(0)
            src = available[(i + dir + available.size) % available.size]
            true
        },
    ) {
        Column(
            Modifier
                .width(560.dp)
                .fillMaxHeight()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.82f))))
                .padding(start = ScreenPad, end = 24.dp, top = 36.dp),
        ) {
            Text("Channels", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(top = 12.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { s ->
                    val on = s == src
                    Box(
                        Modifier
                            .background(if (on) Color.White else Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(label(s), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.Black else Color.White, maxLines = 1)
                    }
                }
            }
            if (lists == null) {
                Text("Loading…", color = Muted, fontSize = 14.sp)
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    itemsIndexed(shown, key = { _, it -> it.id }) { i, ch ->
                        ChannelLine(
                            app,
                            ch,
                            playing = ch.id == current.itemId,
                            modifier = if (i == currentIndex) Modifier.focusRequester(focus) else Modifier,
                            onLongClick = {
                                onToggleFavorite(ch)
                                favTick++
                            },
                        ) { onPick(ch, shown) }
                    }
                }
            }
            Text(
                if (available.size > 1) "◀ ▶ switch list  ·  hold OK for Favorites" else "Hold OK on a channel to add it to Favorites",
                fontSize = 12.sp,
                color = Faint,
                modifier = Modifier.padding(vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun ChannelLine(app: CouchApp, ch: Item, playing: Boolean, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    var now by remember(ch.id) { mutableStateOf<EpgEntry?>(null) }
    // What's on, for the rows you stop on (scrolling quickly past costs nothing).
    LaunchedEffect(ch.id) {
        delay(300)
        now = app.repo.epg(ch).firstOrNull()
    }
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (playing) Color.White.copy(alpha = 0.12f) else Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ch.num > 0) ch.num.toString() else "", fontSize = 13.sp, modifier = Modifier.width(40.dp), color = LocalContentColor.current.copy(alpha = 0.6f))
            Box(Modifier.size(width = 56.dp, height = 32.dp), contentAlignment = Alignment.Center) {
                if (ch.poster != null) AsyncImage(model = ch.poster, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ch.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val n = now
                if (n != null) {
                    Text(n.title, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.6f))
                    if (n.end > n.start) {
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth(0.7f).height(2.dp).background(LocalContentColor.current.copy(alpha = 0.2f))) {
                            Box(Modifier.fillMaxWidth(progressOf(n).coerceAtLeast(0.01f)).fillMaxHeight().background(Accent))
                        }
                    }
                }
            }
            if (playing) Box(Modifier.padding(start = 8.dp).size(8.dp).background(Danger, CircleShape))
        }
    }
}
