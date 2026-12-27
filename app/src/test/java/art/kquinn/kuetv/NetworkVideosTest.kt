// v2026.12.27
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Videos from a NAS's media server, and from the phone to the TV. */
class NetworkVideosTest {
    @Test
    fun serverFoundAndItsFoldersAddress() {
        assertEquals(
            "http://192.168.1.20:50001/desc/device.xml",
            Dlna.location(
                "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLOCATION: http://192.168.1.20:50001/desc/device.xml\r\nST: urn:schemas-upnp-org:device:MediaServer:1\r\n"
            ),
        )
        val xml =
            """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><friendlyName>DiskStation</friendlyName>
            <serviceList><service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType><controlURL>/cm</controlURL></service>
            <service><serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType><controlURL>/ContentDirectory/control</controlURL></service></serviceList></device></root>"""
        val s = Dlna.device(xml, "http://192.168.1.20:50001/desc/device.xml")!!
        assertEquals("DiskStation", s.name)
        assertEquals("http://192.168.1.20:50001/ContentDirectory/control", s.control)
    }

    @Test
    fun foldersThenVideosNoMusic() {
        val didl =
            """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
            <container id="64$1" parentID="64"><dc:title>Films</dc:title><upnp:class>object.container</upnp:class></container>
            <item id="64$2"><dc:title>Ireland's Great Hunger</dc:title><upnp:class>object.item.videoItem</upnp:class>
              <res protocolInfo="http-get:*:video/x-matroska:*" size="2900000000" duration="1:45:12.000">http://192.168.1.20:50002/v/2.mkv</res></item>
            <item id="64$3"><dc:title>A song</dc:title><upnp:class>object.item.audioItem</upnp:class>
              <res protocolInfo="http-get:*:audio/mpeg:*">http://192.168.1.20:50002/a/3.mp3</res></item>
            </DIDL-Lite>"""
        val esc = didl.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val soap =
            """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><Result>$esc</Result><NumberReturned>3</NumberReturned></u:BrowseResponse></s:Body></s:Envelope>"""
        val e = Dlna.entries(soap)
        assertEquals(listOf("Films", "Ireland's Great Hunger"), e.map { it.title })
        assertTrue(e[0].folder)
        assertEquals("http://192.168.1.20:50002/v/2.mkv", e[1].url)
        assertEquals(105, e[1].minutes)
    }

    @Test
    fun rangesForSeeking() {
        assertEquals(100L to 999L, PhoneShare.range("bytes=100-", 1000))
        assertEquals(100L to 199L, PhoneShare.range("bytes=100-199", 1000))
        assertEquals(900L to 999L, PhoneShare.range("bytes=-100", 1000))
        assertNull(PhoneShare.range("bytes=2000-", 1000))
        assertNull(PhoneShare.range(null, 1000))
    }

    @Test
    fun onlyHomeNetworkAddresses() {
        assertTrue(TvRemote.onThisWifi("http://192.168.1.30:8771/f/abc"))
        assertTrue(TvRemote.onThisWifi("http://10.0.0.5/v.mkv"))
        assertFalse(TvRemote.onThisWifi("http://8.8.8.8/v.mkv"))
        assertFalse(TvRemote.onThisWifi("file:///sdcard/v.mkv"))
    }
}

/** The cloud recorder: its link, and what it answers. */
class CloudRecorderTest {
    @Test
    fun linkRead() {
        assertEquals(
            "http://152.67.1.2:8090" to "abcdef0123456789abcd",
            CloudRecorder.parse("Your recorder: http://152.67.1.2:8090/?key=abcdef0123456789abcd"),
        )
        assertNull(CloudRecorder.parse("http://152.67.1.2:8090/?key=short"))
        assertNull(CloudRecorder.parse("no link here"))
    }

    @Test
    fun answersRead() {
        val recs =
            CloudRecorder.readRecordings(
                """[{"id":"42-1797865078","file":"42-1797865078.ts","title":"A Place in the Sun","channel":"4 Seven","start":1797865078721,"stop":1797868678721,"bytes":2400000000,"watched":false}]"""
            )
        assertEquals("A Place in the Sun", recs[0].title)
        assertFalse(recs[0].locked)
        assertTrue(
            CloudRecorder.readRecordings("""[{"id":"4-1","title":"A","start":1,"stop":2,"locked":true}]""")[0].locked
        )
        val st =
            CloudRecorder.readStatus(
                """{"version":1,"free_gb":140.2,"plans":3,"at":5,"recording":[{"title":"A Place in the Sun","channel":"4 Seven","start":1797865078721,"until":1797868678721,"source":0,"id":"42"}],"failed":[{"title":"Countdown"}]}"""
            )
        assertEquals("42-1797865078", st.recording[0].id)
        assertEquals(listOf("Countdown"), st.failed)
        assertEquals(3, st.plans)
    }

    @Test
    fun cloudPlansRecordOnNoDevice() {
        assertFalse(RecordOn.meantFor(RecordOn.CLOUD, "tv"))
        assertFalse(RecordOn.meantFor(RecordOn.CLOUD, "phone"))
        assertEquals("cloud", RecordOn.resolve(RecordOn.CLOUD, "tv"))
    }
}
