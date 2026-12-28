// v2026.12.26.2
package art.kquinn.kuetv

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Channels that come in Irish and UK versions: one channel, its Irish streams first, each saying whose it is. */
class IrishTest {
    private var next = 0

    private fun channel(name: String, list: String = "uk", days: Int = 0, country: String? = null) =
        Channel((++next).toString(), name, "", list, "http://tv/$next.ts", days, country = country)

    private fun library(vararg channels: Channel) =
        Library(
            listOf(
                Category("uk", "UK | Sports"),
                Category("ire", "IRE | Irish"),
                Category("4k", "4K | Sports"),
                Category("us", "US | Kids"),
            ),
            channels.toList(),
            emptyList(),
            emptyList(),
        )

    private fun said(g: ChannelGroup) = livePlayable(g, null).streams.map { it.said }

    @After
    fun usual() {
        Versions.irishFirst = true
    }

    @Test
    fun theIrishStreamsComeFirstAndEachSaysWhose() {
        // As a provider sends them: the same plain name, told apart only by the list each is in.
        val lib =
            library(
                channel("Premier Sports 1 FHD"),
                channel("Premier Sports 1 HD"),
                channel("Premier Sports 1"),
                channel("Premier Sports 1 SD"),
                channel("Premier Sports 1 HD", "ire"),
                channel("Premier Sports 1", "ire"),
            )
        val g = lib.groups.single()
        assertEquals(
            listOf("IRE HD", "IRE Standard", "UK FHD", "UK HD", "UK Standard", "UK SD"),
            said(g),
        )
        assertEquals("starts on the first Irish one", 0, g.start)
        assertEquals("Premier Sports 1 · IRE", g.shownName)
        // The small picture is the Irish one too.
        assertEquals("6", g.lightest.id)
        // Its place in an order put together by hand is kept by the same number as before.
        assertEquals("1", g.id)
        // It is in both lists.
        assertEquals(listOf(g), lib.liveIndex.byCategory.getValue("uk"))
        assertEquals(listOf(g), lib.liveIndex.byCategory.getValue("ire"))
    }

    @Test
    fun anIrishEndingAGuideCodeOrTheNameBeforeATidyUpSaySoToo() {
        val ending = library(channel("Premier Sports 1 HD"), channel("Premier Sports 1 IRE HD")).groups.single()
        assertEquals(listOf("IRE HD", "UK HD"), said(ending))
        assertEquals("Premier Sports 1", ending.name)
        val code =
            library(channel("Eir Sport 1 HD"), channel("Eir Sport 1 HD", country = Places.ofCode("eirsport1.ie")))
                .groups
                .single()
        assertEquals(listOf("IRE HD", "UK HD"), said(code))
        val tidied =
            library(channel("Premier Sports 1 HD"), channel("Premier Sports 1 IRE HD"))
                .let { l -> l.renamed(mapOf(l.channels[1].id to "Premier Sports 1 HD")) }
                .groups
                .single()
        assertEquals(listOf("IRE HD", "UK HD"), said(tidied))
        // Nothing says where the others are from: still the Irish one first.
        val unsaid =
            library(channel("Premier Sports 1 FHD", "4k"), channel("Premier Sports 1 HD", "ire")).groups.single()
        assertEquals(listOf("IRE HD", "FHD"), said(unsaid))
        assertEquals(0, unsaid.start)
    }

    @Test
    fun channelsFromOnePlaceAreAsBefore() {
        val lib =
            library(
                channel("RTE One HD", "ire"),
                channel("RTE One", "ire"),
                channel("Sky Arts 4K"),
                channel("Sky Arts HD"),
            )
        val (rte, arts) = lib.groups
        assertEquals(listOf("HD", "Standard"), said(rte))
        assertEquals("RTE One", rte.shownName)
        assertEquals(listOf("4K", "HD"), said(arts))
        assertEquals("4K isn't played first", 1, arts.start)
        // An Irish ending with no plain channel to join stays as it is.
        assertEquals(listOf("Virgin Two IRE"), library(channel("Virgin Two IRE HD")).groups.map { it.name })
    }

    @Test
    fun switchedOffTheBestPictureComesFirst() {
        Versions.irishFirst = false
        val g = library(channel("Premier Sports 1 HD", "ire"), channel("Premier Sports 1 FHD")).groups.single()
        assertEquals(listOf("UK FHD", "IRE HD"), said(g))
        assertEquals("Premier Sports 1 · UK", g.shownName)
    }

    @Test
    fun catchUpAndGuidesStayWithOneCountry() {
        val lib =
            library(
                channel("Premier Sports 1 HD", days = 7),
                channel("Premier Sports 1", "ire"),
                channel("Sky Arts HD", days = 3),
            )
        val g = lib.groups.first { it.name == "Premier Sports 1" }
        assertNull("only the UK's is kept, and it showed other programmes", g.kept())
        assertEquals("1", g.kept(Places.UK)?.id)
        assertEquals("3", lib.groups.first { it.name == "Sky Arts" }.kept()?.id)
        assertEquals("the Irish guide's name for it", "Premier Sports 1 IRE", g.guideName)
        assertEquals("a series set on the UK one stays with it", "1", g.guideFor("1").channel.id)
        assertEquals("2", g.guideFor("2").channel.id)
    }

    @Test
    fun placesAreReadHoweverTheyAreWritten() {
        for (name in
            listOf(
                "Premier Sports 1 IRE",
                "Premier Sports 1 (IRE)",
                "Premier Sports 1 | IE",
                "Premier Sports 1 - Ireland",
                "Premier Sports 1 [ROI]",
                "Premier Sports 1 ᴵᴿᴱ",
            )) assertEquals(name, "Premier Sports 1", Places.withoutIrishEnding(name))
        assertEquals("UK: Sky Sports+", Places.withoutIrishEnding("UK: Sky Sports+ IRE"))
        for (name in
            listOf("Premier Sports 1", "Sky Cinema Movie", "BBC One Northern Ireland", "IRE", "Empire")) assertNull(
            name,
            Places.withoutIrishEnding(name),
        )
        for ((list, place) in
            listOf(
                "IRE | Irish" to "IRE",
                "IE: Sports" to "IRE",
                "[IRE] Sports" to "IRE",
                "Ireland" to "IRE",
                "UK | Sports" to "UK",
                "UK" to "UK",
                "Northern Ireland" to "UK",
                "US | Kids" to "US",
                "4K | Sports" to "",
                "US Open Tennis" to "",
                "Movies" to "",
            )) assertEquals(list, place, Places.ofList(list))
    }
}
