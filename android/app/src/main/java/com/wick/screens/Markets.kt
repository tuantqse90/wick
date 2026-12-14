package com.wick.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.wick.LocalHost
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.data.SOL_MINT
import com.wick.data.Token
import com.wick.data.USDC_MINT
import com.wick.data.fmtAmount
import com.wick.data.fmtCap
import com.wick.data.fmtPct
import com.wick.data.fmtPrice
import com.wick.data.fmtUsd
import com.wick.ui.Attribution
import com.wick.ui.Btn
import com.wick.ui.Card
import com.wick.ui.Change
import com.wick.ui.Chip
import com.wick.ui.Duo
import com.wick.ui.Empty
import com.wick.ui.Ic
import com.wick.ui.Logo
import com.wick.ui.Mark
import com.wick.ui.Money
import com.wick.ui.Screen
import com.wick.ui.Scrim
import com.wick.ui.SectionTitle
import com.wick.ui.Sheet
import com.wick.ui.SkeletonRows
import com.wick.ui.Spark
import com.wick.ui.T
import com.wick.ui.TabBar
import com.wick.ui.Tabs
import com.wick.ui.Tone
import com.wick.ui.Wk
import com.wick.ui.drawDial
import com.wick.ui.press
import com.wick.ui.tap
import kotlinx.coroutines.delay

private val BAND_NAMES = listOf("Majors", "Mid", "Tail", "Deep")
private val BAND_RANGES = listOf("Over \$100M", "\$10M to \$100M", "\$1M to \$10M", "Under \$1M")
private val SORTS = listOf("Gainers", "Losers", "Volume", "Cap", "New")

/** One token in a list: logo, ticker and size on the left, price and the day's move on the right. */
@Composable
fun TokenRow(t: Token, caption: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(68.dp).press(onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(t.logo, t.symbol, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(t.symbol, 17, weight = 600, maxLines = 1)
            T(caption ?: (t.marketCap ?: t.fdv)?.takeIf { it > 0 }?.let { fmtCap(it) + " MC" } ?: t.volume24h?.takeIf { it > 0 }?.let { fmtCap(it) + " vol" } ?: t.name, 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            T(fmtPrice(t.price), 17, weight = 600, maxLines = 1)
            Change(t.change24h, 14, Modifier.padding(top = 2.dp))
        }
    }
}

/** A mover as a small card: who it is, the day's line, and how far it went. */
@Composable
fun MoverCard(t: Token, onClick: () -> Unit) {
    Card(Modifier.width(156.dp), radius = 16.dp, onClick = onClick) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(t.logo, t.symbol, 28.dp, ground = Wk.Surface)
                Spacer(Modifier.width(8.dp))
                T(t.symbol, 15, Modifier.weight(1f), weight = 600, maxLines = 1)
                (t.marketCap ?: t.fdv)?.let { T(fmtCap(it), 13, color = Wk.Dim, maxLines = 1) }
            }
            Spark(t.spark, Modifier.padding(top = 12.dp).fillMaxWidth().height(26.dp))
            T(fmtPct(t.change24h), 22, Modifier.padding(top = 8.dp), weight = 700, color = Wk.tone(t.change24h), maxLines = 1)
        }
    }
}

/** The money ready to trade, and what else the wallet holds, in one frame at the top of Home. */
@Composable
private fun CashCard(vm: MainViewModel, nav: Nav) {
    val host = LocalHost.current
    val info = vm.walletInfo
    val signedIn = vm.wallet != null
    val cash = info?.usdc?.usd
    Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Cash", 14, weight = 500, color = Wk.Dim)
                    Money(if (signedIn) cash else null, 32, Modifier.padding(top = 4.dp))
                    T(
                        when { !signedIn -> "Sign in to trade"; info == null -> "Reading your wallet"; (cash ?: 0.0) >= 1 -> "Ready to trade"; else -> "Add USDC to start trading" },
                        14, Modifier.padding(top = 4.dp), color = Wk.Dim, maxLines = 1,
                    )
                }
                Spacer(Modifier.width(12.dp))
                if (signedIn) Btn("Add cash", Modifier.width(128.dp), height = 48.dp) { nav.go("receive") }
                else Btn(if (vm.connecting) "Opening" else "Sign in", Modifier.width(128.dp), height = 48.dp, enabled = !vm.connecting) { vm.signIn(host) }
            }
            if (signedIn && info != null) {
                val tokens = info.holdings.filter { it.mint != USDC_MINT }
                Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(1.dp).background(Wk.Hair))
                CashLine(SOL_LOGO, "S", "SOL", fmtAmount(info.sol.amount), fmtUsd(info.sol.usd), badge = false) { nav.go("token/$SOL_MINT") }
                if (tokens.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Wk.Hair))
                    val top = tokens.maxBy { it.usd }
                    CashLine(top.logo, top.symbol, "Tokens", if (tokens.size == 1) top.symbol else "${tokens.size} tokens", fmtUsd(tokens.sumOf { it.usd })) { nav.tab("wallet") }
                }
            }
            vm.connectError?.let { if (!signedIn) T(it, 13, Modifier.padding(top = 10.dp), weight = 500, color = Wk.Red, maxLines = 2) }
        }
    }
}

@Composable
private fun CashLine(logo: String?, letter: String, title: String, sub: String, value: String, badge: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().tap(onClick = onClick).padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(logo, letter, 36.dp, badge = badge, ground = Wk.Surface)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { T(title, 16, weight = 600); T(sub, 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1) }
        T(value, 16, weight = 600, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Ic("chev", 14.dp, color = Wk.Faint, stroke = 2.6f)
    }
}

/** Home. Cash on top, the day's movers, then the market cut into four bands from the majors down the long tail. */
@Composable
fun MarketsScreen(vm: MainViewModel, nav: Nav) {
    // Keep prices fresh while this screen is open.
    LaunchedEffect(Unit) { while (true) { vm.loadBands(); delay(45_000) } }
    LaunchedEffect(vm.wallet) { vm.refreshWallet() }
    var alertsOpen by remember { mutableStateOf(false) }
    val band = vm.bands?.bands?.getOrNull(vm.band)
    val rows = band?.tokens.orEmpty().let { list ->
        when (vm.sort) {
            1 -> list.sortedBy { it.change24h }
            2 -> list.sortedByDescending { it.volume24h ?: 0.0 }
            3 -> list.sortedByDescending { it.marketCap ?: 0.0 }
            4 -> list.sortedBy { it.ageHours ?: Double.MAX_VALUE }
            else -> list.sortedByDescending { it.change24h }
        }
    }
    val movers = vm.bands?.bands?.firstOrNull { it.id == "tail" }?.tokens.orEmpty().sortedByDescending { it.change24h }.take(8)
    val reached = vm.alerts.count { it.firedAt != null }

    Screen {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 124.dp)) {
            item(key = "head") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                    Mark(26.dp)
                    Spacer(Modifier.width(9.dp))
                    T("Wick", 21, weight = 700, track = -0.02f)
                    Spacer(Modifier.weight(1f))
                    // SKR, the Solana Mobile token, one tap away.
                    vm.skr?.let { skr ->
                        Row(
                            Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(Wk.Surface).border(1.dp, Wk.Line, RoundedCornerShape(16.dp)).tap { nav.token(skr) }.padding(start = 6.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Logo(skr.logo, skr.symbol, 20.dp, badge = false)
                            Spacer(Modifier.width(6.dp))
                            T("SKR", 13, weight = 600, color = Wk.Dim)
                            Spacer(Modifier.width(6.dp))
                            Change(skr.change24h, 13, weight = 600)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Wk.Surface).border(1.dp, Wk.Line, CircleShape).tap { alertsOpen = true }, contentAlignment = Alignment.Center) { Ic("bell", 17.dp, stroke = 2.1f) }
                        if (reached > 0) Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-5).dp).heightIn(min = 16.dp).widthIn(min = 16.dp).clip(CircleShape).background(Wk.Dn).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            T(if (reached > 9) "9+" else "$reached", 10, weight = 700, color = Color.White, line = 12)
                        }
                    }
                }
            }
            item(key = "cash") { Box(Modifier.padding(top = 20.dp)) { CashCard(vm, nav) } }
            if (movers.isNotEmpty()) item(key = "movers") {
                Column(Modifier.padding(top = 26.dp)) {
                    SectionTitle("Tail movers", icon = "bulb", action = "See all") { vm.band = 2; vm.sort = 0 }
                    LazyRow(Modifier.padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(movers, key = { it.mint }) { t -> MoverCard(t) { nav.token(t) } }
                    }
                }
            }
            item(key = "tabs") { Tabs(BAND_NAMES, vm.band, Modifier.padding(top = 22.dp)) { vm.band = it } }
            item(key = "chips") {
                Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SORTS.forEachIndexed { i, s -> Chip(s, vm.sort == i) { vm.sort = i } }
                }
            }
            item(key = "band") {
                // Where this band sits on the long tail, and whose numbers these are.
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(Wk.Surface).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(54.dp, 20.dp)) { drawDial(vm.band, 18) }
                    Spacer(Modifier.width(10.dp))
                    Duo(BAND_RANGES[vm.band], "", 14, Modifier.weight(1f), weight = 600, firstColor = Wk.AccentText, maxLines = 1)
                    Attribution()
                }
            }
            when {
                rows.isNotEmpty() -> items(rows, key = { it.mint }) { t -> TokenRow(t) { nav.token(t) } }
                vm.bandsError != null -> item { Empty("No connection", action = "Try again") { vm.loadBands() } }
                else -> item { SkeletonRows(6) }
            }
        }
        TabBar("markets", onTab = nav::tab)
        if (alertsOpen) {
            Scrim { alertsOpen = false }
            Sheet {
                Row(Modifier.padding(top = 18.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T("Alerts", 22, weight = 700, track = -0.02f)
                    Spacer(Modifier.weight(1f))
                    Attribution()
                }
                if (vm.alerts.isEmpty()) Empty("No alerts yet")
                else Column(Modifier.padding(top = 6.dp).heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    vm.alerts.forEach { a ->
                        Row(Modifier.fillMaxWidth().height(64.dp).tap { alertsOpen = false; nav.go("token/${a.mint}") }, verticalAlignment = Alignment.CenterVertically) {
                            Logo(a.logo, a.symbol, 40.dp, ground = Wk.Sheet)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                T(a.symbol, 16, weight = 600, maxLines = 1)
                                T((if (a.above) "Above " else "Below ") + fmtPrice(a.target), 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1)
                            }
                            T(if (a.firedAt != null) "Reached" else "Waiting", 14, weight = 600, color = if (a.firedAt != null) Wk.Up else Wk.Dim)
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Wk.Raised).tap { vm.removeAlert(a) }, contentAlignment = Alignment.Center) { Ic("x", 14.dp, color = Wk.Dim, stroke = 2.4f) }
                        }
                    }
                }
                Btn("Done", Modifier.padding(top = 8.dp).fillMaxWidth(), tone = Tone.Secondary) { alertsOpen = false }
            }
        }
    }
}
