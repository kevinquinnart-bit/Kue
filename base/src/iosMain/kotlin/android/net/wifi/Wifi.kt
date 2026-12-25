// v2026.12.25
package android.net.wifi

/** The phone's Wi-Fi, which an iPhone minds by itself. */
class WifiManager {
    class WifiLock internal constructor() {
        var isHeld = false
            private set

        fun setReferenceCounted(to: Boolean) {}

        fun acquire() {
            isHeld = true
        }

        fun release() {
            isHeld = false
        }
    }

    class MulticastLock internal constructor() {
        var isHeld = false
            private set

        fun setReferenceCounted(to: Boolean) {}

        fun acquire() {
            isHeld = true
        }

        fun release() {
            isHeld = false
        }
    }

    val isWifiEnabled = true

    fun createWifiLock(how: Int, name: String): WifiLock = WifiLock()

    fun createMulticastLock(name: String): MulticastLock = MulticastLock()

    companion object {
        const val WIFI_MODE_FULL = 1
        const val WIFI_MODE_FULL_HIGH_PERF = 3
        const val WIFI_MODE_FULL_LOW_LATENCY = 4
    }
}
