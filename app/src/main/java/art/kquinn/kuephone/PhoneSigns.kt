// v2026.12.25
package art.kquinn.kuephone

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueCard.cardTap

/**
 * The phone's own signs on a page, for when Android's are hidden: what has something to say, the signal, the battery.
 */
object PhoneSigns {
    /** Battery level (per cent) and whether it is charging. */
    private fun batteryNow(context: Context): Pair<Int, Boolean> = runCatching {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        (level * 100 / scale.coerceAtLeast(1)) to
            (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }
        .getOrDefault(-1 to false)

    /** Wi-Fi and mobile signal (0 to 4, or -1 when not connected or not known) and whether Bluetooth is on. */
    private data class Signals(val wifi: Int, val mobile: Int, val bluetooth: Boolean)

    private fun signals(context: Context): Signals {
        val wifi = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) -1
            else {
                val rssi = if (Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                when {
                    rssi == Int.MIN_VALUE -> 3
                    rssi >= -55 -> 4
                    rssi >= -66 -> 3
                    rssi >= -77 -> 2
                    rssi >= -88 -> 1
                    else -> 0
                }
            }
        }
            .getOrDefault(-1)
        val mobile = runCatching {
            if (Build.VERSION.SDK_INT >= 28)
                context.getSystemService(TelephonyManager::class.java).signalStrength?.level ?: -1
            else -1
        }
            .getOrDefault(-1)
        val bt = runCatching {
            context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
        }
            .getOrDefault(false)
        return Signals(wifi, mobile, bt)
    }

    @Composable
    fun Line(minute: Int) {
        val context = LocalContext.current
        val sig = remember(minute, Nav.resumes) { signals(context) }
        val (level, charging) = remember(minute, Nav.resumes) { batteryNow(context) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Apps with notifications, as their icons. Tap an app's icon: its newest notification opens (or the app).
            // Tap the rest of the line: the phone's notifications come down. The icons take what room is left once the
            // right-hand group (Bluetooth, Wi-Fi, signal, battery) has its own, so the battery never wraps.
            val noted =
                Dots.counts
                    .filterValues { it > 0 }
                    .keys
                    .mapNotNull { pkg -> Apps.all.firstOrNull { it.pkg == pkg } }
                    .take(7)
            Row(
                Modifier.weight(1f).clipToBounds(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (e in noted) Box(
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .cardTap(e.label) {
                            val note = Dots.notes[e.pkg]?.firstOrNull()
                            if (note?.open != null) Dots.open(context, note) else Apps.open(context, e.key, null, null)
                        }
                        .padding(2.dp)
                ) {
                    AppIcon(e.key, 20.dp)
                }
                Spacer(Modifier.weight(1f).height(24.dp).cardTap("Notifications") { pullDownNotifications(context) })
            }
            if (sig.bluetooth) KueSettings.Icon(BLUETOOTH, 16.dp, Pen.words, 2f)
            if (sig.wifi >= 0) Bars(sig.wifi, wifi = true)
            if (sig.mobile >= 0) Bars(sig.mobile, wifi = false)
            if (Phone.cardBattery && level >= 0)
                Text(
                    level.toString() + "%" + if (charging) " charging" else "",
                    color = Pen.words,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                )
        }
    }

    private const val BLUETOOTH = "M7 7l10 10-5 4V3l5 4L7 17"
    private const val WIFI = "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01"

    /** Signal as four bars, the ones reached bright (Wi-Fi with its fan beside them). */
    @Composable
    private fun Bars(level: Int, wifi: Boolean) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            if (wifi) {
                KueSettings.Icon(WIFI, 15.dp, Pen.words, 2f)
                Spacer(Modifier.width(2.dp))
            }
            for (b in 1..4) Box(
                Modifier.size(width = 3.dp, height = (3 + b * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (b <= level) Pen.words else Pen.words.copy(alpha = 0.25f))
            )
        }
    }
}
