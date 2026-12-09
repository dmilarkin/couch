package app.couch.tv.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.CrashLog
import app.couch.tv.data.ArtService
import app.couch.tv.data.Card
import app.couch.tv.data.Peek
import app.couch.tv.data.Repo
import app.couch.tv.data.Row as DataRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Apple TV style home: the focused poster's backdrop fills the screen, rows of shelves below. */
@Composable
fun HomeScreen(app: CouchApp, nav: Nav) {
    var localRows by remember { mutableStateOf(nav.homeRows) }
    var discoverRows by remember { mutableStateOf(nav.homeDiscover ?: emptyList()) }
    val cfg by app.prefs.config.collectAsState()
    val provider by app.provider.status.collectAsState()
    val rows = localRows?.let { Repo.mergeHome(it, discoverRows, cfg) }
    val sync by app.sync.state.collectAsState()
    val homeVersion by app.bus.homeVersion.collectAsState()
    val scope = rememberCoroutineScope()
    var menuFor by remember { mutableStateOf<Card?>(null) }

    LaunchedEffect(sync.finishedAt, homeVersion) {
        val fresh = try {
            app.repo.homeRows()
        } catch (e: Exception) {
            if (e !is CancellationException) CrashLog.note(e)
            return@LaunchedEffect
        }
        nav.homeRows = fresh
        localRows = fresh
    }
    // Trending and "best of" rows come from the internet, so they load separately and slot in when ready.
    // Right after Couch starts, last time's rows show at once while the fresh ones load.
    LaunchedEffect(sync.finishedAt) {
        if (nav.homeDiscover == null && discoverRows.isEmpty()) {
            val snap = try {
                app.discover.homeSnapshot()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                emptyList()
            }
            if (snap.isNotEmpty()) discoverRows = snap
        }
        val d = try {
            app.discover.homeRows()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            emptyList()
        }
        nav.homeDiscover = d
        discoverRows = d
    }

    var focused by remember { mutableStateOf<Card?>(null) }
    var peek by remember { mutableStateOf<Peek?>(null) }
    var heroArt by remember { mutableStateOf<ArtService.Art?>(null) }
    // The big picture behind Home follows focus only once it rests on a title, so sweeping along
    // a row doesn't load (and fade) a full-screen image for every poster passed on the way.
    var backdrop by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focused?.id) {
        val c = focused ?: return@LaunchedEffect
        peek = null
        delay(220)
        val item = c.item ?: app.db.items().get(c.id)
        heroArt = item?.let { app.art.peek(it) }
        backdrop = heroArt?.backdrop ?: c.item?.backdrop ?: c.image?.takeIf { c.wide } ?: backdrop
        delay(250)
        peek = try {
            app.repo.peek(c)
        } catch (e: Exception) {
            null
        }
        // The title's logo and TMDB backdrop, Apple TV style.
        if (item != null) {
            heroArt = try {
                app.art.get(item, needLogo = true) ?: heroArt
            } catch (e: Exception) {
                heroArt
            }
        }
        backdrop = heroArt?.backdrop ?: peek?.backdrop ?: backdrop
    }

    val restore = remember { FocusRequester() }
    val memory = nav.focusMemory["home"]
    val restoreRowKey = memory?.substringBefore('|')
    val restoreCardId = memory?.substringAfter('|')

    LaunchedEffect(rows != null) {
        if (rows != null) restore.tryFocus(120)
    }

    Box(Modifier.fillMaxSize()) {
        val card = focused
        Backdrop(url = backdrop)

        val list = rows
        when {
            list == null -> SkeletonRows(4, top = TopBarHeight + 150.dp)
            list.isEmpty() -> MessageBox(
                "Your library is empty",
                if (sync.running) "Still loading, hang on…" else "Check the library filter in Settings, or refresh the library.",
            )
            else -> Column(Modifier.fillMaxSize().padding(top = TopBarHeight)) {
                ProviderBanner(provider)
                Hero(card, peek, heroArt?.logo)
                LazyColumn(
                    state = nav.list("home"),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 40.dp),
                ) {
                    items(list, key = { it.key }) { row: DataRow ->
                        val restoreHere = if (memory == null) {
                            if (row.key == list.first().key) row.cards.firstOrNull()?.id else null
                        } else if (row.key == restoreRowKey) {
                            restoreCardId
                        } else {
                            null
                        }
                        ContentRow(
                            row = row,
                            state = nav.list("home-row-${row.key}"),
                            restoreId = restoreHere,
                            restoreRequester = restore,
                            onFocus = { c ->
                                focused = c
                                nav.focusMemory["home"] = "${row.key}|${c.id}"
                            },
                            onClick = { c ->
                                val p = c.resume
                                if (p != null) {
                                    scope.launchSafe { app.repo.resume(p)?.let { nav.play(it) } }
                                } else if (c.id.startsWith("surprise:")) {
                                    scope.launchSafe {
                                        val pick = app.repo.surprise(c.id.substringAfter(':'))
                                        if (pick != null) nav.open(pick.id)
                                    }
                                } else if (c.id.startsWith("live:")) {
                                    scope.launchSafe { app.repo.livePlay(c.id)?.let { nav.play(it) } }
                                } else {
                                    nav.open(c.id)
                                }
                            },
                            onLongClick = { c ->
                                // Hold OK on Continue Watching for options (details, remove); on
                                // any other title for Plan to Watch, My List and Mark watched.
                                val it = c.item
                                if (c.resume != null) {
                                    menuFor = c
                                } else if (it != null && (it.kind == "movie" || it.kind == "series")) {
                                    nav.titleMenu = it
                                }
                            },
                        )
                    }
                }
            }
        }
        menuFor?.let { c ->
            SidePanel(
                title = c.title,
                options = listOf(
                    Opt(CwAction.Resume, "Resume"),
                    Opt(CwAction.Details, "Go to details"),
                    Opt(CwAction.Remove, "Remove from Continue Watching", "It comes back if you watch it again"),
                ),
                isSelected = { false },
                onSelect = { a ->
                    menuFor = null
                    when (a) {
                        CwAction.Resume -> c.resume?.let { p -> scope.launchSafe { app.repo.resume(p)?.let { nav.play(it) } } }
                        CwAction.Details -> nav.open(c.id)
                        CwAction.Remove -> scope.launchSafe {
                            app.repo.dismissContinue(c.id)
                            val fresh = app.repo.homeRows()
                            nav.homeRows = fresh
                            localRows = fresh
                            nav.focusMemory.remove("home")
                            restore.tryFocus(120)
                        }
                    }
                },
                onDismiss = { menuFor = null },
            )
        }
    }
}

private enum class CwAction { Resume, Details, Remove }

@Composable
private fun Hero(card: Card?, peek: Peek?, logo: String?) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(196.dp)
            .padding(start = ScreenPad, top = 14.dp, end = ScreenPad),
    ) {
        if (card != null) {
            TitleArt(card.title, logo, fontSize = 30.sp, maxWidth = 460.dp, logoHeight = 64.dp, maxLines = 1)
            val item = card.item
            val bits = listOfNotNull(
                if (card.resume != null) card.subtitle else null,
                item?.year?.takeIf { it > 0 }?.toString(),
                peek?.runtimeMin?.let { formatRuntime(it) },
                (peek?.genre ?: item?.genre?.trim(',')?.replace(",", ", "))?.takeIf { it.isNotBlank() },
                ratingText(peek?.rating?.takeIf { it > 0 } ?: item?.rating ?: 0.0),
                item?.lang,
                item?.quality,
            )
            Row(Modifier.padding(top = 6.dp)) {
                Text(bits.joinToString("  ·  "), fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            val plot = peek?.plot ?: item?.plot
            if (card.resume != null) {
                Text("Hold OK for options, like removing it from Continue Watching", fontSize = 12.sp, color = Faint, modifier = Modifier.padding(bottom = 6.dp))
            }
            if (plot != null) {
                Text(
                    plot,
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = if (card.resume != null) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 20.sp,
                    modifier = Modifier.width(520.dp),
                )
            }
        }
    }
}

/** A slim line above Home when the provider can't be reached, or the subscription is about to end. */
@Composable
private fun ProviderBanner(st: app.couch.tv.data.ProviderStatus) {
    val text = st.problem ?: st.expiry ?: return
    val color = if (st.problem != null) Color(0xFFFF453A) else Color(0xFFFF9F0A)
    Row(
        Modifier
            .padding(start = ScreenPad, end = ScreenPad + QrReserve, top = 4.dp)
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 13.sp, maxLines = 2, lineHeight = 17.sp)
    }
}
