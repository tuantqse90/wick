package com.wick.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectButtonVariant
import com.wick.LocalHost
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.attempt
import com.wick.data.Api
import com.wick.data.fmtPrice
import com.wick.ui.Attribution
import com.wick.ui.Btn
import com.wick.ui.Card
import com.wick.ui.Change
import com.wick.ui.Duo
import com.wick.ui.Logo
import com.wick.ui.Mark
import com.wick.ui.PriceChart
import com.wick.ui.Screen
import com.wick.ui.Spinner
import com.wick.ui.T
import com.wick.ui.Tone
import com.wick.ui.Wk
import kotlinx.coroutines.delay

/** First run. The long tail, live, and one way in. */
@Composable
fun WelcomeScreen(vm: MainViewModel, nav: Nav) {
    val host = LocalHost.current
    val tail = vm.bands?.bands?.firstOrNull { it.id == "tail" }?.tokens.orEmpty().sortedByDescending { it.change24h }.take(8)
    // The card walks through the day's biggest movers, each with its own chart.
    var at by remember { mutableIntStateOf(0) }
    val charts = remember { mutableStateMapOf<String, List<List<Double>>>() }
    val lead = tail.getOrNull(at % maxOf(1, minOf(4, tail.size)))
    LaunchedEffect(tail.size) { if (tail.isNotEmpty()) while (true) { delay(5_000); at += 1 } }
    LaunchedEffect(lead?.mint) { val m = lead?.mint ?: return@LaunchedEffect; if (m !in charts) attempt { Api.ohlcv(m, "15m") }?.let { charts[m] = it.candles.takeLast(64) } }

    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Mark(28.dp)
                Spacer(Modifier.width(10.dp))
                T("Wick", 22, weight = 700, track = -0.02f)
                Spacer(Modifier.weight(1f))
                Attribution()
            }
            Card(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth().weight(1f)) {
                Crossfade(lead, animationSpec = tween(350), label = "lead") { t ->
                    Column(Modifier.fillMaxSize()) {
                        if (t == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner(22.dp) }
                        else {
                            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Logo(t.logo, t.symbol, 44.dp, ground = Wk.Surface)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) { T(t.symbol, 20, weight = 700, maxLines = 1); T(t.name, 14, Modifier.padding(top = 2.dp), color = Wk.Dim, maxLines = 1) }
                                Column(horizontalAlignment = Alignment.End) { T(fmtPrice(t.price), 18, weight = 600, maxLines = 1); Change(t.change24h, 14, Modifier.padding(top = 2.dp)) }
                            }
                            PriceChart(charts[t.mint].orEmpty(), Modifier.padding(top = 8.dp).fillMaxWidth().weight(1f))
                        }
                    }
                }
            }
            LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(tail, key = { it.mint }) { t -> MoverCard(t) { at = tail.indexOf(t).coerceAtLeast(0) } }
            }
            Duo("Trade the\n", "long tail.", 44, Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp), track = -0.03f, line = 48)
            // The one control that starts the wallet: Seeker Connect's own button. It connects and signs in with one prompt.
            SeekerConnectButton(
                onClick = { vm.signIn(host) { ok -> if (ok) nav.home() } },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp).fillMaxWidth().height(56.dp),
                variant = SeekerConnectButtonVariant.SIGN_IN, enabled = !vm.connecting, darkTheme = true,
            )
            Btn("Look around", Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth(), tone = Tone.Secondary) { vm.skipWelcome(); nav.home() }
            Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) { vm.connectError?.let { T(it, 14, weight = 500, color = Wk.Red, maxLines = 1) } }
        }
    }
}
