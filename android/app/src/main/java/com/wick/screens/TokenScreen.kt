package com.wick.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.attempt
import com.wick.data.Alerts
import com.wick.data.Api
import com.wick.data.Check
import com.wick.data.Token
import com.wick.data.TokenDetail
import com.wick.data.Trade
import com.wick.data.fmtAmount
import com.wick.data.fmtCap
import com.wick.data.fmtPrice
import com.wick.data.fmtUsd
import com.wick.ui.Attribution
import com.wick.ui.Btn
import com.wick.ui.Card
import com.wick.ui.Change
import com.wick.ui.Duo
import com.wick.ui.Ic
import com.wick.ui.IconBtn
import com.wick.ui.Logo
import com.wick.ui.PriceChart
import com.wick.ui.Screen
import com.wick.ui.Scrim
import com.wick.ui.Sheet
import com.wick.ui.Spinner
import com.wick.ui.T
import com.wick.ui.Tabs
import com.wick.ui.Tone
import com.wick.ui.TopBar
import com.wick.ui.Wk
import com.wick.ui.tap
import kotlinx.coroutines.delay

private val TFS = listOf("15m", "1h", "4h", "1d")
private val TF_LABELS = listOf("15m", "1H", "4H", "1D")

private fun ago(ts: Double): String {
    val s = (System.currentTimeMillis() / 1000 - ts.toLong()).coerceAtLeast(0)
    return when { s < 60 -> "${s}s"; s < 3600 -> "${s / 60}m"; s < 86400 -> "${s / 3600}h"; else -> "${s / 86400}d" }
}

@Composable
private fun Stat(k: String, modifier: Modifier = Modifier, value: @Composable () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Wk.Surface).padding(horizontal = 14.dp, vertical = 12.dp)) {
        T(k, 13, color = Wk.Dim, maxLines = 1)
        Box(Modifier.padding(top = 3.dp)) { value() }
    }
}

@Composable
private fun StatPair(a: Pair<String, String>, b: Pair<String, String>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Stat(a.first, Modifier.weight(1f)) { T(a.second, 17, weight = 600, maxLines = 1) }
        Stat(b.first, Modifier.weight(1f)) { T(b.second, 17, weight = 600, maxLines = 1) }
    }
}

/** One token: price, live chart, the numbers that matter, a safety check, and the way in. */
@Composable
fun TokenScreen(vm: MainViewModel, nav: Nav, mint: String, openCheck: Boolean = false) {
    val ctx = LocalContext.current
    var detail by remember { mutableStateOf<TokenDetail?>(null) }
    var tf by rememberSaveable { mutableIntStateOf(1) }
    var candles by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(if (openCheck) 2 else 0) }
    var rows by remember { mutableStateOf<List<List<Double>>>(emptyList()) }
    var scrub by remember { mutableStateOf<Int?>(null) }
    var alertOpen by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val watching = vm.alerts.any { it.mint == mint && it.firedAt == null }
    val base: Token? = detail?.token ?: vm.known[mint]

    LaunchedEffect(mint) { while (true) { runCatching { Api.token(mint) }.onSuccess { detail = it; vm.remember(it.token); vm.viewed(it.token) }; delay(30_000) } }
    LaunchedEffect(mint, tf) { rows = emptyList(); while (true) { runCatching { Api.ohlcv(mint, TFS[tf]) }.onSuccess { if (it.candles.isNotEmpty()) rows = it.candles }; delay(20_000) } }
    LaunchedEffect(copied) { if (copied) { delay(1_400); copied = false } }

    val live = rows.lastOrNull()?.get(4) ?: base?.price ?: 0.0
    val shown = scrub?.let { rows.getOrNull(it) }
    val change = base?.change24h ?: 0.0
    val held = vm.held(mint)
    val check = detail?.check

    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(
                left = { IconBtn("back", iconSize = 24.dp) { nav.back() } },
                right = {
                    IconBtn("bell", color = if (watching) Wk.Gold else Wk.Text, fillIcon = watching) { if (base != null) alertOpen = true }
                    IconBtn("share", iconSize = 21.dp) { nav.share("${base?.symbol ?: "Token"} on Wick\nhttps://solscan.io/token/$mint") }
                },
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(base?.logo, base?.symbol ?: " ", 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(base?.symbol ?: "", 20, weight = 700, maxLines = 1)
                        Row(Modifier.tap { copyText(ctx, mint); copied = true }, verticalAlignment = Alignment.CenterVertically) {
                            T(if (copied) "Address copied" else base?.name?.ifBlank { null } ?: mint.take(4) + "…" + mint.takeLast(4), 14, Modifier.weight(1f, fill = false), color = Wk.Dim, maxLines = 1)
                            Spacer(Modifier.width(5.dp))
                            Ic(if (copied) "check" else "copy", 12.dp, color = Wk.Dim, stroke = 2.2f)
                        }
                    }
                }
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        T(fmtPrice(shown?.get(4) ?: live), 36, weight = 700, track = -0.02f, line = 42, maxLines = 1)
                        Row(Modifier.padding(top = 4.dp).height(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (shown == null) { Change(change, 15, weight = 600); T("24h", 15, weight = 500, color = Wk.Dim) }
                            else for ((k, i) in listOf("O" to 1, "H" to 2, "L" to 3, "C" to 4)) Duo("$k ", fmtPrice(shown[i]).drop(1), 13, weight = 500, firstColor = Wk.Dim, secondColor = Wk.Text, maxLines = 1)
                        }
                    }
                    (base?.marketCap ?: base?.fdv)?.takeIf { it > 0 }?.let { cap ->
                        Column(Modifier.padding(top = 6.dp), horizontalAlignment = Alignment.End) {
                            T(fmtCap(cap), 17, weight = 600, maxLines = 1)
                            T("Market cap", 14, Modifier.padding(top = 4.dp), color = Wk.Dim)
                        }
                    }
                }
                Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(230.dp)) {
                    PriceChart(rows, Modifier.fillMaxSize(), candles = candles, scrub = scrub) { scrub = it }
                    if (rows.size < 2) Box(Modifier.align(Alignment.Center)) { Spinner(22.dp) }
                }
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TF_LABELS.forEachIndexed { i, l ->
                        Box(Modifier.height(30.dp).clip(RoundedCornerShape(9.dp)).background(if (i == tf) Wk.Raised else Color.Transparent).tap { tf = i; scrub = null }.padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
                            T(l, 14, weight = 600, color = if (i == tf) Wk.Text else Wk.Dim)
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    // Line or candles: the same prices drawn two ways.
                    for ((icon, on) in listOf("trend" to !candles, "candle" to candles)) {
                        Box(Modifier.size(34.dp, 30.dp).clip(RoundedCornerShape(9.dp)).background(if (on) Wk.Raised else Color.Transparent).tap { candles = icon == "candle"; scrub = null }, contentAlignment = Alignment.Center) {
                            Ic(icon, 18.dp, color = if (on) Wk.Text else Wk.Dim, stroke = 2f)
                        }
                    }
                }
                Tabs(listOf("Overview", "Trades", "Safety"), tab, Modifier.padding(top = 10.dp), height = 44.dp, size = 15) { tab = it }
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (tab) {
                        0 -> {
                            if (held > 0 && base != null) Card(Modifier.fillMaxWidth(), radius = 14.dp) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { T("You hold", 13, color = Wk.Dim); T("${fmtAmount(held)} ${base.symbol}", 17, Modifier.padding(top = 3.dp), weight = 600, maxLines = 1) }
                                    T(fmtUsd(held * live), 17, weight = 600)
                                }
                            }
                            StatPair("Market cap" to fmtCap(base?.marketCap ?: base?.fdv), "Liquidity" to fmtCap(detail?.token?.liquidity ?: check?.liquidity))
                            StatPair("Volume 24h" to fmtCap(base?.volume24h), "Holders" to (detail?.token?.holders?.let { String.format("%,.0f", it) } ?: "n/a"))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Stat("Buys / sells 24h", Modifier.weight(1f)) {
                                    if (check?.buys24h != null && check.sells24h != null) Row {
                                        T(String.format("%,.0f", check.buys24h), 17, weight = 600, color = Wk.Up); T(" / ", 17, weight = 600, color = Wk.Faint); T(String.format("%,.0f", check.sells24h), 17, weight = 600, color = Wk.Dn)
                                    } else T("n/a", 17, weight = 600)
                                }
                                Stat("Trading for", Modifier.weight(1f)) { T((check?.ageHours ?: base?.ageHours)?.let { h -> if (h < 48) "${h.toInt()} hours" else if (h < 24 * 730) "${(h / 24).toInt()} days" else "${(h / 24 / 365).toInt()} years" } ?: "n/a", 17, weight = 600, maxLines = 1) }
                            }
                        }
                        1 -> {
                            val trades = detail?.trades.orEmpty()
                            if (detail == null) Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) { Spinner() }
                            else if (trades.isEmpty()) T("No trades in the last day", 15, Modifier.padding(vertical = 20.dp), color = Wk.Faint)
                            else Card(Modifier.fillMaxWidth(), radius = 14.dp) { Column(Modifier.padding(horizontal = 14.dp)) { trades.take(20).forEachIndexed { i, t -> TradeLine(t, last = i == minOf(trades.size, 20) - 1) } } }
                        }
                        else -> if (check == null) Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) { Spinner() } else SafetyPanel(check)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(Wk.Bg).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Attribution()
                Row(Modifier.padding(top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Buy", Modifier.weight(1f), tone = Tone.Up) { if (base != null) { vm.remember(base); nav.go("buy/$mint") } }
                    Btn("Sell", Modifier.weight(1f), tone = Tone.Down) { if (base != null) { vm.remember(base); nav.go("sell/$mint") } }
                }
            }
        }
        if (alertOpen && base != null) {
            Scrim { alertOpen = false }
            AlertSheet(vm, base, live.takeIf { it > 0 } ?: base.price) { alertOpen = false }
        }
    }
}

@Composable
private fun TradeLine(t: Trade, last: Boolean) {
    val buy = t.side == "buy"
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (buy) Wk.Up else Wk.Dn))
        Spacer(Modifier.width(10.dp))
        T(if (buy) "Bought" else "Sold", 15, weight = 500, color = Wk.Dim)
        Spacer(Modifier.width(6.dp))
        T(fmtUsd(t.usd), 15, weight = 600, color = if (buy) Wk.Up else Wk.Dn)
        Spacer(Modifier.weight(1f))
        T(ago(t.ts), 14, color = Wk.Dim)
    }
    if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Wk.Hair))
}

@Composable
private fun CheckLine(ok: Boolean?, k: String, v: String, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = when (ok) { true -> Wk.Up; false -> Wk.Dn; null -> Wk.Faint }
        Box(Modifier.size(26.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            when (ok) { true -> Ic("check", 14.dp, color = tint, stroke = 3f); false -> Ic("warn", 15.dp, color = tint, stroke = 2.8f); null -> Box(Modifier.size(6.dp).clip(CircleShape).background(tint)) }
        }
        Spacer(Modifier.width(12.dp))
        T(k, 15, weight = 500)
        Spacer(Modifier.weight(1f))
        T(v, 15, weight = 600, color = if (ok == false) Wk.Dn else Wk.Dim, maxLines = 1)
    }
    if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Wk.Hair))
}

/** Scan before you buy: what the chain and Coingecko say about the token, in plain words. */
@Composable
private fun SafetyPanel(c: Check) {
    val trades = (c.buys24h ?: 0.0) + (c.sells24h ?: 0.0)
    val sellShare = if (c.sells24h != null && trades >= 20) c.sells24h / trades * 100 else null
    val all = c.total > 0 && c.clear == c.total
    Card(Modifier.fillMaxWidth(), radius = 14.dp) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ic("shield", 22.dp, color = if (all) Wk.Up else Wk.Gold, stroke = 2f)
                Spacer(Modifier.width(10.dp))
                T("${c.clear} of ${c.total} clear", 22, weight = 700, track = -0.02f)
            }
            if (c.score != null) {
                Row(Modifier.padding(top = 14.dp).fillMaxWidth()) { T("GeckoTerminal score", 14, color = Wk.Dim); Spacer(Modifier.weight(1f)); T(String.format("%.0f", c.score), 14, weight = 600) }
                Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Wk.Raised2)) {
                    Box(Modifier.fillMaxWidth((c.score / 100.0).toFloat().coerceIn(0.02f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (c.score >= 60) Wk.Up else if (c.score >= 35) Wk.Gold else Wk.Dn))
                }
            }
        }
    }
    Card(Modifier.fillMaxWidth(), radius = 14.dp) {
        Column(Modifier.padding(horizontal = 14.dp)) {
            CheckLine(c.mintAuthority?.let { it == "closed" }, "Supply", when (c.mintAuthority) { "closed" -> "Fixed"; "open" -> "Can be minted"; else -> "Unknown" })
            CheckLine(c.freezeAuthority?.let { it == "closed" }, "Your tokens", when (c.freezeAuthority) { "closed" -> "Cannot be frozen"; "open" -> "Can be frozen"; else -> "Unknown" })
            CheckLine(c.launch?.let { !it.startsWith("Bonding") } ?: true, "Launch", c.launch ?: "Open market")
            CheckLine(c.top10Pct?.let { it < 30 }, "Top 10 wallets hold", c.top10Pct?.let { String.format("%.1f%%", it) } ?: "Unknown")
            CheckLine(c.liquidity?.let { it >= 25_000 }, "Liquidity", c.liquidity?.let { fmtCap(it) } ?: "Unknown")
            CheckLine(c.ageHours?.let { it >= 72 }, "Trading for", c.ageHours?.let { h -> if (h < 48) "${h.toInt()} hours" else "${(h / 24).toInt()} days" } ?: "Unknown")
            CheckLine(sellShare?.let { it <= 60 }, "Sells today", sellShare?.let { String.format("%.0f%% of trades", it) } ?: "Too few trades", last = true)
        }
    }
}

private val STEPS = listOf(-10, -5, -2, -1, 1, 2, 5, 10)

/** Set a price to be told about. The phone checks it against Coingecko and sends a notification when it is reached. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.AlertSheet(vm: MainViewModel, t: Token, live: Double, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var step by remember { mutableIntStateOf(5) }
    // Alerts are checked against the spot price, so the target starts from that same number.
    var spot by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(t.mint) { spot = attempt { Api.prices(listOf(t.mint)).prices[t.mint]?.price }?.takeIf { it > 0 } }
    val now = spot ?: live
    val target = now * (1 + STEPS[step] / 100.0)
    val mine = vm.alerts.filter { it.mint == t.mint }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.alertsNow() }
    Sheet {
        Row(Modifier.padding(top = 18.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Logo(t.logo, t.symbol, 36.dp, ground = Wk.Sheet)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { T("Alert", 13, color = Wk.Dim); T(t.symbol, 16, weight = 600, maxLines = 1) }
            Attribution()
        }
        val big = fmtPrice(target)
        T(big, if (big.length > 10) 38 else 46, Modifier.padding(top = 14.dp), weight = 700, track = -0.02f, line = 50, maxLines = 1)
        Row(Modifier.padding(top = 2.dp).height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Change(STEPS[step].toDouble(), 15, weight = 600)
            T("from now", 15, weight = 500, color = Wk.Dim)
        }
        Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            STEPS.forEachIndexed { i, p ->
                val on = i == step
                Box(
                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Wk.Raised2 else Wk.Field).border(1.dp, if (on) Wk.Edge else Color.Transparent, RoundedCornerShape(12.dp))
                        .tap { step = i; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    contentAlignment = Alignment.Center,
                ) { T((if (p > 0) "+" else "") + p, 14, weight = 600, color = if (on) Wk.Text else Wk.Dim, maxLines = 1) }
            }
        }
        Btn("Set alert", Modifier.padding(top = 14.dp).fillMaxWidth(), icon = "bell") {
            vm.addAlert(t.copy(price = now), target)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (!Alerts.canNotify(ctx)) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (mine.isNotEmpty()) Spacer(Modifier.height(6.dp))
        mine.take(4).forEachIndexed { i, a ->
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                T((if (a.above) "Above " else "Below ") + fmtPrice(a.target), 16, weight = 600, maxLines = 1)
                Spacer(Modifier.weight(1f))
                T(if (a.firedAt != null) "Reached" else "Waiting", 15, weight = 600, color = if (a.firedAt != null) Wk.Up else Wk.Dim)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(32.dp).clip(CircleShape).background(Wk.Raised).tap { vm.removeAlert(a) }, contentAlignment = Alignment.Center) { Ic("x", 14.dp, color = Wk.Dim, stroke = 2.4f) }
            }
            if (i < minOf(mine.size, 4) - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(Wk.Hair))
        }
        Btn("Done", Modifier.padding(top = 10.dp).fillMaxWidth(), tone = Tone.Secondary, onClick = onDone)
    }
}
