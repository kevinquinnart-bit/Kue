// v2026.12.25
package art.kquinn.kuecar

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy problem report" in Settings: DVSA's and Fuel Finder's
 * answers, reminders sent, and anything that went wrong. No keys and no secrets go in it.
 */
object Report {
    private val lines = ArrayList<String>()
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "report.txt")
        synchronized(lines) {
            lines.clear()
            runCatching { lines.addAll(file!!.readLines().takeLast(400)) }
        }
    }

    fun note(text: String) =
        synchronized(lines) {
            val line = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) + "  " + text
            lines += line
            while (lines.size > 400) lines.removeAt(0)
            runCatching { file?.writeText(lines.joinToString("\n")) }
        }

    fun text(): String =
        synchronized(lines) {
            "KueCar " +
                BuildConfig.VERSION_NAME +
                " (" +
                BuildConfig.VERSION_CODE +
                ")\n" +
                "Android " +
                Build.VERSION.RELEASE +
                " · " +
                Build.MANUFACTURER +
                " " +
                Build.MODEL +
                "\n" +
                "DVSA keys: " +
                (if (Garage.ready() && Garage.hasKeys()) "added" else "not added") +
                " · Fuel Finder keys: " +
                (if (Fuel.keyed) "added" else "not added") +
                " · reminders " +
                (if (Garage.remind) "on" else "off") +
                "\n" +
                "Cars: " +
                Garage.cars
                    .joinToString {
                        it.plate + " (" + it.tests.size + " tests, MOT " + it.motDue.ifEmpty { "not set" } + ")"
                    }
                    .ifEmpty { "none" } +
                "\nFuel: " +
                Fuel.stations.size +
                " stations" +
                "\n\n" +
                lines.takeLast(200).joinToString("\n")
        }
}
