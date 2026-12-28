// v2026.12.25
package art.kquinn.kuephone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Folders that have gone from the home screen: deleted, or on a page that was taken away. For a week the last few are
 * kept, to be put back from the home screen's menu. Ones that went before they were kept here are looked for once in
 * the phone's daily backups, and asked about.
 */
object Lost {
    private const val KEEP = 5
    private const val DAYS = 7

    /** How many daily backups back they are looked for. */
    private const val BACK = 3
    private const val LOOKED = "lost:looked"
    private const val ASK = "lost:ask"

    private var prefs: SharedPreferences? = null
    private var kept by mutableStateOf<List<FolderItem>>(emptyList())

    /** The day each went. */
    private var went: Map<String, Long> = emptyMap()

    private fun key(): String = "lost:folders:" + Phone.activeProfile.ifEmpty { "Home" }

    private fun today(): Long = System.currentTimeMillis() / 86_400_000L

    private fun of(l: Layout): List<FolderItem> = (l.home + l.dock).filterIsInstance<FolderItem>()

    /** How many of the apps of [f] are in no folder on [l] now. */
    private fun loose(f: FolderItem, l: Layout): Int = f.apps.count { l.folderOf(it) == null }

    /** The ones that can be put back, the last to go first: most of their apps are still in no other folder. */
    val folders: List<FolderItem>
        get() {
            val l = Store.layout
            val from = today() - DAYS
            return kept.filter { f ->
                (went[f.id] ?: 0L) > from && loose(f, l).let { it > 1 && it * 2 >= f.apps.size }
            }
        }

    /** This home screen's own, from where they are kept: each profile has its own. */
    fun read(from: SharedPreferences?) {
        prefs = from
        kept = emptyList()
        went = emptyMap()
        runCatching {
            val o = JSONObject(from?.getString(key(), null) ?: return)
            val days = o.getJSONObject("went")
            went = days.keys().asSequence().associateWith { days.getLong(it) }
            kept = Layout.fromJson(o.getString("folders"))?.let { of(it) }.orEmpty()
        }
    }

    private fun keep(list: List<FolderItem>) {
        kept = list.distinctBy { it.id }.take(KEEP)
        went = kept.associate { it.id to (went[it.id] ?: today()) }
        val o = JSONObject().put("folders", Layout(home = kept).toJson()).put("went", JSONObject(went))
        prefs?.edit()?.putString(key(), o.toString())?.apply()
    }

    /** The home screen was [was] and is [now]: a folder that went is kept, and one that is back needn't be. */
    fun changed(was: Layout, now: Layout) {
        val here = of(now).map { it.id }.toSet()
        val gone = of(was).filter { it.id !in here && loose(it, now) > 1 }
        if (gone.isEmpty() && kept.none { it.id in here }) return
        for (f in gone) Report.note("folder " + f.name + " is off the home screen")
        keep(gone + kept.filter { it.id !in here })
    }

    /** KuePhone starts afresh: nothing from before is offered. */
    fun forget() {
        kept = emptyList()
        went = emptyMap()
        prefs?.edit()?.putBoolean(LOOKED, true)?.apply()
    }

    /**
     * Once: the folders the last few days' backups have and the home screen hasn't, asked about when nothing is open.
     */
    suspend fun look(context: Context) {
        val p = prefs ?: return
        if (SimpleLayout.on) return
        if (!p.getBoolean(LOOKED, false)) {
            val old =
                withContext(Dispatchers.IO) {
                    Backups.list(context).take(BACK).mapNotNull { f -> Backups.home(f)?.let { Backups.day(f) to it } }
                }
            val l = Store.layout
            val names = of(l).map { it.name.trim().lowercase() }.toSet()
            val found =
                old.flatMap { (day, was) -> of(was).map { it to day } }
                    .distinctBy { it.first.id }
                    .filter { (f, _) -> l.folder(f.id) == null && f.name.trim().lowercase() !in names }
            if (found.isNotEmpty()) keep(kept + found.map { it.first })
            val asked = folders.firstOrNull()?.let { f -> found.firstOrNull { it.first.id == f.id } }
            p.edit().putBoolean(LOOKED, true).putString(ASK, asked?.second).apply()
            if (asked != null)
                Report.note("no folder " + asked.first.name + "; the backup of " + asked.second + " has it")
        }
        val day = p.getString(ASK, null) ?: return
        if (Nav.anythingOpen || Setup.showing) return
        p.edit().remove(ASK).apply()
        if (folders.isNotEmpty()) Nav.sheet = Sheet.FoldersBack(day)
    }

    /** The question: [day] is the day the first was still there. */
    @Composable
    fun Ask(day: String) {
        val list = folders
        val first = list.firstOrNull()
        if (first == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        Sheets.Frame(
            if (list.size == 1) first.name else "Folders",
            { FolderIcon(first, 40.dp) },
            "Not on your home screen",
        ) {
            KueSettings.Note(first.name + " was there on " + day + ", with " + first.holding() + ".", K.look)
            for (f in list) KueSettings.Do("Put back " + f.name, K.look, PhoneIcons.UNDO) { putBack(f) }
            KueSettings.Do(if (list.size == 1) "Leave it off" else "Leave them off", K.look, KueSettings.Icons.CROSS) {
                Nav.sheet = null
            }
        }
    }

    /** [f] on the page showing again, with those of its apps that are in no other folder now. */
    fun putBack(f: FolderItem) {
        Nav.sheet = null
        Report.note("folder " + f.name + " put back")
        val l = Store.layout
        Where.put(f.copy(apps = f.apps.filter { l.folderOf(it) == null }))
        Host.clearGone()
    }
}
