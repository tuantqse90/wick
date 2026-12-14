package com.wick.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil.imageLoader
import coil.request.ImageRequest
import coil.transform.CircleCropTransformation
import com.wick.MainActivity
import com.wick.R
import com.wick.WickWidget
import com.wick.attempt
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/** A price to watch. It fires once, when the price reaches the target from the side it was set on. */
@Serializable
data class Alert(
    val mint: String, val symbol: String, val logo: String? = null,
    val target: Double, val above: Boolean, val base: Double, val ts: Long,
    val firedAt: Long? = null, val firedPrice: Double? = null, val notified: Boolean = false,
)

/** Price alerts live on the phone: a list in preferences, checked against Coingecko prices from the Wick server. */
object Alerts {
    private const val CHANNEL = "alerts"
    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(c: Context) = c.getSharedPreferences("wick", 0)

    fun load(c: Context): List<Alert> = runCatching { json.decodeFromString<List<Alert>>(prefs(c).getString("alerts", "[]") ?: "[]") }.getOrDefault(emptyList())
    fun save(c: Context, list: List<Alert>) { prefs(c).edit().putString("alerts", json.encodeToString(list.take(40))).apply() }

    /** Checks every open alert against the current price and tells the person about each one reached. Returns true when at least one fired. */
    suspend fun check(c: Context): Boolean {
        val fired = attempt { fire(c) } ?: false
        deliver(c)
        return fired
    }

    private fun same(a: Alert, b: Alert) = a.mint == b.mint && a.ts == b.ts

    private suspend fun fire(c: Context): Boolean {
        val open = load(c).filter { it.firedAt == null }
        if (open.isEmpty()) return false
        val prices = Api.prices(open.map { it.mint }.distinct()).prices
        val now = System.currentTimeMillis()
        val hits = open.mapNotNull { a ->
            val p = prices[a.mint]?.price
            if (p != null && p > 0 && (if (a.above) p >= a.target else p <= a.target)) a.copy(firedAt = now, firedPrice = p) else null
        }
        if (hits.isEmpty()) return false
        // Merge with whatever was added while the prices were loading.
        save(c, load(c).map { a -> hits.firstOrNull { same(it, a) } ?: a })
        return true
    }

    /**
     * Sends the notification for every reached alert that has not had one. An alert can be reached before the
     * person has answered the notification prompt; it stays owed, and goes out once notifications are allowed.
     */
    private suspend fun deliver(c: Context) {
        if (!canNotify(c)) return
        val recent = System.currentTimeMillis() - 24 * 3600_000L
        val owed = load(c).filter { it.firedAt != null && !it.notified && it.firedAt > recent }
        val sent = owed.filter { a -> try { notify(c, a) } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Wick", "alert notification failed", e); false } }
        if (sent.isNotEmpty()) save(c, load(c).map { a -> if (sent.any { same(it, a) }) a.copy(notified = true) else a })
    }

    /** Keeps alerts and the widget fresh while the app is closed. Android runs this about every 15 minutes. */
    fun schedule(c: Context) {
        val work = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("wick-refresh", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    fun canNotify(c: Context): Boolean =
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private suspend fun notify(c: Context, a: Alert): Boolean {
        if (!canNotify(c)) return false
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Price alerts", NotificationManager.IMPORTANCE_HIGH))
        fun link(path: String, code: Int) = PendingIntent.getActivity(
            c, code, Intent(Intent.ACTION_VIEW, Uri.parse("wick://$path/${a.mint}"), c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val id = (a.mint.hashCode() * 31 + a.ts.hashCode())
        val logo: Bitmap? = a.logo?.let { url ->
            attempt { (c.imageLoader.execute(ImageRequest.Builder(c).data(url).size(192).transformations(CircleCropTransformation()).allowHardware(false).build()).drawable as? BitmapDrawable)?.bitmap }
        }
        val reached = "Your alert at ${fmtPrice(a.target)} was reached"
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_wick)
            .setLargeIcon(logo)
            .setContentTitle("${a.symbol} ${if (a.above) "rose to" else "fell to"} ${fmtPrice(a.firedPrice ?: a.target)}")
            .setContentText(reached)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$reached\nPowered by Coingecko API"))
            .setColor(0xFF9945FF.toInt())
            .setAutoCancel(true)
            .setGroup("alert-$id")              // each alert stands alone, so its Buy button is never folded into a bundle
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(link("token", id))
            .addAction(0, "Buy", link("buy", id + 1))
            .build()
        return runCatching { NotificationManagerCompat.from(c).notify(id, n) }.onFailure { Log.w("Wick", "alert notification failed", it) }.isSuccess
    }
}

/** The background pass: fire any alert that was reached, and refresh the home screen widget. */
class RefreshWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        attempt { Alerts.check(applicationContext) }
        attempt { WickWidget.pull(applicationContext) }
        return Result.success()
    }
}
