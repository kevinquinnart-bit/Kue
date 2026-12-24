// v2026.12.24
package art.kquinn.kuephone

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** The bar of Search, Camera and Settings kept by an earlier version. */
class SharesTest {
    /** A bar kept with room of its own round it is read back as it was drawn, once. */
    @Test
    fun theBarFillsItsPlace() {
        val l =
            Layout(
                panelWidgets = mapOf(-1001 to Panels.TOOLS, -1002 to Panels.TIME),
                widgets = listOf(WidgetSlot(-1001, 90, 100, 0, 3, 0), WidgetSlot(-1002, 90, 100, 0, 0, 0)),
            )
        val old = JSONObject(l.toJson()).put("v", 1).toString()
        assertEquals(listOf(KueCard.BAR_DP + Phone.gapUnderDp, 90), Layout.fromJson(old)!!.widgets.map { it.heightDp })
        assertEquals(l, Layout.fromJson(l.toJson()))
    }
}
