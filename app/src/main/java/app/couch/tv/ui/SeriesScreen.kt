package app.couch.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.EpisodeInfo
import app.couch.tv.data.Progress
import app.couch.tv.data.SeriesDetails
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import app.couch.tv.data.ArtService
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay

@Composable
fun SeriesScreen(app: CouchApp, nav: Nav, id: String) {
    // Show the last copy right away when coming back (e.g. from the player), then refresh it.
    var d by remember { mutableStateOf(nav.details[id] as? SeriesDetails) }
    val hadCache = remember { d != null }
    val lastEp = remember { nav.focusMemory["series-$id"] }
    val epFocus = remember { FocusRequester() }
    var error by remember { mutableStateOf<String?>(null) }
    var season by remember { mutableIntStateOf(nav.seasonMemory[id] ?: -1) }
    var fav by remember { mutableStateOf(false) }
    var planned by remember { mutableStateOf(d?.planned == true) }
    var focusedEp by remember { mutableStateOf<EpisodeInfo?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val playFocus = remember { FocusRequester() }
    var art by remember { mutableStateOf<ArtService.Art?>(null) }
    val watchedSet by app.repo.watched.collectAsState()
    // Hold OK on an episode for its menu (mark watched, play from the start).
    var menuFor by remember { mutableStateOf<EpisodeInfo?>(null) }

    LaunchedEffect(d?.item?.id) {
        val it = d?.item ?: return@LaunchedEffect
        art = app.art.peek(it)
        art = try {
            app.art.get(it, needLogo = true) ?: art
        } catch (e: Exception) {
            art
        }
    }

    // After a few seconds here, a quiet preview of the episode you're up to starts in the corner.
    val upTo = d?.resume
    val preview = rememberPreview(app, upTo?.episode?.id) {
        val target = upTo ?: return@rememberPreview null
        val r = app.repo.episodePlay(id, target.episode.id, resume = false) ?: return@rememberPreview null
        val len = target.episode.durationSecs * 1000L
        var start = maxOf(60_000L, target.positionMs)
        if (len > 0) start = start.coerceAtMost((len - 120_000L).coerceAtLeast(0L))
        r.url to start
    }

    suspend fun reload() {
        app.repo.seriesDetails(id)?.let {
            d = it
            nav.details[id] = it
        }
    }

    // Back on this page: focus the episode you came from, otherwise the Play button.
    suspend fun focusStart() {
        val inSeason = d?.info?.seasons?.firstOrNull { it.number == season }?.episodes?.any { it.id == lastEp } == true
        if (lastEp != null && inSeason) epFocus.tryFocus(150) else playFocus.tryFocus(120)
    }

    LaunchedEffect(season) { if (season >= 0) nav.seasonMemory[id] = season }

    LaunchedEffect(id) {
        if (hadCache) {
            fav = d?.favorite == true
            planned = d?.planned == true
            focusStart()
        }
        try {
            val r = app.repo.seriesDetails(id)
            if (r == null) {
                error = "This series isn't in your library anymore."
            } else {
                d = r
                nav.details[id] = r
                fav = r.favorite
                planned = r.planned
                if (season < 0) season = r.resume?.episode?.season ?: r.info.seasons.firstOrNull { it.number > 0 }?.number ?: r.info.seasons.firstOrNull()?.number ?: 1
                if (!hadCache) focusStart()
            }
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load episodes"
        }
    }

    val details = d
    if (details == null) {
        val e = error
        if (e != null) MessageBox("Couldn't load this series", e, "Back") { nav.pop() } else Centered { Spinner() }
        return
    }
    val item = details.item
    val info = details.info
    val meta = details.meta
    val seasons = info.seasons
    val current = seasons.firstOrNull { it.number == season } ?: seasons.firstOrNull()

    val isWatched = item.groupKey in watchedSet

    fun playEpisode(ep: EpisodeInfo, resume: Boolean = true) {
        scope.launchSafe {
            val r = app.repo.episodePlay(item.id, ep.id, resume) ?: return@launchSafe
            if (preview.canHandOff(r.url)) {
                preview.expanding = true
                delay(280)
                preview.handOff()
            }
            nav.play(r)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(art?.backdrop ?: meta?.backdrop ?: info.backdrop ?: item.backdrop ?: info.poster ?: item.poster)
        DetailsLayout(
            topPadding = 52.dp,
            top = {
                Column(Modifier.padding(horizontal = ScreenPad).width(520.dp)) {
                    TitleArt(item.title, art?.logo)
                    Spacer(Modifier.height(8.dp))
                    MetaLine(
                        listOfNotNull(
                            (item.year.takeIf { it > 0 } ?: info.year.takeIf { it > 0 })?.toString(),
                            "${seasons.count { it.number > 0 }.coerceAtLeast(1)} season" + if (seasons.count { it.number > 0 } > 1) "s" else "",
                            (info.genre ?: meta?.genres?.joinToString(", "))?.takeIf { it.isNotBlank() },
                            item.lang,
                        ),
                    )
                    RatingsLine(item.rating, info.rating, meta)
                    Spacer(Modifier.height(12.dp))
                    val ep = focusedEp
                    if (ep != null) {
                        Text(
                            "S${ep.season} E${ep.number}  ·  ${ep.title}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    val plot = ep?.plot ?: meta?.overview ?: info.plot ?: item.plot
                    if (plot != null) {
                        PlotText(plot, if (ep != null) "S${ep.season} E${ep.number} · ${ep.title}" else item.title, maxLines = 3)
                    }
                }
                Row(Modifier.padding(start = ScreenPad, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val r = details.resume
                    if (r != null) {
                        val label = if (r.positionMs > 0) "▶  ${r.label} · ${formatTime(r.positionMs)}" else "▶  ${r.label}"
                        ActionButton(label, Modifier.focusRequester(playFocus), primary = true) {
                            nav.focusMemory.remove("series-$id") // come back to this button
                            playEpisode(r.episode, true)
                        }
                    }
                    ActionButton(if (planned) "✓  Plan to Watch" else "+  Plan to Watch") {
                        scope.launchSafe { planned = app.repo.togglePlanned(item.id) }
                    }
                    ActionButton(if (fav) "✓  My List" else "+  My List") {
                        scope.launchSafe { fav = app.repo.toggleFavorite(item.id) }
                    }
                    ActionButton(if (isWatched) "✓  Watched" else "Mark watched") {
                        scope.launchSafe {
                            app.repo.setWatched(item.id, !isWatched)
                            reload()
                        }
                    }
                    val trailer = info.trailer
                    if (!trailer.isNullOrBlank()) ActionButton("Trailer") { openTrailer(ctx, trailer) }
                }
                if (details.versions.size > 1) {
                    val quality = rememberVersionQualities(app, details.versions.map { it.id })
                    Column(Modifier.padding(start = ScreenPad, top = 18.dp)) {
                        Text("Version", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(details.versions, key = { it.id }) { v ->
                                VersionChip(app.repo.versionLabel(v), quality?.get(v.id), loading = quality == null, selected = v.id == item.id) {
                                    if (v.id != item.id) nav.replaceTop(Screen.Show(v.id))
                                }
                            }
                        }
                    }
                }
            },
            bottom = {
                if (seasons.size > 1) {
                    LazyRow(
                        Modifier.padding(top = 22.dp),
                        contentPadding = PaddingValues(horizontal = ScreenPad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(seasons, key = { it.number }) { s ->
                            ActionButton(
                                s.name,
                                small = true,
                                selected = s.number == current?.number,
                                onFocus = { season = s.number },
                            ) { season = s.number }
                        }
                    }
                }
                if (current != null) {
                    val epState = nav.list("eps-$id-${current.number}")
                    LaunchedEffect(current.number) {
                        // First visit: start the row at the episode you're up to.
                        if (lastEp == null && epState.firstVisibleItemIndex == 0) {
                            val idx = current.episodes.indexOfFirst { it.id == details.resume?.episode?.id }
                            if (idx > 0) epState.scrollToItem(idx)
                        }
                    }
                    LazyRow(
                        state = epState,
                        modifier = Modifier.padding(top = 16.dp),
                        contentPadding = PaddingValues(horizontal = ScreenPad),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(current.episodes) { ep ->
                            EpisodeCard(
                                ep,
                                details.progress[ep.id],
                                modifier = if (ep.id == lastEp) Modifier.focusRequester(epFocus) else Modifier,
                                onFocus = {
                                    focusedEp = ep
                                    nav.focusMemory["series-$id"] = ep.id
                                },
                                onLongClick = { menuFor = ep },
                            ) { playEpisode(ep) }
                        }
                    }
                }
                Text(
                    "Hold OK on an episode to mark it, or its season, as watched",
                    fontSize = 12.sp,
                    color = Faint,
                    modifier = Modifier.padding(start = ScreenPad, top = 10.dp),
                )
                val people = splitNames(info.cast ?: meta?.cast)
                if (people.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    PeopleChips(people) { nav.searchFor(it) }
                }
            },
        )
        PreviewWindow(preview)

        menuFor?.let { ep ->
            val done = details.progress[ep.id]?.finished == true
            val seasonEps = seasons.firstOrNull { it.number == ep.season }?.episodes.orEmpty()
            val seasonDone = seasonEps.isNotEmpty() && seasonEps.all { details.progress[it.id]?.finished == true }
            val flat = seasons.filter { it.number > 0 }.flatMap { it.episodes }.ifEmpty { seasons.flatMap { it.episodes } }
            val earlier = flat.takeWhile { it.id != ep.id }
            val options = buildList {
                add(Opt(EpAction.PlayFromStart, "Play from the start"))
                add(Opt(if (done) EpAction.Unwatch else EpAction.Watch, if (done) "Mark as unwatched" else "Mark as watched"))
                if (earlier.isNotEmpty()) add(Opt(EpAction.WatchEarlier, "Mark earlier episodes as watched", "${earlier.size} episodes before this one"))
                add(
                    Opt(
                        if (seasonDone) EpAction.UnwatchSeason else EpAction.WatchSeason,
                        if (seasonDone) "Mark season ${ep.season} as unwatched" else "Mark season ${ep.season} as watched",
                    ),
                )
            }
            SidePanel(
                title = "S${ep.season} E${ep.number} · ${ep.title}",
                options = options,
                isSelected = { false },
                onSelect = { a ->
                    menuFor = null
                    when (a) {
                        EpAction.PlayFromStart -> playEpisode(ep, resume = false)
                        else -> scope.launchSafe {
                            when (a) {
                                EpAction.Watch -> app.repo.setEpisodesWatched(item.id, listOf(ep.id), true)
                                EpAction.Unwatch -> app.repo.setEpisodesWatched(item.id, listOf(ep.id), false)
                                EpAction.WatchEarlier -> app.repo.setEpisodesWatched(item.id, earlier.map { it.id }, true)
                                EpAction.WatchSeason -> app.repo.setEpisodesWatched(item.id, seasonEps.map { it.id }, true)
                                EpAction.UnwatchSeason -> app.repo.setEpisodesWatched(item.id, seasonEps.map { it.id }, false)
                                EpAction.PlayFromStart -> Unit
                            }
                            reload()
                        }
                    }
                },
                onDismiss = { menuFor = null },
            )
        }
    }
}

private enum class EpAction { PlayFromStart, Watch, Unwatch, WatchEarlier, WatchSeason, UnwatchSeason }

@Composable
private fun EpisodeCard(
    ep: EpisodeInfo,
    progress: Progress?,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.width(236.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = shape)),
            colors = ClickableSurfaceDefaults.colors(containerColor = CardBg, focusedContainerColor = CardBg),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("E${ep.number}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Faint)
            }
            if (ep.image != null) {
                AsyncImage(model = ep.image, contentDescription = ep.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(shape))
            }
            val watched = progress?.finished == true
            if (watched) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) { Text("✓", fontSize = 12.sp, color = Color.White) }
            }
            if (progress != null && !progress.finished && progress.durationMs > 0 && progress.positionMs > 0) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((progress.positionMs.toFloat() / progress.durationMs).coerceIn(0.03f, 1f))
                            .fillMaxHeight()
                            .background(Accent),
                    )
                }
            }
        }
        Text(
            "${ep.number}. ${ep.title}",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (focused) Color.White else Muted,
            modifier = Modifier.padding(top = 8.dp),
        )
        val dur = formatRuntime(ep.durationSecs / 60)
        if (dur != null) Text(dur, fontSize = 12.sp, color = Faint)
    }
}
