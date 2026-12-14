package com.wick.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.wick.data.fmtPrice
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// ---- icons: one stroke set on a 24 unit grid
private val ICONS = mapOf(
    "back" to "M15 5l-7 7 7 7", "x" to "M6 6l12 12M18 6L6 18", "chev" to "M9 5l7 7-7 7", "chevdown" to "M5.5 9l6.5 6.5L18.5 9",
    "home" to "M4 11l8-7 8 7v8.5a1.5 1.5 0 0 1-1.5 1.5H14.5v-6h-5v6H5.5A1.5 1.5 0 0 1 4 19.5z",
    "search" to "M17.5 11a6.5 6.5 0 1 1-13 0a6.5 6.5 0 0 1 13 0zM16 16l4.5 4.5",
    "share" to "M12 15V4M7.5 8.5L12 4l4.5 4.5M5 13v5.5A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5V13",
    "finger" to "M12 10.5v3.2a8 8 0 0 1-1.4 4.5M8.3 17.6c.5-1.4.7-2.6.7-4.1v-3a3 3 0 0 1 6 0v3.4c0 1.7-.3 3.4-.9 5M5.6 14.6V10.4a6.4 6.4 0 0 1 12.8 0v2.8M4.6 7.4A8.6 8.6 0 0 1 12 3.2a8.6 8.6 0 0 1 7.4 4.2",
    "shield" to "M12 3l7 3v5.5c0 4.4-3 8-7 9.5-4-1.5-7-5.1-7-9.5V6z", "check" to "M5 12.5l4.5 4.5L19 7.5",
    "down" to "M12 4v15M5.5 12.5L12 19l6.5-6.5", "up" to "M12 20V5M5.5 11.5L12 5l6.5 6.5", "plus" to "M12 5v14M5 12h14",
    "copy" to "M10.5 8h7a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1-2.5 2.5h-7A2.5 2.5 0 0 1 8 17.5v-7A2.5 2.5 0 0 1 10.5 8zM16 8V5.5A1.5 1.5 0 0 0 14.5 4h-9A1.5 1.5 0 0 0 4 5.5v9A1.5 1.5 0 0 0 5.5 16H8",
    "list" to "M4 7h16M4 12h16M4 17h10",
    "wallet" to "M6 6h12a2.5 2.5 0 0 1 2.5 2.5v8a2.5 2.5 0 0 1-2.5 2.5H6a2.5 2.5 0 0 1-2.5-2.5v-8A2.5 2.5 0 0 1 6 6zM15.5 12.5h5M3.5 9.5h17",
    "candle" to "M8 2.5v3M8 15.5v6M16 4.5v4.5M16 16.5v5M6.5 5.5h3a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1zM14.5 9h3a1 1 0 0 1 1 1v5.5a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1V10a1 1 0 0 1 1-1z",
    "trend" to "M4 16.5l5-6 4 3.5 7-8M15.5 6H20v4.5",
    "ext" to "M9 5H5v14h14v-4M13 5h6v6M19 5l-8.5 8.5", "warn" to "M12 6.5v7M12 17.3v.2", "grip" to "M7 7l5 5-5 5M13 7l5 5-5 5",
    "scan" to "M4 8.5V6.5A2.5 2.5 0 0 1 6.5 4h2M15.5 4h2A2.5 2.5 0 0 1 20 6.5v2M20 15.5v2a2.5 2.5 0 0 1-2.5 2.5h-2M8.5 20h-2A2.5 2.5 0 0 1 4 17.5v-2M7.5 12h9",
    "bell" to "M6.5 16.5v-5.3a5.5 5.5 0 0 1 11 0v5.3l1.5 2h-14zM10 20.6a2.2 2.2 0 0 0 4 0",
    "bolt" to "M13 3.5L6 13.5h5L10.5 20.5l7.5-10.5h-5.2z",
    "paste" to "M9 5.5H7.5A1.5 1.5 0 0 0 6 7v11.5A1.5 1.5 0 0 0 7.5 20h9a1.5 1.5 0 0 0 1.5-1.5V7a1.5 1.5 0 0 0-1.5-1.5H15M10 4h4a1 1 0 0 1 1 1v1.5a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z",
    "bulb" to "M9.5 18h5M10.5 21h3M12 3a6 6 0 0 0-3.6 10.8c.6.5 1 1.2 1 2V16h5.2v-.2c0-.8.4-1.5 1-2A6 6 0 0 0 12 3z",
    "del" to "M9 5.5h10.5A1.5 1.5 0 0 1 21 7v10a1.5 1.5 0 0 1-1.5 1.5H9L3 12zM12 9.5l5 5M17 9.5l-5 5",
    "grid" to "M5.5 4.5h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1zM14.5 4.5h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1zM5.5 13.5h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1zM16.5 13.5v6M13.5 16.5h6",
    "out" to "M14 4h4.5A1.5 1.5 0 0 1 20 5.5v13a1.5 1.5 0 0 1-1.5 1.5H14M10 8l-4 4 4 4M6 12h9",
)

@Composable
fun Ic(name: String, size: Dp = 22.dp, color: Color = Wk.Text, stroke: Float = 1.9f, modifier: Modifier = Modifier, fill: Boolean = false) {
    // A name with no drawing leaves an empty box: a missing icon must never take the screen down.
    val path = remember(name) { ICONS[name]?.let { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.size(size)) {
        if (path == null) return@Canvas
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            if (fill) drawPath(path, color, style = Fill)
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The mark: one candle with a long lower wick, body in the Solana gradient. */
@Composable
fun Mark(height: Dp = 28.dp, wick: Color = Wk.Text, body: Brush = Wk.Sol, modifier: Modifier = Modifier) {
    Canvas(modifier.size(height * 0.6f, height)) {
        val u = size.height / 40f
        drawLine(wick, Offset(12 * u, 2 * u), Offset(12 * u, 38 * u), strokeWidth = 2.8f * u, cap = StrokeCap.Round)
        drawRoundRect(body, topLeft = Offset(4 * u, 6 * u), size = Size(16 * u, 15 * u), cornerRadius = CornerRadius(4.5f * u))
    }
}

/** The network a token lives on: Solana's three bars on a dark tile. */
@Composable
fun SolBadge(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color.Black)) {
        val u = this.size.width / 24f
        val brush = Brush.linearGradient(listOf(Color(0xFF9945FF), Color(0xFF14F195)), start = Offset(4 * u, 19 * u), end = Offset(20 * u, 5 * u))
        fun bar(y: Float, flip: Boolean) {
            val a = if (flip) 5f else 7.6f; val b = if (flip) 16.4f else 19f; val c = if (flip) 19f else 16.4f; val e = if (flip) 7.6f else 5f
            drawPath(Path().apply { moveTo(a * u, y * u); lineTo(b * u, y * u); lineTo(c * u, (y + 3f) * u); lineTo(e * u, (y + 3f) * u); close() }, brush)
        }
        bar(6.4f, false); bar(10.5f, true); bar(14.6f, false)
    }
}

/** A token logo with its network badge bottom right, or its first letter when Coingecko has no picture. */
@Composable
fun Logo(url: String?, symbol: String, size: Dp, modifier: Modifier = Modifier, badge: Boolean = true, ground: Color = Wk.Bg) {
    Box(modifier.size(size)) {
        Box(Modifier.size(size).clip(CircleShape).background(Wk.Raised), contentAlignment = Alignment.Center) {
            T(symbol.trim().take(1).uppercase(), (size.value * 0.42f).toInt(), weight = 700, color = Wk.Dim)
            if (!url.isNullOrBlank()) AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
        }
        if (badge) Box(Modifier.align(Alignment.BottomEnd).offset(size * 0.1f, size * 0.1f).clip(RoundedCornerShape(size * 0.16f)).background(ground).padding(2.dp)) { SolBadge(size * 0.4f) }
    }
}

/** A small price line. Green when it ends above where it began. */
@Composable
fun Spark(points: List<Double>, modifier: Modifier = Modifier, color: Color? = null) {
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val lo = points.min(); val hi = points.max(); val span = if (hi - lo == 0.0) 1.0 else hi - lo
        val pad = 2.dp.toPx()
        val path = Path()
        points.forEachIndexed { i, p ->
            val x = i * size.width / (points.size - 1)
            val y = pad + ((hi - p) / span * (size.height - 2 * pad)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color ?: if (points.last() >= points.first()) Wk.Up else Wk.Dn, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// ---- the long tail: bars falling off from the majors to the deep end, the chosen band lit
val DIAL_EDGES = floatArrayOf(0f, 0.16f, 0.38f, 0.7f)
fun dialBand(u: Float): Int { var b = 0; DIAL_EDGES.forEachIndexed { j, e -> if (u >= e) b = j }; return b }

fun DrawScope.drawDial(selected: Int, bars: Int, lit: Color = Wk.Accent, rest: Color = Color(0xFF34344A)) {
    val pitch = size.width / bars
    val bw = pitch * 0.62f
    for (i in 0 until bars) {
        val h = size.height * (0.1f + 0.9f * (1f / (1f + 12f * (i / (bars - 1f)))).pow(0.75f))
        val on = dialBand((i + 0.5f) / bars) == selected
        drawRoundRect(if (on) lit else rest, Offset(i * pitch + (pitch - bw) / 2, size.height - h), Size(bw, h), CornerRadius(bw / 2))
    }
}

/** A faint dot every 12dp: the ground every chart sits on. */
fun DrawScope.drawDots(color: Color = Wk.Hair) {
    val step = 12.dp.toPx()
    val pts = ArrayList<Offset>()
    var x = 1f
    while (x < size.width) { var y = 1f; while (y < size.height) { pts.add(Offset(x, y)); y += step }; x += step }
    drawPoints(pts, PointMode.Points, color, strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
}

/**
 * The price chart. Rows are [t, o, h, l, c, v]. A filled line by default, candles on request; green when the range ends up,
 * coral when it ends down, with the last price tagged on the right. Touch and hold to read any point.
 */
@Composable
fun PriceChart(rows: List<List<Double>>, modifier: Modifier = Modifier, candles: Boolean = false, scrub: Int? = null, onScrub: ((Int?) -> Unit)? = null) {
    BoxWithConstraints(modifier) {
        val d = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val n = rows.size
        // The last fifth of the width stays empty so the price tag has room.
        val plotW = w * 0.8f
        val top = with(d) { 26.dp.toPx() }
        val bot = with(d) { 10.dp.toPx() }
        var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
        for (c in rows) { lo = min(lo, if (candles) c[3] else c[4]); hi = max(hi, if (candles) c[2] else c[4]) }
        val pad = max((hi - lo) * 0.08, hi * 0.0005)
        val yLo = lo - pad; val yHi = hi + pad
        fun y(v: Double): Float = top + ((yHi - v) / (yHi - yLo) * (h - top - bot)).toFloat()
        val pitch = if (n > 0) plotW / n else 0f
        fun x(i: Int): Float = if (candles) i * pitch + pitch / 2 else if (n > 1) i * plotW / (n - 1) else 0f
        val up = n > 0 && rows.last()[4] >= (rows.first()[1].takeIf { it > 0 } ?: rows.first()[4])
        val tone = if (up) Wk.Up else Wk.Dn

        Canvas(
            Modifier.fillMaxSize().pointerInput(n, candles, onScrub != null) {
                if (onScrub == null || n < 2) return@pointerInput
                awaitEachGesture {
                    val at = { px: Float -> (if (candles) (px / pitch).toInt() else Math.round(px / plotW * (n - 1))).coerceIn(0, n - 1) }
                    val down = awaitFirstDown()
                    onScrub(at(down.position.x))
                    while (true) {
                        val e = awaitPointerEvent()
                        val p = e.changes.firstOrNull() ?: break
                        if (!p.pressed) break
                        onScrub(at(p.position.x)); p.consume()
                    }
                    onScrub(null)
                }
            },
        ) {
            drawDots()
            if (n < 2) return@Canvas
            if (candles) {
                val bw = min(12.dp.toPx(), pitch * 0.64f)
                val wk = max(1.dp.toPx(), bw / 5)
                rows.forEachIndexed { i, c ->
                    val cx = x(i)
                    val yo = y(c[1]); val yc = y(c[4])
                    val t = min(yo, yc); val b = max(max(yo, yc), t + 1.6.dp.toPx())
                    val col = if (c[4] >= c[1]) Wk.Up else Wk.Dn
                    drawLine(col, Offset(cx, y(c[2])), Offset(cx, y(c[3])), strokeWidth = wk, cap = StrokeCap.Round)
                    drawRoundRect(col, Offset(cx - bw / 2, t), Size(bw, b - t), CornerRadius(min(bw / 4, (b - t) / 2)))
                }
            } else {
                val line = Path(); val area = Path()
                rows.forEachIndexed { i, c ->
                    val px = x(i); val py = y(c[4])
                    if (i == 0) { line.moveTo(px, py); area.moveTo(px, size.height); area.lineTo(px, py) } else { line.lineTo(px, py); area.lineTo(px, py) }
                }
                area.lineTo(x(n - 1), size.height); area.close()
                drawPath(area, Brush.verticalGradient(listOf(tone.copy(alpha = 0.22f), tone.copy(alpha = 0f)), startY = top, endY = size.height))
                drawPath(line, tone, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            val ly = y(rows.last()[4]); val lx = x(n - 1)
            drawLine(tone.copy(alpha = 0.45f), Offset(0f, ly), Offset(size.width, ly), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
            if (scrub == null && !candles) {
                drawCircle(tone.copy(alpha = 0.18f), 10.dp.toPx(), Offset(lx, ly))
                drawCircle(tone, 4.5.dp.toPx(), Offset(lx, ly))
            }
            if (scrub != null && scrub in rows.indices) {
                val sx = x(scrub)
                drawLine(Wk.Dim.copy(alpha = 0.6f), Offset(sx, 22.dp.toPx()), Offset(sx, size.height), strokeWidth = 1.dp.toPx())
                drawCircle(Wk.Text, 5.dp.toPx(), Offset(sx, y(rows[scrub][4])))
            }
        }
        if (n >= 2) {
            val last = rows.last()[4]
            // The tag sits against the right edge, level with the last price.
            if (scrub == null) Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(-with(d) { 8.dp.roundToPx() }, (y(last) - with(d) { 11.dp.toPx() }).toInt()) }
                    .height(22.dp).clip(RoundedCornerShape(6.dp)).background(tone).padding(horizontal = 7.dp),
                contentAlignment = Alignment.Center,
            ) { T(fmtPrice(last), 12, weight = 700, color = if (up) Wk.UpInk else Color.White, maxLines = 1) }
            if (scrub != null && scrub in rows.indices) {
                val label = remember(scrub, n) { SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date((rows[scrub][0] * 1000).toLong())) }
                val half = with(d) { 54.dp.toPx() }
                Box(
                    Modifier.offset { IntOffset((x(scrub).coerceIn(half, w - half) - half).toInt(), 0) }.size(108.dp, 22.dp).clip(RoundedCornerShape(6.dp)).background(Wk.Raised2),
                    contentAlignment = Alignment.Center,
                ) { T(label, 12, weight = 600, maxLines = 1) }
            }
        }
    }
}
