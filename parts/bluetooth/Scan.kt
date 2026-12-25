// v2026.12.25
package android.bluetooth.le

import android.bluetooth.BluetoothDevice
import android.os.ParcelUuid
import kue.parts.BluetoothDoor
import kue.parts.whole
import platform.CoreBluetooth.CBAdvertisementDataLocalNameKey
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey
import platform.CoreBluetooth.CBUUID

class ScanFilter

class ScanSettings private constructor() {
    class Builder {
        fun setScanMode(mode: Int): Builder = this

        fun build(): ScanSettings = ScanSettings()
    }

    companion object {
        const val SCAN_MODE_LOW_POWER = 0
        const val SCAN_MODE_BALANCED = 1
        const val SCAN_MODE_LOW_LATENCY = 2
    }
}

class ScanRecord internal constructor(val deviceName: String?, val serviceUuids: List<ParcelUuid>?)

class ScanResult internal constructor(val device: BluetoothDevice, val scanRecord: ScanRecord?, val rssi: Int)

abstract class ScanCallback {
    open fun onScanResult(callbackType: Int, result: ScanResult) {}

    open fun onBatchScanResults(results: MutableList<ScanResult>) {}

    open fun onScanFailed(errorCode: Int) {}
}

class BluetoothLeScanner internal constructor() {
    fun startScan(of: List<ScanFilter>?, how: ScanSettings?, heard: ScanCallback) =
        BluetoothDoor.look { self, says, rssi ->
            val parts =
                (says[CBAdvertisementDataServiceUUIDsKey] as? List<*>)?.map { ParcelUuid((it as CBUUID).whole()) }
            val record = ScanRecord(says[CBAdvertisementDataLocalNameKey] as? String, parts)
            heard.onScanResult(1, ScanResult(BluetoothDevice(self), record, rssi))
        }

    fun stopScan(heard: ScanCallback) = BluetoothDoor.stop()
}
