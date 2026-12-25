// v2026.12.25
package android.bluetooth

import android.bluetooth.le.BluetoothLeScanner
import android.content.Context
import java.util.UUID
import kotlinx.cinterop.ObjCSignatureOverride
import kue.base.synchronized
import kue.base.toBytes
import kue.base.toNSData
import kue.parts.BluetoothDoor
import kue.parts.whole
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicWriteWithResponse
import platform.CoreBluetooth.CBCharacteristicWriteWithoutResponse
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBPeripheralStateConnected
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSError
import platform.Foundation.NSUUID
import platform.darwin.NSObject

object BluetoothProfile {
    const val STATE_DISCONNECTED = 0
    const val STATE_CONNECTING = 1
    const val STATE_CONNECTED = 2
    const val GATT = 7
}

object BluetoothStatusCodes {
    const val SUCCESS = 0
}

class BluetoothClass(val majorDeviceClass: Int) {
    object Device {
        object Major {
            const val WEARABLE = 0x0700
        }
    }
}

class BluetoothManager {
    val adapter = BluetoothAdapter()

    fun getConnectedDevices(kind: Int): List<BluetoothDevice> =
        if (!BluetoothDoor.on()) emptyList()
        else
            BluetoothDoor.central
                .retrieveConnectedPeripheralsWithServices(BluetoothDoor.worn.map { CBUUID.UUIDWithString(it) })
                .map { BluetoothDevice(it as CBPeripheral) }
}

class BluetoothAdapter {
    val isEnabled: Boolean
        get() = BluetoothDoor.on()

    val bluetoothLeScanner: BluetoothLeScanner?
        get() = if (isEnabled) BluetoothLeScanner() else null

    /** An iPhone doesn't tell apps what it is paired with. */
    val bondedDevices: Set<BluetoothDevice>
        get() = emptySet()

    /** [address] is the iPhone's own word for a thing it has met. */
    fun getRemoteDevice(address: String): BluetoothDevice {
        val known = BluetoothDoor.central.retrievePeripheralsWithIdentifiers(listOf(NSUUID(address)))
        return BluetoothDevice(
            known.firstOrNull() as? CBPeripheral ?: throw IllegalArgumentException("not met: $address")
        )
    }

    companion object {
        const val ACTION_REQUEST_ENABLE = "android.bluetooth.adapter.action.REQUEST_ENABLE"
        const val ACTION_STATE_CHANGED = "android.bluetooth.adapter.action.STATE_CHANGED"
    }
}

class BluetoothDevice(internal val self: CBPeripheral) {
    val address: String
        get() = self.identifier.UUIDString

    val name: String?
        get() = self.name

    val type: Int
        get() = DEVICE_TYPE_LE

    val bluetoothClass: BluetoothClass?
        get() = null

    fun connectGatt(
        context: Context,
        auto: Boolean,
        heard: BluetoothGattCallback,
        over: Int = TRANSPORT_LE,
    ): BluetoothGatt? {
        if (!BluetoothDoor.on()) return null
        val g = BluetoothGatt(this, heard)
        synchronized(BluetoothDoor.links) { BluetoothDoor.links.put(address, g) }?.leave()
        g.start()
        return g
    }

    override fun equals(other: Any?): Boolean = other is BluetoothDevice && other.address == address

    override fun hashCode(): Int = address.hashCode()

    companion object {
        const val DEVICE_TYPE_CLASSIC = 1
        const val DEVICE_TYPE_LE = 2
        const val TRANSPORT_LE = 2
    }
}

class BluetoothGattDescriptor internal constructor(val characteristic: BluetoothGattCharacteristic, val uuid: UUID) {
    var value: ByteArray? = null

    companion object {
        val ENABLE_NOTIFICATION_VALUE = byteArrayOf(1, 0)
        val DISABLE_NOTIFICATION_VALUE = byteArrayOf(0, 0)
    }
}

class BluetoothGattCharacteristic internal constructor(internal val self: CBCharacteristic) {
    val uuid: UUID = self.UUID.whole()

    /** The iPhone keeps these by the same numbers Android does. */
    val properties: Int
        get() = self.properties.toInt()

    var value: ByteArray? = null
    var writeType: Int = WRITE_TYPE_DEFAULT

    /** The one that turns telling on; the iPhone keeps it to itself, so it is stood in for here. */
    fun getDescriptor(which: UUID): BluetoothGattDescriptor? =
        if (which == TELL && properties and (PROPERTY_NOTIFY or PROPERTY_INDICATE) != 0)
            BluetoothGattDescriptor(this, which)
        else null

    companion object {
        const val PROPERTY_READ = 2
        const val PROPERTY_WRITE_NO_RESPONSE = 4
        const val PROPERTY_WRITE = 8
        const val PROPERTY_NOTIFY = 16
        const val PROPERTY_INDICATE = 32
        const val WRITE_TYPE_NO_RESPONSE = 1
        const val WRITE_TYPE_DEFAULT = 2
        private val TELL = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}

class BluetoothGattService
internal constructor(val uuid: UUID, val characteristics: List<BluetoothGattCharacteristic>) {
    fun getCharacteristic(which: UUID): BluetoothGattCharacteristic? = characteristics.firstOrNull { it.uuid == which }
}

abstract class BluetoothGattCallback {
    open fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {}

    open fun onServicesDiscovered(g: BluetoothGatt, status: Int) {}

    open fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {}

    open fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {}

    open fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {}

    open fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {}

    open fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {}

    open fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {}

    open fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {}
}

/** A link to one thing. */
class BluetoothGatt internal constructor(val device: BluetoothDevice, internal val heard: BluetoothGattCallback) {
    private val self = device.self
    private var gone = false
    private var toFind = 0
    private val reading = HashSet<UUID>()

    var services: List<BluetoothGattService> = emptyList()
        private set

    private val told =
        object : NSObject(), CBPeripheralDelegateProtocol {
            override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
                val all = peripheral.services.orEmpty().filterIsInstance<CBService>()
                toFind = all.size
                if (didDiscoverServices != null || all.isEmpty())
                    return heard.onServicesDiscovered(
                        this@BluetoothGatt,
                        if (didDiscoverServices == null) 0 else FAILED,
                    )
                all.forEach { peripheral.discoverCharacteristics(null, it) }
            }

            @ObjCSignatureOverride
            override fun peripheral(
                peripheral: CBPeripheral,
                didDiscoverCharacteristicsForService: CBService,
                error: NSError?,
            ) {
                if (--toFind > 0) return
                services =
                    peripheral.services.orEmpty().filterIsInstance<CBService>().map { s ->
                        BluetoothGattService(
                            s.UUID.whole(),
                            s.characteristics.orEmpty().filterIsInstance<CBCharacteristic>().map {
                                BluetoothGattCharacteristic(it)
                            },
                        )
                    }
                heard.onServicesDiscovered(this@BluetoothGatt, 0)
            }

            @ObjCSignatureOverride
            override fun peripheral(
                peripheral: CBPeripheral,
                didWriteValueForCharacteristic: CBCharacteristic,
                error: NSError?,
            ) {
                heard.onCharacteristicWrite(this@BluetoothGatt, mine(didWriteValueForCharacteristic), status(error))
            }

            @ObjCSignatureOverride
            override fun peripheral(
                peripheral: CBPeripheral,
                didUpdateNotificationStateForCharacteristic: CBCharacteristic,
                error: NSError?,
            ) {
                val d = mine(didUpdateNotificationStateForCharacteristic).getDescriptor(TELL) ?: return
                heard.onDescriptorWrite(this@BluetoothGatt, d, status(error))
            }

            @ObjCSignatureOverride
            override fun peripheral(
                peripheral: CBPeripheral,
                didUpdateValueForCharacteristic: CBCharacteristic,
                error: NSError?,
            ) {
                val c = mine(didUpdateValueForCharacteristic)
                val bytes = didUpdateValueForCharacteristic.value?.toBytes() ?: ByteArray(0)
                c.value = bytes
                val asked = synchronized(reading) { reading.remove(c.uuid) }
                if (asked) heard.onCharacteristicRead(this@BluetoothGatt, c, bytes, status(error))
                else heard.onCharacteristicChanged(this@BluetoothGatt, c, bytes)
            }
        }

    private fun status(error: NSError?) = if (error == null) GATT_SUCCESS else FAILED

    private fun mine(of: CBCharacteristic): BluetoothGattCharacteristic =
        services.flatMap { it.characteristics }.firstOrNull { it.self == of } ?: BluetoothGattCharacteristic(of)

    private val up: Boolean
        get() = !gone && self.state == CBPeripheralStateConnected

    internal fun start() {
        self.delegate = told
        BluetoothDoor.central.connectPeripheral(self, null)
    }

    internal fun ended(status: Int) {
        if (!gone) heard.onConnectionStateChange(this, status, BluetoothProfile.STATE_DISCONNECTED)
    }

    internal fun leave() {
        gone = true
        if (self.delegate === told) self.delegate = null
    }

    fun discoverServices(): Boolean {
        if (up) self.discoverServices(null)
        return up
    }

    fun getService(which: UUID): BluetoothGattService? = services.firstOrNull { it.uuid == which }

    /** An iPhone settles the size by itself as it connects. */
    fun requestMtu(most: Int): Boolean {
        if (!up) return false
        val size = self.maximumWriteValueLengthForType(CBCharacteristicWriteWithoutResponse).toInt() + 3
        heard.onMtuChanged(this, size, GATT_SUCCESS)
        return true
    }

    fun requestConnectionPriority(how: Int): Boolean = up

    fun setCharacteristicNotification(c: BluetoothGattCharacteristic, on: Boolean): Boolean = up

    fun writeDescriptor(d: BluetoothGattDescriptor, value: ByteArray): Int {
        if (!up) return FAILED
        self.setNotifyValue(value.firstOrNull() != 0.toByte(), d.characteristic.self)
        return GATT_SUCCESS
    }

    fun writeDescriptor(d: BluetoothGattDescriptor): Boolean = writeDescriptor(d, d.value ?: byteArrayOf(0, 0)) == 0

    fun writeCharacteristic(c: BluetoothGattCharacteristic, value: ByteArray, how: Int): Int {
        if (!up) return FAILED
        if (how != BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
            self.writeValue(value.toNSData(), c.self, CBCharacteristicWriteWithResponse)
            return GATT_SUCCESS
        }
        if (!self.canSendWriteWithoutResponse) return BUSY
        self.writeValue(value.toNSData(), c.self, CBCharacteristicWriteWithoutResponse)
        heard.onCharacteristicWrite(this, c, GATT_SUCCESS)
        return GATT_SUCCESS
    }

    fun writeCharacteristic(c: BluetoothGattCharacteristic): Boolean =
        writeCharacteristic(c, c.value ?: ByteArray(0), c.writeType) == GATT_SUCCESS

    fun readCharacteristic(c: BluetoothGattCharacteristic): Boolean {
        if (!up) return false
        synchronized(reading) { reading += c.uuid }
        self.readValueForCharacteristic(c.self)
        return true
    }

    fun disconnect() = BluetoothDoor.central.cancelPeripheralConnection(self)

    fun close() {
        leave()
        synchronized(BluetoothDoor.links) {
            if (BluetoothDoor.links[device.address] === this) BluetoothDoor.links.remove(device.address)
        }
    }

    companion object {
        const val GATT_SUCCESS = 0
        private const val FAILED = 257
        private const val BUSY = 201
        private val TELL = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
