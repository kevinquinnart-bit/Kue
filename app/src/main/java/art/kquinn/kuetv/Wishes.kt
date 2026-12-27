// v2026.12.27.4
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Programmes to record as soon as a guide lists them, on whichever channel. Looked for each time the guides are read.
 */
object Wishes {
    var changes by mutableIntStateOf(0)
        private set

    /** At most this many showings of one programme set at a time. */
    private const val MOST = 12

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("wishes", Context.MODE_PRIVATE)

    fun all(context: Context): List<String> =
        prefs(context).getString("all", "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun has(context: Context, title: String): Boolean = all(context).any { same(it, title) }

    private fun same(a: String, b: String) = CatchUpApps.plain(a) == CatchUpApps.plain(b)

    private fun save(context: Context, list: List<String>) {
        prefs(context).edit().putString("all", list.joinToString("\n")).apply()
        changes++
    }

    fun add(context: Context, title: String) =
        save(context, all(context).filterNot { same(it, title) } + title.replace('\n', ' ').trim())

    /** Takes it off, with the showings already set for it. */
    fun remove(context: Context, title: String) {
        save(context, all(context).filterNot { same(it, title) })
        for (t in TimedStore.all(context)) if (
            t.series &&
                !t.whole &&
                fits(t.title, title) &&
                t.id !in TimedService.running &&
                !SeriesLinks.has(context, t.channel, t.title)
        )
            TimedStore.remove(context, t)
    }

    fun replaceAll(context: Context, titles: List<String>) {
        if (titles.sorted() != all(context).sorted()) save(context, titles)
    }

    /**
     * Whether a guide's [title] is the programme wished for: the same name, or that name with "New:" before or an
     * episode's name after.
     */
    internal fun fits(title: String, wish: String): Boolean {
        val w = CatchUpApps.plain(wish)
        if (w.isEmpty()) return false
        val bare = title.trim().replace(newBefore, "")
        return CatchUpApps.plain(bare) == w ||
            nameEnds.split(bare).firstOrNull()?.let { CatchUpApps.plain(it) == w } == true
    }

    private val newBefore = Regex("^new\\s*[:\\-–]\\s*", RegexOption.IGNORE_CASE)
    private val nameEnds = Regex("\\s*(?::|\\s-\\s|–)")

    /**
     * The showings to set for [wish] from the guides, soonest first: each episode once, whichever channel has it first.
     * A showing whose episode the guide doesn't name is taken only on the first channel found, so a "+1" isn't recorded
     * too.
     */
    internal fun showings(
        wish: String,
        guides: List<Triple<String, String, List<Programme>>>,
        now: Long,
        where: String = RecordOn.newWhere,
    ): List<Timed> {
        val found =
            guides
                .flatMap { (channel, url, listing) ->
                    listing
                        .filter { it.startMs > now && fits(it.title, wish) }
                        .map { p ->
                            Timed.make(channel, p.title, url, p.startMs, p.stopMs, where)
                                .copy(ep = Episodes.key(p, listing), series = true, about = p.description.take(600))
                        }
                }
                .sortedBy { it.startMs }
        val first = found.firstOrNull()?.channel ?: return emptyList()
        val had = HashSet<String>()
        return found.filter { t -> if (t.ep.isEmpty()) t.channel == first else had.add(t.ep) }.take(MOST)
    }
}
