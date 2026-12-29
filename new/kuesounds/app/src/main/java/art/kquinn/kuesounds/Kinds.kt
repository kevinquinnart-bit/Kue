// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.delay
import org.jaudiotagger.tag.FieldKey

/**
 * The kind of music written into the files. Every file KueSounds writes from now on gets it with the rest; this puts it
 * into files already written, one at a time, on Wi-Fi only, with the screens closed. Only the kind changes: everything
 * else in the file stays as it is. Each song is done once.
 */
object Kinds {
    private val waiting = LinkedHashSet<String>()
    var status by mutableStateOf("")
        private set

    var lastResult by mutableStateOf("")
        private set

    val hasWork: Boolean
        get() = synchronized(waiting) { waiting.isNotEmpty() }

    /** Adds songs to write their kind into. Needs the edit permission; starts the work. */
    fun queue(context: Context, tracks: List<Track>) {
        val app = context.applicationContext
        val go = {
            synchronized(waiting) { tracks.forEach { waiting += it.id } }
            WorkService.start(app)
        }
        if (Google.canEdit) go() else Fixer.askPermission { go() }
    }

    private fun next(): String? = synchronized(waiting) { waiting.firstOrNull()?.also { waiting.remove(it) } }

    suspend fun run(context: Context, show: (String) -> Unit) {
        val work = File(context.cacheDir, "kinds").apply { mkdirs() }
        var done = 0
        var failed = 0
        var notFound = 0
        var byArtist = 0
        try {
            while (true) {
                if (!PlayPrefs.mayUseData(context)) {
                    status = "Waiting for Wi-Fi"
                    show("Genres: waiting for Wi-Fi")
                    Scanner.note("kinds of music into files: stopped, not on Wi-Fi; carries on at the next look")
                    synchronized(waiting) { waiting.clear() }
                    break
                }
                val id = next() ?: break
                var t = Scanner.data.tracks.firstOrNull { it.id == id } ?: continue
                if (!Tagger.canFix(Library.realName(t))) continue
                var kind = Library.fileGenre(t, Scanner.data)
                // Not known at all: looked for online first, once.
                if (kind.isBlank()) {
                    if (t.id in Scanner.data.kindTried) continue
                    status = "Finding the genre of " + t.title
                    show(status)
                    val found =
                        runCatching { Covers.genre(t.artist, t.title) }.getOrNull()
                            ?: runCatching { Covers.discogsGenre(t.artist, t.title) }.getOrNull()
                    Scanner.markKind(t.id, tried = true)
                    delay(1500)
                    // Found nowhere: the family most of the artist's other songs are in, so no song is left without.
                    val got =
                        found?.takeIf { it.isNotBlank() }?.let { Library.family(it) }
                            ?: Library.artistFamily(t.artist, Scanner.data, skip = t.id)
                    if (got.isBlank()) {
                        notFound++
                        continue
                    }
                    if (found.isNullOrBlank()) byArtist++
                    Scanner.changeTracks(setOf(t.id)) { it.copy(genre = got) }
                    Scanner.markKind(t.id, fromWeb = true)
                    t = Scanner.data.tracks.firstOrNull { it.id == id } ?: continue
                    kind = got
                }
                val left = synchronized(waiting) { waiting.size }
                status = "Genre into " + t.title + if (left > 0) " · $left more" else ""
                show(status)
                val file = File(work, t.id + "." + Library.ending(Library.realName(t)))
                try {
                    val token = Google.editToken() ?: throw Drive.SignedOut()
                    Drive.downloadChecked(t.id, file, token, t.size)
                    val inFile = runCatching {
                        Tagger.readAll(file).known[FieldKey.GENRE].orEmpty()
                    }
                        .getOrDefault("")
                    if (inFile.equals(kind, ignoreCase = true)) {
                        Scanner.changeTracks(setOf(t.id)) { it.copy(genre = kind) }
                        Scanner.markKind(t.id, written = true)
                        continue
                    }
                    Tagger.edit(
                        file,
                        mapOf(FieldKey.GENRE to kind),
                        emptySet(),
                        null,
                        (t.durationMs / 1000).toInt(),
                    )
                    val (size, modified) = Drive.uploadNewVersion(t.id, file, t.mime, Google.editToken() ?: token)
                    Scanner.changeTracks(setOf(t.id)) {
                        it.copy(size = size, modified = modified.ifEmpty { it.modified }, genre = kind)
                    }
                    Scanner.markKind(t.id, written = true)
                    done++
                } catch (x: Drive.SignedOut) {
                    synchronized(waiting) { waiting.clear() }
                    Scanner.note("kinds of music into files: Google needs the edit permission again")
                    break
                } catch (x: Exception) {
                    failed++
                    Scanner.note(
                        "kind of music not written: " + t.fileName + ": " + x.javaClass.simpleName + " " + x.message
                    )
                } finally {
                    file.delete()
                }
            }
        } finally {
            if (done > 0 || failed > 0 || notFound > 0) {
                lastResult =
                    "Genre written into " +
                        done +
                        (if (done == 1) " file" else " files") +
                        (if (byArtist > 0) ", $byArtist given their artist's usual genre" else "") +
                        (if (notFound > 0) ", $notFound with no genre found anywhere" else "") +
                        (if (failed > 0) ", $failed couldn't be written" else "") +
                        "."
                Scanner.note(
                    "genres into files: $done written, $byArtist from the artist's other songs, $notFound not found, $failed not written"
                )
            }
            status = ""
        }
    }
}
