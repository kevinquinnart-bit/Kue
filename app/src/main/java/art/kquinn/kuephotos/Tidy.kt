// v2026.12.24
package art.kquinn.kuephotos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pure workings for bringing photos in and finding copies, kept free of the phone so the checks run anywhere. */
object Same {
    private val exifDate = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** "2014:07:19 15:02:11" (a photo's own date, as cameras write it) in milliseconds, or null. */
    fun exifTime(text: String?, zone: ZoneId = ZoneId.systemDefault()): Long? = runCatching {
        val t = text?.trim()?.takeIf { it.length >= 19 && !it.startsWith("0000") } ?: return null
        LocalDateTime.parse(t.substring(0, 19), exifDate).atZone(zone).toInstant().toEpochMilli()
    }
        .getOrNull()

    /** A video's own date, as phones write it: "20140719T150211.000Z". */
    fun videoTime(text: String?): Long? = runCatching {
        val t =
            text?.trim()?.takeIf { it.length >= 15 && !it.startsWith("1904") && !it.startsWith("0000") } ?: return null
        val base = LocalDateTime.parse(t.substring(0, 15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
        base.atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
    }
        .getOrNull()

    /** A picture's fingerprint from its 9 by 8 grey shades (left brighter than right, row by row): 64 bits. */
    fun fingerprint(grey: IntArray): Long {
        require(grey.size == 72)
        var bits = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            bits = bits shl 1
            if (grey[y * 9 + x] > grey[y * 9 + x + 1]) bits = bits or 1L
        }
        return bits
    }

    /** How many of the 64 bits differ: 0 is the same picture; up to about 6 is the same picture saved differently. */
    fun distance(a: Long, b: Long) = java.lang.Long.bitCount(a xor b)

    /**
     * Groups of copies among [prints] (one per photo, in order): photos whose fingerprints are within [most] of each
     * other end up in one group. Only groups of two or more are given back, each as the photos' places in [prints].
     */
    fun groups(prints: List<Long>, most: Int = 5): List<List<Int>> {
        val parent = IntArray(prints.size) { it }
        fun root(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            var j = i
            while (parent[j] != r) {
                val n = parent[j]
                parent[j] = r
                j = n
            }
            return r
        }
        // Every pair is compared: a few seconds for tens of thousands of photos.
        for (i in prints.indices) for (j in i + 1 until prints.size) {
            if (distance(prints[i], prints[j]) <= most) {
                val a = root(i)
                val b = root(j)
                if (a != b) parent[b] = a
            }
        }
        return prints.indices.groupBy { root(it) }.values.filter { it.size > 1 }.map { it.sorted() }
    }
}

/** Bringing photos in (a Shutterfly download, or any zip or folder of photos) and finding copies. */
object Tidy {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    var running by mutableStateOf("")
        private set

    var done by mutableIntStateOf(0)
        private set

    var total by mutableIntStateOf(0)
        private set

    var current by mutableStateOf("")
        private set

    var result by mutableStateOf<List<String>>(emptyList())
        private set

    /** The copies found: each group's photos, best first (the one kept). */
    var copies by mutableStateOf<List<List<Shot>>>(emptyList())
        private set

    var looked by mutableStateOf(false)
        private set

    fun stop() {
        job?.cancel()
    }

    private val pictureEnd = Regex("\\.(jpe?g|png|heic|heif|webp|gif|bmp|tiff?|dng)$", RegexOption.IGNORE_CASE)
    private val videoEnd = Regex("\\.(mp4|mov|m4v|3gp|mkv|avi|webm)$", RegexOption.IGNORE_CASE)

    private fun isMedia(name: String) = pictureEnd.containsMatchIn(name) || videoEnd.containsMatchIn(name)

    private fun mimeOf(name: String): String =
        runCatching {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        }
            .getOrNull() ?: if (videoEnd.containsMatchIn(name)) "video/mp4" else "image/jpeg"

    private fun sha1(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-1")
        val buffer = ByteArray(256 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            md.update(buffer, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Brings in every photo and video in [picked] (zip files, single photos) and, if given, the folder [tree]. Each one
     * keeps its own date and place (read from the photo itself), goes to Pictures › KuePhotos › [into] on the phone,
     * and is skipped when the very same file is already on the phone or was already brought in.
     */
    fun bringIn(context: Context, picked: List<Uri>, tree: Uri?, into: String) {
        if (running.isNotEmpty()) return
        val app = context.applicationContext
        job = scope.launch {
            running = "Bringing photos in"
            result = emptyList()
            done = 0
            total = 0
            var added = 0
            var same = 0
            val failed = ArrayList<String>()
            val work =
                File(app.cacheDir, "bringin").apply {
                    deleteRecursively()
                    mkdirs()
                }
            // What is on the phone already, by size; each one's fingerprint is only worked out when a new file matches
            // its size.
            val bySize = Media.all.groupBy { it.size }
            val known = HashMap<Long, String>()
            val seen = HashSet<String>()
            fun alreadyHere(file: File): Boolean {
                val hash = file.inputStream().use { sha1(it) }
                if (!seen.add(hash)) return true
                for (s in bySize[file.length()].orEmpty()) {
                    val h =
                        known.getOrPut(s.id) {
                            runCatching { app.contentResolver.openInputStream(s.uri)?.use { sha1(it) } }.getOrNull()
                                ?: ""
                        }
                    if (h == hash) return true
                }
                return false
            }
            suspend fun take(name: String, file: File, fallbackTime: Long) {
                coroutineContext.ensureActive()
                current = name
                try {
                    if (alreadyHere(file)) {
                        same++
                        return
                    }
                    add(app, name, file, fallbackTime, into)
                    added++
                } catch (e: Exception) {
                    failed += name + ": " + (e.message ?: "it didn't come in")
                } finally {
                    done++
                    file.delete()
                }
            }
            try {
                // First count, so the bar can say how far.
                total =
                    picked.sumOf { u -> countIn(app, u) } +
                        (tree?.let { t -> DocumentFile.fromTreeUri(app, t)?.let { countTree(it) } } ?: 0)
                for (u in picked) {
                    val name = DocumentFile.fromSingleUri(app, u)?.name.orEmpty()
                    if (name.endsWith(".zip", true)) {
                        (app.contentResolver.openInputStream(u) ?: throw IOException("$name couldn't be opened")).use {
                            raw ->
                            eachInZip(raw) { zip, n, time ->
                                val f = File(work, "in-" + System.nanoTime())
                                f.outputStream().use { zip.copyTo(it) }
                                take(n, f, time.takeIf { it > 0 } ?: System.currentTimeMillis())
                            }
                        }
                    } else if (isMedia(name)) {
                        val f = File(work, "in-" + System.nanoTime())
                        (app.contentResolver.openInputStream(u) ?: throw IOException("$name couldn't be opened")).use {
                            input ->
                            f.outputStream().use { input.copyTo(it) }
                        }
                        take(
                            name,
                            f,
                            DocumentFile.fromSingleUri(app, u)?.lastModified()?.takeIf { it > 0 }
                                ?: System.currentTimeMillis(),
                        )
                    }
                }
                tree?.let { t ->
                    DocumentFile.fromTreeUri(app, t)?.let { walk(app, it, work) { n, f, time -> take(n, f, time) } }
                }
            } catch (e: CancellationException) {
                failed += "Stopped"
            } catch (e: Exception) {
                failed += e.message ?: "It stopped part way"
            } finally {
                work.deleteRecursively()
                result =
                    listOf("Done: $added brought in" + if (same > 0) ", $same already on the phone (skipped)" else "") +
                        failed.take(12).map { "Not done: $it" } +
                        if (failed.size > 12) listOf("And " + (failed.size - 12) + " more not done") else emptyList()
                Report.note("brought in " + added + ", same " + same + ", not " + failed.size + " of " + total)
                running = ""
                current = ""
                withContext(NonCancellable) { Media.load(app) }
            }
        }
    }

    private fun countIn(context: Context, u: Uri): Int = runCatching {
        val name = DocumentFile.fromSingleUri(context, u)?.name.orEmpty()
        if (!name.endsWith(".zip", true)) return@runCatching if (isMedia(name)) 1 else 0
        var n = 0
        context.contentResolver.openInputStream(u)?.use { raw -> eachInZip(raw) { _, _, _ -> n++ } }
        n
    }
        .getOrDefault(0)

    /**
     * Each photo or video inside a zip: the zip at that file, its own name and its date (Mac extras and hidden files
     * left out).
     */
    private inline fun eachInZip(input: InputStream, each: (ZipInputStream, String, Long) -> Unit) {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val n = e.name.substringAfterLast('/')
                if (e.isDirectory || e.name.contains("__MACOSX") || n.startsWith(".") || !isMedia(n)) continue
                each(zip, n, e.time)
            }
        }
    }

    private fun countTree(dir: DocumentFile): Int =
        dir.listFiles().sumOf { f ->
            if (f.isDirectory) countTree(f) else if (isMedia(f.name.orEmpty())) 1 else 0
        }

    private suspend fun walk(
        context: Context,
        dir: DocumentFile,
        work: File,
        take: suspend (String, File, Long) -> Unit,
    ) {
        for (f in dir.listFiles()) {
            val name = f.name.orEmpty()
            if (f.isDirectory) walk(context, f, work, take)
            else if (isMedia(name)) {
                val tmp = File(work, "in-" + System.nanoTime())
                context.contentResolver.openInputStream(f.uri)?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                } ?: continue
                take(name, tmp, f.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis())
            }
        }
    }

    /**
     * Puts one file on the phone, its bytes unchanged (so its date and place stay in it), dated from the photo itself.
     */
    private fun add(context: Context, name: String, file: File, fallbackTime: Long, into: String) {
        if (Build.VERSION.SDK_INT < 29) throw IOException("bringing photos in needs Android 10 or later")
        val video = videoEnd.containsMatchIn(name)
        val taken =
            if (video) {
                runCatching {
                    MediaMetadataRetriever().run {
                        try {
                            setDataSource(file.path)
                            Same.videoTime(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))
                        } finally {
                            release()
                        }
                    }
                }
                    .getOrNull()
            } else {
                runCatching {
                    val exif = ExifInterface(file.path)
                    Same.exifTime(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                        ?: Same.exifTime(exif.getAttribute(ExifInterface.TAG_DATETIME))
                }
                    .getOrNull()
            } ?: fallbackTime
        saveToPhone(context, file, name, mimeOf(name), video, "KuePhotos/" + safeName(into, "Brought in"), taken)
    }

    // Finding copies

    private var prints: MutableMap<String, Long>? = null

    private fun printsFile(context: Context) = File(context.filesDir, "prints.json")

    /** A photo's fingerprint, from its small picture. Videos from their first frame. */
    private fun printOf(context: Context, shot: Shot): Long? = runCatching {
        val small: Bitmap =
            (if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(shot.uri, Size(96, 96), null)
            else
                context.contentResolver.openInputStream(shot.uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 16 })
                }) ?: return null
        val scaled = Bitmap.createScaledBitmap(small, 9, 8, true)
        val grey =
            IntArray(72) { i ->
                val p = scaled.getPixel(i % 9, i / 9)
                ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            }
        Same.fingerprint(grey)
    }
        .getOrNull()

    /** Looks through every photo on the phone for copies: the very same picture, saved again, resized or re-sent. */
    fun findCopies(context: Context) {
        if (running.isNotEmpty()) return
        val app = context.applicationContext
        job = scope.launch {
            running = "Looking for copies"
            result = emptyList()
            val shots = Media.all.filter { !it.video }
            total = shots.size
            done = 0
            try {
                val kept =
                    prints
                        ?: runCatching {
                            Gson()
                                .fromJson(printsFile(app).readText(), Map::class.java)
                                .entries
                                .associate { (k, v) -> k.toString() to (v as String).toULong(16).toLong() }
                                .toMutableMap()
                        }
                            .getOrNull()
                        ?: HashMap()
                prints = kept
                val list = ArrayList<Long>(shots.size)
                val with = ArrayList<Shot>(shots.size)
                for (s in shots) {
                    coroutineContext.ensureActive()
                    current = s.name
                    val key = Archive.key(s)
                    val p = kept[key] ?: printOf(app, s)?.also { kept[key] = it }
                    if (p != null) {
                        list += p
                        with += s
                    }
                    done++
                    if (done % 500 == 0) savePrints(app)
                }
                savePrints(app)
                current = "Comparing"
                copies =
                    Same.groups(list)
                        .map { g -> g.map { with[it] }.sortedWith(best) }
                        .sortedByDescending { g -> g.drop(1).sumOf { it.size } }
                looked = true
                result =
                    listOf(
                        "Done: " +
                            (if (copies.isEmpty()) "no copies found"
                            else
                                copies.size.toString() +
                                    " photos have copies, " +
                                    copies.sumOf { it.size - 1 } +
                                    " copies in all")
                    )
                Report.note("copies: " + copies.size + " groups among " + shots.size)
            } catch (e: CancellationException) {
                result = listOf("Not done: stopped")
            } finally {
                running = ""
                current = ""
            }
        }
    }

    private fun savePrints(context: Context) {
        val p = prints ?: return
        runCatching {
            printsFile(context).writeText(Gson().toJson(p.mapValues { (_, v) -> v.toULong().toString(16) }))
        }
    }

    /**
     * The one to keep comes first: the most pixels, then one in the camera's own folder, then the oldest, then the
     * biggest file.
     */
    private val best =
        compareByDescending<Shot> { it.width.toLong() * it.height }
            .thenByDescending { it.path.contains("DCIM", true) }
            .thenBy { it.taken }
            .thenByDescending { it.size }

    /** After copies are deleted, they come out of the list. */
    fun drop(gone: Set<Long>) {
        copies = copies.map { g -> g.filter { it.id !in gone } }.filter { it.size > 1 }
    }

    /** The one picked to keep in a group goes first. */
    fun keep(group: Int, shot: Shot) {
        copies = copies.mapIndexed { i, g -> if (i == group) listOf(shot) + g.filter { it.id != shot.id } else g }
    }
}
