package app.couch.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/** Icons for the player's buttons, drawn on a 24-unit grid. */
enum class PIcon { Play, Pause, Subtitles, Audio, Picture, Versions, Next, Channels }

private fun DrawScope.drawPIcon(icon: PIcon, c: Color) {
    val u = size.width / 24f
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    val w = 2f * u
    val stroke = Stroke(width = w, cap = StrokeCap.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, p(x1, y1), p(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
    fun shape(vararg pts: Pair<Float, Float>) {
        val path = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * u, y * u) else path.lineTo(x * u, y * u) }
        path.close()
        drawPath(path, c)
    }
    fun box(x: Float, y: Float, bw: Float, bh: Float, r: Float, fill: Boolean = false) =
        if (fill) {
            drawRoundRect(c, topLeft = p(x, y), size = Size(bw * u, bh * u), cornerRadius = CornerRadius(r * u, r * u))
        } else {
            drawRoundRect(c, topLeft = p(x, y), size = Size(bw * u, bh * u), cornerRadius = CornerRadius(r * u, r * u), style = stroke)
        }
    when (icon) {
        PIcon.Play -> shape(7f to 4.5f, 19.5f to 12f, 7f to 19.5f)
        PIcon.Pause -> {
            box(6f, 4.5f, 4f, 15f, 1.2f, fill = true)
            box(14f, 4.5f, 4f, 15f, 1.2f, fill = true)
        }
        PIcon.Subtitles -> {
            box(2.5f, 5f, 19f, 14f, 3f)
            line(6.5f, 12f, 9.5f, 12f)
            line(12.5f, 12f, 17.5f, 12f)
            line(6.5f, 15.5f, 14f, 15.5f)
        }
        PIcon.Audio -> {
            shape(3.5f to 9f, 7.5f to 9f, 12.5f to 4.8f, 12.5f to 19.2f, 7.5f to 15f, 3.5f to 15f)
            drawArc(c, -50f, 100f, false, topLeft = p(11f, 8.5f), size = Size(7f * u, 7f * u), style = stroke)
            drawArc(c, -50f, 100f, false, topLeft = p(9.5f, 5f), size = Size(12.5f * u, 14f * u), style = stroke)
        }
        PIcon.Picture -> {
            box(2.5f, 5f, 19f, 14f, 2.5f)
            line(6f, 8.5f, 6f, 10.5f)
            line(6f, 8.5f, 8f, 8.5f)
            line(18f, 15.5f, 18f, 13.5f)
            line(18f, 15.5f, 16f, 15.5f)
        }
        PIcon.Versions -> {
            box(6f, 3.5f, 14.5f, 11f, 2f)
            box(3.5f, 9.5f, 14.5f, 11f, 2f)
        }
        PIcon.Next -> {
            shape(5f to 5f, 15f to 12f, 5f to 19f)
            box(16.5f, 5f, 3f, 14f, 1f, fill = true)
        }
        PIcon.Channels -> {
            for (y in listOf(6.5f, 12f, 17.5f)) {
                drawCircle(c, radius = 1.4f * u, center = p(4.5f, y))
                line(9f, y, 20.5f, y)
            }
        }
    }
}

/**
 * A round player button: an icon (or a few letters, like "HD" or "1×"), with its name and current
 * setting shown underneath only while it's selected, so the bar stays calm.
 */
@Composable
fun RoundControl(
    label: String,
    modifier: Modifier = Modifier,
    icon: PIcon? = null,
    text: String? = null,
    big: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val size = if (big) 64.dp else 50.dp
    Column(Modifier.width(if (big) 110.dp else 92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(size).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (big) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.12f),
                contentColor = Color.White,
                focusedContainerColor = Color.White,
                focusedContentColor = Color.Black,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = Color.White.copy(alpha = 0.25f), elevation = 12.dp)),
        ) {
            Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                val c = LocalContentColor.current
                if (icon != null) {
                    Canvas(Modifier.size(size * if (big) 0.42f else 0.46f)) { drawPIcon(icon, c) }
                } else if (text != null) {
                    Text(text, fontSize = if (text.length > 2) 14.sp else 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        // A small dot under a setting that's switched on (subtitles, a speed other than normal).
        Box(Modifier.padding(top = 6.dp).height(18.dp), contentAlignment = Alignment.TopCenter) {
            if (focused) {
                // Only the selected button shows its name, so it may be wider than the button itself.
                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.requiredWidth(180.dp))
            } else if (active) {
                Box(Modifier.padding(top = 2.dp).size(5.dp).alpha(0.9f).background(Accent, CircleShape))
            }
        }
    }
}
