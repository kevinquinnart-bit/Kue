// v2026.12.31
package art.kquinn.kuehome

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The Wi-Fi lights and plugs themselves: finding them on the home network, and telling them things. */
object LanLink {
    var finding by mutableStateOf(false)
        private set

    /** A Hue bridge that is waiting for its round button to be pressed: where it is and its number. */
    var bridge by mutableStateOf<Pair<String, String>?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val links = ConcurrentHashMap<String, Link>()
    private val http = OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS).build()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("lan", Context.MODE_PRIVATE)

    /** Where each was last seen on the Wi-Fi, by its own number. */
    private fun ip(c: Context, address: String): String? = prefs(c).getString("ip:" + spot(address), null)

    private fun spot(address: String): String = Lan.id(address).let { if (Lan.make(address) == Make.HUE) it.substringBefore('-') else it }

    private fun keep(c: Context, t: NetThing) = prefs(c).edit().putString("ip:" + spot(t.address), t.ip).apply()

    // Finding

    /** Looks for about five seconds, every make at once. New ones are added; how many is handed to [onDone]. */
    fun find(context: Context, onDone: (Int) -> Unit = {}) {
        if (finding) return
        finding = true
        val app = context.applicationContext
        scope.launch {
            val got = runCatching { look(app) }.onFailure { Report.note("looking on the Wi-Fi: " + it.message) }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                var added = 0
                for (t in got) if (Lights.byAddress(t.address) == null) {
                        Lights.addNet(t)
                        added++
                    }
                finding = false
                Report.note("on the Wi-Fi: " + got.joinToString { it.make.word + " " + it.name }.ifEmpty { "nothing" })
                onDone(added)
            }
        }
    }

    private suspend fun look(app: Context): List<NetThing> {
        val out = Collections.synchronizedMap(LinkedHashMap<String, NetThing>())
        fun got(t: NetThing?) {
            if (t == null) return
            out[t.address] = t
            keep(app, t)
        }
        val wifi = app.getSystemService(WifiManager::class.java)
        val held = runCatching { wifi?.createMulticastLock("kuehome")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
        val seen = Collections.synchronizedSet(HashSet<String>())
        val nsd = app.getSystemService(NsdManager::class.java)
        val hearing = ArrayList<NsdManager.DiscoveryListener>()
        try {
            val jobs = ArrayList<Job>()
            fun shout(ask: ByteArray, port: Int, to: String? = null, hearOn: Int = 0, take: (String, ByteArray) -> Unit) {
                jobs += scope.launch {
                    runCatching {
                        (if (hearOn > 0) MulticastSocket(hearOn) else DatagramSocket()).use { s ->
                            s.broadcast = true
                            s.soTimeout = 400
                            val where = if (to != null) listOf(InetAddress.getByName(to)) else everyone()
                            val until = System.currentTimeMillis() + 4_500
                            var asked = 0L
                            val buf = ByteArray(4096)
                            while (System.currentTimeMillis() < until) {
                                if (System.currentTimeMillis() - asked > 1_300) {
                                    asked = System.currentTimeMillis()
                                    for (w in where) runCatching { s.send(DatagramPacket(ask, ask.size, w, port)) }
                                }
                                val p = DatagramPacket(buf, buf.size)
                                if (runCatching { s.receive(p) }.isFailure) continue
                                runCatching { take(p.address.hostAddress.orEmpty(), buf.copyOf(p.length)) }
                            }
                        }
                    }
                }
            }
            shout(Lan.wizAsk, Lan.WIZ_PORT) { ip, b -> got(Lan.wizFound(ip, String(b))) }
            shout(Lan.lifxAsk, Lan.LIFX_PORT) { ip, b -> got(Lan.lifxFound(ip, b)) }
            shout(Lan.kasaAsk, 9999) { ip, b -> got(Lan.kasaFound(ip, b)) }
            shout(Lan.yeelightAsk, 1982, "239.255.255.250") { _, b -> got(Lan.yeelightFound(String(b))) }
            shout(Lan.goveeAsk, 4001, "239.255.255.250", 4002) { _, b -> got(Lan.goveeFound(String(b))) }
            // The ones that say on the network who they are.
            for (type in listOf("_wled._tcp", "_hue._tcp", "_shelly._tcp", "_http._tcp")) {
                val l =
                    object : NsdManager.DiscoveryListener {
                        override fun onServiceFound(s: NsdServiceInfo) {
                            val n = s.serviceName.lowercase()
                            if (type == "_http._tcp" && !n.startsWith("shelly") && !n.startsWith("tasmota")) return
                            scope.launch { where(nsd, s)?.let { ip -> if (seen.add(ip)) runCatching { tellMe(app, ip).forEach(::got) } } }
                        }

                        override fun onServiceLost(s: NsdServiceInfo) {}

                        override fun onDiscoveryStarted(t: String) {}

                        override fun onDiscoveryStopped(t: String) {}

                        override fun onStartDiscoveryFailed(t: String, e: Int) {}

                        override fun onStopDiscoveryFailed(t: String, e: Int) {}
                    }
                runCatching { nsd?.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l) }.onSuccess { hearing += l }
            }
            jobs.forEach { it.join() }
            delay(600)
        } finally {
            for (l in hearing) runCatching { nsd?.stopServiceDiscovery(l) }
            runCatching { held?.release() }
        }
        return out.values.toList()
    }

    /** The address that reaches everything on each network the phone is on. */
    private fun everyone(): List<InetAddress> =
        runCatching { NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { n -> n.interfaceAddresses.mapNotNull { it.broadcast } } }.getOrDefault(emptyList()).ifEmpty { listOf(InetAddress.getByName("255.255.255.255")) }

    private val oneAtATime = kotlinx.coroutines.sync.Mutex()

    /** Android answers one of these at a time. */
    @Suppress("DEPRECATION")
    private suspend fun where(nsd: NsdManager?, s: NsdServiceInfo): String? {
        oneAtATime.lock()
        try {
            val d = kotlinx.coroutines.CompletableDeferred<String?>()
            nsd?.resolveService(
                s,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, e: Int) {
                        d.complete(null)
                    }

                    override fun onServiceResolved(i: NsdServiceInfo) {
                        d.complete(i.host?.hostAddress)
                    }
                },
            ) ?: return null
            return kotlinx.coroutines.withTimeoutOrNull(2_500) { d.await() }
        } finally {
            oneAtATime.unlock()
        }
    }

    private fun get(url: String, body: String? = null, put: Boolean = false): String? =
        runCatching {
                val r = Request.Builder().url(url)
                if (body != null) body.toRequestBody("application/json".toMediaType()).let { if (put) r.put(it) else r.post(it) }
                http.newCall(r.build()).execute().use { a -> if (a.isSuccessful) a.body.string() else null }
            }
            .getOrNull()

    /** Whatever is at one address on the Wi-Fi, asked in each make's way. */
    fun tellMe(context: Context, ip: String): List<NetThing> {
        val base = "http://$ip"
        fun <T> tried(f: () -> T?): T? = runCatching(f).getOrNull()
        tried { get("$base/shelly")?.let { Lan.shellyFound(ip, it) } }?.let { return listOf(it) }
        tried { get("$base/json/info")?.let { Lan.wledFound(ip, it) } }?.let { return listOf(it) }
        tried { get("$base/cm?cmnd=Status%200")?.let { Lan.tasmotaFound(ip, it) } }?.let { return listOf(it) }
        val hue = tried { get("$base/api/0/config")?.let { JsonParser.parseString(it).asJsonObject.get("bridgeid")?.asString } } ?: return emptyList()
        val key = prefs(context).getString("key:$hue", null)
        if (key == null) {
            bridge = ip to hue
            return emptyList()
        }
        return tried { get("$base/api/$key/lights")?.let { Lan.hueLights(ip, hue, it) } }.orEmpty()
    }

    /** After the bridge's round button: its key is asked for, and its lights are added. */
    fun joinBridge(context: Context, onDone: (Boolean) -> Unit) {
        val (ip, id) = bridge ?: return
        val app = context.applicationContext
        scope.launch {
            val key = get("http://$ip/api", """{"devicetype":"kuehome#phone"}""")?.let { Lan.hueKey(it) }
            if (key != null) prefs(app).edit().putString("key:$id", key).apply()
            val got = if (key == null) emptyList() else tellMe(app, ip)
            withContext(Dispatchers.Main) {
                for (t in got) {
                    keep(app, t)
                    if (Lights.byAddress(t.address) == null) Lights.addNet(t)
                }
                if (key != null) bridge = null
                onDone(key != null)
            }
        }
    }

    /** One at an address typed in. */
    fun addAt(context: Context, ip: String, onDone: (Int) -> Unit) {
        val app = context.applicationContext
        scope.launch {
            val got = tellMe(app, ip.trim())
            withContext(Dispatchers.Main) {
                for (t in got) {
                    keep(app, t)
                    if (Lights.byAddress(t.address) == null) Lights.addNet(t)
                }
                onDone(got.size)
            }
        }
    }

    // Telling

    fun send(context: Context, light: Light, slot: String, bytes: ByteArray) = linkFor(context, light).queue(slot, bytes)

    suspend fun sendNow(context: Context, commands: List<Pair<Light, ByteArray>>): Set<String> {
        val done = Collections.synchronizedSet(HashSet<String>())
        commands.groupBy { it.first.address }.map { (a, list) -> scope.launch { val l = linkFor(context, list[0].first); if (list.all { l.tell(it.second) }) done += a } }.forEach { it.join() }
        return done
    }

    fun drop(address: String) {
        links.remove(address)
    }

    private fun linkFor(c: Context, l: Light): Link = links.getOrPut(l.address) { Link(c.applicationContext, l) }

    /** One light. While it is being told something, a newer order of the same kind takes the place of one waiting. */
    private class Link(val app: Context, l: Light) {
        val address = l.address
        val make = Lan.make(address)
        var state = NetState(l.on, Colours.r(l.colour), Colours.g(l.colour), Colours.b(l.colour), l.warmth, l.brightness, l.show == Show.WHITE)
        val waiting = LinkedHashMap<String, ByteArray>()
        var worker: Job? = null

        @Synchronized
        fun queue(slot: String, bytes: ByteArray) {
            waiting.remove(slot)
            waiting[slot] = bytes
            if (worker?.isActive == true) return
            worker =
                scope.launch {
                    while (true) {
                        val b = synchronized(this@Link) { waiting.entries.firstOrNull()?.let { waiting.remove(it.key) } } ?: break
                        val ok = tell(b)
                        withContext(Dispatchers.Main) { Lights.reach[address] = if (ok) Reach.READY else Reach.OUT_OF_REACH }
                        // Small lamps lose their way if they are told more than about ten things a second.
                        delay(60)
                    }
                }
        }

        fun tell(b: ByteArray): Boolean {
            state = Lan.next(state, b)
            val key = if (make == Make.HUE) prefs(app).getString("key:" + spot(address), "").orEmpty() else ""
            val said = Lan.say(make ?: return false, Lan.id(address), Lan.can(address), b, state, key)
            val ip = ip(app, address)
            if (ip != null && said.all { one(ip, it) }) return true
            // Not where it was: a router gives out new places now and then.
            val now = lookFor() ?: return false
            return said.all { one(now, it) }
        }

        private var looked = 0L

        private fun lookFor(): String? {
            if (System.currentTimeMillis() - looked < 60_000) return null
            looked = System.currentTimeMillis()
            val before = ip(app, address)
            kotlinx.coroutines.runBlocking { look(app) }
            return ip(app, address)?.takeIf { it != before }
        }

        private fun one(ip: String, s: Say): Boolean =
            when (s) {
                is Say.Web -> get("http://$ip" + s.path, s.body, s.put) != null
                is Say.Tcp ->
                    runCatching {
                            Socket().use { k ->
                                k.connect(InetSocketAddress(ip, s.port), 2_000)
                                k.soTimeout = 1_500
                                k.getOutputStream().apply { write(s.bytes); flush() }
                                // It has taken it once it answers; some are slow to, and that is no failure.
                                runCatching { k.getInputStream().read(ByteArray(512)) }
                            }
                        }
                        .isSuccess
                is Say.Udp ->
                    runCatching {
                            DatagramSocket().use { k ->
                                k.soTimeout = 450
                                val to = InetAddress.getByName(ip)
                                var heard = !s.answers
                                for (i in 1..3) {
                                    k.send(DatagramPacket(s.bytes, s.bytes.size, to, s.port))
                                    if (!s.answers) break
                                    if (runCatching { k.receive(DatagramPacket(ByteArray(1024), 1024)) }.isSuccess) {
                                        heard = true
                                        break
                                    }
                                }
                                heard
                            }
                        }
                        .getOrDefault(false)
            }
    }
}
