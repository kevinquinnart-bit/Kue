package art.kquinn.kuetv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Streams named as another film left out (Kevin, 21 December 2026: Ireland's Great Hunger gave The Hunger Games). */
class OtherTitleTest {
    @Test fun anotherFilmIsLeftOut() {
        assertTrue(AddOns.otherTitle("The.Hunger.Games.Sunrise.on.the.Reaping.2026.HQ.1080p.HDTC.English.Clean.x264- .Ag", "Ireland's Great Hunger"))
        assertTrue(AddOns.otherTitle("The.Hunger.Games.Mockingjay.Part.1.2014.1080p", "The Hunger Games"))
    }

    @Test fun theRightFilmIsKept() {
        assertFalse(AddOns.otherTitle("Irelands.Great.Hunger.2025.1080p.WEB.x264", "Ireland's Great Hunger"))
        assertFalse(AddOns.otherTitle("The.Hunger.Games.2012.Extended.Cut.1080p", "The Hunger Games"))
        assertFalse(AddOns.otherTitle("Meet the Parents (2000) 1080p BluRay", "Meet the Parents"))
        assertFalse(AddOns.otherTitle("Mob.Land.S01E02.1080p", "MobLand"))
    }

    @Test fun noNameNoVerdict() {
        assertFalse(AddOns.otherTitle("720pHLS720phls.pad-KissKH", "Ireland's Great Hunger"))
        assertFalse(AddOns.otherTitle("🎬 PlavioHD\n6.4 GB", "Ireland's Great Hunger"))
    }
}

/** Which device records what is set (Kevin, 21 December 2026: the TV by default). */
class RecordOnTest {
    @Test fun eachDeviceRecordsItsOwn() {
        assertTrue(RecordOn.meantFor("tv", "tv"))
        assertFalse(RecordOn.meantFor("tv", "phone"))
        assertTrue(RecordOn.meantFor("both", "phone"))
        assertTrue(RecordOn.meantFor("", "phone"))
        org.junit.Assert.assertEquals("tv", RecordOn.resolve(RecordOn.TV, "phone"))
        org.junit.Assert.assertEquals("phone", RecordOn.resolve(RecordOn.HERE, "phone"))
        org.junit.Assert.assertEquals("both", RecordOn.resolve(RecordOn.BOTH, "tv"))
    }

    @Test fun planKeepsItsDevice() {
        val t = Timed.make("Channel 4", "A Place in the Sun", "http://x/1", 1_000_000L, 2_000_000L, "tv")
        org.junit.Assert.assertEquals("tv", Timed.fromJson(t.toJson())?.where)
        org.junit.Assert.assertEquals("", Timed.fromJson("{\"id\":1,\"channel\":\"c\",\"title\":\"t\",\"url\":\"u\",\"start\":1,\"stop\":2}")?.where)
    }
}
