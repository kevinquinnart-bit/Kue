// v2026.12.30
package art.kquinn.kuesounds

import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Podcasts: where each episode goes, the tick boxes, the swipes and Undo, each with its picture. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h806dp-xhdpi")
class PodcastScreensTest : Pictures() {
    private val day = 86_400_000L
    private val home = listOf<Screen>(Screen.Home)

    private val names =
        listOf(
            "The Knowledge Gap",
            "Makers' Table",
            "Off The Record",
            "The Quiet Hour",
            "A History of Small Things",
            "Kitchen Radio",
            "The Long Way Round",
            "Second Half",
            "Night Trains",
            "Beyond the Headlines With Maeve and Sinead",
            "Salt and Tides",
        )

    /** Eleven shows followed ten days ago, each with an episode every other day before and since. */
    @Before
    fun podcasts() {
        for (k in Sync.entries.keys.filter { it.startsWith("pod") || it.startsWith("smart:") }) Sync.put(k, "")
        val now = System.currentTimeMillis()
        val shows = names.mapIndexed { i, n ->
            val top = Color.HSVToColor(floatArrayOf(i * 33f, 0.6f, 0.3f))
            val foot = Color.HSVToColor(floatArrayOf(i * 33f + 40f, 0.5f, 0.9f))
            Podcasts.Show("show$i", n, "Somebody or other", "file://" + cover("pod$i", top, foot).path, "About it.")
        }
        val eps =
            shows
                .mapIndexed { i, s ->
                    s.feed to
                        (0 until 12).map { k ->
                            Podcasts.Episode(
                                "e$i-$k",
                                s.feed,
                                listOf("Starting again", "What the river knows", "Small hours, long roads and the sea")[
                                    k % 3] + " (" + ((i + 1) * 100 - k) + ")",
                                "https://example.invalid/$i-$k.mp3",
                                now - (k * 2L + 1) * day - i * 60_000L,
                                1_870L + k * 400,
                                "A short talk about small things.",
                                "",
                                30_000_000,
                            )
                        }
                }
                .toMap()
        Podcasts.forPictures(shows, eps, followedAt = now - 10 * day)
        for (e in eps.values.flatten()) if (Podcasts.position(e.id) > 0) Podcasts.keepPosition(e.id, 0, true)
        Podcasts.hasSwiped(false)
    }

    private fun seen(t: String) =
        compose.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tap(t: String) {
        compose.onAllNodes(named(t), useUnmergedTree = true)[0].performClickSafely()
        compose.waitForIdle()
    }

    private fun tick(title: String) {
        compose.onAllNodes(hasContentDescription("Tick $title"), useUnmergedTree = true)[0].performClickSafely()
        compose.waitForIdle()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun keep(name: String) = captureScreenRoboImage("build/outputs/roborazzi/$name.png")

    // Where each episode goes

    @Test
    fun newOnesQueueOldOnesWait() {
        Podcasts.keepPosition("e3-8", 600_000, true)
        Podcasts.setPlayed("e0-0", true)
        Podcasts.sortIn()
        val queue = Podcasts.queued()
        // The one part heard first, then those out since the shows were followed, the oldest first.
        assertEquals("e3-8", queue.first().id)
        assertTrue(queue.drop(1).all { Podcasts.isNew(it) })
        assertEquals(queue.drop(1).map { it.published }.sorted(), queue.drop(1).map { it.published })
        assertFalse(queue.any { it.id == "e0-0" })
        // Everything else still to hear is in Unplayed, and nothing is in both.
        val rest = Podcasts.unplayed()
        assertEquals(11 * 12 - 1, queue.size + rest.size)
        assertTrue(rest.none { it in queue })
        // Only the once.
        Podcasts.takeOffQueue(queue.map { it.id })
        Podcasts.sortIn()
        assertTrue(Podcasts.queued().isEmpty())
    }

    @Test
    fun theQueueKeepsItsOwnOrder() {
        Podcasts.addToQueue(listOf("e0-1", "e0-5", "e0-3"))
        assertEquals(listOf("e0-5", "e0-3", "e0-1"), Podcasts.line())
        Podcasts.addToQueue(listOf("e0-7"))
        assertEquals("e0-7", Podcasts.line().first())
        Podcasts.order(Podcasts.NEWEST)
        assertEquals(listOf("e0-1", "e0-3", "e0-5", "e0-7"), Podcasts.line())
        // Play next goes in front and stays there.
        Podcasts.addToQueue(listOf("e0-5"), next = true)
        assertEquals(listOf("e0-5", "e0-1", "e0-3", "e0-7"), Podcasts.line())
        Podcasts.addToQueue(listOf("e0-0"))
        assertEquals(listOf("e0-5", "e0-0", "e0-1", "e0-3", "e0-7"), Podcasts.line())
        // Dragged about by hand, it stays as it was put.
        Podcasts.ownOrder(listOf("e0-7", "e0-0", "e0-5"))
        Podcasts.addToQueue(listOf("e0-9"))
        assertEquals(listOf("e0-7", "e0-0", "e0-5", "e0-9"), Podcasts.line())
        // A played one leaves it; added again, it is to be heard again.
        Podcasts.setPlayed("e0-0", true)
        assertFalse("e0-0" in Podcasts.line())
        Podcasts.addToQueue(listOf("e0-0"))
        assertFalse(Podcasts.isPlayed("e0-0"))
    }

    @Test
    fun anythingCanBePutBack() {
        Podcasts.addToQueue(listOf("e1-1", "e1-2"))
        Podcasts.keepPosition("e1-2", 90_000, true)
        val ids = Podcasts.episodes.getValue("show1").map { it.id }
        val was = Podcasts.was(ids)
        Podcasts.setPlayed(ids, true)
        assertTrue(ids.all { Podcasts.isPlayed(it) })
        assertTrue(Podcasts.line().isEmpty())
        Podcasts.putBack(was)
        assertTrue(ids.none { Podcasts.isPlayed(it) })
        assertEquals(listOf("e1-2", "e1-1"), Podcasts.line())
        assertEquals(90_000L, Podcasts.position("e1-2"))
    }

    // The pages

    @Test
    fun showsSmall() {
        Podcasts.sortIn()
        Podcasts.showsAsList(false)
        tapped("P1-shows", home, want = "tab:PODCASTS", settleMs = 500)
        // Every show is there.
        for (n in names) assertTrue(n, seen(n))
    }

    @Test
    fun showsList() {
        Podcasts.sortIn()
        try {
            tapped("P2-shows-list", home, "Show a list", want = "tab:PODCASTS", settleMs = 500)
            assertTrue(seen("12 unplayed"))
        } finally {
            Podcasts.showsAsList(false)
        }
    }

    @Test
    fun queue() {
        Podcasts.keepPosition("e3-8", 600_000, true)
        Podcasts.sortIn()
        tapped("P3-queue", home, "Queue", want = "tab:PODCASTS", settleMs = 500)
        assertTrue(seen("Queue · " + Podcasts.queued().size))
        tap("Change the order")
        assertTrue(seen("Newest first"))
    }

    @Test
    fun tickAndMark() {
        Podcasts.sortIn()
        tapped("P4-unplayed", home, "Unplayed", want = "tab:PODCASTS", settleMs = 500)
        val list = Podcasts.unplayed()
        tick(list[0].title)
        tick(list[1].title)
        assertTrue(seen("2 ticked"))
        keep("P5-ticked")
        tap("Mark as played")
        assertTrue(Podcasts.isPlayed(list[0].id) && Podcasts.isPlayed(list[1].id))
        assertTrue(seen("2 episodes marked as played"))
        keep("P6-undo")
        tap("Undo")
        assertEquals(list, Podcasts.unplayed())
        // All of them, then none.
        tap("Select all")
        assertTrue(seen("${list.size} ticked"))
        tap("Select none")
        assertFalse(seen("ticked"))
        tap("Select all")
        tap("Queue")
        assertTrue(Podcasts.unplayed().isEmpty())
        assertEquals(11 * 12, Podcasts.queued().size)
    }

    /** A finger drawn across the row of [title], to the right or the left. */
    private fun swipe(title: String, right: Boolean) {
        val far = if (right) 1f else -1f
        compose.onAllNodes(hasText(title), useUnmergedTree = true)[0].performTouchInput {
            down(center)
            repeat(20) {
                moveBy(Offset(far * 30f, 0f))
                advanceEventTime(16)
            }
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun swipeEitherWay() {
        Podcasts.sortIn()
        tapped("P7-swipes", home, "Unplayed", want = "tab:PODCASTS", settleMs = 500)
        val (a, b) = Podcasts.unplayed()
        assertTrue(seen("Swipe right for played"))
        swipe(a.title, right = true)
        assertFalse(seen("Swipe right for played"))
        assertTrue(Podcasts.isPlayed(a.id))
        swipe(b.title, right = false)
        assertTrue(b.id in Podcasts.line())
        assertTrue(seen("Added to the queue"))
        tap("Undo")
        assertFalse(b.id in Podcasts.line())
    }

    @Test
    fun showPage() {
        Podcasts.sortIn()
        Podcasts.setPlayed(listOf("e9-6", "e9-7"), true)
        tapped("P8-show", listOf(Screen.Home, Screen.ShowPage("show9")), settleMs = 500)
        assertTrue(seen("Unplayed · 10") && seen("Played · 2"))
        // Those in the queue under one heading, the rest under another: each ticks its own.
        assertTrue(seen("In the queue · 5"))
        tap("In the queue · 5")
        assertTrue(seen("5 ticked"))
        keep("P9-show-ticked")
        tap("Select none")
        assertFalse(seen("ticked"))
        // Every one of them.
        Podcasts.takeOffQueue(Podcasts.line())
        compose.waitForIdle()
        assertFalse(seen("In the queue"))
        tap("Select all")
        assertTrue(seen("10 ticked"))
        tap("Mark as played")
        assertTrue(seen("Played · 12"))
        tap("Played · 12")
        keep("P10-show-played")
        assertTrue(Podcasts.episodes.getValue("show9").all { Podcasts.isPlayed(it.id) })
    }

    @Test
    fun theRestArePlayedAndTheQueueIsKept() {
        Podcasts.sortIn()
        val all = Podcasts.episodes.getValue("show9").map { it.id }
        val waiting = all.filter { it in Podcasts.line() }
        val line = Podcasts.line()
        assertEquals(5, waiting.size)
        tapped("P22-show-parted", listOf(Screen.Home, Screen.ShowPage("show9")), settleMs = 500)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("The rest · 7"))
        compose.waitForIdle()
        keep("P23-the-rest")
        tap("Mark the rest as played")
        assertTrue(seen("7 episodes marked as played"))
        assertEquals(waiting, all.filter { !Podcasts.isPlayed(it) })
        assertEquals(line, Podcasts.line())
        assertEquals(5 to 5, Podcasts.counts().getValue("show9"))
        assertTrue(seen("Unplayed · 5") && seen("Played · 7"))
        keep("P24-the-rest-played")
        tap("Undo")
        assertTrue(all.none { Podcasts.isPlayed(it) })
        assertEquals(line, Podcasts.line())
    }

    @Test
    fun episodePage() {
        Podcasts.sortIn()
        val e = Podcasts.queued()[2]
        tapped("P11-episode", listOf(Screen.Home, Screen.EpisodePage(e.id)), settleMs = 500)
        tap("In the queue")
        assertFalse(e.id in Podcasts.line())
        tap("Playlist")
        keep("P12-add-to-playlist")
    }

    @Test
    fun playlists() {
        Podcasts.sortIn()
        val l = EpisodeLists.create("Sunday walks", listOf("e0-3", "e4-5", "e9-2"))
        SmartLists.save(SmartLists.READY.first { it.name == "Under 30 minutes" }.copy(id = "u30"))
        tapped("P13-playlists", home, "Playlists", want = "tab:PODCASTS", settleMs = 900)
        tap("New")
        keep("P14-new-playlist")
        assertEquals(listOf("e4-5", "e0-3", "e9-2"), EpisodeLists.get(l.id)!!.episodes().map { it.id })
    }

    @Test
    fun ownPlaylist() {
        Podcasts.sortIn()
        val l = EpisodeLists.create("Sunday walks", listOf("e0-3", "e4-5", "e9-2"))
        tapped("P15-own-playlist", listOf(Screen.Home, Screen.EpisodeListPage(l.id)), settleMs = 500)
        swipe(Podcasts.find("e4-5")!!.title, right = false)
        assertEquals(2, EpisodeLists.get(l.id)!!.ids.size)
        tap("Undo")
        assertEquals(3, EpisodeLists.get(l.id)!!.ids.size)
    }

    @Test fun downloads() = tapped("P16-downloads", home, "Downloads", want = "tab:PODCASTS", settleMs = 500)

    @Test fun menu() = tapped("P17-menu", home, "More", want = "tab:PODCASTS", settleMs = 500)

    @Test
    fun bigUnplayed() {
        Podcasts.sortIn()
        tapped("P18-big-unplayed", home, "Unplayed", want = "tab:PODCASTS", settleMs = 500)
        tick(Podcasts.unplayed()[0].title)
        keep("P19-big-ticked")
    }
}
