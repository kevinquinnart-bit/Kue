// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** People found by surname alone, and their films picked by kind. */
class PeopleKindsTest {
    @Test
    fun wikidataKindsBecomePlainOnes() {
        assertEquals(listOf("Drama", "Comedy"), Credits.genreBuckets(listOf("comedy-drama")))
        assertEquals(listOf("Comedy", "Romance"), Credits.genreBuckets(listOf("romantic comedy")))
        assertEquals(
            listOf("Action", "Science fiction"),
            Credits.genreBuckets(listOf("science fiction film", "action film")),
        )
        assertEquals(listOf("War"), Credits.genreBuckets(listOf("war film")))
        assertEquals(listOf("Medical"), Credits.genreBuckets(listOf("Medical")))
        assertEquals(emptyList<String>(), Credits.genreBuckets(listOf("", " ")))
    }

    @Test
    fun comicBookIsntComedy() {
        assertFalse("Comedy" in Credits.genreBuckets(listOf("superhero film", "comic book film")))
    }

    @Test
    fun notComedyKeepsTheSeriousOnes() {
        assertTrue(Credits.fitsKind(listOf("Drama"), Credits.NOT_COMEDY))
        assertFalse(Credits.fitsKind(listOf("Drama", "Comedy"), Credits.NOT_COMEDY))
        assertFalse(Credits.fitsKind(emptyList(), Credits.NOT_COMEDY))
        assertTrue(Credits.fitsKind(emptyList(), null))
        assertTrue(Credits.fitsKind(listOf("Drama", "Comedy"), "Drama"))
    }

    @Test
    fun kindsCommonestFirstWithNotComedyAfter() {
        val kinds = Credits.kindsIn(listOf(listOf("Comedy"), listOf("Comedy", "Family"), listOf("Drama"), emptyList()))
        assertEquals(listOf("Comedy" to 2, "Family" to 1, "Drama" to 1, Credits.NOT_COMEDY to 1), kinds)
        assertEquals(listOf("Drama" to 1), Credits.kindsIn(listOf(listOf("Drama"))))
    }

    @Test
    fun filmsCarryTheirKinds() {
        val answer =
            """{"results":{"bindings":[
          {"role":{"value":"acted"},"imdb":{"value":"tt0120382"},"title":{"value":"The Truman Show"},"first":{"value":"1998-06-05T00:00:00Z"},"genres":{"value":"comedy-drama|science fiction film"}},
          {"role":{"value":"acted"},"imdb":{"value":"tt0109686"},"title":{"value":"Dumb and Dumber"},"genres":{"value":""}}
        ]}}"""
        val (acted, _) = Credits.parseFilms(answer)
        assertEquals(listOf("Drama", "Comedy", "Science fiction"), acted[0].genres)
        assertEquals(emptyList<String>(), acted[1].genres)
    }

    @Test
    fun wordSearchIdsInOrder() {
        val answer = """{"query":{"search":[{"title":"Q42574"},{"title":"Q102642"},{"title":"Property:P1"}]}}"""
        assertEquals(listOf("Q42574", "Q102642"), Credits.searchIds(answer))
    }

    @Test
    fun bothSearchesTakenInTurn() {
        assertEquals(listOf("A", "X", "B", "C"), Credits.takeInTurn(listOf("A", "B", "C"), listOf("X", "A")))
    }

    @Test
    fun surnameAloneFindsTheDirector() {
        val answer =
            """{"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q102642"},"label":{"value":"Cameron Diaz"},"about":{"value":"American actress"},"links":{"value":"80"}},
          {"item":{"value":"http://www.wikidata.org/entity/Q42574"},"label":{"value":"James Cameron"},"about":{"value":"Canadian filmmaker (born 1954)"},
            "pic":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/James%20Cameron.jpg"},"links":{"value":"120"}},
          {"item":{"value":"http://www.wikidata.org/entity/Q42574"},"label":{"value":"James Cameron"},"about":{"value":"Canadian filmmaker (born 1954)"},
            "pic":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/Other.jpg"}},
          {"item":{"value":"http://www.wikidata.org/entity/Q192"},"label":{"value":"David Cameron"},"about":{"value":"Prime Minister of the United Kingdom"}}
        ]}}"""
        val found = Credits.readPeople(answer, listOf("Q102642", "Q42574", "Q192"), "cameron")
        assertEquals(listOf("Cameron Diaz", "James Cameron"), found.map { it.name })
        assertTrue(found[1].photo.endsWith("330px-James_Cameron.jpg"))
        assertEquals(120, found[1].fame)
        // The better known first, both having Cameron as a whole word of their name.
        assertEquals(listOf("James Cameron", "Cameron Diaz"), Credits.rankPeople(found, "cameron").map { it.name })
    }

    @Test
    fun wholeNameBeatsFame() {
        val people =
            listOf(
                Credits.Person("Q1", "Tom Hanks", "American actor", "", 200),
                Credits.Person("Q2", "Tom Hankins", "British actor", "", 5),
                Credits.Person("Q3", "Colin Hanks", "American actor", "", 50),
            )
        assertEquals(
            listOf("Tom Hanks", "Colin Hanks", "Tom Hankins"),
            Credits.rankPeople(people, "tom hanks").map { it.name },
        )
        // Hankins is the closer whole-word fit for "tom hankins", however well known Tom Hanks is.
        assertEquals("Tom Hankins", Credits.rankPeople(people, "tom hankins").first().name)
        assertTrue(Credits.namesAll("James Cameron", "cameron"))
        assertFalse(Credits.namesAll("James Cameron", "camer"))
    }
}

/** A person's films first, then their kinds from a second answer. */
class FilmKindsLaterTest {
    @Test
    fun kindsReadByFilm() {
        val answer =
            """{"results":{"bindings":[
          {"film":{"value":"http://www.wikidata.org/entity/Q1"},"genres":{"value":"comedy film|romantic comedy"}},
          {"film":{"value":"http://www.wikidata.org/entity/Q2"},"genres":{"value":"drama film"}}
        ]}}"""
        val kinds = Credits.parseGenres(answer)
        assertEquals(listOf("Comedy", "Romance"), kinds["Q1"])
        assertEquals(listOf("Drama"), kinds["Q2"])
    }

    @Test
    fun filmsKeepTheirWikidataNumber() {
        val answer =
            """{"results":{"bindings":[
          {"role":{"value":"acted"},"film":{"value":"http://www.wikidata.org/entity/Q217010"},"imdb":{"value":"tt0212338"},"title":{"value":"Meet the Parents"}}
        ]}}"""
        assertEquals("Q217010", Credits.parseFilms(answer).first[0].item)
    }
}

/** Search's results put in order. */
class SearchSortTest {
    private val hits =
        listOf(
            "Meet the Parents" to "2000",
            "Focker In-Law" to "2026",
            "Untitled" to "",
            "Little Fockers" to "2010",
            "The Pacifier" to "2005",
        )

    private fun order(sort: String) = sortHits(hits, sort, { it.first }, { it.second }).map { it.first }

    @Test
    fun newestFirstNoYearLast() {
        assertEquals(
            listOf("Focker In-Law", "Little Fockers", "The Pacifier", "Meet the Parents", "Untitled"),
            order("Newest"),
        )
    }

    @Test
    fun oldestFirstNoYearLast() {
        assertEquals(
            listOf("Meet the Parents", "The Pacifier", "Little Fockers", "Focker In-Law", "Untitled"),
            order("Oldest"),
        )
    }

    @Test
    fun aToZWithoutThe() {
        assertEquals(
            listOf("Focker In-Law", "Little Fockers", "Meet the Parents", "The Pacifier", "Untitled"),
            order("A–Z"),
        )
    }

    @Test
    fun bestMatchAsFound() {
        assertEquals(hits.map { it.first }, order(SORT_BEST))
    }
}

/** Cam copies known by their names, and the place said when asking to carry on. */
class CamAndPlaceTest {
    @Test
    fun camCopies() {
        assertTrue(isCam("CAM Focker In-Law"))
        assertTrue(isCam("Focker In-Law (2026) HDCAM"))
        assertTrue(isCam("[CAMRip] Focker In-Law"))
        assertTrue(isCam("EN - CAM - Film"))
        assertFalse(isCam("Cam (2018)"))
        assertFalse(isCam("Camera Buff"))
        assertFalse(isCam("SCAMMER"))
        assertFalse(isCam("Focker In-Law (2026)"))
    }

    @Test
    fun placeSaid() {
        assertEquals("42 min", placeText(42 * 60_000L))
        assertEquals("1 h 05 min", placeText(65 * 60_000L))
    }
}
