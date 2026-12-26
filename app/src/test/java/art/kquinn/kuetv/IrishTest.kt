// v2026.12.26
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Irish versions of channels: each just before the channel it is a version of, in every list that one is in. */
class IrishTest {
    private var next = 0

    private fun channel(name: String, category: String = "sport") =
        Channel((++next).toString(), name, "", category, "http://tv/$next.ts", 0)

    private fun library(vararg channels: Channel) =
        Library(
            listOf(Category("sport", "UK | Sports"), Category("ie", "IE | Ireland")),
            channels.toList(),
            emptyList(),
            emptyList(),
        )

    @Test
    fun anIrishEndingIsReadHoweverItIsWritten() {
        for (name in
            listOf(
                "Premier Sports 1 IRE",
                "Premier Sports 1 (IRE)",
                "Premier Sports 1 | IE",
                "Premier Sports 1 - Ireland",
                "Premier Sports 1 [ROI]",
                "Premier Sports 1 ᴵᴿᴱ",
            )) assertEquals(name, "Premier Sports 1", Irish.base(name))
        assertEquals("UK: Sky Sports+", Irish.base("UK: Sky Sports+ IRE"))
        for (name in listOf("Premier Sports 1", "Sky Cinema Movie", "BBC One Northern Ireland", "IRE", "Empire"))
            assertNull(name, Irish.base(name))
    }

    @Test
    fun theIrishOneComesJustBeforeItsUkOne() {
        val lib =
            library(
                channel("UK: Sky Sports News HD"),
                channel("UK: Premier Sports 1 HD"),
                channel("UK: Premier Sports 1 FHD"),
                channel("UK: Premier Sports 2 HD"),
                channel("UK: Premier Sports 1 IRE HD"),
            )
        assertEquals(
            listOf("UK: Sky Sports News", "UK: Premier Sports 1 IRE", "UK: Premier Sports 1", "UK: Premier Sports 2"),
            lib.groups.map { it.name },
        )
        // A channel of its own, so changing its picture never lands on the UK one's programmes.
        assertEquals(1, lib.groups[1].versions.size)
        assertEquals(2, lib.groups[2].versions.size)
    }

    @Test
    fun anIrishOneFiledElsewhereIsInItsUkOnesListToo() {
        val lib =
            library(
                channel("Premier Sports 1"),
                channel("TNT Sports 1"),
                channel("IE: Premier Sports 1 IRE", "ie"),
                channel("RTE One", "ie"),
            )
        assertEquals(
            listOf("IE: Premier Sports 1 IRE", "Premier Sports 1", "TNT Sports 1"),
            lib.liveIndex.byCategory.getValue("sport").map { it.name },
        )
        assertEquals(
            listOf("IE: Premier Sports 1 IRE", "RTE One"),
            lib.liveIndex.byCategory.getValue("ie").map { it.name },
        )
    }

    @Test
    fun aFavouriteBringsItsIrishOneAndOnesPlacedByHandStay() {
        val lib = library(channel("Sky Sports News"), channel("Premier Sports 1"), channel("Premier Sports 1 IRE"))
        val (news, irish, uk) = lib.groups
        // The UK one a favourite, so first in the list: the Irish one goes with it.
        assertEquals(listOf(irish, uk, news), Irish.first(listOf(uk, news, irish)))
        assertEquals(listOf(uk, news, irish), Irish.first(listOf(uk, news, irish), placed = listOf(irish.id)))
        assertEquals(listOf(news, irish), Irish.first(listOf(news, irish)))
    }
}
