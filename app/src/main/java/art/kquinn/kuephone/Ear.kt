// v2026.12.25
package art.kquinn.kuephone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Keeps [CallEar] going: pairs KuePhone with the phone's own Wireless debugging once, with the person typing Android's
 * six digits, and starts it again by itself after the phone has restarted, as soon as there is Wi-Fi.
 */
object Ear {
    /** Android has what this needs from version 12. */
    val can: Boolean
        get() = Build.VERSION.SDK_INT >= 31 && !BuildConfig.STORE

    enum class Now {
        /** Never paired, or Android has forgotten it. */
        NOT_SET,
        STARTING,
        READY,
        /** Paired, and waiting for Wi-Fi since the phone restarted. */
        WAITING,
    }

    var now by mutableStateOf(Now.NOT_SET)
        private set

    /** What went wrong last, in a few words; empty when nothing did. */
    var trouble by mutableStateOf("")
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("callear", Context.MODE_PRIVATE)

    fun paired(c: Context): Boolean = prefs(c).getBoolean("paired", false)

    private fun key(c: Context): Adb.Key {
        prefs(c).getString("key", null)?.let { k ->
            runCatching {
                return Adb.Key.from(k)
            }
        }
        return Adb.Key.made().also { prefs(c).edit().putString("key", it.kept()).apply() }
    }

    // The line to it

    /** A line to the listener, once each end has proved itself. */
    class Line(private val s: Socket, val way: DataInputStream, val out: DataOutputStream) : Closeable by s

    fun line(c: Context): Line? {
        val p = prefs(c)
        val port = p.getInt("port", 0)
        val word = p.getString("word", null) ?: return null
        val s = Socket()
        return try {
            s.connect(InetSocketAddress("127.0.0.1", port), 1_500)
            s.soTimeout = 5_000
            s.tcpNoDelay = true
            val l = Line(s, DataInputStream(s.inputStream.buffered(32_768)), DataOutputStream(s.outputStream))
            if (Seal.call(l.way, l.out, Seal.bytes(word))) l else null.also { s.close() }
        } catch (_: IOException) {
            s.close()
            null
        }
    }

    /** Which version is running; 0 for none. */
    private fun running(c: Context): Int =
        runCatching {
            line(c)?.use {
                it.out.writeByte(CallEar.HELLO)
                it.out.flush()
                it.way.readInt()
            }
        }
            .getOrNull() ?: 0

    // Starting it

    private val lock = Any()

    /**
     * Has it running, starting it if it has to: empty when it is, else why not. [byHand]: the person asked for it, so
     * Android may ask them something. Never on the main thread.
     */
    fun ensure(c: Context, byHand: Boolean = false): String {
        if (!can) return "Needs Android 12 or newer"
        synchronized(lock) {
            lookedAt = SystemClock.elapsedRealtime()
            val v = running(c)
            if (v == CallEar.VERSION) {
                if (paired(c)) lasting(c, null)
                return done(Now.READY, "")
            }
            if (!paired(c)) return done(Now.NOT_SET, "Not set up")
            if (wifi(c) == null) return done(Now.WAITING, "Waiting for Wi-Fi")
            now = Now.STARTING
            return try {
                start(c, byHand)
                done(Now.READY, "")
            } catch (e: Adb.NotPaired) {
                prefs(c).edit().putBoolean("paired", false).apply()
                Report.note("call listener: no longer paired")
                done(Now.NOT_SET, "Android has forgotten KuePhone: set it up again")
            } catch (e: Exception) {
                Report.note("call listener: $e")
                done(Now.WAITING, e.message?.takeIf { e is Told } ?: "It wouldn't start")
            }
        }
    }

    private class Told(words: String) : IOException(words)

    private fun done(n: Now, why: String): String {
        now = n
        trouble = why
        return why
    }

    private fun mayAsk(c: Context) =
        c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private const val WIRELESS = "adb_wifi_enabled"

    /** Whether one of the phone's debugging switches is on; null where it can't be told: Android 17 says off to all. */
    private fun switch(c: Context, name: String): Boolean? =
        if (Settings.Global.getInt(c.contentResolver, name, 0) == 1) true
        else if (Build.VERSION.SDK_INT < 37) false else null

    /** Whether Wireless debugging is on now; null when that can't be told. */
    fun wireless(c: Context): Boolean? = switch(c, WIRELESS)

    /** The same for Developer options. */
    fun developer(c: Context): Boolean? = switch(c, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)

    private fun wireless(c: Context, on: Boolean) = runCatching {
        Settings.Global.putInt(c.contentResolver, WIRELESS, if (on) 1 else 0)
    }

    /** The Wi-Fi Android wouldn't have Wireless debugging on without asking about, so it isn't asked at every call. */
    @Volatile private var refused: Network? = null

    /** When the pairing was made, by the phone's own clock since it started. */
    @Volatile private var pairedAt = -1L

    /** Android writes a new pairing down a moment after it is made: asked sooner, it doesn't know it yet. */
    private fun shell(c: Context, port: Int): Adb.Shell {
        for (n in 1..12) {
            try {
                return Adb.Shell(port, key(c))
            } catch (e: Adb.NotPaired) {
                if (pairedAt < 0 || SystemClock.elapsedRealtime() - pairedAt > 30_000) throw e
                Thread.sleep(800)
            }
        }
        throw Adb.NotPaired()
    }

    private fun start(c: Context, byHand: Boolean) {
        val was = wireless(c) ?: (Find.connect(c, 4_000) != null)
        val net = wifi(c)
        var asked = false
        if (!was) {
            if (!mayAsk(c)) throw Told("Switch on Wireless debugging")
            if (!byHand && net == refused) throw Told(TRUST)
            wireless(c, true)
            Thread.sleep(1_000)
            // Android puts it straight back off on a Wi-Fi it hasn't been told to trust, and asks.
            asked = wireless(c) == false
            if (asked) note(c, "Android is asking about this Wi-Fi", "$TRUST. Recording calls needs it.")
        }
        val p = prefs(c)
        try {
            val port = Find.connect(c, if (asked) 45_000 else 20_000)
            refused = if (port == null && !was) net else null
            if (port == null && !was && wireless(c) == false) asked = true
            if (port == null) throw Told(if (asked) TRUST else "Wireless debugging didn't answer")
            if (asked) c.getSystemService(NotificationManager::class.java).cancel(NOTE)
            shell(c, port).use { sh ->
                begin(c, sh)
                if (!mayAsk(c)) {
                    // So it can switch Wireless debugging on for a moment by itself after the phone restarts.
                    val said = sh.run("pm grant ${c.packageName} android.permission.WRITE_SECURE_SETTINGS 2>&1")
                    if (said.isNotBlank()) Report.note("call listener, for restarts: " + said.trim().take(200))
                }
                lasting(c, sh)
                if (switch(c, Settings.Global.ADB_ENABLED) == null)
                    p.edit().putBoolean("usbOn", sh.run("settings get global adb_enabled").trim() == "1").apply()
            }
        } finally {
            if (!was && !p.getBoolean("leaveOn", false)) wireless(c, false)
        }
        if (was || p.getBoolean("leaveOn", false)) return
        // Android's shell ends with Wireless debugging unless USB debugging is on, and it with that: there, Wireless
        // debugging has to stay on.
        Thread.sleep(2_500)
        val outlives = running(c) > 0
        if (!usb(c)) p.edit().putBoolean("outlives", outlives).apply()
        if (outlives) return
        Report.note("call listener: ends with Wireless debugging, so that stays on")
        p.edit().putBoolean("leaveOn", true).apply()
        wireless(c, true)
        val port = Find.connect(c, 20_000) ?: throw Told("Wireless debugging didn't answer")
        shell(c, port).use { begin(c, it) }
    }

    private const val TRUST = "Tick Always allow on this network, then Allow"

    // Kept going

    private const val LIMIT = "adb_allowed_connection_time"

    /**
     * Android forgets a paired device after seven days, used or not, so the pairing would have to be made every week.
     * Its own switch for that is in Developer options (Disable adb authorisation timeout); this is the same, put back
     * as it was by [forget].
     */
    private fun lasting(c: Context, sh: Adb.Shell?) {
        val p = prefs(c)
        if (p.contains("limit")) return
        val was = Settings.Global.getString(c.contentResolver, LIMIT)
        if (was != "0") {
            if (mayAsk(c)) runCatching { Settings.Global.putString(c.contentResolver, LIMIT, "0") }
            else if (sh != null) sh.run("settings put global $LIMIT 0")
            if (Settings.Global.getString(c.contentResolver, LIMIT) != "0") {
                if (sh != null) Report.note("call listener: the pairing keeps Android's seven days")
                return
            }
        }
        p.edit().putString("limit", was.orEmpty()).apply()
    }

    private fun usb(c: Context): Boolean = switch(c, Settings.Global.ADB_ENABLED) ?: prefs(c).getBoolean("usbOn", false)

    /**
     * Whether it goes on when Wireless debugging goes off, as that does by itself away from this Wi-Fi: it does while
     * USB debugging is on as well.
     */
    fun stays(c: Context): Boolean = usb(c) || prefs(c).getBoolean("outlives", false)

    /** USB debugging on, so it goes on away from Wi-Fi. False where KuePhone isn't let: the person does it then. */
    fun stay(c: Context): Boolean {
        if (!mayAsk(c)) return false
        val p = prefs(c)
        if (runCatching { Settings.Global.putInt(c.contentResolver, Settings.Global.ADB_ENABLED, 1) }.isFailure)
            return false
        val left = p.getBoolean("leaveOn", false)
        p.edit().putBoolean("usb", true).putBoolean("usbOn", true).putBoolean("leaveOn", false).apply()
        thread {
            // Android's shell can start afresh for it.
            Thread.sleep(3_000)
            if (left) wireless(c, false)
            Thread.sleep(2_000)
            ensure(c, true)
        }
        return true
    }

    private var lookedAt = 0L

    /**
     * KuePhone is in front again. Android's page with the digits closes when it is left, so any typed now would be
     * wrong; and what hears the calls is looked at now and then, and started again when it has ended.
     */
    fun back(context: Context) {
        val c = context.applicationContext
        if (at == At.CODE) hunt(c)
        if (now != Now.READY || SystemClock.elapsedRealtime() - lookedAt < 600_000) return
        lookedAt = SystemClock.elapsedRealtime()
        thread { if (CallTape.wanted(c) && running(c) == 0) ensure(c) }
    }

    /** Starts the listener over the shell [sh], let go of so it stays when that closes. */
    private fun begin(c: Context, sh: Adb.Shell) {
        // One from an older KuePhone is asked to stop.
        runCatching {
            line(c)?.use {
                it.out.writeByte(CallEar.STOP)
                it.out.flush()
                it.way.read()
            }
        }
        val port = Random.nextInt(20_000, 30_000)
        val word = Seal.made()
        prefs(c).edit().putInt("port", port).putString("word", word).commit()
        val said = sh.run(command(c.applicationInfo.sourceDir, port, word))
        for (n in 1..40) {
            if (running(c) > 0) {
                Report.note("call listener started")
                return
            }
            Thread.sleep(250)
        }
        Report.note("call listener didn't start: " + said.trim().take(400) + sh.run("cat $LOG").trim().takeLast(600))
        throw IOException("the listener didn't start")
    }

    private const val LOG = "/data/local/tmp/kuephone_calls.log"

    /** Out of Android's own groups first, as those end together with Wireless debugging. */
    internal fun command(apk: String, port: Int, word: String): String =
        "pkill -x ${CallEar.NAME}; " +
            "KUE_PORT=$port KUE_WORD=$word CLASSPATH='$apk' setsid nohup sh -c '" +
            "for g in /acct /dev/cg2_bpf /sys/fs/cgroup; do echo \$\$ > \$g/cgroup.procs; done 2>/dev/null; " +
            "exec app_process /system/bin --nice-name=${CallEar.NAME} ${CallEar::class.java.name}" +
            "' </dev/null >$LOG 2>&1 &"

    // By itself

    private fun wifi(c: Context): Network? {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } == true
        }
    }

    private var following = false

    /** From now on it is started whenever it isn't running and there is Wi-Fi: once for each time that comes on. */
    @SuppressLint("MissingPermission")
    fun follow(context: Context) {
        val c = context.applicationContext
        if (following || !can) return
        if (!CallTape.wanted(c) || !paired(c)) return
        following = true
        val again =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    thread {
                        // A moment for Android to know the network itself.
                        Thread.sleep(3_000)
                        if (CallTape.wanted(c) && paired(c)) ensure(c)
                    }
                }
            }
        runCatching {
            c.getSystemService(ConnectivityManager::class.java)
                .registerNetworkCallback(
                    NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                    again,
                )
        }
            .onFailure { Report.note("call listener, Wi-Fi: " + it.message) }
        thread { if (ensure(c).isEmpty()) sayOut(c) }
    }

    /** Once: that it stops away from this Wi-Fi unless one more thing is on. */
    private fun sayOut(c: Context): Boolean {
        if (stays(c) || prefs(c).getBoolean("out", false)) return false
        prefs(c).edit().putBoolean("out", true).apply()
        note(c, "One more tap", "So calls record when you are out as well", to = CallTape.settings(c))
        return true
    }

    /** Looks at how it stands, for the settings. */
    fun look(c: Context) {
        if (now == Now.STARTING) return
        if (running(c) == CallEar.VERSION) done(Now.READY, "")
        else if (!paired(c)) now = Now.NOT_SET else now = Now.WAITING
    }

    /** Stopped, and KuePhone's key thrown away: nothing of it is left running. */
    fun forget(c: Context) {
        runCatching {
            line(c)?.use {
                it.out.writeByte(CallEar.STOP)
                it.out.flush()
                it.way.read()
            }
        }
        val p = prefs(c)
        // What was switched on for it goes back to how it was.
        if (mayAsk(c))
            runCatching {
                val limit = p.getString("limit", null)
                if (limit != null && limit != "0")
                    Settings.Global.putString(c.contentResolver, LIMIT, limit.ifEmpty { null })
                if (p.getBoolean("leaveOn", false)) wireless(c, false)
                if (p.getBoolean("usb", false))
                    Settings.Global.putInt(c.contentResolver, Settings.Global.ADB_ENABLED, 0)
            }
        p.edit().clear().apply()
        done(Now.NOT_SET, "")
    }

    // Finding Wireless debugging on this phone

    /** The tests' own phone, in place of looking for one. */
    internal var instead: (() -> Int?)? = null

    private object Find {
        const val PAIR = "_adb-tls-pairing._tcp"
        const val CONNECT = "_adb-tls-connect._tcp"

        /** The port it is at, looked for up to [wait]. */
        fun connect(c: Context, wait: Long): Int? = instead?.invoke() ?: look(c, wait)

        private fun look(c: Context, wait: Long): Int? {
            fun known(): Int? = runCatching {
                ProcessBuilder("getprop", "service.adb.tls.port").start().inputStream.readBytes().decodeToString()
            }
                .getOrNull()
                ?.trim()
                ?.toIntOrNull()
                ?.takeIf { it > 0 && Adb.answers(it) }
            val end = System.currentTimeMillis() + wait
            Search(c, CONNECT).use { s ->
                while (System.currentTimeMillis() < end) {
                    known()?.let {
                        return it
                    }
                    s.ports
                        .toList()
                        .firstOrNull { Adb.answers(it) }
                        ?.let {
                            return it
                        }
                    Thread.sleep(400)
                }
            }
            return null
        }
    }

    /** The ports of this phone's own [kind] of service, as they are found; other phones on the Wi-Fi are left out. */
    private class Search(
        c: Context,
        kind: String,
        val lost: (Int) -> Unit = {},
        val found: (Int) -> Unit = {},
    ) : Closeable {
        val ports: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        private val names = ConcurrentHashMap<String, Int>()
        private val nsd = c.getSystemService(NsdManager::class.java)
        private val left = ArrayDeque<NsdServiceInfo>()
        private var asking = false

        private val listen =
            object : NsdManager.DiscoveryListener {
                override fun onServiceFound(s: NsdServiceInfo) {
                    synchronized(left) { left.addLast(s) }
                    next()
                }

                override fun onServiceLost(s: NsdServiceInfo) {
                    val port = names.remove(s.serviceName) ?: return
                    ports -= port
                    lost(port)
                }

                override fun onDiscoveryStarted(t: String) = Unit

                override fun onDiscoveryStopped(t: String) = Unit

                override fun onStartDiscoveryFailed(t: String, e: Int) {
                    Report.note("looking for $t: $e")
                }

                override fun onStopDiscoveryFailed(t: String, e: Int) = Unit
            }

        init {
            runCatching { nsd.discoverServices(kind, NsdManager.PROTOCOL_DNS_SD, listen) }
                .onFailure { Report.note("looking for $kind: " + it.message) }
        }

        /** Android answers for one at a time. */
        private fun next() {
            val s =
                synchronized(left) {
                    if (asking) return
                    left.removeFirstOrNull()?.also { asking = true } ?: return
                }
            fun over() {
                synchronized(left) { asking = false }
                next()
            }
            runCatching {
                @Suppress("DEPRECATION")
                nsd.resolveService(
                    s,
                    object : NsdManager.ResolveListener {
                        override fun onServiceResolved(s: NsdServiceInfo) {
                            @Suppress("DEPRECATION") val at = s.host
                            val mine = runCatching {
                                NetworkInterface.getNetworkInterfaces().asSequence().any { i ->
                                    i.inetAddresses.asSequence().any { it.address.contentEquals(at?.address) }
                                }
                            }
                                .getOrDefault(false)
                            if (mine) {
                                s.serviceName?.let { names[it] = s.port }
                                if (ports.add(s.port)) found(s.port)
                            }
                            over()
                        }

                        override fun onResolveFailed(s: NsdServiceInfo, e: Int) = over()
                    },
                )
            }
                .onFailure { over() }
        }

        override fun close() {
            runCatching { nsd.stopServiceDiscovery(listen) }
        }
    }

    // Pairing

    private const val NOTE = 7004
    private const val CODE = "code"
    private const val AT = ":settings:fragment_args_key"

    /**
     * Android's own Wireless debugging page, by the way its Quick settings tile goes there when it is held. Null where
     * the phone's settings have no such tile.
     */
    internal fun tilePage(c: Context): Intent? = runCatching {
        val pm = c.packageManager
        val pkg =
            pm.resolveActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), 0)!!.activityInfo.packageName
        val tile =
            pm.getPackageInfo(pkg, PackageManager.GET_SERVICES or PackageManager.MATCH_DISABLED_COMPONENTS)
                .services
                .orEmpty()
                .first { "WirelessDebugging" in it.name }
        Intent(TileService.ACTION_QS_TILE_PREFERENCES)
            .setPackage(pkg)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(pkg, tile.name))
            .takeIf { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY) != null }
    }
        .getOrNull()

    /** Developer options, with its line [at] picked out where the phone does that. */
    internal fun optionsPage(at: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(AT, at)
            .putExtra(":settings:show_fragment_args", Bundle().apply { putString(AT, at) })

    /** Opened from its start each time, not as it was left. */
    private fun Intent.fresh() = addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private const val LINE = "toggle_adb_wireless"

    /** Opens Android's Wireless debugging page, or Developer options where there is no way straight to it. */
    fun openPage(c: Context): Boolean {
        val tile = tilePage(c)
        if (tile != null && runCatching { c.startActivity(tile.fresh()) }.isSuccess) {
            Report.note("pairing: Wireless debugging opened")
            return true
        }
        Report.note("pairing: Developer options opened" + if (tile == null) ", no way straight there" else "")
        return runCatching { c.startActivity(optionsPage(LINE).fresh()) }.isSuccess
    }

    /** How far the pairing has got. */
    enum class At {
        NOWHERE,
        /** Android's page with the digits isn't open yet. */
        LOOKING,
        /** It is, and they can be typed. */
        CODE,
        /** They have been. */
        WORKING,
    }

    var at by mutableStateOf(At.NOWHERE)
        private set

    @SuppressLint("StaticFieldLeak") private var search: Search? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /**
     * Looks for Android's page with the digits for ten minutes. They are typed in KuePhone's notification, since that
     * page closes itself when another app is opened: so nothing about the notification opens KuePhone until it is done.
     */
    fun hunt(context: Context, title: String = "Waiting for the 6 digits", loud: Boolean = false) {
        val c = context.applicationContext
        search?.close()
        at = At.LOOKING
        val page =
            PendingIntent.getActivity(
                c,
                NOTE,
                (tilePage(c) ?: optionsPage(LINE)).fresh(),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        note(c, title, "In Wireless debugging, tap Pair device with pairing code", to = page, quiet = !loud)
        search =
            Search(
                c,
                Find.PAIR,
                lost = { port -> main.post { if (at == At.CODE && port == showing) hunt(c) } },
            ) { port ->
                main.post {
                    if (at == At.LOOKING || at == At.CODE) {
                        Report.note("pairing: the page with the digits is open")
                        ask(c, port)
                    }
                }
            }
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ stopPairing(c, clear = true) }, 600_000)
    }

    /** Where the page now open takes its digits, and when they were last asked for. */
    private var showing = 0
    private var askedAt = 0L

    /** Asks for the digits, for whichever page of them is at [port]. */
    internal fun ask(c: Context, port: Int, title: String = "Type the 6 digits here") {
        showing = port
        askedAt = SystemClock.elapsedRealtime()
        at = At.CODE
        note(c, title, "Leave the page with the code open", port = port)
    }

    /** Shown again after a tap beside the button; not over and over, on a phone that does that tap by itself. */
    internal fun again(c: Context, port: Int) {
        if (SystemClock.elapsedRealtime() - askedAt > 1_000) ask(c, port)
    }

    private fun stopPairing(c: Context, clear: Boolean) {
        search?.close()
        search = null
        at = At.NOWHERE
        main.removeCallbacksAndMessages(null)
        if (clear) c.getSystemService(NotificationManager::class.java).cancel(NOTE)
    }

    /** The digits typed in the notification. */
    internal fun typed(context: Context, text: String, port: Int) {
        val c = context.applicationContext
        val code = text.filter { it.isDigit() }
        if (code.length != 6) {
            ask(c, port, "It needs all 6 digits")
            return
        }
        at = At.WORKING
        note(c, "Setting up…", "", quiet = true)
        thread {
            val wrong = runCatching { Adb.pair(port, code, key(c)) }.exceptionOrNull()
            if (wrong != null) {
                Report.note("pairing: $wrong" + (wrong.cause?.let { ", $it" } ?: ""))
                main.post { hunt(c, "Those digits didn't work. Try new ones", loud = true) }
                return@thread
            }
            Report.note("paired with Wireless debugging")
            pairedAt = SystemClock.elapsedRealtime()
            prefs(c).edit().putBoolean("paired", true).apply()
            CallTape.want(c, true)
            val why = ensure(c, true)
            main.post {
                stopPairing(c, clear = false)
                follow(c)
            }
            val to = CallTape.settings(c)
            when {
                why.isNotEmpty() -> note(c, "Paired, but not started yet", why, to = to)
                sayOut(c) -> {}
                else -> note(c, "Call recording is on", "Your calls record by themselves from now on", to = to)
            }
        }
    }

    /**
     * The notification. A tap on it goes [to] somewhere, if anywhere. With [port], it is for typing the digits: it
     * stays in sight until that is done, and a tap on the rest of it only shows it again.
     */
    @SuppressLint("MissingPermission")
    private fun note(
        c: Context,
        title: String,
        text: String,
        port: Int = 0,
        to: PendingIntent? = null,
        quiet: Boolean = false,
    ) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val channel = if (quiet) "callear_quiet" else "callear"
        nm.createNotificationChannel(
            NotificationChannel(
                    channel,
                    if (quiet) "Setting up call recording, in the background" else "Setting up call recording",
                    if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH,
                )
                .apply { setSound(null, null) }
        )
        val b =
            Notification.Builder(c, channel)
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .setColor(0xFFFFD23F.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(to)
                .setAutoCancel(port == 0)
        if (port > 0) {
            fun act(what: String, how: Int) =
                PendingIntent.getBroadcast(
                    c,
                    port,
                    Intent(c, EarCode::class.java).setAction(what).putExtra("port", port),
                    how or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val again = act(EarCode.SHOW, PendingIntent.FLAG_IMMUTABLE)
            val type = act(EarCode.TYPED, PendingIntent.FLAG_MUTABLE)
            b.setContentIntent(again)
                // What keeps it on the screen.
                .setFullScreenIntent(again, true)
                .setTimeoutAfter(300_000)
                .addAction(
                    Notification.Action.Builder(null, "Type the 6 digits", type)
                        .addRemoteInput(RemoteInput.Builder(CODE).setLabel("6 digits").build())
                        .build()
                )
        }
        runCatching { nm.notify(NOTE, b.build()) }.onFailure { Report.note("pairing notice: " + it.message) }
    }

    fun codeIn(i: Intent): String = RemoteInput.getResultsFromIntent(i)?.getCharSequence(CODE)?.toString().orEmpty()
}

/** Hears the six digits from the notification. */
class EarCode : BroadcastReceiver() {
    override fun onReceive(context: Context, i: Intent) {
        Boot.start(context)
        val port = i.getIntExtra("port", 0)
        if (i.action == SHOW) Ear.again(context.applicationContext, port) else Ear.typed(context, Ear.codeIn(i), port)
    }

    companion object {
        const val SHOW = "show"
        const val TYPED = "typed"
    }
}
