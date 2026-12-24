// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A stream's details, read the way Torrentio and web add-ons write them. */
class StreamInfoTest {
    @Test
    fun torrentioLines() {
        val i =
            StreamInfo.read(
                "Torrentio\n4k DV | HDR\nThe.Quiet.Man.1952.2160p.UHD.BluRay.REMUX.DV.HDR.HEVC.TrueHD.Atmos.7.1\n👤 59 💾 61.3 GB ⚙️ ThePirateBay 🇬🇧 / 🇮🇪",
                "",
                null,
                "Torrentio",
                true,
            )
        assertEquals("4K", i.resolution)
        assertEquals("Remux", i.source)
        assertEquals(listOf("Dolby Vision", "HDR"), i.visual)
        assertEquals("HEVC", i.codec)
        assertEquals(listOf("Atmos", "TrueHD"), i.audio)
        assertEquals("7.1", i.channels)
        assertEquals("61.3 GB", i.size)
        assertEquals(59, i.seeders)
        assertEquals("4K Remux", i.short)
        assertEquals("61.3 GB · 59 sharing · 🇬🇧 🇮🇪 · Torrent · Torrentio", i.line)
    }

    @Test
    fun webStreamWithSizeInBytes() {
        val i =
            StreamInfo.read(
                "PenguPlay 1080p • MovieBox\n1080p • H.264 • MP4 • Original Audio",
                "",
                470_000_000L,
                "PenguPlay",
                false,
            )
        assertEquals("1080p", i.resolution)
        assertEquals("H.264", i.codec)
        assertEquals("470 MB", i.size)
        assertNull(i.seeders)
        assertEquals("1080p", i.short)
    }

    @Test
    fun nothingKnown() {
        assertEquals("Add-on stream", StreamInfo.read("Watch", "", null, "", false).short)
    }
}
