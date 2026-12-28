// v2026.12.28
package art.kquinn.kuetv

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the screens ask of the long lists, found through their indexes, is what looking through the lists finds. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickListsTest {
    private val login = Account("http://tv.example", "u", "p", "")

    /** Three hundred channels, most in two or three versions, and films and series by the thousand. */
    private fun library(account: Account? = login): Library {
        val channels =
            (0 until 300).flatMap { n ->
                listOf("4K", "HD", "SD").take(1 + n % 3).mapIndexed { v, quality ->
                    val id = 1_000 + n * 3 + v
                    Channel("$id", "Channel $n $quality", "", "${n % 7}", "http://tv/$id.ts", 0)
                }
            }
        return Library(
            (0 until 7).map { Category("$it", "UK | $it") },
            channels,
            listOf(Category("1", "Drama")),
            (0 until 5_000).map { Film("${it * 7 + 3}", "Film $it", "", "1", "http://films/$it.mp4") },
            listOf(Category("1", "Drama")),
            (0 until 2_000).map { Show("${9_000 - it}", "Show $it", "", "1") },
            account,
        )
    }

    private fun byLooking(lib: Library, keys: Set<String>, rank: (List<String>) -> Int): List<ChannelGroup> {
        val signedIn = lib.account != null
        return lib.groups
            .filter { g -> g.versions.any { Favourites.key(it.channel, signedIn) in keys } }
            .sortedBy { g -> rank(g.versions.map { Favourites.key(it.channel, signedIn) }) }
    }

    @Test
    fun favouritesAreTheSameAndInTheSameOrder() {
        for (account in listOf(login, null)) {
            val lib = library(account)
            val some = lib.channels.shuffled(Random(5)).take(60).map { Favourites.key(it, account != null) }
            // Half of them put in order by hand, one of those gone from the lists since.
            val order = listOf("live:gone") + some.shuffled(Random(9)).take(30)
            val rank = { keys: List<String> ->
                keys.minOf { k -> order.indexOf(k).let { if (it < 0) Int.MAX_VALUE else it } }
            }
            val keys = some.toSet() + "live:gone" + "film:3"
            assertEquals(byLooking(lib, keys, rank), lib.liveIndex.favouritesInOrder(keys, rank))
        }
    }

    @Test
    fun recentlyWatchedIsNewestFirst() {
        val lib = library()
        val recent = listOf(lib.channels[40], lib.channels[7], lib.channels[41], lib.channels[300]).map { it.url }
        val found = lib.liveIndex.at(listOf("http://tv/gone.ts") + recent)
        val asSeen = recent.map { url -> lib.groups.first { g -> g.versions.any { it.channel.url == url } } }.distinct()
        assertEquals(asSeen, found)
    }

    @Test
    fun whatIsPlayingIsFoundByAddressThenByName() {
        val lib = library()
        val third = lib.groups[3]
        val url = third.versions.last().channel.url
        assertEquals(third, lib.liveIndex.playing(Playable("Called something else", url)))
        assertEquals(third, lib.liveIndex.playing(Playable(third.name, "http://moved.example/1.ts")))
        assertNull(lib.liveIndex.playing(Playable("Not there", "http://moved.example/1.ts")))
    }

    @Test
    fun favouriteFilmsAndSeriesComeAsTheListsHaveThem() {
        val lib = library()
        val keys = setOf("film:3", "film:34993", "film:17", "film:4", "show:9000", "show:7001", "show:1", "live:1000")
        assertEquals(lib.films.filter { Favourites.key(it, true) in keys }, lib.favouriteFilms(keys))
        assertEquals(lib.shows.filter { Favourites.key(it) in keys }, lib.favouriteShows(keys))
        val link = library(null)
        val byAddress = setOf("film:http://films/12.mp4", "film:http://films/4999.mp4", "film:3")
        assertEquals(link.films.filter { Favourites.key(it, false) in byAddress }, link.favouriteFilms(byAddress))
        assertEquals(
            emptyList<Film>(),
            Library(emptyList(), emptyList(), emptyList(), emptyList()).favouriteFilms(keys),
        )
    }

    @Test
    fun anIdIsFoundWhereItFirstIs() {
        val random = Random(3)
        val ids = List(20_000) { random.nextInt(15_000).toString() }
        val table = IdTable(ids.size) { ids[it] }
        val first = HashMap<String, Int>()
        ids.forEachIndexed { i, id -> first.putIfAbsent(id, i) }
        for (id in 0 until 16_000) assertEquals(first["$id"] ?: -1, table.find("$id"))
        assertEquals(-1, IdTable(0) { "" }.find(""))
    }

    @Test
    fun listsThatComeInAgainUnchangedAreKnownToBeTheSame() {
        val lib = library()
        val again = lib.again()
        assertNotSame(lib.groups[5], again.groups[5])
        assertTrue(lib.groups.indices.all { lib.groups[it].sameAs(again.groups[it]) })
        assertTrue("another making of them", again.number != lib.number)
        val renamed = lib.renamed(mapOf(lib.groups[5].versions[0].channel.id to "Its New Name"))
        val now = renamed.groups.first { g -> g.versions.any { it.channel.id == lib.groups[5].versions[0].channel.id } }
        assertFalse(lib.groups[5].sameAs(now))
    }

    @Test
    fun filmsFromAToZ() {
        val films = listOf("The Zebra", "|UK| apple", "EN - Mango", "A Banana", "mango", "An Orange")
        val az = Listing.sorted(films, 3, { it }, { 0L }, { 0f }, { 0 })
        assertEquals(listOf("|UK| apple", "A Banana", "EN - Mango", "mango", "An Orange", "The Zebra"), az)
        val za = Listing.sorted(films, 4, { it }, { 0L }, { 0f }, { 0 })
        assertEquals(listOf("The Zebra", "An Orange", "EN - Mango", "mango", "A Banana", "|UK| apple"), za)
    }

    @Test
    fun aGuidesTimesAreReadAsAndroidReadsThem() {
        val slow = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.UK)
        val random = Random(11)
        val write = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.UK)
        repeat(3_000) {
            write.timeZone =
                TimeZone.getTimeZone(listOf("UTC", "Europe/London", "America/St_Johns", "Asia/Tokyo")[it % 4])
            val text = write.format(random.nextLong(0L, 4_000_000_000_000L) / 1000 * 1000)
            assertEquals(text, slow.parse(text)!!.time, FreeGuides.time(text))
        }
        assertEquals(FreeGuides.time("20270301000000 +0000"), FreeGuides.time(" 20270301000000 "))
        assertEquals(FreeGuides.time("20270301000000 +0000")!! - 1_000, FreeGuides.time("20270228235959 +0000"))
        for (other in listOf("", "20270301", "soon")) assertNull(other, FreeGuides.time(other))
        assertEquals("rtl one", FreeGuides.plain("UK: RTL  One (HD)"))
        assertEquals("rte one", FreeGuides.plain("RTÉ One"))
    }
}
