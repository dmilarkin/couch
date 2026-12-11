package app.couch.tv.ui

import app.couch.tv.data.SubChoice
import android.content.Context
import android.net.Uri
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.EpgEntry
import app.couch.tv.data.PlayRequest
import app.couch.tv.data.SubResult
import app.couch.tv.data.TitleParser
import app.couch.tv.remote.NowPlaying
import app.couch.tv.remote.RemoteCommand
import app.couch.tv.remote.SubTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import app.couch.tv.CrashLog
import androidx.compose.ui.BiasAlignment
import androidx.compose.animation.core.animateFloatAsState
import app.couch.tv.data.Prefs
import app.couch.tv.data.Item
import app.couch.tv.data.Config
import app.couch.tv.data.TextTools

private enum class Panel { Speed, Quality, Audio, AudioTiming, Subs, SubsOnline, SubTiming, Source }

private val SUB_SIZES = listOf("Small" to 0.9f, "Medium" to 1.15f, "Large" to 1.4f, "Extra large" to 1.7f)

private fun offsetLabel(ms: Long): String = when {
    ms == 0L -> "In sync with the file"
    ms < 0 -> "%.1f s sooner".format(-ms / 1000f)
    else -> "%.1f s later".format(ms / 1000f)
}

private data class TrackRef(val group: Tracks.Group, val index: Int) {
    val format: Format get() = group.getTrackFormat(index)
    val selected: Boolean get() = group.isTrackSelected(index)
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** Subtitle tracks the TV can actually show, in a stable order shared with the phone remote. */
private fun textRefs(t: Tracks): List<TrackRef> =
    t.groups.filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { TrackRef(g, it) } }

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(app: CouchApp, nav: Nav, initial: PlayRequest) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var req by remember { mutableStateOf(initial) }
    // Coming from a preview on the movie or series page: carry on with its player and stream.
    val handed = remember { PreviewHandoff.take(initial.url) }
    var handedUrl by remember { mutableStateOf(if (handed != null) initial.url else null) }
    val player = remember { handed ?: buildPlayer(ctx, app, live = initial.kind == "live") }
    // After a few minutes paused, the screen dims and the title drifts slowly (kinder to the screen).
    var pauseScreen by remember { mutableStateOf(false) }
    var pausedSince by remember { mutableLongStateOf(0L) }
    var titleLogo by remember { mutableStateOf<String?>(null) }
    // Learned per series: where the intro is and how long the credits run (see Prefs.Skips).
    var skips by remember { mutableStateOf(Prefs.Skips()) }
    var introSkipped by remember { mutableStateOf(false) }
    var showIntro by remember { mutableStateOf(false) }
    // A skip being learned: right presses close together count as one jump.
    var skipFrom by remember { mutableLongStateOf(-1L) }
    var skipTo by remember { mutableLongStateOf(-1L) }
    var skipAt by remember { mutableLongStateOf(0L) }
    // Credits: Up next comes early for episodes; movies get an end panel.
    var creditsShown by remember { mutableStateOf(false) }
    var creditsTick by remember { mutableIntStateOf(0) }
    var movieEnd by remember { mutableStateOf(false) }
    var movieEndPicks by remember { mutableStateOf<List<Item>>(emptyList()) }
    val movieEndFocus = remember { FocusRequester() }

    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var error by remember { mutableStateOf<String?>(null) }
    var ended by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var toast by remember { mutableStateOf<String?>(null) }
    var sideSubs by remember { mutableStateOf<List<MediaItem.SubtitleConfiguration>>(emptyList()) }
    var currentUrl by remember { mutableStateOf(initial.url) }
    var currentSourceId by remember { mutableStateOf(initial.sourceId) }
    var upNext by remember { mutableStateOf<Int?>(null) }
    var subResults by remember { mutableStateOf<List<SubResult>?>(null) }
    var subMessage by remember { mutableStateOf<String?>(null) }
    // Downloaded subtitles: the original file, and how far it's been moved to match the speech.
    var onlineSub by remember { mutableStateOf<Pair<java.io.File, SubResult>?>(null) }
    var subOffset by remember { mutableLongStateOf(0L) }
    var appliedOffset by remember { mutableLongStateOf(0L) }
    // The best match online in your language, found in the background when a title has none.
    var bestOnline by remember { mutableStateOf<SubResult?>(null) }
    var tracksFor by remember { mutableStateOf<String?>(null) }
    val cfgNow by app.prefs.config.collectAsState()
    var liveNow by remember { mutableStateOf<EpgEntry?>(null) }
    // Live TV: the channel being watched, what's next, the banner shown on changing channel, and
    // the channel list over the picture.
    var liveItem by remember { mutableStateOf<Item?>(null) }
    var liveNext by remember { mutableStateOf<EpgEntry?>(null) }
    var liveCatchup by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf(false) }
    var bannerTick by remember { mutableIntStateOf(0) }
    var channelList by remember { mutableStateOf(false) }
    // Live streams drop now and then (providers recycle connections). Reconnect quietly a few times first.
    var liveFailures by remember { mutableIntStateOf(0) }
    var reconnectTick by remember { mutableIntStateOf(0) }

    val rootFocus = remember { FocusRequester() }
    val mainFocus = remember { FocusRequester() }
    val upNextFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }
    val exitFocus = remember { FocusRequester() }

    // Leaving takes two presses of Back: the first shows a prompt, the second goes Home.
    // 0 = no prompt, 1 = prompt showing, 2 = leaving.
    var exitStage by remember { mutableIntStateOf(0) }
    val exitSeg1 = remember { Animatable(0f) }
    val exitSeg2 = remember { Animatable(0f) }
    val exitTimer = remember { Animatable(1f) }
    val exitFade = remember { Animatable(0f) }
    // Where the second option of the prompt goes: the episode list or the movie page you came from.
    val previous = nav.stack.getOrNull(nav.stack.lastIndex - 1)
    val previousLabel = when (previous) {
        is Screen.Show -> "Episodes"
        is Screen.Movie -> "Movie details"
        else -> null
    }

    // ---------------------------------------------------------------- actions

    fun showControls() {
        controls = true
        lastInteraction = System.currentTimeMillis()
    }

    /** The channel banner, for a few seconds. */
    fun showBanner() {
        controls = false
        banner = true
        bannerTick++
    }

    fun load(url: String, startMs: Long, subs: List<MediaItem.SubtitleConfiguration>) {
        if (handedUrl != null && handedUrl == url && subs.isEmpty()) {
            // Same stream the preview was playing: just move to the right spot.
            handedUrl = null
            CrashLog.note("Play ${req.kind}: ${req.title} (continuing the preview)")
            error = null
            ended = false
            player.volume = 1f
            player.seekTo(startMs.coerceAtLeast(0L))
            player.playWhenReady = true
            return
        }
        handedUrl = null
        val fmt = url.substringBefore('?').substringAfterLast('.', "").take(5)
        CrashLog.note("Play ${req.kind}: ${req.title}${req.subtitle?.let { " · $it" } ?: ""}${if (fmt.isNotBlank()) " ($fmt)" else ""}")
        error = null
        ended = false
        buffering = true
        val b = MediaItem.Builder()
            .setUri(url)
            .setSubtitleConfigurations(subs)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(req.title).build())
        if (url.substringBefore('?').endsWith(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        player.setMediaItem(b.build(), startMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
    }

    fun togglePlay() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            player.play()
        }
    }

    fun seekBy(delta: Long) {
        if (req.kind == "live") return
        val max = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val from = player.currentPosition
        val target = (from + delta).coerceIn(0L, max)
        if (delta > 0 && req.kind == "episode") {
            val t = System.currentTimeMillis()
            if (skipFrom < 0 || t - skipAt > 4_000) skipFrom = from
            skipAt = t
            skipTo = target
        }
        player.seekTo(target)
        position = target
        showControls()
    }

    fun playNext() {
        val r = req
        val next = r.queue.firstOrNull() ?: return
        val pos = player.currentPosition
        val dur = player.duration
        // Moving on before the end: that's where this series' credits start.
        if (r.kind == "episode" && dur > 0 && pos >= dur * 0.8 && dur - pos > 20_000) {
            app.prefs.saveSkips(r.itemId, app.prefs.skips(r.itemId).copy(creditsLeft = dur - pos))
        }
        app.scope.launch { app.repo.saveProgress(r, pos, if (dur > 0) dur else 0L) }
        upNext = null
        req = next.copy(queue = r.queue.drop(1))
    }

    fun zap(dir: Int) {
        val r = req
        if (r.kind != "live" || r.channels.isEmpty()) return
        val idx = r.channels.indexOf(r.itemId).coerceAtLeast(0)
        val nextId = r.channels[(idx + dir + r.channels.size) % r.channels.size]
        scope.launchSafe {
            app.repo.livePlay(nextId, r.channels)?.let {
                CrashLog.note("Channel change")
                req = it
                nav.focusMemory["live"] = it.itemId
                showBanner()
            }
        }
    }

    /** Typing a channel number on the remote (or the phone) goes straight to that channel. */
    suspend fun goToChannel(n: Int) {
        val next = app.repo.liveByNumber(n)
        if (next == null) {
            toast = "No channel $n"
            return
        }
        CrashLog.note("Channel change by number")
        req = next
        nav.focusMemory["live"] = next.itemId
        showBanner()
    }

    val numbers = rememberNumberEntry { goToChannel(it) }

    /** For live TV: schedule a quiet reconnect. Returns false once it has failed too many times in a row. */
    fun reconnectLive(): Boolean {
        if (req.kind != "live" || liveFailures >= 8) return false
        liveFailures++
        reconnectTick++
        CrashLog.note("Live stream dropped, reconnecting (attempt $liveFailures)")
        toast = "Reconnecting…"
        return true
    }

    fun switchSource(id: String) {
        val src = req.sources.firstOrNull { it.id == id } ?: return
        currentSourceId = id
        currentUrl = src.url
        val pos = player.currentPosition
        load(src.url, pos, sideSubs)
        toast = "Switched to ${src.label}"
    }

    /** Remembers an explicit subtitle choice for this movie or series (see SubChoice). */
    fun rememberSubs(c: SubChoice) {
        app.prefs.saveSubChoice(subKeyOf(req), c)
    }

    fun addOnlineSub(r: SubResult, auto: Boolean = false, startOffset: Long = 0L, restoring: Boolean = false) {
        panel = null
        toast = if (auto || restoring) "Getting ${langName(r.language) ?: r.language} subtitles…" else "Downloading subtitles…"
        scope.launchSafe {
            try {
                val original = app.subs.download(r.fileId)
                onlineSub = original to r
                // Resuming with timing you'd adjusted: load the file already moved.
                val f = if (startOffset != 0L) app.subs.shifted(original, startOffset) else original
                subOffset = startOffset
                appliedOffset = startOffset
                app.prefs.subsOn = true
                if (!auto && !restoring) {
                    rememberSubs(SubChoice(online = true, language = r.language, fileId = r.fileId, forKey = req.progressKey))
                }
                val conf = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
                    .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                    .setLanguage(r.language)
                    .setLabel("${langName(r.language) ?: r.language} (online)")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                // One downloaded file at a time: a better match replaces a poor one.
                val list = listOf(conf)
                sideSubs = list
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setPreferredTextLanguage(r.language)
                    .build()
                load(currentUrl, player.currentPosition, list)
                toast = when {
                    restoring -> "${langName(r.language) ?: r.language} subtitles, as last time"
                    auto -> "${langName(r.language) ?: r.language} subtitles added from OpenSubtitles"
                    else -> "Subtitles added"
                }
            } catch (e: Exception) {
                toast = e.message ?: "Couldn't download subtitles"
            }
        }
    }

    fun step(e: KeyEvent): Long {
        val rc = e.nativeKeyEvent.repeatCount
        return when {
            rc < 3 -> 10_000L
            rc < 10 -> 30_000L
            else -> 60_000L
        }
    }

    fun handleKey(e: KeyEvent): Boolean {
        if (pauseScreen) {
            // Any button brings the picture back. Back also counts as the first of the two presses
            // to leave, so it's left for the Back handler.
            if (e.type == KeyEventType.KeyDown) {
                pauseScreen = false
                pausedSince = System.currentTimeMillis()
            }
            return e.key != Key.Back && e.key != Key.Escape
        }
        // The channel list handles its own keys (Back closes it).
        if (channelList) return false
        if (e.type != KeyEventType.KeyDown) return false
        lastInteraction = System.currentTimeMillis()
        val isLive = req.kind == "live"
        if (isLive || req.kind == "catchup") {
            digitOf(e.key)?.let { d ->
                numbers.type(d)
                return true
            }
            if (numbers.active && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                numbers.take()?.let { n -> scope.launchSafe { goToChannel(n) } }
                return true
            }
        }
        when (e.key) {
            Key.MediaPlayPause -> {
                togglePlay()
                showControls()
                return true
            }
            Key.MediaPlay -> {
                player.play()
                return true
            }
            Key.MediaPause -> {
                player.pause()
                showControls()
                return true
            }
            Key.MediaFastForward -> {
                seekBy(30_000L)
                return true
            }
            Key.MediaRewind -> {
                seekBy(-30_000L)
                return true
            }
            Key.MediaNext -> {
                if (isLive) zap(1) else playNext()
                return true
            }
            Key.MediaPrevious -> {
                if (isLive) zap(-1)
                return true
            }
            Key.ChannelUp -> {
                zap(-1)
                return true
            }
            Key.ChannelDown -> {
                zap(1)
                return true
            }
        }
        if (exitStage == 1 && e.key != Key.Back && e.key != Key.Escape) {
            // The "press Back again" prompt is up. OK picks its button; anything else closes the prompt.
            val select = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            if (select && previousLabel != null) return false
            exitStage = 0
            if (select) return true
        }
        if (error != null || upNext != null || controls || movieEnd) return false
        if (showIntro && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
            player.seekTo(skips.introEnd)
            introSkipped = true
            showIntro = false
            return true
        }
        // Controls hidden: arrows seek or change channel, OK shows the controls.
        return when (e.key) {
            Key.DirectionLeft -> {
                if (isLive) {
                    banner = false
                    channelList = true
                } else {
                    seekBy(-step(e))
                }
                true
            }
            Key.DirectionRight -> {
                if (isLive) {
                    banner = false
                    showControls()
                } else {
                    seekBy(step(e))
                }
                true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (isLive) {
                    banner = false
                    channelList = true
                } else {
                    togglePlay()
                    showControls()
                }
                true
            }
            Key.Info -> {
                if (isLive) showBanner() else showControls()
                true
            }
            Key.DirectionUp -> {
                if (isLive) zap(-1) else showControls()
                true
            }
            Key.DirectionDown -> {
                if (isLive) zap(1) else showControls()
                true
            }
            Key.Menu -> {
                showControls()
                true
            }
            else -> false
        }
    }

    // ---------------------------------------------------------------- effects

    DisposableEffect(player) {
        var lastFps = 0f
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                CrashLog.note(
                    "Player " + when (state) {
                        Player.STATE_BUFFERING -> "buffering"
                        Player.STATE_READY -> "playing"
                        Player.STATE_ENDED -> "reached the end"
                        else -> "idle"
                    },
                )
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    error = null
                    liveFailures = 0
                    if (player.duration > 0) duration = player.duration
                }
                if (state == Player.STATE_ENDED) ended = true
            }

            override fun onTracksChanged(t: Tracks) {
                tracks = t
                if (t.groups.isNotEmpty()) tracksFor = req.url
                // What the decoders are handling: useful when the TV's own decoder crashes.
                val v = t.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }?.let { g ->
                    (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) }
                }
                val a = t.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }?.let { g ->
                    (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) }
                }
                if (v != null && v.frameRate > 1f && v.frameRate != lastFps && app.prefs.config.value.matchFrameRate) {
                    lastFps = v.frameRate
                    DisplayModes.match(ctx as? Activity, v.frameRate)
                }
                if (v != null || a != null) {
                    CrashLog.note(
                        "Tracks: video ${v?.sampleMimeType ?: "-"} ${v?.width ?: 0}x${v?.height ?: 0} ${(v?.bitrate ?: 0).coerceAtLeast(0) / 1000} kbps, " +
                            "audio ${a?.sampleMimeType ?: "-"} ${a?.channelCount ?: 0}ch",
                    )
                }
                val audio = t.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                if (audio.isNotEmpty() && audio.none { g -> (0 until g.length).any { g.isTrackSupported(it) } }) {
                    toast = "This TV can't play this audio format. Try another version, or see the README about the FFmpeg decoder."
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                speed = playbackParameters.speed
            }

            override fun onPlayerError(e: PlaybackException) {
                CrashLog.note("Player error ${e.errorCodeName}: ${e.message}${e.cause?.let { c -> " (${c.javaClass.simpleName}: ${c.message})" } ?: ""}")
                CrashLog.flush()
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
                val decoderProblem = e.errorCode / 1000 == 4
                if (!decoderProblem && reconnectLive()) return
                error = friendlyError(e, app.prefs.account?.maxConnections)
                if (e.errorCode / 1000 == 2) app.provider.check(force = true)
            }
        }
        player.addListener(listener)
        onDispose {
            val r = req
            val pos = player.currentPosition
            val dur = player.duration
            if (r.kind != "live" && pos > 0) {
                app.scope.launch { app.repo.saveProgress(r, pos, if (dur > 0) dur else 0L) }
            }
            player.removeListener(listener)
            DisplayModes.reset(ctx as? Activity)
            CrashLog.note("Player closed")
            player.release()
            CrashLog.flush()
            app.nowPlaying.value = null
        }
    }

    LaunchedEffect(req) {
        val r = req
        skips = if (r.kind == "episode") app.prefs.skips(r.itemId) else Prefs.Skips()
        introSkipped = false
        showIntro = false
        creditsShown = false
        movieEnd = false
        skipFrom = -1L
        currentUrl = r.url
        currentSourceId = r.sourceId
        sideSubs = emptyList()
        subResults = null
        onlineSub = null
        subOffset = 0L
        appliedOffset = 0L
        bestOnline = null
        tracksFor = null
        upNext = null
        val audioLang = TitleParser.ISO[app.prefs.config.value.prefLang]
        val subLang = app.prefs.config.value.subLang.substringBefore('-')
        val tb = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setPreferredAudioLanguage(audioLang)
        // Subtitles start the way you left them for this title, or the way you last had them.
        val saved = if (r.kind == "live") null else app.prefs.subChoice(subKeyOf(r))
        val wantSubs = r.kind != "live" && (saved?.let { !it.off } ?: app.prefs.subsOn)
        if (wantSubs) {
            tb.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(saved?.language ?: subLang)
        } else if (saved?.off == true) {
            tb.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        }
        player.trackSelectionParameters = tb.build()
        load(r.url, r.startMs, emptyList())
        liveNow = null
        liveNext = null
        if (r.kind == "live") {
            // Live TV starts with the channel banner rather than the controls.
            showBanner()
            val item = app.db.items().get(r.itemId)
            liveItem = item
            if (item != null) {
                liveCatchup = app.repo.catchupDays(item.id) > 0
                val guide = app.repo.epg(item)
                liveNow = guide.firstOrNull()
                liveNext = guide.getOrNull(1)
            }
        } else {
            showControls()
        }
    }

    LaunchedEffect(player) {
        var lastSave = System.currentTimeMillis()
        var ticks = 0
        while (true) {
            // Keep the trail on disk while playing, with a memory reading every 30 seconds.
            ticks++
            if (ticks % 60 == 0) CrashLog.note(CrashLog.memoryLine(ctx))
            if (ticks % 20 == 0) CrashLog.flush()
            position = player.currentPosition
            if (player.duration > 0) duration = player.duration
            val clock = System.currentTimeMillis()
            if (req.kind == "episode") {
                val s = skips
                // A run of right presses has ended: if it jumped an intro, remember it for this series.
                if (skipFrom >= 0 && clock - skipAt > 4_000) {
                    val len = skipTo - skipFrom
                    if (skipFrom < 8 * 60_000L && len in 20_000L..200_000L) {
                        skips = s.copy(introStart = skipFrom, introEnd = skipTo)
                        app.prefs.saveSkips(req.itemId, skips)
                        CrashLog.note("Learned where this series' intro is")
                    }
                    skipFrom = -1L
                }
                showIntro = !introSkipped && s.introEnd > 0 &&
                    position in (s.introStart - 15_000L).coerceAtLeast(0L)..(s.introEnd - 5_000L)
                // Credits reached (as learned for this series): bring up Up next early.
                if (!creditsShown && upNext == null && duration > 0 && req.queue.isNotEmpty() && s.creditsLeft > 0) {
                    if (duration - position in 3_000L..s.creditsLeft) {
                        creditsShown = true
                        creditsTick++
                    }
                }
            } else if (req.kind == "movie" && duration > 20 * 60_000L && !creditsShown && player.isPlaying) {
                val learned = app.prefs.movieCreditsLeft
                val at = if (learned > 0) learned else 3 * 60_000L
                if (duration - position in 5_000L..at) {
                    creditsShown = true
                    movieEnd = true
                }
            }
            val pausedByYou = req.kind != "live" && !player.playWhenReady && player.playbackState == Player.STATE_READY
            if (pausedByYou) {
                val t = System.currentTimeMillis()
                if (pausedSince == 0L) pausedSince = t
                if (!pauseScreen && t - pausedSince > 3 * 60_000L) pauseScreen = true
            } else {
                pausedSince = 0L
                pauseScreen = false
            }
            val r = req
            val texts = textRefs(tracks)
            val subsOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
            app.nowPlaying.value = NowPlaying(
                title = r.title,
                subtitle = r.subtitle,
                image = r.image,
                kind = r.kind,
                positionMs = position,
                durationMs = duration,
                playing = player.isPlaying,
                speed = player.playbackParameters.speed,
                hasNext = r.queue.isNotEmpty(),
                subtitles = texts.mapIndexed { i, t -> SubTrack(i, textLabel(t.format, i), !subsOff && t.selected) },
                subOffsetMs = if (onlineSub != null) subOffset else null,
            )
            val now = System.currentTimeMillis()
            if (r.kind != "live" && player.isPlaying && now - lastSave > 10_000) {
                lastSave = now
                app.repo.saveProgress(r, position, duration)
            }
            if (controls && panel == null && error == null && upNext == null && player.isPlaying && now - lastInteraction > 5_000) {
                controls = false
            }
            delay(500)
        }
    }

    LaunchedEffect(ended) {
        if (!ended) return@LaunchedEffect
        val r = req
        if (r.kind == "live") {
            if (!reconnectLive()) error = "The channel stopped streaming."
            return@LaunchedEffect
        }
        app.repo.saveProgress(r, duration, duration)
        if (r.queue.isEmpty()) {
            nav.pop()
            return@LaunchedEffect
        }
        if (!app.prefs.config.value.autoplayNext) {
            upNext = -1
            return@LaunchedEffect
        }
        var n = 10
        upNext = n
        while (n > 0) {
            delay(1000)
            if (upNext == null) return@LaunchedEffect
            n--
            upNext = n
        }
        playNext()
    }

    // Up next at the learned credits point (the end-of-episode path is above).
    LaunchedEffect(creditsTick) {
        if (creditsTick == 0) return@LaunchedEffect
        if (!app.prefs.config.value.autoplayNext) {
            upNext = -1
            return@LaunchedEffect
        }
        var n = 10
        upNext = n
        while (n > 0) {
            delay(1000)
            if (upNext == null) return@LaunchedEffect
            n--
            upNext = n
        }
        playNext()
    }

    LaunchedEffect(movieEnd) {
        if (!movieEnd) return@LaunchedEffect
        movieEndPicks = try {
            app.repo.movieDetails(req.itemId)?.similar?.take(4).orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(controls, error, upNext != null, exitStage, movieEnd, channelList) {
        when {
            channelList -> Unit // the list takes focus itself
            exitStage == 1 && previousLabel != null -> exitFocus.tryFocus(60)
            exitStage > 0 -> rootFocus.tryFocus(30)
            error != null -> errorFocus.tryFocus(80)
            upNext != null -> upNextFocus.tryFocus(80)
            movieEnd -> movieEndFocus.tryFocus(80)
            controls -> mainFocus.tryFocus(60)
            else -> rootFocus.tryFocus(30)
        }
    }

    LaunchedEffect(reconnectTick) {
        if (reconnectTick == 0) return@LaunchedEffect
        delay((liveFailures * 1_000L).coerceAtMost(5_000L))
        load(currentUrl, 0L, sideSubs)
    }

    // Stop live TV (and pause everything else) when you leave Couch, then pick it back up when you return.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        var stoppedByUs = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    stoppedByUs = true
                    if (req.kind == "live") player.stop() else player.pause()
                }
                Lifecycle.Event.ON_START -> if (stoppedByUs) {
                    stoppedByUs = false
                    if (req.kind == "live") {
                        player.prepare()
                        player.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3500)
            toast = null
        }
    }

    // No subtitles in your language: look online in the background. If you watch with subtitles on,
    // the best match is downloaded and switched on; otherwise it waits in the Subtitles menu.
    LaunchedEffect(tracksFor) {
        val r = req
        if (tracksFor == null || (r.kind != "movie" && r.kind != "episode")) return@LaunchedEffect
        // Subtitles you picked for this title before come back the same way.
        val saved = app.prefs.subChoice(subKeyOf(r))
        if (saved != null) {
            val texts = textRefs(tracks)
            when {
                saved.off -> player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                saved.online && saved.fileId > 0 && saved.forKey == r.progressKey && app.subs.configured ->
                    addOnlineSub(SubResult(saved.fileId, saved.language ?: "en", "", 0, false), startOffset = saved.offsetMs, restoring = true)
                else -> {
                    val pick = texts.firstOrNull { !saved.online && it.format.label == saved.label && it.format.language == saved.language }
                        ?: texts.firstOrNull { it.format.language != null && it.format.language == saved.language }
                    if (pick != null) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(pick.group.mediaTrackGroup, pick.index))
                            .build()
                    } else if (saved.language != null && app.subs.configured) {
                        // Not in this stream (another episode, another version): the best match online.
                        val res = try {
                            app.subs.search(r, saved.language)
                        } catch (e: Exception) {
                            emptyList()
                        }
                        if (req !== r) return@LaunchedEffect
                        subResults = res
                        (res.firstOrNull { !it.hearingImpaired } ?: res.firstOrNull())?.let { addOnlineSub(it, restoring = true) }
                    }
                }
            }
            return@LaunchedEffect
        }
        if (!app.prefs.config.value.autoSubs || !app.subs.configured) return@LaunchedEffect
        val lang = app.prefs.config.value.subLang
        val short = lang.substringBefore('-')
        if (textRefs(tracks).any { it.format.language?.lowercase()?.startsWith(short) == true }) return@LaunchedEffect
        delay(2_000)
        val res = try {
            app.subs.search(r, lang)
        } catch (e: Exception) {
            CrashLog.note("Subtitle search failed: ${e.message}")
            return@LaunchedEffect
        }
        if (req !== r) return@LaunchedEffect
        if (subResults == null) subResults = res
        bestOnline = res.firstOrNull { !it.hearingImpaired } ?: res.firstOrNull()
        val best = bestOnline
        if (best != null && app.prefs.subsOn && onlineSub == null) addOnlineSub(best, auto = true)
    }

    // Timing nudges are collected for a moment, then applied by reloading the subtitle file moved in time.
    LaunchedEffect(subOffset) {
        val (file, r) = onlineSub ?: return@LaunchedEffect
        if (subOffset == appliedOffset) return@LaunchedEffect
        delay(900)
        val f = try {
            app.subs.shifted(file, subOffset)
        } catch (e: Exception) {
            toast = "Couldn't change the timing"
            return@LaunchedEffect
        }
        appliedOffset = subOffset
        app.prefs.subChoice(subKeyOf(req))?.takeIf { it.online }?.let { rememberSubs(it.copy(offsetMs = subOffset)) }
            ?: rememberSubs(SubChoice(online = true, language = r.language, fileId = r.fileId, forKey = req.progressKey, offsetMs = subOffset))
        val conf = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage(r.language)
            .setLabel("${langName(r.language) ?: r.language} (online)")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        sideSubs = listOf(conf)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredTextLanguage(r.language)
            .build()
        load(currentUrl, player.currentPosition, sideSubs)
        toast = "Subtitles ${offsetLabel(subOffset)}"
    }

    LaunchedEffect(panel) {
        if (panel == Panel.SubsOnline && subResults == null) {
            val lang = app.prefs.config.value.subLang
            subMessage = "Searching OpenSubtitles…"
            try {
                val res = app.subs.search(req, lang)
                subResults = res
                subMessage = if (res.isEmpty()) "Nothing found in ${SUB_LANGS.firstOrNull { it.first == lang }?.second ?: lang}. Change the language in Settings." else null
            } catch (e: Exception) {
                subResults = emptyList()
                subMessage = e.message
            }
        }
    }

    LaunchedEffect(Unit) {
        app.bus.commands.collect { c ->
            if (c !is RemoteCommand.Control) return@collect
            when (c.cmd) {
                "toggle" -> togglePlay()
                "play" -> player.play()
                "pause" -> player.pause()
                "seek" -> seekBy((c.value * 1000).toLong())
                "seekTo" -> {
                    player.seekTo((c.value * 1000).toLong())
                    showControls()
                }
                "speed" -> player.setPlaybackSpeed(c.value.toFloat().coerceIn(0.25f, 3f))
                "next" -> playNext()
                "channel" -> scope.launchSafe { goToChannel(c.value.toInt()) }
                "zapUp" -> zap(-1)
                "zapDown" -> zap(1)
                "stop" -> nav.pop()
                "subShift" -> {
                    if (onlineSub == null) {
                        toast = "Timing works on subtitles found online. Pick Find online first."
                    } else {
                        subOffset += c.value.toLong()
                        toast = "Subtitles: ${offsetLabel(subOffset)}"
                    }
                }
                "audioShift" -> {
                    val step = c.value.toInt()
                    app.prefs.update {
                        it.copy(audioOffsetMs = if (step == 0) 0 else (it.audioOffsetMs + step).coerceIn(-Config.AUDIO_OFFSET_MAX, Config.AUDIO_OFFSET_MAX))
                    }
                    toast = TextTools.audioOffsetLabel(app.prefs.config.value.audioOffsetMs)
                }
                "subSize" -> {
                    app.prefs.update { it.copy(subSize = (it.subSize + c.value.toInt()).coerceIn(0, SUB_SIZES.lastIndex)) }
                    toast = "Subtitle size: ${SUB_SIZES[app.prefs.config.value.subSize].first}"
                }
                "subsOff" -> {
                    app.prefs.subsOn = false
                    rememberSubs(SubChoice(off = true))
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    toast = "Subtitles off"
                }
                "subsOn" -> {
                    // value = track number from the phone, or -1 to pick the best match for the subtitle language.
                    val texts = textRefs(tracks)
                    val lang = app.prefs.config.value.subLang.substringBefore('-')
                    val pick = texts.getOrNull(c.value.toInt())
                        ?: texts.firstOrNull { it.format.language?.startsWith(lang) == true }
                        ?: texts.firstOrNull()
                    val b = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    if (pick != null) b.setOverrideForType(TrackSelectionOverride(pick.group.mediaTrackGroup, pick.index))
                    player.trackSelectionParameters = b.build()
                    val best = bestOnline
                    when {
                        pick != null -> {
                            app.prefs.subsOn = true
                            if (c.value >= 0) rememberSubs(subChoiceFor(pick.format, onlineSub?.second, req.progressKey))
                            toast = "Subtitles: ${textLabel(pick.format, texts.indexOf(pick))}"
                        }
                        best != null -> addOnlineSub(best)
                        else -> toast = "This stream has no subtitles. Try Find online."
                    }
                }
                "subsSearch" -> {
                    showControls()
                    panel = Panel.SubsOnline
                }
            }
        }
    }

    // Staged exit: first Back shows the prompt (first bar fills, a timer runs down), the second
    // Back fills the second bar, fades to black and goes Home.
    LaunchedEffect(exitStage) {
        when (exitStage) {
            1 -> {
                exitSeg2.snapTo(0f)
                exitFade.snapTo(0f)
                exitSeg1.snapTo(0f)
                exitTimer.snapTo(1f)
                launch { exitSeg1.animateTo(1f, tween(260)) }
                exitTimer.animateTo(0f, tween(5000, easing = LinearEasing))
                exitStage = 0
            }
            2 -> {
                learnFromExit(player, req, app)
                launch { exitSeg2.animateTo(1f, tween(200)) }
                exitFade.animateTo(1f, tween(260))
                CrashLog.note("Left the player")
                nav.popToMain()
            }
        }
    }

    LaunchedEffect(req.itemId) {
        if (req.kind == "live") return@LaunchedEffect
        val item = app.db.items().get(req.itemId) ?: return@LaunchedEffect
        titleLogo = try {
            app.art.get(item, needLogo = true)?.logo
        } catch (e: Exception) {
            null
        }
    }

    LaunchedEffect(bannerTick) {
        if (!banner) return@LaunchedEffect
        delay(5_000)
        banner = false
    }

    // Time spent on each channel, for the automatic Most watched list.
    LaunchedEffect(req.itemId) {
        if (req.kind != "live") return@LaunchedEffect
        val id = req.itemId
        while (true) {
            delay(30_000)
            if (isPlaying) app.prefs.addLiveTime(id, 30)
        }
    }

    // Back twice always leaves, whatever is on screen: the first press also clears the pause
    // screen, the Up next card or the controls, so no press is ever "used up" by something else.
    BackHandler {
        when {
            // Nothing is playing, so there's nothing to confirm.
            error != null -> nav.popToMain()
            exitStage == 1 -> exitStage = 2
            exitStage == 2 -> Unit
            else -> {
                if (pauseScreen) {
                    pauseScreen = false
                    pausedSince = System.currentTimeMillis()
                }
                movieEnd = false
                upNext = null
                controls = false
                exitStage = 1
            }
        }
    }

    // ---------------------------------------------------------------- UI

    val r = req
    val isLive = r.kind == "live"

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { handleKey(it) }
            .focusable(),
    ) {
        AndroidView(
            factory = { c ->
                val exo = player
                PlayerView(c).apply {
                    useController = false
                    this.player = exo
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    keepScreenOn = true
                    isFocusable = false
                    isFocusableInTouchMode = false
                    subtitleView?.setStyle(
                        CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null,
                        ),
                    )
                    subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.15f)
                }
            },
            update = { v ->
                v.resizeMode = resizeMode
                v.subtitleView?.setStyle(
                    CaptionStyleCompat(
                        android.graphics.Color.WHITE,
                        if (cfgNow.subBox) android.graphics.Color.argb(170, 0, 0, 0) else android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                        if (cfgNow.subBox) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        null,
                    ),
                )
                v.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * SUB_SIZES[cfgNow.subSize.coerceIn(0, SUB_SIZES.lastIndex)].second)
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering && error == null) {
            Centered { Spinner(56.dp) }
        }

        if (controls && error == null) {
            // Top: what's playing.
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .padding(start = ScreenPad, end = ScreenPad, top = 30.dp, bottom = 50.dp),
            ) {
                Text(r.title, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                r.subtitle?.let { Text(it, fontSize = 15.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
            }

            // Bottom: scrubber + buttons
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.9f))))
                    .padding(start = ScreenPad, end = ScreenPad, top = 90.dp, bottom = 18.dp),
            ) {
                if (!isLive) {
                    SeekBar(
                        position = position,
                        duration = duration,
                        // Down from the timeline lands on Play, not on whichever button sits nearest the middle.
                        modifier = Modifier.focusRequester(mainFocus).focusProperties { down = playFocus },
                        onSeek = { delta -> seekBy(delta) },
                        onToggle = { togglePlay() },
                        stepFor = { step(it) },
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(formatTime(position), fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
                        Spacer(Modifier.weight(1f))
                        val left = (duration - position).coerceAtLeast(0L)
                        Text(if (duration > 0) "-${formatTime(left)}" else "", fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
                    }
                } else {
                    // Live: what's on, and how far along it is.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.background(Danger, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { Text("LIVE", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        val now = liveNow
                        Text(
                            now?.title ?: "Live TV",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false),
                        )
                        Spacer(Modifier.weight(1f))
                        Text("▲ ▼ change channel", fontSize = 12.sp, color = Faint)
                    }
                }
                Spacer(Modifier.height(18.dp))
                val subsOn = textRefs(tracks).any { it.selected } &&
                    !player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    RoundControl(
                        if (isPlaying) "Pause" else "Play",
                        (if (isLive) Modifier.focusRequester(mainFocus) else Modifier).focusRequester(playFocus),
                        icon = if (isPlaying) PIcon.Pause else PIcon.Play,
                        big = true,
                    ) { togglePlay() }
                    if (r.queue.isNotEmpty()) RoundControl("Next episode", icon = PIcon.Next) { playNext() }
                    if (isLive) {
                        RoundControl("All channels", icon = PIcon.Channels) {
                            controls = false
                            channelList = true
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    RoundControl("Subtitles", icon = PIcon.Subtitles, active = subsOn) { panel = Panel.Subs }
                    RoundControl("Audio", icon = PIcon.Audio) { panel = Panel.Audio }
                    if (!isLive) RoundControl("Speed", text = speedLabel(speed), active = speed != 1f) { panel = Panel.Speed }
                    val height = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                        ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).height } } ?: 0
                    RoundControl(
                        "Quality",
                        text = when {
                            height >= 1800 -> "4K"
                            height >= 700 -> "HD"
                            height > 0 -> "SD"
                            else -> "HD"
                        },
                    ) { panel = Panel.Quality }
                    RoundControl("Picture · ${resizeLabel(resizeMode)}", icon = PIcon.Picture) {
                        resizeMode = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }
                    if (r.sources.size > 1) RoundControl("Version", icon = PIcon.Versions) { panel = Panel.Source }
                }
            }
        }

        val un = upNext
        if (un != null && error == null) {
            val next = r.queue.firstOrNull()
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(ScreenPad)
                    .width(380.dp)
                    .background(PanelBg.copy(alpha = 0.95f), RoundedCornerShape(14.dp))
                    .padding(20.dp),
            ) {
                Text(if (un >= 0) "Up next in $un" else "Up next", fontSize = 13.sp, color = Accent, fontWeight = FontWeight.Bold)
                Text(next?.subtitle ?: "Next episode", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Play now", Modifier.focusRequester(upNextFocus), primary = true, small = true) { playNext() }
                    if (ended) {
                        ActionButton("Cancel", small = true) {
                            upNext = null
                            nav.pop()
                        }
                    } else {
                        // Came up at the credits: carry on watching them.
                        ActionButton("Watch credits", small = true) { upNext = null }
                    }
                }
            }
        }

        val err = error
        if (err != null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
                Column(Modifier.width(600.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Can't play this right now", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(err, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 10.dp))
                    Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ActionButton("Try again", Modifier.focusRequester(errorFocus), primary = true) {
                            load(currentUrl, player.currentPosition, sideSubs)
                        }
                        val alt = r.sources.firstOrNull { it.id != currentSourceId }
                        if (alt != null) ActionButton("Try ${alt.label}") { switchSource(alt.id) }
                        ActionButton(previousLabel ?: "Back") { nav.pop() }
                    }
                }
            }
        }

        if (showIntro && !controls && upNext == null && error == null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = ScreenPad, bottom = 48.dp)
                    .background(Color.White, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Text("Skip intro   ·   OK", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.Black) }
        }

        if (movieEnd && error == null && upNext == null) {
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(ScreenPad)
                    .width(460.dp)
                    .background(PanelBg.copy(alpha = 0.95f), RoundedCornerShape(14.dp))
                    .padding(20.dp),
            ) {
                Text("Credits", fontSize = 13.sp, color = Accent, fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Back to Home", Modifier.focusRequester(movieEndFocus), primary = true, small = true) {
                        learnFromExit(player, req, app)
                        nav.popToMain()
                    }
                    ActionButton("Keep watching", small = true) { movieEnd = false }
                }
                if (movieEndPicks.isNotEmpty()) {
                    Text("More like this", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        movieEndPicks.forEach { m ->
                            PosterCard(title = m.title, image = m.poster, width = 78.dp, item = m, showCaption = false) {
                                nav.replaceTop(Screen.Movie(m.id))
                            }
                        }
                    }
                }
            }
        }

        if (pauseScreen) PauseScreen(req.title, req.subtitle, titleLogo, position, duration)

        if (isLive && banner && !controls && !channelList && exitStage == 0 && error == null) {
            ChannelBanner(
                liveItem,
                r.title,
                r.subtitle,
                liveNow,
                liveNext,
                liveCatchup,
                Modifier.align(Alignment.BottomStart),
            )
        }
        if (isLive && channelList) {
            ChannelListOverlay(
                app,
                r,
                onPick = { ch, list ->
                    channelList = false
                    if (ch.id != r.itemId) {
                        scope.launchSafe {
                            app.repo.livePlay(ch.id, list.map { it.id })?.let {
                                CrashLog.note("Channel change from the list")
                                req = it
                                nav.focusMemory["live"] = it.itemId
                                showBanner()
                            }
                        }
                    } else {
                        showBanner()
                    }
                },
                onToggleFavorite = { ch ->
                    scope.launchSafe {
                        val on = app.repo.toggleFavorite(ch.id)
                        toast = if (on) "${ch.title} added to Favorites" else "${ch.title} removed from Favorites"
                    }
                },
                onClose = {
                    channelList = false
                    rootFocus.requestFocus()
                },
            )
        }

        if (exitStage > 0) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
                    .width(440.dp)
                    .background(PanelBg.copy(alpha = 0.94f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Two steps: the first lights up now, the second on the next Back.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(exitSeg1.value, exitSeg2.value).forEach { f ->
                        Box(Modifier.width(70.dp).height(6.dp).background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(3.dp))) {
                            Box(Modifier.fillMaxWidth(f.coerceIn(0.001f, 1f)).fillMaxHeight().background(Accent, RoundedCornerShape(3.dp)))
                        }
                    }
                }
                Text("Press Back again for Home", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                if (previousLabel != null) {
                    ActionButton(previousLabel, Modifier.padding(top = 12.dp).focusRequester(exitFocus), small = true) {
                        exitStage = 0
                        nav.pop()
                    }
                }
                // Runs down while the prompt waits for the second press.
                Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.1f))) {
                    Box(Modifier.fillMaxWidth(exitTimer.value.coerceIn(0.001f, 1f)).fillMaxHeight().background(Color.White.copy(alpha = 0.45f)))
                }
            }
            if (exitFade.value > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = exitFade.value)))
        }

        NumberOverlay(numbers, Modifier.align(Alignment.TopStart).padding(top = 28.dp, start = ScreenPad))

        val t = toast
        if (t != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = ScreenPad)
                    .width(420.dp)
                    .background(PanelBg.copy(alpha = 0.95f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(t, fontSize = 14.sp)
            }
        }
    }

    // ---------------------------------------------------------------- panels

    fun refs(type: Int): List<TrackRef> =
        tracks.groups.filter { it.type == type }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { TrackRef(g, it) } }

    // Quality of each version, from the provider. Looked up the first time the Version list opens.
    var versionQuality by remember(r.itemId) { mutableStateOf<Map<String, String>?>(null) }
    LaunchedEffect(panel == Panel.Source) {
        if (panel == Panel.Source && versionQuality == null && r.sources.size > 1) {
            versionQuality = app.repo.versionQualities(r.sources.map { it.id })
        }
    }

    when (panel) {
        Panel.Speed -> SidePanel(
            title = "Playback speed",
            options = SPEEDS.map { Opt(it, speedLabel(it) + if (it == 1f) " (normal)" else "") },
            isSelected = { it == speed },
            onSelect = {
                player.setPlaybackSpeed(it)
                panel = null
            },
            onDismiss = { panel = null },
        )
        Panel.Quality -> {
            val video = refs(C.TRACK_TYPE_VIDEO).sortedByDescending { it.format.height }
            val overridden = player.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_VIDEO }
            SidePanel(
                title = "Quality",
                options = listOf(Opt<TrackRef?>(null, "Auto", "Picks the best quality your connection can handle")) +
                    video.map { Opt<TrackRef?>(it, videoLabel(it.format)) },
                isSelected = { v -> if (v == null) !overridden else overridden && v.selected },
                onSelect = { v ->
                    val b = player.trackSelectionParameters.buildUpon()
                    if (v == null) {
                        b.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    } else {
                        b.setOverrideForType(TrackSelectionOverride(v.group.mediaTrackGroup, v.index))
                    }
                    player.trackSelectionParameters = b.build()
                    panel = null
                },
                onDismiss = { panel = null },
                message = if (video.size <= 1) {
                    if (r.sources.size > 1) "This stream has one quality. Your provider has other versions of this title under Version." else "This stream only comes in one quality."
                } else {
                    null
                },
            )
        }
        Panel.Audio -> {
            val audio = refs(C.TRACK_TYPE_AUDIO)
            SidePanel(
                title = "Audio",
                // null is the sound timing row at the end.
                options = audio.mapIndexed { i, t -> Opt<TrackRef?>(t, audioLabel(t.format, i)) } +
                    Opt<TrackRef?>(null, "Sound timing", TextTools.audioOffsetLabel(cfgNow.audioOffsetMs)),
                isSelected = { it?.selected == true },
                onSelect = { t ->
                    if (t == null) {
                        panel = Panel.AudioTiming
                    } else {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
                            .build()
                        panel = null
                    }
                },
                onDismiss = { panel = null },
                message = if (audio.isEmpty()) "No audio tracks this TV can play." else null,
            )
        }
        Panel.AudioTiming -> SidePanel(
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
            onDismiss = { panel = Panel.Audio },
            message = "Now: ${TextTools.audioOffsetLabel(cfgNow.audioOffsetMs)}. Kept for everything you watch, " +
                "so a soundbar that lags only needs fixing once.",
        )
        Panel.Subs -> {
            val text = refs(C.TRACK_TYPE_TEXT)
            val disabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
            val anySelected = !disabled && text.any { it.selected }
            SidePanel(
                title = "Subtitles",
                options = listOf(Opt(-1, "Off")) +
                    text.mapIndexed { i, t -> Opt(i, textLabel(t.format, i)) } +
                    listOfNotNull(
                        bestOnline?.takeIf { onlineSub == null }?.let { b ->
                            Opt(-5, "${langName(b.language) ?: b.language}, best match online", b.release)
                        },
                        Opt(-2, "Search online…", if (app.subs.configured) "OpenSubtitles" else "Needs a free OpenSubtitles key (add it from your phone)"),
                        Opt(-3, "Text size: ${SUB_SIZES[cfgNow.subSize.coerceIn(0, SUB_SIZES.lastIndex)].first}", "OK to change"),
                        Opt(-4, "Timing", if (onlineSub != null) offsetLabel(subOffset) else "For subtitles found online"),
                    ),
                isSelected = { v -> if (v == -1) !anySelected else v >= 0 && anySelected && text[v].selected },
                onSelect = { v ->
                    when {
                        v == -1 -> {
                            app.prefs.subsOn = false
                            rememberSubs(SubChoice(off = true))
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                            panel = null
                        }
                        v == -2 -> panel = Panel.SubsOnline
                        v == -3 -> app.prefs.update { it.copy(subSize = (it.subSize + 1) % SUB_SIZES.size) }
                        v == -4 -> panel = Panel.SubTiming
                        v == -5 -> bestOnline?.let { addOnlineSub(it) }
                        else -> {
                            app.prefs.subsOn = true
                            val t = text[v]
                            rememberSubs(subChoiceFor(t.format, onlineSub?.second, req.progressKey))
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
                                .build()
                            panel = null
                        }
                    }
                },
                onDismiss = { panel = null },
            )
        }
        Panel.SubsOnline -> {
            val list = subResults.orEmpty()
            SidePanel(
                title = "Online subtitles",
                options = list.map { s ->
                    Opt(
                        s,
                        s.release,
                        listOfNotNull(langName(s.language) ?: s.language, "%,d downloads".format(s.downloads), if (s.hearingImpaired) "SDH" else null).joinToString(" · "),
                    )
                },
                isSelected = { false },
                onSelect = { addOnlineSub(it) },
                onDismiss = { panel = null },
                message = subMessage,
            )
        }
        Panel.SubTiming -> SidePanel(
            title = "Subtitle timing",
            options = if (onlineSub == null) {
                listOf(Opt(1L, "Find subtitles online…"))
            } else {
                listOf(
                    Opt(-500L, "Sooner by 0.5 s", "When the words come after the speech"),
                    Opt(500L, "Later by 0.5 s", "When the words come before the speech"),
                    Opt(-100L, "Sooner by 0.1 s"),
                    Opt(100L, "Later by 0.1 s"),
                    Opt(0L, "Reset"),
                )
            },
            isSelected = { false },
            onSelect = { v ->
                if (onlineSub == null) {
                    panel = Panel.SubsOnline
                } else {
                    subOffset = if (v == 0L) 0L else subOffset + v
                }
            },
            onDismiss = { panel = Panel.Subs },
            message = if (onlineSub == null) {
                "Timing can be adjusted on subtitles found online. Built-in subtitles are timed by the video itself."
            } else {
                "Now: ${offsetLabel(subOffset)}. The picture pauses for a moment while the change is applied."
            },
        )
        Panel.Source -> SidePanel(
            title = "Version",
            options = r.sources.map { s ->
                val q = versionQuality?.get(s.id)
                    ?: (if (s.id == currentSourceId) playingQuality(tracks) else null)
                    ?: (if (versionQuality == null) "Checking quality…" else "No quality details from your provider")
                Opt(s.id, s.label, q)
            },
            isSelected = { it == currentSourceId },
            onSelect = {
                panel = null
                switchSource(it)
            },
            onDismiss = { panel = null },
            message = "Other copies of this title from your provider. Your position is kept.",
        )
        null -> Unit
    }
}

@Composable
private fun SeekBar(
    position: Long,
    duration: Long,
    modifier: Modifier,
    onSeek: (Long) -> Unit,
    onToggle: () -> Unit,
    stepFor: (KeyEvent) -> Long,
) {
    var focused by remember { mutableStateOf(false) }
    val frac = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(
        modifier
            .fillMaxWidth()
            .height(22.dp)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> {
                        onSeek(-stepFor(e))
                        true
                    }
                    Key.DirectionRight -> {
                        onSeek(stepFor(e))
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        onToggle()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val h = if (focused) 8.dp else 5.dp
        Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.25f)))
        Box(Modifier.fillMaxWidth(frac).height(h).clip(RoundedCornerShape(4.dp)).background(if (focused) Color.White else Color.White.copy(alpha = 0.85f)))
        if (focused) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .height(18.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(Modifier.offset(x = 9.dp).size(18.dp).clip(RoundedCornerShape(50)).background(Color.White))
            }
        }
    }
}

// ---------------------------------------------------------------- player setup & labels

/**
 * Sound timing. The picture follows the sound's clock, so reporting the sound a little further on
 * shows each frame sooner and the sound lands later, and the other way round. Read on every frame,
 * so a change applies straight away.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class SoundTimingSink(sink: AudioSink, private val app: CouchApp) : ForwardingAudioSink(sink) {
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val p = super.getCurrentPositionUs(sourceEnded)
        if (p == AudioSink.CURRENT_POSITION_NOT_SET) return p
        return p + app.prefs.config.value.audioOffsetMs * 1000L
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun buildPlayer(ctx: Context, app: CouchApp, live: Boolean): ExoPlayer {
    val http = OkHttpDataSource.Factory(app.http).setUserAgent(app.prefs.config.value.userAgent)
    val data = DefaultDataSource.Factory(ctx, http)
    val extractors = DefaultExtractorsFactory()
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
        .setConstantBitrateSeekingEnabled(true)
    val renderers = object : DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? =
            super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)?.let { SoundTimingSink(it, app) }
    }
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        .setEnableDecoderFallback(true)
    // Keep the buffer modest. A 60-second buffer of a high-bitrate live channel can take well over
    // 100 MB of memory, which is enough to crash the app on many TVs.
    // Live TV needs even less: it can't skip ahead, and a small buffer keeps channel changes light.
    val loadControl = if (live) {
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(8_000, 20_000, 1_500, 2_500)
            .setTargetBufferBytes(24 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    } else {
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 30_000, 1_500, 3_000)
            .setTargetBufferBytes(48 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }
    return ExoPlayer.Builder(ctx, renderers)
        .setMediaSourceFactory(DefaultMediaSourceFactory(data, extractors))
        .setLoadControl(loadControl)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun friendlyError(e: PlaybackException, screens: Int?): String {
    // The provider's HTTP answer says most about why a stream was refused.
    var c: Throwable? = e.cause
    var http = 0
    while (c != null && http == 0) {
        if (c is HttpDataSource.InvalidResponseCodeException) http = c.responseCode
        c = c.cause
    }
    val limit = screens?.let { if (it == 1) " (your plan allows one at a time)" else " (your plan allows $it at a time)" } ?: ""
    val why = when {
        http == 401 || http == 403 || http == 458 || http == 509 ->
            "Your provider refused this stream. Usually that means too many screens are watching at once$limit, " +
                "or the subscription has ended. If neither, try another Player identity in Settings > Playback."
        http == 404 || http == 410 ->
            "This title isn't on your provider's server anymore. Try another version, or refresh the library."
        http >= 500 ->
            "Your provider's server is having trouble (error $http). Try again in a few minutes."
        e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
            "Your provider refused the stream. You may be at your connection limit, or the provider blocks this player (try another Player identity in Settings)."
        e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Your provider isn't answering. Their server may be busy or down; try again shortly."
        e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
            "Can't reach your provider. Check the TV's internet connection; if that's fine, the provider may be down."
        else -> when (e.errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            -> "This TV can't decode this video or audio format. Try another version."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            -> "The stream is damaged or in an unsupported format."
            else -> "Playback failed."
        }
    }
    return "$why\n(${e.errorCodeName}${if (http > 0) ", HTTP $http" else ""})"
}

private fun speedLabel(s: Float): String =
    if (s == s.toInt().toFloat()) "${s.toInt()}×" else "${s}×"

private fun resizeLabel(mode: Int): String = when (mode) {
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
    else -> "Fit"
}

fun langName(code: String?): String? {
    if (code.isNullOrBlank() || code == "und") return null
    val name = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
    return name.ifBlank { code }
}

private fun videoLabel(f: Format): String {
    val res = if (f.height > 0) "${f.height}p" else "Video"
    val rate = if (f.bitrate > 0) " · %.1f Mbps".format(f.bitrate / 1_000_000.0) else ""
    val fps = if (f.frameRate > 0) " · ${f.frameRate.toInt()} fps" else ""
    return res + rate + fps
}

/** What's actually playing, from the decoder: the fallback when the provider says nothing. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun playingQuality(t: Tracks): String? {
    fun selected(type: Int): Format? = t.groups.firstOrNull { it.type == type && it.isSelected }?.let { g ->
        (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) }
    }
    val v = selected(C.TRACK_TYPE_VIDEO)
    val a = selected(C.TRACK_TYPE_AUDIO)
    fun codec(mime: String?): String? = when (mime) {
        null -> null
        "video/avc" -> "h264"
        "video/hevc" -> "hevc"
        "video/av01" -> "av1"
        "video/x-vnd.on2.vp9" -> "vp9"
        "video/mpeg2" -> "mpeg2video"
        "audio/mp4a-latm" -> "aac"
        "audio/ac3" -> "ac3"
        "audio/eac3", "audio/eac3-joc" -> "eac3"
        "audio/vnd.dts", "audio/vnd.dts.hd" -> "dts"
        "audio/true-hd" -> "truehd"
        "audio/mpeg" -> "mp3"
        "audio/opus" -> "opus"
        else -> null
    }
    val kbps = listOfNotNull(v?.bitrate, a?.bitrate).filter { it > 0 }.sum() / 1000
    return TextTools.qualityLine(
        width = v?.width?.coerceAtLeast(0) ?: 0,
        height = v?.height?.coerceAtLeast(0) ?: 0,
        videoCodec = codec(v?.sampleMimeType),
        audioCodec = codec(a?.sampleMimeType),
        channels = a?.channelCount?.coerceAtLeast(0) ?: 0,
        kbps = if (v?.bitrate?.let { it > 0 } == true) kbps else 0,
    )
}

private fun audioLabel(f: Format, i: Int): String {
    val channels = when (f.channelCount) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> if (f.channelCount > 0) "${f.channelCount} ch" else null
    }
    val codec = when (f.sampleMimeType) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital+"
        MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
        MimeTypes.AUDIO_TRUEHD -> "TrueHD"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_OPUS -> "Opus"
        else -> null
    }
    val name = f.label ?: langName(f.language) ?: "Track ${i + 1}"
    return listOfNotNull(name, channels, codec).joinToString(" · ")
}

private fun textLabel(f: Format, i: Int): String {
    val name = f.label ?: langName(f.language) ?: "Subtitles ${i + 1}"
    val forced = if (f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) " (forced)" else ""
    return name + forced
}


/** Shown after a few minutes paused: dimmed, with the title slowly moving so nothing stays still on the screen. */
@Composable
private fun PauseScreen(title: String, subtitle: String?, logo: String?, position: Long, duration: Long) {
    val spots = remember { listOf(-0.6f to -0.5f, 0.4f to -0.2f, -0.3f to 0.45f, 0.55f to 0.5f, -0.7f to 0.1f, 0.2f to -0.6f) }
    var spot by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(9_000)
            spot = (spot + 1) % spots.size
        }
    }
    val x by animateFloatAsState(spots[spot].first, tween(8_500), label = "px")
    val y by animateFloatAsState(spots[spot].second, tween(8_500), label = "py")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f))) {
        Column(Modifier.align(BiasAlignment(x, y)).width(440.dp)) {
            TitleArt(title, logo, fontSize = 32.sp, maxWidth = 440.dp, logoHeight = 110.dp)
            subtitle?.let { Text(it, fontSize = 15.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(top = 8.dp)) }
            Text(
                "Paused · ${formatTime(position)}" + if (duration > 0) " of ${formatTime(duration)}" else "",
                fontSize = 14.sp,
                color = Muted,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text("Press any button to come back", fontSize = 12.sp, color = Faint, modifier = Modifier.padding(top = 4.dp))
        }
    }
}


/**
 * Leaving near the end teaches Couch where the credits start: per series for episodes, and in
 * general for movies.
 */
private fun learnFromExit(player: ExoPlayer, req: PlayRequest, app: CouchApp) {
    val dur = player.duration
    val pos = player.currentPosition
    if (dur <= 0) return
    val left = dur - pos
    when (req.kind) {
        "episode" -> if (pos >= dur * 0.88 && left in 20_000L..600_000L) {
            app.prefs.saveSkips(req.itemId, app.prefs.skips(req.itemId).copy(creditsLeft = left))
        }
        "movie" -> if (pos >= dur * 0.85 && left in 60_000L..900_000L) app.prefs.movieCreditsLeft = left
    }
}

/** Whose subtitles these are: one choice per movie, or per series so every episode follows it. */
fun subKeyOf(r: PlayRequest): String = if (r.kind == "episode") r.itemId else r.progressKey ?: r.itemId

/** The choice to remember when a track is picked: a downloaded file is remembered as such. */
private fun subChoiceFor(f: Format, online: SubResult?, progressKey: String?): SubChoice =
    if (online != null && f.label?.endsWith("(online)") == true) {
        SubChoice(online = true, language = online.language, fileId = online.fileId, forKey = progressKey)
    } else {
        SubChoice(language = f.language, label = f.label)
    }
