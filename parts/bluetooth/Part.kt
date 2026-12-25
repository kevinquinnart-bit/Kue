// v2026.12.25
package kue.parts

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.util.UUID
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kue.base.Doors
import kue.base.Permissions
import kue.base.Phone
import kue.base.Services
import kue.base.synchronized
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCentralManagerScanOptionAllowDuplicatesKey
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationDenied
import platform.CoreBluetooth.CBManagerAuthorizationRestricted
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBManagerStateUnknown
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSThread
import platform.Foundation.create
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_create
import platform.posix.memcpy

internal fun NSData.bytes(): ByteArray =
    ByteArray(length.toInt()).also { out ->
        if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    }

internal fun ByteArray.data(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

/** A part's own name in full: the iPhone shortens the well-known ones to four letters. */
internal fun CBUUID.whole(): UUID {
    val s = UUIDString
    return UUID.fromString(
        when (s.length) {
            4 -> "0000$s-0000-1000-8000-00805F9B34FB"
            8 -> "$s-0000-1000-8000-00805F9B34FB"
            else -> s
        }
    )
}

/** The iPhone's Bluetooth: what is near, and the links the app has open. */
object BluetoothDoor {
    /** Parts a watch or strap has; an iPhone only tells of things held by other apps when asked for by these. */
    val worn = listOf("180A", "180D", "180F", "0AF0")
    val links = HashMap<String, BluetoothGatt>()
    private val queue = dispatch_queue_create("kue.bluetooth", null)

    /** Hears each thing found: itself, what it says of itself, and how strong it comes in. */
    @Volatile var found: ((CBPeripheral, Map<Any?, *>, Int) -> Unit)? = null
    private var asked: ((Boolean) -> Unit)? = null

    private val told =
        object : NSObject(), CBCentralManagerDelegateProtocol {
            override fun centralManagerDidUpdateState(central: CBCentralManager) {
                asked?.let { a ->
                    if (allowed || refused) {
                        asked = null
                        Phone.onMain { a(allowed) }
                    }
                }
                if (central.state != CBManagerStatePoweredOn)
                    synchronized(links) { links.values.toList() }.forEach { it.ended(8) }
            }

            override fun centralManager(
                central: CBCentralManager,
                didDiscoverPeripheral: CBPeripheral,
                advertisementData: Map<Any?, *>,
                RSSI: NSNumber,
            ) {
                found?.invoke(didDiscoverPeripheral, advertisementData, RSSI.intValue)
            }

            override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
                link(didConnectPeripheral)?.let {
                    it.heard.onConnectionStateChange(it, BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED)
                }
            }

            @ObjCSignatureOverride
            override fun centralManager(
                central: CBCentralManager,
                didFailToConnectPeripheral: CBPeripheral,
                error: NSError?,
            ) {
                link(didFailToConnectPeripheral)?.ended(133)
            }

            @ObjCSignatureOverride
            override fun centralManager(
                central: CBCentralManager,
                didDisconnectPeripheral: CBPeripheral,
                error: NSError?,
            ) {
                link(didDisconnectPeripheral)?.ended(if (error == null) 0 else 19)
            }
        }

    val central by lazy { CBCentralManager(told, queue) }

    private fun link(to: CBPeripheral) = synchronized(links) { links[to.identifier.UUIDString] }

    val allowed: Boolean
        get() = CBManager.authorization == CBManagerAuthorizationAllowedAlways

    val refused: Boolean
        get() =
            CBManager.authorization.let {
                it == CBManagerAuthorizationDenied || it == CBManagerAuthorizationRestricted
            }

    /** The iPhone asks by itself the first time Bluetooth is used. */
    fun ask(done: (Boolean) -> Unit) {
        if (allowed || refused) return done(allowed)
        asked = done
        central.state
    }

    /** Whether Bluetooth is on. Just after opening, the iPhone takes a moment to know. */
    fun on(): Boolean {
        if (!allowed) return false
        var tries = 0
        while (central.state == CBManagerStateUnknown && tries++ < 20) NSThread.sleepForTimeInterval(0.05)
        return central.state == CBManagerStatePoweredOn
    }

    fun look(to: (CBPeripheral, Map<Any?, *>, Int) -> Unit) {
        found = to
        central.scanForPeripheralsWithServices(null, mapOf(CBCentralManagerScanOptionAllowDuplicatesKey to true))
    }

    fun stop() {
        found = null
        central.stopScan()
    }
}

fun bluetooth() {
    val way = Permissions.Way({ BluetoothDoor.allowed }, { BluetoothDoor.refused }, { BluetoothDoor.ask(it) })
    Permissions.ways["android.permission.BLUETOOTH_SCAN"] = way
    Permissions.ways["android.permission.BLUETOOTH_CONNECT"] = way
    val manager = BluetoothManager()
    Services.makers[BluetoothManager::class] = { manager }
    Services.names[Context.BLUETOOTH_SERVICE] = BluetoothManager::class
    // An app can't turn Bluetooth on; the nearest it can go is the iPhone's Settings.
    Doors.more += { i ->
        (i.action == BluetoothAdapter.ACTION_REQUEST_ENABLE).also { if (it) Phone.open("app-settings:") }
    }
    if (BluetoothDoor.allowed) BluetoothDoor.central
}
