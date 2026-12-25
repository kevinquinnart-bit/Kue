// v2026.12.25
package art.kquinn.kuephone

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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

/** Buttons in folders, among the apps: how they get in, how they stay there, and how they come out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolderButtonsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val calls = FolderItem("calls", "Phone & Messages", listOf("com.a/.A", "com.b/.B"))

    /** The Phone button in the dock over a folder and an app there. */
    private fun dock(): Layout =
        Layout(home = listOf(FolderItem("news", "News", listOf("com.n/.N"))), dock = listOf(AppItem("com.c/.C"), calls))
            .addPanelWidget("fn_phone", Layout.DOCK_PAGE)
            .let { it.intoDock(it.panelWidgets.keys.single()) }

    private val Layout.button: Int
        get() = panelWidgets.keys.single()

    @Before
    fun up() {
        Report.init(app)
        KueSettings.init(app)
        Phone.init(app)
        Pins.init(app)
        Store.init(app)
    }

    @After
    fun down() {
        Drags.cancel()
        Drags.cells.clear()
        Drags.dockArea = Rect.Zero
        Store.update { Layout() }
    }

    @Test
    fun oneGoesInAFolder() {
        val was = dock()
        val l = was.intoFolder(was.button, "calls")
        assertTrue(l.widgets.isEmpty())
        assertTrue(l.panelWidgets.isEmpty())
        assertEquals(calls.apps + "fn_phone", l.folder("calls")!!.apps)
        assertEquals("2 apps, 1 button", l.folder("calls")!!.holding())
        assertTrue(l.covers.isEmpty())
        // Only a button, and only into a folder.
        assertEquals(was, was.intoFolder(was.button, "nowhere"))
        val clock = was.addPanelWidget(Panels.TIME, 0)
        assertEquals(clock, clock.intoFolder(clock.panelWidgets.entries.first { it.value == Panels.TIME }.key, "calls"))
        // In another folder after that, it is only there.
        assertFalse("fn_phone" in l.addToFolder("fn_phone", "news").folder("calls")!!.apps)
        assertTrue(l.outOfFolders("fn_phone").folders().none { "fn_phone" in it.apps })
    }

    private fun Layout.folders() = (home + dock).filterIsInstance<FolderItem>()

    /** One with a colour or a drawing of its own has them in the folder too. */
    @Test
    fun itLooksAsItDid() {
        val was = dock()
        val red = 0xFFE53935L
        val l = was.withStyle(was.button) { it.copy(fill = red, sign = "M4 4h16") }.intoFolder(was.button, "calls")
        assertEquals("M4 4h16", l.covers["fn_phone"]!!.sign)
        assertEquals(red, l.covers["fn_phone"]!!.fill)
        // One only sized is as they come.
        assertTrue(was.withStyle(was.button) { it.copy(size = 120) }.intoFolder(was.button, "calls").covers.isEmpty())
    }

    @Test
    fun itStaysThere() {
        val l = dock().let { it.intoFolder(it.button, "calls") }.folderApps("news", listOf("com.n/.N", "camera"))
        val kept = Layout.fromJson(l.toJson())!!
        assertEquals(calls.apps + "fn_phone", kept.folder("calls")!!.apps)
        // An app taken off the phone goes; it doesn't.
        assertEquals(listOf("com.a/.A", "fn_phone"), l.prune(setOf("com.a/.A")).folder("calls")!!.apps)
        assertTrue(Gone.missing(l, setOf("com.a/.A", "com.b/.B", "com.c/.C", "com.n/.N")).isEmpty())
        // Sorted into folders: with the news in one, and with no news on the phone at all.
        val facts = listOf(Categories.Facts("com.n/.N", "BBC News", "bbc.mobile.news.uk", -1, false, false, emptySet()))
        var n = 0
        val sorted = Categories.layoutFrom(l, facts) { "new" + n++ }
        assertEquals(listOf("com.n/.N", "camera"), sorted.folders().single { it.name == "News" }.apps)
        assertEquals(calls.apps + "fn_phone", sorted.folder("calls")!!.apps)
        val none = Categories.layoutFrom(l, emptyList()) { "new" + n++ }
        assertEquals(listOf("camera"), none.folders().single { it.name == "News" }.apps)
        // Opened up, only its apps are icons on the page.
        assertEquals(listOf("app:com.n/.N"), l.takeApart("news").home.map { it.id })
    }

    @Test
    fun itsNameIsItsOwnUntilItIsGivenOne() {
        assertEquals("Phone", Apps.labelOf("fn_phone"))
        assertEquals("Camera", Apps.labelOf(Panels.CAMERA))
        assertEquals("", Apps.labelOf("com.x/.X"))
        Phone.rename("fn_phone", "Ring")
        assertEquals("Ring", Apps.labelOf("fn_phone"))
        Phone.rename("fn_phone", null)
    }

    private fun drag(x: Float, y: Float) {
        Drags.startWidget(Store.layout.button, Offset(360f, 1260f), Rect(280f, 1190f, 440f, 1330f))
        Drags.moveWidget(Offset(x, y))
    }

    /** Dragged from the dock's line of buttons down onto the folder under it. */
    @Test
    fun draggedOnTheFolder() {
        Store.update { dock() }
        val was = Store.layout
        Drags.dockArea = Rect(0f, 1180f, 720f, 1510f)
        Drags.cells["app:com.c/.C"] = CellPlace(Zone.DOCK, 0, Rect(160f, 1350f, 300f, 1500f))
        Drags.cells["calls"] = CellPlace(Zone.DOCK, 1, Rect(300f, 1350f, 440f, 1500f))
        // Over an app it is only over the dock, and a drag cut off leaves it all as it was.
        drag(230f, 1400f)
        assertNull(Drags.folder)
        Drags.moveWidget(Offset(310f, 1490f))
        assertEquals("calls", Drags.folder)
        Drags.cancel()
        assertNull(Drags.folder)
        assertEquals(was, Store.layout)
        // Past it and back is no longer over it.
        drag(370f, 1400f)
        Drags.moveWidget(Offset(370f, 1260f))
        assertNull(Drags.folder)
        Drags.moveWidget(Offset(370f, 1400f))
        Drags.dropWidget()
        assertNull(Drags.folder)
        assertNull(Nav.resizing)
        assertEquals("fn_phone", Store.layout.folder("calls")!!.apps.last())
        assertTrue(Store.layout.widgets.isEmpty())
        // Out again: a button in the dock, where its folder is.
        assertTrue(FolderButtons.docked("calls"))
        FolderButtons.takeOut("fn_phone", dock = true)
        assertEquals(calls.apps, Store.layout.folder("calls")!!.apps)
        assertEquals(Layout.DOCK_PAGE, Store.layout.slotOf(Store.layout.button)!!.page)
    }
}
