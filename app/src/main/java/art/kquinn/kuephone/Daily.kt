// v2026.12.31
package art.kquinn.kuephone

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.Uri
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.TimeZone
import okhttp3.Request

/**
 * A new wallpaper every day: a famous painting or print. The list is in the app (assets/pictures.txt), chosen by hand
 * from what two museums give away for any use; the picture itself comes from the museum, cut to the phone's shape
 * where the painting is at its best. Pictures of a season come round in that season.
 */
object Daily {
    /** What the pictures can be of, in the order of the setting, with each one's letter in the list. */
    val KINDS =
        listOf(
            "" to "Everything",
            "L" to "Countryside and towns",
            "S" to "Sea and ships",
            "F" to "Flowers and fruit",
            "J" to "Japan",
        )

    class Picture(
        val kind: String,
        val season: String,
        val title: String,
        val by: String,
        val year: String,
        private val museum: String,
        val id: String,
        private val file: String,
        /** Its edges to leave out (left, top, right, bottom), and where to cut it, all as parts of 1. */
        val edges: List<Float>,
        val across: Float,
        val down: Float,
    ) {
        private val met = museum == "M"

        val url: String
            get() =
                if (met) "https://images.metmuseum.org/CRDImages/$file"
                else "https://openaccess-cdn.clevelandart.org/$id/${id}_print.jpg"

        /** The museum's own page about it. */
        val page: String
            get() =
                if (met) "https://www.metmuseum.org/art/collection/search/$id" else "https://clevelandart.org/art/$id"

        /** "The Great Wave, by Katsushika Hokusai, about 1830–32. The Metropolitan Museum of Art, New York." */
        val line: String
            get() =
                listOfNotNull(
                        title,
                        by.takeIf { it.isNotEmpty() }?.let { "by " + it.replaceFirst("A British", "a British") },
                        year.takeIf { it.isNotEmpty() },
                    )
                    .joinToString(", ") +
                    ". " +
                    (if (met) "The Metropolitan Museum of Art, New York." else "The Cleveland Museum of Art.")
    }

    internal fun read(text: String): List<Picture> =
        text.lines().mapNotNull { l ->
            val p = l.split('\t')
            if (l.startsWith("#") || p.size != 9) return@mapNotNull null
            val n = p[8].split(',').map { it.toInt() }
            Picture(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], n.take(4).map { it / 1000f }, n[4] / 100f, n[5] / 100f)
        }

    private var kept: List<Picture>? = null

    fun all(context: Context): List<Picture> =
        kept
            ?: runCatching { read(context.assets.open("pictures.txt").bufferedReader().use { it.readText() }) }
                .getOrDefault(emptyList())
                .also { if (it.isNotEmpty()) kept = it }

    /** The one on the phone now, when a daily picture is; null when there is none, or none known. */
    fun shown(context: Context): Picture? =
        Phone.dailyPicture.takeIf { it.isNotEmpty() }?.let { id -> all(context).firstOrNull { it.id == id } }

    /** The season on [day]: w, s, u (summer) or a. South of the Equator they are the other way round. */
    internal fun season(day: LocalDate, south: Boolean): String {
        val at = (day.monthValue % 12) / 3
        return listOf("w", "s", "u", "a")[(at + if (south) 2 else 0) % 4]
    }

    private val southern =
        listOf(
            "Australia/", "Pacific/Auckland", "Pacific/Fiji", "America/Argentina", "America/Buenos_Aires", "America/Santiago",
            "America/Sao_Paulo", "America/Montevideo", "America/Asuncion", "America/La_Paz", "America/Lima",
            "Africa/Johannesburg", "Africa/Harare", "Africa/Maputo", "Africa/Windhoek", "Africa/Gaborone", "Indian/Mauritius",
            "Indian/Antananarivo",
        )

    internal fun isSouth(zone: String): Boolean = southern.any { zone.startsWith(it) }

    /**
     * The picture for [day], of the kind with the letter [kind] (any for none), moved on by [step] for each "another"
     * asked for. A different one each day until every one that suits the season has been shown.
     */
    internal fun choose(list: List<Picture>, day: LocalDate, south: Boolean, kind: String, step: Int): Picture? {
        val now = season(day, south)
        val some = list.filter { (kind.isEmpty() || it.kind == kind) && (it.season == "-" || it.season == now) }
        return if (some.isEmpty()) null else some[Math.floorMod(day.toEpochDay() + step, some.size.toLong()).toInt()]
    }

    /**
     * The part of a picture [w] by [h] to show on a screen [sw] by [sh]: the screen's shape, as large as fits inside
     * the picture's edges, at the place it was chosen for.
     */
    internal fun part(p: Picture, w: Int, h: Int, sw: Int, sh: Int): Rect {
        val left = p.edges[0] * w
        val top = p.edges[1] * h
        val wide = p.edges[2] * w - left
        val tall = p.edges[3] * h - top
        val shape = sw.toFloat() / sh
        val cw = minOf(wide, tall * shape)
        val ch = minOf(tall, wide / shape)
        val x = left + (wide - cw) * p.across
        val y = top + (tall - ch) * p.down
        return Rect(x.toInt(), y.toInt(), (x + cw).toInt().coerceAtMost(w), (y + ch).toInt().coerceAtMost(h))
    }

    /** That part of the picture in [file], made exactly the screen's size. */
    internal fun cut(file: File, p: Picture, sw: Int, sh: Int): Bitmap {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        if (size.outWidth <= 0) throw IOException("not a picture")
        val r = part(p, size.outWidth, size.outHeight, sw, sh)
        var less = 1
        while (r.height() / (less * 2) >= sh) less *= 2
        val how = BitmapFactory.Options().apply { inSampleSize = less }
        @Suppress("DEPRECATION")
        val from = BitmapRegionDecoder.newInstance(file.path, false) ?: throw IOException("not a picture")
        val whole =
            try {
                from.decodeRegion(r, how) ?: throw IOException("not a picture")
            } finally {
                from.recycle()
            }
        return Bitmap.createScaledBitmap(whole, sw, sh, true)
    }

    /**
     * Sets today's picture if it hasn't been set today, once the phone is on Wi-Fi (they are a few megabytes each); or
     * straight away with [now], and a different one with [another]. Off the main thread.
     */
    fun run(context: Context, now: Boolean = false, another: Boolean = false): Boolean {
        val day = LocalDate.now()
        if (!now && (!Phone.dailyWallpaper || Phone.wallpaperDay() == day.toString() || costs(context))) return false
        val south = isSouth(TimeZone.getDefault().id)
        if (another) Phone.movePictures()
        // One the museum has moved or taken down is passed over; no internet at all is not tried again.
        repeat(3) {
            val p = choose(all(context), day, south, KINDS[Phone.dailyKind].first, Phone.pictureStep()) ?: return false
            val file = File(context.cacheDir, "daily.jpg")
            try {
                val gone =
                    Net.http.newCall(Request.Builder().url(p.url).build()).execute().use { r ->
                        if (r.isSuccessful) r.body.byteStream().use { i -> file.outputStream().use { i.copyTo(it) } }
                        else Report.note("daily wallpaper: " + p.id + " answered " + r.code)
                        !r.isSuccessful
                    }
                if (!gone) {
                    val m = context.resources.displayMetrics
                    val (sw, sh) = listOf(m.widthPixels, m.heightPixels).sorted()
                    WallpaperManager.getInstance(context).setBitmap(cut(file, p, sw, sh))
                    Phone.markWallpaperDay(day.toString(), p.id)
                    Report.note("daily wallpaper set: " + p.title + " (" + p.id + ")")
                    return true
                }
                Phone.movePictures()
            } catch (e: Exception) {
                Report.note("daily wallpaper: " + e.message)
                return false
            } finally {
                file.delete()
            }
        }
        return false
    }

    private fun costs(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false

    /** Opens the museum's page about the picture. */
    fun about(context: Context, p: Picture) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(p.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(i) }.isFailure) Ui.say("No browser on this phone to open it.")
    }
}
