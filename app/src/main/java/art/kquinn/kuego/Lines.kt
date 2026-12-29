// v2026.12.29
package art.kquinn.kuego

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

/** A stop on a line, in order along it. */
data class LineStop(val id: String, val name: String, val letter: String, val pt: Pt)

/** A line drawn on the map: its route (one or more branches) and its stops in order. [towards] where it ends. */
data class LineMap(
    val id: String,
    val name: String,
    val mode: String,
    val direction: String,
    val towards: String,
    val paths: List<List<Pt>>,
    val stops: List<LineStop>,
)

/** A line's name and kind, for the lists. */
data class LineName(val id: String, val name: String, val mode: String)

object Lines {
    /** The rail lines a London line map shows: Tube, Overground, Elizabeth line, DLR and tram. */
    const val RAIL_MODES = "tube,overground,dlr,elizabeth-line,tram"

    private fun folder(context: Context) = File(context.filesDir, "lines").apply { mkdirs() }

    private fun fetch(path: String): String {
        val url =
            ("https://api.tfl.gov.uk$path")
                .toHttpUrl()
                .newBuilder()
                .apply { if (Go.tflKey.isNotBlank()) addQueryParameter("app_key", Go.tflKey) }
                .build()
        Net.http
            .newCall(Request.Builder().url(url).header("User-Agent", "KueGo/" + BuildConfig.VERSION_NAME).build())
            .execute()
            .use { r ->
                if (!r.isSuccessful) throw Tfl.Problem("TfL answered " + r.code + ".")
                return r.body.string()
            }
    }

    /**
     * Something from TfL kept on the phone: fresh when it can be fetched (and older than [maxAgeHours]), the kept copy
     * when there is no signal. Null when neither. The second value says it came from the kept copy.
     */
    private fun kept(context: Context, name: String, path: String, maxAgeHours: Int): Pair<String, Boolean>? {
        val file = File(folder(context), name)
        val age = System.currentTimeMillis() - file.lastModified()
        if (file.exists() && age < maxAgeHours * 3_600_000L) return file.readText() to false
        return runCatching { fetch(path).also { file.writeText(it) } to false }
            .getOrElse { e ->
                if (file.exists()) file.readText() to true
                else {
                    Report.note("line " + name + ": " + e.message)
                    null
                }
            }
    }

    /** One line's route one way ("outbound" or "inbound"). */
    fun line(context: Context, id: String, direction: String = "outbound"): Pair<LineMap, Boolean>? {
        val got = kept(context, "$id-$direction.json", "/Line/$id/Route/Sequence/$direction", 24 * 7) ?: return null
        return runCatching { parseSequence(got.first) to got.second }.getOrNull()
    }

    /** Every rail line's name. */
    fun railLines(context: Context): List<LineName> =
        kept(context, "rail-lines.json", "/Line/Mode/$RAIL_MODES", 24 * 7)?.let { parseNames(it.first) }.orEmpty()

    /** Every bus route's number, for the search. */
    fun busLines(context: Context): List<LineName> =
        kept(context, "bus-lines.json", "/Line/Mode/bus", 24 * 7)?.let { parseNames(it.first) }.orEmpty()

    fun parseNames(text: String): List<LineName> =
        JsonParser.parseString(text).asJsonArray.map {
            val o = it.asJsonObject
            LineName(o.get("id").asString, o.get("name").asString, o.get("modeName")?.asString.orEmpty())
        }

    /** TfL's route sequence: the line's branches as lines on the map, and its stops in order. */
    fun parseSequence(text: String): LineMap {
        val root = JsonParser.parseString(text).asJsonObject
        val paths =
            root
                .getAsJsonArray("lineStrings")
                ?.flatMap { s ->
                    JsonParser.parseString(s.asString).asJsonArray.map { branch ->
                        branch.asJsonArray.map { p ->
                            val a = p.asJsonArray
                            Pt(a[1].asDouble, a[0].asDouble)
                        }
                    }
                }
                .orEmpty()
        val stops =
            root
                .getAsJsonArray("stopPointSequences")
                ?.flatMap { seq ->
                    seq.asJsonObject.getAsJsonArray("stopPoint").map { sp ->
                        val o = sp.asJsonObject
                        LineStop(
                            o.get("stationId")?.asString ?: o.get("id").asString,
                            Tfl.tidy(o.get("name").asString),
                            o.get("stopLetter")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                            Pt(o.get("lat").asDouble, o.get("lon").asDouble),
                        )
                    }
                }
                .orEmpty()
                .distinctBy { it.id }
        val route =
            root.getAsJsonArray("orderedLineRoutes")?.firstOrNull()?.asJsonObject?.get("name")?.asString.orEmpty()
        val towards =
            route.replace("&harr;", "|").substringAfter("|", "").substringBefore(" via ").trim().let { Tfl.tidy(it) }
        return LineMap(
            root.get("lineId").asString,
            root.get("lineName").asString,
            root.get("mode")?.asString.orEmpty(),
            root.get("direction")?.asString.orEmpty(),
            towards,
            paths,
            stops,
        )
    }

    /** Every rail line's route kept on the phone, so the line maps open with no signal. Call off the main thread. */
    fun keepRail(context: Context) {
        for (l in railLines(context)) line(context, l.id)
    }
}

/**
 * London's map kept on the phone, for use with no signal: the dark map from zoomed-out down to street level (the map
 * draws closer in from the same pieces). Downloads only on Wi-Fi; one whole-app switch, on to start.
 */
object Offline {
    /** How far the download has got, 0 to 1; below 0 before anything is known. */
    var progress by mutableFloatStateOf(-1f)
        private set

    var bytes by mutableLongStateOf(0L)
        private set

    /** What is happening, in a few words. */
    var state by mutableStateOf("")
        private set

    var done by mutableStateOf(false)
        private set

    private const val NAME = "london"
    /**
     * Kept once the whole map is on the phone, so that KueGo needn't start its map engine to learn it. In a file of its
     * own, out of Android's backup: a new phone has the settings but not the map.
     */
    private const val WHOLE = "londonWhole"
    /** The kept map is being looked for: one answer is waited for at a time, or two maps could be begun. */
    private var looking = false

    private fun notes(context: Context) = context.getSharedPreferences("go-map", Context.MODE_PRIVATE)

    /** Greater London and a little round it. */
    private val bounds = LatLngBounds.Builder().include(LatLng(51.26, -0.56)).include(LatLng(51.72, 0.36)).build()
    private var region: OfflineRegion? = null

    private fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** As KueGo opens: only a map that is not all here yet is worth starting the map engine for. */
    fun opened(context: Context) {
        if (!notes(context).getBoolean(WHOLE, false)) keepUp(context)
    }

    /** Starts or carries on the download when the switch is on and the phone is on Wi-Fi. Call on the main thread. */
    fun keepUp(context: Context) {
        if (Build.FINGERPRINT == "robolectric") return
        val app = context.applicationContext
        MapLibre.getInstance(app)
        if (!Go.offline) {
            region?.setDownloadState(OfflineRegion.STATE_INACTIVE)
            state = "Off"
            return
        }
        val wifi = onWifi(app)
        region?.let {
            follow(app, it, wifi)
            return
        }
        if (looking) return
        looking = true
        OfflineManager.getInstance(app)
            .listOfflineRegions(
                object : OfflineManager.ListOfflineRegionsCallback {
                    override fun onList(offlineRegions: Array<OfflineRegion>?) {
                        looking = false
                        val found = offlineRegions?.firstOrNull { String(it.metadata) == NAME }
                        if (found != null) {
                            region = found
                            follow(app, found, wifi)
                            return
                        }
                        if (!wifi) {
                            state = "Waits for Wi-Fi"
                            return
                        }
                        val def =
                            OfflineTilePyramidRegionDefinition(
                                MapStyle.DARK_URL,
                                bounds,
                                0.0,
                                14.0,
                                app.resources.displayMetrics.density,
                            )
                        OfflineManager.getInstance(app)
                            .createOfflineRegion(
                                def,
                                NAME.toByteArray(),
                                object : OfflineManager.CreateOfflineRegionCallback {
                                    override fun onCreate(offlineRegion: OfflineRegion) {
                                        region = offlineRegion
                                        follow(app, offlineRegion, true)
                                    }

                                    override fun onError(error: String) {
                                        state = "Couldn't start"
                                        Report.note("offline map: $error")
                                    }
                                },
                            )
                    }

                    override fun onError(error: String) {
                        looking = false
                        state = "Couldn't start"
                        Report.note("offline map list: $error")
                    }
                }
            )
    }

    private fun follow(app: Context, r: OfflineRegion, wifi: Boolean) {
        r.setObserver(
            object : OfflineRegion.OfflineRegionObserver {
                override fun onStatusChanged(status: OfflineRegionStatus) {
                    bytes = status.completedResourceSize
                    if (status.requiredResourceCount > 0)
                        progress = status.completedResourceCount.toFloat() / status.requiredResourceCount
                    done = status.isComplete
                    state =
                        if (status.isComplete) "Saved"
                        else if (status.downloadState == OfflineRegion.STATE_ACTIVE) "Saving" else "Waits for Wi-Fi"
                    if (status.isComplete) {
                        r.setDownloadState(OfflineRegion.STATE_INACTIVE)
                        whole(app, true)
                    }
                }

                override fun onError(error: OfflineRegionError) {
                    Report.note("offline map: " + error.reason + " " + error.message)
                }

                override fun mapboxTileCountLimitExceeded(limit: Long) {
                    state = "Too big to save"
                    Report.note("offline map: over $limit pieces")
                }
            }
        )
        r.setDownloadState(if (wifi) OfflineRegion.STATE_ACTIVE else OfflineRegion.STATE_INACTIVE)
        if (!wifi && !done) state = "Waits for Wi-Fi"
    }

    private fun whole(app: Context, now: Boolean) {
        if (notes(app).getBoolean(WHOLE, false) != now) notes(app).edit().putBoolean(WHOLE, now).apply()
    }

    /** Takes the kept map off the phone. */
    fun remove(context: Context, after: () -> Unit) {
        val app = context.applicationContext
        whole(app, false)
        region?.let {
            delete(it, after)
            return
        }
        MapLibre.getInstance(app)
        OfflineManager.getInstance(app)
            .listOfflineRegions(
                object : OfflineManager.ListOfflineRegionsCallback {
                    override fun onList(offlineRegions: Array<OfflineRegion>?) {
                        val found = offlineRegions?.firstOrNull { String(it.metadata) == NAME }
                        if (found == null) after() else delete(found, after)
                    }

                    override fun onError(error: String) {
                        Report.note("offline map list: $error")
                        after()
                    }
                }
            )
    }

    private fun delete(r: OfflineRegion, after: () -> Unit) {
        r.setDownloadState(OfflineRegion.STATE_INACTIVE)
        r.delete(
            object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() {
                    region = null
                    progress = -1f
                    bytes = 0
                    done = false
                    state = "Off"
                    after()
                }

                override fun onError(error: String) {
                    Report.note("offline map delete: $error")
                    after()
                }
            }
        )
    }

    /** "64 MB". */
    fun size(b: Long): String = if (b < 1_000_000) (b / 1000).toString() + " KB" else (b / 1_000_000).toString() + " MB"
}
