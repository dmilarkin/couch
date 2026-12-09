package app.couch.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Small line icons for Settings, drawn on a 24-unit grid (no icon library needed). */
enum class SetIcon { Update, Library, Home, Play, Subtitles, Tv, People, Phone, Power, Star, Info, Person }

/** An icon on a colored rounded square, like iOS and tvOS settings. */
@Composable
fun SettingsIcon(icon: SetIcon, color: Color, size: Dp = 34.dp) {
    Box(
        Modifier.size(size).background(color, RoundedCornerShape(size * 0.26f)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.62f)) { drawSetIcon(icon, Color.White) }
    }
}

fun DrawScope.drawSetIcon(icon: SetIcon, c: Color) {
    val u = size.width / 24f
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    val w = 2f * u
    val stroke = Stroke(width = w, cap = StrokeCap.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, p(x1, y1), p(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
    fun box(x: Float, y: Float, bw: Float, bh: Float, r: Float) =
        drawRoundRect(c, topLeft = p(x, y), size = Size(bw * u, bh * u), cornerRadius = CornerRadius(r * u, r * u), style = stroke)
    fun ring(x: Float, y: Float, r: Float) = drawCircle(c, radius = r * u, center = p(x, y), style = stroke)
    fun dot(x: Float, y: Float, r: Float) = drawCircle(c, radius = r * u, center = p(x, y))
    fun shape(vararg pts: Pair<Float, Float>, fill: Boolean) {
        val path = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * u, y * u) else path.lineTo(x * u, y * u) }
        path.close()
        if (fill) drawPath(path, c) else drawPath(path, c, style = stroke)
    }
    fun curve(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        val path = Path()
        path.moveTo(x0 * u, y0 * u)
        path.cubicTo(x1 * u, y1 * u, x2 * u, y2 * u, x3 * u, y3 * u)
        drawPath(path, c, style = stroke)
    }

    when (icon) {
        SetIcon.Update -> {
            line(12f, 3.5f, 12f, 14.5f)
            line(7.5f, 10f, 12f, 14.5f)
            line(16.5f, 10f, 12f, 14.5f)
            line(4.5f, 19.5f, 19.5f, 19.5f)
        }
        SetIcon.Library -> {
            box(3f, 4.5f, 18f, 15f, 2.5f)
            line(7.5f, 4.5f, 7.5f, 19.5f)
            line(16.5f, 4.5f, 16.5f, 19.5f)
            line(3f, 12f, 7.5f, 12f)
            line(16.5f, 12f, 21f, 12f)
        }
        SetIcon.Home -> {
            shape(4f to 10.5f, 12f to 3.5f, 20f to 10.5f, 20f to 20f, 4f to 20f, fill = false)
            box(10f, 14f, 4f, 6f, 1f)
        }
        SetIcon.Play -> shape(7.5f to 4.5f, 19.5f to 12f, 7.5f to 19.5f, fill = true)
        SetIcon.Subtitles -> {
            box(2.5f, 5f, 19f, 14f, 3f)
            line(6.5f, 12f, 9.5f, 12f)
            line(12.5f, 12f, 17.5f, 12f)
            line(6.5f, 15.5f, 14f, 15.5f)
        }
        SetIcon.Tv -> {
            box(2.5f, 7f, 19f, 13f, 2.5f)
            line(8f, 2.5f, 12f, 7f)
            line(16f, 2.5f, 12f, 7f)
        }
        SetIcon.People -> {
            ring(9f, 8f, 3.2f)
            curve(2.8f, 19.5f, 2.8f, 13.5f, 15.2f, 13.5f, 15.2f, 19.5f)
            ring(17f, 8.8f, 2.4f)
            curve(16.8f, 13.6f, 19.5f, 13.6f, 21.4f, 15.2f, 21.4f, 18.5f)
        }
        SetIcon.Phone -> {
            box(6.5f, 2.5f, 11f, 19f, 2.6f)
            dot(12f, 18f, 1.1f)
        }
        SetIcon.Power -> {
            drawArc(
                c, startAngle = -60f, sweepAngle = 300f, useCenter = false,
                topLeft = p(4.5f, 5f), size = Size(15f * u, 15f * u), style = stroke,
            )
            line(12f, 2.8f, 12f, 11.5f)
        }
        SetIcon.Star -> {
            val pts = (0 until 10).map { i ->
                val r = if (i % 2 == 0) 9.5f else 4.2f
                val a = Math.toRadians(-90.0 + i * 36.0)
                (12f + r * cos(a).toFloat()) to (12.6f + r * sin(a).toFloat())
            }
            shape(*pts.toTypedArray(), fill = true)
        }
        SetIcon.Info -> {
            ring(12f, 12f, 9f)
            line(12f, 11f, 12f, 16.5f)
            dot(12f, 7.6f, 1.3f)
        }
        SetIcon.Person -> {
            ring(12f, 8.2f, 4f)
            curve(4.5f, 20.5f, 4.5f, 14.5f, 19.5f, 14.5f, 19.5f, 20.5f)
        }
    }
}
