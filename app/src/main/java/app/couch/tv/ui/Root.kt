package app.couch.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.couch.tv.CouchApp
import app.couch.tv.Smoothness
import app.couch.tv.data.CatalogSync
import app.couch.tv.remote.RemoteCommand
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.couch.tv.CrashLog
import app.couch.tv.Updater

@Composable
fun CouchRoot(app: CouchApp) {
    val cfg by app.prefs.config.collectAsState()
    val sync by app.sync.state.collectAsState()
    val profiles by app.profiles.state.collectAsState()
    val nav = remember { Nav() }
    // Tell the smoothness meter which screen it's timing.
    LaunchedEffect(nav.top, nav.tab) {
        Smoothness.screen = when (val t = nav.top) {
            Screen.Main -> nav.tab.label
            is Screen.Movie -> "Movie page"
            is Screen.Show -> "Series page"
            is Screen.Player -> "Player"
            Screen.LibraryFilter -> "Library filter"
        }
    }
    // A profile switch starts from Home, with fresh rows.
    LaunchedEffect(profiles.current) {
        nav.homeRows = null
        nav.homeDiscover = null
        nav.focusMemory.remove("home")
        if (nav.top !is Screen.Player) nav.popToMain()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Commands from the phone remote ("Play on TV", open a title).
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            app.bus.takePending()?.let { nav.play(it) }
            app.bus.commands.collect { c ->
                when (c) {
                    is RemoteCommand.Play -> nav.play(c.req)
                    is RemoteCommand.Open -> nav.open(c.itemId)
                    is RemoteCommand.Control -> Unit // handled by the player
                }
            }
        }
    }

    // After a crash, say so once and point to the report.
    var crashNotice by remember { mutableStateOf(CrashLog.hasUnseen()) }

    CompositionLocalProvider(LocalNav provides nav) {
    Box(Modifier.fillMaxSize().background(Bg)) {
        if (crashNotice) {
            CrashNotice {
                CrashLog.markSeen()
                crashNotice = false
            }
        }
        val firstSync = app.prefs.lastSync == 0L
        when {
            !cfg.isConfigured -> SetupScreen(app)
            profiles.askNow && !firstSync -> WhoIsWatching(app)
            firstSync && (sync.running || sync.error != null || sync.finishedAt == 0L) -> SyncScreen(app, sync)
            else -> {
                BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
                when (val s = nav.top) {
                    Screen.Main -> MainScreen(app, nav, sync)
                    is Screen.Movie -> key(s.id) { MovieScreen(app, nav, s.id) }
                    is Screen.Show -> key(s.id) { SeriesScreen(app, nav, s.id) }
                    is Screen.Player -> key(s.req) { PlayerScreen(app, nav, s.req) }
                    Screen.LibraryFilter -> LibraryFilterScreen(app, nav)
                }
                nav.titleMenu?.let { TitleMenu(app, nav, it) }
            }
        }
        NoticeLine(nav)
    }
    }
}

@Composable
fun MainScreen(app: CouchApp, nav: Nav, sync: CatalogSync.State) {
    BackHandler(enabled = nav.tab != Tab.Home) { nav.tab = Tab.Home }
    Box(Modifier.fillMaxSize()) {
        when (nav.tab) {
            Tab.Home -> HomeScreen(app, nav)
            Tab.Movies -> key("movie") { BrowseScreen(app, nav, "movie") }
            Tab.Series -> key("series") { BrowseScreen(app, nav, "series") }
            Tab.Live -> LiveScreen(app, nav)
            Tab.Discover -> DiscoverScreen(app, nav)
            Tab.Search -> SearchScreen(app, nav)
            Tab.Settings -> SettingsScreen(app, nav)
        }
        val cfg by app.prefs.config.collectAsState()
        // Recomputed when settings change (e.g. pairing switched on), and on each tab switch.
        val qr = remember(cfg.requirePairing, nav.tab) { app.quickQrUrl() }
        val upd by app.updater.state.collectAsState()
        TopBar(nav, sync, qr, updateReady = upd.phase == Updater.Phase.Available)
    }
}


/** Shown once after Couch closed unexpectedly. */
@Composable
private fun CrashNotice(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val fr = remember { FocusRequester() }
        Column(
            Modifier
                .width(560.dp)
                .background(PanelBg, RoundedCornerShape(18.dp))
                .padding(30.dp),
        ) {
            Text("Couch closed unexpectedly last time", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "A problem report was saved. To send it, open the phone remote and go to Settings, then Problem report. " +
                    "It says what Couch was doing just before, without your login or stream addresses.",
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = Muted,
                modifier = Modifier.padding(top = 10.dp),
            )
            ActionButton("OK", Modifier.padding(top = 22.dp).focusRequester(fr), primary = true) { onDismiss() }
        }
        LaunchedEffect(Unit) { fr.tryFocus(80) }
    }
}
