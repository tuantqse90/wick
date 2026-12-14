package com.wick.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wick.BuildConfig
import com.wick.LocalHost
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.Outcome
import com.wick.PayRecord
import com.wick.data.PayIdentity
import com.wick.data.PayQuote
import com.wick.data.SignedOut
import com.wick.data.WHOLE
import com.wick.data.fmtAmount
import com.wick.data.fmtFiat
import com.wick.data.fmtUsd
import com.wick.ui.Attribution
import com.wick.ui.Btn
import com.wick.ui.Halo
import com.wick.ui.HaloState
import com.wick.ui.Ic
import com.wick.ui.Logo
import com.wick.ui.Numpad
import com.wick.ui.Slide
import com.wick.ui.T
import com.wick.ui.Tone
import com.wick.ui.Wk
import com.wick.ui.tap
import com.wick.ui.textStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** The flag of a country code, drawn by the system. */
private fun flag(country: String): String =
    if (country.length == 2 && country.all { it in 'A'..'Z' }) country.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else ""

/** Who is being paid, as a disc: the flag of the country the money lands in. */
@Composable
fun PayeeDisc(country: String, size: Dp, ground: Color = Wk.Field) {
    Box(Modifier.size(size).clip(CircleShape).background(ground).border(1.dp, Wk.Line, CircleShape), contentAlignment = Alignment.Center) {
        val f = flag(country)
        if (f.isEmpty()) Ic("wallet", size * 0.46f, color = Wk.Dim) else T(f, (size.value * 0.5f).toInt())
    }
}

/** Amounts people reach for, in the money of the code. */
private val PRESETS = mapOf(
    "VND" to listOf(20_000.0, 50_000.0, 100_000.0, 200_000.0), "IDR" to listOf(20_000.0, 50_000.0, 100_000.0, 200_000.0),
    "PHP" to listOf(100.0, 200.0, 500.0, 1_000.0), "THB" to listOf(50.0, 100.0, 200.0, 500.0),
    "BRL" to listOf(10.0, 20.0, 50.0, 100.0), "PEN" to listOf(10.0, 20.0, 50.0, 100.0), "BOB" to listOf(10.0, 20.0, 50.0, 100.0),
    "ARS" to listOf(2_000.0, 5_000.0, 10_000.0, 20_000.0), "COP" to listOf(5_000.0, 10_000.0, 20_000.0, 50_000.0),
)
/** For a currency not in the list: about one, two, five and ten dollars, rounded to one leading digit. */
private fun presetsFor(currency: String, rate: Double): List<Double> = PRESETS[currency] ?: listOf(1.0, 2.0, 5.0, 10.0).map {
    val v = it * rate
    val unit = Math.pow(10.0, Math.floor(Math.log10(v.coerceAtLeast(1.0))))
    Math.round(v / unit) * unit
}
private fun short(v: Double): String = when {
    v >= 1e6 -> plain(v / 1e6) + "M"
    v >= 1e3 -> plain(v / 1e3) + "K"
    else -> plain(v)
}
/** What was typed, with the thousands grouped: 50000 reads 50,000. */
private fun grouped(text: String): String {
    if (text.isEmpty()) return "0"
    val whole = text.substringBefore('.')
    return String.format("%,d", whole.toLongOrNull() ?: 0L) + if ('.' in text) "." + text.substringAfter('.') else ""
}

/**
 * Pay a local QR code with USDC. The camera read a bank code; Gaian names the price in USDC and holds it for two minutes;
 * a slide hands the transfer to the wallet. The first payment from a wallet goes through Gaian's identity check once.
 */
@Composable
fun PayScreen(vm: MainViewModel, nav: Nav) {
    val target = vm.payTarget
    if (target == null) { LaunchedEffect(Unit) { nav.back() }; return }
    val code = target.code
    val host = LocalHost.current
    LaunchedEffect(Unit) { vm.refreshWallet() }
    val whole = code.currency in WHOLE
    // A code can fix the amount. Then there is nothing to type.
    val fixed = code.amount?.takeIf { it > 0 }
    var text by rememberSaveable { mutableStateOf(fixed?.let { plain(it) } ?: "") }
    var quote by remember { mutableStateOf<PayQuote?>(null) }
    var gate by remember { mutableStateOf<PayIdentity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Coming back from the identity check asks for the quote again.
    var round by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { round++ }

    val amount = text.toDoubleOrNull() ?: 0.0
    val signedIn = vm.wallet != null && vm.session != null
    val cash = vm.usdcBalance
    val q = quote
    val usdc = q?.usdc ?: if (code.rate > 0) amount / code.rate else 0.0
    val demo = BuildConfig.ALLOW_UNFUNDED && cash < 1.0
    val short = signedIn && vm.walletInfo != null && !demo && gate == null && usdc > cash + 0.000001
    val valid = amount > 0

    LaunchedEffect(amount, signedIn, round) {
        quote = null; error = null
        if (!signedIn) gate = null
        if (!valid || !signedIn) return@LaunchedEffect
        delay(400)
        while (true) {
            if (!busy) try {
                val r = vm.quotePay(target, amount)
                gate = r.identity
                quote = r.takeIf { it.quoteId != null }
                error = null
            } catch (e: CancellationException) { throw e } catch (e: SignedOut) { return@LaunchedEffect } catch (e: Exception) { if (quote == null) error = e.message ?: "No quote" }
            // A quote holds for two minutes. Asking again well inside that keeps the one on screen good to use.
            delay(if (gate != null) 8_000 else 45_000)
        }
    }
    val g = gate

    TradeFrame(onClose = { if (!busy) nav.back() }) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            PayeeDisc(code.country, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(code.name ?: "Account ${code.account.takeLast(4)}", 18, weight = 700, maxLines = 1)
                T(code.bank ?: listOfNotNull(code.scheme, code.city?.lowercase()?.replaceFirstChar { it.uppercase() }).joinToString(", ").ifEmpty { code.provider }, 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                T(code.currency, 18, weight = 600, maxLines = 1)
                T(code.account.takeLast(4).let { if (it.isEmpty()) code.scheme ?: code.country else "••$it" }, 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1)
            }
        }
        Row(Modifier.padding(top = 18.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
                T("Pay", 17, weight = 700, color = Wk.AccentText)
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(Wk.Accent))
            }
            T("with Gaian", 13, Modifier.padding(start = 10.dp, bottom = 7.dp), weight = 500, color = Wk.Faint)
            Spacer(Modifier.weight(1f))
            // The market rate under the amount is Coingecko's.
            if (code.market != null) Attribution()
        }
        Spacer(Modifier.weight(1f))
        val big = grouped(text)
        val size = if (big.length > 9) 44 else if (big.length > 7) 52 else 64
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(color = if (text.isEmpty()) Wk.Faint else if (short) Wk.Dn else Wk.Text)) { append(big) }
                withStyle(SpanStyle(color = Wk.Faint, fontSize = (size * 0.36f).sp, fontWeight = FontWeight.W600, letterSpacing = 0.sp)) { append(" " + code.currency) }
            },
            Modifier.fillMaxWidth(), textStyle(size, 700, track = -0.03f, line = 70, align = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (short) T("You have ${fmtUsd(cash)} in USDC", 15, Modifier.padding(top = 6.dp).fillMaxWidth(), weight = 600, color = Wk.Dn, align = TextAlign.Center, maxLines = 1)
        else T("≈ ${if (usdc > 0) fmtAmount(usdc) else "0"} USDC", 15, Modifier.padding(top = 6.dp).fillMaxWidth(), color = Wk.Dim, align = TextAlign.Center, maxLines = 1)
        // Gaian's rate, and next to it what the open market pays, so the cost of paying this way is in plain sight.
        val rate = q?.rate?.takeIf { it > 0 } ?: code.rate
        T(
            "1 USDC = ${fmtFiat(rate, code.currency)} ${code.currency}" + (code.market?.let { ", market ${fmtFiat(it, code.currency)}" } ?: ""),
            13, Modifier.padding(top = 4.dp).fillMaxWidth(), align = TextAlign.Center, maxLines = 1, color = if (q != null) Wk.Dim else Wk.Faint,
        )
        T(
            when {
                error != null -> error!!
                g != null -> if (g.url != null) "One identity check, then pay" else "Your identity is in review"
                valid && signedIn && q == null -> "Getting a quote"
                else -> " "
            },
            13, Modifier.padding(top = 2.dp).fillMaxWidth(), align = TextAlign.Center, maxLines = 1,
            color = if (error != null) Wk.Dn else if (g != null) Wk.AccentText else Wk.Faint,
        )
        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp)).background(Wk.Field).border(1.dp, Wk.Line, RoundedCornerShape(16.dp)).tap { if (!busy) nav.go("receive") }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(USDC_LOGO, "U", 30.dp, badge = false)
            Spacer(Modifier.width(10.dp))
            T("Pay with USDC", 16, weight = 600)
            Spacer(Modifier.width(6.dp))
            Ic("chevdown", 14.dp, color = Wk.Dim, stroke = 2.6f)
            Spacer(Modifier.weight(1f))
            T(fmtUsd(cash), 15, color = Wk.Dim, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        val locked = fixed != null || busy
        Row(Modifier.fillMaxWidth().alpha(if (fixed != null) 0.35f else 1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presetsFor(code.currency, code.rate).forEach { v ->
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).background(Wk.Field).tap(enabled = !locked) { text = plain(v) }, contentAlignment = Alignment.Center) {
                    T(short(v), 16, weight = 600)
                }
            }
        }
        Numpad(Modifier.padding(top = 6.dp).alpha(if (fixed != null) 0.35f else 1f)) { k ->
            if (locked) return@Numpad
            text = when (k) {
                "del" -> text.dropLast(1)
                "." -> if (whole || '.' in text) text else if (text.isEmpty()) "0." else "$text."
                else -> { val next = if (text == "0") k else text + k; if (next.substringAfter('.', "").length > 2 || next.substringBefore('.').length > 9) text else next }
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            !signedIn -> Btn(if (vm.connecting) "Opening wallet" else "Sign in", Modifier.fillMaxWidth().height(64.dp), height = 64.dp, enabled = !vm.connecting) { vm.signIn(host) {} }
            g != null && g.url != null -> Btn("Verify identity", Modifier.fillMaxWidth(), height = 64.dp, icon = "shield") { nav.open(g.url) }
            g != null -> Btn("In review", Modifier.fillMaxWidth(), height = 64.dp, enabled = false) {}
            short -> Btn("Add cash", Modifier.fillMaxWidth(), height = 64.dp, icon = "plus") { nav.go("receive") }
            else -> Slide("Slide to pay", Modifier.fillMaxWidth(), tint = Wk.Accent, ink = Color.White, enabled = q != null && valid, busy = busy, busyLabel = "Confirm in wallet") {
                val use = q ?: return@Slide
                busy = true
                vm.pay(host, target, use) { how, id ->
                    busy = false
                    when (how) {
                        Outcome.Sent -> nav.replace("paid/$id")
                        // The quote is spent or stale either way: say why and fetch a new one.
                        Outcome.Failed -> { error = vm.lastError; quote = null; round++ }
                        Outcome.Declined -> { quote = null; round++ }
                    }
                }
            }
        }
    }
}

private fun PayRecord.state(): HaloState = when (status) { "paid" -> HaloState.Success; "failed", "dropped" -> HaloState.Failure; else -> HaloState.Working }

/** How a payment ended. It only says Paid once Gaian reports the money reached the account. */
@Composable
fun PaidScreen(vm: MainViewModel, nav: Nav, orderId: String) {
    val p = vm.pays.firstOrNull { it.orderId == orderId }
    if (p == null) { LaunchedEffect(Unit) { nav.home() }; return }
    LaunchedEffect(orderId) { while (vm.pays.firstOrNull { it.orderId == orderId }?.state() == HaloState.Working) { delay(5_000); vm.recheckPays() } }
    val state = p.state()
    val money = "${fmtFiat(p.fiat, p.currency)} ${p.currency}"
    TradeFrame(onClose = { nav.back() }) {
        Spacer(Modifier.weight(1f))
        Halo(state, Modifier.align(Alignment.CenterHorizontally)) { PayeeDisc(p.country, 84.dp, ground = Wk.Surface) }
        T(
            when (state) { HaloState.Success -> "Paid $money"; HaloState.Working -> if (p.status == "received") "Paying out" else "Sent"; HaloState.Failure -> "Not paid" },
            24, Modifier.padding(top = 46.dp).fillMaxWidth(), weight = 700, track = -0.01f, align = TextAlign.Center, maxLines = 2,
        )
        T(
            when {
                state == HaloState.Success -> p.name ?: "${fmtAmount(p.usdc)} USDC"
                p.status == "received" -> "$money is on its way to the bank"
                state == HaloState.Working -> "Solana is confirming it"
                p.status == "dropped" -> "Solana never confirmed the transfer"
                else -> "Gaian could not complete this payment"
            },
            15, Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp).fillMaxWidth(), color = Wk.Dim, align = TextAlign.Center, maxLines = 2,
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Solscan", Modifier.weight(1f), tone = Tone.Secondary, icon = "ext") { nav.open("https://solscan.io/tx/${p.sig}") }
            Btn("Done", Modifier.weight(1f)) { nav.back() }
        }
    }
}

/** One payment in Activity. */
@Composable
fun PayRow(p: PayRecord, onClick: () -> Unit) {
    val bad = p.status == "failed" || p.status == "dropped"
    Row(Modifier.fillMaxWidth().height(68.dp).tap(onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        PayeeDisc(p.country, 44.dp, ground = Wk.Surface)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(p.name ?: "Payment", 17, weight = 600, maxLines = 1)
            T(when (p.status) { "paid" -> "Paid"; "failed" -> "Failed"; "dropped" -> "Not confirmed"; "received" -> "Paying out"; else -> "Pending" }, 14, Modifier.padding(top = 2.dp), color = if (bad) Wk.Red else Wk.Dim)
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            T("${fmtFiat(p.fiat, p.currency)} ${p.currency}", 17, weight = 600, color = if (bad) Wk.Faint else Wk.Text, maxLines = 1)
            T("${fmtAmount(p.usdc)} USDC", 14, Modifier.padding(top = 2.dp), color = Wk.Dim)
        }
    }
}
