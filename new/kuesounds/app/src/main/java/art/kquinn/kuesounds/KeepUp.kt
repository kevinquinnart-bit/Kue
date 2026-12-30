// v2026.12.30
package art.kquinn.kuesounds

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay

/**
 * Keeping up by itself. Every so often, with KueSounds open or not: favourites, playlists, podcasts, books and
 * downloads are brought together with your Drive, the daily backup is made, and anything waiting to be downloaded is
 * fetched (on Wi-Fi only, unless chosen otherwise).
 *
 * Downloads are shared between your devices: a song, album, episode or audiobook downloaded on one is downloaded on the
 * others too, and taken off them when taken off one (Settings, on by default).
 */
object KeepUp {
    private const val WORK = "kuesounds-keep-up"

    private fun prefs(c: Context) = c.getSharedPreferences("keepup", Context.MODE_PRIVATE)

    /** How often, in minutes: 15, 60, 360; 0 only while KueSounds is open. */
    fun every(c: Context) = prefs(c).getInt("every", 60)

    fun mirror(c: Context) = prefs(c).getBoolean("mirror", true)

    fun wifiOnly(c: Context) = prefs(c).getBoolean("wifi", true)

    fun set(c: Context, every: Int? = null, mirror: Boolean? = null, wifiOnly: Boolean? = null) {
        prefs(c)
            .edit()
            .apply {
                every?.let { putInt("every", it) }
                mirror?.let { putBoolean("mirror", it) }
                wifiOnly?.let { putBoolean("wifi", it) }
            }
            .apply()
        schedule(c)
        if (mirror == true) catchUp(c)
    }

    /** Sets (or stops) the regular run with Android, which keeps it going with the app closed and after a restart. */
    fun schedule(c: Context) {
        val wm = runCatching { WorkManager.getInstance(c.applicationContext) }.getOrNull() ?: return
        val minutes = every(c)
        if (minutes <= 0) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req =
            PeriodicWorkRequestBuilder<KeepWorker>(minutes.toLong(), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Whether downloading is allowed now: on Wi-Fi, or anywhere when Wi-Fi only is off. */
    fun mayDownload(c: Context) = Net.online(c) && (!wifiOnly(c) || Net.unmetered(c))

    /**
     * Downloads asked for on another device: started here, or left for the next run when downloading isn't allowed now.
     * Downloads taken off another device are taken off here. Called after each sync.
     */
    fun catchUp(c: Context, start: Boolean = true) {
        if (!mirror(c)) return
        val e = Sync.entries
        // Songs.
        val tracks = Scanner.data.tracks.associateBy { it.id }
        val wanted =
            e.filter { it.key.startsWith("dl:") && it.value.value == "1" }
                .keys
                .mapNotNull { tracks[it.removePrefix("dl:")] }
                .filter { it.id !in Offline.saved }
        val gone =
            e.filter { it.key.startsWith("dl:") && it.value.value.isEmpty() }
                .keys
                .mapNotNull { tracks[it.removePrefix("dl:")] }
                .filter { it.id in Offline.saved && it !in Offline.wanted() }
        if (gone.isNotEmpty()) Offline.remove(gone, share = false)
        if (wanted.isNotEmpty()) {
            Offline.queue(wanted)
            if (start && mayDownload(c)) WorkService.start(c)
        }
        // Podcast episodes.
        val episodes = Podcasts.episodes.values.flatten().associateBy { it.id }
        for ((k, v) in e) {
            if (!k.startsWith("pod:dl:")) continue
            val ep = episodes[k.removePrefix("pod:dl:")] ?: continue
            if (v.value == "1" && ep.id !in Podcasts.saved && start && mayDownload(c)) Podcasts.save(ep, share = false)
            if (v.value.isEmpty() && ep.id in Podcasts.saved) Podcasts.remove(ep, share = false)
        }
        // Audiobooks are fetched by the regular run (they are big).
    }

    /** One regular run: sync, catch up downloads, back up, and fetch what is waiting. */
    suspend fun run(c: Context) {
        val app = c.applicationContext
        Google.init(app)
        Dav.init(app)
        Dbx.init(app)
        Odr.init(app)
        Sources.init(app)
        KueSettings.init(app)
        PlayPrefs.init(app)
        Scanner.init(app)
        Offline.init(app)
        Sync.init(app)
        Podcasts.init(app)
        Books.init(app)
        Backup.init(app)
        runCatching { Sync.now() }.onFailure { Scanner.note("regular sync didn't finish: " + it.message) }
        catchUp(app, start = false)
        runCatching { Backup.ifDue() }
        // New podcast episodes are looked for here too, so per-show downloads and notices happen with the app shut.
        runCatching { if (Podcasts.refreshIfStale()) Podcasts.refresh() }
        if (Net.online(app))
            runCatching { Books.lookIfDue() }.onFailure { Scanner.note("books: the look stopped: " + it.message) }
        if (!mayDownload(app)) return
        // Songs, then episodes, then audiobooks, within Android's ten minutes for a run.
        val until = System.currentTimeMillis() + 9 * 60_000L
        if (Offline.hasWork) runCatching { Offline.run {} }
        if (mirror(app)) {
            val episodes = Podcasts.episodes.values.flatten().associateBy { it.id }
            for ((k, v) in Sync.entries) if (k.startsWith("pod:dl:") && v.value == "1")
                episodes[k.removePrefix("pod:dl:")]?.let {
                    if (it.id !in Podcasts.saved) Podcasts.save(it, share = false)
                }
        }
        while (Podcasts.saving.isNotEmpty() && System.currentTimeMillis() < until) delay(2_000)
        for (b in Books.books.filter { it.audio && Books.downloadWanted(it.id) && !Books.isDownloaded(it) }) {
            if (System.currentTimeMillis() > until) break
            runCatching { Books.download(b) }
        }
    }
}

class KeepWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { KeepUp.run(applicationContext) }
            .onFailure { Scanner.note("regular run stopped: " + it.javaClass.simpleName + " " + it.message) }
        return Result.success()
    }
}
