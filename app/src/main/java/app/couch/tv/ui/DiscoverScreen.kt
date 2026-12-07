package app.couch.tv.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Row as DataRow

/**
 * Discover: trending lists, studios (A24, Neon, Ghibli...), best-of-genre and critics' picks,
 * each showing only titles your provider has.
 */
@Composable
fun DiscoverScreen(app: CouchApp, nav: Nav) {
    val sync by app.sync.state.collectAsState()
    var rows by remember { mutableStateOf(nav.discoverRows ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val restore = remember { FocusRequester() }
    val memory = remember { nav.focusMemory["discover"] }

    if (!app.discover.enabled) {
        MessageBox(
            "Discover needs a free TMDB key",
            "Open the phone remote, go to Settings and paste a TMDB API key. Then this tab fills with trending titles, " +
                "Best of A24, Best Horror, Best Documentaries and more, all from your own library.",
        )
        return
    }

    LaunchedEffect(sync.finishedAt) {
        if (nav.discoverRows != null && rows.isNotEmpty()) return@LaunchedEffect
        loading = true
        val out = ArrayList<DataRow>()
        // Rows appear one by one as they're matched against your library.
        for (s in app.discover.shelves) {
            val r = try {
                app.discover.row(s)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
            if (r != null) {
                out += r
                rows = out.toList()
            }
        }
        nav.discoverRows = out.toList()
        loading = false
    }
    LaunchedEffect(rows.isNotEmpty()) { if (rows.isNotEmpty() && memory != null) restore.tryFocus(120) }

    if (rows.isEmpty()) {
        if (loading) {
            Centered { Spinner() }
        } else {
            MessageBox("Nothing to show yet", "None of the lists matched titles in your library. Try again after the next library refresh.")
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(top = TopBarHeight + 12.dp),
            state = nav.list("discover"),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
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
