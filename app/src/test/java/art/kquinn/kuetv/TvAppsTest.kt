// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which apps on a pretend TV count as which of the free UK and Irish players. */
class TvAppsTest {
    @Test
    fun findsEachAppByNameOrPackage() {
        val onTv =
            linkedMapOf(
                "com.netflix.ninja" to "Netflix",
                "uk.co.bbc.iplayer" to "BBC iPlayer",
                "air.ITVMobilePlayer" to "ITVX",
                "com.channel4.ondemand" to "Channel 4",
                "com.something.five" to " 5 ",
                "ie.rte.player" to "RTÉ Player",
                "com.virginmedia.play" to "Virgin Media Play",
                "com.stv.android" to "STV Player",
                "uk.co.uktv.dave" to "U",
                "ie.tg4.player" to "TG4 Player",
            )
        assertEquals(
            listOf(
                "uk.co.bbc.iplayer",
                "air.ITVMobilePlayer",
                "com.channel4.ondemand",
                "com.something.five",
                "ie.rte.player",
                "com.virginmedia.play",
                "com.stv.android",
                "uk.co.uktv.dave",
                "ie.tg4.player",
            ),
            TvAppList.match(onTv).take(9),
        )
    }

    @Test
    fun missingAppsAreNullAndLookalikesDoNotCount() {
        val onTv =
            linkedMapOf(
                "com.example.five" to "5 Minute Crafts",
                "com.example.radio" to "Radio 5 Live",
                "com.example.youtubekids" to "YouTube Kids",
                "com.example.stvp" to "STV News Extra",
                "uk.co.bbc.iplayer" to "BBC iPlayer",
            )
        assertEquals(listOf("uk.co.bbc.iplayer") + List(TvAppList.all.size - 1) { null }, TvAppList.match(onTv))
    }

    /** Netflix and the other streaming services are on the TV apps page too. */
    @Test
    fun streamingServicesAreFound() {
        val onTv =
            linkedMapOf(
                "com.netflix.ninja" to "Netflix",
                "com.amazon.avod" to "Prime Video",
                "com.disney.disneyplus" to "Disney+",
                "com.amazon.firetv.youtube" to "YouTube",
                "com.apple.atve.amazon.appletv" to "Apple TV",
            )
        val found = TvAppList.match(onTv)
        fun at(title: String) = found[TvAppList.all.indexOfFirst { it.title == title }]
        assertEquals("com.netflix.ninja", at("Netflix"))
        assertEquals("com.amazon.avod", at("Prime Video"))
        assertEquals("com.disney.disneyplus", at("Disney+"))
        assertEquals("com.amazon.firetv.youtube", at("YouTube"))
        assertEquals("com.apple.atve.amazon.appletv", at("Apple TV"))
        assertEquals(null, at("NOW"))
        // None of them taken for a channel player.
        assertEquals(
            List(TvAppList.all.count { it.country != TvAppList.STREAMING }) { null },
            found.filterIndexed { i, _ -> TvAppList.all[i].country != TvAppList.STREAMING },
        )
    }

    @Test
    fun nothingOnTheTvGivesAllMissing() {
        assertEquals(List(TvAppList.all.size) { null }, TvAppList.match(emptyMap()))
    }

    @Test
    fun rtePlayerOnFireTvCounts() {
        val onTv = linkedMapOf("com.twentyfouri.tvbridge.rte" to "RTE Player")
        assertEquals("com.twentyfouri.tvbridge.rte", TvAppList.match(onTv)[4])
    }

    @Test
    fun eachCountryHasItsPlayers() {
        assertEquals(
            listOf(
                "BBC iPlayer",
                "ITVX",
                "Channel 4",
                "5 (Channel 5)",
                "STV Player",
                "U (UKTV)",
                "S4C Clic",
                "Freely",
                "Pluto TV",
                "Sky News",
                "GB News",
                "Great! Player",
            ),
            TvAppList.all.filter { it.country == TvAppList.UK }.map { it.title },
        )
        assertEquals(
            listOf("RTÉ Player", "Virgin Media Play", "TG4 Player"),
            TvAppList.all.filter { it.country == TvAppList.IRELAND }.map { it.title },
        )
        // Every country listed has players, and every player's country is listed.
        TvAppList.countries.forEach { c -> assert(TvAppList.all.any { it.country == c }) { "no players for $c" } }
        TvAppList.all.forEach { a -> assert(a.country in TvAppList.countries) { a.title } }
    }

    /** Players from other countries are seen too, by name or package. */
    @Test
    fun otherCountriesPlayersAreSeen() {
        val onTv =
            linkedMapOf(
                "com.peacocktv.peacockandroid" to "Peacock TV",
                "au.net.abc.iview" to "ABC iview",
                "com.example.style" to "Style Magazine",
            )
        val found = TvAppList.all.zip(TvAppList.match(onTv)).filter { it.second != null }.map { it.first.title }
        assertEquals(listOf("Peacock", "ABC iview"), found)
    }

    /** Installed first, nearest country first in each part; Freely never on a phone. */
    @Test
    fun installedThenNearest() {
        val has = setOf("BBC iPlayer", "RTÉ Player", "Netflix", "Peacock")
        fun titles(phone: Boolean) =
            TvAppList.order(TvAppList.UK, { TvAppList.all[it].title in has }, phone).map { TvAppList.all[it].title }
        assertEquals(listOf("BBC iPlayer", "RTÉ Player", "Netflix", "Peacock", "ITVX"), titles(true).take(5))
        assert("Freely" !in titles(true))
        assert("Freely" in titles(false))
        assertEquals(TvAppList.all.size, titles(false).size)
        assertEquals(
            listOf(TvAppList.UK, TvAppList.IRELAND, TvAppList.STREAMING, TvAppList.NETHERLANDS),
            TvAppList.nearest(TvAppList.UK).take(4),
        )
        assertEquals(TvAppList.countries.toSet(), TvAppList.nearest(TvAppList.UK).toSet())
    }

    @Test
    fun aToZKeepsInstalledFirst() {
        val has = setOf("RTÉ Player", "Netflix", "BBC iPlayer")
        val t =
            TvAppList.order(TvAppList.UK, { TvAppList.all[it].title in has }, true, aToZ = true).map {
                TvAppList.all[it].title
            }
        assertEquals(listOf("BBC iPlayer", "Netflix", "RTÉ Player"), t.take(3))
        assertEquals(t.drop(3).sortedBy { it.lowercase() }, t.drop(3))
    }

    @Test
    fun anAppWithFreelyInItsNameIsNotFreely() {
        val at = TvAppList.all.indexOfFirst { it.title == "Freely" }
        assertEquals(null, TvAppList.match(mapOf("com.example.ai" to "Chat Freely AI"))[at])
        assertEquals("com.example.tv", TvAppList.match(mapOf("com.example.tv" to "Freely"))[at])
    }

    @Test
    fun findingAnAppByName() {
        val apps = listOf("BBC iPlayer", "Gmail", "Google Maps", "My BBC").map { DeviceApps.App(it, it, null) }
        assertEquals(apps, DeviceApps.matching(apps, " "))
        assertEquals(listOf("BBC iPlayer", "My BBC"), DeviceApps.matching(apps, "bbc").map { it.name })
        assertEquals(emptyList<String>(), DeviceApps.matching(apps, "zz").map { it.name })
    }
}
