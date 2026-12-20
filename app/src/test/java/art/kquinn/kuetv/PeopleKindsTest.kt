package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** People found by surname alone, and their films picked by kind (Kevin, 20 December 2026). */
class PeopleKindsTest {
    @Test fun wikidataKindsBecomePlainOnes() {
        assertEquals(listOf("Drama", "Comedy"), Credits.genreBuckets(listOf("comedy-drama")))
        assertEquals(listOf("Comedy", "Romance"), Credits.genreBuckets(listOf("romantic comedy")))
        assertEquals(listOf("Action", "Science fiction"), Credits.genreBuckets(listOf("science fiction film", "action film")))
        assertEquals(listOf("War"), Credits.genreBuckets(listOf("war film")))
        assertEquals(listOf("Medical"), Credits.genreBuckets(listOf("Medical")))
        assertEquals(emptyList<String>(), Credits.genreBuckets(listOf("", " ")))
    }

    @Test fun comicBookIsntComedy() {
        assertFalse("Comedy" in Credits.genreBuckets(listOf("superhero film", "comic book film")))
    }

    @Test fun notComedyKeepsTheSeriousOnes() {
        assertTrue(Credits.fitsKind(listOf("Drama"), Credits.NOT_COMEDY))
        assertFalse(Credits.fitsKind(listOf("Drama", "Comedy"), Credits.NOT_COMEDY))
        assertFalse(Credits.fitsKind(emptyList(), Credits.NOT_COMEDY))
        assertTrue(Credits.fitsKind(emptyList(), null))
        assertTrue(Credits.fitsKind(listOf("Drama", "Comedy"), "Drama"))
    }

    @Test fun kindsCommonestFirstWithNotComedyAfter() {
        val kinds = Credits.kindsIn(listOf(listOf("Comedy"), listOf("Comedy", "Family"), listOf("Drama"), emptyList()))
        assertEquals(listOf("Comedy" to 2, "Family" to 1, "Drama" to 1, Credits.NOT_COMEDY to 1), kinds)
        assertEquals(listOf("Drama" to 1), Credits.kindsIn(listOf(listOf("Drama"))))
    }

    @Test fun filmsCarryTheirKinds() {
        val answer = """{"results":{"bindings":[
          {"role":{"value":"acted"},"imdb":{"value":"tt0120382"},"title":{"value":"The Truman Show"},"first":{"value":"1998-06-05T00:00:00Z"},"genres":{"value":"comedy-drama|science fiction film"}},
          {"role":{"value":"acted"},"imdb":{"value":"tt0109686"},"title":{"value":"Dumb and Dumber"},"genres":{"value":""}}
        ]}}"""
        val (acted, _) = Credits.parseFilms(answer)
        assertEquals(listOf("Drama", "Comedy", "Science fiction"), acted[0].genres)
        assertEquals(emptyList<String>(), acted[1].genres)
    }

    @Test fun wordSearchIdsInOrder() {
        val answer = """{"query":{"search":[{"title":"Q42574"},{"title":"Q102642"},{"title":"Property:P1"}]}}"""
        assertEquals(listOf("Q42574", "Q102642"), Credits.searchIds(answer))
    }

    @Test fun bothSearchesTakenInTurn() {
        assertEquals(listOf("A", "X", "B", "C"), Credits.takeInTurn(listOf("A", "B", "C"), listOf("X", "A")))
    }

    @Test fun surnameAloneFindsTheDirector() {
        val answer = """{"entities":{
          "Q102642":{"labels":{"en":{"value":"Cameron Diaz"}},"descriptions":{"en":{"value":"American actress"}},"claims":{}},
          "Q42574":{"labels":{"en":{"value":"James Cameron"}},"descriptions":{"en":{"value":"Canadian filmmaker (born 1954)"}},
            "claims":{"P18":[{"mainsnak":{"datavalue":{"value":"James Cameron.jpg"}}}]}},
          "Q192":{"labels":{"en":{"value":"David Cameron"}},"descriptions":{"en":{"value":"Prime Minister of the United Kingdom"}},"claims":{}}
        }}"""
        val found = Credits.readPeople(answer, listOf("Q102642", "Q42574", "Q192"), "cameron")
        assertEquals(listOf("Cameron Diaz", "James Cameron"), found.map { it.name })
        assertTrue(found[1].photo.endsWith("330px-James_Cameron.jpg"))
    }
}
