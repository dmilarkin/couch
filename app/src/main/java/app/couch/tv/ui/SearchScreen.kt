package app.couch.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Row as DataRow
import app.couch.tv.data.SearchResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.couch.tv.CrashLog
import app.couch.tv.data.TitleParser

@Composable
fun SearchScreen(app: CouchApp, nav: Nav) {
    var query by remember { mutableStateOf(nav.lastQuery) }
    var results by remember { mutableStateOf(nav.lastResults?.takeIf { it.first == nav.lastQuery }?.second) }
    val restore = remember { FocusRequester() }
    val memory = remember { nav.focusMemory["search"] }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val fieldFocus = remember { FocusRequester() }
    var recent by remember { mutableStateOf(app.prefs.recentSearches) }
    // Opening something from the results remembers the search.
    fun open(id: String) {
        app.prefs.addRecentSearch(query)
        nav.open(id)
    }

    LaunchedEffect(query) {
        nav.lastQuery = query
        if (query.isBlank()) {
            results = null
            return@LaunchedEffect
        }
        // Same search as before (e.g. back from a title): keep the results and your place.
        if (nav.lastResults?.first == query && results != null) return@LaunchedEffect
        delay(300)
        val r = app.repo.search(query)
        results = r
        nav.lastResults = query to r
    }
    LaunchedEffect(results != null) { if (results != null && memory != null) restore.tryFocus(120) }

    // Actors and directors: their films in your library, from TMDB (the same matching as Discover).
    var people by remember { mutableStateOf(nav.lastPeople?.takeIf { it.first == nav.lastQuery }?.second.orEmpty()) }
    var peopleNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        if (nav.lastPeople?.first == query) return@LaunchedEffect
        people = emptyList()
        peopleNote = null
        if (query.trim().length < 3) return@LaunchedEffect
        if (!app.discover.enabled) {
            peopleNote = "Searching by actor or director needs a free TMDB key (phone remote > Settings)."
            return@LaunchedEffect
        }
        delay(600)
        try {
            val rows = app.discover.people(query)
            people = rows
            nav.lastPeople = query to rows
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            CrashLog.note("People search failed: ${e.message}")
            peopleNote = "Couldn't search actors and directors: ${e.message ?: "TMDB didn't answer"}"
        }
    }
    LaunchedEffect(Unit) { if (query.isBlank()) fieldFocus.tryFocus(150) }

    // Nothing typed yet: show what's trending (from Discover) as ideas.
    var trending by remember { mutableStateOf(nav.homeDiscover.orEmpty().filter { it.key.startsWith("disc-trending") }) }
    LaunchedEffect(Unit) {
        if (trending.isNotEmpty() || !app.discover.enabled) return@LaunchedEffect
        trending = listOfNotNull("trending-movies", "trending-tv").mapNotNull { id ->
            app.discover.shelf(id)?.let { s ->
                try {
                    app.discover.row(s)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    null
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(top = TopBarHeight + 8.dp)) {
        Row(Modifier.padding(start = ScreenPad, end = ScreenPad + QrReserve), verticalAlignment = Alignment.CenterVertically) {
            TvTextField(
                value = query,
                onValueChange = { query = it },
                label = "",
                placeholder = "Search movies, series and channels",
                imeAction = ImeAction.Search,
                onIme = {
                    keyboard?.hide()
                    focusManager.moveFocus(FocusDirection.Down)
                },
                modifier = Modifier.width(560.dp).focusRequester(fieldFocus),
            )
            val host = app.remoteHost()
            if (host != null) {
                Text(
                    "Typing is easier on your phone: scan the code in the corner, or open $host",
                    fontSize = 12.sp,
                    color = Faint,
                    modifier = Modifier.padding(start = 24.dp),
                )
            }
        }
        val r = results
        when {
            query.isBlank() && trending.isNotEmpty() -> LazyColumn(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                state = nav.list("search-trending"),
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
                if (recent.isNotEmpty()) {
                    item(key = "recent") {
                        RecentSearches(recent, onPick = { query = it }, onClear = {
                            app.prefs.clearRecentSearches()
                            recent = emptyList()
                        })
                    }
                }
                items(trending, key = { it.key }) { row ->
                    ContentRow(
                        row = row,
                        state = nav.list("search-${row.key}"),
                        restoreId = null,
                        restoreRequester = restore,
                        onFocus = {},
                        onClick = { c -> nav.open(c.id) },
                    )
                }
            }
            query.isBlank() -> Column {
                if (recent.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    RecentSearches(recent, onPick = { query = it }, onClear = {
                        app.prefs.clearRecentSearches()
                        recent = emptyList()
                    })
                }
                MessageBox("Find anything", "Search by title, even with a typo. Results come from your whole library, minus anything you've hidden.")
            }
            r == null -> SkeletonRows(2, top = 18.dp)
            r.isEmpty && people.isEmpty() -> MessageBox("No matches for \"$query\"", peopleNote)
            else -> LazyColumn(Modifier.fillMaxWidth().padding(top = 18.dp), state = nav.list("search"), contentPadding = PaddingValues(bottom = 40.dp)) {
                val titles = listOf(
                    DataRow("s-movies", "Movies", r.movies.map { app.repo.cardOf(it) }),
                    DataRow("s-series", "Series", r.series.map { app.repo.cardOf(it) }),
                    DataRow("s-live", "Channels", r.live.map { app.repo.cardOf(it) }),
                    DataRow(
                        "s-close",
                        if (r.movies.isEmpty() && r.series.isEmpty()) "Did you mean…" else "Close matches",
                        r.close.map { app.repo.cardOf(it) },
                    ),
                ).filter { it.cards.isNotEmpty() }
                // A name search ("tom hanks") puts the person first; otherwise titles come first.
                val q = TitleParser.normalize(query)
                val strong = people.filter { TitleParser.normalize(it.title).contains(q) }
                val rows = strong + titles + (people - strong.toSet())
                if (peopleNote != null) {
                    item(key = "people-note") {
                        Text(peopleNote ?: "", fontSize = 12.sp, color = Faint, modifier = Modifier.padding(start = ScreenPad, bottom = 8.dp))
                    }
                }
                items(rows, key = { it.key }) { row ->
                    ContentRow(
                        row = row,
                        state = nav.list("search-${row.key}"),
                        restoreId = memory?.takeIf { it.substringBefore('|') == row.key }?.substringAfter('|'),
                        restoreRequester = restore,
                        onFocus = { c -> nav.focusMemory["search"] = "${row.key}|${c.id}" },
                        onClick = { c ->
                            if (c.id.startsWith("live:")) {
                                app.prefs.addRecentSearch(query)
                                scope.launchSafe { app.repo.livePlay(c.id)?.let { nav.play(it) } }
                            } else {
                                open(c.id)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Your last few searches, one press to run again. */
@Composable
private fun RecentSearches(list: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    Column(Modifier.padding(start = ScreenPad, end = ScreenPad, bottom = 18.dp)) {
        Text("Recent searches", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            list.take(6).forEach { q -> Chip(q) { onPick(q) } }
            Chip("Clear", faint = true, onClick = onClear)
        }
    }
}

@Composable
private fun Chip(text: String, faint: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(20.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = if (faint) 0.04f else 0.09f),
            contentColor = if (faint) Muted else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(text, fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
}
