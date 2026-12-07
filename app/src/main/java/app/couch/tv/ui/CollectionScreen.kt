package app.couch.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Item

/** A genre page (Horror, Comedy...): everything in your library for it. */
@Composable
fun CollectionScreen(app: CouchApp, nav: Nav, sourceId: String) {
    val src = app.discover.source(sourceId)
    if (src == null) {
        MessageBox("Not found", action = "Back") { nav.pop() }
        return
    }
    var kind by remember { mutableStateOf(nav.collectionKind[sourceId] ?: "movie") }
    var sort by remember { mutableStateOf(nav.collectionSort[sourceId] ?: "popular") }
    val key = "col-$sourceId-$kind-$sort"
    var items by remember { mutableStateOf<List<Item>?>(nav.collectionItems[key]) }
    val memory = remember(key) { nav.focusMemory[key] }
    val sync by app.sync.state.collectAsState()
    val cfg by app.prefs.config.collectAsState()
    val restore = remember { FocusRequester() }

    // Reloads when the library finishes updating or a TMDB key is added.
    LaunchedEffect(kind, sort, sync.finishedAt, cfg.tmdbKey.isNotBlank()) {
        nav.collectionKind[sourceId] = kind
        nav.collectionSort[sourceId] = sort
        val cached = nav.collectionItems[key]?.takeIf { it.isNotEmpty() }
        items = cached
        if (cached == null) {
            val list = try {
                app.repo.itemsInOrder(app.discover.collection(src, kind, sort))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList()
            }
            if (list.isNotEmpty()) nav.collectionItems[key] = list
            items = list
        }
        // Back from a title: return to it. First visit: start on the first poster.
        restore.tryFocus(150)
    }

    Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = ScreenPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(src.title, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 14.dp))
            ActionButton("Movies", small = true, selected = kind == "movie") { kind = "movie" }
            ActionButton("Series", small = true, selected = kind == "series") { kind = "series" }
            Spacer(Modifier.width(12.dp))
            ActionButton("Popular", small = true, selected = sort == "popular") { sort = "popular" }
            ActionButton("Top rated", small = true, selected = sort == "top") { sort = "top" }
            Spacer(Modifier.weight(1f))
            items?.let { Text("${it.size} titles", fontSize = 12.sp, color = Muted) }
        }
        if (!app.discover.enabled) {
            Text(
                "Showing titles your provider files under ${src.title}. Add a free TMDB key on your phone to match far more of your library.",
                fontSize = 12.sp,
                color = Faint,
                modifier = Modifier.padding(start = ScreenPad, top = 8.dp),
            )
        }

        val list = items
        when {
            list == null -> Centered { Spinner() }
            list.isEmpty() -> MessageBox(
                "Nothing here yet",
                when {
                    sync.running -> "Your library is still updating (${sync.percent}%). This page fills in when it's done."
                    !app.discover.enabled -> "Your provider doesn't tag titles by genre. Add a free TMDB key from your phone and this page fills in."
                    else -> "None of these are in your library. Try ${if (kind == "movie") "Series" else "Movies"}."
                },
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(118.dp),
                state = nav.grid(key),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = ScreenPad, end = ScreenPad, top = 16.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(list, key = { _, it -> it.id }) { i, item ->
                    val target = if (memory != null) item.id == memory else i == 0
                    Box(Modifier.width(118.dp)) {
                        PosterCard(
                            title = item.title,
                            image = item.poster,
                            modifier = if (target) Modifier.focusRequester(restore) else Modifier,
                            width = 118.dp,
                            badge = if (item.quality == "4K") "4K" else null,
                            subcaption = item.lang,
                            year = item.year,
                            onFocus = { nav.focusMemory[key] = item.id },
                            onClick = { nav.open(item.id) },
                        )
                    }
                }
            }
        }
    }
}
