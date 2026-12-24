// v2026.12.24
package art.kquinn.kuehealth

// Keeps readings brought in from other places, one file for each place, on this phone. Runs the reading of new ones
// (Bring.kt) out of the way, and asks for a zip's password when it has one.

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Past {
    /** What has been brought in, one for each place it came from, and all of it as one. */
    var all by mutableStateOf<List<PastFrom>>(emptyList())
        private set

    var whole by mutableStateOf(PastFrom())
        private set

    /** What is being read now; empty when nothing is. */
    var doing by mutableStateOf("")
        private set

    /**
     * A zip waiting for its password. [tables]: how many tables of readings it holds; [wrong]: the last one typed
     * didn't open it; [other]: one typed for another zip was tried and didn't.
     */
    data class Lock(val name: String, val tables: Int, val wrong: Boolean, val other: Boolean)

    var locked by mutableStateOf<Lock?>(null)
        private set

    /** What was found, waiting for a yes. */
    var found by mutableStateOf<List<PastFrom>?>(null)
        private set

    /** Files the last go took nothing from, each with the reason, and how many it did use. */
    var left by mutableStateOf<List<Left>>(emptyList())
        private set

    var used by mutableStateOf(0)
        private set

    /** Anything to say about the last go. */
    var said by mutableStateOf("")
        private set

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()
    private var job: Job? = null
    /** Zips of readings that stayed shut, to try again without picking them again. */
    private val shut = HashMap<String, Picked>()

    fun canRetry(name: String) = name in shut && found == null

    fun retry(name: String) {
        shut[name]?.let { p -> start { listOf(p) } }
    }

    private var answer: CompletableDeferred<String?>? = null

    private fun folder() = File(app.filesDir, "past").apply { mkdirs() }

    private fun scratch() = File(app.cacheDir, "bring")

    private fun file(name: String) = File(folder(), name.lowercase().filter { it.isLetterOrDigit() } + ".json.gz")

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        scope.launch {
            scratch().deleteRecursively()
            val list =
                folder()
                    .listFiles { f -> f.name.endsWith(".json.gz") }
                    .orEmpty()
                    .sortedBy { it.name }
                    .mapNotNull { f ->
                        runCatching {
                            GZIPInputStream(f.inputStream()).bufferedReader().use {
                                gson.fromJson(it, PastFrom::class.java)
                            }
                        }
                            .onFailure {
                                Report.note("past readings: couldn't open " + f.name + ": " + it.javaClass.simpleName)
                            }
                            .getOrNull()
                    }
            show(list)
        }
    }

    private suspend fun show(list: List<PastFrom>) {
        val one = PastSums.all(list)
        withContext(Dispatchers.Main) {
            all = list
            whole = one
        }
    }

    /** Written beside the old one first, so a phone switched off half way loses nothing. */
    private fun write(p: PastFrom) {
        val to = file(p.name)
        val part = File(to.path + ".part")
        GZIPOutputStream(part.outputStream()).bufferedWriter().use { gson.toJson(p, it) }
        if (!part.renameTo(to)) {
            to.delete()
            check(part.renameTo(to))
        }
    }

    /** Keeps what was found. */
    fun keep() {
        val new = found ?: return
        found = null
        doing = "Adding them"
        scope.launch {
            val ok = runCatching {
                val by = all.associateBy { it.name }.toMutableMap()
                for (n in new) by[n.name] = (by[n.name]?.let { PastSums.join(it, n) } ?: n).also { write(it) }
                show(by.values.sortedBy { it.name })
            }
                .onFailure { Report.note("past readings: couldn't keep them: " + it) }
                .isSuccess
            withContext(Dispatchers.Main) {
                doing = ""
                said = if (ok) "" else "Couldn't save them. The phone may be full."
                if (ok) Health.told = "Added."
            }
        }
    }

    fun leave() {
        found = null
        said = ""
        left = emptyList()
    }

    fun clearLeft() {
        shut.clear()
        left = emptyList()
        said = ""
    }

    /** The left out as text to send to whoever mends KueHealth: names, reasons and column names, never a reading. */
    fun leftText(): String =
        "KueHealth " +
            BuildConfig.VERSION_NAME +
            ": " +
            used +
            " files used, left out:\n" +
            left.joinToString("\n") {
                "- " + it.name + ": " + it.why + if (it.detail.isEmpty()) "" else " [" + it.detail + "]"
            }

    fun remove(name: String) {
        scope.launch {
            file(name).delete()
            show(all.filterNot { it.name == name })
        }
    }

    /** The password typed for the zip waiting; null skips that zip. */
    fun answer(password: String?) {
        answer?.complete(password)
    }

    fun stop() {
        job?.cancel()
        answer?.complete(null)
    }

    /** A file picked, by its path under the folder picked (Samsung's folders name what is in them). */
    private class Picked(val path: String, val size: Long, val uri: Uri)

    fun files(uris: List<Uri>) = start { uris.map { u -> name(u).let { Picked(it.first, it.second, u) } } }

    fun folder(tree: Uri) = start {
        ArrayList<Picked>().also { walk(tree, DocumentsContract.getTreeDocumentId(tree), "", it, 0) }
    }

    private fun name(u: Uri): Pair<String, Long> =
        runCatching {
            app.contentResolver
                .query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c -> if (c.moveToFirst()) (c.getString(0) ?: "file") to c.getLong(1) else null }
        }
            .getOrNull() ?: ((u.lastPathSegment ?: "file") to 0L)

    private fun walk(tree: Uri, id: String, under: String, out: MutableList<Picked>, deep: Int) {
        if (deep > 6 || out.size > 20_000) return
        val inside = ArrayList<Pair<String, String>>()
        app.contentResolver
            .query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null,
                null,
                null,
            )
            ?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) inside += c.getString(0) to name
                    else
                        out +=
                            Picked(
                                under + name,
                                c.getLong(3),
                                DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                            )
                }
            }
        for ((child, name) in inside) walk(tree, child, "$under$name/", out, deep + 1)
    }

    private fun start(pick: () -> List<Picked>) {
        if (job?.isActive == true) return
        found = null
        said = ""
        left = emptyList()
        used = 0
        doing = "Looking through the files"
        job = scope.launch {
            var result: List<PastFrom> = emptyList()
            var words = ""
            var out: List<Left> = emptyList()
            var good = 0
            try {
                val g = Gather(ZoneId.systemDefault(), LocalDate.now())
                val passwords = ArrayList<String>()
                val list = pick()
                shut.clear()
                for (p in list) {
                    if (!isActive) break
                    val name = p.path.substringAfterLast('/')
                    if (Bring.fine(p.path)) {
                        g.left += Bring.FINE
                        continue
                    }
                    say("Reading $name")
                    // A zip is known by how it begins, whatever it is called; Office files begin the same way but say
                    // so.
                    val head = runCatching {
                        app.contentResolver.openInputStream(p.uri)?.use { s ->
                            ByteArray(4).also { b ->
                                var n = 0
                                while (n < 4) {
                                    val r = s.read(b, n, 4 - n)
                                    if (r < 0) break
                                    n += r
                                }
                            }
                        }
                    }
                        .getOrNull()
                    if (head == null) {
                        g.left += Left(name, "Couldn't open it")
                        continue
                    }
                    if (Bring.kindOf(name) == "zip" || (Bring.zipped(head) && Bring.kindOf(name) != ""))
                        zip(p, passwords, g, list.size == 1) { !isActive }
                    else if (!g.fresh(name, p.size)) g.left += Left(name, "Already read")
                    else
                        runCatching {
                            requireNotNull(app.contentResolver.openInputStream(p.uri)).use {
                                Bring.take(p.path, it, g)
                            }
                        }
                            .onFailure { g.left += Left(name, "Couldn't open it", it.javaClass.simpleName) }
                }
                say("Putting them in order")
                result = g.done()
                // File and column names and how many, never a reading.
                out = Bring.gathered(g.left)
                good = g.used.size
                Report.note(
                    "past readings: " +
                        list.size +
                        " picked, " +
                        good +
                        " files used; " +
                        result.joinToString("; ") { r ->
                            r.name +
                                " days " +
                                r.days.size +
                                ", nights " +
                                r.nights.size +
                                r.spots.entries.joinToString("") { ", " + it.key.lowercase() + " " + it.value.size }
                        }
                )
                for (o in out.take(25)) Report.note(
                    "past readings, left out: " +
                        o.name +
                        ": " +
                        o.why +
                        (if (o.detail.isEmpty()) "" else " [" + o.detail + "]")
                )
                if (result.isEmpty())
                    words =
                        if (out.any { it.first }) "The zip with your readings wasn't opened."
                        else "No readings came in."
            } catch (e: Room) {
                words = "Not enough room on the phone to open that. It needs " + e.gb + " GB free."
            } catch (e: CancellationException) {
                result = emptyList()
            } catch (e: Throwable) {
                Report.note("past readings: " + e.javaClass.simpleName + " " + e.message?.take(120))
                words = "Couldn't read that."
                result = emptyList()
            } finally {
                scratch().deleteRecursively()
            }
            val go = isActive
            withContext(NonCancellable + Dispatchers.Main) {
                doing = ""
                locked = null
                said = if (go) words else ""
                left = if (go) out else emptyList()
                used = good
                found = result.takeIf { go && it.isNotEmpty() }
            }
        }
    }

    private class Room(val gb: String) : Exception()

    private suspend fun say(t: String) = withContext(Dispatchers.Main) { doing = t }

    private suspend fun zip(p: Picked, passwords: MutableList<String>, g: Gather, ask: Boolean, stop: () -> Boolean) {
        val name = p.path.substringAfterLast('/')
        val dir = scratch().apply { mkdirs() }
        if (p.size > dir.usableSpace - 50_000_000) throw Room("%.1f".format(Locale.UK, (p.size + 50_000_000) / 1e9))
        // Opened from a copy: a zip's list of contents is at its end.
        val copy = File(dir, "one.zip")
        val copied = runCatching {
            requireNotNull(app.contentResolver.openInputStream(p.uri)).use { a ->
                copy.outputStream().use { b -> a.copyTo(b, 1 shl 16) }
            }
        }
        if (copied.isFailure) {
            g.left +=
                Left(
                    name,
                    "Couldn't copy it from where it is. Save it on this phone first",
                    copied.exceptionOrNull()?.javaClass?.simpleName.orEmpty(),
                    true,
                )
            return
        }
        val tables = Bring.tables(copy)
        fun leave(why: String, detail: String = "") {
            if (tables > 0) shut[name] = p
            g.left += Left(name, why, detail, true)
        }
        try {
            while (true) {
                try {
                    Bring.zip(copy, name, passwords, g, ask, stop) { inside -> doing = "Reading $inside" }
                    return
                } catch (e: Locked) {
                    val wait = CompletableDeferred<String?>()
                    answer = wait
                    withContext(Dispatchers.Main) {
                        locked = Lock(name, tables, e.wrong && lastFor == name, e.wrong && lastFor != name)
                    }
                    lastFor = name
                    val typed = wait.await()
                    withContext(Dispatchers.Main) { locked = null }
                    if (typed.isNullOrEmpty()) {
                        leave(
                            if (tables > 0) "Not opened: it holds " + tables + " tables of your readings"
                            else "Locked, and skipped"
                        )
                        return
                    }
                    // Kept only until this go is over: Samsung may use one password for them all.
                    passwords += typed
                } catch (e: net.lingala.zip4j.exception.ZipException) {
                    leave(
                        "Damaged, or not a zip. Try downloading it again",
                        e.type.name +
                            ", " +
                            copy.length() +
                            " bytes, begins " +
                            runCatching {
                                    copy.inputStream().use { s -> (1..4).joinToString(" ") { s.read().toString() } }
                                }
                                .getOrDefault("?"),
                    )
                    return
                }
            }
        } finally {
            copy.delete()
            lastFor = ""
        }
    }

    private var lastFor = ""
}
