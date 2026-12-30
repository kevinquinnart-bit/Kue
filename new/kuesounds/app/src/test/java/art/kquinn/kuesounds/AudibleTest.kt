// v2026.12.30.4
package art.kquinn.kuesounds

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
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

    @Test
    fun aBookItHasSettlesWhichNameIsWhich() {
        val has = { name: String -> name == "The Untethered Soul" }
        val it = Triple("The Untethered Soul", "", "the voice inside your head")
        assertEquals(it, Audible.named("the voice inside your head", "", "The Untethered Soul", "", has))
        assertEquals(it, Audible.named("the voice inside your head", "", "", "The Untethered Soul", has))
        // A chapter by number, as Audible shows them.
        assertTrue(Audible.CHAPTER.matches("1. the voice inside your head"))
        assertFalse(Audible.CHAPTER.matches("1984"))
        assertFalse(Audible.CHAPTER.matches("2001: A Space Odyssey".replace(":", "")))
    }

    @Test
    fun audibleGivesTheAuthorAsTheAlbum() {
        val it = Triple("The Untethered Soul", "Michael A. Singer", "")
        assertEquals(it, Audible.named("The Untethered Soul", "Michael A. Singer", "Michael A. Singer", ""))
        // One of two authors.
        val two = Audible.named("Good Omens", "Neil Gaiman", "Neil Gaiman, Terry Pratchett", "")
        assertEquals("Good Omens", two.first)
        // A book that only shares a word with its author.
        assertEquals("Emma", Audible.named("Chapter 4", "Emma", "Emma Thompson", "").first)
    }

    @Test
    fun audiblesBlankIsNoCover() {
        fun grey(n: Int) = (255 shl 24) or (n shl 16) or (n shl 8) or n
        assertTrue(Audible.isBlank(List(100) { grey(67) } + List(44) { grey(59) }))
        // Covers in black and white, and in one colour.
        assertFalse(Audible.isBlank(List(100) { grey(250) } + List(44) { grey(20) }))
        assertFalse(Audible.isBlank(List(144) { 0xFFB0E0E6.toInt() }))
    }

    @Test
    fun whichChapterIsOn() {
        val l = listOf("Opening Credits", "1. the voice inside your head", "2. your inner roommate")
        val listed = l.mapIndexed { i, n -> Audible.Chapter(i + 10L, n) }
        assertEquals(listed[1], Audible.chapterOn(listed, 11, 0, emptyList()))
        assertEquals(listed[2], Audible.chapterOn(listed, -1, 0, listOf("2. your inner roommate")))
        assertEquals(listed[0], Audible.chapterOn(listed, -1, 1, emptyList()))
        assertNull(Audible.chapterOn(listed, -1, 0, emptyList()))
        assertFalse(Audible.ofBooks(listed, 11, "The Untethered Soul") { false })
        // Its library lined up instead.
        val books = listOf("The Untethered Soul", "Rinsed").mapIndexed { i, n -> Audible.Chapter(i.toLong(), n) }
        assertTrue(Audible.ofBooks(books, 0, "The Untethered Soul") { false })
        assertTrue(Audible.ofBooks(books, -1, "Emma") { it == "Rinsed" || it == "The Untethered Soul" })
    }

    @Test
    fun howFarThroughTheBook() {
        val n = Audible.Now("Emma", lengthMs = 100, atMs = 50, part = 3, parts = 10)
        assertEquals("Part 3 of 10", n.partWords)
        assertEquals(0.25f, n.through, 0.001f)
        assertEquals("", n.copy(part = 0).partWords)
        assertEquals(0f, n.copy(part = 0).through, 0f)
    }

    @Test
    fun whatAnOlderVersionKeptIsRead() {
        val old = """{"books":[{"title":"Rinsed","author":"Geoff White","id":"B1","own":true,"link":"","cover":"",
            "share":0.4,"at":5}]}"""
        val b = com.google.gson.Gson().fromJson(old, Kept::class.java).books.single()
        assertEquals("Rinsed", b.title)
        assertFalse(b.done || b.looked)
        assertNull(b.about)
        assertEquals(b, Audible.with(listOf(b), b).single())
    }

    private class Kept(val books: List<Audible.Book>)

    private val one =
        Audible.Now("Rinsed", chapter = "Chapter 4", lengthMs = 600_000, atMs = 500_000, seen = 1, speed = 2f)

    @Test
    fun sleepPausesAtItsTime() {
        val alarms = shadowOf(c.getSystemService(AlarmManager::class.java))
        AudibleSleep.after(c, 15)
        assertTrue(AudibleSleep.on)
        assertEquals("15 min", AudibleSleep.words)
        assertEquals(AudibleSleep.at, alarms.scheduledAlarms.single().triggerAtTime)
        AudibleSleep.after(c, 0)
        assertFalse(AudibleSleep.on)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun sleepAtTheChaptersEnd() {
        val alarms = shadowOf(c.getSystemService(AlarmManager::class.java))
        // 100 seconds left at twice the speed.
        assertEquals(1_000L + 50_000 - 400, AudibleSleep.endsAt(one, 1_000L))
        assertEquals(0L, AudibleSleep.endsAt(one.copy(lengthMs = 0), 1_000L))
        Audible.forPictures(emptyList(), one, Audible.Door.OPEN)
        AudibleSleep.atChapterEnd(c)
        assertTrue(AudibleSleep.on)
        // Paused, so nothing to wait for; playing on, so there is; in the next chapter, so it is over.
        assertTrue(alarms.scheduledAlarms.isEmpty())
        AudibleSleep.heard(c, one.copy(playing = true, seen = SystemClock.elapsedRealtime()))
        assertEquals(1, alarms.scheduledAlarms.size)
        AudibleSleep.heard(c, one.copy(chapter = "Chapter 5", playing = true))
        assertFalse(AudibleSleep.on)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun bookmarksAreKeptWithTheirBook() {
        val b = Audible.Book("Rinsed", id = "B1", own = true)
        Audible.forPictures(listOf(b), one, Audible.Door.OPEN)
        val m = Audible.markHere()!!.copy(note = "The bit about the bank")
        assertEquals("Chapter 4" to 500_000L, m.chapter to m.ms)
        Audible.addMark(m)
        assertEquals(listOf(m), Audible.marksOf(b))
        // Another chapter, and Audible hasn't said how to get there.
        assertFalse(Audible.goTo(c, m.copy(chapter = "Chapter 9")))
        Audible.removeMark(m)
        assertTrue(Audible.marksOf(b).isEmpty())
    }

    @Test
    fun finishedLeavesContinue() {
        val b = Audible.Book("Rinsed", id = "B1", own = true, at = 5)
        Audible.forPictures(listOf(b), null, Audible.Door.OPEN)
        Audible.finish(b, true)
        assertTrue(Audible.books.single().done)
        Audible.finish(b, false)
        assertFalse(Audible.books.single().done)
    }

    @Test
    fun itsOwnStepsAreTold() {
        assertTrue(Audible.Extra("JUMP_BACK_30", "Back 30 seconds").back)
        assertTrue(Audible.Extra("x", "Jump forward").on)
        val clip = Audible.Extra("ADD_CLIP", "Clip")
        assertFalse(clip.back || clip.on)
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
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Rinsed")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Geoff White")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Geoff White")
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, "Chapter 4")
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
        // The blank first, which isn't kept, then the cover, which is, whatever was there.
        fun art(vararg colours: Int) =
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { p ->
                for (y in 0 until 64) for (x in 0 until 64) p.setPixel(x, y, colours[(x / 8) % colours.size])
            }
        fun shows(p: Bitmap): String {
            its.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "Rinsed")
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, "Geoff White")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "Geoff White")
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, p)
                    .build()
            )
            its.executeOnMetadataChanged(Audible.controller!!.metadata!!)
            settle()
            return Audible.current()!!.cover
        }
        assertEquals("", shows(art(0xFF434343.toInt(), 0xFF3B3B3B.toInt())))
        val red = shows(art(0xFFD0021B.toInt(), 0xFFFFFFFF.toInt()))
        assertTrue(java.io.File(red).exists())
        assertEquals("a blank after it changes nothing", red, shows(art(0xFF434343.toInt())))
        assertFalse(red == shows(art(0xFF1D3557.toInt(), 0xFFE9C46A.toInt())))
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
