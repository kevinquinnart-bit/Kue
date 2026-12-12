package art.kquinn.kuehome

// v0.1 (12 December 2026): the first KueHome.

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy report for Claude" in Settings: what KueHome sent, which
 * lights answered and which didn't, and Android's own codes when a connection failed.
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

    fun note(text: String) = synchronized(lines) {
        val line = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) + "  " + text
        lines += line
        while (lines.size > 400) lines.removeAt(0)
        runCatching { file?.writeText(lines.joinToString("\n")) }
    }

    fun text(context: Context): String = synchronized(lines) {
        "KueHome " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n" +
            "Android " + android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
            "Bluetooth: " + (if (Ble.on(context)) "on" else "off") + " · nearby devices " + (if (Ble.allowed(context)) "allowed" else "not allowed") +
            " · exact times " + (if (Times.exact(context)) "allowed" else "not allowed") + "\n" +
            "Lights: " + Lights.list.joinToString { it.name + " = " + it.btName + " (" + it.kind.name.lowercase() + ", " + (Lights.reach[it.address] ?: Reach.UNKNOWN).name.lowercase() + ")" }.ifEmpty { "none" } + "\n\n" +
            lines.takeLast(200).joinToString("\n")
    }
}
