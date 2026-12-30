// v2026.12.24
package art.kquinn.kuemoney

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Each watched item's page is fetched (only that page, as a browser would), the price read from it and kept. Some shops
 * refuse apps; then the item says so and its price can be typed in by hand.
 */
object PriceWatch {
    private const val NAME = "kuemoney-prices"

    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        Books.init(context)
        if (!Books.choices.watchDaily) {
            work.cancelUniqueWork(NAME)
            return
        }
        val request =
            PeriodicWorkRequestBuilder<Worker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(2, TimeUnit.HOURS)
                .build()
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** The page at [url]: its price and title, or why not. */
    suspend fun fetch(url: String): Triple<Long?, String, String> =
        withContext(Dispatchers.IO) {
            runCatching<Triple<Long?, String, String>> {
                    val req =
                        Request.Builder()
                            .url(url)
                            .header(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36",
                            )
                            .header("Accept", "text/html,application/xhtml+xml")
                            .header("Accept-Language", "en-GB,en;q=0.9")
                            .build()
                    Net.http.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) return@runCatching Triple(null, "", "The shop said no (" + r.code + ")")
                        val body =
                            r.body.source().let { src ->
                                src.request(3_000_000)
                                src.buffer.clone().readUtf8()
                            }
                        val price = Prices.find(body)
                        Triple(
                            price,
                            Prices.title(body),
                            if (price == null) "Couldn't read the price on the page" else "",
                        )
                    }
                }
                .getOrElse { Triple(null, "", "Couldn't reach the page") }
        }

    /** Checks every watched item now; returns what changed in words. */
    suspend fun checkAll(context: Context, tell: Boolean): String {
        Books.init(context)
        val today = LocalDate.now().toString()
        var dropped = 0
        var failed = 0
        for (w in Books.watches.toList()) {
            if (w.url.isBlank()) continue
            val (price, _, problem) = fetch(w.url)
            val now = Books.watches.firstOrNull { it.id == w.id } ?: continue
            val updated =
                if (price == null) now.copy(lastTried = today, problem = problem).also { failed++ }
                else {
                    if (Prices.worthTelling(now, price)) {
                        dropped++
                        if (tell) notify(context, now, price)
                    }
                    val prices =
                        if (now.prices.lastOrNull()?.pence == price) now.prices
                        else (now.prices + PricePoint(today, price)).takeLast(120)
                    now.copy(prices = prices, lastTried = today, problem = "")
                }
            withContext(Dispatchers.Main) { Books.putWatch(updated) }
        }
        return when {
            Books.watches.isEmpty() -> "Nothing watched yet."
            dropped > 0 ->
                "$dropped price" +
                    (if (dropped == 1) "" else "s") +
                    " dropped." +
                    if (failed > 0) " $failed couldn't be read." else ""
            failed > 0 -> "No drops. $failed couldn't be read."
            else -> "Checked. No drops."
        }
    }

    private fun notify(context: Context, w: Watch, price: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    "prices",
                    "Price drops",
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }
        val open =
            PendingIntent.getActivity(
                context,
                2,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("tab", "deals"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val before = w.prices.lastOrNull()?.pence
        val notice =
            NotificationCompat.Builder(context, "prices")
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(context)
                .setContentTitle(w.name + " now " + Sums.money(price))
                .setContentText(
                    if (before != null) "Was " + Sums.money(before) else "At or below your " + Sums.money(w.target)
                )
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        runCatching { manager.notify(("price" + w.id).hashCode(), notice) }
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            Report.init(applicationContext)
            val said =
                withContext(Dispatchers.Main) {
                    Books.init(applicationContext)
                    Books.watches.size
                }
            if (said == 0) return Result.success()
            Report.note("price check: " + checkAll(applicationContext, tell = true))
            return Result.success()
        }
    }
}
