package com.wick.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

const val COINGECKO_URL = "https://www.coingecko.com/en/api/?utm_source=wick&utm_medium=referral"

/** A tap with no ripple: the control itself shows the press. */
@Composable
fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier = clickable(remember { MutableInteractionSource() }, null, enabled = enabled, onClick = onClick)

/** A list row: lights up under the thumb. */
@Composable
fun Modifier.press(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    return background(if (down) Wk.Surface else Color.Transparent).clickable(src, null, onClick = onClick)
}

/** Credit for the market data, set next to it as Coingecko's attribution guide asks. A tap opens Coingecko. */
@Composable
fun Attribution(modifier: Modifier = Modifier, color: Color = Wk.Faint) {
    val ctx = LocalContext.current
    T("Powered by Coingecko API", 12, modifier.tap { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(COINGECKO_URL))) } }.padding(vertical = 4.dp), weight = 500, color = color, maxLines = 1)
}

/** A whole screen on the one dark ground. */
@Composable
fun Screen(modifier: Modifier = Modifier, ground: Color = Wk.Bg, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(ground), content = content)
}

/** The frame content sits in: one flat fill and a hairline. */
@Composable
fun Card(modifier: Modifier = Modifier, radius: Dp = 18.dp, fill: Color = Wk.Surface, line: Color? = Wk.Hair, onClick: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    var m = modifier.clip(shape).background(fill)
    if (line != null) m = m.border(1.dp, line, shape)
    if (onClick != null) m = m.tap(onClick = onClick)
    Box(m, content = content)
}

enum class Tone { Accent, Up, Down, Secondary, Light }

/** The filled button. Blue is the way forward, green buys, coral sells, grey steps back. */
@Composable
fun Btn(label: String, modifier: Modifier = Modifier, tone: Tone = Tone.Accent, height: Dp = 56.dp, enabled: Boolean = true, icon: String? = null, onClick: () -> Unit) {
    val (bg, fg) = when (tone) {
        Tone.Accent -> Wk.Accent to Color.White
        Tone.Up -> Wk.Up to Wk.UpInk
        Tone.Down -> Wk.Dn to Color.White
        Tone.Secondary -> Wk.Raised to Wk.Text
        Tone.Light -> Wk.Text to Wk.Bg
    }
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.98f else 1f, tween(120), label = "press")
    Row(
        modifier.height(height).scale(s).clip(RoundedCornerShape(18.dp)).background(bg.copy(alpha = if (enabled) 1f else 0.4f)).clickable(src, null, enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Ic(icon, 19.dp, color = fg, stroke = 2.2f); Spacer(Modifier.width(8.dp)) }
        T(label, 17, weight = 600, color = fg.copy(alpha = if (enabled) 1f else 0.7f), maxLines = 1)
    }
}

/** A choice in a row of choices: a capsule that fills when it is the one picked. */
@Composable
fun Chip(title: String, selected: Boolean, modifier: Modifier = Modifier, height: Dp = 36.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier.height(height).clip(shape).background(if (selected) Wk.Raised else Color.Transparent).border(1.dp, if (selected) Wk.Edge else Wk.Line, shape).tap(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { T(title, 15, weight = 600, color = if (selected) Wk.Text else Wk.Dim, maxLines = 1) }
}

/** Words across the page with one blue bar that slides under the chosen one. */
@Composable
fun Tabs(items: List<String>, selected: Int, modifier: Modifier = Modifier, height: Dp = 48.dp, size: Int = 17, onSelect: (Int) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val each = maxWidth / items.size
        val x by animateDpAsState(each * selected, tween(200), label = "tab")
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(Wk.Hair))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, l ->
                Box(Modifier.weight(1f).fillMaxHeight().tap { onSelect(i) }, contentAlignment = Alignment.Center) { T(l, size, weight = 600, color = if (i == selected) Wk.Text else Wk.Dim, maxLines = 1) }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).offset(x = x).width(each).height(2.dp).background(Wk.Accent))
    }
}

/** A plain icon with a full size touch target. `filled` sits it on a round frame. */
@Composable
fun IconBtn(icon: String, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp, color: Color = Wk.Text, filled: Boolean = false, fillIcon: Boolean = false, onClick: () -> Unit) {
    var m = modifier.size(size).clip(CircleShape)
    if (filled) m = m.background(Wk.Surface).border(1.dp, Wk.Line, CircleShape)
    Box(m.tap(onClick = onClick), contentAlignment = Alignment.Center) { Ic(icon, iconSize, color = color, stroke = 2f, fill = fillIcon) }
}

/** The top bar: a control each side, an optional title between. */
@Composable
fun TopBar(left: (@Composable () -> Unit)? = null, right: (@Composable RowScope.() -> Unit)? = null, title: String? = null) {
    Box(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp)) {
        Box(Modifier.align(Alignment.CenterStart)) { left?.invoke() }
        if (title != null) T(title, 17, Modifier.align(Alignment.Center), weight = 600, maxLines = 1)
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { right?.invoke(this) }
    }
}

/** ▲ 1.06% in green, ▼ 0.31% in coral. */
@Composable
fun Change(pct: Double, size: Int = 14, modifier: Modifier = Modifier, weight: Int = 500) {
    val c = Wk.tone(pct)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (pct != 0.0) {
            Canvas(Modifier.size((size * 0.6f).dp, (size * 0.5f).dp)) {
                val p = Path().apply {
                    if (pct > 0) { moveTo(this@Canvas.size.width / 2, 0f); lineTo(this@Canvas.size.width, this@Canvas.size.height); lineTo(0f, this@Canvas.size.height) }
                    else { moveTo(0f, 0f); lineTo(this@Canvas.size.width, 0f); lineTo(this@Canvas.size.width / 2, this@Canvas.size.height) }
                    close()
                }
                drawPath(p, c)
            }
            Spacer(Modifier.width((size * 0.28f).dp))
        }
        // A move past ten thousand percent is a thin market, not a number worth reading to the digit.
        T(if (abs(pct) >= 10_000) "9,999%+" else (if (abs(pct) >= 100) String.format("%,.0f", abs(pct)) else String.format("%.2f", abs(pct))) + "%", size, weight = weight, color = c, maxLines = 1)
    }
}

/** A section's name with one optional action on the right. */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, icon: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, 18.dp, color = Wk.Dim, stroke = 2f); Spacer(Modifier.width(8.dp)) }
        T(title, 17, weight = 600, maxLines = 1)
        Spacer(Modifier.weight(1f))
        if (action != null) T(action, 15, Modifier.tap(onClick = onAction).padding(vertical = 4.dp), weight = 600, color = Wk.AccentText)
    }
}

/** A label and its value on one line. */
@Composable
fun KV(k: String, v: String, last: Boolean = false, mono: Boolean = false, color: Color = Wk.Text) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).drawBehind { if (!last) drawRect(Wk.Hair, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx())) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(k, 15, color = Wk.Dim)
        Spacer(Modifier.weight(1f))
        T(v, 15, weight = if (mono) 500 else 600, mono = mono, maxLines = 1, color = color)
    }
}

/** The connected account: the mark on a Solana disc. */
@Composable
fun Avatar(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Wk.Sol), contentAlignment = Alignment.Center) { Mark(size * 0.6f, wick = Wk.Ink, body = Brush.verticalGradient(listOf(Wk.Ink, Wk.Ink))) }
}

/** A turning arc: something is on its way. */
@Composable
fun Spinner(size: Dp = 20.dp, color: Color = Wk.Dim, stroke: Dp = 2.4.dp) {
    val a by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spin")
    Canvas(Modifier.size(size)) { rotate(a) { drawArc(color, 0f, 270f, false, style = Stroke(stroke.toPx(), cap = StrokeCap.Round)) } }
}

/** The floating bar every main screen shares: home, search, ask, scan, wallet. */
@Composable
fun BoxScope.TabBar(selected: String, onTab: (String) -> Unit) {
    // Content fades out as it slides under the bar.
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(118.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Wk.Bg.copy(alpha = 0.8f), Wk.Bg))))
    val shape = RoundedCornerShape(32.dp)
    Row(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).fillMaxWidth().height(64.dp)
            .clip(shape).background(Color(0xFF181822)).border(1.dp, Color.White.copy(alpha = 0.07f), shape).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (key in listOf("markets", "search", "ask", "scan", "wallet")) {
            val on = key == selected
            Box(Modifier.weight(1f).fillMaxHeight().tap { onTab(key) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(62.dp, 48.dp).clip(RoundedCornerShape(24.dp)).background(if (on) Wk.Raised2 else Color.Transparent), contentAlignment = Alignment.Center) {
                    val c = if (on) Wk.Text else Wk.Dim
                    when (key) {
                        "markets" -> Ic("home", 23.dp, color = c, stroke = 2f, fill = on)
                        "search" -> Ic("search", 23.dp, color = c, stroke = if (on) 2.5f else 2f)
                        "ask" -> Mark(28.dp, wick = c, body = if (on) Wk.Sol else Brush.verticalGradient(listOf(Wk.Dim, Wk.Dim)))
                        "scan" -> Ic("scan", 23.dp, color = c, stroke = if (on) 2.5f else 2f)
                        else -> Avatar(30.dp, if (on) Modifier.border(2.dp, Wk.Text, CircleShape) else Modifier)
                    }
                }
            }
        }
    }
}

/** Dims the screen under a sheet. */
@Composable
fun BoxScope.Scrim(onDismiss: () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(180)) }
    Box(Modifier.matchParentSize().alpha(a.value).background(Color.Black.copy(alpha = 0.62f)).tap(onClick = onDismiss))
}

/** A sheet that rises from the bottom edge. */
@Composable
fun BoxScope.Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val rise = remember { Animatable(1f) }
    LaunchedEffect(Unit) { rise.animateTo(0f, tween(260, easing = LinearOutSlowInEasing)) }
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Column(
        modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { translationY = size.height * rise.value }
            .clip(shape).background(Wk.Sheet).border(1.dp, Wk.Hair, shape).tap { }.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    ) {
        Box(Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF33334A)))
        content()
    }
}

/** Every irreversible step is a slide: drag the knob across to commit. It springs back if you let go early. */
@Composable
fun Slide(label: String, modifier: Modifier = Modifier, tint: Color = Wk.Up, ink: Color = Wk.UpInk, enabled: Boolean = true, busy: Boolean = false, busyLabel: String = "Sending", onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val x = remember { Animatable(0f) }
    LaunchedEffect(busy) { if (!busy) x.animateTo(0f, spring()) }
    val shape = RoundedCornerShape(18.dp)
    BoxWithConstraints(modifier.height(64.dp).clip(shape).background(Wk.Surface).border(1.dp, Wk.Line, shape)) {
        val d = LocalDensity.current
        val knob = with(d) { 56.dp.toPx() }
        val pad = with(d) { 4.dp.toPx() }
        val maxX = constraints.maxWidth - knob - pad * 2
        if (enabled) Box(Modifier.width(with(d) { (x.value + knob + pad * 2).toDp() }).fillMaxHeight().clip(shape).background(tint.copy(alpha = 0.16f)))
        T(if (busy) busyLabel else label, 17, Modifier.align(Alignment.Center).alpha(if (busy) 1f else 1f - (x.value / maxX.coerceAtLeast(1f)) * 0.8f), weight = 600, color = if (enabled) Wk.Text else Wk.Faint, maxLines = 1)
        Box(
            Modifier.offset { IntOffset((pad + x.value).roundToInt(), pad.roundToInt()) }.size(56.dp).clip(RoundedCornerShape(14.dp)).background(if (enabled) tint else Wk.Raised)
                .pointerInput(enabled, busy, maxX) {
                    if (!enabled || busy) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = { scope.launch { if (x.value > maxX * 0.85f) { x.animateTo(maxX, spring()); haptic.performHapticFeedback(HapticFeedbackType.LongPress); onDone() } else x.animateTo(0f, spring()) } },
                        onDragCancel = { scope.launch { x.animateTo(0f, spring()) } },
                    ) { change, dx -> change.consume(); scope.launch { x.snapTo((x.value + dx).coerceIn(0f, maxX)) } }
                },
            contentAlignment = Alignment.Center,
        ) { if (busy) Spinner(22.dp, ink, 2.6.dp) else Ic("grip", 24.dp, color = if (enabled) ink else Wk.Faint, stroke = 2.6f) }
    }
}

/** The number pad amounts are typed on. Keys are 1 to 9, the point, 0 and delete. */
@Composable
fun Numpad(modifier: Modifier = Modifier, onKey: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(modifier.fillMaxWidth()) {
        for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "del"))) Row(Modifier.fillMaxWidth()) {
            for (k in row) {
                val src = remember(k) { MutableInteractionSource() }
                val down by src.collectIsPressedAsState()
                Box(
                    Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(14.dp)).background(if (down) Wk.Surface else Color.Transparent)
                        .clickable(src, null) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onKey(k) },
                    contentAlignment = Alignment.Center,
                ) { if (k == "del") Ic("del", 26.dp, stroke = 2f) else T(k, 28, weight = 500) }
            }
        }
    }
}

enum class HaloState { Working, Success, Failure }

/**
 * The one language for how an order ends. A blue arc turns while it is on its way; it closes into a green ring with a
 * check when it lands, or breaks into coral dashes when it does not.
 */
@Composable
fun Halo(state: HaloState, modifier: Modifier = Modifier, size: Dp = 132.dp, center: @Composable BoxScope.() -> Unit) {
    val spin by rememberInfiniteTransition(label = "halo").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "halo")
    val sweep by animateFloatAsState(if (state == HaloState.Working) 0.28f else 1f, tween(520, easing = FastOutSlowInEasing), label = "sweep")
    val ring by animateColorAsState(when (state) { HaloState.Working -> Wk.Accent; HaloState.Success -> Wk.Up; HaloState.Failure -> Wk.Dn }, tween(200, delayMillis = if (state == HaloState.Working) 0 else 300), label = "ring")
    val seal = remember { Animatable(0f) }
    val ripple = remember { Animatable(0f) }
    val bump = remember { Animatable(1f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state) {
        if (state == HaloState.Working) { seal.snapTo(0f); ripple.snapTo(0f); return@LaunchedEffect }
        delay(320)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        launch { seal.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f)) }
        if (state == HaloState.Success) {
            launch { bump.animateTo(1.06f, spring(dampingRatio = 0.5f, stiffness = 500f)); bump.animateTo(1f, spring()) }
            ripple.snapTo(0f); ripple.animateTo(1f, tween(1300, easing = LinearOutSlowInEasing))
        }
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2 - 4.dp.toPx()
            if (state == HaloState.Success && ripple.value > 0f && ripple.value < 1f) for (i in 0..1) {
                val p = (ripple.value * 1.14f - i * 0.14f).coerceIn(0f, 1f)
                drawCircle(Wk.Up.copy(alpha = 0.55f * (1f - p)), r * (1f + 0.85f * p), style = Stroke(2.dp.toPx()))
            }
            drawCircle(Wk.Raised, r, style = Stroke(4.dp.toPx()))
            val box = Size(r * 2, r * 2)
            rotate(if (state == HaloState.Working) spin - 90f else -90f) {
                drawArc(
                    ring, 0f, 360f * sweep, false, topLeft = Offset(this.center.x - r, this.center.y - r), size = box,
                    style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = if (state == HaloState.Failure) PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 12.dp.toPx())) else null),
                )
            }
        }
        Box(Modifier.size(size - 36.dp).scale(bump.value), contentAlignment = Alignment.Center, content = center)
        if (state != HaloState.Working) Box(
            Modifier.align(Alignment.BottomCenter).offset(y = 20.dp).scale(seal.value.coerceAtLeast(0.01f)).size(44.dp).clip(CircleShape).background(Wk.Sheet).padding(4.dp)
                .clip(CircleShape).background(if (state == HaloState.Success) Wk.Up else Wk.Dn),
            contentAlignment = Alignment.Center,
        ) { Ic(if (state == HaloState.Success) "check" else "x", 19.dp, color = if (state == HaloState.Success) Wk.UpInk else Color.White, stroke = 3.2f) }
    }
}

/** Nothing here yet: the mark at rest, one line, and at most one way out. */
@Composable
fun Empty(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Mark(56.dp, wick = Wk.Faint, body = Brush.verticalGradient(listOf(Wk.Raised2, Wk.Raised2)))
        T(text, 16, Modifier.padding(top = 14.dp), weight = 500, color = Wk.Faint)
        if (action != null) T(action, 15, Modifier.padding(top = 10.dp).tap(onClick = onAction).padding(6.dp), weight = 600, color = Wk.AccentText)
    }
}

/** Row shaped placeholders while the first numbers load. */
@Composable
fun SkeletonRows(count: Int = 6) {
    val a by rememberInfiniteTransition(label = "sk").animateFloat(1f, 0.5f, infiniteRepeatable(tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "sk")
    Column(Modifier.alpha(a)) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Wk.Raised))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(90.dp, 12.dp).clip(RoundedCornerShape(4.dp)).background(Wk.Raised))
                    Box(Modifier.size(60.dp, 10.dp).clip(RoundedCornerShape(4.dp)).background(Wk.Surface))
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(70.dp, 12.dp).clip(RoundedCornerShape(4.dp)).background(Wk.Raised))
                    Box(Modifier.size(44.dp, 10.dp).clip(RoundedCornerShape(4.dp)).background(Wk.Surface))
                }
            }
        }
    }
}

@Suppress("unused")
private val keepShape: Shape = CircleShape
