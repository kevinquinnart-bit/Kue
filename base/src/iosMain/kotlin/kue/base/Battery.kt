// v2026.12.25
package kue.base

import android.content.Intent
import android.os.BatteryManager
import kotlin.math.roundToInt
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryLevelDidChangeNotification
import platform.UIKit.UIDeviceBatteryState
import platform.UIKit.UIDeviceBatteryStateDidChangeNotification

/** How full the battery is and whether it is charging, told to whoever listens for it. */
internal object Battery {
    private var watching = false

    fun now(): Intent {
        val phone = UIDevice.currentDevice
        phone.batteryMonitoringEnabled = true
        val level = (phone.batteryLevel * 100).roundToInt()
        val state =
            when (phone.batteryState) {
                UIDeviceBatteryState.UIDeviceBatteryStateCharging -> BatteryManager.BATTERY_STATUS_CHARGING
                UIDeviceBatteryState.UIDeviceBatteryStateFull -> BatteryManager.BATTERY_STATUS_FULL
                UIDeviceBatteryState.UIDeviceBatteryStateUnplugged -> BatteryManager.BATTERY_STATUS_DISCHARGING
                else -> BatteryManager.BATTERY_STATUS_UNKNOWN
            }
        return Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, if (level < 0) -1 else level)
            .putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_STATUS, state)
    }

    fun watch() {
        if (watching) return
        watching = true
        for (name in
            listOf(
                UIDeviceBatteryLevelDidChangeNotification,
                UIDeviceBatteryStateDidChangeNotification,
            )) NSNotificationCenter.defaultCenter.addObserverForName(name, null, NSOperationQueue.mainQueue) { _ ->
            Doors.broadcast(Phone.app, now())
        }
    }
}
