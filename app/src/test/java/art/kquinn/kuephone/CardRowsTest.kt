// v2026.12.26
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Kue card's rows: any number in each, sorted or as placed. */
class CardRowsTest {
    private val card = WidgetSlot(KueCard.ID, 300, 100, Layout.FEED_PAGE)
    private val g = GridSize(8, 5)

    private fun folders(n: Int) = (1..n).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }

    private fun ids(rows: List<List<Item>>) = rows.map { r -> r.map { it.id } }

    @Test
    fun theMostUsedAreAllInViewFirst() {
        // f20 is used most, then f19...
        val items = folders(20)
        val facts = CardRows.Facts(uses = { it.id.drop(1).toInt() })
        val rows = ids(CardRows.arrange(items, CardRows.MOST_USED, false, 2, 1, -1, facts))
        // The Most used folder has the first place, so four then five are in view.
        assertEquals(listOf("f20", "f19", "f18", "f17"), rows[0].take(4))
        assertEquals(listOf("f16", "f15", "f14", "f13", "f12"), rows[1].take(5))
        assertEquals("f11", rows[0][4])
        assertEquals(items.map { it.id }.toSet(), rows.flatten().toSet())
        assertEquals(20, rows.flatten().size)
        // One row: all of them in it, in order.
        assertEquals(
            listOf((20 downTo 1).map { "f$it" }),
            ids(CardRows.arrange(items, CardRows.MOST_USED, false, 1, 1, -1, facts)),
        )
    }

    /** The folders opened most are all in view first, and apps come after every folder, however much they are used. */
    @Test
    fun theMostUsedFoldersFirst() {
        val apps = (21..24).map { AppItem("$it") }
        val items = apps + folders(7)
        val facts =
            CardRows.Facts(uses = { if (it is AppItem) it.key.toInt() else it.id.drop(1).toInt() })
        val all = (7 downTo 1).map { "f$it" } + (24 downTo 21).map { "app:$it" }
        assertEquals(listOf(all), ids(CardRows.arrange(items, CardRows.FOLDERS, false, 1, 0, -1, facts)))
        // After the Most used folder: four, then five under them, whatever was asked for in the other orders.
        for (above in listOf(true, false)) {
            val rows = ids(CardRows.arrange(items, CardRows.FOLDERS, above, 2, 1, -1, facts))
            assertEquals(listOf("f7", "f6", "f5", "f4"), rows[0].take(4))
            assertEquals(listOf("f3", "f2", "f1", "app:24", "app:23"), rows[1].take(5))
            assertEquals(items.size, rows.flatten().size)
        }
        assertEquals(CardRows.NAMES.indices.toSet(), CardRows.CHOICES.toSet())
    }

    @Test
    fun theOtherOrders() {
        val items =
            listOf(
                FolderItem("n", "News", listOf("x")),
                AppItem("bolt"),
                FolderItem("a", "AI", listOf("y")),
                AppItem("zoom"),
            )
        val label = { i: Item -> if (i is FolderItem) i.name else (i as AppItem).key }
        val facts =
            CardRows.Facts(
                recent = { if (it.id == "app:zoom") 0 else if (it.id == "n") 1 else Int.MAX_VALUE },
                uses = { if (it.id == "a") 5 else 0 },
                installed = { if (it.id == "app:bolt") 9 else 1 },
                label = label,
            )
        fun one(order: Int) = ids(CardRows.arrange(items, order, false, 1, 0, -1, facts)).single()
        assertEquals(listOf("a", "app:bolt", "n", "app:zoom"), one(CardRows.A_TO_Z))
        assertEquals(listOf("app:zoom", "n", "a", "app:bolt"), one(CardRows.RECENT))
        assertEquals("app:bolt", one(CardRows.NEWEST).first())
        assertEquals(items.map { it.id }, one(CardRows.OWN))
        // Folders above, apps below.
        assertEquals(
            listOf(listOf("a", "n"), listOf("app:bolt", "app:zoom")),
            ids(CardRows.arrange(items, CardRows.A_TO_Z, true, 2, 0, -1, facts)),
        )
        // A new app not opened yet is first in the second row.
        val new = CardRows.Facts(uses = { 1 }, fresh = { it.id == "app:zoom" })
        assertEquals(listOf("app:zoom"), ids(CardRows.arrange(items, CardRows.MOST_USED, false, 2, 1, -1, new))[1])
    }

    @Test
    fun oneRowCanHoldFarMoreThanTheOther() {
        val f = folders(12)
        var l = Layout(home = f, widgets = listOf(card), cardItems = f.map { it.id }, gridded = true).normalize(g)
        // Kept as shown, six and six, then four from the second row moved to the first, one by one.
        l = l.keepRows(listOf(f.take(6).map { it.id }, f.drop(6).map { it.id })).normalize(g)
        for (id in listOf("f7", "f8", "f9", "f10")) l = l.intoCard(id, row = 0).normalize(g)
        fun rows(x: Layout) =
            ids(
                CardRows.arrange(
                    x.cardItems.map { x.item(it)!! },
                    CardRows.OWN,
                    false,
                    2,
                    1,
                    x.cardSplit,
                    CardRows.Facts(),
                )
            )
        assertEquals(listOf((1..10).map { "f$it" }, listOf("f11", "f12")), rows(l))
        // Saved and read back the same.
        assertEquals(l, Layout.fromJson(l.toJson()))
        // Before one in the second row: into the second row.
        val back = l.intoCard("f1", before = "f11", row = 1).normalize(g)
        assertEquals(listOf((2..10).map { "f$it" }, listOf("f1", "f11", "f12")), rows(back))
        // Every one out of the second row, and one put back in it.
        val all = l.intoCard("f11", row = 0).intoCard("f12", row = 0).normalize(g)
        assertEquals(listOf(12, 0), rows(all).map { it.size })
        assertEquals(listOf(11, 1), rows(all.intoCard("f3", row = 1).normalize(g)).map { it.size })
        // One taken out of the card, or off the phone: the rest stay in their rows.
        assertEquals(listOf(9, 2), rows(l.outOfCard("f2").normalize(g)).map { it.size })
        assertEquals(listOf(9, 2), rows(l.prune(l.keys() - setOf("a2", "b2")).normalize(g)).map { it.size })
    }

    @Test
    fun theOthersMoveAlongForTheOneDragged() {
        val rows = listOf(listOf("a", "b", "c", "d"), listOf("x", "y"))
        val rest = listOf("a", "c", "d")
        // b, from second place, onto c: c moves back into b's place; on to d; then back onto a.
        assertEquals(2, CardMove.place(rest, "c", 1))
        assertEquals(listOf("a", "c", "b", "d"), CardMove("b", 0, 2).made(rows) { it }[0])
        assertEquals(3, CardMove.place(rest, "d", 2))
        assertEquals(0, CardMove.place(rest, "a", 1))
        // Into the other row, onto y: y moves along, and the row it left closes up.
        assertEquals(1, CardMove.place(listOf("x", "y"), "y", null))
        assertEquals(listOf(listOf("a", "c", "d"), listOf("x", "b", "y")), CardMove("b", 1, 1).made(rows) { it })
        assertEquals(null, CardMove.place(rest, "not here", 1))
    }

    @Test
    fun aFolderTakesAnAppOnItsMiddleAndMovesAlongAtItsSides() {
        // The app is second; the folder after it.
        val rest = listOf("a", "folder", "c")
        assertEquals(1 to true, CardMove.byFolder(rest, "folder", 1, 0.5f))
        assertEquals(1 to false, CardMove.byFolder(rest, "folder", 1, 0.1f))
        assertEquals(2 to false, CardMove.byFolder(rest, "folder", 1, 0.9f))
        // Coming back from the right.
        assertEquals(2 to true, CardMove.byFolder(rest, "folder", 3, 0.5f))
        assertEquals(1 to false, CardMove.byFolder(rest, "folder", 3, 0.1f))
        // From the other row: the middle leaves the rows as they are.
        assertEquals(null to true, CardMove.byFolder(rest, "folder", null, 0.5f))
    }

    @Test
    fun anAppDraggedOutOfAFolderSitsBesideItInTheCard() {
        val f = folders(3)
        val l =
            Layout(home = f, widgets = listOf(card), cardItems = f.map { it.id }, cardSplit = 2, gridded = true)
                .normalize(g)
        val m = l.besideFolder("a2", "f2").normalize(g)
        assertEquals(listOf("f1", "f2", "app:a2", "f3"), m.cardItems)
        assertEquals(3, m.cardSplit)
        assertTrue("a2" in m.folder("f2")!!.apps)
        // The same icon is never there twice, even from a damaged save.
        assertEquals(1, m.copy(home = m.home + AppItem("a2")).normalize(g).home.count { it.id == "app:a2" })
    }
}
