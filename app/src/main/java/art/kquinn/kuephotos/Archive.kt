// v2026.12.24
package art.kquinn.kuephotos

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

/**
 * Where the archive goes: a Google account, the home computer, or any cloud storage that speaks WebDAV (Koofr, pCloud,
 * Nextcloud and others).
 */
enum class PlaceKind {
    GOOGLE,
    HOME,
    DAV,
}

/**
 * The archive's place: a Google account ([email]); a shared folder on the home computer; or a cloud storage's WebDAV
 * address ([host]) and sign-in ([user]), named [service] ("Koofr").
 */
data class Place(
    val kind: PlaceKind,
    val email: String = "",
    val host: String = "",
    val share: String = "",
    val user: String = "",
    val service: String? = null,
) {
    val id: String
        get() =
            when (kind) {
                PlaceKind.GOOGLE -> "g:$email"
                PlaceKind.HOME -> "h:$host/$share/$user"
                PlaceKind.DAV -> "d:$host/$user"
            }

    val label: String
        get() =
            when (kind) {
                PlaceKind.GOOGLE -> email
                PlaceKind.HOME -> "$host › $share"
                PlaceKind.DAV -> (service ?: "Cloud storage") + " · " + user
            }
}

/** One photo or video safely in the archive: what it is, and where it went ([remote]). */
data class Kept(
    val key: String,
    val name: String,
    val mime: String,
    val size: Long,
    val taken: Long,
    val video: Boolean,
    val width: Int,
    val height: Int,
    val remote: String,
    /** The small picture kept on this phone for the archive's grid; empty when this phone has none. */
    val thumb: String = "",
)

/** The archive place, as KuePhotos talks to it. Every call blocks: run them off the main thread. */
interface Remote {
    /** Used and total space, when the place can say. */
    fun space(): Pair<Long, Long?>?

    /** Puts the photo in the archive. Gives back where it went and how big it is there. */
    fun put(context: Context, shot: Shot, progress: (Int) -> Unit): Pair<String, Long>

    fun get(ref: String, size: Long, target: File, progress: (Int) -> Unit)

    /** The archive's own list, kept beside the photos, so a new phone can see them too. */
    fun readIndex(): String?

    fun writeIndex(text: String)
}

/** The archive folder in a Google account: KuePhotos › a folder per year. Only files KuePhotos made can be seen. */
class DriveRemote(private val token: String) : Remote {
    private val http = Net.http.newBuilder().writeTimeout(120, TimeUnit.SECONDS).build()
    private val folders = HashMap<String, String>()

    private fun send(request: Request): String =
        http.newCall(request).execute().use { r ->
            if (r.code == 401) throw IOException("Google wants the account signed in again. Settings › Account.")
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + ": " + r.body.string().take(160))
            r.body.string()
        }

    private fun signed(url: String) = Request.Builder().url(url).header("Authorization", "Bearer $token")

    private fun get(url: String): JsonObject = JsonParser.parseString(send(signed(url).build())).asJsonObject

    private fun q(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun folder(name: String, parent: String): String {
        val key = "$parent/$name"
        synchronized(folders) { folders[key] }
            ?.let {
                return it
            }
        val search =
            "mimeType='$FOLDER' and name='" + name.replace("'", "\\'") + "' and '$parent' in parents and trashed=false"
        val found = get("$API/files?q=" + q(search) + "&fields=files(id)&spaces=drive").getAsJsonArray("files")
        val id =
            if (found.size() > 0) found[0].asJsonObject.get("id").asString
            else {
                val body =
                    JsonObject()
                        .apply {
                            addProperty("name", name)
                            addProperty("mimeType", FOLDER)
                            add("parents", JsonArray().apply { add(parent) })
                        }
                        .toString()
                        .toRequestBody("application/json".toMediaType())
                JsonParser.parseString(send(signed("$API/files?fields=id").post(body).build()))
                    .asJsonObject
                    .get("id")
                    .asString
            }
        synchronized(folders) { folders[key] = id }
        return id
    }

    private fun top() = folder("KuePhotos", "root")

    override fun space(): Pair<Long, Long?> {
        val q = get("$API/about?fields=storageQuota(limit,usage)").getAsJsonObject("storageQuota")
        return (q.get("usage")?.asString?.toLongOrNull() ?: 0L) to q.get("limit")?.asString?.toLongOrNull()
    }

    override fun put(context: Context, shot: Shot, progress: (Int) -> Unit): Pair<String, Long> {
        val parent = folder(Dates.day(shot.taken).year.toString(), top())
        val id =
            upload(
                parent,
                shot.name.ifBlank { "photo" },
                shot.mime.ifBlank { "application/octet-stream" },
                shot.size,
                progress,
            ) {
                context.contentResolver.openInputStream(shot.uri)
            }
        val size = get("$API/files/$id?fields=size").get("size")?.asString?.toLongOrNull() ?: -1L
        return id to size
    }

    private fun upload(
        parent: String,
        name: String,
        mime: String,
        size: Long,
        progress: (Int) -> Unit,
        open: () -> InputStream?,
    ): String {
        val meta =
            JsonObject()
                .apply {
                    addProperty("name", name)
                    add("parents", JsonArray().apply { add(parent) })
                }
                .toString()
                .toRequestBody("application/json; charset=UTF-8".toMediaType())
        val start =
            signed("$UPLOAD?uploadType=resumable&fields=id")
                .header("X-Upload-Content-Type", mime)
                .apply { if (size > 0) header("X-Upload-Content-Length", size.toString()) }
                .post(meta)
                .build()
        val where =
            http.newCall(start).execute().use { r ->
                if (r.code == 401) throw IOException("Google wants the account signed in again. Settings › Account.")
                if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to the upload")
                r.header("Location") ?: throw IOException("Google Drive gave nowhere to send the file")
            }
        val body =
            object : RequestBody() {
                override fun contentType() = mime.toMediaType()

                override fun contentLength() = if (size > 0) size else -1L

                override fun writeTo(sink: BufferedSink) {
                    (open() ?: throw IOException("the photo couldn't be opened")).use {
                        copy(it, size, progress) { b, n -> sink.write(b, 0, n) }
                    }
                }
            }
        return JsonParser.parseString(send(Request.Builder().url(where).put(body).build()))
            .asJsonObject
            .get("id")
            .asString
    }

    override fun get(ref: String, size: Long, target: File, progress: (Int) -> Unit) =
        download(target, size, progress) { write ->
            http.newCall(signed("$API/files/$ref?alt=media").build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to the download")
                r.body.byteStream().use(write)
            }
        }

    private fun indexId(): String? {
        val search = "name='$INDEX' and '" + top() + "' in parents and trashed=false"
        val found = get("$API/files?q=" + q(search) + "&fields=files(id)&spaces=drive").getAsJsonArray("files")
        return if (found.size() > 0) found[0].asJsonObject.get("id").asString else null
    }

    override fun readIndex(): String? {
        val id = indexId() ?: return null
        return send(signed("$API/files/$id?alt=media").build())
    }

    override fun writeIndex(text: String) {
        val id = indexId()
        if (id == null) {
            val bytes = text.toByteArray()
            upload(top(), INDEX, "application/json", bytes.size.toLong(), {}) { bytes.inputStream() }
        } else {
            send(
                signed("$UPLOAD/$id?uploadType=media")
                    .patch(text.toRequestBody("application/json".toMediaType()))
                    .build()
            )
        }
    }

    companion object {
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        private const val FOLDER = "application/vnd.google-apps.folder"
        const val INDEX = "kuephotos-archive.json"
    }
}

/** The archive folder on the home computer's shared folder: KuePhotos\year\. Works on the home Wi-Fi. */
class HomeRemote(private val place: Place, private val password: String) : Remote {
    private fun <T> onShare(work: (DiskShare) -> T): T {
        val config =
            SmbConfig.builder()
                .withTimeout(20, TimeUnit.SECONDS)
                .withSoTimeout(60, TimeUnit.SECONDS)
                .withSecurityProvider(BCSecurityProvider())
                .build()
        SMBClient(config).use { client ->
            val connection =
                try {
                    client.connect(place.host)
                } catch (e: Exception) {
                    throw IOException(
                        "Couldn't reach " + place.host + ". Is the computer on, and the phone on the same Wi-Fi?"
                    )
                }
            connection.use {
                val (domain, user) =
                    if (place.user.contains('\\')) place.user.substringBefore('\\') to place.user.substringAfter('\\')
                    else null to place.user
                val session =
                    try {
                        it.authenticate(AuthenticationContext(user, password.toCharArray(), domain))
                    } catch (e: Exception) {
                        throw IOException(place.host + " turned the name and password down.")
                    }
                session.use { s ->
                    val share =
                        try {
                            s.connectShare(place.share) as DiskShare
                        } catch (e: Exception) {
                            throw IOException(place.host + " has no shared folder called " + place.share + ".")
                        }
                    return share.use(work)
                }
            }
        }
    }

    private fun ensure(share: DiskShare, path: String) {
        var at = ""
        for (part in path.split('\\')) {
            at = if (at.isEmpty()) part else "$at\\$part"
            if (!share.folderExists(at)) share.mkdir(at)
        }
    }

    /** Connects once and makes the KuePhotos folder: proof the details are right. */
    fun check() = onShare { ensure(it, "KuePhotos") }

    override fun space(): Pair<Long, Long?>? = runCatching {
        onShare { share ->
            val info = share.shareInformation
            (info.totalSpace - info.freeSpace) to info.totalSpace
        }
    }
        .getOrNull()

    override fun put(context: Context, shot: Shot, progress: (Int) -> Unit): Pair<String, Long> = onShare { share ->
        val dir = "KuePhotos\\" + Dates.day(shot.taken).year
        ensure(share, dir)
        val path = freePath(dir, "\\", shot.name) { share.fileExists(it) }
        (context.contentResolver.openInputStream(shot.uri) ?: throw IOException("the photo couldn't be opened")).use {
            write(share, path, it, shot.size, progress)
        }
        path to share.getFileInformation(path).standardInformation.endOfFile
    }

    private fun write(share: DiskShare, path: String, input: InputStream, size: Long, progress: (Int) -> Unit) {
        val file =
            share.openFile(
                path,
                setOf(AccessMask.GENERIC_WRITE, AccessMask.DELETE),
                setOf(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                setOf(SMB2ShareAccess.FILE_SHARE_READ),
                SMB2CreateDisposition.FILE_OVERWRITE_IF,
                setOf(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE),
            )
        var ok = false
        try {
            file.outputStream.use { out -> copy(input, size, progress) { b, n -> out.write(b, 0, n) } }
            ok = true
        } finally {
            if (!ok) runCatching { file.deleteOnClose() }
            file.close()
        }
    }

    private fun <T> read(share: DiskShare, path: String, use: (InputStream) -> T): T =
        share
            .openFile(
                path,
                setOf(AccessMask.GENERIC_READ),
                null,
                setOf(SMB2ShareAccess.FILE_SHARE_READ),
                SMB2CreateDisposition.FILE_OPEN,
                setOf(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE),
            )
            .use { f -> f.inputStream.use(use) }

    override fun get(ref: String, size: Long, target: File, progress: (Int) -> Unit) = onShare { share ->
        download(target, size, progress) { write -> read(share, ref, write) }
    }

    override fun readIndex(): String? = onShare { share ->
        val path = "KuePhotos\\" + DriveRemote.INDEX
        if (!share.fileExists(path)) return@onShare null
        read(share, path) { it.readBytes().toString(Charsets.UTF_8) }
    }

    override fun writeIndex(text: String) = onShare { share ->
        ensure(share, "KuePhotos")
        val bytes = text.toByteArray()
        write(share, "KuePhotos\\" + DriveRemote.INDEX, bytes.inputStream(), bytes.size.toLong()) {}
    }
}

/**
 * The archive folder in a cloud storage that speaks WebDAV (Koofr, pCloud, Nextcloud, a NAS): KuePhotos/year/ under the
 * address given. Signed in with the storage's own name and password (Koofr wants an app password).
 */
class DavRemote(private val place: Place, password: String) : Remote {
    private val http = Net.http.newBuilder().writeTimeout(120, TimeUnit.SECONDS).build()
    private val auth = Credentials.basic(place.user, password)
    private val base = place.host.trimEnd('/')
    private val who = place.service ?: "The cloud storage"

    private fun url(path: String) =
        base +
            "/" +
            path
                .split('/')
                .filter { it.isNotEmpty() }
                .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun request(path: String) = Request.Builder().url(url(path)).header("Authorization", auth)

    private fun call(r: Request): Response {
        val response =
            try {
                http.newCall(r).execute()
            } catch (e: IOException) {
                throw IOException(
                    "Couldn't reach " + (place.service ?: "the cloud storage") + ". Check the internet and try again."
                )
            }
        if (response.code == 401 || response.code == 403) {
            response.close()
            throw IOException(
                who +
                    " turned the name and password down." +
                    if (place.service == "Koofr") " Koofr needs an app password." else ""
            )
        }
        return response
    }

    private fun exists(path: String): Boolean = call(request(path).head().build()).use { it.isSuccessful }

    private fun ensure(path: String) {
        var at = ""
        for (part in path.split('/').filter { it.isNotEmpty() }) {
            at = if (at.isEmpty()) part else "$at/$part"
            // 201 made; 405 is already there.
            call(request(at).method("MKCOL", null).build()).use { r ->
                if (!r.isSuccessful && r.code != 405 && r.code != 301)
                    throw IOException("$who answered " + r.code + " making a folder")
            }
        }
    }

    private fun propfind(path: String, body: String): String =
        call(
                request(path)
                    .header("Depth", "0")
                    .method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType()))
                    .build()
            )
            .use { r ->
                if (!r.isSuccessful) throw IOException("$who answered " + r.code)
                r.body.string()
            }

    private fun tag(xml: String, name: String): Long? =
        Regex("<(?:[A-Za-z0-9]+:)?$name[^>]*>\\s*(\\d+)\\s*</", RegexOption.IGNORE_CASE)
            .find(xml)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()

    /** Connects once and makes the KuePhotos folder: proof the details are right. */
    fun check() {
        ensure("KuePhotos")
    }

    override fun space(): Pair<Long, Long?>? = runCatching {
        val xml =
            propfind(
                "",
                """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:quota-used-bytes/><d:quota-available-bytes/></d:prop></d:propfind>""",
            )
        val used = tag(xml, "quota-used-bytes") ?: return@runCatching null
        val free = tag(xml, "quota-available-bytes")
        used to free?.let { used + it }
    }
        .getOrNull()

    override fun put(context: Context, shot: Shot, progress: (Int) -> Unit): Pair<String, Long> {
        val dir = "KuePhotos/" + Dates.day(shot.taken).year
        ensure(dir)
        val path = freePath(dir, "/", shot.name) { exists(it) }
        val mime = shot.mime.ifBlank { "application/octet-stream" }
        val body =
            object : RequestBody() {
                override fun contentType() = mime.toMediaType()

                override fun contentLength() = if (shot.size > 0) shot.size else -1L

                override fun writeTo(sink: BufferedSink) {
                    (context.contentResolver.openInputStream(shot.uri)
                            ?: throw IOException("the photo couldn't be opened"))
                        .use { copy(it, shot.size, progress) { b, k -> sink.write(b, 0, k) } }
                }
            }
        call(request(path).put(body).build()).use { r ->
            if (!r.isSuccessful) throw IOException("$who answered " + r.code + " to the upload")
        }
        val size =
            runCatching {
                tag(
                    propfind(
                        path,
                        """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:getcontentlength/></d:prop></d:propfind>""",
                    ),
                    "getcontentlength",
                )
            }
                .getOrNull() ?: -1L
        return path to size
    }

    override fun get(ref: String, size: Long, target: File, progress: (Int) -> Unit) =
        download(target, size, progress) { write ->
            call(request(ref).get().build()).use { r ->
                if (!r.isSuccessful) throw IOException("$who answered " + r.code + " to the download")
                r.body.byteStream().use(write)
            }
        }

    override fun readIndex(): String? =
        call(request("KuePhotos/" + DriveRemote.INDEX).get().build()).use { r ->
            if (r.isSuccessful) r.body.string() else null
        }

    override fun writeIndex(text: String) {
        ensure("KuePhotos")
        call(
                request("KuePhotos/" + DriveRemote.INDEX)
                    .put(text.toRequestBody("application/json".toMediaType()))
                    .build()
            )
            .use { r ->
                if (!r.isSuccessful) throw IOException("$who answered " + r.code + " saving the archive's list")
            }
    }
}

/** Copies [input] on, telling [progress] how far it has got, 0 to 100. */
private fun copy(input: InputStream, size: Long, progress: (Int) -> Unit, write: (ByteArray, Int) -> Unit) {
    val buffer = ByteArray(256 * 1024)
    var done = 0L
    var shown = -1
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        write(buffer, n)
        done += n
        if (size > 0) {
            val p = (done * 100 / size).toInt().coerceAtMost(100)
            if (p != shown) {
                shown = p
                progress(p)
            }
        }
    }
}

/** A name safe on any computer: characters Windows won't take become "_". Blank becomes [blank]. */
fun safeName(name: String, blank: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { blank }

/** [name] in [dir], or "name (2).ext" and on, so nothing already there is written over. */
internal fun freePath(dir: String, sep: String, name: String, taken: (String) -> Boolean): String {
    val clean = safeName(name, "photo")
    val dot = clean.lastIndexOf('.')
    var path = dir + sep + clean
    var n = 2
    while (taken(path)) {
        path = dir + sep + (if (dot > 0) clean.substring(0, dot) + " ($n)" + clean.substring(dot) else "$clean ($n)")
        n++
    }
    return path
}

/**
 * Downloads into [target] through a ".part" file, so a download cut short never leaves a half file behind. [fetch]
 * opens the place's copy and hands its bytes to the function it is given.
 */
internal fun download(target: File, size: Long, progress: (Int) -> Unit, fetch: ((InputStream) -> Unit) -> Unit) {
    val part = File(target.path + ".part")
    try {
        part.outputStream().use { out -> fetch { input -> copy(input, size, progress) { b, n -> out.write(b, 0, n) } } }
    } catch (e: Exception) {
        part.delete()
        throw e
    }
    target.delete()
    if (!part.renameTo(target)) throw IOException("the downloaded file couldn't be kept")
}

/**
 * Puts [file] on the phone as a new photo or video in [folder] (under Pictures or Movies), dated [taken]. Shown only
 * once it is whole. Gives back its address. Android 10 or later.
 */
@RequiresApi(29)
fun saveToPhone(
    context: Context,
    file: File,
    name: String,
    mime: String,
    video: Boolean,
    folder: String,
    taken: Long,
): Uri {
    val resolver = context.contentResolver
    val collection =
        if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val values =
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) "Movies/" else "Pictures/") + folder)
            put(MediaStore.MediaColumns.DATE_TAKEN, taken)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    val uri = resolver.insert(collection, values) ?: throw IOException("the phone wouldn't take it")
    try {
        (resolver.openOutputStream(uri) ?: throw IOException("the phone wouldn't take it")).use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
    return uri
}

/**
 * The archive: photos and videos copied to the place the person chose, each one checked there before it counts. Free up
 * space then takes the phone's copy of those that are safely there (through the phone's bin, 30 days).
 */
object Archive {
    var place by mutableStateOf<Place?>(null)
        private set

    var kept by mutableStateOf<List<Kept>>(emptyList())
        private set

    var space by mutableStateOf<Pair<Long, Long?>?>(null)
        private set

    /** Google accounts: archive only on Wi-Fi (on by default). */
    var wifiOnly by mutableStateOf(true)
        private set

    // The job, for the screen

    var running by mutableStateOf(false)
        private set

    var done by mutableIntStateOf(0)
        private set

    var total by mutableIntStateOf(0)
        private set

    var current by mutableStateOf("")
        private set

    var percent by mutableIntStateOf(0)
        private set

    /** The end of the last job: what went, and what didn't and why. */
    var result by mutableStateOf<List<String>>(emptyList())
        private set

    private val keys = HashSet<String>()
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: SharedPreferences? = null
    private var file: File? = null
    private var thumbs: File? = null
    private var synced = false

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("archive", Context.MODE_PRIVATE)
        prefs = p
        wifiOnly = p.getBoolean("wifiOnly", true)
        place = p.getString("place", null)?.let { runCatching { Gson().fromJson(it, Place::class.java) }.getOrNull() }
        file = File(context.filesDir, "archive.json")
        thumbs = File(context.filesDir, "thumbs").apply { mkdirs() }
        kept =
            runCatching { Gson().fromJson(file!!.readText(), Array<Kept>::class.java).toList() }
                .getOrDefault(emptyList())
        synchronized(keys) {
            keys.clear()
            keys.addAll(kept.map { it.key })
        }
    }

    fun chooseWifiOnly(on: Boolean) {
        wifiOnly = on
        prefs?.edit()?.putBoolean("wifiOnly", on)?.apply()
    }

    /** What makes a phone photo the same one: its number on the phone, its size and when it was taken. */
    fun key(shot: Shot) = shot.id.toString() + ":" + shot.size + ":" + shot.taken

    fun isKept(shot: Shot) = synchronized(keys) { key(shot) in keys }

    /** The photos on this phone that are not in the archive yet. */
    fun waiting(): List<Shot> = Media.all.filter { !isKept(it) }

    /** The photos on this phone that are safely in the archive, so the phone's copy can go. */
    fun freeable(): List<Shot> = Media.all.filter { isKept(it) }

    fun thumbOf(k: Kept): File? = k.thumb.takeIf { it.isNotEmpty() }?.let { File(thumbs, it) }?.takeIf { it.exists() }

    /** The place is set, after it has been checked. Its list, if it has one, is read in. */
    fun use(context: Context, p: Place) {
        place = p
        prefs?.edit()?.putString("place", Gson().toJson(p))?.apply()
        synced = false
        Report.note("archive place: " + p.kind.name.lowercase())
        scope.launch { runCatching { sync(context) } }
    }

    /** Talks to the place. Throws with plain words when it can't. */
    suspend fun remote(context: Context): Remote {
        val p = place ?: throw IOException("Choose where the archive goes first.")
        return when (p.kind) {
            PlaceKind.GOOGLE ->
                DriveRemote(
                    Google.token(context, p.email)
                        ?: throw IOException("Google wants " + p.email + " signed in again. Settings › Account.")
                )
            PlaceKind.HOME ->
                HomeRemote(
                    p,
                    Secrets.read(context, p.id)
                        ?: throw IOException("The home computer's password is needed again. Settings › Account."),
                )
            PlaceKind.DAV ->
                DavRemote(
                    p,
                    Secrets.read(context, p.id)
                        ?: throw IOException(
                            "The " + (p.service ?: "cloud storage") + " password is needed again. Settings › Account."
                        ),
                )
        }
    }

    /** Reads the place's own list and adds anything this phone didn't know (a new phone sees the whole archive). */
    suspend fun sync(context: Context) =
        withContext(Dispatchers.IO) {
            if (synced) return@withContext
            val r = remote(context)
            space = runCatching { r.space() }.getOrNull()
            val theirs =
                r.readIndex()
                    ?.let { runCatching { Gson().fromJson(it, Array<Kept>::class.java).toList() }.getOrNull() }
                    .orEmpty()
            val mine = kept.associateBy { it.key }
            val added = theirs.filter { it.key !in mine }
            if (added.isNotEmpty()) save(kept + added.map { it.copy(thumb = "") })
            synced = true
            Report.note("archive list read: " + theirs.size + " there, " + added.size + " new to this phone")
        }

    private fun save(list: List<Kept>) {
        kept = list.sortedByDescending { it.taken }
        synchronized(keys) {
            keys.clear()
            keys.addAll(kept.map { it.key })
        }
        runCatching { file?.writeText(Gson().toJson(kept)) }
    }

    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** Archives every photo and video not yet there, one at a time, each checked on arrival. */
    fun start(context: Context) {
        if (running) return
        val app = context.applicationContext
        job = scope.launch {
            running = true
            result = emptyList()
            val list = waiting()
            total = list.size
            done = 0
            val failed = ArrayList<String>()
            var sent = 0
            try {
                if (place?.kind == PlaceKind.GOOGLE && wifiOnly && !onWifi(app))
                    throw IOException("Not on Wi-Fi. Archiving to Google waits for Wi-Fi (Settings › Account).")
                val r = remote(app)
                runCatching { sync(app) }
                for (shot in list) {
                    if (!isActive) break
                    current = shot.name
                    percent = 0
                    try {
                        val (ref, size) = r.put(app, shot) { percent = it }
                        if (shot.size > 0 && size != shot.size)
                            throw IOException(
                                "the copy there is " + Dates.size(size) + ", not " + Dates.size(shot.size)
                            )
                        val thumb = thumbFor(app, shot)
                        save(
                            kept +
                                Kept(
                                    key(shot),
                                    shot.name,
                                    shot.mime,
                                    shot.size,
                                    shot.taken,
                                    shot.video,
                                    shot.width,
                                    shot.height,
                                    ref,
                                    thumb,
                                )
                        )
                        sent++
                        if (sent % 20 == 0) runCatching { r.writeIndex(Gson().toJson(kept)) }
                    } catch (e: IOException) {
                        failed += shot.name + ": " + (e.message ?: "it didn't go")
                        // The place can't be reached at all: no point trying the rest now.
                        if (
                            e.message?.startsWith("Couldn't reach") == true ||
                                e.message?.contains("signed in again") == true
                        )
                            break
                    }
                    done++
                }
                runCatching { r.writeIndex(Gson().toJson(kept)) }
                    .onFailure { failed += "The archive's list: " + (it.message ?: "not saved") }
                space = runCatching { r.space() }.getOrNull()
            } catch (e: IOException) {
                failed += e.message ?: "The archive place couldn't be reached."
            } finally {
                result =
                    listOf(
                        "Done: $sent archived" +
                            if (total > sent + failed.size) " (" + (total - sent - failed.size) + " left for next time)"
                            else ""
                    ) +
                        failed.take(12).map { "Not done: $it" } +
                        if (failed.size > 12) listOf("And " + (failed.size - 12) + " more not done") else emptyList()
                Report.note("archive: " + sent + " of " + total + " sent, " + failed.size + " not")
                running = false
                current = ""
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    /** A small picture of the photo, kept on this phone, so the archive shows it even once the phone's copy is gone. */
    private fun thumbFor(context: Context, shot: Shot): String = runCatching {
        val bitmap: Bitmap =
            (if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(shot.uri, Size(320, 320), null)
            else oldThumb(context, shot)) ?: return ""
        val name = key(shot).replace(':', '_') + ".jpg"
        File(thumbs, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        name
    }
        .getOrDefault("")

    @Suppress("DEPRECATION")
    private fun oldThumb(context: Context, shot: Shot): Bitmap? =
        if (shot.video)
            MediaStore.Video.Thumbnails.getThumbnail(
                context.contentResolver,
                shot.id,
                MediaStore.Video.Thumbnails.MINI_KIND,
                null,
            )
        else
            MediaStore.Images.Thumbnails.getThumbnail(
                context.contentResolver,
                shot.id,
                MediaStore.Images.Thumbnails.MINI_KIND,
                null,
            )

    /**
     * Brings an archived photo back onto the phone (Pictures › KuePhotos, or Movies › KuePhotos). Gives back its new
     * address.
     */
    suspend fun bringBack(context: Context, k: Kept, progress: (Int) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < 29) throw IOException("Bringing photos back needs Android 10 or later.")
            val r = remote(context)
            val temp = File(context.cacheDir, "back").apply { mkdirs() }.let { File(it, k.key.replace(':', '_')) }
            val uri =
                try {
                    r.get(k.remote, k.size, temp, progress)
                    saveToPhone(context, temp, k.name, k.mime, k.video, "KuePhotos", k.taken)
                } finally {
                    temp.delete()
                }
            Report.note("brought back 1 from the archive")
            uri
        }

    /** After a photo comes back, the phone's new copy is matched to the archived one so it isn't archived twice. */
    fun matchBack(k: Kept) {
        val back = Media.all.firstOrNull { it.name == k.name && it.size == k.size && !isKept(it) } ?: return
        save(kept.map { if (it.key == k.key) it.copy(key = key(back)) else it })
    }
}
