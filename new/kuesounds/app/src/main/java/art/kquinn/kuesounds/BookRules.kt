// v2026.12.30
package art.kquinn.kuesounds

/** What makes a file or a folder a book, and what the book is called, told from names, kinds and sizes alone. */
object BookRules {
    /** Folder names that hold books: Audiobooks, Audio Books, Books, Ebooks, Kindle, Audible, LibriVox, Spoken word. */
    fun isBookFolderName(name: String): Boolean {
        val n = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
        return n in
            setOf(
                "audiobooks",
                "audiobook",
                "audio books",
                "audio book",
                "books",
                "book",
                "ebooks",
                "ebook",
                "e books",
                "e book",
                "kindle",
                "audible",
                "librivox",
                "spoken word",
                "my books",
                "my audiobooks",
                "talking books",
            )
    }

    /** "Author - Title" in a name: both, else the whole name as the title. */
    fun split(name: String): Pair<String, String> {
        val stem = name.substringBeforeLast('.').ifEmpty { name }.replace('_', ' ').trim()
        val i = stem.indexOf(" - ")
        val (a, t) = if (i > 0) stem.substring(0, i).trim() to stem.substring(i + 3).trim() else "" to stem
        // "2024 - Rinsed" read as author "2024": the year was in front, so the rest is the title.
        if (Regex("^(19|20)\\d{2}$").matches(a)) return "" to clean(t)
        return a to clean(t)
    }

    /**
     * The author and title in the name of the [folder] a book's [files] are in. Names are written both ways round, so
     * the side that the files are named after is the title.
     */
    fun inFolder(folder: String, files: List<String>): Pair<String, String> {
        val (author, title) = split(folder)
        val named = Catalogue.compact(sharedName(files))
        if (author.isEmpty() || named.length < 3) return author to title
        fun fits(side: String) = Catalogue.compact(side).let { it.length > 2 && (it in named || named in it) }
        return if (fits(author) && !fits(title)) title to clean(author) else author to title
    }

    /**
     * A book's name without what folder names often carry besides it: a year in front, and a kind or "Unabridged" in
     * brackets at the end. Brackets with a number in, such as "(Book 2)", stay, as they tell the series.
     */
    fun clean(title: String): String {
        var t = title.trim()
        t = t.replace(Regex("^(19|20)\\d{2}\\s*[-–.:]\\s*"), "")
        t = t.replace(Regex("\\s*[(\\[]\\s*[^()\\[\\]\\d]{2,30}[)\\]]\\s*$"), "")
        return t.trim().ifEmpty { title.trim() }
    }

    /** Words that aren't a book's name: a book tagged or named only this is named from its files instead. */
    private val GENERIC =
        setOf(
            "audiobook",
            "audio book",
            "audiobooks",
            "book",
            "unknown",
            "unknown album",
            "untitled",
            "audio",
            "mp3",
            "cd",
            "disc",
        )

    /** Whether [name] is no book's name: one of those words, or a name for a folder of books. */
    fun generic(name: String): Boolean = name.trim().lowercase() in GENERIC || isBookFolderName(name)

    private val numbered = Regex("(?:track|part|disc|disk|cd|chapter|file|recording|voice)?[\\s_.-]*\\d{0,3}")

    /** Whether a book was left with no name of its own: only such a word, or a file's number. */
    fun nameless(title: String): Boolean = generic(title) || numbered.matches(title.trim().lowercase())

    /** Endings of files that go by "audio" but hold none KueSounds can play: lists, tunes, Audible's locked ones. */
    private val NOT_SOUND = setOf("m3u", "m3u8", "pls", "cue", "lrc", "mid", "midi", "aa", "aax", "aaxc")

    /**
     * Whether a file is sound for an audiobook. A search of a Drive by name brings back folders, papers and pictures
     * too, so each file found is looked at by its own kind and ending.
     */
    fun isSound(name: String, mime: String): Boolean =
        !mime.startsWith("application/vnd.google-apps") &&
            Library.ending(name) !in NOT_SOUND &&
            Library.isMusic(name, mime)

    /**
     * Whether the [files] of a [folder] are each a book of their own: they lie loose in one only named for books, and
     * neither their names nor the [albums] they are tagged with say they belong together.
     */
    fun eachABook(folder: String, files: List<String>, albums: List<String> = emptyList()): Boolean =
        files.size > 1 &&
            generic(folder) &&
            sharedName(files).isEmpty() &&
            albums.map { clean(it) }.filterNot { it.isBlank() || generic(it) }.distinct().size != 1

    /**
     * The name the files of a book share ("Flyte 01", "Flyte 02" → "Flyte"), with part, disc and track words and
     * numbers taken off the end; "" when they share fewer than three letters.
     */
    fun sharedName(names: List<String>): String {
        val list = names.map { it.substringBeforeLast('.').trim() }.filter { it.isNotEmpty() }
        if (list.isEmpty()) return ""
        var p = list.first()
        for (n in list.drop(1)) {
            var i = 0
            while (i < p.length && i < n.length && p[i].lowercase() == n[i].lowercase()) i++
            p = p.take(i)
        }
        if (list.size == 1) p = p.replace(Regex("[\\s_-]*\\d+$"), "")
        var t = p
        repeat(3) {
            t =
                t.replace(
                        Regex(
                            "(?i)(?:(?:^|[\\s_\\-–.:(\\[]+)(?:part|disc|disk|cd|track|chapter|ch|pt))?[\\s_.]*\\d*[\\s_\\-–.:(\\[]*$"
                        ),
                        "",
                    )
                    .trim()
        }
        return if (t.count { it.isLetter() } >= 3) t else ""
    }

    /** The year at the front of a folder's name ("2024 - Rinsed"), or "". */
    fun yearIn(name: String): String =
        Regex("^((19|20)\\d{2})\\s*[-–.:]").find(name.trim())?.groupValues?.get(1).orEmpty()

    /**
     * What the book in a folder is called: the name the folder gives it ([named]) when its [files] are named the same
     * and the [album] they are tagged with leaves it out, as some tags carry only the line under the title. Else the
     * album; "" when none of them is a book's name.
     */
    fun titleOf(named: String, files: List<String>, album: String): String {
        val tagged = clean(album).takeUnless { generic(it) }.orEmpty()
        val folder = named.takeUnless { generic(it) }.orEmpty()
        val short = Catalogue.compact(folder)
        val sure = short.length > 2 && short in Catalogue.compact(sharedName(files))
        return if (tagged.isEmpty() || (sure && short !in Catalogue.compact(tagged))) folder.ifEmpty { tagged }
        else tagged
    }

    /** Sound smaller than this in all, a few minutes of it, is a note or a ringtone unless it is kept with books. */
    private const val SMALL = 3_000_000L

    /** Whether files of these [sizes] (0: not known) are too little to be a book. */
    fun tooLittle(sizes: List<Long>): Boolean = sizes.all { it > 0 } && sizes.sum() < SMALL

    /**
     * Whether [b], kept from before each file's kind was looked at, may have been made of papers and pictures: it has
     * no name of its own, or it is one of the books to read in [all].
     */
    fun doubtful(b: Books.Book, all: List<Books.Book>): Boolean {
        if (!b.audio || b.from != "Drive" || b.sound == true) return false
        if (generic(b.title)) return true
        val files = b.parts.map { it.src }
        return all.any { !it.audio && (it.src in files || sameBook(it, b)) }
    }

    private fun sameBook(a: Books.Book, b: Books.Book): Boolean =
        Catalogue.compact(a.title) == Catalogue.compact(b.title) &&
            (a.author.isBlank() || b.author.isBlank() || Catalogue.compact(a.author) == Catalogue.compact(b.author))
}
