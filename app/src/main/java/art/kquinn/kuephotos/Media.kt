// v2026.12.31
package art.kquinn.kuephotos

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.Cursor
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.exifinterface.media.ExifInterface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One photo or video on the phone. [taken] is when it was taken, in milliseconds. */
data class Shot(
    val id: Long,
    val uri: Uri,
    val video: Boolean,
    val taken: Long,
    val name: String,
    val mime: String,
    val size: Long,
    val width: Int,
    val height: Int,
    /** A video's length in milliseconds; 0 for a photo. */
    val duration: Long,
    val albumId: String,
    val album: String,
    /** The folder on the phone, such as "DCIM/Camera/". */
    val path: String,
    val favourite: Boolean,
    /** In the bin: when the phone deletes it for good, in milliseconds. 0 when not in the bin. */
    val expires: Long = 0L,
)

/** A phone album (a folder of photos), with its newest photo as the cover. */
data class Album(val id: String, val name: String, val cover: Shot, val count: Int)

/** How much of the phone's photos KuePhotos has been allowed to see. */
enum class Access {
    ALL,
    SOME,
    NONE,
}

/** A line of the photo grid: a day's (or month's) heading, or the photo at [index] in the list being shown. */
sealed class Cell {
    data class Head(val label: String, val key: String) : Cell()

    data class Pic(val index: Int) : Cell()
}

/** Dates and sizes in words, the British way. Kept free of the phone so the checks can run anywhere. */
object Dates {
    private val dayThisYear = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val dayOtherYear = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)
    private val monthThisYear = DateTimeFormatter.ofPattern("MMMM", Locale.UK)
    private val monthOtherYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
    private val full = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.UK)
    private val words = DateTimeFormatter.ofPattern("yyyy MMMM MMM EEEE d", Locale.UK)

    fun day(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun dayLabel(day: LocalDate, today: LocalDate): String =
        when {
            day == today -> "Today"
            day == today.minusDays(1) -> "Yesterday"
            day.year == today.year -> day.format(dayThisYear)
            else -> day.format(dayOtherYear)
        }

    fun monthLabel(day: LocalDate, today: LocalDate): String =
        if (day.year == today.year) day.format(monthThisYear) else day.format(monthOtherYear)

    fun full(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(full)

    /** The words a date can be found by: "2023 March Mar Tuesday 14". */
    fun searchWords(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(words)

    fun yearsAgo(n: Int): String = if (n == 1) "1 year ago" else "$n years ago"

    /** A video's length: "0:42", "12:05", "1:02:09". */
    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.UK, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.UK, "%d:%02d", m, sec)
    }

    fun size(bytes: Long): String =
        when {
            bytes >= 1L shl 30 -> String.format(Locale.UK, "%.1f GB", bytes / (1L shl 30).toDouble())
            bytes >= 1L shl 20 -> String.format(Locale.UK, "%.1f MB", bytes / (1L shl 20).toDouble())
            bytes >= 1L shl 10 -> String.format(Locale.UK, "%d KB", bytes / (1L shl 10))
            else -> "$bytes bytes"
        }

    /**
     * The grid's lines for photos taken at [times] (newest first): a heading before each new day, or each new month
     * when [byMonth], then that day's photos.
     */
    fun cells(
        times: List<Long>,
        byMonth: Boolean,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Cell> {
        val out = ArrayList<Cell>(times.size + times.size / 8 + 1)
        var last: String? = null
        times.forEachIndexed { i, t ->
            val d = day(t, zone)
            val key = if (byMonth) "${d.year}-${d.monthValue}" else d.toString()
            if (key != last) {
                out += Cell.Head(if (byMonth) monthLabel(d, today) else dayLabel(d, today), key)
                last = key
            }
            out += Cell.Pic(i)
        }
        return out
    }
}

/** KuePhotos' own settings, kept on this phone and in Android's backup. */
object Prefs {
    /** Photos across the grid, 2 to 6. */
    var columns by mutableIntStateOf(4)
        private set

    /** Headings by month rather than by day. */
    var byMonth by mutableStateOf(false)
        private set

    /** Videos shown among the photos on the Photos page. */
    var videosInPhotos by mutableStateOf(true)
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("photos", Context.MODE_PRIVATE)
        prefs = p
        columns = p.getInt("columns", 4).coerceIn(2, 6)
        byMonth = p.getBoolean("byMonth", false)
        videosInPhotos = p.getBoolean("videosInPhotos", true)
    }

    fun chooseColumns(n: Int) {
        columns = n.coerceIn(2, 6)
        prefs?.edit()?.putInt("columns", columns)?.apply()
    }

    fun chooseByMonth(on: Boolean) {
        byMonth = on
        prefs?.edit()?.putBoolean("byMonth", on)?.apply()
    }

    fun chooseVideosInPhotos(on: Boolean) {
        videosInPhotos = on
        prefs?.edit()?.putBoolean("videosInPhotos", on)?.apply()
    }
}

/** The phone's photos and videos, read from Android's own list of them. */
object Media {
    var all by mutableStateOf<List<Shot>>(emptyList())
        private set

    var albumList by mutableStateOf<List<Album>>(emptyList())
        private set

    var trash by mutableStateOf<List<Shot>>(emptyList())
        private set

    var loaded by mutableStateOf(false)
        private set

    var loading by mutableStateOf(false)
        private set

    /** A short line saying what a button did; it goes by itself after a moment. */
    var told by mutableStateOf("")

    /** What to ask the phone for: every photo and video, and where each was taken. */
    fun permissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= 33) {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
        } else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACCESS_MEDIA_LOCATION)
    }
        .toTypedArray()

    fun access(context: Context): Access {
        fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= 33 ->
                when {
                    has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO) ->
                        Access.ALL
                    Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ->
                        Access.SOME
                    else -> Access.NONE
                }
            has(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.ALL
            else -> Access.NONE
        }
    }

    /** Reads every photo and video (and the bin) again. */
    suspend fun load(context: Context) {
        if (access(context) == Access.NONE) return
        if (loading) return
        loading = true
        val started = System.currentTimeMillis()
        try {
            val (shots, binned) =
                withContext(Dispatchers.IO) {
                    val shots =
                        (query(context, video = false, trashed = false) + query(context, video = true, trashed = false))
                            .sortedByDescending { it.taken }
                    val binned =
                        if (Build.VERSION.SDK_INT >= 30)
                            (query(context, false, true) + query(context, true, true)).sortedBy { it.expires }
                        else emptyList()
                    shots to binned
                }
            all = shots
            trash = binned
            albumList =
                withContext(Dispatchers.Default) {
                    shots
                        .groupBy { it.albumId }
                        .map { (id, list) ->
                            Album(id, list.first().album.ifBlank { "Other" }, list.first(), list.size)
                        }
                        .sortedWith(
                            compareByDescending<Album> { it.name.equals("Camera", true) }
                                .thenByDescending { it.cover.taken }
                        )
                }
            loaded = true
            Report.note(
                "read " +
                    shots.size +
                    " (" +
                    shots.count { it.video } +
                    " videos), " +
                    binned.size +
                    " in the bin, in " +
                    (System.currentTimeMillis() - started) +
                    " ms"
            )
        } catch (e: Exception) {
            Report.note("reading the photos failed: " + e.javaClass.simpleName + " " + e.message)
            told = "Couldn't read the photos. Try again."
        } finally {
            loading = false
        }
    }

    private fun query(context: Context, video: Boolean, trashed: Boolean): List<Shot> {
        val base =
            if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val cols =
            mutableListOf(
                "_id",
                "_display_name",
                "mime_type",
                "_size",
                "width",
                "height",
                "datetaken",
                "date_modified",
                "date_added",
                "bucket_id",
                "bucket_display_name",
            )
        if (video) cols += "duration"
        cols += if (Build.VERSION.SDK_INT >= 29) "relative_path" else "_data"
        if (Build.VERSION.SDK_INT >= 30) {
            cols += "is_favorite"
            cols += "date_expires"
        }
        val resolver = context.contentResolver
        val cursor: Cursor? =
            if (trashed && Build.VERSION.SDK_INT >= 30) {
                resolver.query(
                    base,
                    cols.toTypedArray(),
                    Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) },
                    null,
                )
            } else resolver.query(base, cols.toTypedArray(), null, null, null)
        val out = ArrayList<Shot>()
        cursor?.use { c ->
            fun col(name: String) = c.getColumnIndex(name)
            val iId = col("_id")
            val iName = col("_display_name")
            val iMime = col("mime_type")
            val iSize = col("_size")
            val iW = col("width")
            val iH = col("height")
            val iTaken = col("datetaken")
            val iMod = col("date_modified")
            val iAdded = col("date_added")
            val iBucket = col("bucket_id")
            val iBucketName = col("bucket_display_name")
            val iDur = col("duration")
            val iPath = col(if (Build.VERSION.SDK_INT >= 29) "relative_path" else "_data")
            val iFav = col("is_favorite")
            val iExp = col("date_expires")
            fun long(i: Int) = if (i >= 0 && !c.isNull(i)) c.getLong(i) else 0L
            fun text(i: Int) = if (i >= 0 && !c.isNull(i)) c.getString(i).orEmpty() else ""
            while (c.moveToNext()) {
                val id = long(iId)
                val taken =
                    long(iTaken).takeIf { it > 0 } ?: (long(iMod) * 1000).takeIf { it > 0 } ?: (long(iAdded) * 1000)
                val rawPath = text(iPath)
                val path = if (Build.VERSION.SDK_INT >= 29) rawPath else rawPath.substringBeforeLast('/', "") + "/"
                out +=
                    Shot(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id),
                        video = video,
                        taken = taken,
                        name = text(iName),
                        mime = text(iMime),
                        size = long(iSize),
                        width = long(iW).toInt(),
                        height = long(iH).toInt(),
                        duration = if (video) long(iDur) else 0L,
                        albumId = text(iBucket),
                        album = text(iBucketName),
                        path = path,
                        favourite = long(iFav) == 1L,
                        expires = if (trashed) long(iExp) * 1000 else 0L,
                    )
            }
        }
        return out
    }

    fun favourites(): List<Shot> = all.filter { it.favourite }

    fun videos(): List<Shot> = all.filter { it.video }

    fun screenshots(): List<Shot> = all.filter {
        it.album.contains("screenshot", true) || it.path.contains("screenshot", true)
    }

    fun albums(): List<Album> = albumList

    fun inAlbum(id: String): List<Shot> = all.filter { it.albumId == id }

    /** Photos taken on this day in earlier years: how many years ago, and that day's photos. */
    fun onThisDay(today: LocalDate = LocalDate.now()): List<Pair<Int, List<Shot>>> =
        all.filter { s ->
                val d = Dates.day(s.taken)
                d.monthValue == today.monthValue && d.dayOfMonth == today.dayOfMonth && d.year < today.year
            }
            .groupBy { today.year - Dates.day(it.taken).year }
            .toSortedMap()
            .map { (years, shots) -> years to shots }

    /** Every photo whose name, album, folder or date holds every word typed ("2023 march", "camera", "video"). */
    fun search(typed: String): List<Shot> {
        val words = typed.lowercase(Locale.UK).split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return all.filter { s ->
            val hay =
                (s.name +
                        " " +
                        s.album +
                        " " +
                        s.path +
                        " " +
                        Dates.searchWords(s.taken) +
                        (if (s.video) " video videos" else " photo photos") +
                        (if (s.favourite) " favourite favourites" else ""))
                    .lowercase(Locale.UK)
            // What is in the photo counts too, once it has been looked at.
            val sight = Seen.all[s.id]
            words.all { it in hay || Seen.holds(sight, it) }
        }
    }

    /** The years there are photos from, newest first. */
    fun years(): List<Int> = all.map { Dates.day(it.taken).year }.distinct().sortedDescending()

    // Changes the phone asks the person about first (Android 11 on)

    /** Into the bin ([put] true) or back out of it. Null before Android 11. */
    fun binRequest(context: Context, shots: List<Shot>, put: Boolean): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30 && shots.isNotEmpty())
            MediaStore.createTrashRequest(context.contentResolver, shots.map { it.uri }, put).intentSender
        else null

    /** Gone for good. Null before Android 11. */
    fun deleteRequest(context: Context, shots: List<Shot>): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30 && shots.isNotEmpty())
            MediaStore.createDeleteRequest(context.contentResolver, shots.map { it.uri }).intentSender
        else null

    /** Favourite or not. Null before Android 11. */
    fun favouriteRequest(context: Context, shots: List<Shot>, on: Boolean): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30 && shots.isNotEmpty())
            MediaStore.createFavoriteRequest(context.contentResolver, shots.map { it.uri }, on).intentSender
        else null

    /** Before Android 11 there is no bin: deleted straight away. Gives back how many went. */
    fun deleteNow(resolver: ContentResolver, shots: List<Shot>): Int = shots.count { s ->
        runCatching { resolver.delete(s.uri, null, null) > 0 }.getOrDefault(false)
    }

    /** Where a place is, in words ("York, England"), from the phone's own place finder. Null when it can't say. */
    @Suppress("DEPRECATION")
    fun placeName(context: Context, lat: Double, lon: Double): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(context, Locale.UK).getFromLocation(lat, lon, 1)?.firstOrNull() ?: return null
        listOfNotNull(a.subLocality ?: a.locality, a.subAdminArea ?: a.adminArea, a.countryName)
            .distinct()
            .joinToString(", ")
            .ifBlank { null }
    }
        .getOrNull()

    /** The details a photo holds inside it: camera and where it was taken. */
    data class Inside(val camera: String?, val lat: Double?, val lon: Double?)

    /** A photo as the camera left it: Android takes the place out of it otherwise. */
    fun whole(context: Context, uri: Uri): Uri =
        if (
            Build.VERSION.SDK_INT >= 29 &&
                context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
        )
            runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
        else uri

    fun inside(context: Context, shot: Shot): Inside {
        if (shot.video) return Inside(null, null, null)
        return runCatching {
            context.contentResolver.openInputStream(whole(context, shot.uri))?.use { stream ->
                val exif = ExifInterface(stream)
                val camera =
                    listOfNotNull(exif.getAttribute(ExifInterface.TAG_MAKE), exif.getAttribute(ExifInterface.TAG_MODEL))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .joinToString(" ")
                        .ifBlank { null }
                val ll = exif.latLong
                Inside(camera, ll?.get(0), ll?.get(1))
            } ?: Inside(null, null, null)
        }
            .getOrElse { Inside(null, null, null) }
    }
}
