// v2026.12.31.2
package art.kquinn.kuebooks

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Request

/**
 * Checking for a newer KueBooks and putting it on.
 *
 * Every build publishes a small file, version.txt, beside the app on the same download. It holds the build's number and
 * its version, such as "code=33" and "name=0.1.33". The app reads it each time it comes to the front. A higher number
 * than its own means a newer app is waiting. Updating downloads the app into KueBooks's own space and hands it to the
 * device's installer, which asks before it installs.
 */
object Updates {
    private const val BASE = "https://github.com/kevinquinnart-bit/Kue/releases/download/kuebooks/"
    const val VERSION_URL = BASE + "version.txt"
    const val APP_URL = BASE + "KueBooks.apk"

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

    private val http by lazy { Net.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** When the download was last asked, and what it said: Update pressed soon after doesn't ask again. */
    @Volatile private var lastChecked = 0L
    @Volatile private var lastSeen: Latest? = null

    /** What is on the download now. Call off the main thread; throws when it can't be reached. */
    fun check(): Latest {
        val request = Request.Builder().url(VERSION_URL).cacheControl(CacheControl.FORCE_NETWORK).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("the download answered " + response.code)
            val latest = parse(response.body.string()) ?: throw IOException("the version file had no build number")
            lastChecked = SystemClock.elapsedRealtime()
            lastSeen = latest
            return latest
        }
    }

    private fun folder(context: Context) = File(context.cacheDir, "update").apply { mkdirs() }

    /** Downloads the newest app, telling [progress] how far it has got, 0 to 100. Call off the main thread. */
    fun download(context: Context, progress: (Int) -> Unit, url: String = APP_URL): File {
        val target = File(folder(context), "KueBooks.apk")
        val part = File(folder(context), "KueBooks.apk.part")
        val big = Net.http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
        val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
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
        return target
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
     * number than the one running. If not, it downloads once more. Throws when neither try gives a newer app.
     */
    fun downloadChecked(context: Context, progress: (Int) -> Unit): File {
        // This phone's own half of the app first (the parts for other kinds of chip left out), else the whole app.
        val half: String? = KueUpdate.ownHalf(context, APP_URL)
        repeat(2) { attempt ->
            val url = if (attempt == 0 && half != null) half else APP_URL
            val file = runCatching {
                download(context, progress, url)
            }
                .getOrElse { if (attempt == 0) return@repeat else throw it }
            val inside = buildInside(context, file)
            if (inside != null && inside > BuildConfig.VERSION_CODE) return file
            file.delete()
        }
        throw IOException("the download wasn't a newer, whole app, twice")
    }

    /** Whether the device lets KueBooks put apps on. Fire TV and phones ask for this once, in their own settings. */
    fun mayInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the device's own page for letting KueBooks put apps on. False when the device has no such page. */
    fun openInstallPermission(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }
        .getOrDefault(false)

    /** Hands the downloaded app to the device's installer, which asks before it installs over this one. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Clears a downloaded app once the newer version is the one running. */
    fun tidy(context: Context) {
        runCatching { File(context.cacheDir, "update").deleteRecursively() }
        KueUpdate.tidy(context)
        inInstaller = 0
    }

    // Updating by itself
    //
    // Android lets an app put its own updates on without asking only when the app itself put the version that's running
    // on (it is then the app's "installer"), on Android 12 and later. The very first time, KueBooks was put on by the
    // browser, so that one update asks once. From then on each new version is downloaded quietly and goes on a while
    // after KueBooks is left ([left]), unless it is in the middle of something ([busy]).

    /** A newer version downloaded and checked, kept in case writing it into the installer ahead didn't work. */
    var ready by mutableStateOf<File?>(null)

    /** The build already written into Android's installer, waiting to go on (0 when none). See KueUpdate. */
    var inInstaller by mutableStateOf(0)
        private set

    /** What the update is doing, for the screen. Empty when nothing is happening. */
    var doing by mutableStateOf("")

    @Volatile private var fetching = false

    /** Whether KueBooks may open itself again once an update is on: Android's "Display over other apps". */
    fun mayReopen(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    /** Android's page to allow "Display over other apps" for KueBooks. */
    fun openReopenPermission(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + context.packageName),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
        .isSuccess

    /** Asked for "Display over other apps" once already, from the update prompt; not asked again there. */
    fun askedReopen(context: Context): Boolean =
        context.getSharedPreferences("updates-reopen-ask", Context.MODE_PRIVATE).getBoolean("asked", false)

    fun markAskedReopen(context: Context) =
        context
            .getSharedPreferences("updates-reopen-ask", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("asked", true)
            .apply()

    /**
     * Downloads build [latest] and writes it straight into Android's installer, out of sight, so putting it on later
     * takes no time. The downloaded copy is kept only if that writing didn't work. Call off the main thread.
     */
    private fun fetch(context: Context, latest: Latest, progress: (Int) -> Unit = {}): Boolean {
        if (inInstaller >= latest.code) return true
        val kept = ready?.takeIf { it.exists() && (buildInside(context, it) ?: 0) >= latest.code }
        val file = kept ?: runCatching { downloadChecked(context, progress) }.getOrNull() ?: return false
        val build = buildInside(context, file)?.toInt() ?: latest.code
        val list = KueUpdate.fetchList(context, Net.http, APP_URL, build)
        val written = runCatching { KueUpdate.prepare(context, file, build, list) }.isSuccess
        if (written) {
            inInstaller = build
            file.delete()
            ready = null
        } else ready = file
        return true
    }

    /**
     * On opening, and once a day: when a newer version is out, downloads it quietly and writes it into the installer,
     * ready for when KueBooks is left (or, before updates go on by themselves, for one tap on the offer). Call off the
     * main thread.
     */
    fun checkAndFetch(context: Context) {
        if (BuildConfig.STORE) return
        val latest = runCatching { check() }.getOrNull() ?: return
        inInstaller = KueUpdate.waiting(context)
        if (!isNewer(latest, BuildConfig.VERSION_CODE)) {
            tidy(context)
            return
        }
        if (latest.code == putOff) return
        // Auto update switched off: nothing comes down until Update is pressed.
        if (!KueUpdate.byItself(context)) {
            offer = latest
            return
        }
        if (!fetching) {
            fetching = true
            KueUpdate.seeThrough(context, UpdateJob::class.java)
            doing = "Getting KueBooks " + latest.name
            try {
                fetch(context, latest)
            } finally {
                fetching = false
                doing = ""
            }
        }
        // KueBooks left while it was downloading: it goes on a while after that too.
        KueUpdate.fetched(context, UpdateReceiver::class.java)
        // The prompt shows every time a newer version is ready. Left alone, the update goes on after KueBooks is left.
        offer = latest
    }

    /**
     * KueBooks is in front. Called on the screen's own thread before anything else here, as what the page being drawn
     * watches is made then: it can't read what another thread is still making.
     */
    fun opened() = KueUpdate.opened()

    /** KueBooks has been left: what is waiting goes on in a while, and a download going on is seen through. */
    fun left(context: Context) {
        KueUpdate.left(context, UpdateReceiver::class.java, UpdateJob::class.java, fetching)
        daily(context)
    }

    /** Looks for a new version about once a day too, whether or not KueBooks is opened. */
    fun daily(context: Context) {
        if (!BuildConfig.STORE) KueUpdate.daily(context, UpdateJob::class.java)
    }

    /** For [UpdateJob]: the download KueBooks was left in the middle of, to its end; begun again if it was cut off. */
    fun seeThrough(context: Context) {
        while (fetching) SystemClock.sleep(500)
        if (KueUpdate.waiting(context) <= BuildConfig.VERSION_CODE) checkAndFetch(context)
    }

    /**
     * Update pressed (the offer, or Settings › Check for updates): puts the newest version on now, at once when it is
     * already in the installer. [say] is told how it is going. Gives back the last word.
     */
    suspend fun updateByHand(context: Context, say: (String) -> Unit): String {
        if (BuildConfig.STORE) return "Google Play keeps KueBooks up to date."
        // Always asked afresh.
        say("Checking…")
        val latest =
            withContext(Dispatchers.IO) { runCatching { check() }.getOrNull() }
                ?: return "Couldn't reach the download. Check the internet and try again."
        if (!isNewer(latest, BuildConfig.VERSION_CODE))
            return "You have the newest version: " +
                BuildConfig.VERSION_NAME +
                " on this phone, " +
                latest.name +
                " on the download."
        if (!mayInstall(context)) {
            openInstallPermission(context)
            return "Version " +
                latest.name +
                " is ready. First allow KueBooks to install updates on the page that opened, then tap Check for updates again."
        }
        if (inInstaller < latest.code) {
            say("Downloading version " + latest.name + " · 0%")
            val got =
                withContext(Dispatchers.IO) {
                    fetch(context, latest) { p -> say("Downloading version " + latest.name + " · $p%") }
                }
            if (!got) return "The download didn't work. Try again later."
        }
        say("Putting version " + latest.name + " on…")
        Reopen.handed(context, latest)
        val ok = withContext(Dispatchers.IO) { putOn(context) }
        if (!ok) return "The update didn't go on. Try again later."
        // Not before: the card says how the download is going, and this stops with the card when it goes.
        offer = null
        return "Putting version " +
            latest.name +
            " on. Android may ask first. KueBooks closes while it goes on, then a notice opens it again."
    }

    /** Puts on what is waiting: from the installer when it is there, otherwise from the kept download. */
    private fun putOn(context: Context): Boolean {
        if (runCatching { KueUpdate.putOn(context, UpdateReceiver::class.java) }.getOrDefault(false)) {
            inInstaller = 0
            return true
        }
        val file = ready?.takeIf { it.exists() } ?: return false
        ready = null
        return runCatching { installSession(context, file) }.isSuccess ||
            runCatching { install(context, file) }.isSuccess
    }

    /** What KueBooks is in the middle of, which closing it would cut off; null when nothing. */
    fun busy(): String? =
        when {
            Voice.speaking && !Voice.paused -> "it is reading aloud"
            Shelf.doing.isNotEmpty() -> "it is looking for books"
            FreeBooks.coming.isNotEmpty() -> "a book is on its way"
            else -> null
        }

    /**
     * Puts the downloaded app on through Android's own installer. It goes on without a question when Android allows
     * that; otherwise Android shows its usual "Update this app?" question.
     */
    fun installSession(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("KueBooks.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags =
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val done = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), flags)
            session.commit(done.intentSender)
        }
    }
}

/** Hears back from Android's installer: shows its question when it has one, and tidies up afterwards. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Report.init(context)
        if (KueUpdate.heard(this, context, intent, Updates::busy) { Report.note("update $it") }) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            runCatching { context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            val said = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
            // "Session was abandoned" is KueBooks itself clearing an update it had waiting, once the newer version is
            // already on. Not a failure, so not written in the report.
            if (status == PackageInstaller.STATUS_FAILURE_ABORTED && "abandoned" in said.lowercase()) return
            // Tried again the next time KueBooks opens. Said in plain words beside Android's own.
            val plain =
                when {
                    "rejected" in said.lowercase() ->
                        "Android's \"Update this app?\" question was closed without Update"
                    "verification" in said.lowercase() -> "the phone's own security check (Play Protect) stopped it"
                    else -> "it didn't go on"
                }
            Report.note("update didn't go on: " + plain + " (" + said + ")")
        }
    }
}

/** Sees through a download that the app was left in the middle of, and looks for a new version once a day. */
class UpdateJob : KueUpdateJob() {
    override fun fetch() {
        Report.init(this)
        Updates.seeThrough(applicationContext)
    }

    override fun look() {
        Report.init(this)
        Updates.checkAndFetch(applicationContext)
    }
}

/**
 * After an update pressed by hand: KueBooks closes while it goes on, then opens again by itself when "Display over
 * other apps" is allowed; without it, a notice says it is on and a tap opens KueBooks. Only within 10 minutes of
 * Update, so an update put on after KueBooks was left doesn't open it. Every update, including one that went on by
 * itself, gives the "KueBooks … is on" notice.
 */
object Reopen {
    private const val WITHIN_MS = 10 * 60_000L

    fun handed(context: Context, latest: Updates.Latest) {
        context
            .getSharedPreferences("updates-reopen", Context.MODE_PRIVATE)
            .edit()
            .putLong("at", System.currentTimeMillis())
            .putInt("build", latest.code)
            .putString("name", latest.name)
            .apply()
    }

    fun afterUpdate(context: Context) {
        Updates.daily(context)
        val prefs = context.getSharedPreferences("updates-reopen", Context.MODE_PRIVATE)
        val at = prefs.getLong("at", 0L)
        val name = prefs.getString("name", null) ?: BuildConfig.VERSION_NAME
        if (BuildConfig.VERSION_CODE >= prefs.getInt("build", 0)) prefs.edit().clear().apply()
        val byHand = at != 0L && System.currentTimeMillis() - at <= WITHIN_MS
        // After Update pressed: opened again by itself where Android allows it: with "Display over other apps" on, an
        // app may open its screen from behind (Android's own list of exceptions).
        if (byHand && Updates.mayReopen(context)) {
            val opened = runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }
            if (opened.isFailure)
                Report.note("update on, but KueBooks couldn't open itself again: " + opened.exceptionOrNull()?.message)
        }
        // Every update gives the notice, including the ones that went on by themselves.
        val shown = if (byHand) name else BuildConfig.VERSION_NAME
        // Not allowed yet (Android 13 on): kept, and shown the moment it is.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            context.getSharedPreferences("notices", Context.MODE_PRIVATE).edit().putString("missed", shown).apply()
            Report.note("update on, notice kept back: notices aren't allowed yet")
            return
        }
        show(context, shown, byHand)
    }

    /** Whether to ask to show notices: Android 13 on, not allowed yet and never asked. Marks it asked. */
    fun mayAsk(context: Context): Boolean {
        if (BuildConfig.STORE || Build.VERSION.SDK_INT < 33) return false
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            return false
        val prefs = context.getSharedPreferences("notices", Context.MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return false
        prefs.edit().putBoolean("asked", true).apply()
        return true
    }

    /** Notices have just been allowed: the one an update couldn't show comes up now. */
    fun catchUp(context: Context) {
        val prefs = context.getSharedPreferences("notices", Context.MODE_PRIVATE)
        val missed = prefs.getString("missed", null) ?: return
        prefs.edit().remove("missed").apply()
        show(context, missed, true)
    }

    private fun show(context: Context, shown: String, byHand: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel("updates", "Updates", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val isInteractive = context.getSystemService(PowerManager::class.java).isInteractive
        val notice =
            NotificationCompat.Builder(context, "updates")
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(context)
                .addAction(R.drawable.kue_status, "Open", open)
                .setContentTitle("KueBooks " + shown + " is on")
                .setContentText("Tap to open KueBooks.")
                .setContentIntent(open)
                .setAutoCancel(true)
                // After Update pressed it goes after 10 minutes; after an update that went on by itself it stays until
                // seen.
                .setTimeoutAfter(if (byHand) WITHIN_MS else 0L)
                // After one that went on by itself with the screen off, or with the app not in use, it makes no sound.
                .setSilent(!byHand && (KueUpdate.unseen(context) || !isInteractive))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
        runCatching { manager.notify(4242, notice) }
            .onFailure { Report.note("update on, but the notice couldn't show: " + it.message) }
    }
}

/** Android saying a newer KueBooks is now on. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Reopen.afterUpdate(context.applicationContext)
    }
}

/**
 * Every KueBooks notice in the Kue look: the app's own coloured logo beside it and its yellow on the small sign, not
 * Android's plain letter in a circle.
 */
fun NotificationCompat.Builder.kueLook(context: Context): NotificationCompat.Builder =
    setLargeIcon(ContextCompat.getDrawable(context, R.drawable.kue_app_books)?.toBitmap(192, 192))
        .setColor(0xFFFFD23F.toInt())
        // A tap on any KueBooks notice opens KueBooks. A notice that goes somewhere of its own sets that after this.
        .setContentIntent(
            PendingIntent.getActivity(
                context,
                70,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
