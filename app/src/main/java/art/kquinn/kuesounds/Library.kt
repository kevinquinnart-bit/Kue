// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.Gson
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** One music file in the Drive, with what is known about it. */
data class Track(
    val id: String,
    val fileName: String,
    val mime: String,
    val size: Long,
    val folderId: String?,
    val modified: String,
    var title: String,
    var artist: String,
    var album: String,
    var albumArtist: String,
    var trackNo: Int,
    var discNo: Int,
    var year: Int,
    var durationMs: Long,
    var genre: String,
    /** True once the song's own details (its tags) have been read from the file. */
    var tagged: Boolean,
    /** True once its album has been looked up in the music catalogue (MusicBrainz), found or not. */
    var checked: Boolean = false,
    /** True once the right cover and album details have been written into the file in the Drive. */
    var fixed: Boolean = false,
    /**
     * True once the file was fixed the full way: its own song name and artist put right, everything else inside it
     * taken out, then the album and cover written. Files fixed before that are fixed again.
     */
    var fixedFully: Boolean = false,
    /** True once the song has been looked up on its own (a song from a compilation, or with no album). */
    var ownLook: Boolean = false,
    /** True once the song has been looked up to see whether it came out as a single. */
    var singleChecked: Boolean = false,
    /** True once the person has put the song's name and artist right themselves: fixing the files keeps them. */
    var named: Boolean = false,
    /** Who wrote it, from the file. */
    var composer: String? = null,
    /** True once [composer] has been read from the file, found or not. */
    var composerRead: Boolean = false,
    /**
     * Settled by the person themselves in Fix it by hand (saved, or left as it is): KueSounds never writes it or lists
     * it as not fixed again unless they edit it.
     */
    var settled: Boolean = false,
)

/** What the music catalogue says about an album, beyond its name and cover. */
data class AlbumFacts(
    /** Kinds of music, most agreed on first ("pop", "dance-pop"). */
    val genres: List<String> = emptyList(),
    /** When it first came out: "1994-11-14", "1994-11" or "1994". */
    val firstOut: String = "",
    /** Album, Single, EP, with Compilation, Live or Soundtrack after it when it is one. */
    val type: String = "",
    /** The record label, catalogue number, country and barcode of the release matched (asked when Info is opened). */
    val label: String = "",
    val catalogueNo: String = "",
    val country: String = "",
    val barcode: String = "",
    /** The release's own date (a reissue can be years after [firstOut]). */
    val released: String = "",
    /** The catalogue's id for the album's main artist, for their picture. */
    val artistId: String = "",
    /** True once the label and the rest have been asked for. */
    val detailed: Boolean = false,
)

/** A folder in the Drive: its name and the folder it sits in. */
data class Folder(val id: String, val name: String, val parent: String?)

/** One album: the songs that share an album name and an artist. */
data class Album(val key: String, val title: String, val artist: String, val year: Int, val tracks: List<Track>)

/** One artist and their albums. */
data class Artist(val name: String, val albums: List<Album>, val songCount: Int)

/** Everything KueSounds knows about the music, kept on the phone between visits. */
data class LibraryData(
    val tracks: List<Track> = emptyList(),
    val folders: List<Folder> = emptyList(),
    /** Album key to the file holding its cover picture on this phone. */
    val art: Map<String, String> = emptyMap(),
    /** Folder id to the Drive file of a cover picture found in it (cover.jpg, folder.jpg, front.jpg). */
    val folderCovers: Map<String, String> = emptyMap(),
    val scannedAt: Long = 0,
    /** Album key to the catalogue's release it was matched to ("release id|release group id"). */
    val releases: Map<String, String> = emptyMap(),
    /** Albums whose cover came from the catalogue. These win over a picture inside the files. */
    val catalogueCovers: Set<String> = emptySet(),
    /** Songs the person left as they are by hand: their album is marked off the no-cover list. */
    val keptBare: Set<String> = emptySet(),
    /**
     * Copies the person said are different songs, each set as its song ids joined by "|": never shown as duplicates
     * again.
     */
    val notSame: Set<String> = emptySet(),
    /**
     * Better albums the person has looked at ("song id|album"): never offered for that song again, even after a check
     * again.
     */
    val betterSeen: Set<String> = emptySet(),
    /** Low-quality songs. */
    val lowDone: Set<String> = emptySet(),
    /** Which way the kept library is laid out, so an older one can be brought up to date. */
    val version: Int = 0,
    /** Song id to the name of the single it came out as. */
    val singleTitles: Map<String, String> = emptyMap(),
    /** Song id to the file holding its single's cover on this phone. */
    val singleArt: Map<String, String> = emptyMap(),
    /** Album keys the catalogue files as a greatest hits, best of or other compilation. */
    val collections: Set<String> = emptySet(),
    /**
     * Album keys of songs made a single of their own: songs off a greatest hits or compilation for which the catalogue
     * has neither an album nor a single.
     */
    val ownSingles: Set<String> = emptySet(),
    /**
     * Song id to how many times fixing its file has failed. Not used now; kept so an older library file still reads.
     */
    val fixFailures: Map<String, Int> = emptyMap(),
    /** Song id to why its file couldn't be fixed last time, in plain words. Listed in Settings until it is fixed. */
    val fixProblems: Map<String, String> = emptyMap(),
    /** Songs already listened to by Match by sound (found or not), so each is asked about once. */
    val soundChecked: Set<String> = emptySet(),
    /** Album key to what the catalogue says about it (see [AlbumFacts]). Asked once each. */
    val facts: Map<String, AlbumFacts> = emptyMap(),
    /** Songs whose name and artist were found by their sound: their album counts as found. */
    val soundMatched: Set<String> = emptySet(),
    /** Artist name to the file holding their photo on this phone; "" once looked for and none found. */
    val artistPictures: Map<String, String> = emptyMap(),
    /**
     * Song id to its file's change time when fixing it last failed. The song is tried again only once its file has
     * changed.
     */
    val fixFailedAt: Map<String, String> = emptyMap(),
    /** Songs given their closest artist and made a single of their own (step 3), so each is done once. */
    val artistSwept: Set<String> = emptySet(),
    /** Albums (and songs, by id) already looked for on Deezer and Apple for a cover, so each is asked once. */
    val coverTried: Set<String> = emptySet(),
    /** Songs whose kind of music was found online while playing (not read from their file). */
    val kindFromWeb: Set<String> = emptySet(),
    /** Songs whose kind of music is now written in their file, so each is written once. */
    val kindWritten: Set<String> = emptySet(),
    /** Songs whose genre was looked for online for the genre check, found or not, so each is asked once. */
    val kindTried: Set<String> = emptySet(),
    /** Songs the person has ticked as reviewed after KueSounds or the AI changed them. */
    val reviewed: Set<String> = emptySet(),
    /**
     * Albums (by key) that finding covers put songs on because the catalogue or Discogs had the song only there: its
     * only release, kept even when it is a box set or collection.
     */
    val onlyReleases: Set<String> = emptySet(),
    /** Songs Sort with AI wrote into (not by hand). */
    val aiWritten: Set<String> = emptySet(),
    /**
     * Song id to a better home the cover search found for a song the person settled by hand: shown as before and after
     * to accept or keep as it is, never moved on its own.
     */
    val betterHomes: Map<String, BetterHome> = emptyMap(),
)

/** A better album found for a song settled by hand, with everything the find knew of the song there. */
data class BetterHome(
    val album: String,
    val albumArtist: String,
    val cover: String,
    val from: String,
    val year: String = "",
    val trackNo: Int = 0,
    val discNo: Int = 0,
    val trackTotal: Int = 0,
    val genre: String = "",
    val composer: String = "",
)

object Library {
    /**
     * A song's kind of music: what its file says, or else what the catalogue says about its album. Written the way
     * people write it: "Dance-Pop", "80's".
     */
    fun genreOf(t: Track, d: LibraryData): String {
        val own = t.genre.trim()
        // "Folk and Irish", the old folk family written into some files, says nothing about which: the album's own
        // genres decide instead.
        if (own.isNotEmpty() && !own.all { it.isDigit() || it in "()" } && !own.equals(OLD_FOLK, ignoreCase = true))
            return own
        val facts = d.facts[albumKey(albumArtistOf(t), t.album)] ?: return ""
        return facts.genres.firstOrNull()?.let { tidyGenre(it) }.orEmpty()
    }

    /**
     * The genre written into a song's file: its short family, one of the 18. A genre typed by hand on the Edit page is
     * kept as typed.
     */
    fun fileGenre(t: Track, d: LibraryData): String = shownGenre(t, d)

    /**
     * The family most of an artist's other songs are in, for a song no one can place: a song with no genre anywhere
     * takes its artist's usual one, so every song has a genre. "" when the artist has none.
     */
    fun artistFamily(artist: String, d: LibraryData, skip: String = ""): String =
        d.tracks
            .asSequence()
            .filter { it.id != skip && mainArtist(it.artist) == mainArtist(artist) }
            .map { family(genreOf(it, d)) }
            .filter { it.isNotBlank() && it != OTHER }
            .groupingBy { it }
            .eachCount()
            .let { counts ->
                val top = counts.maxByOrNull { it.value }?.key.orEmpty()
                if (top == FOLK) counts.filterKeys { it in SPECIAL_FOLK }.maxByOrNull { it.value }?.key ?: top else top
            }

    /**
     * The short genre shown for a song, for anyone's music: the family of its own genre, or else the one most of its
     * artist's other songs are in. Only shown: the file is changed only when written in.
     */
    fun shownGenre(t: Track, d: LibraryData): String {
        val own = genreOf(t, d).let { if (it.isBlank()) "" else family(it) }
        // The artist without anyone featured, so "Frank Sinatra feat. Woody Herman" shares Frank Sinatra's usual genre.
        val usual = artistFamilies(d)[mainArtist(t.artist)].orEmpty()
        // Plain Folk on a song by an artist whose songs are mostly Irish folk (a Dubliners song tagged "Traditional
        // Folk") is shown as Irish folk, so one artist isn't split across two folk families.
        if (own == FOLK && usual in SPECIAL_FOLK) return usual
        if (own.isNotBlank() && own != OTHER) return own
        return usual.ifBlank { own }
    }

    private val SPECIAL_FOLK = setOf(IRISH_FOLK, CANADIAN_FOLK, WORLD_FOLK)

    /**
     * The short genre for a [genre] found for a song by [artist] (Shazam's "Singer/Songwriter"): its family, plain Folk
     * becoming the artist's own named folk.
     */
    fun familyFor(genre: String, artist: String, d: LibraryData): String {
        if (genre.isBlank()) return ""
        val fam = family(genre)
        val usual = artistFamilies(d)[mainArtist(artist)].orEmpty()
        return if ((fam == FOLK || fam == OTHER) && usual.isNotBlank() && (usual in SPECIAL_FOLK || fam == OTHER)) usual
        else fam
    }

    private var familiesFor: Pair<Any?, Any?>? = null
    private var familiesByArtist: Map<String, String> = emptyMap()

    /** Each artist's usual family, worked out once for each version of the library. */
    private fun artistFamilies(d: LibraryData): Map<String, String> =
        synchronized(this) {
            val key = d.tracks to d.facts
            if (familiesFor?.first !== key.first || familiesFor?.second !== key.second) {
                familiesByArtist =
                    d.tracks
                        .groupBy { mainArtist(it.artist) }
                        .mapValues { (_, ts) ->
                            val counts =
                                ts.map { family(genreOf(it, d)) }
                                    .filter { it.isNotBlank() && it != OTHER }
                                    .groupingBy { it }
                                    .eachCount()
                            val top = counts.maxByOrNull { it.value }?.key.orEmpty()
                            // Plain Folk on top, with some of a named folk: the named folk.
                            if (top == FOLK)
                                counts.filterKeys { it in SPECIAL_FOLK }.maxByOrNull { it.value }?.key ?: top
                            else top
                        }
                familiesFor = key
            }
            familiesByArtist
        }

    /**
     * The words for Search the web: the artist, the song, and its album when one is set, then "album and year". The
     * album's long tail ("Music From The Motion Picture Soundtrack", "(Remastered)") is left off.
     */
    fun webSearchWords(artist: String, title: String, album: String): String {
        val song = withoutBrackets(title).trim()
        val al = withoutSingleMark(withoutRemaster(withoutBrackets(album))).substringBefore(":").trim()
        val useAlbum = al.isNotBlank() && al != UNKNOWN_ALBUM && !al.equals(song, ignoreCase = true)
        return listOf(artist.takeIf { it != UNKNOWN_ARTIST }.orEmpty(), song, if (useAlbum) al else "")
            .filter { it.isNotBlank() }
            .joinToString(" ") + " album and year"
    }

    /** True when [genre] is one of the 18 short ones. */
    fun isFamily(genre: String): Boolean = FAMILIES.any { it.equals(genre.trim(), ignoreCase = true) }

    /**
     * The short genre KueSounds suggests for a song: the family of its genre, or else its artist's usual one. "" when
     * there is none.
     */
    fun suggestedGenre(t: Track, d: LibraryData): String {
        // Plain Folk as the artist's own folk, as everywhere else.
        val own = genreOf(t, d).let { if (it.isBlank()) "" else familyFor(it, t.artist, d) }
        return if (own.isNotBlank() && own != OTHER) own else artistFamily(t.artist, d, skip = t.id).ifBlank { own }
    }

    /** "dance-pop" as "Dance-Pop", "hip hop" as "Hip Hop". */
    fun tidyGenre(name: String): String =
        name.trim().split(" ").joinToString(" ") { w ->
            w.split("-").joinToString("-") { it.replaceFirstChar { c -> c.uppercaseChar() } }
        }

    /**
     * Every kind of music in [albums], each with its albums (an album with songs of two kinds is under both), A to Z.
     */
    fun genres(albums: List<Album>, d: LibraryData): List<Pair<String, List<Album>>> {
        val byGenre = LinkedHashMap<String, MutableList<Album>>()
        for (al in albums) {
            val kinds = al.tracks.map { genreOf(it, d) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            for (k in kinds) {
                val key = byGenre.keys.firstOrNull { it.equals(k, ignoreCase = true) } ?: k
                byGenre.getOrPut(key) { mutableListOf() }.add(al)
            }
        }
        return byGenre.entries.sortedBy { sortName(it.key) }.map { it.key to it.value.toList() }
    }

    /**
     * The main family a genre belongs to: "Acid Rock" and "Alternative Rock" are Rock, "Acid House" is Dance and
     * electronic, "Alternative Folk" is Folk. The last word decides first ("Folk Rock" is Rock, "Dance-Pop" is Pop),
     * then the others. "Other" when none fits.
     */
    fun family(genre: String): String {
        // A family's own name is that family ("Folk and Irish" stays Folk and Irish), now that the files hold it.
        FAMILIES.firstOrNull { it.equals(genre.trim(), ignoreCase = true) }
            ?.let {
                return it
            }
        if (genre.trim().equals(OLD_FOLK, ignoreCase = true)) return FOLK
        val g = genre.lowercase(Locale.ROOT).replace('/', ' ').replace(Regex("[^\\p{L}\\p{N}&' -]"), " ")
        if (g.isBlank()) return ""
        // Whole phrases first: they would be split wrongly word by word.
        val phrases =
            listOf(
                "hip hop" to HIPHOP,
                "hip-hop" to HIPHOP,
                "r&b" to SOUL,
                "rhythm and blues" to SOUL,
                "drum and bass" to DANCE,
                "drum & bass" to DANCE,
                "easy listening" to EASY,
                "big band" to JAZZ,
                "singer-songwriter" to FOLK,
                "singer songwriter" to FOLK,
                "new wave" to ROCK,
                "spoken word" to SPOKEN,
                "trip hop" to DANCE,
                "trip-hop" to DANCE,
                "new jack swing" to SOUL,
                "dirty south" to HIPHOP,
                "boom bap" to HIPHOP,
                "field recording" to OTHER,
                "art song" to CLASSICAL,
                "drinking song" to FOLK,
                "protest song" to FOLK,
                "work song" to FOLK,
                "sea shanty" to FOLK,
                "quiet storm" to SOUL,
                "space age" to EASY,
                "jam band" to ROCK,
                "slow jam" to SOUL,
                "new age" to EASY,
                "lo-fi" to DANCE,
                "a capella" to EASY,
                "a cappella" to EASY,
                "sound clip" to SPOKEN,
                "big beat" to DANCE,
                "broken beat" to DANCE,
                "balearic beat" to DANCE,
                "rock and roll" to ROCK,
                "rock 'n' roll" to ROCK,
                "rock & roll" to ROCK,
                "k-pop" to POP,
                "j-pop" to POP,
            )
        val words = g.split(Regex("[\\s-]+")).filter { it.isNotBlank() }
        for (w in words.reversed()) familyOfWord(w)?.let { found ->
            // A phrase in the whole name wins over its last word ("Rhythm and Blues" is Soul, not Jazz and blues).
            val f = phrases.firstOrNull { g.trimEnd().endsWith(it.first) }?.second ?: found
            return if (f == FOLK) folkOf(words) else f
        }
        return (phrases.firstOrNull { it.first in g }?.second ?: OTHER).let { if (it == FOLK) folkOf(words) else it }
    }

    /**
     * Folk by where it is from: Irish and Celtic, Canadian, the folk of other countries, or plain Folk when the name
     * doesn't say.
     */
    private fun folkOf(words: List<String>): String =
        when {
            words.any { it in IRISH_WORDS } -> IRISH_FOLK
            words.any { it in CANADIAN_WORDS } -> CANADIAN_FOLK
            words.any { it in WORLD_FOLK_WORDS || familyOfWord(it) == WORLD } -> WORLD_FOLK
            else -> FOLK
        }

    private val IRISH_WORDS =
        setOf(
            "irish",
            "celtic",
            "gaelic",
            "ceilidh",
            "céilí",
            "ceili",
            "jig",
            "jigs",
            "reel",
            "reels",
            "hornpipe",
            "hornpipes",
            "sean",
            "nós",
            "nos",
            "rebel",
            "trad",
        )
    private val CANADIAN_WORDS =
        setOf("canadian", "canada", "québécois", "quebecois", "acadian", "newfoundland", "maritime", "maritimes")
    private val WORLD_FOLK_WORDS =
        setOf(
            "polka",
            "volksmusik",
            "skald",
            "joik",
            "yodel",
            "yodeling",
            "humppa",
            "csárdás",
            "csardas",
            "folklore",
            "nordic",
            "scandinavian",
            "balkan",
            "slavic",
            "baltic",
            "breton",
            "german",
            "french",
            "italian",
            "spanish",
            "portuguese",
            "polish",
            "hungarian",
            "ukrainian",
        )

    private fun familyOfWord(w: String): String? =
        when (w) {
            "rock",
            "metal",
            "punk",
            "grunge",
            "indie",
            "alternative",
            "shoegaze",
            "emo",
            "psychedelic",
            "glam",
            "britpop",
            "rockabilly",
            "progressive",
            "prog",
            "hardcore",
            "garage",
            "aor",
            "krautrock",
            "deathrock",
            "djent",
            "grindcore",
            "goregrind",
            "deathcore",
            "metalcore",
            "mathcore",
            "screamo",
            "thrash",
            "sludge",
            "stoner",
            "doom",
            "gothic",
            "goth",
            "grebo",
            "c86",
            "cowpunk",
            "crust",
            "jangle",
            "freakbeat",
            "noise",
            "blackgaze",
            "doomgaze",
            "deathgrind",
            "cybergrind",
            "powerviolence",
            "emocore",
            "easycore",
            "nwobhm",
            "surf",
            "mod",
            "skiffle",
            "beat",
            "jam",
            "alternrock",
            "psychadelic",
            "crossover" -> ROCK
            "pop",
            "synthpop",
            "schlager",
            "europop",
            "bubblegum",
            "teen",
            "boyband",
            "adult",
            "contemporary",
            "cantopop",
            "mandopop",
            "electropop",
            "hyperpop",
            "bitpop",
            "dansband",
            "dansktop",
            "chanson",
            "canzone",
            "ballad",
            "estrada",
            "enka",
            "kayokyoku",
            "kayōkyoku",
            "denpa",
            "doskpop",
            "futurepop",
            "idol",
            "oldies",
            "retro",
            "jpop",
            "duet",
            "top",
            "dream" -> POP
            "dance",
            "house",
            "techno",
            "trance",
            "edm",
            "electronic",
            "electronica",
            "electro",
            "disco",
            "dubstep",
            "ambient",
            "eurodance",
            "breakbeat",
            "jungle",
            "idm",
            "rave",
            "club",
            "acid",
            "nrg",
            "chillout",
            "chillwave",
            "downtempo",
            "glitch",
            "chiptune",
            "synthwave",
            "vaporwave",
            "darksynth",
            "darkwave",
            "coldwave",
            "wave",
            "ebm",
            "industrial",
            "gabber",
            "hardstyle",
            "jumpstyle",
            "hardbass",
            "psytrance",
            "goa",
            "breakcore",
            "breaks",
            "bassline",
            "bass",
            "brostep",
            "drumstep",
            "footwork",
            "juke",
            "ghettotech",
            "electroclash",
            "riddim",
            "eurobeat",
            "freestyle",
            "italo",
            "drone",
            "step",
            "gqom",
            "amapiano",
            "kwaito",
            "kuduro",
            "chillstep",
            "chillsynth",
            "dreamwave",
            "folktronica",
            "funktronica",
            "indietronica",
            "complextro",
            "speedcore",
            "frenchcore",
            "dubstyle",
            "hardwave",
            "synth",
            "illbient",
            "trip",
            "lofi" -> DANCE
            "folk",
            "celtic",
            "irish",
            "traditional",
            "trad",
            "acoustic",
            "sea",
            "shanty",
            "scottish",
            "fiddle",
            "fiddling",
            "hornpipe",
            "reel",
            "jig",
            "polka",
            "waltz",
            "ceilidh",
            "cajun",
            "zydeco",
            "filk",
            "bardcore",
            "volksmusik",
            "skald",
            "joik",
            "yodel",
            "yodeling",
            "humppa",
            "csárdás",
            "csardas",
            "folklore" -> FOLK
            "country",
            "americana",
            "bluegrass",
            "western",
            "honky",
            "tonk",
            "nashville",
            "countrypolitan",
            "outlaw",
            "jamgrass",
            "newgrass",
            "sertanejo" -> COUNTRY
            "soul",
            "rnb",
            "funk",
            "gospel",
            "motown",
            "doowop",
            "wop",
            "spiritual",
            "spirituals",
            "jubilee",
            "go-go",
            "quiet",
            "storm" -> SOUL
            "rap",
            "grime",
            "trap",
            "drill",
            "hop",
            "crunk",
            "hyphy",
            "phonk",
            "plugg",
            "horrorcore",
            "bap",
            "jerk",
            "bounce",
            "chopped",
            "screwed",
            "hiplife",
            "hipco",
            "gengetone",
            "genge",
            "cloud",
            "rage",
            "gangsta" -> HIPHOP
            "reggae",
            "ska",
            "dub",
            "dancehall",
            "rocksteady",
            "reggaeton",
            "dembow",
            "lovers",
            "roots",
            "soca",
            "calypso",
            "mento",
            "bashment",
            "dubwise" -> REGGAE
            "jazz",
            "blues",
            "swing",
            "bebop",
            "bop",
            "bossa",
            "nova",
            "fusion",
            "ragtime",
            "dixieland",
            "woogie",
            "boogaloo",
            "cakewalk",
            "stride",
            "jazzstep",
            "bebob" -> JAZZ
            "classical",
            "opera",
            "baroque",
            "orchestral",
            "orchestra",
            "symphony",
            "symphonic",
            "choral",
            "chamber",
            "romantic",
            "concerto",
            "chant",
            "cantata",
            "ballet",
            "march",
            "fugue",
            "étude",
            "etude",
            "impromptu",
            "fantasia",
            "capriccio",
            "bagatelle",
            "minimalism",
            "serialism",
            "impressionism",
            "expressionism",
            "renaissance",
            "medieval",
            "ars",
            "motet",
            "mass",
            "requiem",
            "sonata",
            "oratorio",
            "madrigal",
            "lieder",
            "lied",
            "sacred",
            "church",
            "hymn",
            "hymns",
            "psalm",
            "choir",
            "operetta",
            "zarzuela",
            "polyphony",
            "avant-garde",
            "avant",
            "garde",
            "acousmatic",
            "electroacoustic",
            "musique",
            "concrete",
            "concrète",
            "divertissement",
            "character",
            "nocturne",
            "prelude",
            "toccata",
            "suite",
            "canzona",
            "kontakion",
            "avantgarde",
            "chorus",
            "symphonies" -> CLASSICAL
            "easy",
            "lounge",
            "crooner",
            "vocal",
            "standards",
            "exotica",
            "instrumental",
            "barbershop",
            "cabaret",
            "cocktail",
            "beautiful",
            "muzak",
            "kabarett",
            "meditative",
            "capella",
            "cappella" -> EASY
            "soundtrack",
            "score",
            "musical",
            "musicals",
            "film",
            "show",
            "tunes",
            "theatre",
            "theater",
            "cast",
            "filmi",
            "game",
            "anime",
            "vgm",
            "films",
            "games",
            "trailer",
            "showtunes" -> SOUNDTRACK
            "christmas",
            "holiday",
            "xmas",
            "carol",
            "carols" -> CHRISTMAS
            "world",
            "latin",
            "salsa",
            "afrobeat",
            "afrobeats",
            "flamenco",
            "bollywood",
            "tango",
            "samba",
            "cumbia",
            "african",
            "mariachi",
            "gamelan",
            "forró",
            "forro",
            "bolero",
            "rumba",
            "frevo",
            "zouk",
            "mambo",
            "fado",
            "highlife",
            "chaabi",
            "huayno",
            "corrido",
            "bachata",
            "bhangra",
            "bhajan",
            "ghazal",
            "qawwali",
            "dangdut",
            "keroncong",
            "klezmer",
            "kizomba",
            "afroswing",
            "afropiano",
            "axé",
            "axe",
            "baião",
            "baiao",
            "choro",
            "ranchera",
            "norteño",
            "norteno",
            "banda",
            "grupera",
            "tejano",
            "merengue",
            "champeta",
            "vallenato",
            "joropo",
            "cueca",
            "chacarera",
            "candombe",
            "habanera",
            "danzón",
            "danzon",
            "son",
            "guaracha",
            "guajira",
            "charanga",
            "descarga",
            "conga",
            "chutney",
            "compas",
            "kompa",
            "biguine",
            "mbalax",
            "soukous",
            "benga",
            "chimurenga",
            "isicathamiya",
            "mbaqanga",
            "jùjú",
            "juju",
            "fuji",
            "apala",
            "griot",
            "gnawa",
            "raï",
            "rai",
            "dabke",
            "arabesk",
            "laiko",
            "rebetiko",
            "éntekhno",
            "entekhno",
            "dimotiko",
            "chalga",
            "manele",
            "sevdah",
            "klapa",
            "kecak",
            "kulintang",
            "kundiman",
            "gagaku",
            "kunqu",
            "guoyue",
            "carnatic",
            "hindustani",
            "khyal",
            "dhrupad",
            "kirtan",
            "raga",
            "punjabi",
            "desi",
            "persian",
            "arabic",
            "turkish",
            "greek",
            "afro",
            "brazilian",
            "mexican",
            "cuban",
            "caribbean",
            "andean",
            "tropical",
            "maqam",
            "gaan",
            "geet",
            "brega",
            "arrocha",
            "funaná",
            "coladeira",
            "morna",
            "semba",
            "kwela",
            "marrabenta",
            "taarab",
            "zouglou",
            "coupé-décalé",
            "makossa",
            "bikutsi",
            "batucada",
            "carimbó",
            "lambada",
            "ciranda",
            "coco",
            "maracatu",
            "pagode",
            "bomba",
            "plena",
            "guarania",
            "chamamé",
            "chamame",
            "chicha",
            "nueva",
            "trova",
            "copla",
            "cuplé",
            "jota",
            "sardana",
            "muiñeira",
            "tarantella",
            "pizzica",
            "stornello",
            "canción",
            "cancion",
            "música",
            "musica",
            "pinoy",
            "opm",
            "k-indie",
            "trot",
            "pansori",
            "minyo",
            "min'yō",
            "luk",
            "thung",
            "mor",
            "lam",
            "molam",
            "jaipongan",
            "campursari",
            "throat",
            "tuvan",
            "mugham",
            "shashmaqam",
            "dastgah",
            "radif",
            "ethnic",
            "tribal",
            "native",
            "asian",
            "indian",
            "mexicano",
            "chinese",
            "japanese",
            "korean",
            "russian" -> WORLD
            "christian",
            "worship",
            "praise",
            "ccm",
            "devotional",
            "religious",
            "islamic",
            "jewish",
            "cantorial",
            "nasheed",
            "catholic",
            "liturgical" -> RELIGIOUS
            "spoken",
            "comedy",
            "audiobook",
            "poetry",
            "speech",
            "asmr",
            "interview",
            "drama",
            "documentary",
            "meditation",
            "sermon",
            "lecture",
            "podcast",
            "stand-up",
            "sketch",
            "pranks",
            "humour",
            "humor",
            "satire",
            "audio" -> SPOKEN
            "children's",
            "childrens",
            "kids",
            "nursery",
            "lullaby",
            "lullabies",
            "fairy" -> KIDS
            else -> null
        }

    const val ROCK = "Rock"
    const val POP = "Pop"
    const val DANCE = "Dance and electronic"
    const val FOLK = "Folk"
    const val IRISH_FOLK = "Irish folk"
    const val CANADIAN_FOLK = "Canadian folk"
    const val WORLD_FOLK = "World folk"
    /** The single folk family before, still written in some files. */
    const val OLD_FOLK = "Folk and Irish"
    const val COUNTRY = "Country"
    const val SOUL = "Soul and R&B"
    const val HIPHOP = "Hip hop and rap"
    const val REGGAE = "Reggae"
    const val JAZZ = "Jazz and blues"
    const val CLASSICAL = "Classical"
    const val EASY = "Easy listening"
    const val SOUNDTRACK = "Soundtracks and musicals"
    const val CHRISTMAS = "Christmas"
    const val WORLD = "World and Latin"
    const val RELIGIOUS = "Christian and religious"
    const val SPOKEN = "Spoken and comedy"
    const val KIDS = "Children's"
    const val OTHER = "Other"
    val FAMILIES =
        listOf(
            ROCK,
            POP,
            DANCE,
            IRISH_FOLK,
            FOLK,
            CANADIAN_FOLK,
            WORLD_FOLK,
            COUNTRY,
            SOUL,
            HIPHOP,
            REGGAE,
            JAZZ,
            CLASSICAL,
            EASY,
            SOUNDTRACK,
            CHRISTMAS,
            WORLD,
            RELIGIOUS,
            SPOKEN,
            KIDS,
            OTHER,
        )

    /**
     * The families of [albums]' songs, each with its albums, the biggest first; an album with songs in two is in both.
     */
    fun families(albums: List<Album>, d: LibraryData): List<Pair<String, List<Album>>> {
        val by = LinkedHashMap<String, MutableList<Album>>()
        for (al in albums) {
            al.tracks
                .map { shownGenre(it, d) }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { by.getOrPut(it) { mutableListOf() }.add(al) }
        }
        return by.entries
            .sortedWith(compareBy<Map.Entry<String, MutableList<Album>>>({ it.key == OTHER }, { -it.value.size }))
            .map { it.key to it.value.toList() }
    }

    /** Every writer named in the songs' files, each with their songs, A to Z. */
    fun composers(tracks: List<Track>): List<Pair<String, List<Track>>> =
        tracks
            .filter { !it.composer.isNullOrBlank() }
            .groupBy { it.composer!!.trim() }
            .entries
            .sortedBy { sortName(it.key) }
            .map { it.key to it.value.sortedBy { t -> sortName(t.title) } }

    /** "1994-11-14" as "14 November 1994"; "1994-11" as "November 1994". */
    fun date(text: String): String {
        val bits = text.split("-")
        val months =
            listOf(
                "January",
                "February",
                "March",
                "April",
                "May",
                "June",
                "July",
                "August",
                "September",
                "October",
                "November",
                "December",
            )
        val month = bits.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 }?.let { months[it - 1] }
        val day = bits.getOrNull(2)?.toIntOrNull()
        return listOfNotNull(day?.toString(), month, bits.firstOrNull()?.takeIf { it.isNotBlank() }).joinToString(" ")
    }

    const val UNKNOWN_ARTIST = "Unknown artist"
    const val UNKNOWN_ALBUM = "Unknown album"

    /** The kinds of music file the player can play. */
    val musicEndings =
        setOf(
            "mp3",
            "m4a",
            "aac",
            "flac",
            "ogg",
            "oga",
            "opus",
            "wav",
            "aif",
            "aiff",
            "mka",
            "3ga",
            "amr",
            "m4b",
            "mp4a",
            "alac",
            "wma",
        )

    fun ending(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /**
     * A song's quality in kilobits a second, worked out from its file's size and length (0 when either isn't known). A
     * cover picture inside the file is counted in the size, so this reads a little high for a file with a big one.
     */
    fun kbps(t: Track): Int =
        if (t.size > 0 && t.durationMs > 0) ((t.size * 8 / (t.durationMs / 1000.0)) / 1000).toInt() else 0

    /** Below this a song is in the low-quality list: under the 192 kbps most music shops sold, and well under CD. */
    const val LOW_KBPS = 192

    /** Songs below [LOW_KBPS], worst first, so they can be replaced with better copies. */
    fun lowQuality(songs: List<Track>): List<Track> =
        songs
            .filter { kbps(it) in 1 until LOW_KBPS }
            .sortedWith(compareBy({ kbps(it) }, { sortName(it.artist) }, { sortName(it.title) }))

    private val soundEndings =
        setOf(
            "mp3",
            "m4a",
            "m4b",
            "mp4",
            "aac",
            "flac",
            "ogg",
            "oga",
            "opus",
            "wma",
            "aif",
            "aiff",
            "wav",
            "dsf",
            "ape",
            "wv",
        )

    /**
     * A song's file name with a true ending. When the name's ending isn't a sound file's, the kind the Drive says it is
     * gives the ending.
     */
    fun realName(t: Track): String {
        if (ending(t.fileName) in soundEndings) return t.fileName
        val kind =
            when (t.mime.lowercase(Locale.ROOT)) {
                "audio/mpeg",
                "audio/mp3",
                "audio/mpeg3",
                "audio/x-mpeg-3" -> "mp3"
                "audio/mp4",
                "audio/x-m4a",
                "audio/m4a",
                "audio/aac",
                "audio/aacp" -> "m4a"
                "video/mp4" -> "mp4"
                "audio/flac",
                "audio/x-flac",
                "application/x-flac" -> "flac"
                "audio/ogg",
                "application/ogg",
                "audio/vorbis" -> "ogg"
                "audio/opus" -> "opus"
                "audio/wav",
                "audio/x-wav",
                "audio/wave" -> "wav"
                "audio/x-ms-wma" -> "wma"
                "audio/aiff",
                "audio/x-aiff" -> "aiff"
                else -> return t.fileName
            }
        return t.fileName + "." + kind
    }

    /** Whether a Drive file is music, from its kind and its name. */
    fun isMusic(name: String, mime: String): Boolean {
        val end = ending(name)
        if (mime.startsWith("audio/")) return true
        if (mime == "application/ogg" || mime == "application/x-flac") return true
        return end in musicEndings && end != ""
    }

    private val leadingNumber = Regex("""^\s*(?:(\d{1,2})[-.](\d{1,3})|(\d{1,3}))\s*(?:[-._)]\s*|\s+)(.+)$""")

    /**
     * A first guess at a song's details from its file name and folders, used until its own details are read. "03 -
     * Song.mp3" in "Artist/Album" gives track 3, "Song", "Album", "Artist".
     */
    fun guess(fileName: String, folder: Folder?, parentOfFolder: Folder?): Guess {
        var stem = fileName.substringBeforeLast('.', fileName).trim().replace('_', ' ')
        var trackNo = 0
        var discNo = 0
        leadingNumber.find(stem)?.let { m ->
            val rest = m.groupValues[4].trim()
            // A name that is only a number ("1999.mp3") keeps the number as its title.
            if (rest.isNotEmpty() && rest.any { it.isLetter() }) {
                if (m.groupValues[1].isNotEmpty()) {
                    discNo = m.groupValues[1].toInt()
                    trackNo = m.groupValues[2].toInt()
                } else {
                    trackNo = m.groupValues[3].toInt()
                }
                stem = rest
            }
        }
        var artist = parentOfFolder?.name?.trim().orEmpty()
        val album = folder?.name?.let { cleanAlbum(it, artist).first }.orEmpty()
        if (folder != null) discNo = discNo.takeIf { it > 0 } ?: cleanAlbum(folder.name, artist).second
        var title = stem
        // Loose files named "Artist - Song" give their artist when the folders don't.
        if (artist.isEmpty() && " - " in stem) {
            val bits = stem.split(" - ", limit = 2)
            if (bits[0].isNotBlank() && bits[1].isNotBlank() && !bits[0].trim().equals(album, ignoreCase = true)) {
                artist = bits[0].trim()
                title = bits[1].trim()
            }
        }
        return Guess(
            title = title.ifBlank { fileName },
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            album = album.ifBlank { UNKNOWN_ALBUM },
            trackNo = trackNo,
            discNo = discNo,
        )
    }

    data class Guess(val title: String, val artist: String, val album: String, val trackNo: Int, val discNo: Int)

    /** Reads "3", "3/12" or "03 of 12" as 3. */
    fun number(text: String?): Int = text?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0

    /** Reads "2004", "2004-05-01" or "2004/05" as 2004. Zero when it isn't a plausible year. */
    fun year(text: String?): Int {
        val y = Regex("""(1[89]\d\d|20\d\d)""").find(text.orEmpty())?.value?.toIntOrNull() ?: 0
        return y
    }

    /**
     * A song's year from what the phone reads in the file: its year, else its date. An M4A (or MP4) with no date in it
     * reads as 1 January 1904, the day those files count from, so that date means none. Taken as a year, it then went
     * into the file at the next fix.
     */
    fun fileYear(yearText: String?, dateText: String?): Int {
        val y = year(yearText)
        if (y > 0 && y != NO_DATE_YEAR) return y
        return dateText?.takeUnless { it.startsWith(NO_DATE_YEAR.toString()) }?.let { year(it) } ?: 0
    }

    /**
     * The year an M4A's empty date reads as. No song in a music library is from it, so it is taken as none everywhere.
     */
    const val NO_DATE_YEAR = 1904

    /**
     * The name an artist or album is grouped and sorted by: case, accents, curly quotes, leading punctuation and a
     * leading "The" set aside.
     */
    fun sortName(name: String): String = sortCache.getOrPut(name) { makeSortName(name) }

    /** Sort names are worked out once per name: sorting thousands of songs asks for each many times. */
    private val sortCache = ConcurrentHashMap<String, String>()

    private fun makeSortName(name: String): String {
        val plain =
            Normalizer.normalize(name, Normalizer.Form.NFD)
                .replace(Regex("""\p{M}"""), "")
                .replace('\u2019', '\'')
                .replace('\u2018', '\'')
                .lowercase(Locale.ROOT)
                .trim()
        return plain.trimStart { !it.isLetterOrDigit() }.removePrefix("the ").trim()
    }

    private val discMark = Regex("""[\[(\-\s]*\b(?:disc|disk|cd)\s*(\d{1,2})\b\s*[\])]?""", RegexOption.IGNORE_CASE)

    /**
     * Tidies an album name taken from a folder or a tag: "1 - Garth Brooks - Ropin' the Wind [Disc 2] (1991)" becomes
     * "Ropin' the Wind", disc 2. Gives back the tidy name and the disc number (0 when none).
     */
    fun cleanAlbum(raw: String, artist: String): Pair<String, Int> {
        var t = raw.replace('_', ' ').trim()
        var disc = 0
        discMark.find(t)?.let {
            disc = it.groupValues[1].toInt()
            t = t.removeRange(it.range)
        }
        t = t.replace(Regex("""^\s*\d{1,3}\s*[-.)]\s+"""), "")
        if (artist.isNotBlank() && artist != UNKNOWN_ARTIST) {
            t = t.replace(Regex("^\\s*" + Regex.escape(artist) + "\\s*[-\u2013:]\\s*", RegexOption.IGNORE_CASE), "")
        }
        t = t.replace(Regex("""\s*[\[(](?:19|20)\d\d[\])]\s*$"""), "")
        // Words about the edition, not the album's name.
        t =
            t.replace(editionPart, "")
                .replace(Regex("""\s+-\s+(?:single|ep)\s*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+remaster(?:ed)?(?:\s+(?:19|20)\d\d)?\s*$""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""^(?:19|20)\d\d\s*-\s+"""), "")
        t = t.trim().trimStart('-', '+', '_', '.', '~', '*', ' ').trimEnd('-', '+', '_', '~', '*', ' ')
        t = t.replace(Regex("""\s{2,}"""), " ").trim()
        return t.ifBlank { raw.trim() } to disc
    }

    /** A part in brackets that only says which edition it is: remastered, deluxe, expanded, bonus tracks, a single. */
    private val editionPart =
        Regex(
            """\s*[\[(][^\])]*\b(?:remaster(?:ed)?|deluxe|expanded|edition|bonus|single|anniversary|special|legacy|reissue)\b[^\])]*[\])]""",
            RegexOption.IGNORE_CASE,
        )

    /** An artist without anyone featured ("Jay-Z feat. Alicia Keys" is "jay-z"), for telling artists apart. */
    fun mainArtist(artist: String): String =
        sortName(artist).split(Regex(""" (?:feat\.?|ft\.?|featuring|with|&|and|x|vs\.?) |, """)).first().trim()

    /**
     * Songs that sit on a compilation, though each is in a folder of its own (so they don't group as one album of mixed
     * artists): an album name shared by 3 or more artists, where an artist has only one or two songs under it. An
     * artist with more songs under the name ("Greatest Hits" by Queen) keeps them as their own album.
     */
    fun compilationSongs(tracks: List<Track>): Set<String> {
        val out = HashSet<String>()
        for ((title, list) in tracks.groupBy { matchName(it.album) }) {
            if (title.isEmpty() || title == matchName(UNKNOWN_ALBUM)) continue
            val byArtist = list.groupBy { mainArtist(it.artist) }
            if (byArtist.size < 3) continue
            for ((_, songs) in byArtist) if (songs.size <= 2) songs.forEach { out += it.id }
        }
        return out
    }

    /**
     * A disc number as files hold it, from what is typed: "side 2" or "2" is 2, "side B" or "B" is 2 (A is 1). Anything
     * else is kept as typed.
     */
    fun discNumber(typed: String): String {
        val t = typed.trim().lowercase().removePrefix("side").removePrefix("disc").removePrefix("cd").trim()
        t.toIntOrNull()?.let {
            return it.toString()
        }
        if (t.length == 1 && t[0] in 'a'..'z') return (t[0] - 'a' + 1).toString()
        return typed.trim()
    }

    /** An album's name without a shop's " - Single" or " - EP" on the end. */
    fun withoutSingleMark(name: String): String =
        name.replace(Regex("""\s*[-–]\s*(single|ep)\.?\s*$""", RegexOption.IGNORE_CASE), "").trim().ifBlank { name }

    /** A name without a "(From the Soundtrack Album of...)" or "[from the film...]" part. */
    fun withoutFrom(name: String): String =
        name
            .replace(Regex("""\s*[\[(]\s*from\b[^\])]*[\])]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { name }

    /**
     * A name without its "remastered" part, in brackets or after a dash, with a year or without one. The rest is kept
     * as it is.
     */
    fun withoutRemaster(name: String): String =
        name
            .replace(Regex("\\s*[\\[(][^\\])]*remaster[^\\])]*[\\])]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+[-–]\\s+[^-–]*remaster[^-–]*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { name }

    /**
     * A song name without anything in brackets: "Take My Breath Away (Love Theme From Top Gun)" is "Take My Breath
     * Away".
     */
    fun withoutBrackets(title: String): String =
        title.replace(Regex("""\s*[\[(][^\])]*[\])]"""), " ").replace(Regex("\\s+"), " ").trim().ifBlank { title }

    /**
     * A song off a greatest hits or compilation that the catalogue has no album or single for, filed as a single of its
     * own: the song's name (without the bracketed part) as the album, its own artist as the album artist. A song whose
     * album changes is fixed again, so the compilation's name and cover come out of the file.
     */
    fun asOwnSingle(t: Track): Track {
        val title = withoutBrackets(t.title)
        val artist = t.artist.ifBlank { UNKNOWN_ARTIST }
        val same = title == t.album && artist == t.albumArtist
        return t.copy(
            album = title,
            albumArtist = artist,
            trackNo = 1,
            discNo = 0,
            checked = true,
            fixed = t.fixed && same,
        )
    }

    /**
     * An album's key: its artist and name with the punctuation left out, so "A Mother's Son" and "A Mothers Son" by the
     * same artist are one album. "&" counts as "and".
     */
    fun albumKey(artist: String, album: String): String = matchName(artist) + "\u0001" + matchName(album)

    /**
     * An album's name as two versions of one album are told to be the same: [matchName] without a part in brackets, or
     * after a dash or colon, that only says it is from a film or which edition it is: "More Music from Braveheart
     * (Soundtrack from the Motion Picture)" is "more music from braveheart". A part naming a volume, part or disc is
     * kept, so Vol. 1 and Vol. 2 stay two albums.
     */
    fun albumBase(name: String): String =
        baseCache.getOrPut(name) {
            fun aboutOnly(part: String) = filmOrEdition.containsMatchIn(part) && !volumeOrPart.containsMatchIn(part)
            val t =
                name
                    .replace(Regex("""\s*[\[(]([^\])]*)[\])]""")) { m ->
                        if (aboutOnly(m.groupValues[1])) " " else m.value
                    }
                    .replace(Regex("""(?:\s*:|\s+[-–])\s+([^-–:]*)$""")) { m ->
                        if (aboutOnly(m.groupValues[1])) "" else m.value
                    }
            matchName(t.ifBlank { name })
        }

    private val baseCache = ConcurrentHashMap<String, String>()
    private val filmOrEdition =
        Regex(
            """\b(?:soundtrack|motion picture|original|score|music from|from the|film|movie|ost|deluxe|edition|remaster(?:ed)?|expanded|anniversary|bonus|special|version|complete)\b""",
            RegexOption.IGNORE_CASE,
        )
    private val volumeOrPart = Regex("""\b(?:vol|volume|part|pt|disc|cd|chapter|act|\d+)\b""", RegexOption.IGNORE_CASE)

    /**
     * Each artist named in an album's artist ("Mel Gibson, Catherine McCormack & James Horner" is three), as matched.
     */
    private fun artistNames(artist: String): Set<String> =
        artistCache.getOrPut(artist) {
            sortName(artist)
                .split(artistSplit)
                .map { squash(it.trim()) }
                .filter { it.isNotEmpty() && it != matchName(UNKNOWN_ARTIST) && it != "various artists" }
                .toSet()
        }

    // Worked out once per name: checked again for thousands of songs, it would hold the phone's screen up.
    private val artistCache = ConcurrentHashMap<String, Set<String>>()
    private val artistSplit = Regex(""" (?:feat\.?|ft\.?|featuring|with|&|and|x|vs\.?) |\s*[,;/]\s*""")

    /**
     * Albums that look like one album held under slightly different names (see [albumBase]) and share an artist ("James
     * Horner", and "Mel Gibson, Catherine McCormack, London Symphony Orchestra & James Horner"). Each set has the one
     * with the most songs first. The artists are the album's and its songs', so an album shown as "Various artists"
     * joins the others too.
     */
    fun lookAlikes(albums: List<Album>): List<List<Album>> {
        // Each album's artists worked out once for the whole check.
        val artistsOf = HashMap<String, Set<String>>()
        fun everyArtist(al: Album): Set<String> =
            artistsOf.getOrPut(al.key) {
                val all = HashSet(artistNames(al.artist))
                for (t in al.tracks) {
                    all += artistNames(t.artist)
                    all += artistNames(t.albumArtist)
                }
                all
            }
        val out = ArrayList<List<Album>>()
        for ((base, list) in albums.groupBy { albumBase(it.title) }) {
            if (list.size < 2 || base.isEmpty() || base == matchName(UNKNOWN_ALBUM)) continue
            val left = list.toMutableList()
            while (left.isNotEmpty()) {
                val first = left.removeAt(0)
                val names = everyArtist(first).toMutableSet()
                val group = mutableListOf(first)
                var grew = true
                while (grew) {
                    grew = false
                    val each = left.iterator()
                    while (each.hasNext()) {
                        val a = each.next()
                        val n = everyArtist(a)
                        if (n.any { it in names }) {
                            group += a
                            names += n
                            each.remove()
                            grew = true
                        }
                    }
                }
                if (group.size > 1) out += group.sortedByDescending { it.tracks.size }
            }
        }
        // Songs off an album you have that were filed as singles of their own: an album of one or two songs, in the
        // same Drive folder as an album of three or more, sharing an artist with its songs, joins that album's set.
        // Only a folder with that one album in it counts: a folder holding many albums says nothing about which a song
        // is from.
        val sets = out.map { it.toMutableList() }.toMutableList()
        val taken = sets.flatten().map { it.key }.toMutableSet()
        val bigInFolder = HashMap<String, MutableList<Album>>()
        for (al in albums) {
            if (al.tracks.size < 3) continue
            for (f in al.tracks.mapNotNull { it.folderId }.toSet()) bigInFolder.getOrPut(f) { mutableListOf() }.add(al)
        }
        for (small in albums) {
            if (small.tracks.size > 2 || small.key in taken) continue
            val names = everyArtist(small)
            if (names.isEmpty()) continue
            val home =
                small.tracks
                    .mapNotNull { it.folderId }
                    .mapNotNull { f -> bigInFolder[f]?.singleOrNull() }
                    .distinct()
                    .firstOrNull { it.key != small.key && everyArtist(it).any { n -> n in names } } ?: continue
            var set = sets.firstOrNull { g -> g.any { it.key == home.key } }
            if (set == null) {
                set = mutableListOf(home)
                sets.add(set)
                taken.add(home.key)
            }
            set.add(small)
            taken += small.key
        }
        return sets.map { g -> g.sortedByDescending { it.tracks.size } }
    }

    /** A name as albums are told apart: [sortName] with no punctuation, "&" as "and", one space between words. */
    fun matchName(name: String): String = matchCache.getOrPut(name) { squash(sortName(name)) }

    /** Worked out once per name, like [sortName]: sorting the library asked for it thousands of times each time. */
    private val matchCache = ConcurrentHashMap<String, String>()

    /** [matchName] from a name already put through [sortName]: kept libraries' keys are brought up to date with it. */
    fun squash(sorted: String): String =
        sorted
            .replace("&", " and ")
            .replace(Regex("""[^\p{L}\p{N} ]+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifEmpty { sorted }

    /** An album key from before (punctuation kept) as it is now. Other keys are left as they are. */
    fun newKey(old: String): String {
        val parts = old.split('\u0001')
        return if (parts.size == 2) squash(parts[0]) + "\u0001" + squash(parts[1]) else old
    }

    /** The artist an album belongs to: the album artist when the songs name one. */
    fun albumArtistOf(t: Track): String = t.albumArtist.ifBlank { t.artist }.ifBlank { UNKNOWN_ARTIST }

    /** The songs grouped into albums, each album's songs in disc and track order. Albums in name order. */
    fun albums(tracks: List<Track>): List<Album> {
        // Songs in one folder with one album name are one album, even if their artists differ
        // (a compilation without an album artist).
        val byFolderAlbum = tracks.groupBy { (it.folderId ?: "") + "\u0001" + matchName(it.album) }
        val groups = mutableMapOf<String, MutableList<Track>>()
        for ((_, list) in byFolderAlbum) {
            val artists = list.map { matchName(albumArtistOf(it)) }.distinct()
            val artist = if (artists.size == 1) albumArtistOf(list.first()) else "Various artists"
            val key = albumKey(artist, list.first().album)
            groups.getOrPut(key) { mutableListOf() }.addAll(list)
        }
        return groups
            .map { (key, list) ->
                val first = list.first()
                val artists = list.map { matchName(albumArtistOf(it)) }.distinct()
                val artist = if (artists.size == 1) albumArtistOf(first) else "Various artists"
                Album(
                    key = key,
                    title = first.album,
                    artist = artist,
                    year = list.map { it.year }.filter { it > 0 }.minOrNull() ?: 0,
                    tracks =
                        list.sortedWith(
                            compareBy<Track>(
                                { it.discNo },
                                { if (it.trackNo == 0) Int.MAX_VALUE else it.trackNo },
                                { sortName(it.title) },
                            )
                        ),
                )
            }
            .sortedWith(compareBy({ it.title == UNKNOWN_ALBUM }, { sortName(it.title) }, { sortName(it.artist) }))
    }

    /** Artists with their albums, in name order. */
    fun artists(albums: List<Album>): List<Artist> =
        albums
            .groupBy { matchName(it.artist) }
            .map { (_, list) ->
                Artist(
                    list.first().artist,
                    list.sortedWith(compareBy({ it.year == 0 }, { it.year }, { sortName(it.title) })),
                    list.sumOf { it.tracks.size },
                )
            }
            .sortedWith(compareBy({ it.name == UNKNOWN_ARTIST }, { sortName(it.name) }))

    /** Every song in title order. */
    fun songs(tracks: List<Track>): List<Track> =
        tracks.sortedWith(compareBy({ sortName(it.title) }, { sortName(it.artist) }))

    /** Songs, albums and artists whose names hold every word typed. */
    fun search(query: String, tracks: List<Track>, albums: List<Album>, artists: List<Artist>): Results {
        val words = sortName(query).split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return Results(emptyList(), emptyList(), emptyList())
        fun hit(vararg text: String): Boolean {
            val all = text.joinToString(" ") { sortName(it) }
            return words.all { it in all }
        }
        return Results(
            artists = artists.filter { hit(it.name) }.take(20),
            albums = albums.filter { hit(it.title, it.artist) }.take(40),
            songs = songs(tracks.filter { hit(it.title, it.artist, it.album) }).take(200),
        )
    }

    data class Results(val artists: List<Artist>, val albums: List<Album>, val songs: List<Track>)

    /**
     * Whether every word of [query] is in [text], the way the music search matches (for searching everything else too).
     */
    fun matches(query: String, vararg text: String): Boolean {
        val words = sortName(query).split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val all = text.joinToString(" ") { sortName(it) }
        return words.all { it in all }
    }

    /** "3:42" or "1:02:05". */
    fun clock(ms: Long): String {
        if (ms <= 0) return "0:00"
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.ROOT, "%d:%02d", m, sec)
    }

    /**
     * Brings a fresh listing from the Drive together with what was known before: songs already read keep their details
     * unless the file has changed, new songs get a first guess, and songs gone from the Drive are dropped.
     */
    fun merge(
        old: LibraryData,
        files: List<Drive.FileInfo>,
        folders: List<Folder>,
        folderCovers: Map<String, String>,
        now: Long,
    ): LibraryData {
        val known = old.tracks.associateBy { it.id }
        val folderById = folders.associateBy { it.id }
        val tracks =
            files
                .filter { isMusic(it.name, it.mime) }
                .map { f ->
                    val before = known[f.id]
                    if (before != null && before.tagged && before.modified == f.modified && before.size == f.size) {
                        before
                    } else {
                        val folder = f.parent?.let { folderById[it] }
                        val parent = folder?.parent?.let { folderById[it] }
                        val g = guess(f.name, folder, parent)
                        Track(
                            id = f.id,
                            fileName = f.name,
                            mime = f.mime,
                            size = f.size,
                            folderId = f.parent,
                            modified = f.modified,
                            title = g.title,
                            artist = g.artist,
                            album = g.album,
                            albumArtist = "",
                            trackNo = g.trackNo,
                            discNo = g.discNo,
                            year = 0,
                            durationMs = 0,
                            genre = "",
                            tagged = false,
                            // Settled by hand stays settled when the file changes (its details are read again, nothing
                            // flagged).
                            settled = before?.settled == true,
                            named = before?.settled == true,
                        )
                    }
                }
        return old.copy(tracks = tracks, folders = folders, folderCovers = folderCovers, scannedAt = now)
    }

    private val gson = Gson()

    fun save(file: File, data: LibraryData) {
        val part = File(file.path + ".part")
        part.writeText(gson.toJson(data))
        if (!part.renameTo(file)) {
            file.delete()
            part.renameTo(file)
        }
    }

    fun load(file: File): LibraryData =
        runCatching { gson.fromJson(file.readText(), LibraryData::class.java) }.getOrNull()?.let { fixNulls(it) }
            ?: LibraryData()

    /** Gson can leave a missing list or text empty as null; put them back as empty. */
    private fun fixNulls(d: LibraryData): LibraryData {
        // A file from an older version leaves these out, whatever their type says.
        @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
        val tracks =
            (d.tracks ?: emptyList())
                .filter { it != null && it.id != null }
                .map { t ->
                    @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS")
                    t.copy(
                            fileName = t.fileName ?: "",
                            mime = t.mime ?: "",
                            modified = t.modified ?: "",
                            title = t.title ?: (t.fileName ?: ""),
                            artist = t.artist ?: UNKNOWN_ARTIST,
                            album = t.album ?: UNKNOWN_ALBUM,
                            albumArtist = t.albumArtist ?: "",
                            genre = t.genre ?: "",
                        )
                        .let { c ->
                            // 1904 is an M4A's empty date, not a year (see fileYear): taken out, and the file fixed
                            // again so it goes from the file too (the fix writes a year only when there is one).
                            if (c.year == NO_DATE_YEAR) c.copy(year = 0, fixed = false) else c
                        }
                        .let { c ->
                            // "Remastered" out of names KueSounds found; written again at the next fix.
                            if (c.settled) c
                            else {
                                val title = withoutRemaster(c.title)
                                val album = withoutRemaster(c.album)
                                if (title == c.title && album == c.album) c
                                else c.copy(title = title, album = album, fixed = false)
                            }
                        }
                }
        // Every kept part carried over.
        @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
        return d.copy(
            tracks = tracks,
            folders = d.folders ?: emptyList(),
            art = d.art ?: emptyMap(),
            folderCovers = d.folderCovers ?: emptyMap(),
            releases = d.releases ?: emptyMap(),
            catalogueCovers = d.catalogueCovers ?: emptySet(),
            keptBare = d.keptBare ?: emptySet(),
            notSame = d.notSame ?: emptySet(),
            betterSeen = d.betterSeen ?: emptySet(),
            lowDone = d.lowDone ?: emptySet(),
            singleTitles = d.singleTitles ?: emptyMap(),
            singleArt = d.singleArt ?: emptyMap(),
            collections = d.collections ?: emptySet(),
            ownSingles = d.ownSingles ?: emptySet(),
            fixFailures = d.fixFailures ?: emptyMap(),
            fixProblems = d.fixProblems ?: emptyMap(),
            soundChecked = d.soundChecked ?: emptySet(),
            facts = d.facts ?: emptyMap(),
            soundMatched = d.soundMatched ?: emptySet(),
            artistPictures = d.artistPictures ?: emptyMap(),
            fixFailedAt = d.fixFailedAt ?: emptyMap(),
            artistSwept = d.artistSwept ?: emptySet(),
            coverTried = d.coverTried ?: emptySet(),
            kindFromWeb = d.kindFromWeb ?: emptySet(),
            kindWritten = d.kindWritten ?: emptySet(),
            kindTried = d.kindTried ?: emptySet(),
            reviewed = d.reviewed ?: emptySet(),
            aiWritten = d.aiWritten ?: emptySet(),
            onlyReleases = d.onlyReleases ?: emptySet(),
            betterHomes =
                (d.betterHomes ?: emptyMap())
                    .filter { (k, v) -> k != null && v != null && v.album != null && v.cover != null }
                    .mapValues { (_, v) ->
                        v.copy(
                            albumArtist = v.albumArtist ?: "",
                            from = v.from ?: "",
                            year = v.year ?: "",
                            genre = v.genre ?: "",
                            composer = v.composer ?: "",
                        )
                    },
        )
    }

    /** The folders inside [parent] (null: the top of the Drive), in name order. */
    fun foldersIn(parent: String?, folders: List<Folder>, tracks: List<Track>): List<Folder> {
        val ids = folders.map { it.id }.toSet()
        // Only folders with music somewhere below them are shown.
        val withMusic = mutableSetOf<String>()
        val byId = folders.associateBy { it.id }
        for (t in tracks) {
            var at = t.folderId
            var guard = 0
            while (at != null && at in byId && guard++ < 64) {
                if (!withMusic.add(at)) break
                at = byId[at]?.parent
            }
        }
        return folders
            .filter { f ->
                f.id in withMusic && (if (parent == null) f.parent == null || f.parent !in ids else f.parent == parent)
            }
            .sortedBy { sortName(it.name) }
    }

    /** The songs directly in [folder] (null: loose at the top of the Drive), in track then name order. */
    fun songsIn(folder: String?, folders: List<Folder>, tracks: List<Track>): List<Track> {
        val ids = folders.map { it.id }.toSet()
        return tracks
            .filter { if (folder == null) it.folderId == null || it.folderId !in ids else it.folderId == folder }
            .sortedWith(
                compareBy(
                    { it.discNo },
                    { if (it.trackNo == 0) Int.MAX_VALUE else it.trackNo },
                    { sortName(it.fileName) },
                )
            )
    }
}
