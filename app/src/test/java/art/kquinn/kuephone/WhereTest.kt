// v2026.12.25
package art.kquinn.kuephone

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What is moved is seen where it went, nothing else is pushed out of sight, and a folder that goes can come back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WhereTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val g = GridSize(rows = 4, cols = 5, rowDp = 60f)
    private val money = FolderItem("money", "Money & Crypto", listOf("com.a/.A", "com.b/.B", "com.c/.C"))
    private val cell = Rect(144f, 1350f, 288f, 1500f)

    @Before
    fun up() {
        Report.init(app)
        KueSettings.init(app)
        Phone.init(app)
        Pins.init(app)
        Store.init(app)
        Phone.chooseDockRows(2)
        Phone.chooseDockExpand(true)
        Phone.chooseOnePage(false)
        Store.grid = g
        Nav.home()
        Nav.page = 0
        Nav.goToPage = null
        RowsView.reveal = null
        Ui.say("")
        Drags.homeArea = Rect(0f, 0f, 720f, 1180f)
        Drags.dockArea = Rect(0f, 1180f, 720f, 1510f)
        for (n in 0..2) Drags.grids[n] = Rect(0f, 0f, 720f, 1180f)
    }

    @After
    fun down() {
        Drags.cancel()
        Drags.cells.clear()
        Drags.grids.clear()
        Drags.homeArea = Rect.Zero
        Drags.dockArea = Rect.Zero
        Store.grid = null
        Store.swap(Layout())
        Lost.forget()
        Nav.home()
        Ui.say("")
    }

    /** [n] apps on page 1, and the folder in the dock after an app. */
    private fun page(n: Int): Layout {
        val apps = (0 until n).map { AppItem("app$it") }
        Store.update {
            Layout(
                home = apps,
                dock = listOf(AppItem("web"), money),
                spots = apps.withIndex().associate { (i, a) -> a.id to Spot(0, i / 5, i % 5) },
                pageCount = 1,
                gridded = true,
            )
        }
        Drags.cells["money"] = CellPlace(Zone.DOCK, 1, cell)
        return Store.layout
    }

    /** Picked up, taken by way of [by] to [to], and let go. */
    private fun drag(id: String, to: Offset, by: Offset = to) {
        Drags.start(Store.layout.item(id)!!, false, Drags.cells[id]!!.bounds.center)
        Drags.move(by)
        Drags.move(to)
        Drags.drop()
        assertNull(Drags.now)
    }

    @Test
    fun outOfTheDockItIsOnThePageByTheFinger() {
        page(2)
        drag("money", Offset(700f, 1100f))
        assertEquals(Spot(0, 3, 4), Store.layout.spots["money"])
        assertEquals(listOf("app:web"), Store.layout.dock.map { it.id })
        assertEquals("on page 1", Where.words("money"))
        assertNull(Nav.goToPage)
        assertEquals("", Ui.told)
    }

    @Test
    fun aFullPageSendsItToTheNextWhichIsTurnedTo() {
        val was = page(20)
        drag("money", Offset(300f, 600f))
        assertEquals(1, Store.layout.spots["money"]!!.page)
        assertEquals(1, Nav.goToPage)
        assertEquals("That page is full, so Money & Crypto is on page 2.", Ui.told)
        // No app went to make way for it.
        assertEquals(was.spots, Store.layout.spots - "money")
        // With the home screen kept to one page it is asked first, and meanwhile it is where it was.
        Store.update { was }
        Phone.chooseOnePage(true)
        drag("money", Offset(300f, 600f))
        assertEquals(was, Store.layout)
        assertEquals(Sheet.MorePages, Nav.sheet)
    }

    @Test
    fun aFullPageWithRowsOfAppsHasItInThem() {
        page(0)
        val rows = (1..6).map { FolderItem("f$it", "Folder $it", listOf("x$it", "y$it")) }
        Store.update {
            it.copy(
                home = rows,
                widgets = listOf(WidgetSlot(KueCard.ID, 240, 100, 0, 0, 0)),
                cardItems = rows.map { f -> f.id },
                cardSplit = 3,
                panels = emptyList(),
                panelWidgets = mapOf(KueCard.ID to Panels.ROWS),
            )
        }
        assertNull(Store.layout.widgets.toString(), Store.layout.occupancy(g).firstFree(0))
        drag("money", Offset(300f, 40f))
        assertTrue(Store.layout.toString(), "money" in Store.layout.cardItems)
        assertEquals("money", RowsView.reveal)
        assertEquals("This page is full, so Money & Crypto is in your rows of apps.", Ui.told)
        assertEquals("in your rows of apps", Where.words("money"))
        assertEquals(1, Store.layout.pageCount)
    }

    @Test
    fun inTheDockItIsNeverPutOutOfSight() {
        val was = page(2)
        // The second row comes up under the finger as it is picked up. Let go there and then, it is where it was.
        Drags.start(money, false, cell.center)
        Drags.cells["money"] = CellPlace(Zone.DOCK, 1, cell.translate(0f, -156f))
        Drags.cells["dslot:6"] = CellPlace(Zone.DOCK, 6, cell)
        Drags.move(cell.center + Offset(12f, 6f))
        Drags.drop()
        assertEquals(was, Store.layout)
        // Between its rows, or on its edge: the same.
        drag("money", Offset(600f, 1185f), by = Offset(600f, 1300f))
        assertEquals(was, Store.layout)
        assertFalse(Nav.dockOpen)
        // Put in the second row on purpose, that row stays up.
        drag("money", cell.center, by = Offset(600f, 1300f))
        assertEquals(6, Store.layout.dock.indexOfFirst { it.id == "money" })
        assertTrue(Nav.dockOpen)
        assertTrue(Ui.told, "in the dock" in Ui.told)
    }

    @Test
    fun ontoAnotherOnAFullPageTheyChangePlaces() {
        val was = page(20)
        Drags.cells["app:app7"] = CellPlace(Zone.HOME, 7, Rect(288f, 295f, 432f, 590f), spot = Spot(0, 1, 2))
        drag("money", Offset(292f, 400f))
        assertEquals(Spot(0, 1, 2), Store.layout.spots["money"])
        assertEquals(listOf("app:web", "app:app7"), Store.layout.dock.map { it.id })
        assertEquals("App7 is in the dock now.".lowercase(), ("App7" + Ui.told).lowercase())
        assertEquals(was.spots - "app:app7", Store.layout.spots - "money")
        // From the rows of apps the other goes there.
        val l = was.copy(widgets = listOf(WidgetSlot(KueCard.ID, 100, 100, 1, 0, 0)), cardItems = listOf("app:app3"))
        val made = l.normalize(g).changePlaces("app:app3", "app:app7", g)
        assertEquals(listOf("app:app7"), made.cardItems)
        assertEquals(Spot(0, 1, 2), made.spots["app:app3"])
    }

    @Test
    fun fromAnotherPageTheOneThereStaysOnItsPage() {
        val l =
            Layout(home = listOf(AppItem("a"), AppItem("b")), pageCount = 2, gridded = true)
                .copy(spots = mapOf("app:a" to Spot(0, 0, 0), "app:b" to Spot(1, 2, 2)))
                .normalize(g)
        val m = l.moveTo("app:a", Spot(1, 2, 2), g)
        assertEquals(Spot(1, 2, 2), m.spots["app:a"])
        assertEquals(1, m.spots["app:b"]!!.page)
        // Beside where it was, not in the first corner.
        assertTrue(m.spots.toString(), m.spots["app:b"]!!.let { it.row in 1..3 && it.col in 1..3 })
    }

    @Test
    fun aDeletedFolderCanBePutBack() {
        page(2)
        assertTrue(Lost.folders.isEmpty())
        Store.update { it.remove("money") }
        assertEquals(listOf(money), Lost.folders)
        // Kept when KuePhone is closed.
        Store.init(app)
        assertEquals(listOf(money), Lost.folders)
        Lost.putBack(money)
        assertEquals(money, Store.layout.folder("money"))
        assertEquals(0, Store.layout.spots["money"]!!.page)
        assertTrue(Lost.folders.isEmpty())
        // Its apps in other folders since: there is nothing to put back.
        Store.update { it.remove("money").copy(home = it.home + FolderItem("bank", "Bank", money.apps)) }
        assertTrue(Lost.folders.isEmpty())
        // Undone is not gone.
        val was = page(2)
        Store.update { it.remove("money") }
        Store.update { was }
        assertTrue(Lost.folders.isEmpty())
    }

    @Test
    fun oneThatWentBeforeIsFoundInTheBackups() = runBlocking {
        val was = page(2)
        Backups.daily(app)
        Store.swap(was.remove("money"))
        assertTrue(Lost.folders.isEmpty())
        // Something open: it waits.
        Nav.settings = true
        Lost.look(app)
        assertNull(Nav.sheet)
        Nav.settings = false
        Lost.look(app)
        assertTrue(Nav.sheet.toString(), Nav.sheet is Sheet.FoldersBack)
        assertEquals(listOf(money), Lost.folders)
        // Asked once.
        Nav.sheet = null
        Lost.look(app)
        assertNull(Nav.sheet)
        Lost.putBack(Lost.folders.first())
        assertEquals(money, Store.layout.folder("money"))
    }

    /** The layout locked: something pulled says so, and one tap lets it go. Never on the Simple home screen. */
    @Test
    fun pulledWithTheLayoutLockedItSaysSo() {
        assertFalse(LayoutLock.pulled(Offset(300f, 600f)))
        assertEquals("", LayoutLock.note)
        Phone.chooseLayoutLocked(true)
        assertEquals("On, so nothing can be moved", LayoutLock.note)
        assertTrue(LayoutLock.pulled(Offset(300f, 600f)))
        assertTrue(LayoutLock.asked)
        LayoutLock.unlock()
        assertFalse(Phone.layoutLocked)
        assertFalse(LayoutLock.asked)
        // It is locked for good; and left for the one before it, that is not locked, even as kept by an earlier
        // version.
        SimpleLayout.use(app)
        assertTrue(Phone.layoutLocked)
        assertFalse(LayoutLock.pulled(Offset(300f, 600f)))
        val kept = app.getSharedPreferences("iphone", 0)
        val look = JSONObject(kept.getString("before", null)!!)
        look.remove("locked")
        kept.edit().putString("before", look.toString()).commit()
        IPhoneLayout.leave(app)
        assertFalse(SimpleLayout.on)
        assertFalse(Phone.layoutLocked)
    }

    /** Whatever became of the last drag, with no finger on the screen there is none. */
    @Test
    fun aNewTouchFindsNothingStillBeingDragged() {
        val was = page(2)
        Drags.start(money, false, cell.center)
        Drags.move(Offset(300f, 600f))
        RowsView.moving = CardMove("money", 0, 1)
        Drags.fresh()
        assertNull(Drags.now)
        assertNull(RowsView.moving)
        assertEquals(was, Store.layout)
    }

    @Test
    fun theReportSaysWhereEachFolderIs() {
        page(2)
        assertTrue(Where.folders(), "Money & Crypto (3) dock 2" in Where.folders())
        drag("money", Offset(700f, 1100f))
        assertTrue(Where.folders(), "Money & Crypto (3) page 1 row 4 col 5" in Where.folders())
        assertTrue("not locked" in Report.text(app))
    }
}
