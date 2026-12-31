// v2026.12.31.2
package art.kquinn.kuetv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.CacheControl
import okhttp3.Request

/**
 * Checking for a newer KueTV and putting it on.
 *
 * Every build publishes a small file, version.txt, beside the app on the same download. It holds the build's number and
 * its version, such as "code=33" and "name=0.1.33". The app reads it each time it comes to the front. A higher number
 * than its own means a newer app is waiting. Updating downloads the app into KueTV's own space and hands it to the
 * device's installer, which asks before it installs.
 */
object Updates {
    private const val BASE = "https://github.com/kevinquinnart-bit/Kue/releases/download/kuetv/"
    const val VERSION_URL = BASE + "version.txt"
    const val APP_URL = BASE + "KueTV.apk"

    /** What KueTV runs, for Android to make ready beforehand ([Prepared]). */
    const val LIST_URL = BASE + "KueTV.dm"

    /** A version on the download: its build number (always going up) and the name people see. */
    data class Latest(val code: Int, val name: String)

    /** Reads version.txt. Null when it doesn't hold a build number. */
    fun parse(text: String): Latest? {
        val pairs =
            text
                .lines()
                .mapNotNull { line ->
                    val at = line.indexOf('=')
                    if (at <= 0) null else line.substring(0, at).trim() to line.substring(at + 1).trim()
                }
                .toMap()
        val code = pairs["code"]?.toIntOrNull() ?: return null
        return Latest(code, pairs["name"].orEmpty().ifBlank { code.toString() })
    }

    /** Whether [latest] is newer than the build [mine] that is running. */
    fun isNewer(latest: Latest, mine: Int): Boolean = latest.code > mine

    /** A newer version found on opening, still waiting to be put on or put off. */
    var offer by mutableStateOf<Latest?>(null)

    /** The version put off with "Not now"; it isn't offered again until the app is next started from cold. */
    var putOff: Int = 0

    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** When the download was last asked what is on it (time since the TV started, sleep included). */
    @Volatile
    var lastChecked = 0L
        private set

    /** What is on the download now. Call off the main thread; throws when it can't be reached. */
    fun check(): Latest {
        val request =
            Request.Builder()
                .url(VERSION_URL)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", Provider.USER_AGENT)
                .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("the download answered " + response.code)
            val latest = parse(response.body.string()) ?: throw IOException("the version file had no build number")
            lastChecked = SystemClock.elapsedRealtime()
            return latest
        }
    }

    /** On opening: offer a newer version, unless that one was put off. Quiet when nothing can be reached. */
    fun checkOnOpen() {
        val latest = runCatching {
            check()
        }
            .getOrElse {
                Report.note("Updates", "check on opening failed: " + it.message)
                return
            }
        if (isNewer(latest, BuildConfig.VERSION_CODE) && latest.code != putOff) {
            Report.note("Updates", "version " + latest.name + " is ready, this is " + BuildConfig.VERSION_NAME)
            offer = latest
        }
    }

    /** A newer version already downloaded and checked in the background, ready for the installer. */
    var ready by mutableStateOf<File?>(null)

    /** The build number of [ready]. */
    var readyCode = 0
        private set

    private val kept = Regex("KueTV-(\\d+)\\.apk")

    /**
     * The newest version downloaded and not put on yet, with its build, whether or not KueTV has been closed since. A
     * download has its build in its name only once it has been checked.
     */
    fun downloaded(context: Context): Pair<Int, File>? =
        folder(context)
            .listFiles()
            .orEmpty()
            .mapNotNull { f -> kept.matchEntire(f.name)?.let { it.groupValues[1].toInt() to f } }
            .filter { it.first > BuildConfig.VERSION_CODE }
            .maxByOrNull { it.first }

    /** The build already written into the TV's installer, waiting for Install (0 when none). See KueUpdate. */
    var inInstaller by mutableStateOf(0)
        private set

    /** Whether build [code] (or newer) is downloaded and ready to put on with no wait. */
    fun readyFor(code: Int): Boolean = inInstaller >= code || (ready?.exists() == true && readyCode >= code)

    /**
     * Writes the downloaded app into the TV's installer straight away, out of sight, so Install opens the TV's question
     * at once. The downloaded copy is then deleted, as the installer holds it: the TV is short of storage.
     */
    private fun intoInstaller(context: Context) {
        val file = ready?.takeIf { it.exists() } ?: return
        if (installerStays(context)) return
        val started = SystemClock.uptimeMillis()
        // A TV sees to its list itself, while it is off (Prepared).
        val list = if (isTv(context)) null else KueUpdate.fetchList(context, Provider.http, APP_URL, readyCode)
        runCatching { KueUpdate.prepare(context, file, readyCode, list) }
            .onSuccess {
                inInstaller = readyCode
                file.delete()
                ready = null
                Report.note(
                    "Updates",
                    "build $readyCode written into the installer in " +
                        (SystemClock.uptimeMillis() - started) +
                        " ms, waiting for Install",
                )
            }
            .onFailure {
                Report.note(
                    "Updates",
                    "couldn't write build $readyCode into the installer ahead (" +
                        it.message +
                        "); it is written when Install is pressed",
                )
            }
    }

    /**
     * Whether to use the TV's own installer page, which stays up ("Installing…") until the update is on. The quicker
     * way asks and then goes: KueTV is closed while the update goes on, and the TV fills the gap with the app used
     * before it. Not on a Fire TV, whose own home screen fills the gap, nor without room for the page's second copy.
     */
    private fun installerStays(context: Context): Boolean =
        isTv(context) && !isFire(context) && Storage.free(context) > 600L * 1024 * 1024

    /** Whether updates come down and go on without being asked for: the switch in Settings, on to start. */
    fun auto(context: Context): Boolean =
        if (Prepared.suits(context)) Prepared.on(context) else KueUpdate.byItself(context)

    @Volatile private var fetching = false

    /** The build last handed to the installer, and when. */
    @Volatile private var handedOver = 0
    @Volatile private var handedAt = 0L

    /** How long after handing over the same version isn't offered again: time to choose Install. */
    private const val HANDED_WAIT = 2 * 60_000L

    /**
     * Checks for a newer version and, when there is one, downloads it straight away in the background. The offer pops
     * up once it is downloaded, so it is one press to install, with no wait for a download (and any second try at the
     * download happens out of sight). If the background download fails, the offer still pops up and does the download
     * itself. Call off the main thread.
     */
    fun checkAndFetch(context: Context, byHand: Boolean = false) {
        val latest = runCatching {
            check()
        }
            .getOrElse {
                Report.note("Updates", "check failed: " + it.message)
                return
            }
        inInstaller = KueUpdate.waiting(context)
        if (latest.code >= BuildConfig.VERSION_CODE) Prepared.fetchList(context, latest.code)
        if (!isNewer(latest, BuildConfig.VERSION_CODE)) {
            if (!fetching) tidy(context)
            return
        }
        if (latest.code == putOff) return
        // Auto update switched off: nothing comes down until Update is pressed.
        if (!byHand && !auto(context)) {
            offer = latest
            return
        }
        // An update is with the installer and not on yet: nothing more until it is, so two installers never stack up.
        if (handedOver > BuildConfig.VERSION_CODE && SystemClock.uptimeMillis() - handedAt < 10 * 60_000L) {
            Report.note(
                "Updates",
                "version " +
                    latest.name +
                    " is out; waiting for the installer to finish with build " +
                    handedOver +
                    " first",
            )
            return
        }
        // Just handed to the installer: KueTV coming back to the front then must not offer it again over the installer.
        if (latest.code <= handedOver && SystemClock.uptimeMillis() - handedAt < HANDED_WAIT) {
            Report.note(
                "Updates",
                "back on screen while the installer has version " + latest.name + "; not offered again",
            )
            return
        }
        if (readyFor(latest.code)) {
            if (inInstaller < latest.code) intoInstaller(context)
            offer = latest
            return
        }
        // Downloaded before KueTV was last closed: used, not fetched again.
        val before = File(folder(context), "KueTV-" + latest.code + ".apk")
        if (before.exists() && buildInside(context, before)?.toInt() == latest.code) {
            readyCode = latest.code
            ready = before
            intoInstaller(context)
            offer = latest
            return
        }
        if (fetching) return
        fetching = true
        KueUpdate.seeThrough(context, UpdateJob::class.java)
        // An offer of an older download is taken down while the newer one comes.
        if (offer != null && offer!!.code < latest.code) offer = null
        try {
            Report.note("Updates", "version " + latest.name + " found, downloading it in the background")
            val file = downloadChecked(context) {}
            readyCode = buildInside(context, file)?.toInt() ?: latest.code
            ready = file
            Report.note("Updates", "version " + latest.name + " downloaded and checked, ready to install")
            intoInstaller(context)
        } catch (e: Exception) {
            Report.note("Updates", "background download failed: " + e.javaClass.simpleName + " · " + e.message)
        } finally {
            fetching = false
        }
        // KueTV left on a phone while it was downloading: it goes on a while after that too.
        KueUpdate.fetched(context, UpdateReceiver::class.java)
        offer = latest
    }

    private fun folder(context: Context) = File(context.cacheDir, "update").apply { mkdirs() }

    /**
     * Downloads the newest app from [url], telling [progress] how far it has got, 0 to 100. Call off the main thread.
     */
    fun download(context: Context, progress: (Int) -> Unit, url: String = APP_URL): File {
        val target = File(folder(context), "KueTV.apk")
        val part = File(folder(context), "KueTV.apk.part")
        val big = Provider.http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
        val request =
            Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", Provider.USER_AGENT)
                .build()
        big.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("the download answered " + response.code)
            val total = response.body.contentLength()
            response.body.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            val now = (done * 100 / total).toInt()
                            if (now != shown) {
                                shown = now
                                progress(now)
                            }
                        }
                    }
                }
            }
        }
        target.delete()
        if (!part.renameTo(target)) throw IOException("the downloaded app couldn't be kept")
        // Each build is kept under its own name, so a second download can never replace the file the
        // installer is still reading.
        val build = buildInside(context, target) ?: return target
        val kept = File(folder(context), "KueTV-" + build + ".apk")
        if (kept.exists() && buildInside(context, kept) == build) {
            target.delete()
            return kept
        }
        kept.delete()
        if (!target.renameTo(kept)) throw IOException("the downloaded app couldn't be kept")
        dropOthers(context, kept)
        return kept
    }

    /** Only the newest download is kept: older ones are deleted. */
    private fun dropOthers(context: Context, keep: File) {
        folder(context)
            .listFiles()
            ?.filter { it.name != keep.name && it.name.endsWith(".apk") }
            ?.forEach { it.delete() }
    }

    /**
     * The installer refused for lack of storage. Trying again at once only loops, so this version isn't offered again
     * until KueTV is next started or Check for updates is used, and the downloaded copy is deleted to give the room
     * back.
     */
    fun noRoom(context: Context) {
        putOff = handedOver
        offer = null
        ready = null
        tidy(context)
        Report.note(
            "Updates",
            "not enough storage for build $handedOver: not offered again until asked; downloaded copy deleted, free now " +
                Storage.mb(Storage.free(context)),
        )
        kueToast(context, "Not enough room for the update. Clear space in Settings › This TV.")
    }

    /**
     * The build number inside a downloaded app, read the way the installer reads it. Null when the file isn't a whole,
     * readable app (cut short, or something other than an app).
     */
    fun buildInside(context: Context, file: File): Long? = runCatching {
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
    }
        .getOrNull()

    /**
     * Downloads the newest app and checks it before the installer sees it: it must be a whole app with a newer build
     * number than the one running. If not, it downloads once more. Each try is written in the Report, so a failed
     * update shows what was downloaded. Throws when neither try gives a newer app.
     */
    fun downloadChecked(context: Context, progress: (Int) -> Unit): File {
        // This TV's own half of the app first (about half the size: the parts for the other kind of chip left
        // out), the whole app if that isn't there.
        val half = KueUpdate.ownHalf(context, APP_URL)
        repeat(2) { attempt ->
            val url = if (attempt == 0 && half != null) half else APP_URL
            val file = runCatching {
                download(context, progress, url)
            }
                .getOrElse {
                    if (attempt == 0) {
                        Report.note("Updates", "try 1 from " + url.substringAfterLast('/') + " failed: " + it.message)
                        return@repeat
                    }
                    throw it
                }
            val inside = buildInside(context, file)
            Report.note(
                "Updates",
                "try " +
                    (attempt + 1) +
                    ": downloaded " +
                    url.substringAfterLast('/') +
                    ", " +
                    file.length() +
                    " bytes, build " +
                    (inside?.toString() ?: "unreadable") +
                    ", this is build " +
                    BuildConfig.VERSION_CODE,
            )
            if (inside != null && inside > BuildConfig.VERSION_CODE) return file
            file.delete()
        }
        throw IOException("the download wasn't a newer, whole app, twice")
    }

    /** Downloads the newest app now (Update pressed with nothing downloaded yet), ready for [installNow]. */
    fun downloadNow(context: Context, progress: (Int) -> Unit) {
        val file = downloadChecked(context, progress)
        readyCode = buildInside(context, file)?.toInt() ?: readyCode
        ready = file
        intoInstaller(context)
    }

    /** Whether the device lets KueTV put apps on. Fire TV and phones ask for this once, in their own settings. */
    fun mayInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the device's own page for letting KueTV put apps on. False when the device has no such page. */
    fun openInstallPermission(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }
        .getOrDefault(false)

    /** What KueTV is in the middle of on a phone, which closing it would cut off; null when nothing. */
    fun busy(context: Context): String? = if (Pip.inPip) "it is playing in the corner" else Prepared.busy(context)

    /**
     * KueTV left on a phone: a waiting update goes on in a while, and a download going on is seen through. On a TV an
     * update goes on while the TV is off ([Prepared]).
     */
    fun left(context: Context) {
        if (isTv(context)) return
        KueUpdate.left(context, UpdateReceiver::class.java, UpdateJob::class.java, fetching)
        daily(context)
    }

    /** On a phone, looks for a new version about once a day too, whether or not KueTV is opened. */
    fun daily(context: Context) {
        if (!isTv(context)) KueUpdate.daily(context, UpdateJob::class.java)
    }

    /** For [UpdateJob]: the download KueTV was left in the middle of, to its end; begun again if it was cut off. */
    fun seeThrough(context: Context) {
        while (fetching) SystemClock.sleep(500)
        if (KueUpdate.waiting(context) <= BuildConfig.VERSION_CODE) checkAndFetch(context)
    }

    /** Takes down the offer on screen (a newer version is being fetched in its place). */
    fun dropOffer() {
        offer = null
    }

    /**
     * Puts the update on: the TV's installer asks "Install?" and puts it on. Already written into the installer (the
     * usual case) it is only told to go, so its question comes up at once; otherwise the downloaded file is written
     * into it first.
     */
    fun installNow(context: Context) {
        val file = ready?.takeIf { it.exists() }
        handedOver = maxOf(inInstaller, file?.let { buildInside(context, it)?.toInt() } ?: readyCode)
        handedAt = SystemClock.uptimeMillis()
        offer = null
        // The Home watcher stands aside while the installer opens, so it can't pull KueTV back over it.
        HomeGuard.pauseFor(HANDED_WAIT)
        Report.note(
            "Updates",
            "build " +
                handedOver +
                " handed to the installer" +
                if (inInstaller > 0) " (already written in)" else " (" + (file?.length() ?: 0) + " bytes to write)",
        )
        // So KueTV opens again by itself once the installer has put the update on.
        context
            .getSharedPreferences("updates-reopen", Context.MODE_PRIVATE)
            .edit()
            .putLong("at", System.currentTimeMillis())
            .putInt("build", handedOver)
            .apply()
        val app = context.applicationContext
        // Away from the screen: writing 40 to 80 MB on the screen froze the remote.
        Thread(
                {
                    val started = SystemClock.uptimeMillis()
                    if (file != null && installerStays(app)) {
                        val opened = runCatching { openInstaller(app, file) }
                        Report.note(
                            "Updates",
                            "the TV's own installer page " +
                                (opened.exceptionOrNull()?.let {
                                    "wouldn't open: " + it.message + "; the other way instead"
                                } ?: "opened; it stays up until the update is on"),
                        )
                        if (opened.isSuccess) {
                            KueUpdate.dropWaiting(app)
                            inInstaller = 0
                            return@Thread
                        }
                    }
                    val went = runCatching { KueUpdate.putOn(app, UpdateReceiver::class.java) }.getOrDefault(false)
                    inInstaller = 0
                    if (went) {
                        Report.note(
                            "Updates",
                            "installer told to go in " + (SystemClock.uptimeMillis() - started) + " ms",
                        )
                        return@Thread
                    }
                    if (file == null) {
                        Report.note("Updates", "nothing downloaded to put on")
                        kueToast(app, "Update failed. Try Check for updates.")
                        return@Thread
                    }
                    val session = runCatching { installSession(app, file) }
                    if (session.isFailure) {
                        Report.note(
                            "Updates",
                            "installer session couldn't start: " +
                                session.exceptionOrNull()?.message +
                                "; using the old way",
                        )
                        runCatching { openInstaller(app, file) }
                    }
                },
                "kuetv-install",
            )
            .start()
    }

    /** Opens the device's own installer page on the downloaded app. */
    private fun openInstaller(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /**
     * Hands the app to Android's installer in a session: it asks "Update this app?" and then answers [UpdateReceiver].
     */
    private fun installSession(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
            }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("KueTV.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags =
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val done = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), flags)
            session.commit(done.intentSender)
        }
        Report.note("Updates", "written to the installer, session $id")
    }

    /** Clears a downloaded app once the newer version is the one running. */
    fun tidy(context: Context) {
        runCatching { File(context.cacheDir, "update").deleteRecursively() }
        KueUpdate.tidy(context)
        inInstaller = 0
    }
}

/**
 * Hears back from Android's installer: shows its "Update this app?" question when it has one, and writes in the Report
 * how it went, with the installer's own reason when it refuses.
 */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Prepared.WAKE) return
        if (intent.action == Prepared.DUE) {
            val until = goAsync()
            Prepared.due(context) { until.finish() }
            return
        }
        if (KueUpdate.heard(this, context, intent, { Updates.busy(context) }) { Report.note("Updates", it) }) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        if (intent.getBooleanExtra(Prepared.QUIETLY, false)) {
            Prepared.answered(context, status, message, intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0))
            return
        }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                Report.note("Updates", "the installer is asking to update")
                runCatching { context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Report.note("Updates", "the installer's question wouldn't open: " + it.message) }
            }
            PackageInstaller.STATUS_SUCCESS -> Report.note("Updates", "the installer put the update on")
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                Report.note("Updates", "the installer refused, status $status: $message")
                Updates.noRoom(context)
            }
            else -> Report.note("Updates", "the installer refused, status $status: $message")
        }
    }
}

/** Sees through a download that KueTV was left in the middle of, on a phone. */
class UpdateJob : KueUpdateJob() {
    override fun fetch() = Updates.seeThrough(applicationContext)

    override fun look() = Updates.checkAndFetch(applicationContext)
}

/**
 * After an update KueTV handed the installer, KueTV opens again by itself, in place of leaving Fire TV's home screen
 * up. Only within 20 minutes of handing it over, and only on a TV.
 */
object Reopen {
    private const val WITHIN_MS = 20 * 60_000L

    @Volatile private var opened = false

    /**
     * KueTV starting: if this is the update KueTV handed over, KueTV opens at once. Android starts KueTV again as soon
     * as the update is on (for its Home watcher); its "update on" message comes about 2 seconds later, with Fire TV's
     * home screen up all that time.
     */
    fun onStart(context: Context) {
        val prefs = context.getSharedPreferences("updates-reopen", Context.MODE_PRIVATE)
        if (prefs.getLong("at", 0L) == 0L || BuildConfig.VERSION_CODE < prefs.getInt("build", Int.MAX_VALUE)) return
        afterUpdate(context)
    }

    fun afterUpdate(context: Context) {
        Updates.daily(context)
        val prefs = context.getSharedPreferences("updates-reopen", Context.MODE_PRIVATE)
        val at = prefs.getLong("at", 0L)
        // Already opened by onStart: Android's message adds nothing.
        if (at == 0L && opened) return
        // Kept until the build handed over is the one on: an older one finishing first doesn't use it up.
        if (BuildConfig.VERSION_CODE >= prefs.getInt("build", 0)) prefs.edit().remove("at").remove("build").apply()
        val ago = if (at == 0L) -1L else (System.currentTimeMillis() - at) / 1000
        Report.note(
            "Updates",
            "update on (Android said so); handed over " + (if (ago < 0) "not by KueTV" else "$ago seconds ago"),
        )
        // On a phone: the same notice as every Kue app, "KueTV 0.1.x is on, tap to open", after every update, including
        // one that went on by itself.
        if (!isTv(context)) {
            notice(context, byHand = at != 0L && System.currentTimeMillis() - at <= WITHIN_MS)
            return
        }
        if (at == 0L || System.currentTimeMillis() - at > WITHIN_MS) return
        Report.note("Updates", "update on: opening KueTV again")
        opened = true
        open(context)
        // It opened, then the installer's last screen closing put Fire TV's home over it. So it looks again a few
        // times, and comes back to the front if covered.
        val main = Handler(Looper.getMainLooper())
        // In front means in use, not only drawn: with another app slowly opening over it (the TV brings back the app
        // before KueTV as the update goes on), Android still counts KueTV as showing.
        for (wait in listOf(2_000L, 4_000L, 7_000L, 11_000L, 16_000L, 22_000L)) main.postDelayed(
            {
                if (!HomeGuard.inFront && !PhoneLink.raised(context)) {
                    Report.note(
                        "Updates",
                        "KueTV covered after opening (" +
                            wait / 1000 +
                            " s, " +
                            (if (Screen.visible) "behind another app" else "not showing") +
                            "); bringing it back",
                    )
                    open(context)
                }
            },
            wait,
        )
    }

    /**
     * The "is on" notice in the pull-down, the same in every Kue app: the app's logo, its new version, a tap opens it.
     */
    private fun notice(context: Context, byHand: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel("updates", "Updates", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val tap =
            PendingIntent.getActivity(
                context,
                0,
                OneScreen.intent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val logo =
            ContextCompat.getDrawable(context, R.drawable.kue_app_tv)?.let { d ->
                Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also { b ->
                    d.setBounds(0, 0, 192, 192)
                    d.draw(Canvas(b))
                }
            }
        val isInteractive = context.getSystemService(PowerManager::class.java).isInteractive
        val n =
            NotificationCompat.Builder(context, "updates")
                .setSmallIcon(R.drawable.kue_status)
                .setLargeIcon(logo)
                .setColor(0xFFFFD23F.toInt())
                .addAction(R.drawable.kue_status, "Open", tap)
                .setContentTitle("KueTV " + BuildConfig.VERSION_NAME + " is on")
                .setContentText("Tap to open KueTV.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                // After Install pressed it goes after 20 minutes; after an update that went on by itself it stays until
                // seen.
                .setTimeoutAfter(if (byHand) WITHIN_MS else 0L)
                // After one that went on by itself with the screen off, or with the app not in use, it makes no sound.
                .setSilent(!byHand && (KueUpdate.unseen(context) || !isInteractive))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
        runCatching { manager.notify(4242, n) }
            .onFailure { Report.note("Updates", "update on, but the notice couldn't show: " + it.message) }
    }

    private fun open(context: Context) {
        runCatching { context.startActivity(OneScreen.intent(context)) }
            .onFailure { Report.note("Updates", "couldn't open KueTV again: " + it.message) }
    }
}
