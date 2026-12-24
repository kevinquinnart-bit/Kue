// v2026.12.24
package art.kquinn.kuevault

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Brings all the mail out, oldest year first, carrying on with the phone locked or KueVault closed (a notice shows
 * while it works, as Android requires). Stopped part way, it carries on from where it was next time: nothing already on
 * the phone is fetched again.
 */
class MailWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        private const val NAME = "mail"
        private const val CHANNEL = "mail"
        private const val NOTICE = 4401

        fun start(context: Context) {
            val req =
                OneTimeWorkRequestBuilder<MailWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, req)
            Mail.running = true
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }

    private fun notice(text: String, progress: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Mail archive", NotificationManager.IMPORTANCE_LOW)
            )
        val n =
            NotificationCompat.Builder(applicationContext, CHANNEL)
                .setSmallIcon(R.drawable.kue_status)
                // The logo, the colour, and a tap opens KueVault.
                .kueLook(applicationContext)
                .setContentTitle("Bringing mail out of Gmail")
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setProgress(100, progress, progress < 0)
                .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTICE, n)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = notice("Starting", -1)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!Vault.ready()) {
            Report.init(ctx)
            Vault.init(ctx)
        }
        if (!Mail.ready()) Mail.init(ctx)
        val a = Mail.archive() ?: return Result.success()
        runCatching { setForeground(notice("Reading what's in Gmail", -1)) }
            .onFailure { Report.note("mail: no notice allowed, working while open: " + it.message) }
        withContext(Dispatchers.Main) { Mail.running = true }
        val index = Mail.index(ctx)
        try {
            withContext(Dispatchers.IO) { Mail.readGmail(a) }
            val todo = Mail.years.filter { it.gmail > 0 }.sortedBy { it.year }
            for ((i, y) in todo.withIndex()) {
                if (isStopped) break
                runCatching {
                    setForeground(
                        notice("${y.year} · year ${i + 1} of ${todo.size}", (i * 100) / todo.size.coerceAtLeast(1))
                    )
                }
                val safe =
                    if (y.safe && y.onPhone >= y.gmail) true
                    else withContext(Dispatchers.IO) { Mail.bringYear(ctx, a, y.year, index) { isStopped } }
                val now = Mail.years.firstOrNull { it.year == y.year }
                if (safe && Mail.copyByItself && now?.copied != true && Vault.homeOf(Section.MAIL) != null) {
                    withContext(Dispatchers.IO) { Mail.copyYear(ctx, y.year) }
                }
            }
            val all = Mail.years.filter { it.gmail > 0 }
            val safe = all.count { it.safe }
            withContext(Dispatchers.Main) {
                Work.told =
                    if (isStopped) "Mail stopped part way. It carries on from there next time."
                    else
                        "Mail: $safe of ${all.size} years safely on the phone" +
                            (if (all.any { it.copied }) ", " + all.count { it.copied } + " copied to your backup place."
                            else ".")
            }
            return Result.success()
        } catch (e: MailArchive.WrongPassword) {
            withContext(Dispatchers.Main) {
                Work.problem = "Gmail turned the app password down. Connect again with a new one."
            }
            Report.note("mail: app password refused during the archive")
            return Result.failure()
        } catch (e: Exception) {
            Report.note("mail: stopped: " + e.javaClass.simpleName + " " + e.message)
            withContext(Dispatchers.Main) {
                Work.problem = "Mail stopped: Gmail couldn't be reached. Tap Bring mail out to carry on."
            }
            return Result.failure()
        } finally {
            withContext(Dispatchers.Main) {
                Mail.running = false
                Mail.doing = ""
                Mail.fraction = 0f
            }
        }
    }
}
