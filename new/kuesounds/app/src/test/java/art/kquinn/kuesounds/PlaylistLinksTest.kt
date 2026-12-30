// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bringing a playlist in from pasted text or a link. The pages are made by hand in the shape each service gives (no
 * network here), so these prove the reading, not a live page.
 */
class PlaylistLinksTest {
    @Test
    fun readsAPastedList() {
        val got =
            PlaylistLinks.fromText(
                """
                1. The Pogues - Driving Through the City 3:12
                Dirty Old Town by The Pogues
                • Yazoo – Don't Go

                Fiddler's Green	The Buskers	4:01
                Shakedown
                """
                    .trimIndent()
            )
        assertEquals(5, got.size)
        assertEquals(Playlists.Wanted("Driving Through the City", "The Pogues", ""), got[0])
        assertEquals(Playlists.Wanted("Dirty Old Town", "The Pogues", ""), got[1])
        assertEquals(Playlists.Wanted("Don't Go", "Yazoo", ""), got[2])
        assertEquals(Playlists.Wanted("Fiddler's Green", "The Buskers", ""), got[3])
        assertEquals(Playlists.Wanted("Shakedown", "", ""), got[4])
    }

    @Test
    fun readsAPastedTable() {
        val got = PlaylistLinks.fromText("Track name,Artist name\nDon't Go,Yazoo\nExodus,Bob Marley")
        assertEquals(
            listOf(Playlists.Wanted("Don't Go", "Yazoo", ""), Playlists.Wanted("Exodus", "Bob Marley", "")),
            got,
        )
    }

    @Test
    fun findsTheLinkInSharedWords() {
        assertEquals(
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc",
            PlaylistLinks.linkIn(
                "Listen to this on Spotify: https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc."
            ),
        )
    }

    @Test
    fun readsDeezerTracks() {
        val page =
            JsonParser.parseString(
                    """{"data":[{"title":"Don't Go","artist":{"name":"Yazoo"}},{"title":"Exodus","artist":{"name":"Bob Marley & The Wailers"}}],"total":2}"""
                )
                .asJsonObject
        assertEquals(
            listOf(
                Playlists.Wanted("Don't Go", "Yazoo", ""),
                Playlists.Wanted("Exodus", "Bob Marley & The Wailers", ""),
            ),
            PlaylistLinks.deezerTracks(page),
        )
    }

    @Test
    fun readsSpotifysEmbedPage() {
        val html =
            """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"name":"Sam's Irish","trackList":[{"title":"Dirty Old Town","subtitle":"The Pogues"},{"title":"Haunted","subtitle":"Shane MacGowan, Sinéad O'Connor"}]}}}}}}</script></html>"""
        val r = PlaylistLinks.spotifyEmbed(html)
        assertEquals("Sam's Irish", r.name)
        assertEquals(
            listOf(
                Playlists.Wanted("Dirty Old Town", "The Pogues", ""),
                Playlists.Wanted("Haunted", "Shane MacGowan", ""),
            ),
            r.songs,
        )
    }

    @Test
    fun readsAYouTubePlaylist() {
        val html =
            """<script>var ytInitialData = {"contents":{"x":[{"playlistVideoRenderer":{"title":{"runs":[{"text":"Don't Go"}]},"shortBylineText":{"runs":[{"text":"Yazoo - Topic"}]}}},{"playlistVideoRenderer":{"title":{"runs":[{"text":"The Pogues - Dirty Old Town (Official Video)"}]},"shortBylineText":{"runs":[{"text":"ThePoguesVEVO"}]}}}]},"metadata":{"playlistMetadataRenderer":{"title":"Car songs"}}};</script>"""
        val r = PlaylistLinks.youtubePage(html)
        assertEquals("Car songs", r.name)
        assertEquals(
            listOf(Playlists.Wanted("Don't Go", "Yazoo", ""), Playlists.Wanted("Dirty Old Town", "The Pogues", "")),
            r.songs,
        )
    }

    @Test
    fun readsASchemaOrgPlaylistPage() {
        val html =
            """<script type="application/ld+json">{"@context":"https://schema.org","@type":"MusicPlaylist","name":"Irish Pub","track":[{"@type":"MusicRecording","name":"Fiddler's Green","byArtist":{"@type":"MusicGroup","name":"The Buskers"}},{"@type":"MusicRecording","name":"Whiskey in the Jar","byArtist":[{"name":"The Dubliners"}]}]}</script>"""
        val r = PlaylistLinks.schemaPage(html)
        assertEquals("Irish Pub", r.name)
        assertEquals(
            listOf(
                Playlists.Wanted("Fiddler's Green", "The Buskers", ""),
                Playlists.Wanted("Whiskey in the Jar", "The Dubliners", ""),
            ),
            r.songs,
        )
    }
}
