package com.wick

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wick.data.Alerts
import com.wick.data.Api
import com.wick.data.SOL_MINT
import com.wick.data.USDC_MINT
import com.wick.data.fmtPct
import com.wick.data.fmtPrice
import com.wick.data.fmtUsd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable data class WidgetRow(val mint: String, val symbol: String, val value: String, val change: Double? = null)
/** What the widget shows: the wallet's value and biggest holdings, or trending tokens when no wallet is connected. */
@Serializable data class WidgetSnap(val wallet: Boolean = false, val total: String = "", val rows: List<WidgetRow> = emptyList())

private val SNAP = stringPreferencesKey("snap")
private val json = Json { ignoreUnknownKeys = true }
private val White = ColorProvider(Color(0xFFF3F3F7))
private val Dim = ColorProvider(Color(0xFF9B9BAD))
private val Up = ColorProvider(Color(0xFF2ECC6A))
private val Dn = ColorProvider(Color(0xFFF2552C))

class WickWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val snap = currentState<Preferences>()[SNAP]?.let { runCatching { json.decodeFromString<WidgetSnap>(it) }.getOrNull() }
            Body(context, snap)
        }
    }

    @Composable
    private fun Body(c: Context, snap: WidgetSnap?) {
        fun open(path: String) = actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("wick://$path"), c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg)).padding(horizontal = 16.dp, vertical = 14.dp).clickable(actionStartActivity(Intent(c, MainActivity::class.java)))) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_stat_wick), null, GlanceModifier.size(16.dp))
                Spacer(GlanceModifier.width(6.dp))
                Text("Wick", style = TextStyle(color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                Text(if (snap?.wallet == true) "Wallet" else "Trending", style = TextStyle(color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Medium))
            }
            if (snap == null) {
                Spacer(GlanceModifier.defaultWeight())
                Text("Open Wick", style = TextStyle(color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
            } else {
                if (snap.wallet) Text(snap.total, GlanceModifier.padding(top = 4.dp), style = TextStyle(color = White, fontSize = 28.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                snap.rows.forEach { r ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(open("token/${r.mint}")), verticalAlignment = Alignment.CenterVertically) {
                        Text(r.symbol, style = TextStyle(color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        Spacer(GlanceModifier.defaultWeight())
                        Text(r.value, style = TextStyle(color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        if (r.change != null) {
                            Spacer(GlanceModifier.width(8.dp))
                            Text(fmtPct(r.change), style = TextStyle(color = if (r.change >= 0) Up else Dn, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        }
                    }
                }
            }
            Text("Powered by Coingecko API", GlanceModifier.padding(top = 4.dp), style = TextStyle(color = Dim, fontSize = 10.sp), maxLines = 1)
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Fetches fresh numbers and redraws every Wick widget on the home screen. Does nothing when there is none. */
        suspend fun pull(c: Context) {
            val ids = GlanceAppWidgetManager(c).getGlanceIds(WickWidget::class.java)
            if (ids.isEmpty()) return
            val wallet = c.getSharedPreferences("wick", 0).getString("wallet", null)
            val snap = if (wallet != null) {
                val w = Api.wallet(wallet)
                val parts = listOf(WidgetRow(USDC_MINT, "USDC", fmtUsd(w.usdc.usd)) to w.usdc.usd, WidgetRow(SOL_MINT, "SOL", fmtUsd(w.sol.usd)) to w.sol.usd) +
                    w.holdings.filter { it.mint != USDC_MINT }.map { WidgetRow(it.mint, it.symbol, fmtUsd(it.usd), it.change24h) to it.usd }
                val rows = parts.filter { it.second >= 0.01 }.sortedByDescending { it.second }.take(3).map { it.first }
                // An empty wallet still gets something worth a glance: what is trending.
                WidgetSnap(true, fmtUsd(w.totalUsd), rows.ifEmpty { Api.trending().tokens.take(3).map { WidgetRow(it.mint, it.symbol, fmtPrice(it.price), it.change24h) } })
            } else WidgetSnap(false, "", Api.trending().tokens.take(4).map { WidgetRow(it.mint, it.symbol, fmtPrice(it.price), it.change24h) })
            val text = json.encodeToString(snap)
            ids.forEach { id -> updateAppWidgetState(c, id) { it[SNAP] = text }; WickWidget().update(c, id) }
        }

        fun refresh(c: Context) { val app = c.applicationContext; scope.launch { attempt { pull(app) } } }

        /** Asks the launcher to put the widget on the home screen. */
        fun pin(c: Context): Boolean {
            val mgr = c.getSystemService(AppWidgetManager::class.java) ?: return false
            if (!mgr.isRequestPinAppWidgetSupported) return false
            return mgr.requestPinAppWidget(ComponentName(c, WickWidgetReceiver::class.java), null, null)
        }
    }
}

class WickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WickWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Alerts.schedule(context)
        WickWidget.refresh(context)
    }
}
