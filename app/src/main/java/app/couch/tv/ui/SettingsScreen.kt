package app.couch.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.couch.tv.AutoStart
import app.couch.tv.BuildConfig
import app.couch.tv.CrashLog
import app.couch.tv.Updater
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.items
import app.couch.tv.CouchApp
import app.couch.tv.data.HomeLayout
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsPicker { PrefLang, SubLang, Ua, PermissionHelp, HomeRows, HomeRow, Profile }

val SUB_LANGS = listOf(
    "en" to "English", "fr" to "French", "es" to "Spanish", "de" to "German", "it" to "Italian",
    "pt-PT" to "Portuguese", "pt-BR" to "Portuguese (Brazil)", "nl" to "Dutch", "el" to "Greek",
    "ar" to "Arabic", "tr" to "Turkish", "pl" to "Polish", "ru" to "Russian", "sv" to "Swedish",
    "no" to "Norwegian", "da" to "Danish", "fi" to "Finnish", "ro" to "Romanian", "hu" to "Hungarian",
    "cs" to "Czech", "he" to "Hebrew", "hi" to "Hindi", "ja" to "Japanese", "ko" to "Korean",
    "zh-CN" to "Chinese (simplified)", "fa" to "Persian", "vi" to "Vietnamese", "th" to "Thai",
)

private val USER_AGENTS = listOf(
    "VLC/3.0.20 LibVLC/3.0.20" to "VLC (default)",
    "IPTVSmartersPro" to "IPTV Smarters",
    "TiviMate/5.0.4 (Android 11)" to "TiviMate",
    "okhttp/4.12.0" to "Plain Android",
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36" to "Web browser",
)

@Composable
fun SettingsScreen(app: CouchApp, nav: Nav) {
    val cfg by app.prefs.config.collectAsState()
    val sync by app.sync.state.collectAsState()
    val upd by app.updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf<SettingsPicker?>(null) }
    var homeGroup by remember { mutableStateOf<String?>(null) }
    val profiles by app.profiles.state.collectAsState()
    var profileFor by remember { mutableStateOf<String?>(null) }
    var newProfile by remember { mutableStateOf("") }
    var langs by remember { mutableStateOf<List<String>>(emptyList()) }
    var counts by remember { mutableStateOf(Triple(0, 0, 0)) }
    val url = app.remoteUrl()
    val ctx = LocalContext.current
    var canAutoOpen by remember { mutableStateOf(AutoStart.hasPermission(ctx)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Re-check the permission whenever we come back from the TV's settings screen.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { canAutoOpen = AutoStart.hasPermission(ctx) }
    }

    LaunchedEffect(sync.finishedAt) {
        langs = app.repo.browseOptions("movie").langs
        counts = Triple(app.db.items().visibleCount("movie"), app.db.items().visibleCount("series"), app.db.items().visibleCount("live"))
    }

    Row(Modifier.fillMaxSize().padding(top = TopBarHeight + 6.dp, start = ScreenPad, end = ScreenPad)) {
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item { Section("Couch") }
            item {
                val title = when (upd.phase) {
                    Updater.Phase.Available -> "Update to build ${upd.latest}"
                    Updater.Phase.Unknown, Updater.Phase.NeedsPermission -> "Install the latest build"
                    Updater.Phase.Downloading -> "Downloading update…"
                    else -> "Check for updates"
                }
                SettingRow(title, app.updater.summary(upd)) {
                    when (upd.phase) {
                        Updater.Phase.Available, Updater.Phase.Unknown, Updater.Phase.NeedsPermission -> app.updater.install()
                        Updater.Phase.Checking, Updater.Phase.Downloading, Updater.Phase.Installing -> Unit
                        else -> app.updater.check()
                    }
                }
            }
            if (upd.phase == Updater.Phase.UpToDate) {
                item {
                    SettingRow("Reinstall the latest build", "Downloads couch.apk again from GitHub, if something seems off") { app.updater.install() }
                }
            }
            item { Section("Library") }
            item {
                val last = app.prefs.lastSync
                val detail = if (sync.running) {
                    "Updating now, ${sync.percent}%: ${sync.detail}"
                } else if (sync.warning != null) {
                    sync.warning
                } else {
                    "%,d movies · %,d series · %,d channels".format(counts.first, counts.second, counts.third) +
                        if (last > 0) " · updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))}" else ""
                }
                SettingRow("Refresh library", detail) { app.sync.start() }
            }
            item {
                val hidden = cfg.hiddenLangs.size + cfg.hiddenCats.size
                SettingRow("Library filter", if (hidden == 0) "Showing everything. Hide languages or categories you don't watch." else "$hidden languages or categories hidden") {
                    nav.push(Screen.LibraryFilter)
                }
            }
            item {
                SettingRow("Preferred language", "${cfg.prefLang}. Picked first when a movie has several versions, and gets audio priority.") {
                    picker = SettingsPicker.PrefLang
                }
            }
            item { Section("Home screen") }
            item {
                val hidden = cfg.homeHidden.size
                SettingRow(
                    "Arrange Home rows",
                    (if (cfg.homeOrder.isEmpty()) "Usual order" else "Your order") + if (hidden > 0) ", $hidden hidden" else ", all shown",
                ) { picker = SettingsPicker.HomeRows }
            }
            item { Section("Profiles") }
            item {
                ToggleRow(
                    "Use profiles",
                    if (profiles.enabled) {
                        "Watching as ${profiles.currentProfile?.name ?: "?"}. Each person has their own Continue Watching, watched marks, lists and favorite channels."
                    } else {
                        "Off. Switch on so each person in the house gets their own Continue Watching, watched marks and lists."
                    },
                    profiles.enabled,
                ) { app.profiles.setEnabled(!profiles.enabled) }
            }
            if (profiles.enabled) {
                items(profiles.list, key = { "profile-" + it.id }) { p ->
                    SettingRow(
                        (if (p.id == profiles.current) "✓  " else "") + p.name,
                        if (p.id == profiles.current) "Watching now" else "OK to switch, rename or remove",
                    ) {
                        profileFor = p.id
                        picker = SettingsPicker.Profile
                    }
                }
                item {
                    TvTextField(
                        newProfile,
                        { newProfile = it },
                        "Add a profile",
                        placeholder = "Name, then press Done on the keyboard",
                        imeAction = ImeAction.Done,
                        onIme = {
                            if (newProfile.isNotBlank()) {
                                app.profiles.add(newProfile)
                                newProfile = ""
                            }
                        },
                    )
                }
            }
            item { Section("Startup") }
            item {
                ToggleRow(
                    "Open Couch when the TV turns on",
                    when {
                        !cfg.autoStart -> "Skip the Google TV home screen and land straight in Couch"
                        canAutoOpen -> "On. Couch opens whenever the TV wakes up."
                        else -> "Almost there: Couch still needs the permission below"
                    },
                    cfg.autoStart,
                ) {
                    val turningOn = !cfg.autoStart
                    app.prefs.update { it.copy(autoStart = turningOn) }
                    AutoStart.sync(ctx)
                    if (turningOn && !AutoStart.hasPermission(ctx) && !AutoStart.openPermissionScreen(ctx)) {
                        picker = SettingsPicker.PermissionHelp
                    }
                }
            }
            if (cfg.autoStart && !canAutoOpen) {
                item {
                    SettingRow("Allow Couch to open itself", "Opens the TV setting. Switch Couch on under \"Display over other apps\", then press Back.") {
                        if (!AutoStart.openPermissionScreen(ctx)) picker = SettingsPicker.PermissionHelp
                    }
                }
            }
            item { Section("Phone remote") }
            item {
                ToggleRow(
                    "Phones need the QR code",
                    if (cfg.requirePairing) "On: only phones that scanned the code can control the TV" else "Off: any phone on your Wi-Fi can open the address",
                    cfg.requirePairing,
                ) {
                    app.prefs.update { it.copy(requirePairing = !it.requirePairing) }
                }
            }
            item { Section("Playback") }
            item {
                ToggleRow(
                    "Previews on movie and series pages",
                    "Plays quietly in a window after a few seconds on a page",
                    cfg.previews,
                ) {
                    app.prefs.update { it.copy(previews = !it.previews) }
                }
            }
            item {
                ToggleRow(
                    "Match the video's frame rate",
                    "Switches the TV to 24 Hz for films and 50 Hz for European TV, so motion is smooth. The screen may blink as it switches.",
                    cfg.matchFrameRate,
                ) {
                    app.prefs.update { it.copy(matchFrameRate = !it.matchFrameRate) }
                }
            }
            item {
                ToggleRow("Play next episode automatically", null, cfg.autoplayNext) {
                    app.prefs.update { it.copy(autoplayNext = !it.autoplayNext) }
                }
            }
            item {
                SettingRow("Subtitle language", SUB_LANGS.firstOrNull { it.first == cfg.subLang }?.second ?: cfg.subLang) {
                    picker = SettingsPicker.SubLang
                }
            }
            item {
                SettingRow("Subtitle size", listOf("Small", "Medium", "Large", "Extra large")[cfg.subSize.coerceIn(0, 3)]) {
                    app.prefs.update { it.copy(subSize = (it.subSize + 1) % 4) }
                }
            }
            item {
                ToggleRow("Subtitles on a dark box", "Easier to read over bright scenes", cfg.subBox) {
                    app.prefs.update { it.copy(subBox = !it.subBox) }
                }
            }
            item {
                ToggleRow(
                    "Find subtitles automatically",
                    "When a title has none in your language, Couch looks on OpenSubtitles. If you watch with subtitles on, the best match is switched on for you.",
                    cfg.autoSubs,
                ) {
                    app.prefs.update { it.copy(autoSubs = !it.autoSubs) }
                }
            }
            item {
                ToggleRow(
                    "Live TV as HLS",
                    if (cfg.liveFormat == "m3u8") "On (.m3u8). Turn off to use MPEG-TS if channels stutter or won't start." else "Off, using MPEG-TS (.ts)",
                    cfg.liveFormat == "m3u8",
                ) {
                    app.prefs.update { it.copy(liveFormat = if (it.liveFormat == "m3u8") "ts" else "m3u8") }
                }
            }
            item {
                SettingRow("Player identity (User-Agent)", USER_AGENTS.firstOrNull { it.first == cfg.userAgent }?.second ?: cfg.userAgent) {
                    picker = SettingsPicker.Ua
                }
            }
            item {
                ToggleRow("Show adult categories", "Takes effect after the library refreshes", cfg.showAdult) {
                    app.prefs.update { it.copy(showAdult = !it.showAdult) }
                    app.sync.start()
                }
            }
            item { Section("Extras (add keys from your phone)") }
            item { InfoRow("Artwork and ratings (TMDB)", if (cfg.tmdbKey.isNotBlank()) "Connected" else "Not set up. A free key adds backdrops, plots and TMDB ratings.") }
            item { InfoRow("IMDb and Rotten Tomatoes (OMDb)", if (cfg.omdbKey.isNotBlank()) "Connected" else "Not set up (optional)") }
            item {
                val osDetail = when {
                    cfg.osKey.isBlank() -> "Not set up (optional)"
                    cfg.osUser.isNotBlank() -> "Connected as ${cfg.osUser}"
                    else -> "Connected (add your account login for more downloads per day)"
                }
                InfoRow("Online subtitles (OpenSubtitles)", osDetail)
            }
            CrashLog.crash()?.let { report ->
                item {
                    InfoRow(
                        "Last crash: ${report.lineSequence().firstOrNull()?.substringBefore(" ·") ?: ""}",
                        report.lineSequence().drop(1).firstOrNull()?.take(90)?.let { "$it. " }.orEmpty() +
                            "To send the full report: phone remote > Settings > Problem report.",
                    )
                }
            }
            item { Section("Account") }
            item {
                val a = app.prefs.account
                val exp = a?.expires?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(it * 1000)) }
                InfoRow(
                    "${cfg.username} @ ${cfg.server.removePrefix("http://").removePrefix("https://")}",
                    listOfNotNull(a?.status, exp?.let { "expires $it" }, a?.let { "${it.maxConnections} connection" + if (it.maxConnections == 1) "" else "s" }).joinToString(" · "),
                )
            }
            item {
                SettingRow("Sign out", "Removes the login and the downloaded library from this TV") {
                    scope.launchSafe { app.signOut() }
                }
            }
            item {
                Text(
                    "Couch ${BuildConfig.VERSION_NAME}. This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    fontSize = 12.sp,
                    color = Faint,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
        Spacer(Modifier.width(40.dp))
        Column(Modifier.width(300.dp).padding(top = 10.dp)) {
            Text("Phone remote", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                if (cfg.requirePairing) {
                    "Scan with your phone's camera to browse, search, pick what to watch and control playback. Only phones that scan this code can connect."
                } else {
                    "Scan with your phone's camera, or type the address below into any phone's browser on the same Wi-Fi."
                },
                fontSize = 13.sp,
                color = Muted,
                lineHeight = 19.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
            )
            QrImage(url, 220.dp)
            Text(url?.substringBefore("?") ?: "", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(8.dp))
            Text("Tip: in Safari, Share > Add to Home Screen makes it feel like an app.", fontSize = 12.sp, color = Faint)
        }
    }

    when (picker) {
        SettingsPicker.HomeRows -> {
            val groups = HomeLayout.ordered(cfg)
            SidePanel(
                title = "Home rows",
                options = groups.mapIndexed { i, g ->
                    Opt(g.id, "${i + 1}. ${g.label}", if (g.id in cfg.homeHidden) "Hidden" else "Shown")
                } + Opt("__reset", "Back to the usual order", "And show every row"),
                isSelected = { it !in cfg.homeHidden && it != "__reset" },
                onSelect = { id ->
                    if (id == "__reset") {
                        app.prefs.update { it.copy(homeOrder = emptyList(), homeHidden = emptySet()) }
                    } else {
                        homeGroup = id
                        picker = SettingsPicker.HomeRow
                    }
                },
                onDismiss = { picker = null },
                message = "OK on a row to show or hide it, or move it. Rows like Genres change from day to day and move together.",
            )
        }
        SettingsPicker.HomeRow -> {
            val id = homeGroup ?: "cw"
            val groups = HomeLayout.ordered(cfg)
            val pos = groups.indexOfFirst { it.id == id }
            val shown = id !in cfg.homeHidden
            SidePanel(
                title = groups.getOrNull(pos)?.label ?: id,
                options = listOf(
                    Opt(0, if (shown) "Hide from Home" else "Show on Home"),
                    Opt(-1, "Move up"),
                    Opt(1, "Move down"),
                    Opt(-100, "Move to the top"),
                    Opt(100, "Done"),
                ),
                isSelected = { false },
                onSelect = { v ->
                    when (v) {
                        0 -> app.prefs.update { c -> c.copy(homeHidden = if (id in c.homeHidden) c.homeHidden - id else c.homeHidden + id) }
                        -1, 1 -> app.prefs.update { HomeLayout.move(it, id, v) }
                        -100 -> app.prefs.update { c ->
                            c.copy(homeOrder = listOf(id) + HomeLayout.ordered(c).map { it.id }.filter { it != id })
                        }
                        else -> picker = SettingsPicker.HomeRows
                    }
                },
                onDismiss = { picker = SettingsPicker.HomeRows },
                message = "Position ${pos + 1} of ${groups.size} · ${if (shown) "shown" else "hidden"}",
            )
        }
        SettingsPicker.Profile -> {
            val p = profiles.list.firstOrNull { it.id == profileFor }
            if (p == null) {
                picker = null
            } else {
                val current = p.id == profiles.current
                SidePanel(
                    title = p.name,
                    options = listOfNotNull(
                        if (current) null else Opt(0, "Switch to ${p.name}"),
                        if (current) null else Opt(2, "Remove ${p.name}", "Deletes their watching data. Can't be undone."),
                    ),
                    isSelected = { false },
                    onSelect = { v ->
                        picker = null
                        when (v) {
                            0 -> scope.launchSafe { app.profiles.switchTo(p.id) }
                            2 -> app.profiles.remove(p.id)
                        }
                    },
                    onDismiss = { picker = null },
                    message = if (current) "This is the profile in use. Rename profiles from your phone's Settings." else "Rename profiles from your phone's Settings.",
                )
            }
        }
        SettingsPicker.PrefLang -> SidePanel(
            title = "Preferred language",
            options = (listOf(cfg.prefLang) + langs).distinct().map { Opt(it, it) },
            isSelected = { it == cfg.prefLang },
            onSelect = { v ->
                app.prefs.update { it.copy(prefLang = v) }
                picker = null
            },
            onDismiss = { picker = null },
        )
        SettingsPicker.SubLang -> SidePanel(
            title = "Subtitle language",
            options = SUB_LANGS.map { Opt(it.first, it.second) },
            isSelected = { it == cfg.subLang },
            onSelect = { v ->
                app.prefs.update { it.copy(subLang = v) }
                picker = null
            },
            onDismiss = { picker = null },
            message = "Used when searching subtitles online.",
        )
        SettingsPicker.Ua -> SidePanel(
            title = "Player identity",
            options = USER_AGENTS.map { Opt(it.first, it.second, it.first) },
            isSelected = { it == cfg.userAgent },
            onSelect = { v ->
                app.prefs.update { it.copy(userAgent = v) }
                picker = null
            },
            onDismiss = { picker = null },
            message = "Some providers only allow certain apps. If streams refuse to play, try another one.",
        )
        SettingsPicker.PermissionHelp -> SidePanel(
            title = "Allow Couch to open itself",
            options = listOf(Opt(0, "OK")),
            isSelected = { false },
            onSelect = { picker = null },
            onDismiss = { picker = null },
            message = "This TV didn't open the permission screen. Look for it under Settings > Apps > Special app access > " +
                "Display over other apps, and switch Couch on. If your TV doesn't have that screen, it can be granted once from a " +
                "computer with: adb shell appops set app.couch.tv SYSTEM_ALERT_WINDOW allow",
        )
        null -> Unit
    }
}

@Composable
private fun Section(title: String) {
    Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Faint, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
}

@Composable
private fun SettingRow(label: String, detail: String?, onClick: () -> Unit) {
    OptionRow(label = label, detail = detail, checked = false, onClick = onClick)
}

@Composable
private fun InfoRow(label: String, detail: String) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
        Text(label, fontSize = 15.sp)
        Text(detail, fontSize = 12.sp, color = Muted)
    }
}
