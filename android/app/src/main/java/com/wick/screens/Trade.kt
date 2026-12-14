package com.wick.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wick.BuildConfig
import com.wick.Draft
import com.wick.LocalHost
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.Outcome
import com.wick.attempt
import com.wick.data.Api
import com.wick.data.Quote
import com.wick.data.fmtAmount
import com.wick.data.fmtPrice
import com.wick.data.fmtUsd
import com.wick.ui.Attribution
import com.wick.ui.Btn
import com.wick.ui.Change
import com.wick.ui.Halo
import com.wick.ui.HaloState
import com.wick.ui.Ic
import com.wick.ui.Logo
import com.wick.ui.Numpad
import com.wick.ui.Screen
import com.wick.ui.Slide
import com.wick.ui.T
import com.wick.ui.Tone
import com.wick.ui.Wk
import com.wick.ui.tap
import kotlinx.coroutines.delay

const val USDC_LOGO = "https://coin-images.coingecko.com/coins/images/6319/large/usdc.png"
const val SOL_LOGO = "https://coin-images.coingecko.com/coins/images/4128/large/solana.png"

fun plain(v: Double): String = java.math.BigDecimal(v).setScale(2, java.math.RoundingMode.DOWN).stripTrailingZeros().toPlainString()

/** The frame a trade lives in: a sheet over the dark ground, with a grabber that closes it. */
@Composable
fun TradeFrame(onClose: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 10.dp).clip(shape).background(Wk.Sheet).border(1.dp, Wk.Hair, shape).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
            Box(Modifier.fillMaxWidth().height(24.dp).tap(onClick = onClose), contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF33334A)))
            }
            content()
        }
    }
}

/**
 * Buy or sell in one place. Type dollars on the pad, watch a live Jupiter quote settle under the number, then slide:
 * the wallet signs and the order is on its way.
 */
@Composable
fun AmountScreen(vm: MainViewModel, nav: Nav, mint: String, sell: Boolean) {
    val token = vm.known[mint]
    // Opened from a notification or the widget: the token is not in memory yet, so fetch it first.
    if (token == null) { LaunchedEffect(mint) { val d = attempt { Api.token(mint) }; if (d != null) vm.remember(d.token) else nav.back() }; Screen(ground = Wk.Sheet) {}; return }
    val host = LocalHost.current
    LaunchedEffect(Unit) { vm.refreshWallet() }
    var selling by rememberSaveable { mutableStateOf(sell) }
    var text by rememberSaveable { mutableStateOf(if (sell) "" else "10") }
    // A sell can be a share of what is held: 25%, 50% or all of it, to the last unit.
    var share by rememberSaveable { mutableStateOf<Double?>(null) }
    var quote by remember { mutableStateOf<Quote?>(null) }
    var quoteError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val cash = vm.usdcBalance
    val held = vm.held(mint)
    val price = token.price
    val typed = text.toDoubleOrNull() ?: 0.0
    val usd = if (selling) share?.let { held * it * price } ?: typed else typed
    val tokens = if (selling) share?.let { if (it >= 1.0) held else held * it } ?: if (price > 0) typed / price else 0.0 else if (price > 0) usd / price else 0.0
    // Debug builds can walk the whole flow with an empty wallet, so the wallet prompt can be shown on an emulator.
    val demo = BuildConfig.ALLOW_UNFUNDED && !selling && cash < 1.0
    val short = vm.wallet != null && vm.walletInfo != null && !demo && (if (selling) tokens > held * 1.000001 else usd > cash + 0.000001)
    val valid = if (selling) tokens > 0 else usd >= 0.5
    val draft = Draft(token, selling, usd, tokens, ((share ?: 0.0) * 100).toInt())

    LaunchedEffect(selling, usd, tokens) {
        quote = null; quoteError = null
        if (!valid) return@LaunchedEffect
        delay(350)
        while (true) {
            if (!busy) runCatching { vm.quoteDraft(draft) }.onSuccess { quote = it; quoteError = null }.onFailure { if (quote == null) quoteError = it.message ?: "No route" }
            delay(12_000)
        }
    }
    val q = quote
    val tint = if (selling) Wk.Dn else Wk.Up

    TradeFrame(onClose = { if (!busy) nav.back() }) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(token.logo, token.symbol, 44.dp, ground = Wk.Sheet)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { T(token.symbol, 18, weight = 700, maxLines = 1); T("Solana", 14, Modifier.padding(top = 2.dp), color = Wk.Dim) }
            Column(horizontalAlignment = Alignment.End) { T(fmtPrice(price), 18, weight = 600, maxLines = 1); Change(token.change24h, 14, Modifier.padding(top = 2.dp)) }
        }
        Row(Modifier.padding(top = 18.dp).fillMaxWidth().alpha(if (busy) 0.5f else 1f), verticalAlignment = Alignment.CenterVertically) {
            for ((side, label) in listOf(false to "Buy", true to "Sell")) {
                val on = selling == side
                val c = if (side) Wk.Dn else Wk.Up
                Column(Modifier.tap(enabled = !busy) { if (!on) { selling = side; share = null; text = if (side) "" else "10" } }.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
                    T(label, 17, weight = 700, color = if (on) c else Wk.Faint)
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(if (on) c else Color.Transparent))
                }
                Spacer(Modifier.width(22.dp))
            }
            Spacer(Modifier.weight(1f))
            Attribution()
        }
        Spacer(Modifier.weight(1f))
        val big = if (share != null) fmtUsd(usd) else "$" + text.ifEmpty { "0" }
        T(big, if (big.length > 8) 48 else 64, Modifier.fillMaxWidth(), weight = 700, track = -0.03f, line = 70, align = TextAlign.Center, maxLines = 1, color = if (text.isEmpty() && share == null) Wk.Faint else if (short) Wk.Dn else Wk.Text)
        if (short) T(if (selling) "You have ${fmtAmount(held)} ${token.symbol}" else "You have ${fmtUsd(cash)} in USDC", 15, Modifier.padding(top = 6.dp).fillMaxWidth(), weight = 600, color = Wk.Dn, align = TextAlign.Center, maxLines = 1)
        else T("≈ ${fmtAmount(if (!selling && q != null) q.outUi else tokens)} ${token.symbol}", 15, Modifier.padding(top = 6.dp).fillMaxWidth(), color = Wk.Dim, align = TextAlign.Center, maxLines = 1)
        val impact = q?.let { Math.abs(it.priceImpactPct) * 100 }
        T(
            when {
                quoteError != null -> quoteError!!
                q != null && selling -> "You get ${fmtUsd(q.outUi)}, ${String.format("%.2f", impact)}% impact via ${q.route}"
                q != null -> "${String.format("%.2f", impact)}% impact via ${q.route}"
                valid -> "Finding the best route"
                else -> " "
            },
            13, Modifier.padding(top = 4.dp).fillMaxWidth(), align = TextAlign.Center, maxLines = 1,
            color = if (quoteError != null || (impact ?: 0.0) >= 5) Wk.Dn else if (q != null) Wk.Dim else Wk.Faint,
        )
        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp)).background(Wk.Field).border(1.dp, Wk.Line, RoundedCornerShape(16.dp)).tap { if (!busy) nav.go("receive") }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(USDC_LOGO, "U", 30.dp, badge = false)
            Spacer(Modifier.width(10.dp))
            T(if (selling) "Receive USDC" else "Pay with USDC", 16, weight = 600)
            Spacer(Modifier.width(6.dp))
            Ic("chevdown", 14.dp, color = Wk.Dim, stroke = 2.6f)
            Spacer(Modifier.weight(1f))
            T(if (selling) "${fmtAmount(held)} ${token.symbol}" else fmtUsd(cash), 15, color = Wk.Dim, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets: List<Pair<String, () -> Unit>> = if (selling) listOf(
                "25%" to { share = 0.25; text = "" }, "50%" to { share = 0.5; text = "" }, "Max" to { share = 1.0; text = "" },
            ) else listOf(
                "\$10" to { text = "10" }, "\$50" to { text = "50" }, "\$100" to { text = "100" }, "Max" to { text = plain(cash) },
            )
            presets.forEach { (label, act) ->
                val on = if (selling) held > 0 else label != "Max" || cash >= 0.5
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).background(Wk.Field).alpha(if (on) 1f else 0.5f).tap(enabled = on && !busy) { share = null; act() }, contentAlignment = Alignment.Center) {
                    T(label, 16, weight = 600)
                }
            }
        }
        Numpad(Modifier.padding(top = 6.dp)) { k ->
            if (busy) return@Numpad
            val from = if (share != null) "" else text
            share = null
            text = when (k) {
                "del" -> from.dropLast(1)
                "." -> if ('.' in from) from else if (from.isEmpty()) "0." else "$from."
                else -> { val next = if (from == "0") k else from + k; if (next.substringAfter('.', "").length > 2 || next.substringBefore('.').length > 7) from else next }
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            vm.wallet == null -> Btn(if (vm.connecting) "Opening wallet" else "Sign in", Modifier.fillMaxWidth().height(64.dp), height = 64.dp, enabled = !vm.connecting) { vm.signIn(host) {} }
            short && !selling -> Btn("Add cash", Modifier.fillMaxWidth(), height = 64.dp, icon = "plus") { nav.go("receive") }
            else -> Slide(
                if (selling) "Slide to sell" else "Slide to buy", Modifier.fillMaxWidth(), tint = tint, ink = if (selling) Color.White else Wk.UpInk,
                enabled = q != null && valid && !short, busy = busy, busyLabel = if (vm.confirming) "Confirming on Solana" else "Confirm in wallet",
            ) {
                val use = q ?: return@Slide
                busy = true
                vm.draft = draft
                vm.execute(host, draft, use) { how ->
                    busy = false
                    when (how) { Outcome.Sent -> nav.replace("done"); Outcome.Failed -> nav.replace("fail"); Outcome.Declined -> Unit }
                }
            }
        }
    }
}

/** How the order ended. It only says Bought or Sold once Solana has confirmed the swap. */
@Composable
fun DoneScreen(vm: MainViewModel, nav: Nav) {
    val t = vm.lastTrade
    if (t == null) { LaunchedEffect(Unit) { nav.home() }; return }
    LaunchedEffect(t.sig) { while (vm.lastTrade?.status == "pending") { delay(4_000); vm.recheck() } }
    val state = when (t.status) { "confirmed" -> HaloState.Success; "pending" -> HaloState.Working; else -> HaloState.Failure }
    TradeFrame(onClose = { nav.back() }) {
        Spacer(Modifier.weight(1f))
        Halo(state, Modifier.align(Alignment.CenterHorizontally)) { Logo(t.logo, t.symbol, 84.dp, badge = false) }
        T(
            when (state) { HaloState.Success -> (if (t.sell) "Sold " else "Bought ") + "${fmtAmount(t.tokens)} ${t.symbol}"; HaloState.Working -> "Sent"; HaloState.Failure -> "Not confirmed" },
            24, Modifier.padding(top = 46.dp).fillMaxWidth(), weight = 700, track = -0.01f, align = TextAlign.Center, maxLines = 2,
        )
        T(
            when (state) { HaloState.Success -> fmtUsd(t.usd); HaloState.Working -> "Solana is confirming it"; HaloState.Failure -> if (t.status == "failed") "The swap failed on chain" else "Solana never confirmed this swap" },
            15, Modifier.padding(top = 6.dp).fillMaxWidth(), color = Wk.Dim, align = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Receipt", Modifier.weight(1f), tone = Tone.Secondary) { nav.go("receipt/${t.sig}") }
            Btn("Done", Modifier.weight(1f)) { nav.back() }
        }
    }
}

/** It did not leave the wallet. Say why in one plain line, and offer the way back. */
@Composable
fun FailScreen(vm: MainViewModel, nav: Nav) {
    val d = vm.draft
    TradeFrame(onClose = { nav.back() }) {
        Spacer(Modifier.weight(1f))
        Halo(HaloState.Failure, Modifier.align(Alignment.CenterHorizontally)) { if (d != null) Logo(d.token.logo, d.token.symbol, 84.dp, badge = false) }
        T("Not sent", 24, Modifier.padding(top = 46.dp).fillMaxWidth(), weight = 700, track = -0.01f, align = TextAlign.Center)
        T(vm.lastError ?: "Nothing left your wallet", 15, Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp).fillMaxWidth(), color = Wk.Dim, align = TextAlign.Center, maxLines = 3)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Close", Modifier.weight(1f), tone = Tone.Secondary) { nav.back() }
            Btn("Try again", Modifier.weight(1f)) { if (d != null) nav.replace((if (d.sell) "sell/" else "buy/") + d.token.mint) else nav.back() }
        }
    }
}
