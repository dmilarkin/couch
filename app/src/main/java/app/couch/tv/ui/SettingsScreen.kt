package app.couch.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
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
import app.couch.tv.data.Config
import app.couch.tv.data.TextTools
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsPicker { PrefLang, SubLang, Ua, PermissionHelp, HomeRows, HomeRow, Profile, SoundTiming }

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

/** Settings categories, in the order they're listed. */
private enum class SetCat(val label: String, val icon: SetIcon, val color: Color, val gapBefore: Boolean = false) {
    Account("Account", SetIcon.Person, Color(0xFF8E8E93)),
    Updates("Software update", SetIcon.Update, Color(0xFF0A84FF)),
    Library("Library", SetIcon.Library, Color(0xFFFF9F0A)),
    Home("Home screen", SetIcon.Home, Color(0xFF5E5CE6)),
    Playback("Playback", SetIcon.Play, Color(0xFFFF453A), gapBefore = true),
    Subtitles("Subtitles", SetIcon.Subtitles, Color(0xFFE0A100)),
    Live("Live TV", SetIcon.Tv, Color(0xFF30D158)),
    Profiles("Profiles", SetIcon.People, Color(0xFFBF5AF2), gapBefore = true),
    Remote("Phone remote", SetIcon.Phone, Color(0xFF32ADE6)),
    Startup("Startup", SetIcon.Power, Color(0xFF636366)),
    Services("Ratings and subtitles", SetIcon.Star, Color(0xFFFF375F), gapBefore = true),
    About("About", SetIcon.Info, Color(0xFF636366)),
}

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

    // Which category is open on the right, kept while you visit other tabs.
    var cat by remember { mutableStateOf(SetCat.entries.firstOrNull { it.name == nav.settingsCat } ?: SetCat.Updates) }
    // The explanation for the focused setting, shown under the list rather than on every row.
    var hint by remember { mutableStateOf<String?>(null) }
    val setHint: (String?) -> Unit = { hint = it }
    var inPane by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    // OK on a category goes into its settings, like Right does.
    val enter: () -> Unit = { focusManager.moveFocus(FocusDirection.Right) }
    val catMemory = rememberFocusMemory()
    val catFocus = remember { HashMap<SetCat, FocusRequester>() }
    LaunchedEffect(cat) {
        nav.settingsCat = cat.name
        nav.bigQrShown = cat == SetCat.Remote
        hint = null
    }
    DisposableEffect(Unit) { onDispose { nav.bigQrShown = false } }
    // Back from the settings on the right goes to the list of categories first.
    BackHandler(enabled = inPane) {
        try {
            catFocus[cat]?.requestFocus()
        } catch (e: Exception) {
            // not on screen
        }
    }

    val a = app.prefs.account
    val host = cfg.server.removePrefix("http://").removePrefix("https://").substringBefore('/')
    val expires = a?.expires?.let { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(it * 1000)) }

    Row(Modifier.fillMaxSize().padding(top = TopBarHeight + 12.dp, start = ScreenPad, end = ScreenPad)) {
        LazyColumn(
            Modifier.width(300.dp).fillMaxHeight().restoreFocus(catMemory),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item(key = "account") {
                AccountCard(
                    name = cfg.username.ifBlank { "Not signed in" },
                    line = listOfNotNull(host.takeIf { it.isNotBlank() }, a?.status).joinToString(" · "),
                    selected = cat == SetCat.Account,
                    modifier = Modifier
                        .focusKey(catMemory, SetCat.Account)
                        .focusRequester(catFocus.getOrPut(SetCat.Account) { FocusRequester() }),
                    onClick = enter,
                ) { cat = SetCat.Account }
            }
            item(key = "gap0") { Spacer(Modifier.height(10.dp)) }
            items(SetCat.entries.filter { it != SetCat.Account }, key = { it.name }) { c ->
                Column {
                    if (c.gapBefore) Spacer(Modifier.height(14.dp))
                    CategoryRow(
                        c,
                        selected = cat == c,
                        badge = when (c) {
                            SetCat.Updates -> if (upd.phase == Updater.Phase.Available) "New" else null
                            SetCat.Library -> if (sync.running) "${sync.percent}%" else null
                            else -> null
                        },
                        modifier = Modifier
                            .focusKey(catMemory, c)
                            .focusRequester(catFocus.getOrPut(c) { FocusRequester() }),
                        onClick = enter,
                    ) { cat = c }
                }
            }
        }
        Spacer(Modifier.width(44.dp))
        Column(Modifier.weight(1f).fillMaxHeight().onFocusChanged { inPane = it.hasFocus }) {
            PaneTitle(
                cat.label,
                when (cat) {
                    SetCat.Account -> "Your IPTV login on this TV"
                    SetCat.Updates -> "Couch ${BuildConfig.VERSION_NAME}, build ${app.updater.current}"
                    SetCat.Library -> "Everything your provider offers, filtered your way"
                    SetCat.Home -> "What Home shows, and in what order"
                    SetCat.Playback -> "How movies, series and channels play"
                    SetCat.Subtitles -> "Language, size and finding them online"
                    SetCat.Live -> "Channel streams, the guide and catch-up"
                    SetCat.Profiles -> if (profiles.enabled) "Watching as ${profiles.currentProfile?.name ?: "?"}" else "Separate lists and history for each person"
                    SetCat.Remote -> "Browse, search and control Couch from your phone"
                    SetCat.Startup -> "What happens when the TV turns on"
                    SetCat.Services -> "Free services that add artwork, scores and subtitles"
                    SetCat.About -> "Couch ${BuildConfig.VERSION_NAME}"
                },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(cat) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    ) {
                        when (cat) {
                            SetCat.Account -> {
                                item { InfoLine("Username", cfg.username) }
                                item { InfoLine("Server", host) }
                                a?.status?.let { s -> item { InfoLine("Status", s) } }
                                expires?.let { e -> item { InfoLine("Expires", e) } }
                                a?.let { acc -> item { InfoLine("Connections", "${acc.maxConnections} at a time") } }
                                item { GroupGap() }
                                item {
                                    PaneRow(
                                        "Sign out",
                                        hint = "Removes the login and the downloaded library from this TV. To use a different login, change it from your phone instead.",
                                        chevron = false,
                                        danger = true,
                                        onHint = setHint,
                                    ) { scope.launchSafe { app.signOut() } }
                                }
                            }
                            SetCat.Updates -> {
                                item { UpdateCard(BuildConfig.VERSION_NAME, app.updater.current, app.updater.summary(upd), upd.phase == Updater.Phase.Available) }
                                item { GroupGap() }
                                item {
                                    val title = when (upd.phase) {
                                        Updater.Phase.Available -> "Install build ${upd.latest}"
                                        Updater.Phase.Unknown, Updater.Phase.NeedsPermission -> "Install the latest build"
                                        Updater.Phase.Checking -> "Checking…"
                                        Updater.Phase.Downloading -> "Downloading… ${upd.percent}%"
                                        Updater.Phase.Installing -> "Installing…"
                                        else -> "Check for updates"
                                    }
                                    PaneRow(title, chevron = false, hint = "Couch updates itself from GitHub. The TV asks you to confirm Install.", onHint = setHint) {
                                        when (upd.phase) {
                                            Updater.Phase.Available, Updater.Phase.Unknown, Updater.Phase.NeedsPermission -> app.updater.install()
                                            Updater.Phase.Checking, Updater.Phase.Downloading, Updater.Phase.Installing -> Unit
                                            else -> app.updater.check()
                                        }
                                    }
                                }
                                if (upd.phase == Updater.Phase.UpToDate) {
                                    item {
                                        PaneRow("Reinstall the latest build", chevron = false, hint = "Downloads couch.apk again from GitHub, if something seems off.", onHint = setHint) {
                                            app.updater.install()
                                        }
                                    }
                                }
                            }
                            SetCat.Library -> {
                                item { Stats(listOf("Movies" to counts.first, "Series" to counts.second, "Channels" to counts.third)) }
                                if (sync.running) {
                                    item {
                                        Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
                                            Text("Updating, ${sync.percent}%  ·  ${sync.detail}", fontSize = 13.sp, color = Muted, maxLines = 1)
                                            ProgressLine(sync.fraction, Modifier.padding(top = 6.dp).fillMaxWidth())
                                        }
                                    }
                                }
                                item { GroupGap() }
                                item {
                                    val last = app.prefs.lastSync
                                    PaneRow(
                                        "Refresh now",
                                        value = if (sync.running) null else if (last > 0) ago(last) else null,
                                        chevron = false,
                                        hint = sync.warning ?: "Downloads the latest movies, series and channels from your provider. Couch also does this by itself once a day.",
                                        onHint = setHint,
                                    ) { app.sync.start() }
                                }
                                item {
                                    val hidden = cfg.hiddenLangs.size + cfg.hiddenCats.size
                                    PaneRow(
                                        "Library filter",
                                        value = if (hidden == 0) "Everything" else "$hidden hidden",
                                        hint = "Hide languages or categories you don't watch, everywhere in Couch.",
                                        onHint = setHint,
                                    ) { nav.push(Screen.LibraryFilter) }
                                }
                                item {
                                    PaneRow(
                                        "Preferred language",
                                        value = cfg.prefLang,
                                        hint = "Picked first when a movie comes in several versions, and given audio priority.",
                                        onHint = setHint,
                                    ) { picker = SettingsPicker.PrefLang }
                                }
                                item {
                                    PaneToggle("Adult categories", cfg.showAdult, hint = "Takes effect after the library refreshes.", onHint = setHint) {
                                        app.prefs.update { it.copy(showAdult = !it.showAdult) }
                                        app.sync.start()
                                    }
                                }
                            }
                            SetCat.Home -> {
                                item {
                                    val hidden = cfg.homeHidden.size
                                    PaneRow(
                                        "Arrange Home rows",
                                        value = (if (cfg.homeOrder.isEmpty()) "Usual order" else "Your order") + if (hidden > 0) ", $hidden hidden" else "",
                                        hint = "Show, hide and reorder rows. Rows like Genres change from day to day and move together.",
                                        onHint = setHint,
                                    ) { picker = SettingsPicker.HomeRows }
                                }
                                item { GroupGap() }
                                item { Note("Hold OK on any poster to add it to Plan to Watch or My List, or to mark it watched, without opening it.") }
                            }
                            SetCat.Playback -> {
                                item {
                                    PaneToggle("Previews", cfg.previews, hint = "A title plays quietly in a window after a few seconds on its page.", onHint = setHint) {
                                        app.prefs.update { it.copy(previews = !it.previews) }
                                    }
                                }
                                item {
                                    PaneToggle("Play next episode automatically", cfg.autoplayNext, hint = "Starts the next episode when one ends.", onHint = setHint) {
                                        app.prefs.update { it.copy(autoplayNext = !it.autoplayNext) }
                                    }
                                }
                                item {
                                    PaneToggle(
                                        "Match frame rate",
                                        cfg.matchFrameRate,
                                        hint = "Switches the TV to 24 Hz for films and 50 Hz for European channels, so motion is smooth. The screen may blink as it switches.",
                                        onHint = setHint,
                                    ) { app.prefs.update { it.copy(matchFrameRate = !it.matchFrameRate) } }
                                }
                                item {
                                    PaneRow(
                                        "Sound timing",
                                        value = TextTools.audioOffsetLabel(cfg.audioOffsetMs),
                                        hint = "If voices don't match the lips (often because of a soundbar), move the sound earlier or later. Also in the player's Audio menu.",
                                        onHint = setHint,
                                    ) { picker = SettingsPicker.SoundTiming }
                                }
                                item { GroupGap() }
                                item {
                                    PaneRow(
                                        "Player identity",
                                        value = USER_AGENTS.firstOrNull { it.first == cfg.userAgent }?.second ?: "Custom",
                                        hint = "Some providers only allow certain apps. If streams refuse to play, try another one.",
                                        onHint = setHint,
                                    ) { picker = SettingsPicker.Ua }
                                }
                            }
                            SetCat.Subtitles -> {
                                item {
                                    PaneRow(
                                        "Language",
                                        value = SUB_LANGS.firstOrNull { it.first == cfg.subLang }?.second ?: cfg.subLang,
                                        hint = "Used to pick subtitles in a stream and to find them online.",
                                        onHint = setHint,
                                    ) { picker = SettingsPicker.SubLang }
                                }
                                item {
                                    PaneRow(
                                        "Text size",
                                        value = listOf("Small", "Medium", "Large", "Extra large")[cfg.subSize.coerceIn(0, 3)],
                                        chevron = false,
                                        hint = "OK to change. Also in the player's Subtitles menu.",
                                        onHint = setHint,
                                    ) { app.prefs.update { it.copy(subSize = (it.subSize + 1) % 4) } }
                                }
                                item {
                                    PaneToggle("Dark box behind the text", cfg.subBox, hint = "Easier to read over bright scenes.", onHint = setHint) {
                                        app.prefs.update { it.copy(subBox = !it.subBox) }
                                    }
                                }
                                item { GroupGap() }
                                item {
                                    PaneToggle(
                                        "Find subtitles automatically",
                                        cfg.autoSubs,
                                        hint = "When a title has none in your language, Couch looks on OpenSubtitles. If you watch with subtitles on, the best match is switched on for you.",
                                        onHint = setHint,
                                    ) { app.prefs.update { it.copy(autoSubs = !it.autoSubs) } }
                                }
                            }
                            SetCat.Live -> {
                                item {
                                    PaneRow(
                                        "Stream format",
                                        value = if (cfg.liveFormat == "m3u8") "HLS" else "MPEG-TS",
                                        chevron = false,
                                        hint = "OK to switch. HLS suits most providers; try MPEG-TS if channels stutter or won't start.",
                                        onHint = setHint,
                                    ) { app.prefs.update { it.copy(liveFormat = if (it.liveFormat == "m3u8") "ts" else "m3u8") } }
                                }
                                item { GroupGap() }
                                item { Note("TV guide is at the top of the Live tab's categories. Programmes marked ⟲ can be watched from the start.") }
                                item { Note("Type a channel number on the remote to jump to it. Hold OK on a channel to add it to Favorites.") }
                            }
                            SetCat.Profiles -> {
                                item {
                                    PaneToggle(
                                        "Use profiles",
                                        profiles.enabled,
                                        hint = "Each person gets their own Continue Watching, watched marks, lists and favorite channels. Couch asks who's watching when it opens.",
                                        onHint = setHint,
                                    ) { app.profiles.setEnabled(!profiles.enabled) }
                                }
                                if (profiles.enabled) {
                                    item { GroupGap() }
                                    items(profiles.list, key = { "profile-" + it.id }) { p ->
                                        PaneRow(
                                            p.name,
                                            value = if (p.id == profiles.current) "Watching" else null,
                                            leading = { ProfileDot(p) },
                                            hint = if (p.id == profiles.current) "The profile in use. Rename profiles from your phone." else "OK to switch to ${p.name}, or remove it.",
                                            onHint = setHint,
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
                                            placeholder = "Name, then Done on the keyboard",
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
                            }
                            SetCat.Remote -> {
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                                        QrImage(url, 190.dp)
                                        Spacer(Modifier.width(28.dp))
                                        Column {
                                            Text("Scan with your phone's camera", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                if (cfg.requirePairing) "Only phones that scan this code can connect." else "Or type this address in any browser on the same Wi-Fi:",
                                                fontSize = 14.sp,
                                                color = Muted,
                                                lineHeight = 20.sp,
                                                modifier = Modifier.padding(top = 6.dp),
                                            )
                                            Text(url?.substringBefore("?") ?: "", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                                        }
                                    }
                                }
                                item { GroupGap() }
                                item {
                                    PaneToggle(
                                        "Phones need the QR code",
                                        cfg.requirePairing,
                                        hint = if (cfg.requirePairing) "Only phones that scanned the code can control the TV." else "Any phone on your Wi-Fi can open the address.",
                                        onHint = setHint,
                                    ) { app.prefs.update { it.copy(requirePairing = !it.requirePairing) } }
                                }
                            }
                            SetCat.Startup -> {
                                item {
                                    PaneToggle(
                                        "Open Couch when the TV turns on",
                                        cfg.autoStart,
                                        hint = when {
                                            !cfg.autoStart -> "Skip the Google TV home screen and land straight in Couch."
                                            canAutoOpen -> "Couch opens whenever the TV wakes up."
                                            else -> "Almost there: Couch still needs the permission below."
                                        },
                                        onHint = setHint,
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
                                        PaneRow(
                                            "Allow Couch to open itself",
                                            hint = "Opens the TV setting. Switch Couch on under \"Display over other apps\", then press Back.",
                                            onHint = setHint,
                                        ) { if (!AutoStart.openPermissionScreen(ctx)) picker = SettingsPicker.PermissionHelp }
                                    }
                                }
                            }
                            SetCat.Services -> {
                                item { ServiceLine("TMDB", "Artwork, plots and ratings", cfg.tmdbKey.isNotBlank()) }
                                item { ServiceLine("OMDb", "IMDb and Rotten Tomatoes scores", cfg.omdbKey.isNotBlank()) }
                                item {
                                    ServiceLine(
                                        "OpenSubtitles",
                                        if (cfg.osUser.isNotBlank()) "Subtitles, signed in as ${cfg.osUser}" else "Subtitles in any language",
                                        cfg.osKey.isNotBlank(),
                                    )
                                }
                                item { GroupGap() }
                                item { Note("Keys are added and changed from your phone: Settings > Ratings and subtitles. All three are free.") }
                            }
                            SetCat.About -> {
                                item { InfoLine("Version", "${BuildConfig.VERSION_NAME} (build ${app.updater.current})") }
                                item { InfoLine("TV", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()) }
                                CrashLog.crash()?.let { report ->
                                    item {
                                        InfoLine(
                                            "Last crash",
                                            report.lineSequence().firstOrNull()?.substringBefore(" ·") ?: "",
                                        )
                                    }
                                }
                                item { GroupGap() }
                                item { Note("To send a problem report: phone remote > Settings > Problem report.") }
                                item { Note("This product uses the TMDB API but is not endorsed or certified by TMDB.") }
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(64.dp).padding(bottom = 20.dp), contentAlignment = Alignment.BottomStart) {
                hint?.let { Text(it, fontSize = 14.sp, color = Muted, lineHeight = 19.sp, maxLines = 2) }
            }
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
        SettingsPicker.SoundTiming -> SidePanel(
            title = "Sound timing",
            options = listOf(
                Opt(-100, "Sound earlier by 0.1 s", "When voices come after the lips move"),
                Opt(100, "Sound later by 0.1 s", "When voices come before the lips move"),
                Opt(-25, "Earlier by 0.025 s"),
                Opt(25, "Later by 0.025 s"),
                Opt(0, "Reset"),
            ),
            isSelected = { false },
            onSelect = { step ->
                app.prefs.update {
                    it.copy(audioOffsetMs = if (step == 0) 0 else (it.audioOffsetMs + step).coerceIn(-Config.AUDIO_OFFSET_MAX, Config.AUDIO_OFFSET_MAX))
                }
            },
            onDismiss = { picker = null },
            message = "Now: ${TextTools.audioOffsetLabel(cfg.audioOffsetMs)}. Easiest to judge while something is playing, from the player's Audio menu.",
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

// ---------------------------------------------------------------- settings building blocks

/** "5 min ago", "3 h ago", "2 days ago". */
private fun ago(ms: Long): String {
    val m = ((System.currentTimeMillis() - ms) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> "Just now"
        m < 60 -> "$m min ago"
        m < 48 * 60 -> "${m / 60} h ago"
        else -> "${m / (24 * 60)} days ago"
    }
}

@Composable
private fun rowColors(selected: Boolean = false) = ClickableSurfaceDefaults.colors(
    containerColor = if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent,
    contentColor = Color.White,
    focusedContainerColor = Color.White,
    focusedContentColor = Color.Black,
)

@Composable
private fun AccountCard(name: String, line: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, onFocus: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).background(Brush.linearGradient(listOf(Color(0xFFF5C451), Color(0xFFE5845B))), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (line.isNotBlank()) {
                    Text(line, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(c: SetCat, selected: Boolean, badge: String?, modifier: Modifier, onClick: () -> Unit, onFocus: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = rowColors(selected),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(c.icon, c.color, 32.dp)
            Spacer(Modifier.width(14.dp))
            Text(c.label, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (badge != null) {
                Box(Modifier.background(Color(0xFF0A84FF), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(badge, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun PaneTitle(title: String, subtitle: String) {
    Column(Modifier.padding(bottom = 14.dp)) {
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A setting you open or press: label on the left, current value on the right. */
@Composable
private fun PaneRow(
    label: String,
    value: String? = null,
    chevron: Boolean = true,
    danger: Boolean = false,
    hint: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onHint: (String?) -> Unit,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onHint(hint) },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f),
            contentColor = if (danger) Color(0xFFFF6961) else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = if (danger) Color(0xFFD70015) else Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(12.dp))
            }
            Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (value != null) {
                Text(value, fontSize = 15.sp, maxLines = 1, color = LocalContentColor.current.copy(alpha = 0.55f), modifier = Modifier.padding(start = 12.dp))
            }
            if (chevron) Text("  ›", fontSize = 20.sp, color = LocalContentColor.current.copy(alpha = 0.4f))
        }
    }
}

/** An on/off setting with an iOS-style switch. */
@Composable
private fun PaneToggle(label: String, on: Boolean, hint: String? = null, onHint: (String?) -> Unit, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onHint(hint) },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(
                Modifier
                    .size(width = 46.dp, height = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Color(0xFF30D158) else Color(0xFF636366).copy(alpha = 0.6f)),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(Modifier.padding(3.dp).size(22.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

/** A fact, not a setting: label on the left, value on the right. */
@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.035f), RoundedCornerShape(12.dp)).height(48.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 15.sp, color = Muted, modifier = Modifier.width(150.dp))
        Text(value, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
    }
}

@Composable
private fun GroupGap() {
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 14.sp, color = Faint, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun Stats(list: List<Pair<String, Int>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        list.forEach { (label, n) ->
            Column(
                Modifier.weight(1f).background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text("%,d".format(n), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(label, fontSize = 13.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun UpdateCard(version: String, build: Int, summary: String, available: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp)).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).background(Brush.linearGradient(listOf(Color(0xFF2B2B36), Color(0xFF111116))), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("C", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Accent)
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text("Couch $version", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text("Build $build", fontSize = 13.sp, color = Muted)
            Text(summary, fontSize = 13.sp, color = if (available) Color(0xFF64D2FF) else Muted, modifier = Modifier.padding(top = 4.dp), maxLines = 2)
        }
    }
}

@Composable
private fun ServiceLine(name: String, what: String, on: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp)
            Text(what, fontSize = 13.sp, color = Muted)
        }
        Box(Modifier.size(9.dp).background(if (on) Color(0xFF30D158) else Color(0xFF636366), CircleShape))
        Text(if (on) "  Connected" else "  Not set up", fontSize = 14.sp, color = if (on) Color.White else Muted)
    }
}

@Composable
private fun ProfileDot(p: app.couch.tv.data.Profile) {
    Box(Modifier.size(28.dp).background(profileColor(p), CircleShape), contentAlignment = Alignment.Center) {
        Text(p.name.take(1).uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
