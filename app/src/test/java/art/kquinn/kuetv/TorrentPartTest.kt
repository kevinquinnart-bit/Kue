// v2026.12.24
package art.kquinn.kuetv

import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.net.URLEncoder
import org.junit.Assert.assertEquals
import org.junit.Test

/** The torrent part's answer line is read without taking any of the film's bytes after it. */
class TorrentPartTest {
    @Test
    fun answerLineLeavesTheFilmBehind() {
        val input = ByteArrayInputStream("OK 1672 1000\n".toByteArray() + byteArrayOf(1, 2, 3))
        assertEquals("OK 1672 1000", TorrentLink.readLine(input))
        assertEquals(1, input.read())
    }

    @Test
    fun aMagnetLinkGoesAcrossWhole() {
        val magnet = "magnet:?xt=urn:btih:abc&dn=The Young Pope S01E01&tr=udp://x:80"
        val sent = "FILM 0 -1 " + URLEncoder.encode(magnet, "UTF-8")
        assertEquals(magnet, URLDecoder.decode(sent.split(' ')[3], "UTF-8"))
    }
}
