// v2026.12.29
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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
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
    /**
     * The country its guide code gives ("premiersports1.ie"), or its own name did before it was renamed. See [Places].
     */
    val country: String? = null,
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

private val yearAtEnd = Regex("""(?:\(|\s|-)((?:19|20)\d\d)\)?\s*$""")

/** A year at the end of a film's name: "Dune (2021)", "Dune - 2021", "Dune 2021"; 0 when there is none. */
internal fun yearInName(name: String): Int =
    // Only a year that has been: "Blade Runner 2049" is a name, not a year.
    yearAtEnd.find(name.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf {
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

        private val aYear = Regex("(19|20)\\d{2}")

        /** The year out of "2024-03-01", "2024" or "01/03/2024". */
        fun year(text: String): String = aYear.find(text)?.value.orEmpty()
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
    /** Tells one making of the lists from another, where holding on to the lists themselves would keep them all. */
    val number: Int = made.incrementAndGet()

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
        val lists = liveCategories.associate { it.id to it.name }
        Versions.group(rest) { lists[it.categoryId].orEmpty().removePrefix("Free: ") } +
            fromAddOns.map { ChannelGroup(it.name, listOf(Version(it, "", 0))) }
    }

    private val filmAt by lazy { IdTable(films.size) { if (account != null) films[it].id else films[it].url } }
    private val showAt by lazy { IdTable(shows.size) { shows[it].id } }

    /** The favourite films, from the favourites' keys, as the lists have them. */
    fun favouriteFilms(keys: Set<String>): List<Film> = places(keys, "film:", filmAt).map { films[it] }

    /** The favourite series, the same way. */
    fun favouriteShows(keys: Set<String>): List<Show> = places(keys, "show:", showAt).map { shows[it] }

    private fun places(keys: Set<String>, kind: String, table: IdTable): List<Int> =
        keys
            .mapNotNull { k ->
                if (k.startsWith(kind)) table.find(k.substring(kind.length)).takeIf { it >= 0 } else null
            }
            .sorted()

    /** Works out all the screens will ask of these lists, away from them: on the screen it would hold the remote up. */
    fun getReady() {
        liveIndex
        groupOf
        filmAt
        showAt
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

    /** The same lists, their channels to be put together afresh: for when how that is done has changed. */
    fun again(): Library =
        Library(liveCategories, channels, filmCategories, films, showCategories, shows, account, serverAheadSec)

    /** Whether any channel comes in an Irish version and another. */
    val hasIrish: Boolean by lazy { groups.any { g -> g.versions.any { it.place == Places.IRE } } }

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
            channels.map { c ->
                // Where it is from is kept, though "IRE" may be what was taken off its name.
                names[c.id]?.let { name ->
                    c.copy(name = name, country = Places.of(Versions.read(c.name).name, "").ifEmpty { c.country })
                } ?: c
            },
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
        private val made = AtomicInteger()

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
        HashMap<String, ChannelGroup>(channels.size * 2).apply {
            for (g in groups) for (v in g.versions) put(v.channel.id, g)
        }
    }
}

/** One version of a channel: the channel as the provider lists it, and its quality as read from its name. */
class Version(
    val channel: Channel,
    val label: String,
    val rank: Int,
    /**
     * Whose version it is, for a channel that comes in more than one country's: "IRE", "UK". Their programmes can
     * differ. Empty when all its versions are from the same place, or it isn't known.
     */
    val place: String = "",
) {
    /** From a free channel list, not from the provider: kept behind the provider's versions, as a backup. */
    val free: Boolean
        get() = channel.id.startsWith(Library.FREE)

    /** From another provider shown alongside the one in use: kept behind its versions, as a backup. */
    val other: Boolean
        get() = Combined.isOther(channel.id)

    fun sameAs(v: Version): Boolean = channel == v.channel && label == v.label && rank == v.rank && place == v.place
}

/**
 * One channel with every version the provider lists of it: the Irish ones first where that is chosen, then best picture
 * first. [start] is the one to play first: the best that is not 4K, because 4K is the heaviest to carry and the
 * likeliest to stop. [known] is the version the channel is known by, whatever order they are in.
 */
class ChannelGroup(val name: String, val versions: List<Version>, known: Version = versions[0]) {
    val start: Int = run {
        // The provider's own versions come before any free one, whatever their picture, and one country's before
        // another's.
        val own = versions.any { !it.free }
        val first = versions.firstOrNull { !own || !it.free }?.place
        val fit = { v: Version -> (!own || !v.free) && (first != Places.IRE || v.place == first) }
        versions.indexOfFirst { fit(it) && it.rank < Versions.RANK_4K }.takeIf { it >= 0 }
            ?: versions.indexOfFirst(fit).coerceAtLeast(0)
    }

    /** What it is kept by in the person's own order, categories and choices: the same whichever version comes first. */
    val id: String = known.channel.id
    /** The provider's list it is filed in. */
    val listId: String = known.channel.categoryId

    /** Whose version it starts on ("IRE"), for a channel that comes in more than one country's; else empty. */
    val place: String
        get() = versions[start].place

    /** Its name as shown: with whose version it is, "Premier Sports 1 · IRE", where there is more than one. */
    val shownName: String
        get() = if (place.isEmpty()) name else "$name · $place"

    /** What the free guides know it by: an Irish version has the Irish guide's programmes, not the UK's. */
    val guideName: String
        get() = guideName(versions[start])

    fun guideName(version: Version): String = if (version.place == Places.IRE) name + " " + Places.IRE else name

    /** The version whose guide goes with the channel numbered [id]: the first one, unless that is another country's. */
    fun guideFor(id: String): Version =
        versions.firstOrNull { it.channel.id == id }?.takeIf { it.place != place } ?: versions[start]

    /** The version the provider keeps for catch-up, from [place] only: another country's kept other programmes. */
    fun kept(place: String = this.place): Channel? =
        versions.firstOrNull { it.channel.catchupDays > 0 && (it.place == place || it.place.isEmpty()) }?.channel

    /**
     * The lightest of the provider's own versions, for the small pictures shown while browsing; a free one only if
     * there is no other.
     */
    val lightest: Channel
        get() =
            (versions.lastOrNull { !it.free && !it.other && it.place == place }
                    ?: versions.lastOrNull { !it.free && it.place == place }
                    ?: versions.last())
                .channel

    val logo: String
        get() = versions.firstOrNull { it.channel.logo.isNotBlank() }?.channel?.logo.orEmpty()

    /** Whether nothing about the channel is different in [g], from lists that have come in again. */
    fun sameAs(g: ChannelGroup): Boolean =
        this === g ||
            (id == g.id &&
                name == g.name &&
                start == g.start &&
                versions.size == g.versions.size &&
                versions.indices.all { versions[it].sameAs(g.versions[it]) })
}

/**
 * Which country a channel is from, as the provider marks it: at the end of its name ("Premier Sports 1 IRE"), at the
 * front of it ("IE: RTE One"), or at the front of the list it is filed in ("IRE | Irish").
 */
object Places {
    const val IRE = "IRE"
    const val UK = "UK"

    private val irish = setOf("IRE", "IRL", "IE", "ROI", "IRELAND", "IRISH", "EIRE")
    private val marks =
        irish.associateWith { IRE } +
            mapOf("UK" to UK, "GB" to UK, "GBR" to UK, "ENG" to UK) +
            mapOf("US" to "US", "USA" to "US", "CA" to "CA", "CAN" to "CA", "AU" to "AU", "AUS" to "AU", "NZ" to "NZ") +
            listOf("FR", "DE", "ES", "IT", "NL", "PT", "PL", "SE", "DK", "FI", "GR", "RO", "BE", "CH", "AT", "TR", "ZA")
                .associateWith { it }
    private val accents = Regex("\\p{M}+")
    private val ireland = Regex("\\b(ireland|irish|eire)\\b", RegexOption.IGNORE_CASE)
    private val britain =
        Regex("\\b(united kingdom|britain|british|england|scotland|wales|northern ireland)\\b", RegexOption.IGNORE_CASE)

    // Small raised letters read as plain ones, and É as E.
    private fun plain(word: String) =
        if (word.all { it.code < 128 }) word.uppercase()
        else Normalizer.normalize(word, Normalizer.Form.NFKD).replace(accents, "").uppercase()

    /** "Premier Sports 1" for "Premier Sports 1 IRE"; null for a name without an Irish ending. */
    fun withoutIrishEnding(name: String): String? {
        var end = name.length
        while (end > 0 && !name[end - 1].isLetterOrDigit()) end--
        var from = end
        while (from > 0 && name[from - 1].isLetterOrDigit()) from--
        if (from == 0 || end - from !in 2..7 || plain(name.substring(from, end)) !in irish) return null
        val rest = name.substring(0, from).trimEnd { !it.isLetterOrDigit() && it !in "+)]" }
        // "BBC One Northern Ireland" is a region of the UK's.
        return rest.takeIf { it.isNotEmpty() && !it.endsWith("northern", ignoreCase = true) }
    }

    /** The country marked at the front of a name or a list: "IRE | Irish", "UK: BBC One", "[IE] Sport". */
    private fun atFront(text: String): String {
        var from = 0
        while (from < text.length && !text[from].isLetterOrDigit()) from++
        var end = from
        while (end < text.length && text[end].isLetterOrDigit()) end++
        if (end - from !in 2..3) return ""
        val after = text.substring(end).trimStart().firstOrNull()
        // A mark stands apart from the name: a bar, a colon, a dash or a bracket after it.
        if (after != null && (after.isLetterOrDigit() || after !in "|:-–—])•/")) return ""
        return marks[plain(text.substring(from, end))].orEmpty()
    }

    /** The country of a channel called [name], filed in the list called [list]; empty when neither says. */
    fun of(name: String, list: String): String =
        when {
            withoutIrishEnding(name) != null -> IRE
            else -> atFront(name).ifEmpty { ofList(list) }
        }

    /** The country a guide code ends with: "premiersports1.ie"; null when it gives neither Ireland nor the UK. */
    fun ofCode(code: String): String? =
        when (code.substringAfterLast('.', "").substringBefore('@').trim().lowercase()) {
            "ie" -> IRE
            "uk" -> UK
            else -> null
        }

    fun ofList(list: String): String =
        if (list.isEmpty()) ""
        else
            atFront(list).ifEmpty {
                if (britain.containsMatchIn(list)) UK else if (ireland.containsMatchIn(list)) IRE else ""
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

    /** How each of the version words begins. */
    private val starts =
        setOf("4k", "uh", "21", "fh", "fu", "10", "hd", "he", "h.", "h2", "72", "sd", "57", "48", "50", "60", "no")
            .mapTo(HashSet()) { it[0].code * 128 + it[1].code }

    /**
     * Whether [text] could hold a version word. Searching a name for the words is slow on a TV, and with tens of
     * thousands of channels it kept KueTV on its loading page: most names are ruled out by this quick look.
     */
    private fun mayHaveWord(text: String): Boolean {
        for (i in 0 until text.length - 1) {
            val a = text[i]
            val b = text[i + 1]
            if (a.code >= 128 || b.code >= 128) {
                // The two letters outside plain English that count as an S and a K whatever the capitals.
                if (a == '\u017F' || b == '\u212A') return true
                continue
            }
            if (i > 0 && text[i - 1].code < 128 && text[i - 1].isLetterOrDigit()) continue
            if (a.lowercaseChar().code * 128 + b.lowercaseChar().code in starts) return true
        }
        return false
    }

    /** Runs of spaces made one. */
    private fun oneSpaced(text: String): String {
        var run = false
        for (i in text.indices) {
            val c = text[i]
            if (c == ' ') run = run || (i > 0 && text[i - 1] == ' ')
            else if (c < ' ' || c == '\u0085' || Character.isSpaceChar(c)) return text.replace(spaces, " ")
        }
        if (!run) return text
        val out = StringBuilder(text.length)
        for (c in text) if (c != ' ' || out.isEmpty() || out[out.length - 1] != ' ') out.append(c)
        return out.toString()
    }

    /** What two spellings of one channel's name have in common: its letters, numbers and plus signs. */
    internal fun keyOf(name: String): String {
        val low = name.lowercase()
        if (low.any { it.isSurrogate() }) return low.replace(notNameMarks, "").ifEmpty { low }
        val out = StringBuilder(low.length)
        for (c in low) when (Character.getType(c).toByte()) {
            Character.UPPERCASE_LETTER,
            Character.LOWERCASE_LETTER,
            Character.TITLECASE_LETTER,
            Character.MODIFIER_LETTER,
            Character.OTHER_LETTER,
            Character.DECIMAL_DIGIT_NUMBER,
            Character.LETTER_NUMBER,
            Character.OTHER_NUMBER -> out.append(c)
            else -> if (c == '+') out.append(c)
        }
        return if (out.isEmpty()) low else out.toString()
    }

    /** What a name says: the name without the version words, the version's label, and how good its picture is. */
    class Reading(val name: String, val label: String, val rank: Int)

    fun read(full: String): Reading {
        var text = full
        if (full.any { it.code >= 128 }) for ((from, to) in small) text = text.replace(from, to)
        var rank = RANK_PLAIN
        var quality = "Standard"
        var extra = ""
        // The name with a space where each version word was.
        val left = StringBuilder(text.length + 1)
        var done = 0
        if (mayHaveWord(text))
            for (m in word.findAll(text)) {
                left.append(text, done, m.range.first).append(' ')
                done = m.range.last + 1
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
            left
                .append(text, done, text.length)
                .toString()
                .let { if ('(' in it || '[' in it) it.replace(emptyBrackets, " ") else it }
                .let(::oneSpaced)
                // Whatever joined the version word to the name (a bar, a dash, a colon, odd spaces) goes with it.
                .trimStart { !it.isLetterOrDigit() && it !in "([+'\"#" }
                .trimEnd { !it.isLetterOrDigit() && it !in ")]+!?.'\"&%" }
        // A channel whose whole name is a version word keeps its name.
        return if (name.isEmpty()) Reading(full.trim(), "Standard", RANK_PLAIN)
        else Reading(name, quality + extra, rank)
    }

    /** Whether a channel's Irish versions come before its others: Settings › Channels and guide. */
    @Volatile var irishFirst = true

    /**
     * Puts channels with the same name, once the version words are taken out, together: "Premier Sports 1 IRE" with
     * "Premier Sports 1", when there is one. Groups stay in the provider's order, by the first version it lists. Within
     * a group its Irish versions come first (with [irishFirst]), then the best picture. [list] gives the name of the
     * list a channel is filed in, for the country it is from.
     */
    fun group(
        channels: List<Channel>,
        irishFirst: Boolean = this.irishFirst,
        list: (Channel) -> String = { "" },
    ): List<ChannelGroup> {
        class Read(
            val channel: Channel,
            val said: Reading,
            val key: String,
            val plainKey: String?,
            val nameSays: String,
        )

        // Spaces don't count either: the add-ons' "4seven" is the provider's "4 Seven", "ITV1" its "ITV 1".
        val all =
            sharedOut(channels) { c ->
                val r = read(c.name)
                Read(c, r, keyOf(r.name), Places.withoutIrishEnding(r.name)?.let(::keyOf), Places.of(r.name, ""))
            }
        val plain = all.filter { it.plainKey == null }.mapTo(HashSet()) { it.key }
        val lists = HashMap<String, String>()
        val byKey = LinkedHashMap<String, ArrayList<Pair<Read, String>>>()
        for (r in all) {
            val said =
                listOf(
                    r.nameSays,
                    lists.getOrPut(r.channel.categoryId) { Places.ofList(list(r.channel)) },
                    r.channel.country.orEmpty(),
                )
            // Irish if anything says so: an Irish version is often filed among the UK's.
            val place = if (Places.IRE in said) Places.IRE else said.firstOrNull { it.isNotEmpty() }.orEmpty()
            byKey.getOrPut(r.plainKey?.takeIf { it in plain } ?: r.key) { ArrayList() } += r to place
        }
        return byKey.map { (key, found) ->
            // Said only where it tells versions apart: more than one country's, or Irish ones among the provider's own
            // that nothing is said of.
            val own = found.filter { (r, _) -> !r.channel.id.startsWith(Library.FREE) }.map { it.second }
            val mixed =
                found.mapNotNullTo(HashSet()) { (_, place) -> place.ifEmpty { null } }.size > 1 ||
                    (Places.IRE in own && "" in own)
            // Best picture first among the provider's own; then another provider's, then the free ones, best first, as
            // backups. A channel only the other provider has isn't a backup of anything: its versions are named as
            // usual.
            val hasOwn = found.any { (r, _) ->
                !r.channel.id.startsWith(Library.FREE) && !Combined.isOther(r.channel.id)
            }
            val best =
                found
                    .map { (r, place) ->
                        val label =
                            when {
                                r.channel.id.startsWith(Library.FREE) -> "Free " + r.said.label
                                hasOwn && Combined.isOther(r.channel.id) -> "Backup " + r.said.label
                                else -> r.said.label
                            }
                        r to Version(r.channel, label, r.said.rank, if (mixed) place else "")
                    }
                    .sortedWith(
                        compareBy<Pair<Read, Version>> { (_, v) -> if (v.free) 2 else if (v.other) 1 else 0 }
                            .thenByDescending { (_, v) -> v.rank }
                    )
            val versions =
                best
                    .map { it.second }
                    .let { list ->
                        if (!irishFirst || !mixed) list
                        else
                            list.sortedBy { v ->
                                (if (v.free) 4 else if (v.other) 2 else 0) + if (v.place == Places.IRE) 0 else 1
                            }
                    }
            ChannelGroup(
                (found.firstOrNull { (r, _) -> r.key == key } ?: found[0]).first.said.name,
                versions,
                known = (best.firstOrNull { (r, _) -> r.key == key } ?: best[0]).second,
            )
        }
    }
}

/** Processor cores left alone by [sharedOut]: one while the opening plays, as its pictures are unpacked as it goes. */
internal object Cores {
    @Volatile var kept = 0
}

/**
 * [work] done to each of [list], in order, shared between the processor's cores: for work on every one of the
 * provider's channels, which a TV's processor takes many seconds over one at a time.
 */
internal fun <A, B> sharedOut(list: List<A>, work: (A) -> B): List<B> {
    val cores = Runtime.getRuntime().availableProcessors().coerceAtMost(4) - Cores.kept
    if (cores < 2 || list.size < 1_000) return list.map(work)
    val out = arrayOfNulls<Any?>(list.size)
    val next = AtomicInteger()
    val failed = AtomicReference<Throwable?>()
    val share = {
        try {
            while (failed.get() == null) {
                val from = next.getAndAdd(250)
                if (from >= list.size) break
                for (i in from until minOf(from + 250, list.size)) out[i] = work(list[i])
            }
        } catch (e: Throwable) {
            failed.set(e)
        }
    }
    val helpers = List(cores - 1) { thread(name = "KueTV lists") { share() } }
    share()
    helpers.forEach { it.join() }
    failed.get()?.let { throw it }
    @Suppress("UNCHECKED_CAST")
    return out.asList() as List<B>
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

    private val wallTime = Regex("(\\d{4}-\\d{2}-\\d{2})[ T](\\d{2}):(\\d{2})")

    /** "2026-11-15 20:00:00" as the "2026-11-15:20-00" a catch-up address uses; null when it isn't that shape. */
    private fun wallStamp(text: String): String? {
        val m = wallTime.find(text) ?: return null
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
            setOf(
                "stream_id",
                "name",
                "stream_icon",
                "category_id",
                "tv_archive",
                "tv_archive_duration",
                "epg_channel_id",
            ),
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
                    country = Places.ofCode(r["epg_channel_id"].orEmpty()),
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
            var country: String? = null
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
                        country = Places.ofCode(attrs["tvg-id"].orEmpty())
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
                            channels += Channel(id, name, logo, group, line, days, lock, country)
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
    private val byUrl: Map<String, ChannelGroup>
    private val login = lib.account != null
    /** How far down the lists each channel is. */
    private val place = IdentityHashMap<ChannelGroup, Int>(lib.groups.size)

    init {
        val cat = HashMap<String, MutableList<ChannelGroup>>()
        val top = HashMap<String, MutableList<ChannelGroup>>()
        val freeList = ArrayList<ChannelGroup>()
        val ids = HashMap<String, ChannelGroup>()
        val keys = HashMap<String, MutableList<ChannelGroup>>()
        val urls = HashMap<String, ChannelGroup>(lib.channels.size * 2)
        for (g in lib.groups) {
            place[g] = place.size
            ids.putIfAbsent(g.id, g)
            if (g.versions.any { it.free }) freeList.add(g)
            val cats = HashSet<String>()
            val topics = HashSet<String>()
            for (v in g.versions) {
                cats.add(v.channel.categoryId)
                categoryTopic[v.channel.categoryId]?.let { topics.add(it) }
                urls.putIfAbsent(v.channel.url, g)
                val list = keys.getOrPut(Favourites.key(v.channel, login)) { ArrayList(1) }
                if (list.lastOrNull() !== g) list.add(g)
            }
            for (c in cats) cat.getOrPut(c) { ArrayList() }.add(g)
            for (t in topics) top.getOrPut(t) { ArrayList() }.add(g)
        }
        byCategory = cat
        // A topic: the provider's channels first, then the free ones, each in the lists' order.
        byTopic = top.mapValues { (_, list) -> list.sortedBy { g -> if (g.versions.all { it.free }) 1 else 0 } }
        free = freeList
        byId = ids
        byKey = keys
        byUrl = urls
    }

    /** The channels that are favourites, from the favourites' keys. */
    fun favourites(keys: Set<String>): Set<ChannelGroup> {
        val out = Collections.newSetFromMap(IdentityHashMap<ChannelGroup, Boolean>())
        for (k in keys) byKey[k]?.let { out.addAll(it) }
        return out
    }

    /** The favourite channels in the person's own order ([rank]), the rest after them as the lists have them. */
    fun favouritesInOrder(keys: Set<String>, rank: (List<String>) -> Int): List<ChannelGroup> =
        favourites(keys)
            .sortedBy { place[it] ?: 0 }
            .sortedBy { g -> rank(g.versions.map { Favourites.key(it.channel, login) }) }

    /** The channels at these addresses, in the order of the addresses. */
    fun at(urls: List<String>): List<ChannelGroup> = urls.mapNotNull { byUrl[it] }.distinct()

    /** The channel being played, by its address, or failing that by its name. */
    fun playing(item: Playable): ChannelGroup? = byUrl[item.url] ?: byName[item.name]

    private val byName: Map<String, ChannelGroup> by lazy {
        HashMap<String, ChannelGroup>(lib.groups.size * 2).apply { for (g in lib.groups) putIfAbsent(g.name, g) }
    }
}

/**
 * Where each of a long list is, by its id: found at once, where looking through the list held the screen up. It keeps
 * numbers only, as a provider can list a hundred thousand films.
 */
internal class IdTable(size: Int, private val idAt: (Int) -> String) {
    private val table = IntArray(Integer.highestOneBit(maxOf(size, 4)) * 4)

    init {
        for (i in 0 until size) {
            val at = slotOf(idAt(i))
            // The first of two with the same id is the one found.
            if (table[at] == 0) table[at] = i + 1
        }
    }

    /** Its place in the list; -1 when it isn't there. */
    fun find(id: String): Int = table[slotOf(id)] - 1

    /** Where [id] is in the table, or the empty slot it would go in. */
    private fun slotOf(id: String): Int {
        var at = (id.hashCode() * SPREAD ushr 7) and (table.size - 1)
        while (table[at] != 0 && idAt(table[at] - 1) != id) at = (at + 1) and (table.size - 1)
        return at
    }

    private companion object {
        /** Ids are mostly numbers in a row, whose hashes are too: this throws them well apart. */
        const val SPREAD = -1640531527
    }
}
