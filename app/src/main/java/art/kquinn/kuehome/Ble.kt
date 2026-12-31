// v2026.12.31
package art.kquinn.kuehome

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Talking to the lights over Bluetooth, done so it keeps working. What this does that those apps are reviewed as not
 * doing:
 * - one connection per light, kept while KueHome is open, and let go of when it is left (Settings switch), so the light
 *   is free for the remote app, another phone, or the next time;
 * - every connection is closed in full before a new one is tried (a half-closed one is the usual reason a light stops
 *   answering until the phone's Bluetooth is turned off and on);
 * - three tries, with the phone's remembered list of the light's parts cleared between them;
 * - a dropped connection is noticed, and the next tap connects again by itself;
 * - quick changes (dragging round the colour wheel) are squeezed: only the newest colour waits to go, so the light
 *   never falls behind or chokes on a queue.
 */
@SuppressLint("MissingPermission")
object Ble {
    private val SERVICES =
        listOf(
                "0000fff0-0000-1000-8000-00805f9b34fb" to "0000fff3-0000-1000-8000-00805f9b34fb",
                "0000ffe0-0000-1000-8000-00805f9b34fb" to "0000ffe1-0000-1000-8000-00805f9b34fb",
            )
            .map { UUID.fromString(it.first) to UUID.fromString(it.second) }

    /** The phone's own standard parts, never the light's controls. */
    private val STANDARD = setOf("1800", "1801", "180a", "180f")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val links = HashMap<String, Link>()

    // Permissions and Bluetooth itself

    /** What Android must allow before KueHome can find and talk to lights. */
    fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allowed(context: Context): Boolean =
        permissions().all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun adapter(context: Context): BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter

    fun on(context: Context): Boolean = runCatching { adapter(context)?.isEnabled == true }.getOrDefault(false)

    // Finding lights

    val found = mutableStateListOf<Found>()
    var finding by mutableStateOf(false)
        private set

    var secondsLeft by mutableIntStateOf(0)
        private set

    private var findJob: Job? = null
    private var scanCallback: ScanCallback? = null

    /** Looks for lights for [seconds]. Known ones are added by themselves when that switch is on. */
    fun find(context: Context, seconds: Int = 12, onDone: (added: Int, others: Int) -> Unit = { _, _ -> }) {
        if (finding || !allowed(context) || !on(context)) return
        val scanner = adapter(context)?.bluetoothLeScanner ?: return
        found.clear()
        var added = 0
        val callback =
            object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) = seen(result)

                override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { seen(it) }

                override fun onScanFailed(errorCode: Int) {
                    Report.note("finding failed, Android code $errorCode")
                }

                fun seen(r: ScanResult) {
                    val name = r.scanRecord?.deviceName ?: runCatching { r.device.name }.getOrNull() ?: return
                    if (name.isBlank()) return
                    val address = r.device.address
                    val f = Found(address, name.trim(), Protocol.known(name), r.rssi)
                    scope.launch(Dispatchers.Main) {
                        val at = found.indexOfFirst { it.address == address }
                        if (at >= 0) found[at] = f
                        else {
                            found.add(f)
                            if (f.known) Report.note("found " + f.name + " (" + f.strength + ")")
                        }
                        if (f.known && Lights.addByItself && Lights.byAddress(address) == null) {
                            Lights.add(f)
                            added++
                            connect(context, address)
                        }
                    }
                }
            }
        scanCallback = callback
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(null, settings, callback) }
            .onFailure {
                Report.note("couldn't start finding: " + it.message)
                return
            }
        finding = true
        Report.note("finding lights for $seconds s")
        findJob =
            scope.launch(Dispatchers.Main) {
                for (s in seconds downTo 1) {
                    secondsLeft = s
                    delay(1000)
                }
                stopFinding(context)
                val others = found.count { !it.known && Lights.byAddress(it.address) == null }
                Report.note("finding done: " + found.count { it.known } + " lights, $others other things, $added added")
                onDone(added, others)
            }
    }

    fun stopFinding(context: Context) {
        findJob?.cancel()
        findJob = null
        scanCallback?.let { cb -> runCatching { adapter(context)?.bluetoothLeScanner?.stopScan(cb) } }
        scanCallback = null
        finding = false
        secondsLeft = 0
    }

    // Connections

    /** Connects to a saved light now, so it answers straight away when tapped. */
    fun connect(context: Context, address: String) {
        val light = Lights.byAddress(address) ?: return
        if (Lan.isNet(address)) return
        val link = linkFor(context, light)
        scope.launch { link.ready() }
    }

    fun connectAll(context: Context) {
        if (!allowed(context) || !on(context)) return
        Lights.list.filter { !Lan.isNet(it.address) }.forEachIndexed { i, l ->
            scope.launch {
                delay(i * 300L)
                linkFor(context, l).ready()
            }
        }
    }

    /** Queues [bytes] for [light]. A newer command of the same kind ([slot]) replaces one still waiting. */
    fun send(context: Context, light: Light, slot: String, bytes: ByteArray) {
        if (Lan.isNet(light.address)) return LanLink.send(context, light, slot, bytes)
        if (!allowed(context)) return
        linkFor(context, light).queue(slot, bytes)
    }

    /** Lets go of every light (KueHome left, with that switch on). */
    fun letGoAll() {
        synchronized(links) { links.values.toList() }.forEach { it.close("KueHome left") }
    }

    fun drop(address: String) {
        if (Lan.isNet(address)) return LanLink.drop(address)
        synchronized(links) { links.remove(address) }?.close("forgotten")
    }

    private fun linkFor(context: Context, light: Light): Link =
        synchronized(links) {
            links.getOrPut(light.address) { Link(context.applicationContext, light.address, light.btName) }
        }

    /**
     * For the timers, when KueHome may not be open: connect, send, and let go, all within [budgetMs]. Gives back the
     * addresses that took the command.
     */
    suspend fun sendNow(context: Context, commands: List<Pair<Light, ByteArray>>, budgetMs: Long = 8_000): Set<String> {
        val (net, near) = commands.partition { Lan.isNet(it.first.address) }
        if (net.isEmpty()) return sendNear(context, near, budgetMs)
        val there = scope.async { LanLink.sendNow(context, net) }
        return (if (near.isEmpty()) emptySet() else sendNear(context, near, budgetMs)) + there.await()
    }

    private suspend fun sendNear(
        context: Context,
        commands: List<Pair<Light, ByteArray>>,
        budgetMs: Long,
    ): Set<String> {
        if (!allowed(context) || !on(context)) return emptySet()
        val done = Collections.synchronizedSet(HashSet<String>())
        val jobs =
            commands
                .groupBy { it.first.address }
                .map { (address, list) ->
                    scope.launch {
                        val link = linkFor(context, list.first().first)
                        val ok =
                            withTimeoutOrNull(budgetMs) {
                                if (!link.ready(tries = 2)) return@withTimeoutOrNull false
                                list.all { link.writeNow(it.second) }
                            } == true
                        if (ok) done += address
                    }
                }
        jobs.forEach { it.join() }
        return done
    }

    /** One light's connection. Everything on it happens one step at a time. */
    private class Link(val context: Context, val address: String, val btName: String) {
        private val lock = Mutex()
        private var gatt: BluetoothGatt? = null
        private var control: BluetoothGattCharacteristic? = null
        private var noReply = false
        @Volatile private var isReady = false
        private var connected: CompletableDeferred<Boolean>? = null
        private var discovered: CompletableDeferred<Boolean>? = null
        private var written: CompletableDeferred<Boolean>? = null
        private val waiting = LinkedHashMap<String, ByteArray>()
        private var worker: Job? = null
        private val kind = Protocol.kindOf(btName)

        private fun setReach(r: Reach) {
            scope.launch(Dispatchers.Main) { Lights.reach[address] = r }
        }

        private val callback =
            object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        connected?.complete(true)
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        val wasReady = isReady
                        isReady = false
                        connected?.complete(false)
                        discovered?.complete(false)
                        written?.complete(false)
                        if (wasReady) {
                            Report.note("$btName dropped the connection (status $status)")
                            setReach(Reach.UNKNOWN)
                        }
                        if (g == gatt) {
                            runCatching { g.close() }
                            gatt = null
                            control = null
                        }
                    } else if (status != BluetoothGatt.GATT_SUCCESS) {
                        connected?.complete(false)
                    }
                }

                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    discovered?.complete(status == BluetoothGatt.GATT_SUCCESS)
                }

                override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    written?.complete(status == BluetoothGatt.GATT_SUCCESS)
                }
            }

        /** Connected and ready to take commands; connects first if need be. */
        suspend fun ready(tries: Int = 3): Boolean = lock.withLock { readyLocked(tries) }

        private suspend fun readyLocked(tries: Int): Boolean {
            if (isReady && gatt != null && control != null) return true
            val device: BluetoothDevice =
                runCatching {
                    (context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false).getRemoteDevice(
                        address
                    )
                }
                    .getOrNull() ?: return false
            setReach(Reach.CONNECTING)
            for (attempt in 1..tries) {
                closeLocked()
                val c = CompletableDeferred<Boolean>().also { connected = it }
                @Suppress("DEPRECATION")
                val g = runCatching {
                    device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                }
                    .getOrNull()
                if (g == null) {
                    Report.note("$btName: Android wouldn't start a connection")
                    delay(600)
                    continue
                }
                gatt = g
                val up = withTimeoutOrNull(9_000) { c.await() } == true
                if (!up) {
                    Report.note("$btName: no connection, try $attempt of $tries")
                    refresh(g)
                    closeLocked()
                    delay(700L * attempt)
                    continue
                }
                // The Lotus Lantern app waits a second here before asking what the light can do.
                delay(600)
                val d = CompletableDeferred<Boolean>().also { discovered = it }
                if (!g.discoverServices() || withTimeoutOrNull(8_000) { d.await() } != true) {
                    Report.note("$btName: connected but its controls didn't show, try $attempt of $tries")
                    refresh(g)
                    closeLocked()
                    delay(700L * attempt)
                    continue
                }
                val ch = pick(g)
                if (ch == null) {
                    Report.note(
                        "$btName: no control found. Parts: " +
                            g.services.joinToString { s ->
                                s.uuid.toString().substring(4, 8) +
                                    "[" +
                                    s.characteristics.joinToString(",") { it.uuid.toString().substring(4, 8) } +
                                    "]"
                            }
                    )
                    closeLocked()
                    setReach(Reach.OUT_OF_REACH)
                    return false
                }
                control = ch
                noReply = ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
                if (kind == Protocol.Kind.MELK)
                    for (line in Protocol.melkHello) {
                        writeLocked(line)
                        delay(1000)
                    }
                isReady = true
                setReach(Reach.READY)
                Report.note(
                    "$btName ready (" +
                        ch.uuid.toString().substring(4, 8) +
                        (if (noReply) ", quick writes" else "") +
                        ", try $attempt)"
                )
                return true
            }
            setReach(Reach.OUT_OF_REACH)
            return false
        }

        /** The light's control: the known one first, else any writable part outside the phone's standard ones. */
        private fun pick(g: BluetoothGatt): BluetoothGattCharacteristic? {
            for ((s, c) in SERVICES) g.getService(s)?.getCharacteristic(c)?.let {
                return it
            }
            val writable =
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
            return g.services
                .filter { it.uuid.toString().substring(4, 8) !in STANDARD }
                .flatMap { it.characteristics }
                .firstOrNull { it.properties and writable != 0 }
        }

        /** Clears the phone's remembered list of the light's parts (a known cure for a light that stops answering). */
        private fun refresh(g: BluetoothGatt) {
            runCatching { g.javaClass.getMethod("refresh").invoke(g) }
        }

        private fun closeLocked() {
            isReady = false
            gatt?.let { g ->
                runCatching { g.disconnect() }
                runCatching { g.close() }
            }
            gatt = null
            control = null
        }

        fun close(why: String) {
            scope.launch {
                lock.withLock {
                    if (gatt != null) Report.note("$btName let go ($why)")
                    waiting.clear()
                    closeLocked()
                }
                setReach(Reach.UNKNOWN)
            }
        }

        fun queue(slot: String, bytes: ByteArray) {
            synchronized(waiting) { waiting[slot] = bytes }
            if (worker?.isActive != true) worker = scope.launch { drain() }
        }

        private suspend fun drain() {
            while (true) {
                val next =
                    synchronized(waiting) { waiting.entries.firstOrNull()?.also { waiting.remove(it.key) } } ?: return
                // Null: the light couldn't be reached at all (three tries already made). False: reached, but the write
                // failed.
                val ok: Boolean? = lock.withLock { if (!readyLocked(3)) null else writeLocked(next.value) }
                if (ok == null) {
                    synchronized(waiting) { waiting.clear() }
                    scope.launch(Dispatchers.Main) {
                        Lights.told =
                            Lights.byAddress(address)?.name.orEmpty() + " isn't answering. Is it plugged in and near?"
                    }
                    return
                }
                if (!ok) {
                    Report.note("$btName didn't take " + next.key + ", connecting afresh")
                    // Once more after connecting afresh: the connection may have gone stale since the last tap.
                    val again = lock.withLock {
                        closeLocked()
                        readyLocked(2) && writeLocked(next.value)
                    }
                    if (!again) {
                        synchronized(waiting) { waiting.clear() }
                        scope.launch(Dispatchers.Main) {
                            Lights.told =
                                Lights.byAddress(address)?.name.orEmpty() +
                                    " isn't answering. Is it plugged in and near?"
                        }
                        return
                    }
                }
                delay(if (noReply) 35 else 15)
            }
        }

        suspend fun writeNow(bytes: ByteArray): Boolean = lock.withLock { readyLocked(2) && writeLocked(bytes) }

        @Suppress("DEPRECATION")
        private suspend fun writeLocked(command: ByteArray): Boolean {
            val g = gatt ?: return false
            val c = control ?: return false
            val bytes = Protocol.wire(btName, command)
            val type =
                if (noReply) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            val w = CompletableDeferred<Boolean>().also { written = it }
            val started =
                if (Build.VERSION.SDK_INT >= 33) {
                    runCatching {
                            g.writeCharacteristic(c, bytes, type) == BluetoothStatusCodes.SUCCESS
                        }
                        .getOrDefault(false)
                } else
                    runCatching {
                            c.writeType = type
                            c.value = bytes
                            g.writeCharacteristic(c)
                        }
                        .getOrDefault(false)
            if (!started) {
                // Android busy with the last write: wait a moment and try once more.
                delay(60)
                val again =
                    if (Build.VERSION.SDK_INT >= 33)
                        runCatching {
                                g.writeCharacteristic(c, bytes, type) == BluetoothStatusCodes.SUCCESS
                            }
                            .getOrDefault(false)
                    else
                        runCatching {
                                c.writeType = type
                                c.value = bytes
                                g.writeCharacteristic(c)
                            }
                            .getOrDefault(false)
                if (!again) return false
            }
            // Quick writes don't always hear back; waiting a short while is enough.
            val heard = withTimeoutOrNull(if (noReply) 250 else 1_500) { w.await() }
            return heard != false && (heard == true || noReply)
        }
    }
}
