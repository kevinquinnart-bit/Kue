// v2026.12.31
package art.kquinn.kuephotos

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** What is in a photo: things ("dog beach sky"), any words in it, and where it was taken. */
data class Sight(val things: String, val words: String, val lat: Double?, val lon: Double?, val place: String)

/**
 * Looking inside the photos, on this phone: what is in each, any words, and where it was, so that "dog", "receipt" or
 * "York" finds them. Done a few at a time while KuePhotos is open, and the rest while the phone is charging and idle.
 */
object Seen {
    var all by mutableStateOf<Map<Long, Sight>>(emptyMap())
        private set

    /** How many are still to be looked at. */
    var left by mutableIntStateOf(0)
        private set

    /** Whole-app switch, on to start. */
    var on by mutableStateOf(true)
        private set

    private lateinit var app: Context
    private var db: SQLiteDatabase? = null
    private val one = Mutex()
    private var job: Job? = null

    private class Book(c: Context) : SQLiteOpenHelper(c, "seen.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE seen (id INTEGER PRIMARY KEY, things TEXT, words TEXT, lat REAL, lon REAL, place TEXT)")
            d.execSQL("CREATE TABLE places (cell TEXT PRIMARY KEY, name TEXT)")
        }

        override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}
    }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        on = app.getSharedPreferences("photos", Context.MODE_PRIVATE).getBoolean("seen", true)
        if (on) atNight()
    }

    fun choose(to: Boolean) {
        on = to
        app.getSharedPreferences("photos", Context.MODE_PRIVATE).edit().putBoolean("seen", to).apply()
        if (to) {
            atNight()
            begin()
        } else {
            job?.cancel()
            app.getSystemService(JobScheduler::class.java)?.cancel(71)
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { book().execSQL("DELETE FROM seen") }
                all = emptyMap()
            }
        }
    }

    @Synchronized private fun book(): SQLiteDatabase = db ?: Book(app).writableDatabase.also { db = it }

    /** The square of about three miles a place is in, so that near ones share one name. */
    fun cell(lat: Double, lon: Double): String = (lat * 20).roundToInt().toString() + "," + (lon * 12).roundToInt()

    /** Whether everything typed is in what is known of a photo; the end of a word may still be being typed. */
    fun holds(s: Sight?, word: String): Boolean {
        if (s == null || word.length < 2) return false
        val w = word.lowercase(Locale.UK)
        val also = alike[w]
        fun has(t: String) = Regex("(^|[^a-z0-9])" + Regex.escape(t)).containsMatchIn((s.things + " " + s.place + " " + s.words).lowercase(Locale.UK))
        return has(w) || (w.length > 3 && w.endsWith("s") && has(w.dropLast(1))) || also?.any { has(it) } == true
    }

    /** What people type, and what the phone calls it. */
    private val alike =
        mapOf(
            "sea" to listOf("beach", "ocean", "coast"),
            "seaside" to listOf("beach", "coast"),
            "puppy" to listOf("dog"),
            "kitten" to listOf("cat"),
            "dinner" to listOf("food", "meal", "cuisine"),
            "meal" to listOf("food", "cuisine"),
            "baby" to listOf("baby", "toddler"),
            "receipt" to listOf("total", "vat", "receipt"),
            "bill" to listOf("invoice", "amount due"),
            "wedding" to listOf("bride", "wedding", "veil"),
            "flowers" to listOf("flower", "petal", "bouquet"),
            "countryside" to listOf("field", "farm", "meadow"),
            "plane" to listOf("aircraft", "airplane"),
            "football" to listOf("soccer", "stadium"),
            "snow" to listOf("snow", "ice", "ski"),
            "party" to listOf("event", "party", "balloon", "cake"),
        )

    /** Reads what is kept, then looks at what hasn't been, newest first, a few a second. */
    fun begin() {
        if (!::app.isInitialized || !on || job?.isActive == true) return
        job = CoroutineScope(Dispatchers.IO).launch { runCatching { work(80) }.onFailure { Report.note("looking inside: " + it.message) } }
    }

    fun stop() = job?.cancel()

    /** One pass; [rest] is how long to leave the phone be between photos. */
    suspend fun work(rest: Long) {
        if (!one.tryLock()) return
        try {
            if (all.isEmpty()) read()
            val todo = Media.all.filter { !it.video && it.id !in all }
            left = todo.size
            var bad = 0
            for ((i, s) in todo.withIndex()) {
                if (!kotlinx.coroutines.currentCoroutineContext().isActive || !on) return
                val got = runCatching { look(s) }.onFailure { Report.note("couldn't look at " + s.name + ": " + it.message) }.getOrNull()
                if (got == null) {
                    // The phone's own finder isn't there, or is still coming down: another day.
                    if (++bad >= 4) return
                    continue
                }
                bad = 0
                put(s.id, got)
                all = all + (s.id to got)
                left = todo.size - i - 1
                delay(rest)
            }
            // Photos no longer on the phone.
            if (Media.loaded) {
                val here = Media.all.mapTo(HashSet()) { it.id }
                for (id in all.keys.filter { it !in here }) book().delete("seen", "id=?", arrayOf(id.toString()))
                all = all.filterKeys { it in here }
            }
            left = 0
        } finally {
            one.unlock()
        }
    }

    private fun read() {
        val out = HashMap<Long, Sight>()
        book().rawQuery("SELECT id,things,words,lat,lon,place FROM seen", null).use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = Sight(c.getString(1).orEmpty(), c.getString(2).orEmpty(), if (c.isNull(3)) null else c.getDouble(3), if (c.isNull(4)) null else c.getDouble(4), c.getString(5).orEmpty())
        }
        all = out
    }

    private fun put(id: Long, s: Sight) {
        book().insertWithOnConflict("seen", null, ContentValues().apply {
            put("id", id)
            put("things", s.things)
            put("words", s.words)
            put("lat", s.lat)
            put("lon", s.lon)
            put("place", s.place)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private suspend fun look(s: Shot): Sight {
        val b = small(app, s.uri, 720) ?: return Sight("", "", null, null, "")
        val image = InputImage.fromBitmap(b, 0)
        val things = labeler.process(image).await().filter { it.confidence > 0.6f }.sortedByDescending { it.confidence }.take(8).joinToString(" ") { it.text.lowercase() }
        val words = runCatching { reader.process(image).await().text.replace(Regex("\\s+"), " ").take(700) }.getOrDefault("")
        val at = Media.inside(app, s)
        val place = if (at.lat != null && at.lon != null && !(at.lat == 0.0 && at.lon == 0.0)) named(at.lat, at.lon) else ""
        b.recycle()
        return Sight(things, words, at.lat, at.lon, place)
    }

    private fun named(lat: Double, lon: Double): String {
        val c = cell(lat, lon)
        book().rawQuery("SELECT name FROM places WHERE cell=?", arrayOf(c)).use { if (it.moveToFirst()) return it.getString(0).orEmpty() }
        val name = Media.placeName(app, lat, lon) ?: return ""
        book().insertWithOnConflict("places", null, ContentValues().apply { put("cell", c); put("name", name) }, SQLiteDatabase.CONFLICT_REPLACE)
        return name
    }

    private val labeler by lazy { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }
    private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val faces by lazy { FaceDetection.getClient(FaceDetectorOptions.Builder().setMinFaceSize(0.04f).build()) }

    /** The words in a picture, line by line. */
    suspend fun wordsIn(b: Bitmap): String = reader.process(InputImage.fromBitmap(b, 0)).await().text

    /** Each face in a picture, with a little room round it. */
    suspend fun facesIn(b: Bitmap): List<Part> =
        faces.process(InputImage.fromBitmap(b, 0)).await().map { f ->
            val r = f.boundingBox
            val x = r.width() * 0.12f
            val y = r.height() * 0.15f
            Part(((r.left - x) / b.width).coerceIn(0f, 1f), ((r.top - y) / b.height).coerceIn(0f, 1f), ((r.right + x) / b.width).coerceIn(0f, 1f), ((r.bottom + y) / b.height).coerceIn(0f, 1f))
        }

    /** A photo read no larger than [most] on its longer side, the right way up. */
    fun small(context: Context, uri: Uri, most: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= 28)
            runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                        val long = maxOf(info.size.width, info.size.height)
                        if (long > most) d.setTargetSize((info.size.width.toLong() * most / long).toInt().coerceAtLeast(1), (info.size.height.toLong() * most / long).toInt().coerceAtLeast(1))
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }
                .getOrNull()
        else
            runCatching {
                    @Suppress("DEPRECATION") val b = MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                    val long = maxOf(b.width, b.height)
                    if (long <= most) b else Bitmap.createScaledBitmap(b, b.width * most / long, b.height * most / long, true)
                }
                .getOrNull()

    /** The places there are photos from, the most first. */
    fun places(): List<Pair<String, List<Shot>>> {
        val seen = all
        return Media.all.mapNotNull { s -> seen[s.id]?.place?.takeIf { it.isNotEmpty() }?.let { it to s } }.groupBy({ it.first }, { it.second }).toList().sortedByDescending { it.second.size }
    }

    /** What there is most of, for the search page to offer. */
    fun common(): List<String> = all.values.flatMap { it.things.split(' ') }.filter { it.length > 2 && it !in dull }.groupingBy { it }.eachCount().filter { it.value >= 3 }.toList().sortedByDescending { it.second }.take(8).map { it.first.replaceFirstChar(Char::uppercase) }

    private val dull = setOf("room", "fun", "event", "cool", "font", "paper", "metal", "wood", "pattern", "product", "leisure", "selfie", "hand", "skin", "hair", "eyelash", "jacket", "jeans")

    private fun atNight() {
        val js = app.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(71) != null) return
        js.schedule(JobInfo.Builder(71, ComponentName(app, SeenJob::class.java)).setRequiresCharging(true).setRequiresDeviceIdle(true).setPeriodic(12 * 3_600_000L).setPersisted(false).build())
    }
}

/** The rest of the looking, while the phone is charging and nobody is using it. */
class SeenJob : JobService() {
    private var job: Job? = null

    override fun onStartJob(p: JobParameters): Boolean {
        Report.init(this)
        Seen.init(this)
        job =
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    if (!Media.loaded) Media.load(applicationContext)
                    Seen.work(0)
                }
                withContext(Dispatchers.Main) { jobFinished(p, false) }
            }
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}
