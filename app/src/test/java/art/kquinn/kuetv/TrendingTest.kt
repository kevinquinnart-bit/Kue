// v2026.12.31
package art.kquinn.kuetv

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The banner of what is new on Home: TVmaze's lists read, the best known chosen, and the banner shown on a TV. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class TrendingTest {
    @get:Rule val rule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 31)

    private fun show(id: Int, name: String, on: String, weight: Int, type: String = "Scripted", language: String = "English") =
        """"id":$id,"name":"$name","type":"$type","language":"$language","weight":$weight,"summary":"<p>About <b>$name</b>.</p>",""" +
            """"officialSite":"https://www.netflix.com/title/$id","image":{"original":"https://static.tvmaze.com/$id.jpg"},$on"""

    private fun part(season: Int, number: Int?, day: String, show: String, inside: Boolean = false) =
        """{"season":$season,"number":$number,"airdate":"$day",""" +
            (if (inside) """"_embedded":{"show":{$show}}}""" else """"show":{$show}}""")

    private val netflix = """"webChannel":{"name":"Netflix"},"network":null"""
    private val bbcOne = """"webChannel":null,"network":{"name":"BBC One"}"""

    @Test
    fun theBestKnownOfEachServiceComeFirst() {
        val days =
            listOf(
                "[" +
                    listOf(
                            part(5, 3, "2026-12-30", show(1, "Known Well", netflix, 95), true),
                            part(1, 1, "2026-12-29", show(2, "Brand New", netflix, 90), true),
                            part(1, 2, "2026-12-29", show(2, "Brand New", netflix, 90), true),
                            part(3, 9, "2026-12-30", show(3, "Ring Fighting", netflix, 99, "Sports"), true),
                            part(1, 4, "2026-12-30", show(4, "Von Weit Her", netflix, 96, language = "German"), true),
                        )
                        .joinToString(",") +
                    "]",
                "[" +
                    listOf(
                            part(2026, 1, "2026-12-31", show(5, "Every Week", bbcOne, 80)),
                            part(1, 1, "2026-12-31", show(6, "The Evening News", bbcOne, 99, "News")),
                            part(1, 1, "2026-12-31", show(7, "Elsewhere", """"network":{"name":"Quest"}""", 99)),
                        )
                        .joinToString(",") +
                    "]",
                "",
            )
        val found = Trending.pick(days, today)
        assertEquals(setOf("Netflix", "BBC iPlayer"), found.keys)
        assertEquals(
            listOf("Brand New|New series", "Known Well|New episode", "Von Weit Her|New episode", "Ring Fighting|New episode"),
            found.getValue("Netflix").map { it.title + "|" + it.what },
        )
        assertEquals("About Brand New.", found.getValue("Netflix")[0].about)
        assertEquals("https://www.netflix.com/title/2", found.getValue("Netflix")[0].link)
        assertEquals("a season named by the year is not new", listOf("New episode"), found.getValue("BBC iPlayer").map { it.what })
    }

    @Test
    fun whatIsNewIsSaid() {
        assertEquals("New series", Trending.whatIsNew(setOf(1 to 1, 1 to 2)))
        assertEquals("New season", Trending.whatIsNew(setOf(4 to 1)))
        assertEquals("New episodes", Trending.whatIsNew(setOf(4 to 2, 4 to 3)))
        assertEquals("New episode", Trending.whatIsNew(setOf(2026 to 1)))
    }

    @Test
    fun aWidePictureTheSizeOfATvIsChosen() {
        fun p(type: String, main: Boolean, w: Int, h: Int, url: String) =
            """{"type":"$type","main":$main,"resolutions":{"original":{"url":"$url","width":$w,"height":$h}}}"""
        val text =
            "[" +
                listOf(
                        p("poster", true, 680, 1000, "poster"),
                        p("background", false, 3840, 2160, "huge"),
                        p("background", false, 1920, 1080, "tv"),
                        p("background", false, 640, 360, "small"),
                        p("background", false, 1500, 500, "strip"),
                    )
                    .joinToString(",") +
                "]"
        assertEquals("tv", Maze.widest(text))
        assertEquals("", Maze.widest("[" + p("poster", true, 680, 1000, "poster") + "]"))
        assertEquals("", Maze.widest(""))
    }

    private fun slide(service: String, title: String) =
        Trending.Slide(service, title, "New series", "What it is about.", "", "", "https://x")

    @Test
    fun theServicesTakeTurns() {
        val each = listOf(listOf(slide("A", "a1"), slide("A", "a2")), emptyList(), listOf(slide("B", "b1")))
        assertEquals(listOf("a1", "b1", "a2"), Trending.inTurn(each).map { it.title })
    }

    @Test
    fun whatIsKeptComesBackTheSame() {
        val kept = Trending.Kept(5L, listOf(slide("Netflix", "One")), mapOf(7 to "https://p", 8 to ""))
        val back = Trending.parseKept(Trending.keep(kept))
        assertEquals(kept.slides, back.slides)
        assertEquals(kept.pictures, back.pictures)
        assertEquals(5L, back.at)
    }

    @Test
    fun theBannerIsAcrossTheTopOfHome() {
        Trending.setForChecks(listOf(slide("Netflix", "A Show")))
        val library =
            Library(
                listOf(Category("1", "UK")),
                listOf(Channel("10", "BBC One", "", "1", "http://tv/10.ts", 0)),
                emptyList(),
                emptyList(),
            )
        rule.setContent { HomeForChecks(library, Favourites(RuntimeEnvironment.getApplication())) }
        rule.waitForIdle()
        val shown: (String) -> Boolean = {
            rule.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(shown("A Show") && shown("New series · Netflix") && shown("What it is about."))
        Trending.setForChecks(emptyList())
    }
}
