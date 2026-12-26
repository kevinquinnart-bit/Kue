// v2026.12.26
package art.kquinn.kuephone

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A row of apps put on a page from Add. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddTest {
    private val g = GridSize(rows = 8, cols = 5, rowDp = 90f)

    @Before
    fun up() {
        val app: Application = RuntimeEnvironment.getApplication()
        KueSettings.init(app)
        Phone.init(app)
        Store.init(app)
        Store.grid = g
    }

    /** One row, no taller than that needs, on the page it was asked for; a second is another of them. */
    @Test
    fun aRowOfApps() {
        Store.swap(Layout(panels = emptyList()))
        val id = PanelsSheet.put(Panels.APPS, 0)
        AppsBox.start(id)
        val l = Store.layout
        assertEquals("Row of apps", Panels.name(Panels.APPS))
        assertEquals(Panels.APPS, l.panelWidgets[id])
        assertEquals(1, l.boxRowsFor(id))
        assertEquals(0, l.slotOf(id)?.page)
        assertTrue("${l.slotOf(id)}", l.slotOf(id)!!.heightDp < Panels.startHeight(Panels.APPS))
        val two = PanelsSheet.put(Panels.APPS, 0)
        AppsBox.start(two)
        assertTrue(two != id && Store.layout.panelWidgets.values.count { it == Panels.APPS } == 2)
    }

    /** Quick dial goes on the page with everything else that is there kept. */
    @Test
    fun quickDial() {
        Store.swap(Layout(panels = emptyList()).addPanelFitting(Panels.WEATHER, 0, g).normalize(g))
        val id = PanelsSheet.put(Panels.DIAL, 0)
        assertEquals(setOf(Panels.WEATHER, Panels.DIAL), Store.layout.panelWidgets.values.toSet())
        assertEquals(0, Store.layout.slotOf(id)?.page)
    }
}
