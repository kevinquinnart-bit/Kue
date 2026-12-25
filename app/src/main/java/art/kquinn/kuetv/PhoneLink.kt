// v2026.12.25
package art.kquinn.kuetv

import android.app.ActivityManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.ProxyInfo
import android.net.RouteInfo
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The phone's connection, for the TV's Irish players.
 *
 * On the phone, while its switch is on, KueTV fetches for those players over whatever connection the phone has, a VPN
 * app's included ([Relay], held by [RelayService]). On the TV, a VPN of KueTV's own that carries nothing itself tells
 * those players, and no other app, to fetch through the phone ([LinkVpn]). With the phone gone they are back on the
 * TV's own internet by themselves.
 *
 * Each shows the other that it holds the key the two sync with: the TV goes through no other phone, and the phone
 * fetches for no other device.
 */
object PhoneLink {
    const val NAME = "TV uses the phone's connection"
    const val PORT = 8772
    const val HELLO = "KueTV phone connection"
    private const val ON = "On: "
    private const val PRESS = "Press OK on the TV"
    private const val OPEN = "Open KueTV on the TV"
    private const val PHONE = "phone"
    private const val TV = "tv"

    /** Goes up when it is turned on or off here. */
    var changes by mutableIntStateOf(0)
        private set

    /** How it stands, for the line under the switch. */
    var stands by mutableStateOf("")
        private set

    private val main = Handler(Looper.getMainLooper())
    private val knocks = Semaphore(0)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("phoneLink", Context.MODE_PRIVATE)

    private fun show(text: String) {
        main.post { stands = text }
    }

    private fun changed() {
        main.post { changes++ }
    }

    /** Whether it is turned on here: lent, on a phone; used, on a TV. */
    fun isOn(context: Context): Boolean = prefs(context).getBoolean("on", false)

    /** What shows one device that the other holds the same key: a different word from the phone than from the TV. */
    internal fun proof(key: String, who: String): String =
        MessageDigest.getInstance("SHA-256").digest("$key phone connection $who".toByteArray()).joinToString("") {
            "%02x".format(it)
        }

    /** Looks now how things stand, rather than at the next turn. */
    fun knock() {
        knocks.release()
    }

    /** Waits for the next turn, or a knock. */
    internal fun rest(ms: Long) {
        runCatching { if (knocks.tryAcquire(ms, TimeUnit.MILLISECONDS)) Thread.sleep(300) }
        knocks.drainPermits()
    }

    /** Turned on or off by its switch. */
    fun turn(context: Context, on: Boolean) {
        val app = context.applicationContext
        val edit = prefs(app).edit().putBoolean("on", on)
        if (isTv(app)) {
            // Turned off here stays off, whatever the phone says next, until either switch turns it on again.
            edit.putBoolean("no", !on).apply()
            stands = if (on) "Looking for the phone…" else ""
            if (on) use(app, ask = true)
            knock()
        } else {
            edit.putBoolean("new", on).apply()
            stands = if (on) "Looking for the TV…" else ""
            if (on) lend(app)
            else {
                app.stopService(Intent(app, RelayService::class.java))
                thread(isDaemon = true) { runCatching { tellTv(app, on = false) } }
            }
        }
        changes++
    }

    /** Carries on after a restart or an update, when it was on. [ask]: KueTV is on the screen, so may ask leave. */
    fun resume(context: Context, ask: Boolean = false) {
        val app = context.applicationContext
        if (isOn(app)) if (isTv(app)) use(app, ask) else lend(app)
    }

    // On the phone

    private fun lend(app: Context) {
        runCatching { app.startForegroundService(Intent(app, RelayService::class.java)) }
            .onFailure { Report.note(NAME, "couldn't start: " + it.message) }
    }

    /** The TV's address, once it has shown it holds the key: no other device is fetched for. */
    @Volatile
    internal var lentTo = ""
        private set

    /** Where the phone's connection comes out: "Dublin, Ireland". */
    @Volatile internal var place = ""

    /** What the phone answers when asked something itself. */
    internal fun answer(context: Context, path: String, from: String): String? {
        val key = Sync.key(context)
        return when {
            path == "/hello" -> HELLO
            key.isNotEmpty() && path == "/tv?k=" + proof(key, TV) -> {
                lentTo = from
                HELLO + "\n" + place
            }
            else -> null
        }
    }

    /** Whether the phone is on Wi-Fi (or a cable), beside any VPN. */
    private fun atHome(context: Context): Boolean = runCatching {
        val connections = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        connections.allNetworks.any { n ->
            val c = connections.getNetworkCapabilities(n)
            c != null &&
                !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        }
    }
        .getOrDefault(true)

    /**
     * Tells the TV to use this phone, or to stop. The answer is what to show under the switch. [search]: the whole
     * Wi-Fi may be searched for the TV when it isn't where it was. Off the screen's thread.
     */
    internal fun tellTv(context: Context, on: Boolean, search: Boolean = true): String {
        val app = context.applicationContext
        val key =
            Sync.key(app).ifEmpty {
                return "Turn on Sync with other device first"
            }
        val mine = PhoneSetup.localAddress()
        if (mine == null || !atHome(app)) return "Not on Wi-Fi"
        val blocked = vpnInTheWay(app, mine)
        val tv =
            TvRemote.findTv(app, mine, search && !blocked)
                ?: return if (blocked) "The phone's VPN blocks the TV" else "TV not found"
        val new = isNew(app)
        val ask =
            "/through?on=" + (if (on) 1 else 0) + "&new=" + (if (new) 1 else 0) + "&p=$PORT&k=" + proof(key, PHONE)
        val said = Neighbours.ask(tv, TvRemote.PORT, ask, 3_000)?.second ?: return "TV not found"
        if (said.startsWith("<!doctype")) return "Update KueTV on the TV first"
        if (new) prefs(app).edit().putBoolean("new", false).apply()
        return said.trim()
    }

    /**
     * Whether a VPN app here keeps the phone from the home network: it takes in what is meant for home, and lets no app
     * go round it.
     */
    private fun vpnInTheWay(context: Context, mine: String): Boolean = runCatching {
        val home = PhoneSetup.besideVpn() ?: return false
        if (runCatching { Socket().use { home.bindSocket(it) } }.isSuccess) return false
        val connections = context.getSystemService(ConnectivityManager::class.java)
        val here = InetAddress.getByName(mine)
        val way =
            connections
                .getLinkProperties(connections.activeNetwork)
                ?.routes
                ?.filter { it.matches(here) }
                ?.maxByOrNull { it.destination.prefixLength } ?: return false
        Build.VERSION.SDK_INT < 33 || way.type == RouteInfo.RTN_UNICAST
    }
        .getOrDefault(false)

    /** Turned on by hand, and the TV not told yet. */
    internal fun isNew(context: Context): Boolean = prefs(context).getBoolean("new", false)

    /** Whether the TV has said it is waiting for someone at it. */
    internal fun waiting(tvSays: String): Boolean = tvSays == PRESS || tvSays == OPEN

    /** The phone's line: what the TV said, and where the phone's connection comes out. */
    internal fun lent(tvSays: String) =
        show(if (tvSays.startsWith(ON)) listed(tvSays.removePrefix(ON), place) else tvSays)

    private fun listed(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" · ")

    // On the TV

    /** The TV has to ask, once, whether KueTV may run a VPN: asked by the app's own screen. */
    var asking by mutableStateOf(false)
        private set

    /** The question has been put on the TV's screen, and not answered yet. */
    @Volatile private var onScreen = false

    /**
     * Held while the question goes up, and while KueTV comes to the front: neither happens part way through the other.
     */
    internal val turn = Any()

    /** Puts the question on the TV's screen, by [show]; answered at once where the TV has no need to ask it. */
    internal fun ask(context: Context, show: (Intent) -> Unit) {
        val question = VpnService.prepare(context) ?: return answered(context, true)
        synchronized(turn) {
            onScreen = true
            runCatching { show(question) }.onFailure { answered(context, false) }
        }
    }

    /**
     * While that question is up, KueTV opened afresh would close it unanswered. So KueTV comes to the front as it is,
     * the question still over it. False with no question: KueTV is then opened as usual.
     */
    internal fun raised(context: Context): Boolean =
        asking &&
            runCatching { context.getSystemService(ActivityManager::class.java).appTasks.first().moveToFront() }
                .isSuccess

    private var watching: Thread? = null
    @Volatile private var link: LinkVpn? = null

    /** What the players are told now: the phone, its port and the players' packages. Null while they aren't. */
    @Volatile private var told: Triple<String, Int, Set<String>>? = null

    /** The TV's VPN is on, with only the players in it: KueTV itself goes on as with none. */
    internal val playersOnly: Boolean
        get() = told != null

    /** The app in front, as the Home button watcher last heard. */
    @Volatile private var front = ""

    private fun phone(app: Context) = prefs(app).getString("phone", "").orEmpty()

    /** An app has come to the front on the TV: a player there has the phone asked for at once. */
    internal fun inFront(pkg: String) {
        if (pkg == front) return
        front = pkg
        if (watching != null) knock()
    }

    /** The phone asking this TV to use it, or to stop. The answer is shown on the phone. */
    internal fun asked(context: Context, phone: String, query: Map<String, String>): String {
        val app = context.applicationContext
        val key =
            Sync.key(app).ifEmpty {
                return "Turn on Sync with other device on the TV"
            }
        if (query["k"] != proof(key, PHONE)) return "Not synced with the TV yet"
        val p = prefs(app)
        if (query["on"] != "1") {
            p.edit().putBoolean("on", false).apply()
            changed()
            knock()
            return "Off"
        }
        if (Build.VERSION.SDK_INT < 29) return "The TV needs Android 10 or later"
        val new = query["new"] == "1"
        if (!new && p.getBoolean("no", false)) return "Turned off on the TV"
        val was = isOn(app)
        p.edit()
            .putString("phone", phone)
            .putInt("port", query["p"]?.toIntOrNull() ?: PORT)
            .putBoolean("on", true)
            .putBoolean("no", false)
            .apply()
        if (!was) changed()
        if (told == null) {
            if (otherVpn(app)) return "Turn off the TV's own VPN first"
            val here = TvRemote.inFront
            if (needsLeave(app, ask = new || here)) {
                if (new && !here) TvRemote.showKueTv(app)
                // Not every TV lets KueTV come to the front by itself: there it asks once it is opened.
                val seen = here || onScreen || HomeGuard.running != null || Settings.canDrawOverlays(app)
                return if (seen) PRESS else OPEN
            }
        }
        use(app, ask = false)
        knock()
        val names = players(app).values.distinct()
        return if (names.isEmpty()) "No Irish player on the TV yet" else ON + names.joinToString(", ")
    }

    /** Whether the TV hasn't yet let KueTV run a VPN; with [ask], KueTV's screen asks it. */
    private fun needsLeave(app: Context, ask: Boolean): Boolean {
        if (VpnService.prepare(app) == null) return false
        if (ask) main.post { asking = true }
        return true
    }

    /** The TV's question answered. One that closes with nothing being asked is no answer. */
    internal fun answered(context: Context, yes: Boolean) {
        if (!yes && !asking) return
        val app = context.applicationContext
        asking = false
        onScreen = false
        if (!yes) prefs(app).edit().putBoolean("on", false).putBoolean("no", true).apply() else resume(app)
        changes++
        knock()
    }

    /** The Irish players on this TV: each one's package, and its name. */
    internal fun players(context: Context): Map<String, String> {
        val irish = TvAppList.all.filter { it.country == TvAppList.IRELAND }
        return TvAppsOnDevice.onTv(context)
            .mapNotNull { (pkg, name) -> irish.firstOrNull { it.isApp(pkg, name) }?.let { pkg to it.title } }
            .toMap()
    }

    /** Another VPN on this TV, KueTV's own included. A device has room for one. */
    private fun otherVpn(app: Context): Boolean =
        Vpn.isOn ||
            Vpn.isTrying ||
            told == null &&
                runCatching {
                        val connections = app.getSystemService(ConnectivityManager::class.java)
                        @Suppress("DEPRECATION")
                        connections.allNetworks.any {
                            connections.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ==
                                true
                        }
                    }
                    .getOrDefault(false)

    /** Uses the phone from now on, whenever it answers. */
    private fun use(app: Context, ask: Boolean) {
        if (Build.VERSION.SDK_INT < 29) return show("Needs Android 10 or later")
        if (phone(app).isEmpty()) return show("Turn it on from KueTV on your phone")
        if (told == null && !otherVpn(app) && needsLeave(app, ask)) return show("Waiting for your OK")
        synchronized(this) {
            if (watching?.isAlive == true) return
            watching = thread(isDaemon = true, name = "phone-link") { watch(app) }
        }
    }

    @RequiresApi(29)
    private fun watch(app: Context) {
        // A player put on or taken off the TV.
        val hears =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = knock()
            }
        val apps =
            IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(hears, apps, Context.RECEIVER_EXPORTED)
            else app.registerReceiver(hears, apps)
        }
        val power = app.getSystemService(PowerManager::class.java)
        var misses = 0
        var silentSince = 0L
        while (isOn(app)) {
            val players = runCatching { players(app) }.getOrDefault(emptyMap())
            val otherOn = otherVpn(app)
            when {
                // With the TV's screen off the phone is left to sleep too.
                !power.isInteractive -> misses = 0
                otherOn -> {
                    misses = 0
                    leave("The TV's own VPN is on")
                }
                else -> {
                    val place = askPhone(app)
                    val now = SystemClock.elapsedRealtime()
                    if (place != null) {
                        misses = 0
                        runCatching { through(app, players, place) }
                    } else {
                        if (misses == 0) silentSince = now
                        misses++
                        if (givenUp(misses, now - silentSince, on = told != null)) leave("Phone not answering")
                    }
                }
            }
            // Often while a player is in front, less so while one could be, and seldom while KueTV is: each ask wakes
            // the phone.
            rest(
                when {
                    misses > 0 && (told != null || misses < 3) -> 1_000L
                    otherOn -> 15_000L
                    TvRemote.inFront -> 3 * 60_000L
                    front in players -> 10_000L
                    else -> 30_000L
                }
            )
        }
        runCatching { app.unregisterReceiver(hears) }
        leave("")
    }

    /**
     * Whether a phone that hasn't answered [misses] times running, for [silentMs], is given up on. A sleeping phone can
     * miss one or two. With the players [on] it, one that moves between Wi-Fi points gets a while longer: a player has
     * that much ready to show, and going back to the TV's own internet ends the programme.
     */
    internal fun givenUp(misses: Int, silentMs: Long, on: Boolean): Boolean = misses > 2 && (!on || silentMs > 12_000)

    /** Where the phone's connection comes out, or null when it isn't lending it. Shows the phone this TV's proof. */
    private fun askPhone(app: Context): String? {
        val (status, words) =
            Neighbours.ask(
                phone(app),
                prefs(app).getInt("port", PORT),
                "/tv?k=" + proof(Sync.key(app), TV),
                3_000,
            ) ?: return null
        return if (status == 200 && words.startsWith(HELLO)) words.substringAfter('\n', "").trim() else null
    }

    /** Tells the players to fetch through the phone, when they haven't been told so already. */
    @RequiresApi(29)
    private fun through(app: Context, players: Map<String, String>, place: String) {
        if (players.isEmpty()) return leave("No Irish player on this TV yet")
        val phone = phone(app)
        val port = prefs(app).getInt("port", PORT)
        val names = players.values.distinct().joinToString(", ")
        if (told != Triple(phone, port, players.keys)) {
            if (VpnService.prepare(app) != null) return leave("Turn this off and on again")
            val vpn = link ?: vpnService(app)
            if (vpn?.open(phone, port, players.keys) != true) return leave("This TV won't allow it")
            told = Triple(phone, port, players.keys)
            // Once, for the report: where the players come out, as the internet sees it through the phone.
            thread(isDaemon = true) {
                val seen = runCatching {
                    Vpn.where(Proxy(Proxy.Type.HTTP, InetSocketAddress(phone, port))).place
                }
                Report.note(NAME, names + ": " + seen.getOrElse { "couldn't check through the phone: " + it.message })
            }
        }
        show(listed(names, place))
    }

    /** The players are back on the TV's own internet. */
    private fun leave(why: String) {
        if (told != null) {
            told = null
            runCatching { link?.shut() }
            Report.note(NAME, listed("off", why))
        }
        show(why)
    }

    /** Another app's VPN has taken its place, or it was turned off in the TV's settings: off until turned on again. */
    internal fun pushedOut(context: Context) {
        told = null
        prefs(context).edit().putBoolean("on", false).putBoolean("no", true).apply()
        Report.note(NAME, "off: another VPN came on")
        changed()
        knock()
    }

    /** The TV's VPN, ready to be opened. */
    private fun vpnService(app: Context): LinkVpn? {
        val ready = CountDownLatch(1)
        val connection =
            object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    link = (binder as? LinkVpn.Door)?.vpn
                    ready.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    link = null
                }
            }
        main.post {
            runCatching { app.bindService(Intent(app, LinkVpn::class.java), connection, Context.BIND_AUTO_CREATE) }
        }
        ready.await(5, TimeUnit.SECONDS)
        return link
    }
}

/**
 * On the TV: a VPN with nothing in it but where to ask. The players named are told to fetch through the phone; no other
 * app is in it, and nothing passes through it.
 */
class LinkVpn : VpnService() {
    private var tunnel: ParcelFileDescriptor? = null

    inner class Door : Binder() {
        val vpn: LinkVpn
            get() = this@LinkVpn
    }

    /** Android's own hold on a VPN, or KueTV's. */
    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == SERVICE_INTERFACE) super.onBind(intent) else Door()

    /** Tells [players] to ask [phone]. False when the TV doesn't allow it. */
    @RequiresApi(29)
    @Synchronized
    fun open(phone: String, port: Int, players: Set<String>): Boolean {
        val builder =
            Builder()
                .setSession("KueTV")
                // An address the VPN has to have; nothing is ever at it.
                .addAddress("10.87.0.2", 32)
                .addRoute("10.87.0.1", 32)
                // What a player asks of itself stays with it.
                .setHttpProxy(ProxyInfo.buildDirectProxy(phone, port, listOf("localhost", "127.0.0.1")))
                .setMetered(false)
        // With no app named, every app would be in it.
        if (players.count { runCatching { builder.addAllowedApplication(it) }.isSuccess } == 0) return false
        val next =
            runCatching { builder.establish() }
                .onFailure { Report.note(PhoneLink.NAME, "refused by the TV: " + it.message) }
                .getOrNull() ?: return false
        shut()
        tunnel = next
        return true
    }

    @Synchronized
    fun shut() {
        runCatching { tunnel?.close() }
        tunnel = null
    }

    override fun onRevoke() {
        PhoneLink.pushedOut(this)
        shut()
        super.onRevoke()
    }

    override fun onDestroy() {
        shut()
        super.onDestroy()
    }
}

/** On the phone: fetches for the TV with KueTV's screens closed, with a notice that says so. */
class RelayService : Service() {
    private val relay =
        Relay(
            PhoneLink.PORT,
            { path, from -> PhoneLink.answer(this, path, from) },
            { it == PhoneLink.lentTo },
            onChange = { stayAwake() },
        )
    @Volatile private var going = true
    private var wifi: WifiManager.WifiLock? = null
    private var awake: PowerManager.WakeLock? = null
    private var amountSaidAt = 0L
    private val connections by lazy { getSystemService(ConnectivityManager::class.java) }

    /** Wi-Fi coming or going, and a VPN app turned on or off. */
    private class Hears : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = PhoneLink.knock()

        override fun onLost(network: Network) = PhoneLink.knock()
    }

    private val hears = listOf(Hears(), Hears())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val held = runCatching {
            Notices.hold(
                this,
                44,
                "Lending the TV this phone's connection",
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        }
        if (held.isFailure) {
            Report.note(PhoneLink.NAME, "couldn't start: " + held.exceptionOrNull()?.message)
            stopSelf()
            return
        }
        runCatching {
            connections.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                hears[0],
            )
            connections.registerDefaultNetworkCallback(hears[1])
        }
        thread(isDaemon = true, name = "phone-link") { keepTelling() }
    }

    /** Each time it is asked for, the TV is told at once. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PhoneLink.knock()
        return START_STICKY
    }

    /** Tells the TV when anything changes and now and then, and keeps an eye on where the phone comes out. */
    private fun keepTelling() {
        var said = ""
        var from: Network? = null
        var lookedAt = -HOUR
        var searchedAt = -HOUR
        while (going) {
            if (!relay.start()) Report.note(PhoneLink.NAME, "port " + PhoneLink.PORT + " is in use")
            val now = SystemClock.elapsedRealtime()
            // Searching the whole Wi-Fi for the TV is kept for when someone is waiting for it.
            val search = PhoneLink.isNew(this) || now - searchedAt > (if (TvRemote.inFront) MINUTE else HOUR / 2)
            if (search) searchedAt = now
            val tvSays = runCatching { PhoneLink.tellTv(this, on = true, search) }.getOrElse { "TV not found" }
            if (!going) return
            if (tvSays != said) Report.note(PhoneLink.NAME, "the TV: $tvSays")
            said = tvSays
            PhoneLink.lent(tvSays)
            val network = runCatching { connections.activeNetwork }.getOrNull()
            val stale = if (PhoneLink.place.isEmpty()) MINUTE else 10 * MINUTE
            if (network != null && (network != from || now - lookedAt > stale)) {
                val place = runCatching { Vpn.where().place }.getOrDefault("")
                from = network
                lookedAt = SystemClock.elapsedRealtime()
                if (place != PhoneLink.place) {
                    PhoneLink.place = place
                    Report.note(PhoneLink.NAME, "the phone comes out in " + place.ifEmpty { "an unknown place" })
                    // The TV asks again when told again.
                    continue
                }
            }
            // Sooner while the TV is being asked its question, or someone is looking at KueTV.
            PhoneLink.rest(if (PhoneLink.waiting(tvSays)) 4_000L else if (TvRemote.inFront) 20_000L else 5 * MINUTE)
        }
    }

    /** The phone keeps going with its screen off while something is being fetched, and rests when nothing is. */
    @Suppress("DEPRECATION")
    @Synchronized
    private fun stayAwake() {
        runCatching {
            if (relay.inUse) {
                if (awake?.isHeld == true) return
                val w =
                    wifi
                        ?: getSystemService(WifiManager::class.java)
                            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "kuetv:phone-link")
                            .also { it.setReferenceCounted(false) }
                wifi = w
                w.acquire()
                val a =
                    awake
                        ?: getSystemService(PowerManager::class.java)
                            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kuetv:phone-link")
                            .also { it.setReferenceCounted(false) }
                awake = a
                a.acquire(6 * HOUR)
            } else {
                if (wifi?.isHeld == true) wifi?.release()
                if (awake?.isHeld == true) awake?.release()
                val now = SystemClock.elapsedRealtime()
                val mb = relay.passed.get() / 1_048_576
                if (mb > 0 && now - amountSaidAt > 10 * MINUTE) {
                    amountSaidAt = now
                    relay.passed.set(0)
                    Report.note(PhoneLink.NAME, "$mb MB fetched for the TV")
                }
            }
        }
    }

    override fun onDestroy() {
        going = false
        PhoneLink.knock()
        hears.forEach { h -> runCatching { connections.unregisterNetworkCallback(h) } }
        relay.stop()
        stayAwake()
        super.onDestroy()
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
