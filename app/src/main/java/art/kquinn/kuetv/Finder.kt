// v2027.1.1
package art.kquinn.kuetv

import java.text.Normalizer

/**
 * What a search found, at most [Finder.LIMIT] of each kind, the best first. [near]: nothing is called what was typed,
 * and these are the names closest to it.
 */
class Found(val channels: List<Channel>, val films: List<Film>, val shows: List<Show>, val near: Boolean = false) {
    val isEmpty: Boolean
        get() = channels.isEmpty() && films.isEmpty() && shows.isEmpty()
}

/**
 * Searching the lists by name.
 *
 * Capitals, accents, apostrophes, dashes and spaces make no difference ("spiderman" is Spider-Man, "amelie" is Amélie,
 * "4seven" is 4 Seven), nor does a number in figures, words or Roman ("bbc1", "oceans 11", "rocky 2"). When nothing at
 * all is called that, a wrong, missing or swapped letter in each word is forgiven.
 */
object Finder {
    const val LIMIT = 40
    /** Fewer of the ones only close to what was typed. */
    private const val CLOSE = 20

    /** In the order typed words are best met; the lower the better. */
    private const val EXACT = 0
    private const val BEGINS = 1
    private const val BEGINS_PART = 2
    private const val WORDS = 3
    private const val INSIDE = 4
    private const val NOT = 9

    /** [sort] is one of Search's own: as found (best first), or the whole of what was found by year or by title. */
    fun search(library: Library, typed: String, sort: String = SORT_BEST): Found {
        val asked = Asked.of(typed) ?: return Found(emptyList(), emptyList(), emptyList())
        val names = library.names
        val channels = names.channels.ranks(asked)
        val films = names.films.ranks(asked)
        val shows = names.shows.ranks(asked)
        if (channels.any || films.any || shows.any)
            return Found(
                rows(library, channels.best(Int.MAX_VALUE, SORT_BEST) { 0 }),
                films.best(LIMIT, sort) { library.films[it].year }.map { library.films[it] },
                shows.best(LIMIT, sort) { yearOf(library.shows[it]) }.map { library.shows[it] },
            )
        val spelling = Spelling(asked)
        if (!spelling.canForgive) return Found(emptyList(), emptyList(), emptyList())
        val close = listOf(names.channels, names.films, names.shows).map { it.close(spelling) }
        // Only those as close as the closest of all: a second letter wrong is a different name.
        val least = close.flatten().minOfOrNull { it.second } ?: NOT
        val (c, f, s) = close.map { list -> list.filter { it.second == least }.map { it.first }.take(CLOSE) }
        return Found(rows(library, c), f.map { library.films[it] }, s.map { library.shows[it] }, near = true)
    }

    /** The channels at [places], until there are enough rows of them: a channel's versions share one. */
    private fun rows(library: Library, places: List<Int>): List<Channel> {
        val rows = HashSet<String>()
        val out = ArrayList<Channel>()
        for (i in places) {
            val c = library.channels[i]
            if (rows.add(library.groupOf[c.id]?.id ?: c.id)) out += c
            if (rows.size == LIMIT) break
        }
        return out
    }

    private fun yearOf(show: Show): Int = show.about.year.take(4).toIntOrNull() ?: 0

    /** A provider's lists made ready for searching, kept as long as the lists are. */
    class Names(library: Library) {
        internal val channels = Keys(sharedOut(library.channels) { Key.of(it.name) })
        internal val films = Keys(sharedOut(library.films) { Key.of(it.name) })
        internal val shows = Keys(sharedOut(library.shows) { Key.of(it.name) })
    }

    /** A name as it is searched: " the matrix 1999 ", and where its title starts, after "EN - " or "UK: ". */
    internal class Key(val text: String, val start: Int) {
        companion object {
            fun of(name: String): Key {
                val title = titleAt(name)
                if (title == 0) return Key(plain(name), 0)
                val before = plain(name.substring(0, title)).trimEnd()
                return Key(before + plain(name.substring(title)), before.length)
            }

            /** Where the title starts after a short mark in capitals ("EN - ", "UK: ", "|IE| ", "4K-EN - "), else 0. */
            private fun titleAt(name: String): Int {
                var i = 0
                var letters = 0
                while (i < name.length && i < MARK) {
                    val c = name[i]
                    when {
                        c in 'a'..'z' -> return 0
                        c.isLetterOrDigit() -> letters++
                        letters in 2..4 && (c == ':' || c == '|' || c == ']') -> return i + 1
                        letters in 2..6 && c == '-' && name.getOrNull(i - 1) == ' ' -> return i + 1
                    }
                    i++
                }
                return 0
            }

            private const val MARK = 10
        }
    }

    /** What was typed, in each of the ways it could be meant. */
    internal class Asked private constructor(val ways: List<Way>) {
        /** [joined] is the words with no spaces; [starts] each word with the space before it. */
        class Way(val words: List<String>) {
            val joined = words.joinToString("")
            val starts = words.map { " $it" }
            val letters = lettersOf(joined)
        }

        companion object {
            fun of(typed: String): Asked? {
                val words = plain(typed).split(' ').filter { it.isNotEmpty() }
                if (words.sumOf { it.length } < 2) return null
                val ways = linkedSetOf(words)
                val split = words.flatMap { apart(it) }
                for (other in listOf(figures, spelt, roman, fromRoman)) {
                    val said = split.map { other[it] ?: it }
                    if (said != split) ways += said
                }
                if (words.size > 1 && words[0] in articles) ways += words.drop(1)
                return Asked(ways.map { Way(it) })
            }

            /** "bbc1" as "bbc" and "1". */
            private fun apart(word: String): List<String> {
                val at = word.indexOfFirst { it.isDigit() }
                return if (at > 0 && word.substring(at).all { it.isDigit() })
                    listOf(word.substring(0, at), word.substring(at))
                else listOf(word)
            }

            private val numbers =
                listOf(
                    "one",
                    "two",
                    "three",
                    "four",
                    "five",
                    "six",
                    "seven",
                    "eight",
                    "nine",
                    "ten",
                    "eleven",
                    "twelve",
                )
            private val spelt = numbers.withIndex().associate { (i, w) -> (i + 1).toString() to w }
            private val figures = spelt.entries.associate { (n, w) -> w to n }
            private val roman =
                listOf("ii", "iii", "iv", "v", "vi", "vii", "viii", "ix").withIndex().associate { (i, r) ->
                    (i + 2).toString() to r
                }
            // "V" on its own is a title, and a letter in many.
            private val fromRoman = roman.entries.filter { it.value != "v" }.associate { (n, r) -> r to n }
        }
    }

    internal val articles = setOf("the", "a", "an")

    /** The names of one kind, in the provider's order. */
    internal class Keys(private val keys: List<Key>) {
        /** The letters each has: most names are passed over for want of one, without being looked through. */
        private val letters = IntArray(keys.size) { lettersOf(keys[it].text) }

        fun ranks(asked: Asked): Ranks {
            val ranks = ByteArray(keys.size) { NOT.toByte() }
            var any = false
            for (i in keys.indices) {
                var best = NOT
                for (way in asked.ways) {
                    if (way.letters and letters[i].inv() != 0) continue
                    best = minOf(best, rank(keys[i], way))
                    if (best == EXACT) break
                }
                ranks[i] = best.toByte()
                any = any || best < NOT
            }
            return Ranks(keys, ranks, any)
        }

        /** The names close to what was typed, each with how many letters are amiss, the closest first. */
        fun close(spelling: Spelling): List<Pair<Int, Int>> {
            val out = ArrayList<Triple<Int, Int, Int>>()
            for (i in keys.indices) {
                if (!spelling.mayFit(letters[i])) continue
                val amiss = spelling.amiss(keys[i].text)
                if (amiss >= 0) out += Triple(i, amiss, keys[i].text.length)
            }
            return out.sortedWith(compareBy({ it.second }, { it.third })).map { it.first to it.second }
        }
    }

    /** How well each name meets what was typed. */
    internal class Ranks(private val keys: List<Key>, private val ranks: ByteArray, val any: Boolean) {
        /** The places of the best [most]. By year or title, it is all that was found that is put in that order. */
        fun best(most: Int, sort: String, year: (Int) -> Int): List<Int> {
            if (!any) return emptyList()
            if (sort == SORT_BEST) return (EXACT..INSIDE).asSequence().flatMap { r -> places(r) }.take(most).toList()
            // Words met in the middle of others only when nothing meets them better.
            val found = (EXACT..WORDS).flatMap { places(it) }.ifEmpty { places(INSIDE).toList() }
            return when (sort) {
                "Newest" -> found.sortedWith(compareBy<Int> { year(it) == 0 }.thenByDescending { year(it) })
                "Oldest" -> found.sortedWith(compareBy<Int> { year(it) == 0 }.thenBy { year(it) })
                else -> found.map { it to keys[it].title() }.sortedBy { it.second }.map { it.first }
            }.take(most)
        }

        private fun places(rank: Int) = ranks.indices.asSequence().filter { ranks[it].toInt() == rank }

        private fun Key.title(): String {
            val title = text.substring(start + 1)
            val article = articles.firstOrNull { title.startsWith("$it ") } ?: return title
            return title.substring(article.length + 1)
        }
    }

    private fun rank(key: Key, way: Asked.Way): Int {
        val text = key.text
        var best = beginning(text, key.start, way.joined)
        if (best > EXACT) {
            // "Godfather" is The Godfather from its second word.
            val next = text.indexOf(' ', key.start + 1)
            if (next > 0 && text.substring(key.start + 1, next) in articles)
                best = minOf(best, beginning(text, next, way.joined))
        }
        if (best < NOT) return best
        if (way.starts.all { it in text } || joinedIn(text, way.joined)) return WORDS
        return if (way.words.all { it in text }) INSIDE else NOT
    }

    /** How [joined] meets the name from the space at [at] on. */
    private fun beginning(text: String, at: Int, joined: String): Int {
        val end = met(text, at, joined)
        return when {
            end < 0 -> NOT
            text[end] != ' ' -> BEGINS_PART
            onlyMarks(text, end) -> EXACT
            else -> BEGINS
        }
    }

    /** Where [joined] ends when the name has it from [at] on, whatever the spaces in the name; -1 when it hasn't. */
    private fun met(text: String, at: Int, joined: String): Int {
        var i = at
        for (c in joined) {
            while (i < text.length && text[i] == ' ') i++
            if (i == text.length || text[i] != c) return -1
            i++
        }
        return i
    }

    /** Whether the name has [joined] from the start of any of its words on. */
    private fun joinedIn(text: String, joined: String): Boolean {
        var at = text.indexOf(' ')
        while (at in 0 until text.length - 1) {
            if (text[at + 1] == joined[0] && met(text, at, joined) >= 0) return true
            at = text.indexOf(' ', at + 1)
        }
        return false
    }

    /** Whether all that is left of the name from [at] on is its year and the quality of its picture. */
    private fun onlyMarks(text: String, at: Int): Boolean {
        var from = at
        while (true) {
            while (from < text.length && text[from] == ' ') from++
            if (from == text.length) return true
            val to = text.indexOf(' ', from)
            val word = text.substring(from, to)
            val year = word.length == 4 && (word.startsWith("19") || word.startsWith("20")) && word.all { it.isDigit() }
            if (!year && word !in marks) return false
            from = to
        }
    }

    private val marks =
        setOf(
            "4k",
            "8k",
            "uhd",
            "fhd",
            "hd",
            "sd",
            "hdr",
            "hevc",
            "h265",
            "h264",
            "x265",
            "1080p",
            "720p",
            "2160p",
            "50fps",
        )

    /** What was typed, met by names with a letter or two amiss. One search's own: it is not shared between threads. */
    internal class Spelling(asked: Asked) {
        private val words = asked.ways.first().words
        private val masks = words.map { lettersOf(it) }
        // Nothing amiss in a short word: one letter of three is another word.
        private val most = words.map { if (it.length <= 3) 0 else if (it.length <= 7) 1 else 2 }
        private var two = IntArray(ROOM)
        private var one = IntArray(ROOM)
        private var now = IntArray(ROOM)
        private val word = CharArray(ROOM - 1)

        private val letters = lettersOf(words.joinToString(""))
        private val mostInAll = most.sum()

        val canForgive = mostInAll > 0

        /** Whether a name with these [others] can be near enough: each letter it hasn't got is one amiss. */
        fun mayFit(others: Int): Boolean = Integer.bitCount(letters and others.inv()) <= mostInAll

        /** How many letters are amiss in all, when every word typed has one in [text] near enough; else -1. */
        fun amiss(text: String): Int {
            var all = 0
            for (w in words.indices) {
                val least = nearest(text, words[w], masks[w], most[w], last = w == words.lastIndex)
                if (least > most[w]) return -1
                all += least
            }
            return all
        }

        private fun nearest(text: String, typed: String, mask: Int, most: Int, last: Boolean): Int {
            if (most == 0) return if ((if (last) " $typed" else " $typed ") in text) 0 else 1
            var least = most + 1
            var at = 0
            while (at < text.length - 1) {
                val end = text.indexOf(' ', at + 1)
                var size = take(text, at + 1, end, 0)
                least = minOf(least, apart(typed, mask, size, least, last))
                // Two words typed as one.
                if (size < typed.length && end < text.length - 1) {
                    size = take(text, end + 1, text.indexOf(' ', end + 1), size)
                    least = minOf(least, apart(typed, mask, size, least, last))
                }
                if (least == 0) return 0
                at = end
            }
            return least
        }

        private fun take(text: String, from: Int, to: Int, at: Int): Int {
            var size = at
            for (i in from until to) if (size < word.size) word[size++] = text[i]
            return size
        }

        /**
         * How many letters have to be changed, put in, left out or swapped with the next to make [typed] out of the
         * first [size] of [word]; or, with [start], out of the beginning of it. [limit] when it is that many or more.
         */
        private fun apart(typed: String, mask: Int, size: Int, limit: Int, start: Boolean): Int {
            val n = typed.length
            if (n - size >= limit || (!start && size - n >= limit) || n > word.size) return limit
            var has = 0
            for (i in 0 until size) has = has or bit(word[i])
            if (Integer.bitCount(mask and has.inv()) >= limit) return limit
            for (j in 0..size) one[j] = j
            for (i in 1..n) {
                now[0] = i
                var least = i
                for (j in 1..size) {
                    val same = typed[i - 1] == word[j - 1]
                    var d = minOf(one[j] + 1, now[j - 1] + 1, one[j - 1] + if (same) 0 else 1)
                    if (i > 1 && j > 1 && typed[i - 1] == word[j - 2] && typed[i - 2] == word[j - 1])
                        d = minOf(d, two[j - 2] + 1)
                    now[j] = d
                    least = minOf(least, d)
                }
                if (least >= limit) return limit
                val spare = two
                two = one
                one = now
                now = spare
            }
            var d = one[size]
            if (start) for (j in 0 until size) d = minOf(d, one[j])
            return minOf(d, limit)
        }

        private companion object {
            const val ROOM = 64
        }
    }

    /** Which letters and figures [text] has, a bit for each (some share one). */
    private fun lettersOf(text: String): Int {
        var has = 0
        for (c in text) if (c != ' ') has = has or bit(c)
        return has
    }

    private fun bit(c: Char): Int = 1 shl (c.code and 31)

    /**
     * A name as it is compared: small letters and figures of any alphabet without their accents, one space between
     * words and one at each end.
     */
    internal fun plain(name: String): String {
        val text = if (name.all { it.code < 128 }) name else Normalizer.normalize(name, Normalizer.Form.NFKD)
        val out = StringBuilder(text.length + 2).append(' ')
        for (c in text) {
            when {
                c in 'a'..'z' || c in '0'..'9' -> out.append(c)
                c in 'A'..'Z' -> out.append(c + 32)
                c == '\'' || c == '’' || c == '‘' || c == 'ʼ' || c == '`' -> Unit
                c == '&' -> out.space().append("and ")
                c.code < 128 -> out.space()
                c in strokes -> out.append(strokes[c])
                Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> Unit
                c.isLetterOrDigit() -> out.append(c.lowercaseChar())
                else -> out.space()
            }
        }
        return out.space().toString()
    }

    private fun StringBuilder.space(): StringBuilder = if (last() == ' ') this else append(' ')

    /** Letters no accent can be taken off, as they are typed without it. */
    private val strokes =
        mapOf(
            'ø' to "o",
            'Ø' to "o",
            'ł' to "l",
            'Ł' to "l",
            'đ' to "d",
            'Đ' to "d",
            'ð' to "d",
            'Ð' to "d",
            'þ' to "th",
            'Þ' to "th",
            'æ' to "ae",
            'Æ' to "ae",
            'œ' to "oe",
            'Œ' to "oe",
            'ß' to "ss",
            'ı' to "i",
        )
}
