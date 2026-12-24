// v2026.12.24
package art.kquinn.kuephone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Times in the phone's own style: 24 hour or 12 hour as set in the phone's Date and time settings, everywhere KuePhone
 * shows one.
 */
object Clocks {
    var full by mutableStateOf(true)
        private set

    /** Reads the phone's setting again. */
    fun look(context: Context) {
        full = DateFormat.is24HourFormat(context)
    }

    /** The phone tells of a change to its clock or its style as it is made, so it shows at once. */
    fun follow(context: Context) {
        look(context)
        runCatching {
            ContextCompat.registerReceiver(
                context.applicationContext,
                object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        look(c)
                        Nav.resumes++
                    }
                },
                IntentFilter(Intent.ACTION_TIME_CHANGED).apply {
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                    addAction(Intent.ACTION_DATE_CHANGED)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    /** "20:08", or "8:08" with [half] after it ("pm"). */
    fun figures(d: Date): String = SimpleDateFormat(if (full) "HH:mm" else "h:mm", Locale.UK).format(d)

    fun half(d: Date): String =
        if (full) "" else if (SimpleDateFormat("H", Locale.UK).format(d).toInt() < 12) "am" else "pm"

    /** "20:08" or "8:08pm". */
    fun at(d: Date): String = figures(d) + half(d)

    /** A forecast's "14:00" as "14:00" or "2pm" ("8:14am" when it isn't on the hour). */
    fun of(stamp: String): String {
        if (full) return stamp
        val h = stamp.substringBefore(':').toIntOrNull() ?: return stamp
        val m = stamp.substringAfter(':', "00").take(2)
        return (if (h % 12 == 0) 12 else h % 12).toString() +
            (if (m == "00") "" else ":$m") +
            if (h < 12) "am" else "pm"
    }
}
