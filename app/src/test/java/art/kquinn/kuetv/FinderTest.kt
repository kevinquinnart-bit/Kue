// v2027.1.1
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Searching by name: how it was typed makes no difference, the best comes first, and a slip is forgiven. */
class FinderTest {
    private fun library(
        films: List<String> = emptyList(),
        channels: List<String> = emptyList(),
        shows: List<Pair<String, String>> = emptyList(),
    ) =
        Library(
            listOf(Category("1", "All")),
            channels.mapIndexed { i, n -> Channel("c$i", n, "", "1", "http://tv.example/$i.ts", 0) },
            listOf(Category("2", "All")),
            films.mapIndexed { i, n -> Film("f$i", n, "", "2", "http://tv.example/f$i.mkv", year = yearInName(n)) },
            listOf(Category("3", "All")),
            shows.mapIndexed { i, (n, y) -> Show("s$i", n, "", "3", About(year = y)) },
        )

    private val films =
        listOf(
            "The Amazing Spider-Man (2012)",
            "EN - Spider-Man: No Way Home (2021)",
            "Spider-Man (2002)",
            "Amélie (2001)",
            "WALL·E (2008)",
            "The Shawshank Redemption (1994)",
            "Ocean's Eleven (2001)",
            "Rocky II (1979)",
            "Heathers (1988)",
            "Uptown Girls (2003)",
            "The Heat (2013)",
            "In the Heat of the Night (1967)",
            "4K-EN - Heat (1995) UHD",
            "Cheating Hearts (1993)",
            "Up (2009)",
            "Fast & Furious (2009)",
            "S.W.A.T. (2003)",
            "El Niño (2014)",
            "Friends with Money (2006)",
            "The Godfather (1972)",
            "The Godfather Part II (1974)",
            "Игла (1988)",
        )

    private fun films(typed: String, sort: String = SORT_BEST) =
        Finder.search(library(films), typed, sort).films.map { it.name }

    @Test
    fun theWayItIsTypedMakesNoDifference() {
        for ((typed, name) in
            listOf(
                "amelie" to "Amélie (2001)",
                "AMÉLIE" to "Amélie (2001)",
                "wall-e" to "WALL·E (2008)",
                "walle" to "WALL·E (2008)",
                "oceans eleven" to "Ocean's Eleven (2001)",
                "ocean's 11" to "Ocean's Eleven (2001)",
                "rocky 2" to "Rocky II (1979)",
                "fast and furious" to "Fast & Furious (2009)",
                "swat" to "S.W.A.T. (2003)",
                "el nino" to "El Niño (2014)",
                "redemption shawshank" to "The Shawshank Redemption (1994)",
                "игла" to "Игла (1988)",
            )) {
            val found = Finder.search(library(films), typed)
            assertEquals(typed, name, found.films.firstOrNull()?.name)
            assertFalse("$typed is not a slip", found.near)
        }
        for (typed in listOf("spiderman", "spider man", "Spider-Man", "SPIDERMAN")) assertEquals(
            typed,
            3,
            films(typed).size,
        )
    }

    @Test
    fun theBestComesFirst() {
        assertEquals("Spider-Man (2002)", films("spiderman")[0])
        assertEquals("EN - Spider-Man: No Way Home (2021)", films("spiderman")[1])
        assertEquals("The Godfather (1972)", films("godfather")[0])
        assertEquals("Up (2009)", films("up")[0])
        // Called that, then begins with it, then has it as a word, then has it inside one.
        assertEquals(
            listOf(
                "The Heat (2013)",
                "4K-EN - Heat (1995) UHD",
                "Heathers (1988)",
                "In the Heat of the Night (1967)",
                "Cheating Hearts (1993)",
            ),
            films("heat"),
        )
    }

    @Test
    fun aShortTitleIsNotLostAmongThousands() {
        val many = List(5_000) { "Heat Wave Number $it" } + "Heat (1995)"
        val found = Finder.search(library(many), "heat").films
        assertEquals(Finder.LIMIT, found.size)
        assertEquals("Heat (1995)", found[0].name)
    }

    @Test
    fun newestIsTheNewestOfAllThatIsFound() {
        val many = List(200) { "Star Story $it (" + (1900 + it / 2) + ")" } + "Star Dust (2026)"
        val found = Finder.search(library(many), "star", "Newest").films
        assertEquals("Star Dust (2026)", found[0].name)
        assertEquals("Star Story 0 (1900)", Finder.search(library(many), "star", "Oldest").films[0].name)
        assertEquals("Star Dust (2026)", Finder.search(library(many), "star", "A–Z").films[0].name)
        val shows = library(shows = listOf("Star One" to "1999", "Star Two" to "2020-", "Star Three" to ""))
        assertEquals(listOf("s1", "s0", "s2"), Finder.search(shows, "star", "Newest").shows.map { it.id })
    }

    @Test
    fun aSlipIsForgivenWhenNothingIsCalledThat() {
        for ((typed, name) in
            listOf(
                "shawshenk" to "The Shawshank Redemption (1994)",
                "the shawshenk redemtion" to "The Shawshank Redemption (1994)",
                "godfathr" to "The Godfather (1972)",
                "spidermna" to "Spider-Man (2002)",
                "freinds" to "Friends with Money (2006)",
                "shawsh enk" to null,
            )) {
            val found = Finder.search(library(films), typed)
            assertEquals(typed, name, found.films.firstOrNull()?.name)
            if (name != null) assertTrue(typed, found.near)
        }
        assertTrue("nothing like it", films("qwertyuiop").isEmpty())
        assertTrue("three letters are too few to guess from", films("hxt").isEmpty())
        // Typed rightly, a name near it isn't shown beside it.
        assertEquals(listOf("Heathers (1988)"), films("heathers"))
    }

    @Test
    fun channels() {
        val names =
            listOf(
                "UK: BBC One HD",
                "UK: BBC Two HD",
                "4 Seven",
                "UK | Sky Sports Main Event FHD",
                "ITV1 HD",
                "Channel 4",
                "SKY SPORTS ᶠ¹ ᴴᴰ",
            )
        val found: (String) -> List<String> = {
            Finder.search(library(channels = names), it).channels.map { c -> c.name }
        }
        assertEquals(listOf("UK: BBC One HD"), found("bbc1"))
        assertEquals(listOf("UK: BBC One HD"), found("bbc 1"))
        assertEquals(listOf("4 Seven"), found("4seven"))
        assertEquals(listOf("Channel 4"), found("channel four"))
        assertEquals(listOf("ITV1 HD"), found("itv 1"))
        assertEquals("UK | Sky Sports Main Event FHD", found("sky sports main evnt").first())
        assertEquals(listOf("SKY SPORTS ᶠ¹ ᴴᴰ"), found("sky sports f1"))
    }

    @Test
    fun aLongListIsSearchedQuickly() {
        val words = films.flatMap { it.split(' ') }
        val many = List(60_000) { i -> words[i % words.size] + " " + words[(i * 7) % words.size] + " " + i }
        val lib = library(many)
        lib.names
        for (typed in listOf("spiderman", "the heat", "shawshenk redemtion", "zxcvbnmasd")) {
            val from = System.nanoTime()
            Finder.search(lib, typed)
            println("SEARCH \"$typed\" in 60,000 names: " + (System.nanoTime() - from) / 1_000_000.0 + " ms")
        }
    }
}
