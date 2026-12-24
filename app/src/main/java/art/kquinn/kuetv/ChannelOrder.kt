// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** The user's own order for the channels of any category, by channel id. Favourites keep theirs in [Favourites]. */
object ChannelOrder {
    var changes by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(Profiles.scoped(context, "channel_order"), Context.MODE_PRIVATE)

    fun of(context: Context, category: String): List<String> =
        prefs(context).getString(category, "").orEmpty().split('\n').filter { it.isNotEmpty() }

    /** For keeping in step: one category to a line. */
    fun export(context: Context): String =
        prefs(context)
            .all
            .entries
            .filter { it.value is String }
            .sortedBy { it.key }
            .joinToString("\n") { it.key + "\u0001" + (it.value as String).replace('\n', '\u0002') }

    fun import(context: Context, body: String) {
        val edit = prefs(context).edit().clear()
        for (line in body.split('\n')) line
            .split('\u0001', limit = 2)
            .takeIf { it.size == 2 }
            ?.let { edit.putString(it[0], it[1].replace('\u0002', '\n')) }
        edit.apply()
        changes++
    }

    /** [list] in the user's order: the ones placed first, as placed, then the rest as they came. */
    fun <T> apply(list: List<T>, order: List<String>, id: (T) -> String): List<T> {
        if (order.isEmpty()) return list
        val at = order.withIndex().associate { it.value to it.index }
        val (placed, rest) = list.partition { id(it) in at }
        return placed.sortedBy { at.getValue(id(it)) } + rest
    }

    /**
     * The order to keep after one move: only as far down as anything has been placed, so new channels still fall in
     * after.
     */
    fun moved(shown: List<String>, from: Int, to: Int, placed: Int): List<String> {
        val list = shown.toMutableList()
        list.add(to, list.removeAt(from))
        return list.take(maxOf(from, to, placed - 1) + 1)
    }

    fun move(context: Context, category: String, shown: List<String>, from: Int, to: Int) {
        if (from !in shown.indices || to !in shown.indices || from == to) return
        val placed = of(context, category).count { it in shown }
        prefs(context).edit().putString(category, moved(shown, from, to, placed).joinToString("\n")).apply()
        changes++
    }
}
