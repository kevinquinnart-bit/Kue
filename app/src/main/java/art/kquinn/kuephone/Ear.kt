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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
    private fun running(c: Context): Int = runCatching {
        line(c)?.use {
            it.out.writeByte(CallEar.HELLO)
            it.out.flush()
            it.way.readInt()
        }
    }
        .getOrNull() ?: 0

    // Starting it

    private val lock = Any()

    /** Has it running, starting it if it has to: empty when it is, else why not. Never on the main thread. */
    fun ensure(c: Context): String {
        if (!can) return "Needs Android 12 or newer"
        synchronized(lock) {
            val v = running(c)
            if (v == CallEar.VERSION) return done(Now.READY, "")
            if (!paired(c)) return done(Now.NOT_SET, "Not set up")
            if (!onWifi(c)) return done(Now.WAITING, "Waiting for Wi-Fi")
            now = Now.STARTING
            return try {
                start(c)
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

    private fun wireless(c: Context): Boolean = Settings.Global.getInt(c.contentResolver, "adb_wifi_enabled", 0) == 1

    private fun wireless(c: Context, on: Boolean) =
        runCatching { Settings.Global.putInt(c.contentResolver, "adb_wifi_enabled", if (on) 1 else 0) }

    private fun start(c: Context) {
        val was = wireless(c)
        if (!was) {
            if (!mayAsk(c)) throw Told("Switch on Wireless debugging")
            wireless(c, true)
        }
        val p = prefs(c)
        try {
            val port = Find.connect(c, 20_000) ?: throw Told("Wireless debugging didn't answer")
            Adb.Shell(port, key(c)).use { sh ->
                begin(c, sh)
                if (!mayAsk(c)) {
                    // So it can switch Wireless debugging on for a moment by itself after the phone restarts.
                    val said = sh.run("pm grant ${c.packageName} android.permission.WRITE_SECURE_SETTINGS 2>&1")
                    if (said.isNotBlank()) Report.note("call listener, for restarts: " + said.trim().take(200))
                }
            }
        } finally {
            if (!was && !p.getBoolean("leaveOn", false)) wireless(c, false)
        }
        if (was || p.getBoolean("leaveOn", false)) return
        // On a few phones it goes when Wireless debugging does: there, that has to stay on.
        Thread.sleep(2_500)
        if (running(c) > 0) return
        Report.note("call listener: ends with Wireless debugging, so that stays on")
        p.edit().putBoolean("leaveOn", true).apply()
        wireless(c, true)
        val port = Find.connect(c, 20_000) ?: throw Told("Wireless debugging didn't answer")
        Adb.Shell(port, key(c)).use { begin(c, it) }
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

    private fun onWifi(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { n ->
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
        thread { ensure(c) }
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
        prefs(c).edit().clear().apply()
        done(Now.NOT_SET, "")
    }

    // Finding Wireless debugging on this phone

    private object Find {
        const val PAIR = "_adb-tls-pairing._tcp"
        const val CONNECT = "_adb-tls-connect._tcp"

        /** The port it is at, looked for up to [wait]. */
        fun connect(c: Context, wait: Long): Int? {
            fun known(): Int? =
                runCatching {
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
                    s.ports.toList().firstOrNull { Adb.answers(it) }?.let {
                        return it
                    }
                    Thread.sleep(400)
                }
            }
            return null
        }
    }

    /** The ports of this phone's own [kind] of service, as they are found; other phones on the Wi-Fi are left out. */
    private class Search(c: Context, kind: String, val found: (Int) -> Unit = {}) : Closeable {
        val ports: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        private val nsd = c.getSystemService(NsdManager::class.java)
        private val left = ArrayDeque<NsdServiceInfo>()
        private var asking = false

        private val listen =
            object : NsdManager.DiscoveryListener {
                override fun onServiceFound(s: NsdServiceInfo) {
                    synchronized(left) { left.addLast(s) }
                    next()
                }

                override fun onServiceLost(s: NsdServiceInfo) = Unit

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
                            if (mine && ports.add(s.port)) found(s.port)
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

    /** Whether KuePhone is looking for Android's pairing page. */
    var pairing by mutableStateOf(false)
        private set

    @SuppressLint("StaticFieldLeak") private var search: Search? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /**
     * Looks for Android's pairing page for ten minutes. Its digits are typed in KuePhone's notification, since the page
     * closes itself when another app is opened.
     */
    fun listenForPairing(context: Context) {
        val c = context.applicationContext
        search?.close()
        pairing = true
        note(c, "Set up call recording", "Now tap Pair device with pairing code", 0)
        search =
            Search(c, Find.PAIR) { port ->
                note(c, "Type the 6 digits here", "They are on the screen now, under Wi-Fi pairing code", port)
            }
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ stopPairing(c, clear = true) }, 600_000)
    }

    fun stopPairing(c: Context, clear: Boolean) {
        search?.close()
        search = null
        pairing = false
        main.removeCallbacksAndMessages(null)
        if (clear) c.getSystemService(NotificationManager::class.java).cancel(NOTE)
    }

    /** The digits typed in the notification. */
    internal fun typed(context: Context, text: String, port: Int) {
        val c = context.applicationContext
        val code = text.filter { it.isDigit() }
        if (code.length != 6) {
            note(c, "It needs all 6 digits", "They are on the screen, under Wi-Fi pairing code", port)
            return
        }
        note(c, "Setting up…", "", 0)
        thread {
            val k = key(c)
            val wrong = runCatching { Adb.pair(port, code, k) }.exceptionOrNull()
            if (wrong != null) {
                Report.note("pairing: $wrong")
                note(
                    c,
                    "That didn't work",
                    if (wrong is Adb.WrongCode) "Close the code, tap Pair device with pairing code again"
                    else "Tap Pair device with pairing code again, for new digits",
                    0,
                )
                // Its next page has a new port, which is looked for from the start.
                main.post { listenAgain(c) }
                return@thread
            }
            Report.note("paired with Wireless debugging")
            prefs(c).edit().putBoolean("paired", true).apply()
            CallTape.want(c, true)
            val why = ensure(c)
            main.post {
                stopPairing(c, clear = false)
                follow(c)
            }
            if (why.isEmpty()) note(c, "Call recording is on", "Your calls record by themselves from now on", 0)
            else note(c, "Paired, but not started yet", why, 0)
        }
    }

    private fun listenAgain(c: Context) {
        search?.close()
        search =
            Search(c, Find.PAIR) { port ->
                note(c, "Type the new 6 digits here", "They are on the screen now, under Wi-Fi pairing code", port)
            }
    }

    /** The notification; with [port], it has the place to type. */
    @SuppressLint("MissingPermission")
    private fun note(c: Context, title: String, text: String, port: Int) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("callear", "Setting up call recording", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
            }
        )
        val b =
            Notification.Builder(c, "callear")
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .setColor(0xFFFFD23F.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(CallTape.settings(c))
                .setAutoCancel(true)
        if (port > 0) {
            val reply =
                PendingIntent.getBroadcast(
                    c,
                    port,
                    Intent(c, EarCode::class.java).putExtra("port", port),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            b.addAction(
                Notification.Action.Builder(null, "Type the 6 digits", reply)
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
        Ear.typed(context, Ear.codeIn(i), i.getIntExtra("port", 0))
    }
}
