// v2026.12.26
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.BufferedReader
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Collections
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** How the app reaches the provider: a login (server, username, password) or one playlist link. */
data class Account(val server: String, val user: String, val pass: String, val playlist: String) {
    val isLogin: Boolean
        get() = server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()

    val isSet: Boolean
        get() = isLogin || playlist.isNotBlank()
}

data class Category(val id: String, val name: String)

data class Channel(
    val id: String,
    val name: String,
    val logo: String,
    val categoryId: String,
    val url: String,
    /** Days of catch-up the provider says this channel keeps; 0 when none. */
    val catchupDays: Int,
    /** For a protected channel: its lock, as [Drm.Lock.text]; null for an ordinary one. */
    val drm: String? = null,
)

data class Film(
    val id: String,
    val name: String,
    val poster: String,
    val categoryId: String,
    val url: String,
    val added: Long = 0,
    /** The provider's rating out of 10; 0 when it gives none. For "Top rated" and the figure on the poster. */
    val rating: Float = 0f,
    /** The year it came out, from the provider or the end of its name ("Dune (2021)"); 0 when not known. */
    val year: Int = 0,
)

/** A year at the end of a film's name: "Dune (2021)", "Dune - 2021", "Dune 2021"; 0 when there is none. */
internal fun yearInName(name: String): Int =
    // Only a year that has been: "Blade Runner 2049" is a name, not a year.
    Regex("""(?:\(|\s|-)((?:19|20)\d\d)\)?\s*$""").find(name.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf {
        it <= Calendar.getInstance().get(Calendar.YEAR) + 1
    } ?: 0

/** A rating as text ("7.1", "") as a number out of 10; 0 when there is none. */
internal fun ratingOf(text: String): Float = text.trim().toFloatOrNull()?.takeIf { it > 0f && it <= 10f } ?: 0f

data class Show(
    val id: String,
    val name: String,
    val poster: String,
    val categoryId: String,
    val about: About = About(),
    val added: Long = 0,
)

/** What a film or series is about, as far as the provider says. Any part may be empty. */
data class About(
    val plot: String = "",
    val genre: String = "",
    val year: String = "",
    val rating: String = "",
    val minutes: Int = 0,
    /**
     * The trailer, as the provider gives it: a YouTube video's id or address. May be missing in lists kept from older
     * versions.
     */
    val trailer: String? = null,
    /** A wide picture of it, for the top of its page; empty when the provider gives none. */
    val backdrop: String = "",
) {
    /** "2024 · Drama · 7.1 · 1 h 52 min", leaving out whatever isn't known. */
    val line: String
        get() =
            listOf(
                    year,
                    genre,
                    rating,
                    when {
                        minutes <= 0 -> ""
                        minutes < 60 -> "$minutes min"
                        else -> (minutes / 60).toString() + " h " + (minutes % 60) + " min"
                    },
                )
                .filter { it.isNotBlank() }
                .joinToString(" · ")

    val isEmpty: Boolean
        get() = plot.isBlank() && line.isBlank()

    companion object {
        /**
         * A rating as the provider writes it ("7.123", "0", "") as one figure after the point, or nothing when there is
         * none.
         */
        fun rating(text: String): String =
            text.trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { String.format(Locale.UK, "%.1f", it) }.orEmpty()

        /** The year out of "2024-03-01", "2024" or "01/03/2024". */
        fun year(text: String): String = Regex("(19|20)\\d{2}").find(text)?.value.orEmpty()
    }
}

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val url: String,
    /** The episode's own picture, when the provider has one. */
    val image: String = "",
    /** When it first aired, as the provider writes it ("2021-03-12"); empty when not known. */
    val aired: String = "",
)

class Library(
    val liveCategories: List<Category>,
    val channels: List<Channel>,
    val filmCategories: List<Category>,
    val films: List<Film>,
    val showCategories: List<Category> = emptyList(),
    val shows: List<Show> = emptyList(),
    /** The login these came from; null for a playlist link, which has no guide or catch-up to ask for. */
    val account: Account? = null,
    /** How far the provider's own clock is ahead of world time, in seconds. Catch-up is asked for on its clock. */
    val serverAheadSec: Int = 0,
) {
    init {
        // Protected channels' keys, ready for when one is played.
        for (c in channels) Drm.Lock.of(c.drm)?.let { Drm.note(c.url, it) }
    }

    /** Live TV's lists, worked out once for these lists (see [LiveIndex]). */
    val liveIndex: LiveIndex by lazy { LiveIndex(this) }

    /** The channels with the versions of the same channel (4K, FHD, HD, SD) kept together as one. */
    val groups: List<ChannelGroup> by lazy {
        // A TV channel from an add-on is always a row of its own: it plays only through the add-ons, so it can't be
        // a backup version in another channel's row.
        val (fromAddOns, rest) = channels.partition { it.url.startsWith(AddOns.TV) }
        Irish.link(Versions.group(rest)) + fromAddOns.map { ChannelGroup(it.name, listOf(Version(it, "", 0))) }
    }

    /**
     * The same lists with the categories the user has chosen to hide taken out, and everything filed only under them.
     * Something also filed under a category that is still shown stays.
     */
    fun without(hiddenLive: Set<String>, hiddenFilms: Set<String>, hiddenShows: Set<String>): Library {
        if (hiddenLive.isEmpty() && hiddenFilms.isEmpty() && hiddenShows.isEmpty()) return this
        return Library(
            liveCategories.filter { it.id !in hiddenLive },
            channels.filter { it.categoryId !in hiddenLive },
            filmCategories.filter { it.id !in hiddenFilms },
            films.filter { it.categoryId !in hiddenFilms },
            showCategories.filter { it.id !in hiddenShows },
            shows.filter { it.categoryId !in hiddenShows },
            account,
            serverAheadSec,
        )
    }

    /** The same lists without the channels the user has hidden (by channel id). */
    fun withoutChannels(ids: Set<String>): Library {
        if (ids.isEmpty()) return this
        return Library(
            liveCategories,
            channels.filter { it.id !in ids },
            filmCategories,
            films,
            showCategories,
            shows,
            account,
            serverAheadSec,
        )
    }

    /** The same lists with channels given the names the user chose for them (by channel id). */
    fun renamed(names: Map<String, String>): Library {
        if (names.isEmpty()) return this
        return Library(
            liveCategories,
            channels.map { c -> names[c.id]?.let { c.copy(name = it) } ?: c },
            filmCategories,
            films,
            showCategories,
            shows,
            account,
            serverAheadSec,
        )
    }

    /** The same lists with each kind's categories in the user's own order (one not in it goes after, as sent). */
    fun inOrder(liveOrder: List<String>, filmOrder: List<String>, showOrder: List<String>): Library {
        if (liveOrder.isEmpty() && filmOrder.isEmpty() && showOrder.isEmpty()) return this
        return Library(
            ordered(liveCategories, liveOrder),
            channels,
            ordered(filmCategories, filmOrder),
            films,
            ordered(showCategories, showOrder),
            shows,
            account,
            serverAheadSec,
        )
    }

    /**
     * The same lists with channels from free channel lists added. A free channel with the same name as one of the
     * provider's joins that channel's row as a backup version; the rest get rows of their own. Each group in a free
     * list becomes a category called "Free: " and its name.
     */
    fun withFree(free: List<Channel>): Library {
        if (free.isEmpty()) return this
        val have = channels.mapTo(HashSet()) { it.id }
        val added = free.filter { have.add(it.id) }
        // The free ones go at the end, after the provider's: one with every free channel, then one for each
        // group in the lists and each add-on's TV list. The user can put them anywhere in Categories.
        val categories =
            listOf(Category(FREE_ALL, "Free: all free channels")) +
                added.map { it.categoryId }.distinct().map { Category(it, "Free: " + it.removePrefix(FREE)) }
        return Library(
            liveCategories + categories,
            channels + added,
            filmCategories,
            films,
            showCategories,
            shows,
            account,
            serverAheadSec,
        )
    }

    companion object {
        /** How a free channel's number and category begin, to tell them from the provider's. */
        const val FREE = "free:"

        /** [categories] in the order of [order], by id. Ones not in it come after, in the order they were in. */
        fun ordered(categories: List<Category>, order: List<String>): List<Category> {
            if (order.isEmpty()) return categories
            val at = order.withIndex().associate { it.value to it.index }
            return categories.sortedBy { at[it.id] ?: Int.MAX_VALUE }
        }

        /** The category holding every free channel. */
        const val FREE_ALL = "free:\u0000all"
    }

    /** For each channel as the provider lists it, the one row it sits behind. */
    val groupOf: Map<String, ChannelGroup> by lazy {
        groups.flatMap { g -> g.versions.map { it.channel.id to g } }.toMap()
    }
}

/** One version of a channel: the channel as the provider lists it, and its quality as read from its name. */
class Version(val channel: Channel, val label: String, val rank: Int) {
    /** From a free channel list, not from the provider: kept behind the provider's versions, as a backup. */
    val free: Boolean
        get() = channel.id.startsWith(Library.FREE)

    /** From another provider shown alongside the one in use: kept behind its versions, as a backup. */
    val other: Boolean
        get() = Combined.isOther(channel.id)
}

/**
 * One channel with every version the provider lists of it, best picture first. [start] is the one to play first: the
 * best that is not 4K, because 4K is the heaviest to carry and the likeliest to stop.
 */
class ChannelGroup(val name: String, val versions: List<Version>) {
    /** For an Irish version ("Premier Sports 1 IRE"): the channel it is the Irish version of. See [Irish]. */
    var irishOf: ChannelGroup? = null
        internal set

    val start: Int =
        when {
            // The provider's own versions come before any free one, whatever their picture.
            versions.any { !it.free } ->
                versions.indexOfFirst { !it.free && it.rank < Versions.RANK_4K }.coerceAtLeast(0)
            else -> versions.indexOfFirst { it.rank < Versions.RANK_4K }.coerceAtLeast(0)
        }
    val id: String
        get() = versions[0].channel.id

    /**
     * The lightest of the provider's own versions, for the small pictures shown while browsing; a free one only if
     * there is no other.
     */
    val lightest: Channel
        get() =
            (versions.lastOrNull { !it.free && !it.other } ?: versions.lastOrNull { !it.free } ?: versions.last())
                .channel

    val logo: String
        get() = versions.firstOrNull { it.channel.logo.isNotBlank() }?.channel?.logo.orEmpty()
}

/**
 * The Irish versions of channels: "Premier Sports 1 IRE" beside "Premier Sports 1". They show other programmes, so each
 * is a channel of its own, with its own guide, and comes just before the one it is a version of.
 */
object Irish {
    private val ending =
        Regex(
            "^(.*[\\p{L}\\p{N}+)\\]])[^\\p{L}\\p{N}]+(?:IRE|IRL|IE|ROI|IRELAND|IRISH|EIRE)[^\\p{L}\\p{N}]*$",
            RegexOption.IGNORE_CASE,
        )
    private val country = Regex("^\\s*[\\[(|]?\\s*(?:IRE|IRL|IE|ROI|UK|GB)\\s*[])|:-]+\\s*", RegexOption.IGNORE_CASE)

    /** "Premier Sports 1" for "Premier Sports 1 IRE"; null for a name without an Irish ending. */
    fun base(name: String): String? {
        // Small raised letters read as plain ones, and É as E.
        val plain = Normalizer.normalize(name, Normalizer.Form.NFKD).replace(marks, "")
        val found = ending.find(plain)?.groupValues?.get(1)?.trim() ?: return null
        // "BBC One Northern Ireland" is a region of the UK's.
        return found.takeIf { it.isNotEmpty() && !it.endsWith("northern", ignoreCase = true) }
    }

    private val marks = Regex("\\p{M}+")
    private val apart = Regex("[^\\p{L}\\p{N}+]+")

    private fun key(name: String) = name.lowercase().replace(apart, "")

    /** Notes on each Irish version which channel it is a version of, and puts it just before that one. */
    fun link(groups: List<ChannelGroup>): List<ChannelGroup> {
        val irish = groups.mapNotNull { g -> base(g.name)?.let { g to it } }
        if (irish.isEmpty()) return groups
        val byKey = HashMap<String, ChannelGroup>()
        for (g in groups) byKey.putIfAbsent(key(g.name), g)
        for ((g, base) in irish) {
            val bare = base.replace(country, "")
            g.irishOf =
                listOf(base, bare, "UK$bare").firstNotNullOfOrNull { byKey[key(it)] }?.takeIf { it !== g }
        }
        return first(groups)
    }

    /**
     * [list] with each Irish version in it just before the channel it is a version of, when that is there too. The ones
     * [placed] by hand (by their ids) stay where they were put.
     */
    fun first(list: List<ChannelGroup>, placed: Collection<String> = emptySet()): List<ChannelGroup> {
        if (list.none { it.irishOf != null }) return list
        val here = list.toHashSet()
        val moves = { g: ChannelGroup -> g.irishOf in here && g.id !in placed }
        val before = list.filter(moves).groupBy { it.irishOf }
        if (before.isEmpty()) return list
        val out = ArrayList<ChannelGroup>(list.size)
        for (g in list) {
            if (moves(g)) continue
            before[g]?.let { out += it }
            out += g
        }
        return out
    }
}

object Versions {
    const val RANK_4K = 5
    private const val RANK_FHD = 4
    private const val RANK_HD = 3
    private const val RANK_PLAIN = 2
    private const val RANK_SD = 1

    /** The words in a channel's name that say which version it is, standing on their own. Now TV counts as one. */
    private val word =
        Regex(
            "(?<![A-Za-z0-9])(4K|UHD|2160P|FHD|FULL ?HD|1080[PI]|HD|720P|SD|576[PI]|480P|HEVC|H\\.?265|[56]0 ?FPS|NOW ?TV)(?![A-Za-z0-9])",
            RegexOption.IGNORE_CASE,
        )
    private val emptyBrackets = Regex("[(\\[]\\s*[)\\]]")
    private val spaces = Regex("\\s+")
    private val notNameMarks = Regex("[^\\p{L}\\p{N}+]+")
    private val small = listOf("ᶠᴴᴰ" to " FHD ", "ᵁᴴᴰ" to " UHD ", "ᴴᴰ" to " HD ", "ˢᴰ" to " SD ", "⁴ᴷ" to " 4K ")

    /** What a name says: the name without the version words, the version's label, and how good its picture is. */
    class Reading(val name: String, val label: String, val rank: Int)

    fun read(full: String): Reading {
        var text = full
        for ((from, to) in small) text = text.replace(from, to)
        var rank = RANK_PLAIN
        var quality = "Standard"
        var extra = ""
        for (m in word.findAll(text)) {
            val w = m.value.uppercase().replace(" ", "").replace(".", "")
            val found =
                when (w) {
                    "4K",
                    "UHD",
                    "2160P" -> RANK_4K to "4K"
                    "FHD",
                    "FULLHD",
                    "1080P",
                    "1080I" -> RANK_FHD to "FHD"
                    "HD",
                    "720P" -> RANK_HD to "HD"
                    "SD",
                    "576P",
                    "576I",
                    "480P" -> RANK_SD to "SD"
                    else -> null
                }
            if (found == null) {
                // "| NowTV" is the same channel by another route, so it joins the row as one more version.
                val tag = if (w.endsWith("FPS")) w.dropLast(3) + "fps" else if (w == "NOWTV") "Now TV" else "HEVC"
                if (!extra.contains(tag)) extra += " $tag"
            } else if (quality == "Standard" || found.first > rank) {
                rank = found.first
                quality = found.second
            }
        }
        val name =
            word
                .replace(text, " ")
                .replace(emptyBrackets, " ")
                .replace(spaces, " ")
                // Whatever joined the version word to the name (a bar, a dash, a colon, odd spaces) goes with it.
                .trimStart { !it.isLetterOrDigit() && it !in "([+'\"#" }
                .trimEnd { !it.isLetterOrDigit() && it !in ")]+!?.'\"&%" }
        // A channel whose whole name is a version word keeps its name.
        return if (name.isEmpty()) Reading(full.trim(), "Standard", RANK_PLAIN)
        else Reading(name, quality + extra, rank)
    }

    /**
     * Puts channels with the same name, once the version words are taken out, together. Groups stay in the provider's
     * order, by the first version it lists. Within a group the best picture comes first.
     */
    fun group(channels: List<Channel>): List<ChannelGroup> {
        val byName = LinkedHashMap<String, ArrayList<Version>>()
        val names = HashMap<String, String>()
        for (channel in channels) {
            val r = read(channel.name)
            // Spaces don't count either: the add-ons' "4seven" is the provider's "4 Seven", "ITV1" its "ITV 1".
            val key = r.name.lowercase().replace(notNameMarks, "").ifEmpty { r.name.lowercase() }
            val free = channel.id.startsWith(Library.FREE)
            val other = Combined.isOther(channel.id)
            val label =
                when {
                    free -> "Free " + r.label
                    other -> "Backup " + r.label
                    else -> r.label
                }
            byName.getOrPut(key) {
                names[key] = r.name
                ArrayList()
            } += Version(channel, label, r.rank)
        }
        // Best picture first among the provider's own; then another provider's, then the free ones, best first, as
        // backups. A channel only the other provider has isn't a backup of anything: its versions are named as usual.
        return byName.map { (key, versions) ->
            val hasOwn = versions.any { !it.free && !it.other }
            val named =
                if (hasOwn) versions
                else
                    versions.map {
                        if (it.other) Version(it.channel, it.label.removePrefix("Backup "), it.rank) else it
                    }
            ChannelGroup(
                names.getValue(key),
                named.sortedWith(
                    compareBy<Version> { if (it.free) 2 else if (it.other) 1 else 0 }.thenByDescending { it.rank }
                ),
            )
        }
    }
}

/** One programme in a channel's guide. [startText] is the start exactly as the provider wrote it, on its own clock. */
data class Programme(
    val title: String,
    val description: String,
    val startMs: Long,
    val stopMs: Long,
    val startText: String,
)

/** What a search found, at most [Finder.LIMIT] of each kind. */
class Found(val channels: List<Channel>, val films: List<Film>, val shows: List<Show>) {
    val isEmpty: Boolean
        get() = channels.isEmpty() && films.isEmpty() && shows.isEmpty()
}

object Finder {
    const val LIMIT = 40

    /** Every word typed must be somewhere in the name, in any order, whatever the capitals. */
    fun search(library: Library, typed: String): Found {
        val words = typed.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.sumOf { it.length } < 2) return Found(emptyList(), emptyList(), emptyList())
        val hit: (String) -> Boolean = { name ->
            val n = name.lowercase()
            words.all { n.contains(it) }
        }
        return Found(
            library.channels.asSequence().filter { hit(it.name) }.take(LIMIT).toList(),
            library.films.asSequence().filter { hit(it.name) }.take(LIMIT).toList(),
            library.shows.asSequence().filter { hit(it.name) }.take(LIMIT).toList(),
        )
    }
}

/**
 * The user's favourites, kept on the TV. A channel or film from a login is known by its number there; from a playlist
 * link it is known by its address, because a playlist's numbering changes when it does.
 */
class Favourites(context: Context) {
    // Each profile has its own; Main's are kept where they always were.
    private val prefs = context.getSharedPreferences(Profiles.scoped(context, "favourites"), Context.MODE_PRIVATE)
    var keys by mutableStateOf(prefs.getStringSet("keys", emptySet()).orEmpty().toSet())
        private set

    fun toggle(key: String) {
        keys = if (key in keys) keys - key else keys + key
        prefs.edit().putStringSet("keys", keys).apply()
    }

    /** The user's own order for favourite channels, by their keys. Channels not in it come after, as listed. */
    var order by mutableStateOf(prefs.getString("order", "").orEmpty().split('\n').filter { it.isNotEmpty() })
        private set

    fun putInOrder(keys: List<String>) {
        order = keys
        prefs.edit().putString("order", keys.joinToString("\n")).apply()
    }

    /** Where a channel comes in the user's order, from any of its versions' keys; past the end when not in it. */
    fun rank(keys: List<String>): Int =
        keys.minOfOrNull { k -> order.indexOf(k).let { if (it < 0) Int.MAX_VALUE else it } } ?: Int.MAX_VALUE

    /** Takes on the favourites copied from another device, in place of the ones here. */
    fun replaceAll(all: Set<String>) {
        keys = all
        prefs.edit().putStringSet("keys", keys).apply()
    }

    /** A channel with several versions: all of them are favourites together, or none. */
    fun toggleAll(all: List<String>) {
        keys = if (all.any { it in keys }) keys - all.toSet() else keys + all
        prefs.edit().putStringSet("keys", keys).apply()
    }

    companion object {
        fun key(channel: Channel, login: Boolean) = "live:" + if (login) channel.id else channel.url

        fun key(film: Film, login: Boolean) = "film:" + if (login) film.id else film.url

        fun key(show: Show) = "show:" + show.id
    }
}

/** A problem the user can read on screen. */
class ProviderProblem(message: String) : Exception(message)

object AccountStore {
    private const val FILE = "account"

    fun load(context: Context): Account {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return Account(
            server = p.getString("server", "").orEmpty(),
            user = p.getString("user", "").orEmpty(),
            pass = p.getString("pass", "").orEmpty(),
            playlist = p.getString("playlist", "").orEmpty(),
        )
    }

    fun save(context: Context, account: Account) {
        context
            .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString("server", account.server)
            .putString("user", account.user)
            .putString("pass", account.pass)
            .putString("playlist", account.playlist)
            .apply()
    }

    /**
     * Tidies what was typed. A playlist link that carries a username and password (the usual
     * "get.php?username=…&password=…" link) becomes a login, because a login also gives films, categories and catch-up
     * details.
     */
    fun tidy(server: String, user: String, pass: String, playlist: String): Account {
        // A portal and a MAC address (in the username box, or after the address): a MAG/Stalker portal.
        if (pass.isBlank() && server.isNotBlank())
            Stalker.spec(server, user)?.let {
                return Account("", "", "", it)
            }
        if (Stalker.macIn(playlist) != null)
            Stalker.spec(playlist, playlist)?.let {
                return Account("", "", "", it)
            }
        val link = playlist.trim()
        if (link.isNotEmpty()) {
            val url = link.toHttpUrlOrNull()
            val u = url?.queryParameter("username").orEmpty()
            val p = url?.queryParameter("password").orEmpty()
            if (url != null && u.isNotEmpty() && p.isNotEmpty()) {
                val port = if (url.port != HttpUrl.defaultPort(url.scheme)) ":" + url.port else ""
                return Account(url.scheme + "://" + url.host + port, u, p, "")
            }
            return Account("", "", "", link)
        }
        var s = server.trim().trimEnd('/')
        if (s.isNotEmpty() && !s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
        val cut = s.indexOf("/player_api.php")
        if (cut > 0) s = s.substring(0, cut)
        return Account(s, user.trim(), pass.trim(), "")
    }
}

object Provider {
    const val USER_AGENT = "KueTV/1"

    val http: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            // The DNS server chosen in Settings, or the internet's own.
            .dns(KueDns)
            .build()

    // Notes in square brackets, and the circled letters some lists put after a name (Ⓖ for geo-blocked, Ⓢ, Ⓨ).
    private val freeNote = Regex("\\s*\\[[^\\]]*]|\\s*[\\u24B6-\\u24E9]")

    /** Signs in (or opens the playlist) to see that the provider answers. Throws a [ProviderProblem] saying why not. */
    fun reach(account: Account) {
        when {
            account.isLogin -> checkLogin(account)
            Stalker.isSpec(account.playlist) -> Stalker.reach(account.playlist)
            else -> open(account.playlist).close()
        }
    }

    /** The channels in a free channel list, read from its link. Call off the main thread. */
    fun loadFree(link: String): List<Channel> =
        try {
            // A link can end "#groups=UK,Ireland" to take only those groups from a long list.
            val wanted =
                link.substringAfter("#groups=", "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            open(link.substringBefore('#'))
                .use { parsePlaylist(BufferedReader(it.body.charStream())).channels }
                .filter { wanted.isEmpty() || it.categoryId in wanted }
                .map { c ->
                    // Known by its address, so a favourite survives the list being reordered. Notes in square brackets
                    // ("[Geo-blocked]") are dropped from the name so it can match the provider's channel of the same
                    // name.
                    Channel(
                        Library.FREE + Integer.toHexString(c.url.hashCode()),
                        c.name.replace(freeNote, "").trim().ifEmpty { c.name },
                        c.logo,
                        Library.FREE + c.categoryId,
                        c.url,
                        0,
                    )
                }
                .distinctBy { it.id }
        } catch (e: ProviderProblem) {
            throw ProviderProblem(
                e.message
                    .orEmpty()
                    .replace("Your provider", "The list's site")
                    .replace("your provider", "the list's site")
                    .replace("Your playlist", "The list")
                    .replace("the server address and ", "")
            )
        }

    /** Fetches everything the provider lists. Call off the main thread. */
    fun load(account: Account): Library =
        when {
            account.isLogin -> loadLogin(account)
            Stalker.isSpec(account.playlist) -> Stalker.load(account.playlist)
            else -> loadPlaylist(account.playlist)
        }

    // Login (server, username, password)

    private fun api(account: Account, action: String?): String {
        val base =
            (account.server + "/player_api.php").toHttpUrlOrNull()
                ?: throw ProviderProblem("That server address isn't a web address.")
        val b =
            base.newBuilder().addQueryParameter("username", account.user).addQueryParameter("password", account.pass)
        if (action != null) b.addQueryParameter("action", action)
        return b.build().toString()
    }

    private fun open(url: String): Response {
        val response =
            try {
                http.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute()
            } catch (e: IllegalArgumentException) {
                throw ProviderProblem("That server address isn't a web address.")
            } catch (e: IOException) {
                throw ProviderProblem(
                    "Couldn't reach your provider. Check the server address and the internet connection."
                )
            }
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw ProviderProblem(
                if (code == 401 || code == 403) "Your provider refused the username or password."
                else "Your provider answered with an error ($code)."
            )
        }
        return response
    }

    /** Reads a list of records, keeping only the [keys] asked for. */
    private fun records(url: String, keys: Set<String>, each: (Map<String, String>) -> Unit) {
        open(url).use { response ->
            val reader = JsonReader(response.body.charStream())
            @Suppress("DEPRECATION")
            reader.isLenient = true
            try {
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return
                reader.beginArray()
                while (reader.hasNext()) {
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    val row = HashMap<String, String>()
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val key = reader.nextName()
                        val kind = reader.peek()
                        if (key in keys && (kind == JsonToken.STRING || kind == JsonToken.NUMBER))
                            row[key] = reader.nextString()
                        else reader.skipValue()
                    }
                    reader.endObject()
                    each(row)
                }
            } catch (e: IOException) {
                throw ProviderProblem("Your provider's list stopped part way through. Try again.")
            } catch (e: IllegalStateException) {
                throw ProviderProblem("Your provider sent a list the app couldn't read.")
            }
        }
    }

    /** What the provider says about the subscription: when it ends, and how many screens it allows and has in use. */
    class Subscription(val endsMs: Long?, val screens: Int?, val inUse: Int?) {
        /** When it ends and its screens ("2 screens, 1 in use"), or "ends in 9 days (3 Mar)" when it is close. */
        fun words(nowMs: Long): String {
            val parts = ArrayList<String>()
            if (endsMs == null) parts += "no end date given"
            else {
                val days = ((endsMs - nowMs) / 86_400_000L).toInt()
                val date = SimpleDateFormat("d MMM yyyy", Locale.UK).format(Date(endsMs))
                parts +=
                    when {
                        endsMs < nowMs -> "ended $date"
                        days <= 14 -> "ends in " + (if (days <= 1) "a day" else "$days days") + " ($date)"
                        else -> "ends $date"
                    }
            }
            if (screens != null && screens > 0)
                parts += "$screens screen" + (if (screens == 1) "" else "s") + (inUse?.let { ", $it in use" } ?: "")
            return parts.joinToString(" · ")
        }
    }

    /** Asks the provider about the subscription. Null for a playlist link, or when it doesn't say. */
    fun subscription(account: Account): Subscription? {
        if (!account.isLogin) return null
        val text = open(api(account, null)).use { it.body.string() }
        val info =
            runCatching { JsonParser.parseString(text).asJsonObject.getAsJsonObject("user_info") }.getOrNull()
                ?: return null
        val field: (String) -> String? = { name ->
            info.get(name)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        }
        return Subscription(
            field("exp_date")?.toLongOrNull()?.takeIf { it > 0 }?.let { it * 1000 },
            field("max_connections")?.toIntOrNull(),
            field("active_cons")?.toIntOrNull(),
        )
    }

    /** Checks the login; returns how far the provider's clock is ahead of world time, in seconds. */
    private fun checkLogin(account: Account): Int {
        val text = open(api(account, null)).use { it.body.string() }
        val info =
            runCatching { JsonParser.parseString(text).asJsonObject.getAsJsonObject("user_info") }.getOrNull()
                ?: throw ProviderProblem("That server didn't answer like an IPTV provider. Check the server address.")
        val field: (String) -> String = { name ->
            info.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        }
        if (field("auth") == "0") throw ProviderProblem("Your provider refused the username or password.")
        val status = field("status")
        if (status.isNotEmpty() && !status.equals("Active", ignoreCase = true)) {
            throw ProviderProblem("Your provider says this account is \"$status\".")
        }
        return runCatching {
                val serverInfo = JsonParser.parseString(text).asJsonObject.getAsJsonObject("server_info")
                val world = serverInfo.get("timestamp_now").asString.toLong()
                val wall = parseWall(serverInfo.get("time_now").asString) ?: return@runCatching 0
                // Clocks differ by whole quarter hours; rounding removes the seconds the two readings are apart.
                (Math.round((wall / 1000 - world) / 900.0) * 900).toInt()
            }
            .getOrDefault(0)
    }

    /** "2026-11-15 20:00:00" read as if it were world time, in milliseconds. */
    private fun parseWall(text: String): Long? = runCatching {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        f.parse(text.trim())?.time
    }
        .getOrNull()

    private fun who(account: Account): String {
        val part: (String) -> String = { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return part(account.user) + "/" + part(account.pass)
    }

    private fun decode(text: String): String = runCatching {
        String(Base64.getDecoder().decode(text.trim()), Charsets.UTF_8)
    }
        .getOrDefault(text)
        .trim()

    /** What the provider says a film is about. Call off the main thread. */
    fun filmAbout(account: Account, filmId: String): About {
        Combined.which(filmId)?.let { (a, id) ->
            return filmAbout(a, id)
        }
        val url =
            (account.server + "/player_api.php")
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("username", account.user)
                ?.addQueryParameter("password", account.pass)
                ?.addQueryParameter("action", "get_vod_info")
                ?.addQueryParameter("vod_id", filmId)
                ?.build()
                ?.toString() ?: return About()
        val text = open(url).use { it.body.string() }
        val info =
            runCatching { JsonParser.parseString(text).asJsonObject.getAsJsonObject("info") }.getOrNull()
                ?: return About()
        val field: (String) -> String = { name ->
            info.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().trim()
        }
        val seconds = field("duration_secs").toIntOrNull() ?: 0
        // Some providers give only "01:52:00".
        val clock = Regex("(\\d+):(\\d{2}):(\\d{2})").find(field("duration"))
        val minutes =
            if (seconds > 0) seconds / 60
            else clock?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() } ?: 0
        return About(
            plot = field("plot").ifBlank { field("description") },
            genre = field("genre"),
            year = About.year(field("releasedate").ifBlank { field("release_date") }.ifBlank { field("year") }),
            rating = About.rating(field("rating")),
            minutes = minutes,
            trailer = field("youtube_trailer").ifBlank { null },
            // A list of pictures, or one: the first.
            backdrop = runCatching {
                    info.get("backdrop_path")?.let { b ->
                        if (b.isJsonArray) b.asJsonArray.firstOrNull()?.asString else b.asString
                    }
                }
                    .getOrNull()
                    .orEmpty()
                    .trim(),
        )
    }

    /** A series' episodes, in season then episode order. Call off the main thread. */
    fun episodes(account: Account, showId: String): List<Episode> {
        Combined.which(showId)?.let { (a, id) ->
            return episodes(a, id)
        }
        val url =
            (account.server + "/player_api.php")
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("username", account.user)
                ?.addQueryParameter("password", account.pass)
                ?.addQueryParameter("action", "get_series_info")
                ?.addQueryParameter("series_id", showId)
                ?.build()
                ?.toString() ?: throw ProviderProblem("That server address isn't a web address.")
        val text = open(url).use { it.body.string() }
        val holder =
            runCatching { JsonParser.parseString(text).asJsonObject.get("episodes") }.getOrNull() ?: return emptyList()
        // Providers send the seasons either as named lists ("1": [...], "2": [...]) or as a list of lists.
        val seasons: List<JsonElement> =
            when {
                holder.isJsonObject -> holder.asJsonObject.entrySet().map { it.value }
                holder.isJsonArray -> holder.asJsonArray.toList()
                else -> emptyList()
            }
        val base = account.server + "/series/" + who(account) + "/"
        val out = ArrayList<Episode>()
        for (season in seasons) {
            if (!season.isJsonArray) continue
            for (row in season.asJsonArray) {
                val o = runCatching { row.asJsonObject }.getOrNull() ?: continue
                val field: (String) -> String = { name ->
                    o.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                }
                val id = field("id").ifBlank { continue }
                val ext = field("container_extension").ifBlank { "mp4" }
                val info = runCatching { o.get("info")?.takeIf { it.isJsonObject }?.asJsonObject }.getOrNull()
                val infoField: (String) -> String = { name ->
                    info?.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                }
                out +=
                    Episode(
                        id,
                        field("season").toIntOrNull() ?: 0,
                        field("episode_num").toIntOrNull() ?: 0,
                        field("title").trim(),
                        "$base$id.$ext",
                        image = infoField("movie_image").ifBlank { infoField("cover_big") },
                        aired =
                            infoField("air_date")
                                .ifBlank { infoField("releasedate") }
                                .ifBlank { infoField("release_date") },
                    )
            }
        }
        return out.distinctBy { it.id }.sortedWith(compareBy({ it.season }, { it.number }))
    }

    /** A channel's guide, oldest first: what the provider holds, past and coming. Call off the main thread. */
    fun guide(account: Account, channelId: String): List<Programme> {
        Combined.which(channelId)?.let { (a, id) ->
            return guide(a, id)
        }
        val url =
            (account.server + "/player_api.php")
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("username", account.user)
                ?.addQueryParameter("password", account.pass)
                ?.addQueryParameter("action", "get_simple_data_table")
                ?.addQueryParameter("stream_id", channelId)
                ?.build()
                ?.toString() ?: throw ProviderProblem("That server address isn't a web address.")
        val text = open(url).use { it.body.string() }
        val rows =
            runCatching { JsonParser.parseString(text).asJsonObject.getAsJsonArray("epg_listings") }.getOrNull()
                ?: return emptyList()
        val out = ArrayList<Programme>()
        for (row in rows) {
            val o = runCatching { row.asJsonObject }.getOrNull() ?: continue
            val field: (String) -> String = { name -> o.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty() }
            val start = field("start_timestamp").toLongOrNull() ?: continue
            val stop = field("stop_timestamp").toLongOrNull() ?: continue
            if (stop <= start) continue
            out +=
                Programme(
                    decode(field("title")),
                    decode(field("description")),
                    start * 1000,
                    stop * 1000,
                    field("start"),
                )
        }
        return out.sortedBy { it.startMs }.distinctBy { it.startMs }
    }

    /** The address that replays [channelId] from a programme's start, for its length plus a little. */
    fun catchupUrl(account: Account, channelId: String, programme: Programme, serverAheadSec: Int): String {
        Combined.which(channelId)?.let { (a, id) ->
            return catchupUrl(a, id, programme, Combined.aheadFor(channelId, serverAheadSec))
        }
        val minutes = ((programme.stopMs - programme.startMs) / 60_000 + 5).coerceAtLeast(5)
        // The provider's own wording of the start is on its own clock already, which is what it wants back.
        val stamp = wallStamp(programme.startText) ?: stampFor(programme.startMs, serverAheadSec)
        return account.server + "/timeshift/" + who(account) + "/" + minutes + "/" + stamp + "/" + channelId + ".ts"
    }

    /** The address that replays [channelId] from a moment the user picked, for [minutes]. */
    fun catchupUrlAt(account: Account, channelId: String, startMs: Long, minutes: Int, serverAheadSec: Int): String =
        Combined.which(channelId)?.let { (a, id) ->
            catchupUrlAt(a, id, startMs, minutes, Combined.aheadFor(channelId, serverAheadSec))
        }
            ?: account.server +
                "/timeshift/" +
                who(account) +
                "/" +
                minutes +
                "/" +
                stampFor(startMs, serverAheadSec) +
                "/" +
                channelId +
                ".ts"

    /** "2026-11-15 20:00:00" as the "2026-11-15:20-00" a catch-up address uses; null when it isn't that shape. */
    private fun wallStamp(text: String): String? {
        val m = Regex("(\\d{4}-\\d{2}-\\d{2})[ T](\\d{2}):(\\d{2})").find(text) ?: return null
        return m.groupValues[1] + ":" + m.groupValues[2] + "-" + m.groupValues[3]
    }

    private fun stampFor(worldMs: Long, serverAheadSec: Int): String {
        val f = SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(worldMs + serverAheadSec * 1000L))
    }

    private fun loadLogin(account: Account): Library {
        val ahead = checkLogin(account)
        val base = account.server
        val who = who(account)

        val liveCategories = ArrayList<Category>()
        records(api(account, "get_live_categories"), setOf("category_id", "category_name")) { r ->
            liveCategories += Category(r["category_id"].orEmpty(), r["category_name"].orEmpty())
        }
        val channels = ArrayList<Channel>()
        records(
            api(account, "get_live_streams"),
            setOf("stream_id", "name", "stream_icon", "category_id", "tv_archive", "tv_archive_duration"),
        ) { r ->
            val id = r["stream_id"] ?: return@records
            val archive = (r["tv_archive"]?.toIntOrNull() ?: 0) > 0
            channels +=
                Channel(
                    id = id,
                    name = r["name"].orEmpty().trim(),
                    logo = r["stream_icon"].orEmpty(),
                    categoryId = r["category_id"].orEmpty(),
                    url = "$base/live/$who/$id.ts",
                    catchupDays = if (archive) (r["tv_archive_duration"]?.toIntOrNull() ?: 1).coerceAtLeast(1) else 0,
                )
        }

        val filmCategories = ArrayList<Category>()
        val films = ArrayList<Film>()
        // A provider with no films still gives live TV, so a failure here is not a failure of the whole load.
        runCatching {
            records(api(account, "get_vod_categories"), setOf("category_id", "category_name")) { r ->
                filmCategories += Category(r["category_id"].orEmpty(), r["category_name"].orEmpty())
            }
            records(
                api(account, "get_vod_streams"),
                setOf(
                    "stream_id",
                    "name",
                    "stream_icon",
                    "category_id",
                    "container_extension",
                    "added",
                    "rating",
                    "rating_5based",
                    "year",
                    "releaseDate",
                    "release_date",
                ),
            ) { r ->
                val id = r["stream_id"] ?: return@records
                val ext = r["container_extension"].orEmpty().ifBlank { "mp4" }
                val name = r["name"].orEmpty().trim()
                // Out of 10; a provider giving only the out-of-5 figure has it doubled.
                val rating =
                    ratingOf(r["rating"].orEmpty()).takeIf { it > 0f }
                        ?: (ratingOf(r["rating_5based"].orEmpty()) * 2f).coerceAtMost(10f)
                val year =
                    (r["year"] ?: r["releaseDate"] ?: r["release_date"]).orEmpty().take(4).toIntOrNull()?.takeIf {
                        it in 1900..2100
                    } ?: yearInName(name)
                films +=
                    Film(
                        id,
                        name,
                        r["stream_icon"].orEmpty(),
                        r["category_id"].orEmpty(),
                        "$base/movie/$who/$id.$ext",
                        r["added"]?.toLongOrNull() ?: 0,
                        rating,
                        year,
                    )
            }
        }
        val showCategories = ArrayList<Category>()
        val shows = ArrayList<Show>()
        runCatching {
            records(api(account, "get_series_categories"), setOf("category_id", "category_name")) { r ->
                showCategories += Category(r["category_id"].orEmpty(), r["category_name"].orEmpty())
            }
            records(
                api(account, "get_series"),
                setOf(
                    "series_id",
                    "name",
                    "cover",
                    "category_id",
                    "plot",
                    "genre",
                    "releaseDate",
                    "release_date",
                    "rating",
                    "youtube_trailer",
                    "last_modified",
                ),
            ) { r ->
                val id = r["series_id"] ?: return@records
                val about =
                    About(
                        plot = r["plot"].orEmpty().trim(),
                        genre = r["genre"].orEmpty().trim(),
                        year = About.year(r["releaseDate"].orEmpty().ifBlank { r["release_date"].orEmpty() }),
                        rating = About.rating(r["rating"].orEmpty()),
                        trailer = r["youtube_trailer"]?.trim()?.ifBlank { null },
                    )
                shows +=
                    Show(
                        id,
                        r["name"].orEmpty().trim(),
                        r["cover"].orEmpty(),
                        r["category_id"].orEmpty(),
                        about,
                        r["last_modified"]?.toLongOrNull() ?: 0,
                    )
            }
        }
        if (channels.isEmpty() && films.isEmpty() && shows.isEmpty())
            throw ProviderProblem("Your provider signed you in but listed no channels, movies or series.")
        // A provider that lists the same id twice must not break the lists, which tell rows apart by id.
        return Library(
            liveCategories.distinctBy { it.id },
            channels.distinctBy { it.id },
            filmCategories.distinctBy { it.id },
            films.distinctBy { it.id },
            showCategories.distinctBy { it.id },
            shows.distinctBy { it.id },
            account = account,
            serverAheadSec = ahead,
        )
    }

    // One playlist link

    private val attribute = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")

    private fun loadPlaylist(link: String): Library {
        open(link).use { response ->
            return parsePlaylist(BufferedReader(response.body.charStream()))
        }
    }

    /** Reads a playlist's text. Films are the entries whose address holds "/movie/"; series are left out for now. */
    fun parsePlaylist(reader: BufferedReader): Library {
        val liveNames = LinkedHashSet<String>()
        val filmNames = LinkedHashSet<String>()
        val channels = ArrayList<Channel>()
        val films = ArrayList<Film>()
        run {
            var name = ""
            var logo = ""
            var group = ""
            var days = 0
            var pending = false
            // A protected channel's "#KODIPROP" lines come before its address, either side of its "#EXTINF".
            var lockType: String? = null
            var lockKey: String? = null
            var count = 0
            try {
                while (true) {
                    val line = reader.readLine()?.trim() ?: break
                    if (line.startsWith("#KODIPROP:", ignoreCase = true)) {
                        val prop = line.substringAfter(':')
                        val k = prop.substringBefore('=').trim().lowercase()
                        val v = prop.substringAfter('=', "").trim()
                        if (k.endsWith("license_type")) lockType = Drm.typeOf(v)
                        if (k.endsWith("license_key")) lockKey = v
                    } else if (line.startsWith("#EXTINF")) {
                        val attrs =
                            attribute.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                        // The name follows the first comma after the last quoted value, so a comma inside the name is
                        // kept.
                        val comma = line.indexOf(',', line.lastIndexOf('"').coerceAtLeast(0))
                        name = if (comma >= 0) line.substring(comma + 1).trim() else ""
                        logo = attrs["tvg-logo"].orEmpty()
                        group = attrs["group-title"].orEmpty().ifBlank { "Other" }
                        days =
                            if (attrs["catchup"] != null || attrs["catchup-type"] != null)
                                (attrs["catchup-days"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
                            else 0
                        pending = true
                    } else if (pending && line.isNotEmpty() && !line.startsWith("#")) {
                        pending = false
                        val lock = lockType?.let { kind ->
                            lockKey?.takeIf { it.isNotBlank() }?.let { Drm.Lock(kind, it).text }
                        }
                        lockType = null
                        lockKey = null
                        count++
                        val id = count.toString()
                        if (line.contains("/series/")) continue
                        if (line.contains("/movie/")) {
                            filmNames += group
                            films += Film(id, name, logo, group, line)
                        } else {
                            liveNames += group
                            channels += Channel(id, name, logo, group, line, days, lock)
                        }
                    }
                }
            } catch (e: IOException) {
                throw ProviderProblem("Your playlist stopped part way through. Try again.")
            }
        }
        if (channels.isEmpty() && films.isEmpty())
            throw ProviderProblem("That link didn't hold a playlist the app could read.")
        return Library(liveNames.map { Category(it, it) }, channels, filmNames.map { Category(it, it) }, films)
    }
}

/**
 * Live TV's lists, worked out once for a set of lists, away from the screen: each category's and topic's channels, the
 * free ones, the topics, and which channel each favourite is. Worked out on the screen each time Live TV opened or a
 * category changed, they held the remote up for 2 to 7 seconds at a time.
 */
class LiveIndex(lib: Library) {
    val categoryTopic: Map<String, String> = Topics.byCategory(lib.liveCategories, lib.channels)
    val topicCats: List<Category> = Topics.categories(categoryTopic, lib.channels.mapTo(HashSet()) { it.categoryId })
    val sectionCounts: Map<String, Int> = lib.channels.groupingBy { it.categoryId }.eachCount()
    val byCategory: Map<String, List<ChannelGroup>>
    val byTopic: Map<String, List<ChannelGroup>>
    val free: List<ChannelGroup>
    val byId: Map<String, ChannelGroup>
    private val byKey: Map<String, List<ChannelGroup>>

    init {
        val login = lib.account != null
        val cat = HashMap<String, MutableList<ChannelGroup>>()
        val top = HashMap<String, MutableList<ChannelGroup>>()
        val freeList = ArrayList<ChannelGroup>()
        val ids = HashMap<String, ChannelGroup>()
        val keys = HashMap<String, MutableList<ChannelGroup>>()
        for (g in lib.groups) {
            ids.putIfAbsent(g.id, g)
            if (g.versions.any { it.free }) freeList.add(g)
            val cats = HashSet<String>()
            val topics = HashSet<String>()
            for (v in g.versions) {
                cats.add(v.channel.categoryId)
                categoryTopic[v.channel.categoryId]?.let { topics.add(it) }
                val list = keys.getOrPut(Favourites.key(v.channel, login)) { ArrayList(1) }
                if (list.lastOrNull() !== g) list.add(g)
            }
            for (c in cats) cat.getOrPut(c) { ArrayList() }.add(g)
            for (t in topics) top.getOrPut(t) { ArrayList() }.add(g)
        }
        // An Irish version is in every list its UK one is in, just before it, wherever the provider filed it.
        for (g in lib.groups) {
            val uk = g.irishOf ?: continue
            for (list in cat.values + top.values) {
                val at = list.indexOfFirst { it === uk }
                if (at >= 0 && list.none { it === g }) list.add(at, g)
            }
        }
        byCategory = cat
        // A topic: the provider's channels first, then the free ones, each in the lists' order.
        byTopic = top.mapValues { (_, list) -> list.sortedBy { g -> if (g.versions.all { it.free }) 1 else 0 } }
        free = freeList
        byId = ids
        byKey = keys
    }

    /** The channels that are favourites, from the favourites' keys. */
    fun favourites(keys: Set<String>): Set<ChannelGroup> {
        val out = Collections.newSetFromMap(IdentityHashMap<ChannelGroup, Boolean>())
        for (k in keys) byKey[k]?.let { out.addAll(it) }
        return out
    }
}
