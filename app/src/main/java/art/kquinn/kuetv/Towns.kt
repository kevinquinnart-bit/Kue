// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.net.Inet4Address
import java.net.Inet6Address
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Where the TV is, as told by whoever uses it: for the weather, the aerial's channel numbers and which country's films
 * and players come first. The towns are in KueTV itself (assets/towns.txt, from GeoNames, CC BY 4.0), so nothing is
 * looked up and no service is asked where the TV is. Each town is kept with the home it was given in, known by its
 * router, so a TV taken to another home asks once there and knows both from then on.
 */
object Towns {
    data class Town(val name: String, val area: String, val country: String, val lat: Double, val lon: Double) {
        /** Its name as it is looked for: small letters, no accents. */
        val plain = plain(name)

        /** As a line of the file, which is also how it is kept. */
        val line: String
            get() = "$name|$area|$country|%.2f|%.2f".format(Locale.UK, lat, lon)

        /** "Newport, Isle of Wight", with the country after it for one that isn't in [here]. */
        fun words(here: String): String {
            val away = if (country == here) "" else Locale.Builder().setRegion(country).build().getDisplayCountry(Locale.UK)
            return listOf(name, area, away).filter { it.isNotEmpty() }.distinct().joinToString(", ")
        }
    }

    /** What tells one home's router from another's: its addresses, and the name it gives the network. */
    data class Marks(val four: String = "", val six: String = "", val name: String = "") {
        val none: Boolean
            get() = four.isEmpty() && six.isEmpty()

        /**
         * The second kind of address is made from the router itself, so where both have one it settles it. Many routers
         * share the first kind, and either of the others can be missing for a while after the TV comes on.
         */
        fun same(o: Marks): Boolean =
            if (six.isNotEmpty() && o.six.isNotEmpty()) six == o.six
            else four == o.four && (name.isEmpty() || o.name.isEmpty() || name == o.name)
    }

    /** A home and what was answered in it: a town's line, [LATER] or [NONE]. */
    data class Home(val marks: Marks, val said: String)

    /** "Not now": the last town still stands. */
    const val LATER = ""
    /** No town wanted: no weather. */
    const val NONE = "-"

    /** Goes up when a town is chosen. */
    var changes by mutableIntStateOf(0)
        private set

    /** The question is on the screen. */
    var open by mutableStateOf(false)

    private const val MOST = 8

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("towns", Context.MODE_PRIVATE)

    // The list

    fun read(line: String): Town? {
        val p = line.split('|')
        return if (p.size != 5) null
        else Town(p[0], p[1], p[2], p[3].toDoubleOrNull() ?: return null, p[4].toDoubleOrNull() ?: return null)
    }

    /** Every town, the biggest first. Off the screen's thread. */
    fun all(c: Context): List<Town> =
        c.assets.open("towns.txt").bufferedReader().useLines { l -> l.mapNotNull { read(it) }.toList() }

    private val marksOff = Regex("\\p{Mn}+")

    private fun plain(s: String) =
        marksOff.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /**
     * The towns of [all] that [typed] could be: those called just that before those beginning with it, the country the
     * TV is in ([here]) before the rest, the UK and Ireland counting as one, and the biggest first. "Bangor, Gwynedd"
     * picks one of several.
     */
    fun find(all: List<Town>, typed: String, here: String, most: Int = 6): List<Town> {
        val name = plain(typed.substringBefore(','))
        val area = plain(typed.substringAfter(',', ""))
        if (name.length < 2) return emptyList()
        val near = if (here in ISLES) ISLES else setOf(here)
        return all.mapNotNull { t ->
                val n = t.plain
                val fits = if (n == name) 0 else if (n.startsWith(name)) 1 else if (" $name" in " $n") 2 else return@mapNotNull null
                if (area.isNotEmpty() && !plain(t.words("")).substringAfter(n).contains(" $area")) return@mapNotNull null
                t to fits + if (t.country in near) 0 else 3
            }
            .sortedBy { it.second }
            .take(most)
            .map { it.first }
    }

    private val ISLES = setOf("GB", "IE", "IM", "JE", "GG")

    // The homes

    internal fun homes(text: String): List<Home> = runCatching {
        val a = JSONArray(text)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Home(Marks(o.optString("four"), o.optString("six"), o.optString("name")), o.optString("said"))
        }
    }
        .getOrDefault(emptyList())

    internal fun text(homes: List<Home>): String =
        JSONArray(
                homes.map {
                    JSONObject()
                        .put("four", it.marks.four)
                        .put("six", it.marks.six)
                        .put("name", it.marks.name)
                        .put("said", it.said)
                }
            )
            .toString()

    private fun homes(c: Context) = homes(prefs(c).getString("homes", "[]").orEmpty())

    /** The home the TV is in now, by its router. Empty with no network, on a phone's own connection or in checks. */
    private fun marks(c: Context): Marks = runCatching {
        val m = c.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return Marks()
        // With a VPN on, the home network is beside it.
        val networks = (listOfNotNull(m.activeNetwork) + @Suppress("DEPRECATION") m.allNetworks).distinct()
        val home =
            networks.firstOrNull { n ->
                val can = m.getNetworkCapabilities(n) ?: return@firstOrNull false
                !can.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        can.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            } ?: return Marks()
        val links = m.getLinkProperties(home) ?: return Marks()
        val ways = links.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway }
        Marks(
            ways.firstOrNull { it is Inet4Address }?.hostAddress.orEmpty(),
            ways.firstOrNull { it is Inet6Address && it.isLinkLocalAddress }?.hostAddress.orEmpty().substringBefore('%'),
            links.domains.orEmpty(),
        )
    }
        .getOrDefault(Marks())

    /** The town for a home: what was said there, else the last one said anywhere ([last]). */
    internal fun town(homes: List<Home>, now: Marks, last: String): Town? {
        val said = if (now.none) LATER else homes.firstOrNull { it.marks.same(now) }?.said ?: LATER
        return if (said == NONE) null else read(said) ?: read(last)
    }

    /** Where the TV is, or null when nobody has said. */
    fun now(c: Context): Town? = town(homes(c), marks(c), prefs(c).getString("last", "").orEmpty())

    /** Whether to ask: on a TV, in a home it hasn't been asked in. */
    fun asking(c: Context): Boolean {
        if (!isTv(c)) return false
        val now = marks(c)
        return !now.none && homes(c).none { it.marks.same(now) }
    }

    /** The answer for the home the TV is in: a town, [LATER] or [NONE]. */
    fun say(c: Context, town: Town?, otherwise: String = LATER) {
        val now = marks(c)
        val said = town?.line ?: otherwise
        val kept = homes(c)
        val edit = prefs(c).edit()
        if (!now.none) edit.putString("homes", text((listOf(Home(now, said)) + kept.filter { !it.marks.same(now) }).take(MOST)))
        // With no home to keep it by, the last one said is all there is.
        if (town != null || (now.none && otherwise == NONE)) edit.putString("last", town?.line.orEmpty())
        edit.apply()
        changes++
        Report.note("Weather", "town " + (if (town != null) "chosen" else if (said == NONE) "not wanted" else "left for later"))
    }

    /** The towns said before, the latest first. */
    fun used(c: Context): List<Town> =
        (homes(c).map { it.said } + prefs(c).getString("last", "").orEmpty()).distinct().mapNotNull { read(it) }

    /**
     * The country the TV is in ("GB", "IE"): its town's; else where KueTV last found it to be, when it still looked;
     * else its clock's, as a TV set to London time is in the UK. Empty when none says.
     */
    fun country(c: Context): String =
        now(c)?.country
            ?: c.applicationContext
                .getSharedPreferences("aerial", Context.MODE_PRIVATE)
                .getString("where", "")
                ?.ifBlank { null }
            ?: runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }
                .getOrDefault("")
                .takeIf { it.length == 2 }
                .orEmpty()

    /** "Where is this TV?": the towns said before, one to type, or not now. Also opened from Settings. */
    @Composable
    internal fun Box(
        /** For the automatic checks only: typed already. */
        start: String = "",
        onClose: () -> Unit,
    ) {
        val context = LocalContext.current
        val used = remember { used(context) }
        val set = remember { now(context) != null }
        val new = remember { asking(context) }
        val here = remember { AerialLists.country(context).ifBlank { "GB" } }
        var typed by remember { mutableStateOf(start) }
        val all by produceState<List<Town>?>(null) { value = withContext(Dispatchers.IO) { runCatching { all(context) }.getOrDefault(emptyList()) } }
        val found by produceState(emptyList<Town>(), typed, all) { value = withContext(Dispatchers.Default) { find(all.orEmpty(), typed, here) } }
        val first = remember { FocusRequester() }
        fun pick(t: Town) {
            say(context, t)
            kueToast(context, t.name + " it is. Its weather comes up at the top.")
            onClose()
        }
        val later = {
            if (new) say(context, null)
            onClose()
        }
        Dialog(onDismissRequest = later) {
            Grab {
                LaunchedEffect(Unit) {
                    withFrameNanos {}
                    runCatching { first.requestFocus() }
                }
                // Not answered by a press that was meant for what was on the screen before it.
                val armed = remember { booleanArrayOf(false) }
                Column(
                    Modifier.width(480.dp)
                        .background(Page, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState())
                        .onPreviewKeyEvent { e ->
                            if (armed[0]) return@onPreviewKeyEvent false
                            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                                armed[0] = true
                                false
                            } else true
                        },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (new && used.isNotEmpty()) "A different home? Where is this TV now?" else "Where is this TV?",
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                    Text(
                        "For the weather at the top and your aerial's channel numbers. It is kept on this TV for this home.",
                        color = Soft,
                        fontSize = Sizes.SUB,
                        modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                    )
                    if (typed.isBlank())
                        used.take(3).forEachIndexed { i, t ->
                            FocusRow(t.words(here), { pick(t) }, if (i == 0) Modifier.focusRequester(first) else Modifier, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                        }
                    Field("Type your town", typed, modifier = if (used.isEmpty()) Modifier.focusRequester(first) else Modifier) { typed = it.take(40) }
                    for (t in found) FocusRow(t.words(here), { pick(t) }, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                    if (typed.trim().length >= 2 && all != null && found.isEmpty())
                        Text(
                            if (typed.any { it.isDigit() }) "Type the town's name, not a postcode." else "No town called that is listed. Try the nearest bigger one.",
                            color = Soft,
                            fontSize = Sizes.SUB,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    if (set && !new)
                        FocusRow("No town, and no weather", { say(context, null, NONE); onClose() }, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                    FocusRow(if (new) "Not now" else "Close", later, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                }
            }
        }
    }
}
