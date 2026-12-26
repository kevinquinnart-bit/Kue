// v2026.12.26
package art.kquinn.kuesounds

import com.google.gson.Gson
import java.util.Locale

/**
 * Podcast playlists of your own: each a name and the episodes put in it. They keep themselves in order by date, so
 * there is nothing to arrange. Kept in step across devices.
 */
object EpisodeLists {
    data class EpisodeList(val id: String, val name: String, val ids: List<String>, val newest: Boolean) {
        /** The episodes still in their shows' feeds, in its order. */
        fun episodes(): List<Podcasts.Episode> {
            val all = ids.mapNotNull { Podcasts.find(it) }
            return if (newest) all.sortedByDescending { it.published } else all.sortedBy { it.published }
        }
    }

    private data class Stored(val name: String = "", val ids: List<String> = emptyList(), val newest: Boolean = false)

    private const val PREFIX = "podlist:"
    private val gson = Gson()

    fun all(): List<EpisodeList> =
        Sync.entries
            .filter { it.key.startsWith(PREFIX) && it.value.value.isNotEmpty() }
            .mapNotNull { (k, e) ->
                runCatching { gson.fromJson(e.value, Stored::class.java) }
                    .getOrNull()
                    ?.let { EpisodeList(k.removePrefix(PREFIX), it.name, it.ids, it.newest) }
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

    fun get(id: String): EpisodeList? = all().firstOrNull { it.id == id }

    private fun save(l: EpisodeList) = Sync.put(PREFIX + l.id, gson.toJson(Stored(l.name, l.ids, l.newest)))

    fun create(name: String, ids: List<String> = emptyList()): EpisodeList {
        val id = System.currentTimeMillis().toString(36) + (100..999).random()
        return EpisodeList(id, name.trim().ifEmpty { "New playlist" }, ids.distinct(), false).also { save(it) }
    }

    fun delete(id: String) = Sync.put(PREFIX + id, "")

    fun rename(id: String, name: String) {
        val l = get(id) ?: return
        save(l.copy(name = name.trim().ifEmpty { l.name }))
    }

    fun add(id: String, ids: List<String>) {
        val l = get(id) ?: return
        save(l.copy(ids = (l.ids + ids).distinct()))
    }

    fun takeOut(id: String, ids: Collection<String>) {
        val l = get(id) ?: return
        save(l.copy(ids = l.ids - ids.toSet()))
    }

    fun newestFirst(id: String, on: Boolean) {
        val l = get(id) ?: return
        save(l.copy(newest = on))
    }
}
