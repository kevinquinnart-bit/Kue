package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Search's history (Kevin, 17 December 2026: "Keep search history. Give clear + clear all items too"): the things
 * searched for lately, newest first, shown under the box while it is empty. Each can be cleared, or all of them.
 * Kept for each profile.
 */
object SearchHistory {
    private const val MOST = 20

    /** Goes up by one each time the list changes, so Search can follow. */
    var changes by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(Profiles.scoped(context, "searches"), Context.MODE_PRIVATE)

    fun all(context: Context): List<String> = prefs(context).getString("list", "").orEmpty().split('\n').filter { it.isNotBlank() }

    /** Kept, newest first. A search that runs on from one kept before takes its place ("young p", then "young pope"). */
    fun add(context: Context, query: String) {
        val list = added(all(context), query)
        if (list == all(context)) return
        prefs(context).edit().putString("list", list.joinToString("\n")).apply()
        changes++
    }

    internal fun added(now: List<String>, query: String): List<String> {
        val q = query.trim().replace('\n', ' ')
        if (q.length < 2) return now
        val low = q.lowercase()
        return (listOf(q) + now.filter { e -> !low.startsWith(e.lowercase()) && e.lowercase() != low }).take(MOST)
    }

    fun remove(context: Context, query: String) {
        prefs(context).edit().putString("list", all(context).filter { it != query }.joinToString("\n")).apply()
        changes++
    }

    fun clear(context: Context) {
        prefs(context).edit().remove("list").apply()
        changes++
    }
}
