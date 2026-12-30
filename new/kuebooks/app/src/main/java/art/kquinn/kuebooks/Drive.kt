// v2026.12.30.2
package art.kquinn.kuebooks

import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Reading a Google Drive: finding the books in it and downloading one. Nothing in the Drive is ever changed. */
object Drive {
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val FOLDER = "application/vnd.google-apps.folder"

    class SignedOut : IOException("signed out")

    data class FileInfo(val id: String, val name: String, val mime: String, val size: Long, val parent: String?)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
    }

    /** One page of a Drive listing, and the token for the next. */
    fun parsePage(json: String): Pair<List<FileInfo>, String?> {
        val root = JsonParser.parseString(json).asJsonObject
        val files =
            root
                .getAsJsonArray("files")
                ?.mapNotNull { el ->
                    val o = el.asJsonObject
                    FileInfo(
                        id = o.get("id")?.asString ?: return@mapNotNull null,
                        name = o.get("name")?.asString.orEmpty(),
                        mime = o.get("mimeType")?.asString.orEmpty(),
                        size = o.get("size")?.asString?.toLongOrNull() ?: 0L,
                        parent = o.getAsJsonArray("parents")?.firstOrNull()?.asString,
                    )
                }
                .orEmpty()
        return files to root.get("nextPageToken")?.asString?.takeIf { it.isNotBlank() }
    }

    /**
     * The books in [all] (files and folders of one Drive), by [Rules.isBook]: the names of the folders above each file
     * are worked out from the folder list. Without [only], everything that can be read in a folder named for books or,
     * when the account is named for them, anywhere.
     */
    fun booksIn(all: List<FileInfo>, account: String, only: Boolean = true): List<Book> =
        sorted(all, account, only, emptyList(), emptySet()).books

    /** What a look found: the [books], and the PDFs and texts [left] off as something else. */
    data class Found(val books: List<Book>, val left: List<Book>)

    /** Whether [account] is named for books, so kept for them. */
    private fun forBooks(account: String) = Rules.bookFolder(account.substringBefore('@'))

    /** What kind of book [f] is: by its name's ending, else by what the Drive takes it for. */
    private fun kindOf(f: FileInfo): String? =
        Rules.kindOf(f.name)
            ?: when (f.mime) {
                "application/pdf" -> "pdf"
                "application/epub+zip" -> "epub"
                else -> null
            }

    /**
     * [lying]: what lies in the folders that were asked about. [wanted]: the ids of those to have whatever they are.
     */
    fun sorted(
        all: List<FileInfo>,
        account: String,
        only: Boolean,
        lying: List<FileInfo>,
        wanted: Set<String>,
    ): Found {
        val folders = all.filter { it.mime == FOLDER }.associateBy { it.id }
        fun above(f: FileInfo): List<String> {
            val names = ArrayList<String>()
            var p = f.parent
            var steps = 0
            while (p != null && steps++ < 30) {
                val d = folders[p] ?: break
                names += d.name
                p = d.parent
            }
            return names
        }
        val named = forBooks(account)
        val beside = lying.groupBy({ it.parent }, { it.name })
        fun counts(f: FileInfo): Boolean {
            val folders = above(f)
            return "g:" + f.id in wanted ||
                Rules.isBook(f.name, folders, named, beside[f.parent].orEmpty(), kindOf(f)) ||
                (!only && (named || folders.any { Rules.bookFolder(it) }))
        }
        val (books, left) = all.filter { it.mime != FOLDER && kindOf(it) != null }.partition(::counts)
        fun shelved(files: List<FileInfo>) = files.map { f ->
            Book(
                "g:" + f.id,
                Rules.titleOf(f.name),
                kind = kindOf(f)!!,
                account = account,
                uri = f.id,
                size = f.size,
                added = System.currentTimeMillis(),
            )
        }
        return Found(shelved(books), shelved(left))
    }

    private const val QUERY =
        "trashed = false and (mimeType = '$FOLDER' or name contains '.epub' or name contains '.pdf' or " +
            "name contains '.cbz' or name contains '.cbr' or name contains '.cb7' or name contains '.mobi' or " +
            "name contains '.azw' or name contains '.azw3' or name contains '.fb2' or name contains '.txt' or mimeType = 'application/epub+zip' or mimeType = 'application/pdf')"

    /**
     * Every book in [account]'s Drive; with [only], without papers and the text files that only tell of a book. Off the
     * main thread.
     */
    suspend fun findBooks(account: String, only: Boolean = true, wanted: Set<String> = emptySet()): Found =
        withContext(Dispatchers.IO) {
            val all = list(account, QUERY)
            if (!only) return@withContext Found(booksIn(all, account, false), emptyList())
            val texts = all.filter { kindOf(it) == "txt" }
            // What lies with a file is asked for only when nothing else tells: a text by its length, a PDF by the names
            // of its folders.
            val besideTexts =
                foldersOf(texts.filter { it.size !in 1..Rules.FEW_PAGES && it.size <= Rules.ABOUT }, all)
                    .values
                    .flatten()
            val folders = all.filter { it.mime == FOLDER }.map { it.id }.toSet()
            val besidePdfs =
                if (!forBooks(account)) emptyList()
                else {
                    val had = booksIn(all, account).map { it.uri }.toSet()
                    all.filter { kindOf(it) == "pdf" && it.id !in had }
                        .mapNotNull { it.parent }
                        .filter { it in folders }
                }
            val lying =
                (besideTexts + besidePdfs).distinct().take(MOST_ASKED).chunked(FOLDERS_AT_ONCE).flatMap { some ->
                    val inside = some.joinToString(" or ") { "'$it' in parents" }
                    list(account, "trashed = false and mimeType != '$FOLDER' and ($inside)")
                }
            val about = aboutIn(texts, all, lying).map { "g:$it" }.toSet() - wanted
            val (books, left) = sorted(all, account, true, lying, wanted)
            Found(books.filter { it.id !in about }, left.filter { it.id !in about })
        }

    /**
     * Each of [texts] by its id, with the folders that what it tells of may lie in: its own, and the parts inside it.
     */
    private fun foldersOf(texts: List<FileInfo>, all: List<FileInfo>): Map<String, List<String>> {
        val parts = all.filter { it.mime == FOLDER && Rules.isPartFolder(it.name) }.groupBy({ it.parent }, { it.id })
        return texts.associate { t -> t.id to t.parent?.let { listOf(it) + parts[it].orEmpty() }.orEmpty() }
    }

    /** The ids of those [texts] that only tell of a book. [lying]: the files in their folders. */
    fun aboutIn(texts: List<FileInfo>, all: List<FileInfo>, lying: List<FileInfo>): Set<String> {
        val inFolder = lying.groupBy { it.parent }
        val folders = foldersOf(texts, all)
        return texts
            .filter { t ->
                val near = folders[t.id].orEmpty()
                val sound = near.any { f ->
                    inFolder[f].orEmpty().any { it.mime.startsWith("audio/") || Rules.isSound(it.name) }
                }
                Rules.isAbout(t.name, t.size, near.take(1).flatMap { inFolder[it].orEmpty() }.map { it.name }, sound)
            }
            .map { it.id }
            .toSet()
    }

    /** How many folders one question to a Drive names. */
    private const val FOLDERS_AT_ONCE = 25

    /** The most folders asked about in one look. */
    private const val MOST_ASKED = 500

    /** Everything in [account]'s Drive that [question] asks for, page after page. */
    private suspend fun list(account: String, question: String): List<FileInfo> {
        val all = ArrayList<FileInfo>()
        var next: String? = null
        do {
            val url =
                API.toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", question)
                    .addQueryParameter("pageSize", "1000")
                    .addQueryParameter("spaces", "drive")
                    .addQueryParameter("fields", "nextPageToken,files(id,name,mimeType,size,parents)")
                    .apply { next?.let { addQueryParameter("pageToken", it) } }
                    .build()
            val (files, token) = parsePage(get(url.toString(), account))
            all += files
            next = token
        } while (next != null)
        return all
    }

    /** The address of the Drive a pass is for. */
    suspend fun whoAmI(token: String): String =
        withContext(Dispatchers.IO) {
            val r =
                Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)")
                    .header("Authorization", "Bearer $token")
                    .build()
            http.newCall(r).execute().use { res ->
                if (!res.isSuccessful) throw IOException("Google Drive answered " + res.code)
                JsonParser.parseString(res.body.string())
                    .asJsonObject
                    .getAsJsonObject("user")
                    ?.get("emailAddress")
                    ?.asString
                    .orEmpty()
            }
        }

    private suspend fun get(url: String, account: String): String {
        val token = Google.token(account) ?: throw SignedOut()
        http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use { r ->
            if (r.code == 401) {
                Google.forget(account)
                throw SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
            return r.body.string()
        }
    }

    /** A pass to [account]'s Drive, for [part]. */
    suspend fun pass(account: String): String = Google.token(account) ?: throw SignedOut()

    /** [count] bytes of file [id], from [from] on, without the rest of it. Off the main thread. */
    fun part(account: String, pass: String, id: String, from: Long, count: Int): ByteArray =
        http
            .newCall(
                Request.Builder()
                    .url("$API/$id?alt=media")
                    .header("Authorization", "Bearer $pass")
                    .header("Range", "bytes=$from-" + (from + count - 1))
                    .build()
            )
            .execute()
            .use { r ->
                if (r.code == 401) {
                    Google.forget(account)
                    throw SignedOut()
                }
                // Anything but a part would be the whole book.
                if (r.code != PART) throw IOException("Google Drive answered " + r.code)
                r.body.bytes().also { if (it.size != count) throw IOException("a part came short") }
            }

    private const val PART = 206

    /** The files that lie in the same folder as file [id], itself among them. */
    suspend fun beside(account: String, id: String): List<FileInfo> {
        val folder =
            JsonParser.parseString(get("$API/$id?fields=parents", account))
                .asJsonObject
                .getAsJsonArray("parents")
                ?.firstOrNull()
                ?.asString ?: return emptyList()
        folders["$account $folder"]?.let {
            return it
        }
        return list(account, "trashed = false and mimeType != '$FOLDER' and '$folder' in parents").also {
            folders["$account $folder"] = it
        }
    }

    /** What was found in each folder, for the other books in it. */
    private val folders = ConcurrentHashMap<String, List<FileInfo>>()

    /** All of the small file [id]. */
    suspend fun bytes(account: String, id: String): ByteArray {
        val pass = pass(account)
        return http
            .newCall(Request.Builder().url("$API/$id?alt=media").header("Authorization", "Bearer $pass").build())
            .execute()
            .use { r ->
                if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
                r.body.bytes()
            }
    }

    /** A picture of the first page of file [id], as [account]'s Drive shows it; null when it has none. */
    suspend fun firstPage(account: String, id: String): ByteArray? {
        val link =
            JsonParser.parseString(get("$API/$id?fields=thumbnailLink", account))
                .asJsonObject
                .get("thumbnailLink")
                ?.asString ?: return null
        val pass = Google.token(account) ?: throw SignedOut()
        val large = link.replace(Regex("=s\\d+$"), "=s" + 2 * Shelf.COVER_WIDE)
        return http
            .newCall(Request.Builder().url(large).header("Authorization", "Bearer $pass").build())
            .execute()
            .use { r ->
                if (r.isSuccessful) r.body.bytes() else null
            }
    }

    /** Downloads file [id] of [account] to [target], whole or not at all. Off the main thread. */
    suspend fun download(account: String, id: String, target: File) {
        val token = Google.token(account) ?: throw SignedOut()
        val part = File(target.path + ".part")
        http
            .newCall(Request.Builder().url("$API/$id?alt=media").header("Authorization", "Bearer $token").build())
            .execute()
            .use { r ->
                if (r.code == 401) {
                    Google.forget(account)
                    throw SignedOut()
                }
                if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
                part.outputStream().use { r.body.byteStream().copyTo(it) }
            }
        if (part.length() == 0L) {
            part.delete()
            throw IOException("empty file")
        }
        if (!part.renameTo(target)) throw IOException("couldn't keep the file")
    }
}
