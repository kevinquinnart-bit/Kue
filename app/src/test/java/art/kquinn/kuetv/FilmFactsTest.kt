// v2026.12.31
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A film's facts read from Wikidata's answer, as Wikipedia's box has them. */
class FilmFactsTest {
    private fun row(film: String, k: String, v: String, ord: String? = null, unit: String? = null): String =
        "{\"film\":{\"value\":\"http://www.wikidata.org/entity/$film\"},\"k\":{\"value\":\"$k\"},\"v\":{\"value\":\"$v\"}" +
            (ord?.let { ",\"ord\":{\"value\":\"$it\"}" } ?: "") +
            (unit?.let { ",\"unit\":{\"value\":\"http://www.wikidata.org/entity/$it\"}" } ?: "") +
            "}"

    private val answer =
        "{\"results\":{\"bindings\":[" +
            listOf(
                    row("Q9", "type", "http://www.wikidata.org/entity/Q7725634"),
                    row("Q9", "dir", "Someone Else"),
                    row("Q1", "type", "http://www.wikidata.org/entity/Q11424"),
                    row("Q1", "dir", "John Hamburg"),
                    row("Q1", "cast", "Ariana Grande", "9"),
                    row("Q1", "cast", "Robert De Niro", "1"),
                    row("Q1", "cast", "Ben Stiller", "2"),
                    row("Q1", "rel", "2026-11-25T00:00:00Z"),
                    row("Q1", "rel", "2026-11-11T00:00:00Z"),
                    row("Q1", "len", "105"),
                    row("Q1", "bud", "90000000", unit = "Q4917"),
                    row("Q1", "box", "50000000", unit = "Q4917"),
                    row("Q1", "box", "116800000", unit = "Q4917"),
                    row("Q1", "cou", "United States of America"),
                )
                .joinToString(",") +
            "]}}"

    @Test
    fun theFilmAndItsFactsInWikipediasOrder() {
        val facts = FilmFacts.pick(answer, 2026).facts
        assertEquals(
            listOf("Directed by", "Starring", "Released", "Running time", "Country", "Budget", "Box office"),
            facts.map { it.label },
        )
        assertEquals("John Hamburg", facts[0].value)
        assertEquals("Robert De Niro, Ben Stiller, Ariana Grande", facts[1].value)
        assertEquals("11 November 2026", facts[2].value)
        assertEquals("1 h 45 min", facts[3].value)
        assertEquals("$90 million", facts[5].value)
        assertEquals("$116.8 million", facts[6].value)
    }

    @Test
    fun theWrongYearIsNotTaken() {
        // Only one film in the answer, from 2026: asked for 1990, the first film is still given.
        assertTrue(FilmFacts.pick(answer, 1990).facts.isNotEmpty())
        assertEquals(
            emptyList<FilmFacts.Fact>(),
            FilmFacts.pick("{\"results\":{\"bindings\":[" + row("Q9", "type", "Q5") + "]}}", 0).facts,
        )
    }

    @Test
    fun moneyAndNames() {
        assertEquals("£1.2 billion", FilmFacts.money(1.2e9, "Q25224"))
        assertEquals("€850,000", FilmFacts.money(850000.0, "Q4916"))
        assertEquals("Focker In-Law", FilmFacts.cleanTitle("EN - Focker In-Law (2026) 4K"))
        assertEquals("2000", FilmFacts.day("2000-00-00T00:00:00Z")?.second)
    }
}

/** Review scores, one from each site: Rotten Tomatoes by its percentage, whichever comes first. */
class FilmReviewsTest {
    @Test
    fun oneScoreFromEachSite() {
        val rows =
            listOf(
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"type"},"v":{"value":"http://www.wikidata.org/entity/Q11424"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"rate"},"v":{"value":"Rotten Tomatoes|||7.2/10"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"rate"},"v":{"value":"Rotten Tomatoes|||85%"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"rate"},"v":{"value":"Metacritic|||70/100"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"cert"},"v":{"value":"12A"}}""",
            )
        val facts = FilmFacts.pick("{\"results\":{\"bindings\":[" + rows.joinToString(",") + "]}}", 0).facts
        assertEquals("Ratings", facts[0].label)
        assertEquals("Rotten Tomatoes 85% · Metacritic 70/100", facts[0].value)
        assertEquals("Certificate", facts[1].label)
    }
}

/** A series' facts, as Wikipedia's box for a series has them. */
class SeriesFactsTest {
    private fun row(k: String, v: String) =
        """{"film":{"value":"http://www.wikidata.org/entity/Q2"},"k":{"value":"$k"},"v":{"value":"$v"}}"""

    @Test
    fun seriesFactsInTheirOrder() {
        val rows =
            listOf(
                row("type", "http://www.wikidata.org/entity/Q5398426"),
                row("cre", "Vince Gilligan"),
                row("net", "AMC"),
                row("sea", "5"),
                row("eps", "62"),
                row("from", "2008-01-20T00:00:00Z"),
                row("to", "2013-09-29T00:00:00Z"),
            )
        val answer = "{\"results\":{\"bindings\":[" + rows.joinToString(",") + "]}}"
        val facts = FilmFacts.pick(answer, 2008, series = true).facts
        assertEquals(
            listOf("Created by", "Network", "Seasons", "Episodes", "First shown", "Last shown"),
            facts.map { it.label },
        )
        assertEquals("62", facts[3].value)
        assertEquals("29 September 2013", facts[5].value)
        // Asked as a film, a series isn't taken.
        assertEquals(emptyList<FilmFacts.Fact>(), FilmFacts.pick(answer, 2008).facts)
    }
}

/** Names in the facts open the person, with their photo; the IMDb number comes back for its rating. */
class FactsPeopleTest {
    @Test
    fun peopleWithPhotosAndTheImdbNumber() {
        val rows =
            listOf(
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"type"},"v":{"value":"http://www.wikidata.org/entity/Q11424"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"dir"},"v":{"value":"John Hamburg"},"x":{"value":"http://www.wikidata.org/entity/Q1340023"},"pic":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/John%20Hamburg.jpg"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"cast"},"v":{"value":"Ben Stiller"},"x":{"value":"http://www.wikidata.org/entity/Q147077"},"ord":{"value":"2"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"cast"},"v":{"value":"Robert De Niro"},"x":{"value":"http://www.wikidata.org/entity/Q36949"},"ord":{"value":"1"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"imdb"},"v":{"value":"tt1234567"}}""",
                """{"film":{"value":"http://www.wikidata.org/entity/Q1"},"k":{"value":"cou"},"v":{"value":"United States of America"},"x":{"value":"http://www.wikidata.org/entity/Q30"}}""",
            )
        val found = FilmFacts.pick("{\"results\":{\"bindings\":[" + rows.joinToString(",") + "]}}", 0)
        assertEquals("tt1234567", found.imdb)
        val dir = found.facts.first { it.label == "Directed by" }
        assertEquals("Q1340023", dir.people[0].id)
        assertTrue(dir.people[0].photo.endsWith("330px-John_Hamburg.jpg"))
        assertEquals(
            listOf("Robert De Niro", "Ben Stiller"),
            found.facts.first { it.label == "Starring" }.people.map { it.name },
        )
        assertTrue(found.facts.first { it.label == "Country" }.people.isEmpty())
    }
}
