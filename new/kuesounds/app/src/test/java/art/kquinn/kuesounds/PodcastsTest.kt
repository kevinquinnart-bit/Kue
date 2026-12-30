// v2026.12.29
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

class PodcastsTest {
    @Test
    fun episodeLengthsAreReadEveryWayFeedsWriteThem() {
        assertEquals(3723L, Podcasts.duration("1:02:03"))
        assertEquals(3723L, Podcasts.duration("62:03"))
        assertEquals(3723L, Podcasts.duration("3723"))
        assertEquals(0L, Podcasts.duration("about an hour"))
    }

    @Test
    fun oldPictureAddressesAreMadeSafe() {
        assertEquals("https://a.com/p.jpg?u=http://b", Podcasts.safeArt("http://a.com/p.jpg?u=http://b"))
        assertEquals("https://a.com/p.jpg", Podcasts.safeArt("https://a.com/p.jpg"))
        assertEquals("", Podcasts.safeArt(""))
    }

    @Test
    fun minutesAreSaidPlainly() {
        assertEquals("45 min", Podcasts.minutes(45 * 60_000L))
        assertEquals("1 hr 5 min", Podcasts.minutes(65 * 60_000L))
        assertEquals("2 hr ", Podcasts.minutes(120 * 60_000L))
    }
}

class ShowsInOrderTest {
    @Test
    fun mostUnplayedComesFirst() {
        fun show(title: String) = Podcasts.Show(title, title, "", "", "")
        val shows = listOf("Zebra", "The Apple", "Coast", "Moon", "New").map { show(it) }
        // How many wait in the queue doesn't count, only how many are unplayed.
        val counts = mapOf("Zebra" to (0 to 0), "The Apple" to (0 to 0), "Coast" to (1 to 3934), "Moon" to (32 to 486))
        assertEquals(
            listOf("Coast", "Moon", "The Apple", "New", "Zebra"),
            Podcasts.mostUnplayed(shows, counts).map { it.title },
        )
    }
}

/** The shows listened to most. */
class TopShowsTest {
    private fun e(id: String, feed: String, min: Int) = Podcasts.Episode(id, feed, id, "", 0, min * 60L, "", "", 0)

    private val all =
        mapOf(
            "a" to listOf(e("a1", "a", 60), e("a2", "a", 60)),
            "b" to listOf(e("b1", "b", 30), e("b2", "b", 30), e("b3", "b", 30)),
            "c" to (1..50).map { e("c$it", "c", 120) },
            "d" to listOf(e("d1", "d", 60)),
            "f" to listOf(e("f1", "f", 0)),
        )
    private val hour = 3_600_000L

    @Test
    fun byTimeListenedWithMarkAllAsPlayedLeftOut() {
        val done =
            mapOf("a1" to hour, "a2" to 2 * hour, "b1" to hour, "f1" to hour) +
                (1..50).associate { "c$it" to 5 * hour + it }
        val got = mapOf("b2" to 50 * 60_000L, "c1" to hour * 2)
        // a: 2 hours. b: 30 minutes finished and 50 into another. f: no length given, half an hour. c: marked, not
        // heard. d: never.
        assertEquals(listOf("a", "b", "f"), Podcasts.rank(all, done, got))
    }

    @Test fun nothingHeardIsNoShows() = assertEquals(emptyList<String>(), Podcasts.rank(all, emptyMap(), emptyMap()))
}

class PlaylistsMatchTest {
    @Test
    fun namesAreMadePlainForMatching() {
        assertEquals("wonderwall", Playlists.plain("Wonderwall - Remastered 2014"))
        assertEquals("song 2", Playlists.plain("Song 2 (feat. Someone)"))
        assertEquals("beatles", Playlists.plain("The Beatles"))
    }
}

class OnlineLinksTest {
    @Test
    fun spotifyLinksAreKnown() {
        // Without a connection nothing plays, but a Spotify link is still recognised.
        assertEquals(
            true,
            SpotifyLink.playLink("Listen: https://open.spotify.com/intl-de/playlist/37i9dQZF1DXcBWIGoYBM5M?si=1"),
        )
        assertEquals(false, SpotifyLink.playLink("https://example.com/playlist/1"))
    }
}
