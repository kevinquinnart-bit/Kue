package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Search reaching into the streaming apps: JustWatch's answer read, and the apps on the TV matched to its services. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamingSearchTest {
    private val answer = """
        {"data":{"popularTitles":{"edges":[
          {"node":{"objectType":"SHOW","content":{"title":"Stranger Things","originalReleaseYear":2016,"posterUrl":"/poster/1/{profile}/st.{format}"},
            "offers":[
              {"monetizationType":"FLATRATE","standardWebURL":"https://www.netflix.com/title/80057281","package":{"clearName":"Netflix"}},
              {"monetizationType":"FLATRATE","standardWebURL":"https://www.netflix.com/title/80057281","package":{"clearName":"Netflix"}},
              {"monetizationType":"BUY","standardWebURL":"https://tv.apple.com/x","package":{"clearName":"Apple TV"}}]}},
          {"node":{"objectType":"MOVIE","content":{"title":"Paddington","originalReleaseYear":2014,"posterUrl":null},
            "offers":[{"monetizationType":"ADS","standardWebURL":"https://www.itv.com/x","package":{"clearName":"ITVX"}},
                      {"monetizationType":"FLATRATE","standardWebURL":"https://app.primevideo.com/detail?gti=1","package":{"clearName":"Amazon Prime Video"}}]}}
        ]}}}
    """.trimIndent()

    @Test fun readsEachTitleOnEachServiceToWatchNotBuy() {
        val found = StreamingSearch.parse(answer)
        assertEquals(listOf("Stranger Things|Netflix", "Paddington|ITVX", "Paddington|Amazon Prime Video"), found.map { it.title + "|" + it.service })
        assertEquals("2016", found[0].year)
        assertTrue(found[0].show)
        assertEquals("https://www.netflix.com/title/80057281", found[0].link)
        assertEquals("https://images.justwatch.com/poster/1/s332/st.jpg", found[0].poster)
        assertEquals("", found[1].poster)
    }

    @Test fun nothingFoundIsEmpty() {
        assertEquals(0, StreamingSearch.parse("""{"data":{"popularTitles":{"edges":[]}}}""").size)
        assertEquals(0, StreamingSearch.parse("""{"errors":[{"message":"x"}]}""").size)
    }

    @Test fun theAppsOnTheTvMatchTheirServices() {
        assertTrue(StreamingSearch.sameService("Prime Video", "Amazon Prime Video"))
        assertTrue(StreamingSearch.sameService("Netflix", "Netflix basic with Ads"))
        assertTrue(StreamingSearch.sameService("Disney+", "Disney Plus"))
        assertTrue(StreamingSearch.sameService("BBC iPlayer", "BBC iPlayer"))
        assertTrue(StreamingSearch.sameService("NOW", "Now TV"))
        assertFalse(StreamingSearch.sameService("5", "Channel 5"))
        assertFalse(StreamingSearch.sameService("Known Apps", "Now TV"))
        assertFalse(StreamingSearch.sameService("KueSounds", "Netflix"))
    }
}
