// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Reading the music Google Drive: listing its music files, folders and cover pictures, reading part of a file, and
 * downloading a cover. Every call is made with the sign-in from [Google].
 */
object Drive {
    const val API = "https://www.googleapis.com/drive/v3/files"

    /** Where file [id] is played from: the Drive, or a WebDAV account's address for a "dav:" file. */
    fun mediaUrl(id: String): String =
        if (Dav.isDav(id)) Dav.urlOf(id)
        else if (Dbx.isDbx(id)) Dbx.playUrl(id) else if (Odr.isOdr(id)) Odr.playUrl(id) else "$API/$id?alt=media"

    data class FileInfo(
        val id: String,
        val name: String,
        val mime: String,
        val size: Long,
        val parent: String?,
        val modified: String,
    )

    data class Page(val files: List<FileInfo>, val next: String?)

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    /** What the Drive search is asked for: music, by kind; plus files of no stated kind, sorted out by name. */
    const val MUSIC_QUERY =
        "trashed = false and (mimeType contains 'audio/' or mimeType = 'application/ogg' or " +
            "mimeType = 'application/x-flac' or mimeType = 'application/octet-stream' or mimeType = 'video/mp4')"
    const val FOLDER_QUERY = "trashed = false and mimeType = 'application/vnd.google-apps.folder'"
    const val COVER_QUERY =
        "trashed = false and mimeType contains 'image/' and " +
            "(name contains 'cover' or name contains 'folder' or name contains 'front' or name contains 'albumart')"

    /** Reads one page of a Drive listing. */
    fun parsePage(json: String): Page {
        val root = JsonParser.parseString(json).asJsonObject
        val files =
            root
                .getAsJsonArray("files")
                ?.mapNotNull { el ->
                    val o = el.asJsonObject
                    val id = o.get("id")?.asString ?: return@mapNotNull null
                    FileInfo(
                        id = id,
                        name = o.get("name")?.asString.orEmpty(),
                        mime = o.get("mimeType")?.asString.orEmpty(),
                        size = o.get("size")?.asString?.toLongOrNull() ?: 0L,
                        parent = o.getAsJsonArray("parents")?.firstOrNull()?.asString,
                        modified = o.get("modifiedTime")?.asString.orEmpty(),
                    )
                }
                .orEmpty()
        val next = root.get("nextPageToken")?.asString?.takeIf { it.isNotBlank() }
        return Page(files, next)
    }

    /** Whether a picture's name is one used for an album cover. */
    fun isCoverName(name: String): Boolean {
        val stem = name.substringBeforeLast('.').lowercase()
        return stem == "cover" || stem == "folder" || stem == "front" || stem.startsWith("albumart") || stem == "album"
    }

    /** Lists everything that matches [query], page by page, telling [found] the running count. */
    suspend fun listAll(query: String, found: (Int) -> Unit = {}): List<FileInfo> = listAll(query, null, found)

    /** As [listAll], in the Drive of [account] (blank or null: the main account). */
    suspend fun listAll(query: String, account: String?, found: (Int) -> Unit = {}): List<FileInfo> {
        val all = mutableListOf<FileInfo>()
        var pageToken: String? = null
        do {
            val url =
                API.toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", query)
                    .addQueryParameter("pageSize", "1000")
                    .addQueryParameter("spaces", "drive")
                    .addQueryParameter("fields", "nextPageToken,files(id,name,mimeType,size,parents,modifiedTime)")
                    .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                    .build()
            val page = parsePage(get(url.toString(), account))
            all += page.files
            found(all.size)
            pageToken = page.next
        } while (pageToken != null)
        return all
    }

    /** The music account's address, to show who is signed in. */
    suspend fun whoAmI(): String {
        val json = get("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)")
        return JsonParser.parseString(json)
            .asJsonObject
            .getAsJsonObject("user")
            ?.get("emailAddress")
            ?.asString
            .orEmpty()
    }

    private suspend fun get(url: String, account: String? = null): String {
        val token = Google.tokenOf(account) ?: throw SignedOut()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                if (account.isNullOrBlank()) Google.forget()
                throw SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
            return r.body.string()
        }
    }

    /**
     * The pass to use for file [id]: its own account's when it is in one of the other Google accounts (Settings ›
     * Account › Other Google accounts), else the one given. Every read below goes through this.
     */
    private fun passFor(id: String, given: String): String =
        if (Google.ownerOf(id) != null) Google.tokenForBlocking(id) ?: given else given

    /** Other accounts are only read: changing a file in one is refused in plain words. */
    private fun mustBeOwn(id: String) {
        if (Dav.isDav(id) || Dbx.isDbx(id) || Odr.isOdr(id))
            throw IOException("that file is in another cloud account, which KueSounds only reads")
        if (Google.ownerOf(id) != null)
            throw IOException("that file is in another Google account, which KueSounds only reads")
    }

    /** Reads bytes [from] to [to] (both included) of a file. Call off the main thread. */
    fun readRange(id: String, from: Long, to: Long, token: String): ByteArray {
        if (Dav.isDav(id)) return Dav.readRange(id, from, to)
        if (Dbx.isDbx(id)) return Dbx.readRange(id, from, to)
        if (Odr.isOdr(id)) return Odr.readRange(id, from, to)
        val request =
            Request.Builder()
                .url(mediaUrl(id))
                .header("Authorization", "Bearer " + passFor(id, token))
                .header("Range", "bytes=$from-$to")
                .build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw SignedOut()
            }
            // Google's own reason goes into the report, so a failure can be traced.
            if (!r.isSuccessful)
                throw IOException(
                    "Google Drive answered " + r.code + ": " + r.body.string().replace(Regex("\\s+"), " ").take(300)
                )
            val bytes = r.body.bytes()
            // A Drive that ignores the range sends the whole file: keep only the part asked for.
            return if (r.code == 200 && bytes.size > (to - from + 1))
                bytes.copyOfRange(from.toInt(), minOf(bytes.size, (to + 1).toInt()))
            else bytes
        }
    }

    /** Downloads a whole (small) file, such as a cover picture, to [target]. */
    suspend fun download(id: String, target: File) {
        if (Dav.isDav(id)) {
            Dav.download(id, target)
            return
        }
        if (Dbx.isDbx(id)) {
            Dbx.download(id, target)
            return
        }
        if (Odr.isOdr(id)) {
            Odr.download(id, target)
            return
        }
        val token = Google.tokenFor(id) ?: throw SignedOut()
        val request = Request.Builder().url(mediaUrl(id)).header("Authorization", "Bearer $token").build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
            target.parentFile?.mkdirs()
            r.body.byteStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        }
    }

    /** Downloads a whole song file to [target] with the editing pass. Call off the main thread. */
    fun downloadWhole(id: String, target: File, token: String) {
        if (Dav.isDav(id)) {
            Dav.download(id, target)
            return
        }
        if (Dbx.isDbx(id)) {
            Dbx.download(id, target)
            return
        }
        if (Odr.isOdr(id)) {
            Odr.download(id, target)
            return
        }
        val request =
            Request.Builder().url(mediaUrl(id)).header("Authorization", "Bearer " + passFor(id, token)).build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to the download")
            target.parentFile?.mkdirs()
            r.body.byteStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        }
    }

    /** A file's size as the Drive has it now, or -1 when it can't be asked. Call off the main thread. */
    fun sizeNow(id: String, token: String): Long =
        if (Dav.isDav(id)) Dav.sizeNow(id)
        else if (Dbx.isDbx(id)) Dbx.sizeNow(id)
        else if (Odr.isOdr(id)) Odr.sizeNow(id)
        else
            runCatching {
                    val request =
                        Request.Builder()
                            .url("$API/$id?fields=size")
                            .header("Authorization", "Bearer " + passFor(id, token))
                            .build()
                    http.newCall(request).execute().use { r ->
                        if (!r.isSuccessful) return -1L
                        JsonParser.parseString(r.body.string()).asJsonObject.get("size")?.asLong ?: -1L
                    }
                }
                .getOrDefault(-1L)

    /**
     * Downloads a file whole and checks it is all there, against the size the Drive gives for it NOW. A short download
     * is tried once more. The answer is the file's real size. Call off the main thread.
     */
    fun downloadChecked(id: String, target: File, token: String, known: Long): Long {
        val want = sizeNow(id, token).takeIf { it > 0 } ?: known
        repeat(2) { attempt ->
            downloadWhole(id, target, token)
            if (want <= 0 || target.length() == want) return target.length()
            if (attempt == 1)
                throw IOException("the download was cut short (" + target.length() + " of " + want + " bytes)")
        }
        return target.length()
    }

    /**
     * Puts [file] back in the Drive as the new version of the same file (same name, same folder, same place in the
     * person's Drive). Google keeps the old version for 30 days. Gives back the file's new size and change time. Call
     * off the main thread.
     */
    fun uploadNewVersion(
        id: String,
        file: File,
        mime: String,
        token: String,
        name: String? = null,
    ): Pair<Long, String> {
        mustBeOwn(id)
        val type = mime.ifBlank { "application/octet-stream" }
        // A new file name goes with the new version when given.
        val meta = JsonObject().apply { if (!name.isNullOrBlank()) addProperty("name", name) }.toString()
        val start =
            Request.Builder()
                .url(
                    "https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=resumable&fields=size,modifiedTime"
                )
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Content-Type", type)
                .header("X-Upload-Content-Length", file.length().toString())
                .patch(meta.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
        val session =
            http.newCall(start).execute().use { r ->
                if (r.code == 401) {
                    Google.forget()
                    throw SignedOut()
                }
                if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to starting the upload")
                r.header("Location") ?: throw IOException("Google Drive gave no upload address")
            }
        val slow = http.newBuilder().writeTimeout(10, TimeUnit.MINUTES).readTimeout(2, TimeUnit.MINUTES).build()
        val put = Request.Builder().url(session).put(file.asRequestBody(type.toMediaType())).build()
        slow.newCall(put).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to the upload")
            val o = JsonParser.parseString(r.body.string()).asJsonObject
            return (o.get("size")?.asString?.toLongOrNull() ?: file.length()) to
                o.get("modifiedTime")?.asString.orEmpty()
        }
    }

    /**
     * Puts a file in the Drive's bin. Google keeps it there for 30 days, so it can be brought back from
     * drive.google.com. Needs the edit permission's pass. Call off the main thread.
     */
    fun trash(id: String, token: String) {
        mustBeOwn(id)
        val request =
            Request.Builder()
                .url("$API/$id?fields=trashed")
                .header("Authorization", "Bearer $token")
                .patch("{\"trashed\":true}".toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
        }
    }

    /** Gives a file a new name, nothing else changed. The answer is its new change time. Call off the main thread. */
    fun setName(id: String, name: String, token: String): String {
        mustBeOwn(id)
        val body = JsonObject().apply { addProperty("name", name) }.toString()
        val request =
            Request.Builder()
                .url("$API/$id?fields=name,modifiedTime")
                .header("Authorization", "Bearer $token")
                .patch(body.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
        http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to the new name")
            return JsonParser.parseString(r.body.string()).asJsonObject.get("modifiedTime")?.asString.orEmpty()
        }
    }

    /** The sign-in has run out or was taken back: the person needs to sign in again. */
    class SignedOut : IOException("signed out")
}
