package app.couch.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Row as DataRow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Discover: trending lists, studios (A24, Neon, Ghibli...), best-of-genre and critics' picks,
 * each showing only titles your provider has.
 */
@Composable
fun DiscoverScreen(app: CouchApp, nav: Nav) {
    val sync by app.sync.state.collectAsState()
    val cfg by app.prefs.config.collectAsState()
    var rows by remember { mutableStateOf(nav.discoverRows ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val restore = remember { FocusRequester() }
    val memory = remember { nav.focusMemory["discover"] }

    LaunchedEffect(sync.finishedAt, cfg.tmdbKey.isNotBlank()) {
        if (!app.discover.enabled) return@LaunchedEffect
        if (nav.discoverRows != null && rows.isNotEmpty()) return@LaunchedEffect
        loading = true
        val out = ArrayList<DataRow>()
        // Rows appear in order as they're matched against your library, four lists at a time.
        for (chunk in app.discover.activeShelves().chunked(4)) {
            val found = coroutineScope {
                chunk.map { s ->
                    async {
                        try {
                            app.discover.row(s)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            null
                        }
                    }
                }.awaitAll()
            }
            val add = found.filterNotNull()
            if (add.isNotEmpty()) {
                out += add
                rows = out.toList()
            }
        }
        nav.discoverRows = out.toList()
        loading = false
    }
    LaunchedEffect(rows.isNotEmpty()) { if (rows.isNotEmpty() && memory != null) restore.tryFocus(120) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(top = TopBarHeight + QrOverhang),
            state = nav.list("discover"),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            // Browse by genre: each opens a full page.
            item(key = "genres") {
                ChipRow("Genres", app.discover.genres.map { it.id to it.title }, nav.list("chips-genres")) { id ->
                    nav.push(Screen.Collection(id))
                }
            }
            if (!app.discover.enabled) {
                item(key = "nokey") {
                    Text(
                        "Add a free TMDB key in the phone remote's Settings to unlock trending lists, Best of A24, Best Horror and " +
                            "dozens more rows below, and to fill the genre pages.",
                        fontSize = 14.sp,
                        color = Muted,
                        modifier = Modifier.padding(horizontal = ScreenPad, vertical = 16.dp).width(760.dp),
                    )
                }
            } else if (rows.isEmpty() && !loading) {
                item(key = "nomatch") {
                    Text(
                        "None of the lists matched titles in your library yet. Try again after the next library refresh.",
                        fontSize = 14.sp,
                        color = Muted,
                        modifier = Modifier.padding(horizontal = ScreenPad, vertical = 16.dp),
                    )
                }
            }
            items(rows, key = { it.key }) { row ->
                ContentRow(
                    row = row,
                    state = nav.list("discover-${row.key}"),
                    restoreId = memory?.takeIf { it.substringBefore('|') == row.key }?.substringAfter('|'),
                    restoreRequester = restore,
                    onFocus = { c -> nav.focusMemory["discover"] = "${row.key}|${c.id}" },
                    onClick = { c -> nav.open(c.id) },
                )
            }
            if (loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("Finding more…", fontSize = 13.sp, color = Faint)
                    }
                }
            }
        }
    }
}

/** A labelled row of small buttons, e.g. Action, Comedy, Horror... */
@Composable
private fun ChipRow(title: String, chips: List<Pair<String, String>>, state: LazyListState, onClick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = ScreenPad, bottom = 10.dp))
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = ScreenPad),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(chips, key = { it.first }) { (id, label) ->
                ActionButton(label) { onClick(id) }
            }
        }
    }
}
