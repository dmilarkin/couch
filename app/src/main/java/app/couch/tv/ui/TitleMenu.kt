package app.couch.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Item
import kotlinx.coroutines.delay

private enum class TitleAction { Plan, List, Watched, Open }

private data class TitleFlags(val planned: Boolean, val listed: Boolean, val watched: Boolean)

/**
 * Hold OK on any movie or series poster: Plan to Watch, My List and Mark watched, without
 * opening the title. Shown over whatever screen you're on.
 */
@Composable
fun TitleMenu(app: CouchApp, nav: Nav, item: Item) {
    val scope = rememberCoroutineScope()
    var flags by remember(item.id) { mutableStateOf<TitleFlags?>(null) }
    LaunchedEffect(item.id) {
        flags = TitleFlags(
            planned = app.repo.isPlanned(item.id),
            listed = app.repo.isFavorite(item.id),
            watched = item.groupKey in app.repo.watched.value,
        )
    }
    val f = flags ?: return
    SidePanel(
        title = item.title,
        options = listOf(
            Opt(TitleAction.Plan, if (f.planned) "Remove from Plan to Watch" else "Add to Plan to Watch"),
            Opt(TitleAction.List, if (f.listed) "Remove from My List" else "Add to My List"),
            Opt(TitleAction.Watched, if (f.watched) "Mark as unwatched" else "Mark as watched"),
            Opt(TitleAction.Open, "Go to details"),
        ),
        isSelected = { false },
        onSelect = { a ->
            nav.titleMenu = null
            when (a) {
                TitleAction.Plan -> scope.launchSafe {
                    val on = app.repo.togglePlanned(item.id)
                    nav.notify(if (on) "Added ${item.title} to Plan to Watch" else "Removed ${item.title} from Plan to Watch")
                    app.bus.refreshHome()
                }
                TitleAction.List -> scope.launchSafe {
                    val on = app.repo.toggleFavorite(item.id)
                    nav.notify(if (on) "Added ${item.title} to My List" else "Removed ${item.title} from My List")
                    app.bus.refreshHome()
                }
                TitleAction.Watched -> scope.launchSafe {
                    app.repo.setWatched(item.id, !f.watched)
                    nav.notify(if (!f.watched) "Marked ${item.title} as watched" else "Marked ${item.title} as unwatched")
                    app.bus.refreshHome()
                }
                TitleAction.Open -> nav.open(item.id)
            }
        },
        onDismiss = { nav.titleMenu = null },
    )
}

/** A short line at the bottom of the screen, gone after a few seconds. */
@Composable
fun NoticeLine(nav: Nav) {
    val text = nav.notice ?: return
    LaunchedEffect(nav.noticeSerial) {
        delay(2_800)
        nav.notice = null
    }
    Box(Modifier.fillMaxSize().padding(bottom = 36.dp), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier
                .background(PanelBg.copy(alpha = 0.96f), RoundedCornerShape(24.dp))
                .padding(horizontal = 22.dp, vertical = 11.dp),
        ) {
            Text(text, fontSize = 15.sp)
        }
    }
}
