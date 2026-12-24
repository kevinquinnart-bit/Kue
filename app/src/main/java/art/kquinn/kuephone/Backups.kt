// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/**
 * Backups. The same backup as Settings › Backup and sync › Save a backup file, and one kept on the phone each day by
 * itself: the last seven, so a bad change can be undone from any of the past week.
 */
object Backups {
    private const val KEEP = 7

    /** Everything a backup holds: the home screen showing, every setting (profiles included). */
    fun json(): JSONObject =
        JSONObject()
            .put("kuephone", 1)
            .put("version", BuildConfig.VERSION_NAME)
            .put("layout", Store.layout.toJson())
            .put("settings", Phone.export())

    private fun folder(context: Context) = File(context.filesDir, "backups").apply { mkdirs() }

    /** Today's backup, once a day, keeping the newest seven. Call off the main thread. */
    fun daily(context: Context) {
        runCatching {
            val f =
                File(folder(context), "KuePhone-" + SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date()) + ".json")
            if (f.exists()) return
            f.writeText(json().toString())
            list(context).drop(KEEP).forEach { it.delete() }
            Report.note("daily backup kept: " + f.name)
        }
            .onFailure { Report.note("daily backup failed: " + it.message) }
    }

    /** The backups kept on the phone, newest first. */
    fun list(context: Context): List<File> =
        folder(context)
            .listFiles { f -> f.name.startsWith("KuePhone-") && f.name.endsWith(".json") }
            .orEmpty()
            .sortedByDescending { it.name }

    /** Takes a kept backup away (Edit backups). */
    fun delete(file: File): Boolean = runCatching { file.delete() }.getOrDefault(false)

    /** A backup's size in words ("12 KB"). */
    fun size(file: File): String {
        val b = file.length()
        return if (b >= 1_000_000) String.format(Locale.UK, "%.2f MB", b / 1_000_000.0)
        else (b / 1000).coerceAtLeast(1).toString() + " KB"
    }

    /** The day a kept backup is from, in words. */
    fun day(file: File): String = runCatching {
        val d =
            SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(file.name.removePrefix("KuePhone-").removeSuffix(".json"))
        SimpleDateFormat("EEEE d MMMM", Locale.UK).format(d!!)
    }
        .getOrDefault(file.name)

    /** The home screen kept in [file], when it is that of the profile showing now. */
    fun home(file: File): Layout? = runCatching {
        val o = JSONObject(file.readText())
        fun name(s: String?) = s.orEmpty().ifEmpty { "Home" }
        if (name(o.optJSONObject("settings")?.optString("activeProfile")) != name(Phone.activeProfile)) null
        else Layout.fromJson(o.optString("layout"))
    }
        .getOrNull()

    /**
     * Puts back the home screen and settings from a backup [o]: KuePhone's own panels and the dashboard too, each in
     * its place. The other apps' widgets are numbered by Android on each phone, so those showing now stay. The home
     * screen being replaced is kept for Undo sort. False when [o] isn't a backup.
     */
    fun restore(context: Context, o: JSONObject): Boolean {
        if (!o.has("kuephone")) return false
        val restored = Layout.fromJson(o.optString("layout"))
        val now = Store.layout
        o.optJSONObject("settings")?.let { Phone.restore(context, it) }
        if (restored != null) {
            Phone.keepBeforeSort(now.toJson(), backup = true)
            Store.swap(restored.withWidgetsOf(now))
        }
        return true
    }
}
