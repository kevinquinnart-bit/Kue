// v2026.12.24
package art.kquinn.kuephone

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dashboard's boxes sharing its height, and the page the dashboard has round it. */
class SharesTest {
    private val auto = listOf(false, false, false)

    /**
     * One pulled taller takes from the others alike, down to the least they are drawn at, and only then gives way
     * itself.
     */
    @Test
    fun theOthersMakeWay() {
        val need = listOf(100, 200, 100)
        val least = need.map { (it * Shares.LEAST).toInt() }
        // Room for all of it: just as wanted.
        assertEquals(listOf(120, 200, 100), giveWay(420, listOf(120, 200, 100), least, auto, 0))
        // 30 short: the other two give 20 and 10.
        assertEquals(listOf(150, 180, 90), giveWay(420, listOf(150, 200, 100), least, auto, 0))
        // As far as it goes: they are at their least, and the one pulled has the rest.
        val most = giveWay(420, listOf(400, 200, 100), least, auto, 0)
        assertEquals(listOf(180, 160, 80), most)
        // Left as they come, before one set by hand.
        assertEquals(
            listOf(150, 160, 90),
            giveWay(400, listOf(150, 200, 110), listOf(80, 160, 90), listOf(true, false, false)).let {
                listOf(it[0], it[1], it[2])
            },
        )
        // Hardly any room at all: all of them alike, and never more than there is.
        val tiny = giveWay(100, need, least, auto)
        assertEquals(100, tiny.sum())
        assertTrue(tiny[1] > tiny[0] && tiny.all { it > 0 })
        for (room in 1..500 step 7) assertEquals(
            room,
            giveWay(room, listOf(150, 200, 100), least, listOf(true, false, true), 2).sum().let {
                if (room >= 450) room else it
            },
        )
    }

    /** Let go of, the edge of a line stays where it was pulled to: what is spare goes to the others. */
    @Test
    fun theOnePulledKeepsItsHeight() {
        assertEquals(
            listOf(120, 80),
            shareSpare(200, listOf(120, 40), listOf(true, true), listOf(true, false), held = 0),
        )
        assertEquals(
            listOf(160, 40),
            shareSpare(200, listOf(120, 40), listOf(true, true), listOf(true, false), held = 1),
        )
        assertEquals(listOf(200), shareSpare(200, listOf(120), listOf(true), listOf(true), held = 0))
    }

    /**
     * The dashboard runs from the foot of what is over it to the top of what is under it, and that sits at the foot of
     * the page.
     */
    @Test
    fun noDeadSpaceRoundTheDashboard() {
        Phone.chooseCardApps(true)
        try {
            val g = GridSize(rows = 8, cols = 5, rowDp = 76f)
            val l =
                Layout(
                    panelWidgets = mapOf(-1001 to Panels.TOOLS, -1002 to Panels.TIME),
                    widgets =
                        listOf(
                            WidgetSlot(KueCard.ID, 454, 100, 0, 1, 0),
                            WidgetSlot(-1001, 50, 100, 0, 7, 0),
                            WidgetSlot(-1002, 70, 100, 0, 0, 0),
                        ),
                )
            val d = l.drawnOn(0, g)
            assertEquals(0f, d.getValue(-1002).sits, 0.01f)
            assertEquals(70f, d.getValue(-1002).tall, 0.01f)
            assertEquals(8 * 76f, 7 * 76f + d.getValue(-1001).let { it.sits + it.tall }, 0.01f)
            val card = d.getValue(KueCard.ID)
            assertEquals(70f, 76f + card.sits, 0.01f)
            assertEquals(8 * 76f - 50f, 76f + card.sits + card.tall, 0.01f)
            // Two buttons beside each other under it, one taller.
            val two =
                l.copy(
                    panelWidgets = mapOf(-1001 to Panels.SEARCH, -1002 to Panels.CAMERA),
                    widgets =
                        listOf(
                            WidgetSlot(KueCard.ID, 530, 100, 0, 0, 0),
                            WidgetSlot(-1001, 50, 40, 0, 7, 0),
                            WidgetSlot(-1002, 70, 40, 0, 7, 2),
                        ),
                )
            val e = two.drawnOn(0, g)
            assertEquals(26f, e.getValue(-1001).sits, 0.01f)
            assertEquals(6f, e.getValue(-1002).sits, 0.01f)
            assertEquals(7 * 76f + 6f, e.getValue(KueCard.ID).tall, 0.01f)
        } finally {
            Phone.chooseCardApps(false)
        }
        // Without apps in it, it is as tall as what it shows, where it was put.
        val g = GridSize(rows = 8, cols = 5, rowDp = 76f)
        assertEquals(
            0f,
            Layout(widgets = listOf(WidgetSlot(KueCard.ID, 200, 100, 0, 2, 0))).drawnOn(0, g).getValue(KueCard.ID).sits,
            0.01f,
        )
    }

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
