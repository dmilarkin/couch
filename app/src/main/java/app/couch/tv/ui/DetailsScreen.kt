package app.couch.tv.ui

import app.couch.tv.data.TextTools
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.MetaInfo
import app.couch.tv.data.MovieDetails
import app.couch.tv.data.Row as DataRow
import kotlinx.coroutines.launch
import app.couch.tv.data.ArtService
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay

@Composable
fun MovieScreen(app: CouchApp, nav: Nav, id: String) {
    // Show the last copy right away when coming back, then refresh it.
    var d by remember { mutableStateOf(nav.details[id] as? MovieDetails) }
    val hadCache = remember { d != null }
    var failed by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(d?.versions?.firstOrNull()?.id) }
    val lastSimilar = remember { nav.focusMemory["movie-$id"] }
    val similarFocus = remember { FocusRequester() }
    var fav by remember { mutableStateOf(false) }
    var planned by remember { mutableStateOf(d?.planned == true) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val playFocus = remember { FocusRequester() }
    var art by remember { mutableStateOf<ArtService.Art?>(null) }
    val watchedSet by app.repo.watched.collectAsState()
    // Other films of its collection (The Godfather Collection...), in release order.
    var collRow by remember { mutableStateOf<DataRow?>(null) }
    val collFocus = remember { FocusRequester() }
    LaunchedEffect(d?.meta?.collectionId) {
        val cid = d?.meta?.collectionId ?: return@LaunchedEffect
        collRow = try {
            app.discover.collection(cid, d?.meta?.collectionName ?: "Collection")
        } catch (e: Exception) {
            null
        }
    }

    // TMDB's backdrop and title logo.
    LaunchedEffect(d?.item?.id) {
        val it = d?.item ?: return@LaunchedEffect
        art = app.art.peek(it)
        art = try {
            app.art.get(it, needLogo = true) ?: art
        } catch (e: Exception) {
            art
        }
    }

    // After a few seconds here, a quiet preview starts in the corner, a little way into the film.
    val preview = rememberPreview(app, if (d != null) version else null) {
        val r = app.repo.moviePlay(id, fromStart = true, versionId = version) ?: return@rememberPreview null
        val secs = d?.info?.durationSecs ?: 0
        val start = if (secs > 600) {
            (secs * 1000L * 8 / 100).coerceIn(180_000L, 720_000L).coerceAtMost(secs * 1000L - 300_000L)
        } else {
            240_000L
        }
        r.url to start
    }

    suspend fun focusStart() {
        if (lastSimilar != null && d?.similar?.any { it.id == lastSimilar } == true) similarFocus.tryFocus(150) else playFocus.tryFocus(120)
    }

    LaunchedEffect(id) {
        if (hadCache) {
            fav = d?.favorite == true
            planned = d?.planned == true
            focusStart()
        }
        val r = try {
            app.repo.movieDetails(id)
        } catch (e: Exception) {
            null
        }
        if (r == null && d == null) failed = true
        if (r != null) {
            d = r
            nav.details[id] = r
            fav = r.favorite
            planned = r.planned
            if (version == null) version = r.versions.firstOrNull()?.id
        }
        if (!hadCache) focusStart()
    }

    val details = d
    if (details == null) {
        if (failed) MessageBox("Couldn't load this title", action = "Back") { nav.pop() } else Centered { Spinner() }
        return
    }
    val item = details.item
    val meta = details.meta
    val info = details.info
    val backdrop = art?.backdrop ?: meta?.backdrop ?: info?.backdrop ?: item.backdrop ?: item.poster
    val isWatched = item.groupKey in watchedSet
    val progress = details.progress
    val canResume = progress != null && !progress.finished && progress.positionMs > 30_000

    fun play(fromStart: Boolean) {
        nav.focusMemory.remove("movie-$id") // come back to the Play button, not a poster below
        scope.launchSafe {
            val r = app.repo.moviePlay(item.id, fromStart, version) ?: return@launchSafe
            if (preview.canHandOff(r.url)) {
                // The preview grows to fill the screen and the player carries on with its stream.
                preview.expanding = true
                delay(280)
                preview.handOff()
            }
            nav.play(r)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(backdrop)
        DetailsLayout(
            topPadding = 56.dp,
            top = {
                Column(Modifier.padding(horizontal = ScreenPad).width(520.dp)) {
                    TitleArt(item.title, art?.logo)
                    meta?.tagline?.let { Text(it, fontSize = 15.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
                    Spacer(Modifier.height(10.dp))
                    MetaLine(
                        listOfNotNull(
                            item.year.takeIf { it > 0 }?.toString(),
                            formatRuntime(info?.durationSecs?.takeIf { it > 0 }?.div(60) ?: meta?.runtimeMin ?: 0),
                            (info?.genre ?: meta?.genres?.joinToString(", "))?.takeIf { it.isNotBlank() },
                        ),
                    )
                    RatingsLine(item.rating, info?.rating ?: 0.0, meta)
                    Spacer(Modifier.height(12.dp))
                    val plot = meta?.overview ?: info?.plot ?: item.plot
                    if (plot != null) PlotText(plot, item.title, maxLines = 4)
                    val credits = listOfNotNull(
                        info?.director?.let { "Director: $it" },
                        (info?.cast ?: meta?.cast)?.let { "Cast: $it" },
                    )
                    credits.forEach { Text(it, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                }
                Row(
                    Modifier.padding(start = ScreenPad, top = 20.dp, end = ScreenPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (canResume && progress != null) {
                        ActionButton("▶  Resume ${formatTime(progress.positionMs)}", Modifier.focusRequester(playFocus), primary = true) { play(false) }
                        ActionButton("Start over") { play(true) }
                    } else {
                        ActionButton("▶  Play", Modifier.focusRequester(playFocus), primary = true) { play(true) }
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
                            app.repo.movieDetails(id)?.let {
                                d = it
                                nav.details[id] = it
                            }
                        }
                    }
                    val trailer = info?.trailer
                    if (!trailer.isNullOrBlank()) {
                        ActionButton("Trailer") { openTrailer(ctx, trailer) }
                    }
                }
                if (progress != null && progress.durationMs > 0 && canResume) {
                    ProgressLine(
                        progress.positionMs.toFloat() / progress.durationMs,
                        Modifier.padding(start = ScreenPad, top = 12.dp).width(280.dp),
                        height = 4.dp,
                    )
                }
                if (details.versions.size > 1) {
                    val quality = rememberVersionQualities(app, details.versions.map { it.id })
                    Column(Modifier.padding(start = ScreenPad, top = 18.dp)) {
                        Text("Version", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(details.versions, key = { it.id }) { v ->
                                VersionChip(app.repo.versionLabel(v), quality?.get(v.id), loading = quality == null, selected = v.id == version) {
                                    version = v.id
                                }
                            }
                        }
                    }
                }
            },
            bottom = {
                val coll = collRow
                if (coll != null) {
                    Spacer(Modifier.height(30.dp))
                    ContentRow(
                        row = coll,
                        state = nav.list("coll-$id"),
                        restoreId = null,
                        restoreRequester = collFocus,
                        onFocus = {},
                        onClick = { c -> if (c.id != item.id) nav.open(c.id) },
                    )
                }
                val people = splitNames(info?.director, info?.cast ?: meta?.cast)
                if (people.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    PeopleChips(people) { nav.searchFor(it) }
                }
                if (details.similar.isNotEmpty()) {
                    Spacer(Modifier.height(30.dp))
                    ContentRow(
                        row = DataRow("similar", "More like this", details.similar.map { app.repo.cardOf(it) }),
                        state = nav.list("similar-$id"),
                        restoreId = lastSimilar,
                        restoreRequester = similarFocus,
                        onFocus = { c -> nav.focusMemory["movie-$id"] = c.id },
                        onClick = { c -> nav.open(c.id) },
                    )
                }
            },
        )
        PreviewWindow(preview)
    }
}

@Composable
fun MetaLine(bits: List<String>) {
    if (bits.isEmpty()) return
    Text(bits.joinToString("  ·  "), fontSize = 15.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun RatingsLine(providerRatingRaw: Double, infoRatingRaw: Double, meta: MetaInfo?) {
    val providerRating = TextTools.believableRating(providerRatingRaw)
    val infoRating = TextTools.believableRating(infoRatingRaw)
    val bits = listOfNotNull(
        meta?.imdbRating?.let { "IMDb $it" },
        meta?.rotten?.let { "Rotten Tomatoes $it" },
        meta?.metascore?.let { "Metacritic $it" },
        meta?.tmdbRating?.takeIf { it > 0 }?.let { "TMDB %.1f".format(it) },
        (infoRating.takeIf { it > 0 } ?: providerRating.takeIf { it > 0 })?.let { "★ %.1f".format(it) }?.takeIf { meta == null || meta.tmdbRating <= 0 },
    )
    if (bits.isEmpty()) return
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        bits.forEach { b ->
            Box(
                Modifier
                    .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(b, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

fun openTrailer(ctx: android.content.Context, trailer: String) {
    val id = trailer.substringAfter("v=", trailer).substringAfterLast('/').substringBefore('&')
    val intents = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$id")),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")),
    )
    for (i in intents) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            // try the next one
        }
    }
}
