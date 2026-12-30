// v2026.12.30
package art.kquinn.kuesounds

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.service.media.MediaBrowserService
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A stand-in for Audible: a list of books in folders and a player, as any app gives a car or a watch. */
class StandInAudible : MediaBrowserService() {
    override fun onGetRoot(client: String, uid: Int, hints: Bundle?): BrowserRoot? =
        if (letsIn) BrowserRoot("top", null) else null

    override fun onLoadChildren(parent: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
        fun one(id: String, title: String, below: String, how: Int) =
            MediaBrowser.MediaItem(
                MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(below).build(),
                how,
            )
        val folder = MediaBrowser.MediaItem.FLAG_BROWSABLE
        val book = MediaBrowser.MediaItem.FLAG_PLAYABLE
        result.sendResult(
            when (parent) {
                "top" -> mutableListOf(one("lib", "Library", "", folder), one("shop", "For you", "", folder))
                "lib" -> mutableListOf(one("B1", "Rinsed", "By Geoff White", book), one("B2", "Emma", "3h left", book))
                "shop" -> mutableListOf(one("B9", "Something to buy", "", book))
                else -> mutableListOf()
            }
        )
    }

    companion object {
        var letsIn = true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudibleTest {
    private val c: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun nothingYet() {
        Audible.init(c)
        Audible.forPictures(emptyList(), null, Audible.Door.UNTRIED)
    }

    @Test
    fun sharedFromAudible() {
        val page = "https://www.audible.co.uk/pd/The-Thursday-Murder-Club-Audiobook/B086DL5TVZ?source_code=x"
        val b = Audible.told("Check out this great listen on Audible. $page")!!
        assertEquals("The Thursday Murder Club", b.title)
        assertEquals("https://www.audible.co.uk/pd/B086DL5TVZ", Audible.straight(b.link))
        val named = Audible.told("Listen to \"Rinsed\" by Geoff White on Audible. https://adbl.co/3abc")
        assertEquals("Rinsed", named?.title)
        assertEquals("https://adbl.co/3abc", named?.link)
        for (other in
            listOf(
                "https://youtu.be/abc",
                "https://open.spotify.com/track/1",
                "https://audible.example.org/pd/The-Book/B086DL5TVZ",
                "Rinsed",
            )) assertNull(other, Audible.told(other))
    }

    @Test
    fun namesWhicheverWayRound() {
        val all = Triple("Rinsed", "Geoff White", "Chapter 4")
        assertEquals(all, Audible.named("Chapter 4", "Rinsed", "By Geoff White", ""))
        assertEquals(Triple("Rinsed", "Geoff White", ""), Audible.named("Rinsed", "Rinsed", "Geoff White", ""))
        assertEquals(Triple("Rinsed", "", "Chapter 4"), Audible.named("Chapter 4", "", "", "Rinsed"))
        assertEquals(Triple("Rinsed", "", "Chapter 4"), Audible.named("Rinsed", "", "", "Chapter 4"))
        assertEquals(Triple("", "", "Opening Credits"), Audible.named("Opening Credits", "", "", ""))
        // Books that only begin like a chapter.
        assertFalse(Audible.CHAPTER.matches("Part of the Family"))
        assertFalse(Audible.CHAPTER.matches("Track Record"))
        assertEquals("", Audible.authorIn("5h 3m left"))
    }

    @Test
    fun theSameBookIsThereOnce() {
        var l = Audible.with(emptyList(), Audible.Book("Rinsed", link = "x"))
        val whole = Audible.Book("Rinsed: From Cartels to Crypto", "Geoff White", "B1", own = true, share = 0.4f)
        l = Audible.with(l, whole)
        assertEquals(1, l.size)
        assertEquals("x", l[0].link)
        assertEquals("B1", l[0].id)
        assertEquals("Rinsed: From Cartels to Crypto", l[0].title)
        l = Audible.with(l, Audible.Book("Emma"))
        assertEquals(2, l.size)
        // Gone from Audible's list, gone from here; one of the listener's own stays. No answer changes nothing.
        l = Audible.withList(l, listOf(Audible.Book("Persuasion", id = "B3", own = true)))
        assertEquals(listOf("Emma", "Persuasion"), l.map { it.title })
        assertEquals(l, Audible.withList(l, emptyList()))
    }

    @Test
    fun onlyItsLibraryIsLookedIn() {
        val w = Audible.Walk("top")
        fun folder(id: String, title: String) = Audible.Item(id, title, opens = true)
        fun book(id: String, title: String) = Audible.Item(id, title, plays = true)
        assertEquals("top", w.next())
        w.took("top", listOf(folder("l", "Library"), folder("s", "Suggested")))
        assertEquals("l", w.next())
        w.took("l", listOf(book("1", "Emma"), book("1c", "Chapter 1"), folder("a", "Authors"), folder("l", "Library")))
        assertEquals("a", w.next())
        w.took("a", listOf(book("1", "Emma"), book("2", "Rinsed")))
        assertNull(w.next())
        assertEquals(listOf("1", "2"), w.books.keys.toList())
    }

    @Test
    fun itsPlaceMovesOnAsItPlays() {
        val n = Audible.Now("Rinsed", lengthMs = 60_000, atMs = 10_000, seen = 1_000, speed = 2f, playing = true)
        assertEquals(14_000, n.positionMs(3_000))
        assertEquals(60_000, n.positionMs(900_000))
        assertEquals(10_000, n.copy(playing = false).positionMs(3_000))
    }

    // With a stand-in for the Audible app

    private fun installed(): MediaBrowserService {
        val pm = shadowOf(c.packageManager)
        val name = ComponentName(Audible.APP, StandInAudible::class.java.name)
        pm.addActivityIfNotPresent(ComponentName(Audible.APP, "Front"))
        pm.addIntentFilterForActivity(
            ComponentName(Audible.APP, "Front"),
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        val info =
            ServiceInfo().apply {
                packageName = Audible.APP
                this.name = StandInAudible::class.java.name
                exported = true
            }
        pm.addResolveInfoForIntent(
            Intent("android.media.browse.MediaBrowserService").setPackage(Audible.APP),
            ResolveInfo().apply { serviceInfo = info },
        )
        val s = Robolectric.buildService(StandInAudible::class.java).create().get()
        shadowOf(c as android.app.Application)
            .setComponentNameAndServiceForBindService(
                name,
                s.onBind(Intent("android.media.browse.MediaBrowserService")),
            )
        return s
    }

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS) }

    @Test
    fun itsBooksComeAndItsPlayerIsWorked() {
        StandInAudible.letsIn = true
        val s = installed()
        s.sessionToken = MediaSession(s, "audible").sessionToken
        Audible.join(c)
        settle()
        assertEquals(Audible.Door.OPEN, Audible.door)
        // Its library, and nothing it would like to sell.
        assertEquals(listOf("Emma", "Rinsed"), Audible.books.map { it.title }.sorted())
        assertEquals("Geoff White", Audible.books.first { it.title == "Rinsed" }.author)
        // Its player says what is on: the book and its chapter, how far in, and that it is playing.
        val its = shadowOf(Audible.controller)
        its.setPlaybackState(
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 90_000, 1f)
                .setActions(PlaybackState.ACTION_SEEK_TO)
                .build()
        )
        its.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Chapter 4")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Rinsed")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 600_000)
                .build()
        )
        its.executeOnPlaybackStateChanged(Audible.controller!!.playbackState!!)
        settle()
        val n = Audible.now!!
        assertEquals("Rinsed" to "Chapter 4", n.title to n.chapter)
        assertTrue(n.playing && Audible.moves)
        assertEquals("Rinsed", Audible.current()?.title)
        assertEquals("B1", Audible.current()?.id)
        assertEquals(2, Audible.books.size)
    }

    @Test
    fun toldNo() {
        StandInAudible.letsIn = false
        installed()
        var after = false
        Audible.join(c) { after = true }
        settle()
        assertEquals(Audible.Door.SHUT, Audible.door)
        assertTrue(after)
    }
}
