package com.wick.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectButtonVariant
import com.wick.LocalHost
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.PayRecord
import com.wick.TradeRecord
import com.wick.WickWidget
import com.wick.data.SOL_MINT
import com.wick.data.Token
import com.wick.data.USDC_MINT
import com.wick.data.fmtAmount
import com.wick.data.fmtPrice
import com.wick.data.fmtUsd
import com.wick.data.shortKey
import com.wick.ui.Attribution
import com.wick.ui.Avatar
import com.wick.ui.Btn
import com.wick.ui.Card
import com.wick.ui.Change
import com.wick.ui.Empty
import com.wick.ui.Ic
import com.wick.ui.IconBtn
import com.wick.ui.KV
import com.wick.ui.Logo
import com.wick.ui.Money
import com.wick.ui.Screen
import com.wick.ui.T
import com.wick.ui.TabBar
import com.wick.ui.Tone
import com.wick.ui.TopBar
import com.wick.ui.Wk
import com.wick.ui.press
import com.wick.ui.tap
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun copyText(ctx: Context, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Wick", text))
}

private val ALLOC = listOf(Wk.Accent, Wk.Up, Wk.Gold, Wk.AccentText, Wk.Dn, Wk.Soft)

/** What the wallet is made of, as one strip. */
@Composable
private fun Allocation(parts: List<Double>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val shown = parts.filter { it > 0 }.sortedDescending().let { all -> val t = all.sum(); all.filter { it / t > 0.012 } }
        if (shown.isEmpty()) { drawRoundRect(Wk.Raised, cornerRadius = CornerRadius(size.height / 2)); return@Canvas }
        val gap = 3.dp.toPx()
        val usable = size.width - gap * (shown.size - 1)
        var x = 0f
        shown.forEachIndexed { i, p ->
            val w = (p / shown.sum() * usable).toFloat()
            drawRoundRect(ALLOC[i % ALLOC.size], Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2))
            x += w + gap
        }
    }
}

/** One thing the wallet holds: what and how much on the left, what it is worth on the right. */
@Composable
private fun HoldingRow(logo: String?, symbol: String, title: String, sub: String, usd: Double, change: Double?, badge: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(68.dp).press(onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(logo, symbol, 44.dp, badge = badge)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { T(title, 17, weight = 600, maxLines = 1); T(sub, 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1) }
        Column(horizontalAlignment = Alignment.End) {
            T(fmtUsd(usd), 17, weight = 600, maxLines = 1)
            if (change != null) Change(change, 14, Modifier.padding(top = 2.dp))
        }
    }
}

/** Everything the connected wallet holds, priced by Coingecko. */
@Composable
fun WalletScreen(vm: MainViewModel, nav: Nav) {
    val host = LocalHost.current
    val ctx = LocalContext.current
    LaunchedEffect(vm.wallet) { vm.refreshWallet() }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1_400); copied = false } }
    val key = vm.wallet
    Screen {
        if (key == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.Center) {
                Avatar(64.dp)
                T("Your wallet,", 34, Modifier.padding(top = 18.dp), weight = 700, track = -0.02f, line = 40)
                T("one tap away.", 34, weight = 700, track = -0.02f, line = 40, color = Wk.Dim)
                // The one control that starts the wallet: Seeker Connect's own button. It connects and signs in with one prompt.
                SeekerConnectButton(
                    onClick = { vm.signIn(host) },
                    modifier = Modifier.padding(top = 28.dp).fillMaxWidth().height(56.dp),
                    variant = SeekerConnectButtonVariant.SIGN_IN, enabled = !vm.connecting, darkTheme = true,
                )
                Box(Modifier.height(40.dp), contentAlignment = Alignment.CenterStart) { vm.connectError?.let { T(it, 14, weight = 500, color = Wk.Red, maxLines = 2) } }
            }
        } else {
            val info = vm.walletInfo
            val holdings = info?.holdings.orEmpty().filter { it.mint != USDC_MINT }
            val was = holdings.sumOf { it.usd / (1 + it.change24h / 100) }
            val now = holdings.sumOf { it.usd }
            val dayUsd = now - was
            val dayPct = if (info != null && info.totalUsd - dayUsd > 0.01) dayUsd / (info.totalUsd - dayUsd) * 100 else 0.0
            LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 124.dp)) {
                item(key = "head") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 8.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.tap { copyText(ctx, key); copied = true }, verticalAlignment = Alignment.CenterVertically) {
                                // A .skr name reads better than an address, when the wallet has one.
                                T(if (copied) "Copied" else vm.skrName ?: shortKey(key), 17, weight = 600, maxLines = 1)
                                Spacer(Modifier.width(6.dp))
                                Ic(if (copied) "check" else "copy", 13.dp, color = Wk.Dim, stroke = 2.2f)
                            }
                            // Signed in: the server checked this wallet's signature, and whether it holds a Seeker Genesis Token.
                            Row(Modifier.padding(top = 2.dp).tap(enabled = !vm.verified && !vm.connecting) { vm.signIn(host) }, verticalAlignment = Alignment.CenterVertically) {
                                if (vm.verified) { Box(Modifier.size(14.dp).clip(CircleShape).background(Wk.Up), contentAlignment = Alignment.Center) { Ic("check", 9.dp, color = Wk.UpInk, stroke = 3.6f) }; Spacer(Modifier.width(5.dp)) }
                                T(
                                    if (vm.verified && vm.seeker) "Seeker owner" else if (vm.verified) "Verified" else if (vm.connecting) "Opening wallet" else "Sign in",
                                    13, weight = 500, color = if (vm.verified) Wk.Dim else Wk.AccentText, maxLines = 1,
                                )
                            }
                        }
                        IconBtn("grid", iconSize = 21.dp) { WickWidget.pin(ctx) }
                        IconBtn("list", iconSize = 21.dp) { nav.go("activity") }
                        IconBtn("out", iconSize = 21.dp) { vm.disconnect() }
                    }
                }
                item(key = "total") {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp)) {
                        Money(info?.totalUsd, 40)
                        Row(Modifier.padding(top = 4.dp).height(22.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            when {
                                info == null -> T("Reading your wallet", 15, weight = 500, color = Wk.Dim)
                                info.totalUsd <= 0 -> T("Empty for now", 15, weight = 500, color = Wk.Dim)
                                else -> {
                                    T((if (dayUsd >= 0) "+" else "-") + fmtUsd(Math.abs(dayUsd)), 15, weight = 500, color = Wk.tone(dayUsd))
                                    Spacer(Modifier.width(8.dp)); Change(dayPct, 15); Spacer(Modifier.width(6.dp)); T("24h", 15, weight = 500, color = Wk.Dim)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Attribution()
                        }
                        Allocation(listOfNotNull(info?.usdc?.usd, info?.sol?.usd) + holdings.map { it.usd }, Modifier.padding(top = 18.dp).fillMaxWidth().height(8.dp))
                        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Btn("Add cash", Modifier.weight(1f), height = 52.dp) { nav.go("receive") }
                            // Pay starts at the camera: a bank's QR code is what gets paid.
                            Btn("Pay", Modifier.weight(1f), tone = Tone.Secondary, height = 52.dp, icon = "scan") { nav.go("scan") }
                            Btn("Trade", Modifier.weight(1f), tone = Tone.Secondary, height = 52.dp) { nav.tab("markets") }
                        }
                    }
                }
                item(key = "title") { T("Holdings", 17, Modifier.padding(start = 16.dp, top = 26.dp, bottom = 6.dp), weight = 600) }
                item(key = "usdc") { HoldingRow(USDC_LOGO, "U", "Cash", "USDC", info?.usdc?.usd ?: 0.0, null) { nav.go("receive") } }
                item(key = "sol") { HoldingRow(SOL_LOGO, "S", "SOL", fmtAmount(info?.sol?.amount ?: 0.0), info?.sol?.usd ?: 0.0, null, badge = false) { nav.go("token/$SOL_MINT") } }
                items(holdings, key = { it.mint }) { h ->
                    HoldingRow(h.logo, h.symbol, h.symbol, fmtAmount(h.amount), h.usd, h.change24h) {
                        vm.remember(vm.known[h.mint] ?: Token(h.mint, h.symbol, h.name, h.logo, h.price, h.change24h))
                        nav.go("token/${h.mint}")
                    }
                }
            }
        }
        TabBar("wallet", onTab = nav::tab)
    }
}

private fun stamp(ts: Long, pattern: String = "MMM d, HH:mm") = SimpleDateFormat(pattern, Locale.US).format(Date(ts))

@Composable
private fun TradeRow(t: TradeRecord, onClick: () -> Unit) {
    val bad = t.status == "failed" || t.status == "dropped"
    Row(Modifier.fillMaxWidth().height(68.dp).press(onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(t.logo, t.symbol, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T((if (t.sell) "Sold " else "Bought ") + t.symbol, 17, weight = 600, maxLines = 1)
            T(when (t.status) { "pending" -> "Pending"; "failed" -> "Failed"; "dropped" -> "Not confirmed"; else -> stamp(t.ts) }, 14, Modifier.padding(top = 2.dp), color = if (bad) Wk.Red else Wk.Dim)
        }
        Column(horizontalAlignment = Alignment.End) {
            T((if (t.sell) "-" else "+") + fmtAmount(t.tokens), 17, weight = 600, color = if (bad) Wk.Faint else if (t.sell) Wk.Dn else Wk.Up, maxLines = 1)
            T(fmtUsd(t.usd), 14, Modifier.padding(top = 2.dp), color = Wk.Dim)
        }
    }
}

/** Every swap and payment sent from this phone, newest first. */
@Composable
fun ActivityScreen(vm: MainViewModel, nav: Nav) {
    LaunchedEffect(Unit) { vm.recheck(); vm.recheckPays() }
    val rows: List<Any> = (vm.trades.map { it.ts to it as Any } + vm.pays.map { it.ts to it as Any }).sortedByDescending { it.first }.map { it.second }
    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(left = { IconBtn("back", iconSize = 24.dp) { nav.back() } }, title = "Activity")
            if (rows.isEmpty()) Empty("No trades yet", Modifier.padding(top = 80.dp), action = "Find a token") { nav.home() }
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp)) {
                items(rows, key = { if (it is PayRecord) it.orderId else (it as TradeRecord).sig }) { r ->
                    if (r is PayRecord) PayRow(r) { nav.go("paid/${r.orderId}") } else { val t = r as TradeRecord; TradeRow(t) { nav.go("receipt/${t.sig}") } }
                }
            }
        }
    }
}

/** One swap, with the signature to check it on chain. */
@Composable
fun ReceiptScreen(vm: MainViewModel, nav: Nav, sig: String) {
    val t = vm.trades.firstOrNull { it.sig == sig }
    if (t == null) { LaunchedEffect(Unit) { nav.back() }; return }
    val ctx = LocalContext.current
    val url = "https://solscan.io/tx/${t.sig}"
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(sig) { vm.recheck() }
    val bad = t.status == "failed" || t.status == "dropped"
    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar(left = { IconBtn("back", iconSize = 24.dp) { nav.back() } }, right = { IconBtn("share", iconSize = 21.dp) { nav.share(url) } }, title = "Receipt")
            Column(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Logo(t.logo, t.symbol, 64.dp)
                val big = (if (t.sell) "-" else "+") + fmtAmount(t.tokens)
                T(big, if (big.length > 10) 34 else 40, Modifier.padding(top = 16.dp), weight = 700, track = -0.02f, line = 46, maxLines = 1, color = if (bad) Wk.Faint else Wk.Text)
                T(t.symbol, 17, weight = 500, color = Wk.Dim, maxLines = 1)
            }
            Card(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp).fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    KV("Status", if (t.status == "dropped") "Not confirmed" else t.status.replaceFirstChar { it.uppercase() }, color = if (bad) Wk.Red else if (t.status == "confirmed") Wk.Up else Wk.Text)
                    KV(if (t.sell) "Received" else "Paid", "${fmtAmount(t.usd)} USDC")
                    KV("Price", fmtPrice(t.price))
                    KV("Route", t.route)
                    KV("Time", stamp(t.ts, "MMM d yyyy, HH:mm"))
                    KV("Signature", shortKey(t.sig), last = true, mono = true)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (copied) "Copied" else "Copy", Modifier.weight(1f), tone = Tone.Secondary, icon = if (copied) "check" else "copy") { copyText(ctx, t.sig); copied = true }
                Btn("Solscan", Modifier.weight(1f), icon = "ext") { nav.open(url) }
            }
        }
    }
}

@Composable
private fun Qr(text: String, modifier: Modifier = Modifier) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0)) }
    Canvas(modifier) {
        val n = m.width
        val cell = size.width / n
        for (y in 0 until n) for (x in 0 until n) if (m.get(x, y)) drawRoundRect(Wk.Ink, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f), CornerRadius(cell * 0.28f))
    }
}

/** Add cash: the address to send USDC or SOL to. */
@Composable
fun ReceiveScreen(vm: MainViewModel, nav: Nav) {
    val key = vm.wallet
    val ctx = LocalContext.current
    val host = LocalHost.current
    var copied by remember { mutableStateOf(false) }
    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(left = { IconBtn("x") { nav.back() } }, title = "Add cash")
            Spacer(Modifier.weight(1f))
            if (key == null) {
                Avatar(64.dp)
                T("Sign in first", 28, Modifier.padding(top = 18.dp), weight = 700, track = -0.02f)
                Btn(if (vm.connecting) "Opening wallet" else "Sign in", Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp).fillMaxWidth(), enabled = !vm.connecting) { vm.signIn(host) {} }
            } else {
                Box(Modifier.padding(horizontal = 56.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(20.dp)) { Qr(key, Modifier.fillMaxSize()) }
                Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(USDC_LOGO, "U", 22.dp, badge = false); Spacer(Modifier.width(4.dp)); Logo(SOL_LOGO, "S", 22.dp, badge = false)
                    Spacer(Modifier.width(8.dp))
                    T("USDC or SOL on Solana", 15, weight = 600)
                }
                T(key.chunked(22).joinToString("\n"), 14, Modifier.padding(top = 12.dp), weight = 500, mono = true, align = TextAlign.Center, line = 21, color = Wk.Dim)
            }
            Spacer(Modifier.weight(1f))
            if (key != null) Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Share", Modifier.weight(1f), tone = Tone.Secondary, icon = "share") { nav.share(key) }
                Btn(if (copied) "Copied" else "Copy", Modifier.weight(1f), icon = if (copied) "check" else "copy") { copyText(ctx, key); copied = true }
            }
        }
    }
}
