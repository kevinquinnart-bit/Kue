// v2026.12.24
package art.kquinn.kuehealth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the watch said, and when. A null is something it didn't answer. */
class WatchRead(
    val name: String,
    val at: Instant,
    val battery: Int?,
    val now: Ido.Now?,
    val total: Ido.Total?,
    val heart: Ido.Points?,
    val oxygen: Ido.Points?,
    val slots: Ido.Slots? = null,
) {
    val anything: Boolean
        get() = now != null || total != null || heart != null || oxygen != null
}

/**
 * Reads a watch over Bluetooth: everything from the many makes that use VeryFit, and the heart rate from any that sends
 * it by Bluetooth's own rules. All others share through their own app and Health Connect. It never pairs, resets or
 * sets anything, and it leaves the watch's other link, the one for calls, alone.
 */
@SuppressLint("MissingPermission")
object WatchLink {
    var doing by mutableStateOf("")
        private set

    var read by mutableStateOf<WatchRead?>(null)
        private set

    var problem by mutableStateOf("")
        private set

    /** One seen nearby, to be picked. */
    class Near(val name: String, val address: String)

    var near by mutableStateOf<List<Near>>(emptyList())
        private set

    /** What was asked and answered, for "Copy problem report". The watch's address is never in it. */
    private val log = ArrayList<String>()

    private fun note(s: String) =
        synchronized(log) {
            log += s
            Unit
        }

    fun log(): String =
        synchronized(log) {
            "KueHealth " +
                BuildConfig.VERSION_NAME +
                " watch test · Android " +
                Build.VERSION.RELEASE +
                " · " +
                Build.MANUFACTURER +
                " " +
                Build.MODEL +
                "\n" +
                log.joinToString("\n") +
                WatchKeep.sleepLine()
        }

    val permissions: Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun allowed(context: Context): Boolean = permissions.all {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    fun clear() {
        read = null
        problem = ""
        near = emptyList()
    }

    private val one = Mutex()

    /**
     * Reads the watch. [keep]: what is read is put in Health Connect too. [quiet]: only the watch known already, no
     * looking around. True when it answered.
     */
    suspend fun go(context: Context, keep: Boolean = false, quiet: Boolean = false, pick: String? = null): Boolean {
        if (!one.tryLock()) return false
        try {
            return reading(context.applicationContext, if (keep) WatchKeep else null, quiet, pick)
        } finally {
            one.unlock()
        }
    }

    private suspend fun reading(app: Context, keep: WatchKeep?, quiet: Boolean, pick: String?): Boolean {
        near = emptyList()
        synchronized(log) { log.clear() }
        problem = ""
        val before = read
        if (!quiet) read = null
        doing = "Looking for your watch"
        try {
            val r = withContext(Dispatchers.IO) { find(app, keep, quiet, pick) }
            if (r != null && r.anything) {
                read = r
                return true
            } else if (quiet) read = before
            else if (problem.isEmpty() && near.isEmpty()) problem = "No watch found that KueHealth can read itself."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            note("stopped: " + e)
            problem = "Something stopped it. Copy problem report, below, says what."
        } finally {
            doing = ""
            Report.note("watch: " + if (problem.isEmpty()) "read" else problem)
            // Out of sight, a watch out of reach is nothing to say on the page.
            if (quiet) problem = ""
        }
        return false
    }

    /** Every device it could be, likeliest first, until one answers. */
    private suspend fun find(app: Context, keep: WatchKeep?, quiet: Boolean, pick: String?): WatchRead? {
        val manager = app.getSystemService(BluetoothManager::class.java)
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            problem = "Bluetooth is off. Turn it on and try again."
            return null
        }
        // The one just picked, or that answered last time.
        val known =
            (pick ?: WatchKeep.address(app))?.let { a -> runCatching { adapter.getRemoteDevice(a) }.getOrNull() }
        if (known != null)
            Talk(app, known, keep).all()?.let {
                if (it.anything) {
                    if (pick != null) WatchKeep.remember(app, pick)
                    return it
                }
            }
        if (quiet) return null
        if (pick != null) {
            problem = "It didn't share its readings."
            return null
        }
        // Paired with this phone, or held by another app on it now: the person's own, so asked straight away. Only
        // paired for calls comes last.
        val held = runCatching { manager.getConnectedDevices(BluetoothProfile.GATT) }.getOrDefault(emptyList())
        val paired = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        val own =
            (held + paired)
                .distinctBy { it.address }
                .filter { Ido.named(it.name) || wearable(it) }
                .sortedWith(compareBy({ !Ido.named(it.name) }, { it.type == BluetoothDevice.DEVICE_TYPE_CLASSIC }))
        note("own " + own.joinToString { it.name + " type " + it.type })
        var silent = ""
        for (d in own) if (d.address != known?.address) {
            val r = Talk(app, d, keep).all()
            if (r != null && r.anything) {
                WatchKeep.remember(app, d.address)
                return r
            }
            if (silent.isEmpty()) silent = d.name.orEmpty()
        }
        // Anything else nearby could be somebody else's: only ever read once it has been picked.
        doing("Looking nearby")
        near =
            nearby(adapter)
                .filter { n -> own.none { it.address == n.address } }
                .map { Near((it.name ?: "Watch"), it.address) }
                .sortedBy { it.name }
        if (near.isEmpty() && silent.isNotEmpty()) problem = "$silent didn't share its readings."
        return null
    }

    private suspend fun doing(what: String) = withContext(Dispatchers.Main) { doing = what }

    /** What the device calls itself: something worn. */
    private fun wearable(d: BluetoothDevice) =
        d.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE

    /** Watches and straps in reach that KueHealth has a way to read. */
    private suspend fun nearby(adapter: BluetoothAdapter): List<BluetoothDevice> {
        val scanner = adapter.bluetoothLeScanner ?: return emptyList()
        val seen = ConcurrentHashMap<String, BluetoothDevice>()
        val can = setOf(Ido.uuid(Ido.SERVICE), Ido.uuid(HeartService.HEART))
        val callback =
            object : ScanCallback() {
                override fun onScanResult(type: Int, r: ScanResult) {
                    val name = r.scanRecord?.deviceName ?: r.device.name
                    if (
                        (r.scanRecord?.serviceUuids.orEmpty().any { it.uuid in can } || Ido.named(name)) &&
                            seen.put(r.device.address, r.device) == null
                    )
                        note("seen nearby: $name")
                }

                override fun onScanFailed(code: Int) {
                    note("scan failed $code")
                }
            }
        runCatching {
            scanner.startScan(
                null,
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                callback,
            )
        }
            .onFailure {
                note("scan: " + it)
                return emptyList()
            }
        try {
            delay(8_000)
        } finally {
            runCatching { scanner.stopScan(callback) }
        }
        return seen.values.toList()
    }

    /** One conversation with one watch: everything on it happens one step at a time, and it lets go at the end. */
    private class Talk(val app: Context, val device: BluetoothDevice, val keep: WatchKeep?) {
        private val name = device.name ?: "Your watch"
        private val up = CompletableDeferred<Boolean>()
        @Volatile private var step = CompletableDeferred<Int>()
        private val answers = Channel<ByteArray>(Channel.UNLIMITED)
        private var g: BluetoothGatt? = null
        private var seq = 0x100
        @Volatile private var got: ByteArray? = null

        private val callback =
            object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, state: Int) {
                    note("link state $state, status $status")
                    if (state == BluetoothProfile.STATE_CONNECTED && status == 0) up.complete(true)
                    else if (state == BluetoothProfile.STATE_DISCONNECTED || status != 0) {
                        up.complete(false)
                        step.complete(-1)
                        answers.close()
                    }
                }

                override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                    note("size $mtu, status $status")
                    step.complete(status)
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    step.complete(status)
                }

                override fun onDescriptorWrite(gatt: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                    step.complete(status)
                }

                override fun onCharacteristicWrite(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    step.complete(status)
                }

                override fun onCharacteristicRead(
                    gatt: BluetoothGatt,
                    c: BluetoothGattCharacteristic,
                    value: ByteArray,
                    status: Int,
                ) {
                    got = value
                    step.complete(status)
                }

                @Suppress("DEPRECATION")
                @Deprecated("For phones before Android 13")
                override fun onCharacteristicRead(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    if (Build.VERSION.SDK_INT < 33) {
                        got = c.value?.copyOf()
                        step.complete(status)
                    }
                }

                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    c: BluetoothGattCharacteristic,
                    value: ByteArray,
                ) {
                    heard(value)
                }

                @Suppress("DEPRECATION")
                @Deprecated("For phones before Android 13")
                override fun onCharacteristicChanged(gatt: BluetoothGatt, c: BluetoothGattCharacteristic) {
                    if (Build.VERSION.SDK_INT < 33) heard((c.value ?: return).copyOf())
                }
            }

        private fun heard(b: ByteArray) {
            note("< " + hex(b))
            answers.trySend(b)
        }

        /** Does one thing and waits for the phone to say it is done: its status, or -2 when nothing came. */
        private suspend fun wait(ms: Long, act: () -> Boolean): Int {
            val s = CompletableDeferred<Int>().also { step = it }
            if (!act()) return -3
            return withTimeoutOrNull(ms) { s.await() } ?: -2
        }

        suspend fun all(): WatchRead? {
            withContext(Dispatchers.Main) { doing = "Asking $name" }
            try {
                @Suppress("DEPRECATION")
                val gatt = device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return null
                g = gatt
                if (withTimeoutOrNull(15_000) { up.await() } != true) {
                    note("no link")
                    return null
                }
                delay(400)
                wait(4_000) { gatt.requestMtu(247) }
                val found = wait(12_000) { gatt.discoverServices() }
                val service = gatt.getService(Ido.uuid(Ido.SERVICE))
                if (service == null) {
                    note("services $found: " + gatt.services.joinToString { it.uuid.toString().substring(4, 8) })
                    return standard(gatt)
                }
                note(
                    "parts " +
                        service.characteristics.joinToString {
                            it.uuid.toString().substring(4, 8) + ":" + it.properties
                        }
                )
                for (id in listOf(Ido.ANSWER, Ido.ANSWER_BULK)) service.getCharacteristic(Ido.uuid(id))?.let {
                    note("listen %04x: ".format(id) + listen(gatt, it))
                }
                val ask = service.getCharacteristic(Ido.uuid(Ido.ASK)) ?: return null
                val bulk = service.getCharacteristic(Ido.uuid(Ido.ASK_BULK))

                val battery = short(gatt, ask, Ido.BATTERY)?.let(Ido::battery)
                short(gatt, ask, Ido.INFO)
                val now = short(gatt, ask, Ido.LIVE)?.let(Ido::now)
                val day = long(gatt, ask, bulk, Ido.DAY)
                val heart =
                    long(gatt, ask, bulk, Ido.HEART)?.let { a ->
                        Ido.heart(a).also { h ->
                            note(
                                "beats: " +
                                    a.items +
                                    " said, " +
                                    a.data.size / 2 +
                                    " sent, last " +
                                    h?.list?.lastOrNull()?.let { it.value.toString() + " at " + it.second } +
                                    ", face " +
                                    now?.bpm
                            )
                        }
                    }
                val oxygen = long(gatt, ask, bulk, Ido.OXYGEN)?.let(Ido::oxygen)
                val read =
                    WatchRead(
                        name,
                        Instant.now(),
                        battery,
                        now,
                        day?.let(Ido::total),
                        heart,
                        oxygen,
                        day?.let(Ido::slots),
                    )
                if (keep != null && read.anything && keep.today(app, read)) older(gatt, ask, keep)
                return read
            } finally {
                g?.let {
                    runCatching { it.disconnect() }
                    runCatching { it.close() }
                }
            }
        }

        /** A make with no way of its own here: its heart rate now, if it sends that by Bluetooth's rules. */
        private suspend fun standard(gatt: BluetoothGatt): WatchRead? {
            val beat =
                gatt.getService(Ido.uuid(HeartService.HEART))?.getCharacteristic(Ido.uuid(HeartService.BEAT))
                    ?: return null
            val level =
                gatt.getService(Ido.uuid(HeartService.BATTERY))?.getCharacteristic(Ido.uuid(HeartService.LEVEL))?.let {
                    c ->
                    got = null
                    wait(4_000) { gatt.readCharacteristic(c) }
                    got
                }
            note("listen heart: " + listen(gatt, beat))
            clear()
            val bpm =
                withTimeoutOrNull(20_000) {
                    for (b in answers) HeartService.beat(b)?.let {
                        return@withTimeoutOrNull it
                    }
                    null
                }
            val at = LocalDateTime.now()
            val heart = bpm?.let {
                Ido.Points(at.toLocalDate(), listOf(Ido.Point(at.toLocalTime().toSecondOfDay().toLong(), it)))
            }
            // A second later, so the reading is never ahead of the clock it is kept by.
            val read = WatchRead(name, Instant.now().plusSeconds(1), HeartService.level(level), null, null, heart, null)
            if (keep != null && read.anything) keep.today(app, read)
            return read
        }

        /**
         * Whole days the watch has saved since it was last asked, and sleep. The watch is only told "had it", which
         * moves it on, once Health Connect has the readings; anything that goes wrong before then is asked for again
         * next time.
         */
        private suspend fun older(gatt: BluetoothGatt, ask: BluetoothGattCharacteristic, keep: WatchKeep) {
            if (keep.olderDue(app)) {
                var well = true
                for (type in listOf(Ido.DAY, Ido.HEART, Ido.OXYGEN)) for (n in 1..8) {
                    val a = once(gatt, ask, type, stop = false, saved = true)
                    if (a == null) {
                        well = false
                        break
                    }
                    if (a.items == 0) break
                    when (keep.saved(app, a)) {
                        true -> once(gatt, ask, type, stop = true, saved = true)
                        false -> {
                            well = false
                            break
                        }
                        null -> break
                    }
                }
                if (well) keep.olderDone(app)
            }
            if (keep.sleepDue(app))
                for (saved in listOf(false, true)) {
                    val had = HashSet<LocalDateTime>()
                    for (n in 1..5) {
                        val a = once(gatt, ask, Ido.SLEEP, stop = false, saved = saved) ?: break
                        val s = Ido.slept(a) ?: break
                        if (!had.add(s.start) || keep.saved(app, a) != true) break
                        once(gatt, ask, Ido.SLEEP, stop = true, saved = saved)
                    }
                    if (had.isNotEmpty()) break
                }
        }

        @Suppress("DEPRECATION")
        private suspend fun listen(gatt: BluetoothGatt, c: BluetoothGattCharacteristic): Int {
            gatt.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(Ido.uuid(0x2902)) ?: return -4
            val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            // Long, as the phone may first have to unlock the watch's pairing.
            return wait(12_000) {
                if (Build.VERSION.SDK_INT >= 33) gatt.writeDescriptor(d, on) == 0
                else {
                    d.value = on
                    gatt.writeDescriptor(d)
                }
            }
        }

        @Suppress("DEPRECATION")
        private suspend fun send(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, b: ByteArray): Boolean {
            val kind =
                if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            note("> " + hex(b))
            val s =
                wait(4_000) {
                    if (Build.VERSION.SDK_INT >= 33) gatt.writeCharacteristic(c, b, kind) == 0
                    else {
                        c.writeType = kind
                        c.value = b
                        gatt.writeCharacteristic(c)
                    }
                }
            if (s != 0) note("not sent: $s")
            return s == 0
        }

        /** Nothing left over from the question before. */
        private fun clear() {
            while (answers.tryReceive().isSuccess) {
                /* thrown away */
            }
        }

        private suspend fun short(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, ask: ByteArray): ByteArray? {
            clear()
            if (!send(gatt, c, ask)) return null
            return withTimeoutOrNull(3_000) {
                for (b in answers) if (b.size > 2 && b[0] == ask[0] && b[1] == ask[1]) return@withTimeoutOrNull b
                null
            }
        }

        /** Today's readings of one type; asked the other way when the first gets no answer. */
        private suspend fun long(
            gatt: BluetoothGatt,
            first: BluetoothGattCharacteristic,
            second: BluetoothGattCharacteristic?,
            type: Int,
        ): Ido.Answer? {
            for (c in listOfNotNull(first, second)) {
                val a = once(gatt, c, type, stop = false) ?: continue
                once(gatt, c, type, stop = true)
                return a
            }
            return null
        }

        private suspend fun once(
            gatt: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            type: Int,
            stop: Boolean,
            saved: Boolean = false,
        ): Ido.Answer? {
            clear()
            val n = seq++
            if (!send(gatt, c, Ido.today(type, n, stop, saved))) return null
            val gather = Ido.Gather()
            return withTimeoutOrNull(if (stop) 2_000 else 8_000) {
                for (b in answers) gather.add(b)?.let {
                    if (it.type == type && it.seq == n && it.stop == stop) return@withTimeoutOrNull it
                }
                null
            }
        }

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
