// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkTest {
    @Test
    fun theLinkAsShared() {
        assertEquals(YouTubeLink.Video("9GxDMKCXXdU", 0), YouTubeLink.parse("https://youtu.be/9GxDMKCXXdU"))
    }

    @Test
    fun everyShape() {
        assertEquals("dQw4w9WgXcQ", YouTubeLink.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1")?.id)
        assertEquals("dQw4w9WgXcQ", YouTubeLink.parse("https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ")?.id)
        assertEquals("dQw4w9WgXcQ", YouTubeLink.parse("https://youtube.com/shorts/dQw4w9WgXcQ?si=abc")?.id)
        assertEquals("dQw4w9WgXcQ", YouTubeLink.parse("https://www.youtube.com/live/dQw4w9WgXcQ")?.id)
        assertEquals("dQw4w9WgXcQ", YouTubeLink.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ")?.id)
        // A share from the YouTube app carries words around the link.
        assertEquals(
            "9GxDMKCXXdU",
            YouTubeLink.parse("Watch this! https://youtu.be/9GxDMKCXXdU?si=xyz123 from YouTube")?.id,
        )
    }

    @Test
    fun startTimes() {
        assertEquals(90, YouTubeLink.parse("https://youtu.be/9GxDMKCXXdU?t=90")?.start)
        assertEquals(3723, YouTubeLink.seconds("1h2m3s"))
        assertEquals(45, YouTubeLink.seconds("45s"))
        assertEquals(
            "https://www.youtube.com/watch?v=9GxDMKCXXdU&t=90s",
            YouTubeLink.watchUrl(YouTubeLink.Video("9GxDMKCXXdU", 90)),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=9GxDMKCXXdU",
            YouTubeLink.watchUrl(YouTubeLink.Video("9GxDMKCXXdU", 0)),
        )
    }

    @Test
    fun notYouTube() {
        assertNull(YouTubeLink.parse("https://www.bbc.co.uk/iplayer"))
        assertNull(YouTubeLink.parse("https://www.youtube.com/@channel"))
        assertNull(YouTubeLink.parse("no link here"))
    }
}
