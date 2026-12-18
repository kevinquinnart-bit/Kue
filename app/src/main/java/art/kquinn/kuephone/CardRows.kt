package art.kquinn.kuephone

/**
 * The Kue card's rows of apps and folders (v3, 18 December 2026: an app held on the middle of a folder goes in it; v2, 18 December 2026: the others
 * move along for one being dragged; v1, 16 December
 * 2026). Kevin, 22:45: "I really don't see why there should be
 * [a] limit on the amount of apps or folders put in each row ... Perhaps add a few auto sort row selections. But
 * generally the default will be that folders with most used apps go first."
 *
 * Each row holds any number and swipes sideways. The rows sort themselves in one of the orders here, or stand just as
 * they were put ([OWN]), where each row keeps its own apps however many there are. Only what is shown is sorted: the
 * order things were placed in is kept for [OWN]. Pure Kotlin, so it is tested on a computer.
 */
object CardRows {
    const val MOST_USED = 0
    const val RECENT = 1
    const val NEWEST = 2
    const val A_TO_Z = 3
    const val OWN = 4

    val NAMES = listOf("Most used first", "Recently opened", "Newest first", "A to Z", "My own order")

    /** How many show across at once; the rest of a row swipes along. */
    const val ACROSS = 5

    /** What sorting needs to know about an app or folder; a folder answers for all its apps together. */
    class Facts(
        val uses: (Item) -> Int = { 0 },
        /** 0 the last opened, then 1, 2...; a big number when not opened lately. */
        val recent: (Item) -> Int = { Int.MAX_VALUE },
        val installed: (Item) -> Long = { 0L },
        val label: (Item) -> String = { it.id },
        /** A new app not opened yet: first in the last row, where it is seen, until it is opened. */
        val fresh: (Item) -> Boolean = { false },
    )

    /**
     * [placed] shared over [count] rows. [lead] places at the start of the first row are already taken (the Most used
     * folder). [foldersAbove] puts folders in the first row and single apps in the second. [split] is how many of
     * [placed] the first row holds in [OWN] order (-1: not set, shared evenly). Always gives [count] rows; one can be empty.
     */
    fun arrange(placed: List<Item>, order: Int, foldersAbove: Boolean, count: Int, lead: Int, split: Int, facts: Facts): List<List<Item>> {
        if (order == OWN) return when {
            count <= 1 -> listOf(placed)
            split in 0..placed.size -> listOf(placed.take(split), placed.drop(split))
            else -> halves(placed, lead)
        }
        val sorted = sorted(placed, order, facts)
        val new = sorted.filter(facts.fresh)
        val rest = sorted.filterNot(facts.fresh)
        if (count <= 1) return listOf(new + rest)
        val (folders, apps) = rest.partition { it is FolderItem }
        val rows = when {
            foldersAbove && folders.isNotEmpty() && (apps.isNotEmpty() || new.isNotEmpty()) -> listOf(folders, apps)
            order == A_TO_Z -> halves(rest, lead)
            else -> dealt(rest, lead)
        }
        return listOf(rows[0], new + rows[1])
    }

    private fun sorted(items: List<Item>, order: Int, f: Facts): List<Item> = when (order) {
        MOST_USED -> items.sortedByDescending { f.uses(it) }
        RECENT -> items.sortedWith(compareBy<Item> { f.recent(it) }.thenByDescending { f.uses(it) })
        NEWEST -> items.sortedByDescending { f.installed(it) }
        else -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { f.label(it) })
    }

    /** The first half in the first row, the rest in the second; the first row fills the screen's width first. */
    private fun halves(items: List<Item>, lead: Int): List<List<Item>> {
        val first = (maxOf(ACROSS, (items.size + lead + 1) / 2) - lead).coerceAtLeast(0)
        return listOf(items.take(first), items.drop(first))
    }

    /**
     * Dealt a screen's width at a time, first row then second, so the top ones are all in view in the two rows before
     * anything is swiped.
     */
    private fun dealt(items: List<Item>, lead: Int): List<List<Item>> {
        val rows = listOf(ArrayList<Item>(), ArrayList())
        items.forEachIndexed { i, item -> rows[((i + lead) / ACROSS) % 2] += item }
        return rows
    }
}

/**
 * One being dragged along the card's rows: it has place [index] of [row], counted without it, and the others move along to
 * make room while the finger is still down (Kevin, 18 December 2026, 15:23: "the next app in line should move along").
 */
data class CardMove(val id: String, val row: Int, val index: Int) {
    /** [rows] (by id) as they will be when it is let go. */
    fun <T> made(rows: List<List<T>>, idOf: (T) -> String): List<List<T>> {
        val one = rows.flatten().firstOrNull { idOf(it) == id } ?: return rows
        return rows.mapIndexed { r, list ->
            val rest = list.filter { idOf(it) != id }
            if (r != row) rest else rest.toMutableList().also { it.add(index.coerceIn(0, rest.size), one) }
        }
    }

    companion object {
        /**
         * The place to give the dragged one when the finger is on [under], one of [rest] (its row without it). [now] is
         * its place in that row already, or null when it is coming from the other row. It always takes the place under
         * the finger, so the one there moves towards where it came from.
         */
        fun place(rest: List<String>, under: String, now: Int?): Int? {
            val j = rest.indexOf(under)
            return if (j < 0) null else if (now != null && j >= now) j + 1 else j
        }

        /** How much of a folder's width, at each side, moves it along; the middle takes the app in. */
        const val SIDE = 0.25f

        /**
         * An app held over a folder, [folder] in [rest], [across] of the way over it (0 its left edge, 1 its right).
         * Kevin, 18 December 2026, 15:51, on KueTV beside his Kue folder: "Can't drag + drop into folder as moving". Over
         * its middle the folder stays still and takes the app (second value true); over a side the app goes beside it.
         * The place is null when the rows should stay as they are.
         */
        fun byFolder(rest: List<String>, folder: String, now: Int?, across: Float): Pair<Int?, Boolean> {
            val j = rest.indexOf(folder)
            return when {
                j < 0 -> null to false
                across < SIDE -> j to false
                across > 1 - SIDE -> j + 1 to false
                // Waiting just beside it, on the side it came from, so the folder doesn't move.
                now == null -> null to true
                else -> (if (j >= now) j else j + 1) to true
            }
        }
    }
}

/** Takes [ids] out of the Kue card's rows; everything else stays in its own row. */
fun Layout.cardWithout(ids: Set<String>): Layout = copy(
    cardItems = cardItems.filter { it !in ids },
    cardSplit = if (cardSplit < 0) -1 else cardItems.take(cardSplit).count { it !in ids },
)

/** The card's rows kept just as they show now ([rows], by id), ready to be changed by hand. */
fun Layout.keepRows(rows: List<List<String>>): Layout {
    val shown = rows.flatten().filter { it in cardItems }.distinct()
    val kept = shown + cardItems.filter { it !in shown }
    return copy(cardItems = kept, cardSplit = if (rows.size < 2) -1 else rows[0].count { it in cardItems })
}
