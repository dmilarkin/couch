package app.couch.tv.ui

import app.couch.tv.data.TextTools
import androidx.tv.material3.Glow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couch.tv.data.Card
import app.couch.tv.data.CatalogSync
import app.couch.tv.data.Row as ContentRowData
import app.couch.tv.remote.NetUtil
import coil.compose.AsyncImage
import app.couch.tv.CrashLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.rememberCoroutineScope
import app.couch.tv.CouchApp
import app.couch.tv.data.Item
import app.couch.tv.data.ArtService
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.TextUnit

// ---------------------------------------------------------------- posters

@Composable
fun PosterCard(
    title: String,
    image: String?,
    modifier: Modifier = Modifier,
    width: Dp = 116.dp,
    wide: Boolean = false,
    badge: String? = null,
    progress: Float? = null,
    subcaption: String? = null,
    /** Shown after the title, e.g. "Dune 2021". 0 hides it. */
    year: Int = 0,
    /** The title behind the card: sharper TMDB artwork and the watched tick come from it. */
    item: Item? = null,
    showCaption: Boolean = true,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val shown = artImage(item, image, wide)
    val watchedSet by CouchApp.instance.repo.watched.collectAsState()
    val watched = item != null && item.kind != "live" && item.groupKey in watchedSet
    // Hold OK on any movie or series: Plan to Watch, My List and Mark watched, without opening it.
    val nav = LocalNav.current
    val hold = onLongClick ?: if (nav != null && item != null && (item.kind == "movie" || item.kind == "series")) {
        { nav.titleMenu = item }
    } else {
        null
    }
    Column(Modifier.width(width)) {
        Surface(
            onClick = onClick,
            onLongClick = hold,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(if (wide) 16f / 9f else 2f / 3f)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(border = BorderStroke(2.dp, Color.White.copy(alpha = 0.95f)), shape = shape),
            ),
            // A soft light around the selected poster, like Apple TV.
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = Color.White.copy(alpha = 0.28f), elevation = 14.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = CardBg,
                contentColor = Color.White,
                focusedContainerColor = CardBg,
                focusedContentColor = Color.White,
            ),
        ) {
            Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
                Text(title, fontSize = 13.sp, color = Muted, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            if (shown != null) {
                AsyncImage(
                    model = shown,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(shape),
                )
            }
            if (watched) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(20.dp)
                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center,
                ) { Text("✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
            if (badge != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(badge, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            if (progress != null && progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0.03f, 1f)).fillMaxHeight().background(Accent))
                }
            }
        }
        if (showCaption) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (focused) Color.White else Muted,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (year > 0) Text("  $year", fontSize = 12.sp, maxLines = 1, color = Faint)
            }
            if (subcaption != null) {
                Text(subcaption, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Faint)
            }
        }
    }
}

@Composable
fun ContentRow(
    row: ContentRowData,
    state: LazyListState,
    restoreId: String?,
    restoreRequester: FocusRequester,
    onFocus: (Card) -> Unit,
    onClick: (Card) -> Unit,
    onLongClick: ((Card) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Text(
            row.title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = ScreenPad, bottom = 10.dp),
        )
        // The row glides under a selected poster that stays near the left edge, like Apple TV.
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberGlideSpec()) {
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = ScreenPad),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(row.cards, key = { it.id }) { c ->
                PosterCard(
                    title = c.title,
                    image = c.image,
                    modifier = if (c.id == restoreId) Modifier.focusRequester(restoreRequester) else Modifier,
                    width = if (row.wide) 216.dp else 116.dp,
                    wide = row.wide,
                    badge = c.badge,
                    progress = c.progress,
                    subcaption = if (row.wide) c.subtitle else null,
                    year = if (row.wide) 0 else c.item?.year ?: 0,
                    item = c.item,
                    onFocus = { onFocus(c) },
                    onLongClick = onLongClick?.let { f -> { f(c) } },
                    onClick = { onClick(c) },
                )
            }
        }
        }
    }
}

/**
 * Scrolling for poster rows: moving along a row keeps the selected poster where the first one
 * sits and slides the row under it, instead of letting focus walk to the edge and jump.
 */
@Composable
fun rememberGlideSpec(): BringIntoViewSpec {
    val lead = with(LocalDensity.current) { ScreenPad.toPx() }
    return remember(lead) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                // A poster wider than the space after the margin just lines up with the start.
                val target = if (size > containerSize - lead) 0f else lead
                return offset - target
            }
        }
    }
}

/** Soft pulsing shapes where rows of posters are about to appear. */
@Composable
fun SkeletonRows(rows: Int = 3, top: Dp = 0.dp) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.05f,
        targetValue = 0.11f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    val c = Color.White.copy(alpha = pulse)
    Column(Modifier.fillMaxSize().padding(top = top), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        repeat(rows) { r ->
            Column {
                Box(Modifier.padding(start = ScreenPad, bottom = 12.dp).size(width = if (r == 0) 190.dp else 150.dp, height = 16.dp).background(c, RoundedCornerShape(6.dp)))
                Row(Modifier.padding(start = ScreenPad), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(if (r == 0) 4 else 7) {
                        Box(
                            Modifier
                                .size(width = if (r == 0) 216.dp else 116.dp, height = if (r == 0) 122.dp else 174.dp)
                                .background(c, RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
        }
    }
}

/** A grid of pulsing poster shapes, for Movies and Series while they load. */
@Composable
fun SkeletonGrid(top: Dp = 0.dp) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.05f,
        targetValue = 0.11f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    val c = Color.White.copy(alpha = pulse)
    Column(Modifier.fillMaxSize().padding(top = top), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(7) { Box(Modifier.size(width = 118.dp, height = 177.dp).background(c, RoundedCornerShape(12.dp))) }
            }
        }
    }
}

// ---------------------------------------------------------------- buttons

@Composable
fun ActionButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    small: Boolean = false,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(if (small) 34.dp else 42.dp)
            .onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                primary -> Color.White.copy(alpha = 0.92f)
                selected -> Color.White.copy(alpha = 0.30f)
                else -> Color.White.copy(alpha = 0.12f)
            },
            contentColor = if (primary) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = Color.White.copy(alpha = 0.22f), elevation = 10.dp)),
    ) {
        Box(
            Modifier.fillMaxHeight().padding(horizontal = if (small) 16.dp else 22.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, fontSize = if (small) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
fun TabPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
            contentColor = if (selected) Color.White else Muted,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}

@Composable
fun TopBar(nav: Nav, sync: CatalogSync.State, phoneQr: String? = null, updateReady: Boolean = false) {
    val showQr = phoneQr != null && !(nav.tab == Tab.Settings && nav.bigQrShown)
    Box(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().height(TopBarHeight).padding(start = ScreenPad, end = if (showQr) ScreenPad + QrReserve else ScreenPad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Couch", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Accent, modifier = Modifier.padding(end = 22.dp))
        // Moving up into the tabs lands on the tab you're on.
        val current = remember { FocusRequester() }
        Row(
            Modifier.focusProperties { enter = { current } }.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Tab.entries.forEach { t ->
                // A dot on Settings when a new version of Couch is ready to install.
                TabPill(
                    if (t == Tab.Settings && updateReady) "${t.label} •" else t.label,
                    selected = nav.tab == t,
                    modifier = if (nav.tab == t) Modifier.focusRequester(current) else Modifier,
                ) { nav.tab = t }
            }
        }
        Spacer(Modifier.weight(1f))
        // Without the corner QR code there's room for the library progress in the bar itself.
        if (sync.running && !showQr) SyncBadge(sync)
    }
    // Always-on QR code so a phone can jump to the remote. Settings already shows a big one.
    // The library progress sits under it, where the tabs can't squeeze it.
    if (showQr) {
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = ScreenPad),
            horizontalAlignment = Alignment.End,
        ) {
            QrImage(phoneQr, CornerQrSize, pad = 4.dp, corner = 8.dp)
            if (sync.running) {
                Spacer(Modifier.height(5.dp))
                Text("Library ${sync.percent}%", fontSize = 11.sp, color = Muted, maxLines = 1, softWrap = false)
                ProgressLine(sync.fraction, Modifier.padding(top = 3.dp).width(CornerQrSize))
            }
        }
    }
    }
}

/** "Updating library 37%" with a thin bar under it. */
@Composable
fun SyncBadge(sync: CatalogSync.State) {
    Column(horizontalAlignment = Alignment.End) {
        Text("Updating library ${sync.percent}%", fontSize = 12.sp, color = Muted)
        ProgressLine(sync.fraction, Modifier.padding(top = 4.dp).width(130.dp))
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(modifier.height(height).background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(height))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).fillMaxHeight().background(Accent, RoundedCornerShape(height)))
    }
}

// ---------------------------------------------------------------- backdrop

@Composable
fun Backdrop(url: String?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Bg)) {
        Crossfade(targetState = url, animationSpec = tween(600), label = "backdrop") { u ->
            if (u != null) {
                AsyncImage(
                    model = u,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Bg,
                    0.35f to Bg.copy(alpha = 0.9f),
                    0.7f to Bg.copy(alpha = 0.3f),
                    1f to Color.Transparent,
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Bg.copy(alpha = 0.6f),
                    0.22f to Color.Transparent,
                    0.5f to Bg.copy(alpha = 0.45f),
                    0.75f to Bg.copy(alpha = 0.92f),
                    1f to Bg,
                ),
            ),
        )
    }
}

// ---------------------------------------------------------------- panels

data class Opt<T>(val value: T, val label: String, val detail: String? = null)

/** A list of choices that slides in from the right, like Apple TV's menus. */
@Composable
fun <T> SidePanel(
    title: String,
    options: List<Opt<T>>,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0.5f) }
        // A panel opened by holding OK would otherwise "click" its first option: the remote keeps
        // repeating the held OK and then releases it inside the panel. Ignore OK until a fresh press.
        var freshPress by remember { mutableStateOf(false) }
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                if (!e.isSelectKey()) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) freshPress = true
                        !freshPress
                    }
                    KeyEventType.KeyUp -> {
                        val stray = !freshPress
                        freshPress = false
                        stray
                    }
                    else -> false
                }
            },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                Modifier
                    .padding(18.dp)
                    .fillMaxHeight()
                    .width(440.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF22222B), PanelBg)))
                    .padding(horizontal = 22.dp, vertical = 28.dp),
            ) {
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
                if (message != null) {
                    Text(message, color = Muted, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp, start = 6.dp, end = 6.dp))
                }
                Spacer(Modifier.height(18.dp))
                val startIndex = options.indexOfFirst { isSelected(it.value) }.coerceAtLeast(0)
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
                val fr = remember { FocusRequester() }
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    itemsIndexed(options) { i, o ->
                        OptionRow(
                            label = o.label,
                            detail = o.detail,
                            checked = isSelected(o.value),
                            modifier = if (i == startIndex) Modifier.focusRequester(fr) else Modifier,
                        ) { onSelect(o.value) }
                    }
                }
                LaunchedEffect(options.size) {
                    if (options.isNotEmpty()) {
                        delay(80)
                        try {
                            fr.requestFocus()
                        } catch (e: Exception) {
                            // not laid out yet
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OptionRow(label: String, detail: String?, checked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = if (checked) 0.10f else 0.04f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail != null) {
                    Text(detail, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.6f))
                }
            }
            if (checked) {
                Box(
                    Modifier.padding(start = 10.dp).size(24.dp).background(Accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        }
    }
}

/** A row with an on/off state, used by the library filter and settings. */
@Composable
fun ToggleRow(label: String, detail: String?, on: Boolean, modifier: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.05f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) {
                    Text(detail, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.6f))
                }
            }
            Switch(on)
        }
    }
}

@Composable
private fun Switch(on: Boolean) {
    Box(
        Modifier
            .padding(start = 12.dp)
            .size(width = 46.dp, height = 28.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) Color(0xFF30D158) else Color(0xFF636366).copy(alpha = 0.6f)),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.padding(3.dp).size(22.dp).clip(RoundedCornerShape(50)).background(Color.White))
    }
}

// ---------------------------------------------------------------- inputs & misc

@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    placeholder: String = "",
    imeAction: ImeAction = ImeAction.Next,
    onIme: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(modifier) {
        if (label.isNotEmpty()) Text(label, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
        Box {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                cursorBrush = SolidColor(Color.White),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri,
                    imeAction = imeAction,
                ),
                keyboardActions = KeyboardActions(onAny = { onIme() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .background(if (focused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f), shape)
                    .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, color = Faint, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
            }
        }
    }
}

@Composable
fun QrImage(text: String?, size: Dp, pad: Dp = 12.dp, corner: Dp = 16.dp) {
    val bmp = remember(text) { text?.let { NetUtil.qr(it) } }
    Box(
        Modifier.size(size).background(Color.White, RoundedCornerShape(corner)).padding(pad),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "QR code",
                modifier = Modifier.fillMaxSize(),
                filterQuality = FilterQuality.None,
            )
        } else {
            Text("Connect the TV to your network", color = Color.Black, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Spinner(size: Dp = 44.dp, color: Color = Color.White) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "angle",
    )
    Canvas(Modifier.size(size)) {
        rotate(angle) {
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun MessageBox(title: String, body: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Centered {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(520.dp)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (body != null) Text(body, fontSize = 15.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            if (action != null) {
                val fr = remember { FocusRequester() }
                ActionButton(action, Modifier.padding(top = 20.dp).focusRequester(fr), primary = true, onClick = onAction)
                LaunchedEffect(Unit) {
                    delay(60)
                    try {
                        fr.requestFocus()
                    } catch (e: Exception) {
                    }
                }
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0L)) / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun formatRuntime(min: Int): String? = when {
    min <= 0 -> null
    min < 60 -> "${min}m"
    else -> "${min / 60}h ${min % 60}m"
}

fun ratingText(r: Double): String? = TextTools.believableRating(r).takeIf { it > 0 }?.let { "★ %.1f".format(it) }

/**
 * Like launch, but if something fails (provider timeout, network drop) the error is noted in the
 * problem report instead of closing the app.
 */
fun CoroutineScope.launchSafe(block: suspend CoroutineScope.() -> Unit): Job = launch {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        CrashLog.note(e)
    }
}

suspend fun FocusRequester.tryFocus(delayMs: Long = 60) {
    delay(delayMs)
    try {
        requestFocus()
    } catch (e: Exception) {
        // target not composed yet
    }
}

/**
 * Layout for the movie and series pages. The top part (title, ratings, plot, buttons) never
 * scrolls away. When focus moves into the lower part (More like this, episodes), the page slides
 * up just enough to show it, and slides back down as soon as focus returns to the top.
 */
@Composable
fun DetailsLayout(
    topPadding: Dp,
    top: @Composable ColumnScope.() -> Unit,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    var lowerFocused by remember { mutableStateOf(false) }
    // Where the lower part ends when the page isn't shifted.
    var bottomEnd by remember { mutableStateOf(0.dp) }
    val target = if (lowerFocused) (screenH - 24.dp - bottomEnd).coerceAtMost(0.dp) else 0.dp
    val shift by animateDpAsState(target, animationSpec = tween(260), label = "details-shift")
    Column(
        Modifier
            .fillMaxWidth()
            .wrapContentHeight(align = Alignment.Top, unbounded = true)
            .offset { IntOffset(0, shift.roundToPx()) }
            .padding(top = topPadding),
    ) {
        top()
        if (bottom != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged { lowerFocused = it.hasFocus }
                    .onGloballyPositioned { c ->
                        val end = with(density) { (c.positionInRoot().y + c.size.height).toDp() }
                        val v = end - shift
                        // Ignore sub-pixel wobble while the page is sliding.
                        if (kotlin.math.abs((v - bottomEnd).value) > 2f) bottomEnd = v
                    },
            ) { bottom() }
        }
    }
}


/** OK on the remote, however the TV reports it. */
fun KeyEvent.isSelectKey(): Boolean = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/**
 * A plot or description. Shows a few lines; when the text is longer, it becomes focusable
 * ("More" appears) and OK opens the whole thing.
 */
@Composable
fun PlotText(text: String, title: String, maxLines: Int, modifier: Modifier = Modifier, fontSize: Int = 15) {
    var overflow by remember(text) { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val body = @Composable { focused: Boolean ->
        Column {
            Text(
                text,
                fontSize = fontSize.sp,
                lineHeight = (fontSize + 7).sp,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                color = Color.White.copy(alpha = if (focused) 1f else 0.9f),
                onTextLayout = { r -> if (r.hasVisualOverflow) overflow = true },
            )
            if (overflow) {
                Text(
                    if (focused) "Press OK to read more" else "More ›",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (focused) Accent else Faint,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
    if (!overflow) {
        Box(modifier) { body(false) }
    } else {
        var focused by remember { mutableStateOf(false) }
        Surface(
            onClick = { open = true },
            // Pulled left by its padding so the text lines up with the title above.
            modifier = modifier.offset(x = (-8).dp).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = Color.White,
                focusedContainerColor = Color.White.copy(alpha = 0.08f),
                focusedContentColor = Color.White,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        ) {
            Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) { body(focused) }
        }
    }
    if (open) FullTextDialog(title, text) { open = false }
}

/** The whole description, scrollable with up and down. Back closes it. */
@Composable
fun FullTextDialog(title: String, text: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0.75f) }
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val fr = remember { FocusRequester() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .width(760.dp)
                    .heightIn(max = 460.dp)
                    .background(PanelBg, RoundedCornerShape(18.dp))
                    .padding(horizontal = 34.dp, vertical = 28.dp)
                    .focusRequester(fr)
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> { scope.launch { scroll.animateScrollTo(scroll.value + 160) }; true }
                            Key.DirectionUp -> { scope.launch { scroll.animateScrollTo(scroll.value - 160) }; true }
                            else -> if (e.isSelectKey()) { onDismiss(); true } else false
                        }
                    }
                    .focusable(),
            ) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Column(Modifier.padding(top = 14.dp).weight(1f, fill = false).verticalScroll(scroll)) {
                    Text(text, fontSize = 18.sp, lineHeight = 28.sp, color = Color.White.copy(alpha = 0.92f))
                }
                Text(
                    if (scroll.maxValue > 0) "Up and down to scroll · Back to close" else "Back or OK to close",
                    fontSize = 12.sp,
                    color = Faint,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
        }
        LaunchedEffect(Unit) { fr.tryFocus(60) }
    }
}


/**
 * The picture a card shows: TMDB's when it's known or can be looked up, otherwise the provider's.
 * TMDB-hosted provider posters are already sharp (see ArtService.sharpen) and skip the lookup; the
 * lookup waits a moment so scrolling quickly past a row costs nothing.
 */
@Composable
private fun artImage(item: Item?, fallback: String?, wide: Boolean): String? {
    if (item == null || (item.kind != "movie" && item.kind != "series")) return fallback
    val art = CouchApp.instance.art
    // Wide cards are a few hundred pixels across: TMDB's 780-wide backdrop is plenty, and much
    // lighter to download and decode than the full-screen 1280 one.
    fun small(a: ArtService.Art) = if (wide) a.backdrop?.replace("/w1280/", "/w780/") else a.poster
    var url by remember(item.groupKey, wide) { mutableStateOf(art.peek(item)?.let(::small)) }
    val needed = url == null && (wide || !ArtService.isTmdb(fallback))
    if (needed) {
        LaunchedEffect(item.groupKey, wide) {
            delay(350)
            val a = art.get(item) ?: return@LaunchedEffect
            url = small(a)
        }
    }
    return url ?: fallback
}

/** The title's logo from TMDB when there is one, otherwise the title in large letters. */
@Composable
fun TitleArt(
    title: String,
    logo: String?,
    fontSize: TextUnit = 38.sp,
    maxWidth: Dp = 520.dp,
    logoHeight: Dp = 92.dp,
    maxLines: Int = 2,
) {
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo != null && !failed) {
        AsyncImage(
            model = logo,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onError = { failed = true },
            modifier = Modifier.widthIn(max = maxWidth).height(logoHeight),
        )
    } else {
        Text(
            title,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            lineHeight = (fontSize.value + 6).sp,
            modifier = Modifier.widthIn(max = maxWidth),
        )
    }
}


/** "Cast & crew": a row of names; each opens Search with that person's films in your library. */
@Composable
fun PeopleChips(names: List<String>, onPick: (String) -> Unit) {
    if (names.isEmpty()) return
    Column {
        Text("Cast & crew", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = ScreenPad, bottom = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = ScreenPad), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(names) { n -> ActionButton(n, small = true) { onPick(n) } }
        }
    }
}

/** Names from the provider's or TMDB's "A, B, C" lists, without duplicates. */
fun splitNames(vararg lists: String?): List<String> =
    lists.filterNotNull().flatMap { it.split(",") }.map { it.trim() }.filter { it.length > 1 }.distinct().take(10)
