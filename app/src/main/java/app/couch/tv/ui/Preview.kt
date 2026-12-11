package app.couch.tv.ui

import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateFloatAsState
import app.couch.tv.R
import android.view.LayoutInflater
import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.couch.tv.CouchApp
import app.couch.tv.CrashLog
import kotlinx.coroutines.delay

/**
 * Passes a running preview's player to the full player when you press Play, so it carries on with
 * the same stream: no second connection to the provider, and the picture is already decoding.
 */
object PreviewHandoff {
    private var player: ExoPlayer? = null
    private var url: String? = null
    private var at = 0L

    fun put(p: ExoPlayer, streamUrl: String) {
        drop()
        player = p
        url = streamUrl
        at = System.currentTimeMillis()
    }

    /** The waiting player if it's playing this stream; anything else is released. */
    fun take(streamUrl: String): ExoPlayer? {
        val p = player
        val ok = p != null && url == streamUrl && System.currentTimeMillis() - at < 15_000
        if (ok) {
            player = null
            url = null
            return p
        }
        drop()
        return null
    }

    private fun drop() {
        player?.release()
        player = null
        url = null
    }
}

/** A preview on a movie or series page: what's playing, whether it's on screen, and the grow-to-full-screen step. */
class PreviewState {
    var player by mutableStateOf<ExoPlayer?>(null)
    var url: String? = null
    var showing by mutableStateOf(false)
    var expanding by mutableStateOf(false)
    var handedOff = false
    var listener: Player.Listener? = null

    /** True when Play can continue this preview's stream. */
    fun canHandOff(streamUrl: String): Boolean = player != null && showing && url == streamUrl

    fun handOff() {
        val p = player ?: return
        val u = url ?: return
        handedOff = true
        // The full player handles errors its own way from here on.
        listener?.let { p.removeListener(it) }
        p.volume = 1f
        PreviewHandoff.put(p, u)
    }
}

/** How long after opening a page the preview appears. */
private const val PREVIEW_AT_MS = 4_000L

/** When it starts connecting, quietly, so the picture is ready to show at PREVIEW_AT_MS. */
private const val PREVIEW_LOAD_MS = 1_200L

/**
 * Starts a quiet preview about four seconds after you open a page. source returns the stream and
 * where to start, or null for no preview. A new key (another version, another title) starts over.
 */
@Composable
fun rememberPreview(app: CouchApp, key: Any?, source: suspend () -> Pair<String, Long>?): PreviewState {
    val state = remember(key) { PreviewState() }
    val ctx = LocalContext.current
    val enabled = app.prefs.config.value.previews

    LaunchedEffect(key, enabled) {
        if (!enabled || key == null) return@LaunchedEffect
        val opened = System.currentTimeMillis()
        // Connect early and out of sight, so the picture can show right on time.
        delay(PREVIEW_LOAD_MS)
        val (url, startMs) = try {
            source()
        } catch (e: Exception) {
            null
        } ?: return@LaunchedEffect
        var ready = false
        val (p, l) = startPreview(ctx, app, url, startMs) { ok ->
            ready = ok
            if (!ok) state.showing = false
        }
        state.listener = l
        state.url = url
        state.player = p
        CrashLog.note("Preview started")
        while (!ready) delay(100)
        val wait = PREVIEW_AT_MS - (System.currentTimeMillis() - opened)
        if (wait > 0) delay(wait)
        state.showing = true
        // Fade the sound in once the picture shows, up to a quiet level.
        for (i in 1..10) {
            if (state.handedOff) break
            p.volume = 0.03f * i
            delay(120)
        }
    }

    // Pause with the app in the background; never leave a preview running behind another screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(state, lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> state.player?.pause()
                Lifecycle.Event.ON_START -> if (state.showing && !state.handedOff) state.player?.play()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            if (!state.handedOff) state.player?.release()
            state.player = null
            state.showing = false
        }
    }
    return state
}

@OptIn(UnstableApi::class)
private fun startPreview(ctx: Context, app: CouchApp, url: String, startMs: Long, onShowing: (Boolean) -> Unit): Pair<ExoPlayer, Player.Listener> {
    val p = buildPlayer(ctx, app, live = false)
    p.volume = 0f
    val l = object : Player.Listener {
        override fun onRenderedFirstFrame() = onShowing(true)

        override fun onPlayerError(error: PlaybackException) {
            // A preview is a nicety: hide it quietly.
            CrashLog.note("Preview failed: ${error.errorCodeName}")
            onShowing(false)
            p.stop()
        }
    }
    p.addListener(l)
    val b = MediaItem.Builder().setUri(url)
    if (url.substringBefore('?').endsWith(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8)
    p.setMediaItem(b.build(), startMs)
    p.prepare()
    p.playWhenReady = true
    return p to l
}

/**
 * The preview window in the top right corner. It appears once the first picture is ready and,
 * when Play is pressed, grows to fill the screen before the full player takes over.
 */
@OptIn(UnstableApi::class)
@Composable
fun BoxScope.PreviewWindow(state: PreviewState) {
    val p = state.player ?: return
    val conf = LocalConfiguration.current
    val w by animateDpAsState(if (state.expanding) conf.screenWidthDp.dp else 352.dp, tween(260), label = "pw")
    val h by animateDpAsState(if (state.expanding) conf.screenHeightDp.dp else 198.dp, tween(260), label = "ph")
    val top by animateDpAsState(if (state.expanding) 0.dp else 56.dp, tween(260), label = "pt")
    val end by animateDpAsState(if (state.expanding) 0.dp else ScreenPad, tween(260), label = "pe")
    // The window is laid out at full size from the start (a video surface that starts tiny and
    // then grows can stay black on some TVs), and fades in once the picture is ready.
    val visible = state.showing || state.expanding
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(if (visible) 350 else 0), label = "pa")
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = top, end = end)
            .size(w, h)
            .alpha(alpha)
            .clip(RoundedCornerShape(if (state.expanding) 0.dp else 10.dp))
            .background(Color.Black)
            .then(if (state.expanding) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))),
    ) {
        AndroidView(
            factory = { c ->
                (LayoutInflater.from(c).inflate(R.layout.preview_player, null) as PlayerView).apply {
                    player = p
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { v -> if (v.player === p && !state.handedOff) v.player = null },
        )
    }
}
