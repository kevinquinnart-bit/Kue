// v2026.12.25
package art.kquinn.kuephone

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A finger dragging a folder along the card's rows on the whole home screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class DragTest {
    private lateinit var activity: ComponentActivity
    private var downAt = 0L

    /** Both clocks move together: the screen's own, and the real one that holds, row sliding and page turning go by. */
    private fun pass(steps: Int) =
        repeat(steps) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            // The stand-in phone only lays the screen out again when it is drawn.
            val v = activity.window.decorView
            if (v.width > 0) v.draw(Canvas(canvas))
            Thread.sleep(32)
        }

    private val canvas = Bitmap.createBitmap(720, 1560, Bitmap.Config.ARGB_8888)

    private fun touch(action: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0)
        activity.window.decorView.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun open() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Report.init(activity)
        KueSettings.init(activity)
        Phone.init(activity)
        Pins.init(activity)
        Store.init(activity)
        Widgets.init(activity)
        Phone.chooseFeedOn(false)
        Phone.chooseCardApps(true)
        Phone.chooseCardAppRows(2)
        Phone.chooseCardOrder(CardRows.MOST_USED)
        Phone.opened("a1")
        val folders = (1..20).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }
        Store.update {
            Layout(
                home = folders,
                widgets = listOf(WidgetSlot(KueCard.ID, 600, 100, 0, 0, 0)),
                cardItems = folders.map { it.id },
                pageCount = 2,
                gridded = true,
            )
        }
        Nav.goToPage = null
        Nav.page = 0
        activity.setContent { Ui.App() }
        pass(20)
        Nav.home()
        // Until every place has stood still for a while, each folder inside its own row.
        var last = ""
        var still = 0
        repeat(200) {
            if (still < 15) {
                pass(1)
                val now = Drags.cardRows.toSortedMap().toString() + Drags.cardCells.toSortedMap() + Nav.page
                if (now == last) still++
                else {
                    still = 0
                    last = now
                }
            }
        }
        val said =
            "grid " + Store.grid + ", page " + Nav.page + ", rows " + Drags.cardRows + ", cells " + Drags.cardCells
        assertEquals(said, 2, RowsView.shownRows.size)
        assertEquals(said, 0, Nav.page)
        RowsView.shownRows.forEachIndexed { r, ids ->
            val c = Drags.cardCells[ids[1]]!!.center
            assertTrue(said, Drags.cardRows[r]!!.contains(c))
        }
    }

    /** Holds [id], drags it to [x] along its own row, rests there [rest] steps and lets go. */
    private fun dragAlong(id: String, x: Float, rest: Int) {
        val b = Drags.cardCells[id] ?: error("$id isn't on the screen: " + Drags.cardCells.keys)
        downAt = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, b.center.x, b.center.y)
        pass(25)
        for (i in 1..12) {
            touch(MotionEvent.ACTION_MOVE, b.center.x + (x - b.center.x) * i / 12, b.center.y)
            pass(1)
        }
        if (Drags.now == null) wrong += "the drag never started: $id at $b"
        // Nothing may jump under the finger when a drag starts.
        val c = Drags.cardCells[id]
        if (c != null && c.width > 100f && abs(c.center.y - b.center.y) > 2f)
            wrong += "the rows moved as $id was picked up: $b to $c"
        // A finger is never quite still.
        repeat(rest) {
            touch(MotionEvent.ACTION_MOVE, x + it % 2, b.center.y)
            pass(1)
        }
        touch(MotionEvent.ACTION_UP, x, b.center.y)
        pass(40)
    }

    /** Holds [id], drags it through [by], rests [rest] steps at the last, then goes to [end] (if any) and lets go. */
    private fun dragBy(
        id: String,
        by: List<Offset>,
        rest: Int,
        end: Offset? = null,
        from: Offset? = null,
        held: () -> Unit = {},
    ) {
        var p = from ?: Drags.cardCells[id]!!.center
        downAt = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, p.x, p.y)
        pass(25)
        fun to(q: Offset) {
            for (i in 1..10) {
                touch(MotionEvent.ACTION_MOVE, p.x + (q.x - p.x) * i / 10, p.y + (q.y - p.y) * i / 10)
                pass(1)
            }
            p = q
        }
        by.forEach { to(it) }
        repeat(rest) {
            touch(MotionEvent.ACTION_MOVE, p.x + it % 2, p.y)
            pass(1)
        }
        held()
        end?.let {
            to(it)
            pass(5)
        }
        touch(MotionEvent.ACTION_UP, p.x, p.y)
        pass(40)
    }

    private fun onScreen(id: String): Boolean =
        Drags.cardCells[id]?.let { it.width > 100f && it.left >= -1f && it.right <= 721f } == true

    private val wrong = ArrayList<String>()

    private fun check(what: String, id: String, first: Boolean, row: Int) {
        val rows = RowsView.shownRows
        val faults =
            listOfNotNull(
                if (Drags.now != null) "still being dragged" else null,
                if (Nav.page != 0) "page " + Nav.page else null,
                if (Store.layout.pageCount != 2) "pages " + Store.layout.pageCount else null,
                if (id != rows.getOrNull(row)?.let { if (first) it.firstOrNull() else it.lastOrNull() }) "not put there"
                else null,
                if (!onScreen(id)) "not in view: " + Drags.cardCells[id] else null,
            )
        if (faults.isNotEmpty()) wrong += what + " ($id): " + faults.joinToString(", ") + "; rows " + rows
    }

    /** The rows as they start: the ten most used in view, sorted. */
    private fun again() {
        Drags.cancel()
        Phone.chooseCardOrder(CardRows.MOST_USED)
        val ids = (1..20).map { "f$it" }
        Store.update { it.copy(cardItems = ids, cardSplit = -1, spots = emptyMap(), pageCount = 2) }
        Nav.home()
        pass(30)
        Store.update { it.trimPages().newPage() }
        pass(10)
    }

    /** One screen for them all: the stand-in phone's clock doesn't carry over to a second. */
    @Test
    fun anAppGoesToTheFirstAndLastPlaceOfEitherRow() {
        open()
        fun go(what: String, row: Int, from: Int, first: Boolean) {
            again()
            val id = RowsView.shownRows[row][from]
            dragAlong(id, if (first) 8f else 712f, 90)
            check(what, id, first, row)
        }
        go("to the end of row 1", 0, 1, first = false)
        go("to the end of row 2", 1, 0, first = false)
        go("to the start of row 1", 0, 3, first = true)
        go("to the start of row 2", 1, 3, first = true)
        // From the far end all the way back.
        go("to the end, then back", 1, 0, first = false)
        val id = RowsView.shownRows[1].last()
        if (onScreen(id)) {
            dragAlong(id, 8f, 120)
            check("back to the start of row 2", id, true, 1)
        }
        // While one is held over another place, the others have already moved along; let go, they stay so.
        fun place(i: String) = Drags.cardCells[i]?.center ?: Offset.Zero
        fun near(a: Offset, b: Offset) = (a - b).getDistance() < 4f
        again()
        val two = RowsView.shownRows[1]
        val was = two.take(5).map { place(it) }
        dragBy(two[1], listOf(was[3]), 25) {
            if (!near(place(two[2]), was[1]) || !near(place(two[3]), was[2]))
                wrong += "the next ones didn't move along: " + two.take(5).map { it to place(it) } + " from " + was
            if (!near(place(two[0]), was[0]) || !near(place(two[4]), was[4]))
                wrong += "ones out of the way moved: " + two.take(5).map { it to place(it) } + " from " + was
        }
        if (RowsView.shownRows[1] != listOf(two[0], two[2], two[3], two[1]) + two.drop(4))
            wrong += "not where the gap was: " + RowsView.shownRows[1] + " from " + two
        // And back to the left.
        dragBy(two[1], listOf(was[0]), 25) {
            if (!near(place(two[0]), was[1])) wrong += "the first one didn't move along: " + place(two[0])
        }
        if (RowsView.shownRows[1] != listOf(two[1], two[0], two[2], two[3]) + two.drop(4))
            wrong += "not put back at the start: " + RowsView.shownRows[1]
        // Into the other row: that one makes room, and its own closes up.
        again()
        val (one, other) = RowsView.shownRows
        val top = one.take(4).map { place(it) }
        val low = other.take(5).map { place(it) }
        dragBy(one[1], listOf(low[2]), 25) {
            if (Drags.now == null) wrong += "lost on the way to the other row"
            if (!near(place(one[2]), top[1]))
                wrong += "its own row didn't close up: " + place(one[2]) + " not " + top[1]
            if (!near(place(other[2]), low[3]) || !near(place(other[1]), low[1]))
                wrong += "the other row didn't make room: " + other.take(5).map { it to place(it) } + " from " + low
        }
        if (RowsView.shownRows != listOf(one - one[1], other.take(2) + one[1] + other.drop(2)))
            wrong += "not put in the other row: " + RowsView.shownRows
        // Picked up and put down where it was: nothing changes, and the rows go on sorting themselves.
        again()
        val same = RowsView.shownRows
        dragBy(same[1][2], listOf(place(same[1][2]) + Offset(30f, 0f)), 5)
        if (RowsView.shownRows != same || Phone.cardOrder != CardRows.MOST_USED)
            wrong += "put back down, yet changed: " + RowsView.shownRows
        // An app dropped in a folder in the rows, as KueTV into Kue: the folder keeps still, outlined, and takes it.
        fun withApp(): List<List<String>> {
            again()
            val top = (1..8).map { "f$it" }
            val low = listOf("f9", "app:z", "f10", "f11", "f12", "f13", "f14")
            Phone.chooseCardOrder(CardRows.OWN)
            Store.update { l ->
                l.copy(
                    home =
                        l.home
                            .filter { it !is AppItem || it.key != "z" }
                            .map { if (it is FolderItem) it.copy(apps = it.apps - "z") else it } + AppItem("z"),
                    dock = l.dock.filter { "z" !in it.keysIn() },
                    cardItems = top + low,
                    cardSplit = top.size,
                )
            }
            pass(20)
            return RowsView.shownRows
        }
        fun took(folder: String, what: String, rows: List<List<String>>) {
            val apps = Store.layout.folder(folder)?.apps.orEmpty()
            if ("z" !in apps || Store.layout.hasIcon("z"))
                wrong += "$what: not in the folder, " + apps + "; rows " + RowsView.shownRows
            if (RowsView.shownRows != rows.map { it - "app:z" })
                wrong += "$what: the rows changed to " + RowsView.shownRows
            if (Drags.now != null || RowsView.into != null || RowsView.moving != null) wrong += "$what: not finished"
        }
        var rows = withApp()
        val next = place("f10")
        dragBy("app:z", listOf(next), 25) {
            if (!near(place("f10"), next) || RowsView.into != "f10")
                wrong += "the folder didn't wait for it: " + place("f10") + " from " + next + ", into " + RowsView.into
        }
        took("f10", "the next folder", rows)
        // One further along, past two others; and one behind it.
        rows = withApp()
        dragBy("app:z", listOf(place("f12") - Offset(10f, 0f)), 25)
        took("f12", "a folder further along", rows)
        rows = withApp()
        dragBy("app:z", listOf(place("f9") + Offset(10f, 0f)), 25)
        took("f9", "the folder before it", rows)
        // One in the other row.
        rows = withApp()
        dragBy("app:z", listOf(place(rows[0][2])), 25)
        took(rows[0][2], "a folder in the other row", rows)
        // Past the middle of a folder it still moves along, and stays an icon of its own.
        rows = withApp()
        dragBy("app:z", listOf(place("f11") + Offset(50f, 0f)), 25)
        if (RowsView.shownRows[1] != listOf("f9", "f10", "f11", "app:z", "f12", "f13", "f14"))
            wrong += "past a folder: " + RowsView.shownRows[1]
        // Right to the end of its row, sliding past folders that don't take it on the way.
        rows = withApp()
        dragBy("app:z", listOf(Offset(712f, place("app:z").y)), 90)
        if (RowsView.shownRows[1] != rows[1] - "app:z" + "app:z")
            wrong += "to the end past folders: " + RowsView.shownRows[1]
        // Beside a folder in the other row: held there a moment, that row makes room.
        rows = withApp()
        val third = rows[0][2]
        dragBy("app:z", listOf(place(third) - Offset(55f, 0f)), 30)
        if (RowsView.shownRows[0] != rows[0].take(2) + "app:z" + rows[0].drop(2))
            wrong += "beside a folder in the other row: " + RowsView.shownRows[0]
        // From the dock.
        rows = withApp()
        Store.update { it.placeInDock("app:z", 0, null, Phone.dockMax) }
        pass(20)
        dragBy("app:z", listOf(place("f11")), 25, from = Drags.cells["app:z"]!!.bounds.center)
        took("f11", "from the dock", rows)
        Store.update { l -> l.copy(home = l.home.filter { it.id != "app:z" }) }
        // Down to the dock, and up out of the rows to the side for the next page: both still work.
        again()
        val down = RowsView.shownRows[0][2]
        dragBy(down, listOf(Offset(Drags.cardCells[down]!!.center.x, Drags.dockArea.center.y)), 20)
        if (Store.layout.dock.none { it.id == down } || Drags.now != null)
            wrong += "$down didn't go in the dock: " + Store.layout.dock
        again()
        val away = RowsView.shownRows[0][2]
        dragBy(away, listOf(Offset(Drags.cardCells[away]!!.center.x, 420f), Offset(712f, 420f)), 26, Offset(360f, 420f))
        if (Store.layout.spots[away]?.page != 1)
            wrong += "$away didn't go to page 2: " + Store.layout.spots[away] + ", page " + Nav.page
        if (wrong.isNotEmpty())
            error(
                wrong.joinToString("\n") +
                    "\n" +
                    Report.text(activity).lines().filter { "drag" in it || "drop" in it }.joinToString("\n")
            )
    }
}
