// v2026.12.26
package art.kquinn.kuephone

import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Something in the grid or the dock: an app, or a folder of apps. */
sealed class Item {
    abstract val id: String
}

/** One app, by its key. */
data class AppItem(val key: String) : Item() {
    override val id: String
        get() = "app:$key"
}

/**
 * A folder: its own id, the name the person gave it, and its apps and buttons in order. [colour] is its background (0:
 * the standard dark), [look] how its icon is drawn (0: four apps, 1: nine apps, 2: the first app large), and [cover]
 * makes a tap open the first app while a swipe up opens the folder. A Smart Folder ([smart] the kind of app, such as
 * "News") takes new apps of that kind by itself; apps taken out of it are kept in [out] so they aren't put back.
 * [order] is how what is in it stands: as it was put, or sorted and kept so ([FolderOrder]).
 */
data class FolderItem(
    override val id: String,
    val name: String,
    val apps: List<String>,
    val colour: Long = 0L,
    val look: Int = 0,
    val cover: Boolean = false,
    val smart: String = "",
    val out: List<String> = emptyList(),
    val edge: Long = 0L,
    val shape: Int = 0,
    val order: Int = FolderOrder.OWN,
) : Item()

/** Where a new home screen page starts. Never drawn. */
data class PageBreak(override val id: String) : Item()

/**
 * An empty place on the home screen. Left where an app or folder was dragged from, and put before one dropped further
 * along a page, so everything stays where it was put. Drawn as an empty cell.
 */
data class Gap(override val id: String) : Item()

/** The app keys an item holds: one for an app, a folder's apps, none for a page break. */
fun Item.keysIn(): List<String> =
    when (this) {
        is AppItem -> listOf(key)
        is FolderItem -> apps
        is PageBreak -> emptyList()
        is Gap -> emptyList()
    }

/**
 * An Android widget: Android's own number for it, how tall it is drawn, how much of the width it takes (25 to 100 per
 * cent; narrower widgets sit side by side), and which page it is on. A Kue panel shorter than its rows sits [down] dp
 * below the top of them (below 0: above it, in what the panel over it leaves), and hangs [over] dp below the last of
 * them, in what the one under it leaves at its top; so it can go anywhere on the page: see Stack.kt.
 */
data class WidgetSlot(
    val widgetId: Int,
    val heightDp: Int,
    val widthPct: Int = 100,
    val page: Int = 0,
    val row: Int = -1,
    val col: Int = -1,
    val down: Int = 0,
    val over: Int = 0,
) {
    /** The same on whole rows. */
    fun onRows(): WidgetSlot = copy(down = 0, over = 0)
}

/**
 * Where an app or folder sits on the home screen: its page, row and column. Every app keeps its exact place, so adding
 * a widget or moving one app never shifts the others.
 */
data class Spot(val page: Int, val row: Int, val col: Int)

/**
 * The home grid: [rows] by [cols] on every page, [topRows] of them at the top of the first page kept for the search bar
 * or banner and [bottomRows] at its foot for the search bar there, and one row's height in dp ([rowDp]), which turns a
 * widget's height into rows.
 */
data class GridSize(
    val rows: Int,
    val cols: Int,
    val topRows: Int = 0,
    val rowDp: Float = 60f,
    val bottomRows: Int = 0,
) {
    /** The first row things can go in on page [p]. */
    fun top(p: Int): Int = if (p == 0) topRows else 0

    /** One past the last row things can go in on page [p]. */
    fun end(p: Int): Int = if (p == 0) rows - bottomRows else rows
}

/** The two places an app or folder can sit. */
enum class Zone {
    HOME,
    DOCK,
}

/**
 * What is on the home screen, kept apart from Android so it can be tested on a computer: the widgets at the top, the
 * grid of apps and folders under them, and the dock along the bottom.
 *
 * Every change gives back a new [Layout]; nothing is changed in place. An app is known by its key ([Apps.keyOf]). An
 * app has at most one icon of its own, on the home screen or in the dock, and is in at most one folder; it can have
 * both.
 */
data class Layout(
    val widgets: List<WidgetSlot> = emptyList(),
    val home: List<Item> = emptyList(),
    val dock: List<Item> = emptyList(),
    /** Pop-up widgets: an app's key and the widget that rises when its icon is swiped up. */
    val shutters: Map<String, Int> = emptyMap(),
    /** Each home app's and folder's place (see [Spot]); [pageCount] home pages; [gridded] once places are kept. */
    val spots: Map<String, Spot> = emptyMap(),
    val pageCount: Int = 1,
    val gridded: Boolean = false,
    /** Apps and folders shown in the Kue card's rows instead of in the grid, in their order there. */
    val cardItems: List<String> = emptyList(),
    /**
     * How many of [cardItems] are in the card's first row when the rows stand as they were put; the rest are in the
     * second. -1: shared evenly.
     */
    val cardSplit: Int = -1,
    /**
     * The Kue card's panels that show, in the order they show ([Panels.ALL]); kept with the home screen, so each
     * profile has its own.
     */
    val panels: List<String> = PANELS_START,
    /** How each panel is drawn when it isn't as it starts out ([Panels.standard]). */
    val panelLooks: Map<String, PanelLook> = emptyMap(),
    /** Kue panels put on a page on their own, like widgets: their widget number (below -1000) and which panel. */
    val panelWidgets: Map<Int, String> = emptyMap(),
    /** Quick dial: the contacts (their ids) on the card's quick-dial panel, in their order, as many as wanted. */
    val dial: List<Long> = emptyList(),
    /** Quick dial panels on their own: each one's own people, by its widget number. */
    val dials: Map<Int, List<Long>> = emptyMap(),
    /** How many across each quick dial shows (0: the card's; else a panel's widget number); 3 when not set. */
    val dialAcross: Map<Int, Int> = emptyMap(),
    /** Rows of people the card's quick dial shows before a "+N" that opens everyone. */
    val dialRows: Int = 2,
    /**
     * Each quick dial's photo size (0 smaller, 1 standard, 2 larger, 3 largest, 4 as big as its place), by the same ids
     * as [dialAcross].
     */
    val dialPhoto: Map<Int, Int> = emptyMap(),
    /** How big each quick dial's names are, where they don't go by their photos, by the same ids. */
    val dialName: Map<Int, Int> = emptyMap(),
    /** A quick dial too full for its page carries on in another on the next page: from one to the next ([flowDial]). */
    val dialNext: Map<Int, Int> = emptyMap(),
    /** Apps and folders boxes ([AppsBox]): each one's things ("f:" folder id, "a:" app key) by its widget number. */
    val boxes: Map<Int, List<String>> = emptyMap(),
    /** Each apps and folders box's rows (1 or 2). */
    val boxRows: Map<Int, Int> = emptyMap(),
    /** How each panel on its own is dressed, when changed ([PanelStyle]), by its widget number. */
    val panelStyles: Map<Int, PanelStyle> = emptyMap(),
    /** What each bar of buttons has on it, when that isn't what it came with ([BarSet]), by its widget number. */
    val bars: Map<Int, BarSet> = emptyMap(),
    /** The boxes with several things in them, by their widget number: what is in each, and where ([Tiles]). */
    val inside: Map<Int, Tiles> = emptyMap(),
    /**
     * Whether the small ones together in them have been made grids ([evened]): not in one kept by an earlier version.
     */
    val grids: Boolean = true,
    /**
     * The height of a row the widgets were last fitted to, in dp (0: not known), so they keep their share of the page
     * when it changes ([refit]).
     */
    val fitDp: Float = 0f,
    /** And how many rows there were. */
    val fitRows: Int = 0,
    /** Apps with a cover of the person's own in place of their icon ([AppCover]), by app. */
    val covers: Map<String, AppCover> = emptyMap(),
) {
    /** The people on quick dial [id] (0: the card's own). */
    fun dialFor(id: Int): List<Long> = if (id == 0) dial else dials[id] ?: emptyList()

    /** Quick dial [id] with [people] on it, in that order. */
    fun withDial(id: Int, people: List<Long>): Layout =
        people.distinct().let { l -> if (id == 0) copy(dial = l) else copy(dials = dials + (id to l)) }

    fun acrossFor(id: Int): Int = (dialAcross[dialHead(id)] ?: 3).coerceIn(1, 5)

    fun photoStepFor(id: Int): Int = (dialPhoto[dialHead(id)] ?: 1).coerceIn(0, Dial.FILL)

    /** How big the names on quick dial [id] were made; null while they go by their photos. */
    fun nameFor(id: Int): Int? = dialName[dialHead(id)]?.coerceIn(8, 32)

    fun boxFor(id: Int): List<String> = boxes[id] ?: emptyList()

    fun boxRowsFor(id: Int): Int = (boxRows[id] ?: 2).coerceIn(1, 2)

    companion object {
        /** The dock holds five, as on the phone. */
        const val DOCK_MAX = 5
        /** The most the dock can ever hold (7 across, 2 rows). */
        const val DOCK_LIMIT = 14
        const val WIDGET_MIN_DP = 48
        const val WIDGET_MAX_DP = 1400
        const val WIDGET_MIN_PCT = 25
        /** Widgets on this "page" are on the feed, left of the home screen. */
        const val FEED_PAGE = -1
        /** A widget in the dock bar. */
        const val DOCK_PAGE = -2
        /** The tallest a widget is made when it is put in the dock. */
        const val DOCK_WIDGET_DP = 160
        const val WIDGET_STEP_DP = 40
        val PANELS_START = Panels.START

        /** Reads a layout saved by [toJson]. Null when there is nothing readable. */
        fun fromJson(text: String?): Layout? {
            if (text.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(text)
                fun items(name: String): List<Item> {
                    val a = o.optJSONArray(name) ?: return emptyList()
                    return (0 until a.length()).mapNotNull { i ->
                        val x = a.getJSONObject(i)
                        when (x.optString("t")) {
                            "app" -> AppItem(x.getString("k"))
                            "page" -> PageBreak(x.getString("id"))
                            "gap" -> Gap(x.getString("id"))
                            "folder" -> {
                                val apps = x.optJSONArray("a") ?: JSONArray()
                                FolderItem(
                                    x.getString("id"),
                                    x.optString("n", "Folder"),
                                    (0 until apps.length()).map { apps.getString(it) },
                                    colour = x.optLong("c", 0L),
                                    look = x.optInt("l", 0),
                                    cover = x.optBoolean("cv", false),
                                    smart = x.optString("sm", ""),
                                    out =
                                        x.optJSONArray("out")?.let { o -> (0 until o.length()).map { o.getString(it) } }
                                            ?: emptyList(),
                                    edge = x.optLong("e", 0L),
                                    shape = x.optInt("sh", 0),
                                    order = x.optInt("o", FolderOrder.OWN),
                                )
                            }
                            else -> null
                        }
                    }
                }
                val w = o.optJSONArray("widgets") ?: JSONArray()
                val sh = o.optJSONObject("shutters") ?: JSONObject()
                val sp = o.optJSONObject("spots") ?: JSONObject()
                Layout(
                        widgets =
                            (0 until w.length()).map {
                                val x = w.getJSONObject(it)
                                WidgetSlot(
                                    x.getInt("id"),
                                    x.optInt("h", 160),
                                    x.optInt("w", 100).coerceIn(5, 100),
                                    x.optInt("p", 0).coerceAtLeast(DOCK_PAGE),
                                    x.optInt("r", -1),
                                    x.optInt("c", -1),
                                    x.optInt("d", 0),
                                    x.optInt("o", 0),
                                )
                            },
                        home = items("home"),
                        dock = items("dock").take(DOCK_LIMIT),
                        shutters = sh.keys().asSequence().associateWith { sh.getInt(it) },
                        spots =
                            sp.keys().asSequence().associateWith { k ->
                                sp.getJSONArray(k).let { a -> Spot(a.getInt(0), a.getInt(1), a.getInt(2)) }
                            },
                        pageCount = o.optInt("pages", 1).coerceAtLeast(1),
                        gridded = o.optBoolean("grid", false),
                        fitDp = o.optDouble("fit", 0.0).toFloat(),
                        fitRows = o.optInt("fitRows", 0),
                        covers =
                            o.optJSONObject("covers")?.let { c ->
                                c.keys()
                                    .asSequence()
                                    .mapNotNull { k -> c.optJSONObject(k)?.let { k to AppCover.fromJson(it) } }
                                    .toMap()
                            } ?: emptyMap(),
                        cardItems =
                            o.optJSONArray("card")?.let { a -> (0 until a.length()).map { a.getString(it) } }
                                ?: emptyList(),
                        cardSplit = o.optInt("split", -1),
                        // Saved by an earlier version, before the panels were split (no "pv"): turned into today's
                        // panels.
                        // From before they had switches at all: as that version's health and agenda switches were.
                        panels =
                            (o.optJSONArray("panels")?.let { a -> (0 until a.length()).map { a.getString(it) } }).let {
                                saved ->
                                if (saved != null && o.optInt("pv", 1) >= 2)
                                    saved.filter { Panels.known(it) }.distinct()
                                else
                                    Panels.upgrade(
                                        saved
                                            ?: listOf("time", "health", "diary").filter {
                                                it != "health" || Phone.cardSteps
                                            }
                                    )
                            },
                        panelWidgets =
                            o.optJSONObject("pw")?.let { pw ->
                                pw.keys()
                                    .asSequence()
                                    .mapNotNull { k -> k.toIntOrNull()?.let { it to pw.getString(k) } }
                                    .filter { Panels.known(it.second) }
                                    .toMap()
                            } ?: emptyMap(),
                        panelLooks =
                            o.optJSONObject("looks")?.let { lo ->
                                lo.keys()
                                    .asSequence()
                                    .filter { Panels.known(it) }
                                    .associateWith { k -> PanelLook.fromJson(lo.optJSONObject(k), k) }
                            } ?: emptyMap(),
                        dial =
                            o.optJSONArray("dial")?.let { a -> (0 until a.length()).map { a.getLong(it) } }
                                ?: emptyList(),
                        dials =
                            o.optJSONObject("dials")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k ->
                                        k.toIntOrNull()?.let { id ->
                                            d.optJSONArray(k)?.let { a ->
                                                id to (0 until a.length()).map { a.getLong(it) }
                                            }
                                        }
                                    }
                                    .toMap()
                            } ?: emptyMap(),
                        dialAcross =
                            o.optJSONObject("dialx")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k -> k.toIntOrNull()?.let { it to d.getInt(k) } }
                                    .toMap()
                            } ?: emptyMap(),
                        dialRows = o.optInt("dialr", 2).coerceIn(1, 6),
                        boxes =
                            o.optJSONObject("boxes")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k ->
                                        k.toIntOrNull()?.let { id ->
                                            d.optJSONArray(k)?.let { a ->
                                                id to (0 until a.length()).map { a.getString(it) }
                                            }
                                        }
                                    }
                                    .toMap()
                            } ?: emptyMap(),
                        boxRows =
                            o.optJSONObject("boxr")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k -> k.toIntOrNull()?.let { it to d.getInt(k) } }
                                    .toMap()
                            } ?: emptyMap(),
                        inside =
                            o.optJSONObject("in")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k ->
                                        k.toIntOrNull()?.let { id -> Tiles.fromJson(d.opt(k))?.let { id to it } }
                                    }
                                    .toMap()
                            } ?: emptyMap(),
                        grids = o.optBoolean("grids", false),
                        bars =
                            o.optJSONObject("bars")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k ->
                                        k.toIntOrNull()?.let { id ->
                                            d.optJSONObject(k)?.let { id to BarSet.fromJson(it) }
                                        }
                                    }
                                    .toMap()
                            } ?: emptyMap(),
                        dialNext =
                            o.optJSONObject("dialn")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k -> k.toIntOrNull()?.let { it to d.getInt(k) } }
                                    .toMap()
                            } ?: emptyMap(),
                        dialPhoto =
                            o.optJSONObject("dialp")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k -> k.toIntOrNull()?.let { it to d.getInt(k) } }
                                    .toMap()
                            } ?: emptyMap(),
                        dialName =
                            o.optJSONObject("dialw")?.let { d ->
                                d.keys()
                                    .asSequence()
                                    .mapNotNull { k -> k.toIntOrNull()?.let { it to d.getInt(k) } }
                                    .toMap()
                            } ?: emptyMap(),
                    )
                    .let { l -> l.copy(panelStyles = l.stylesFrom(o.optJSONObject("styles"))) }
                    .let { if (o.optInt("v", 1) < 2) it.barsAsDrawn() else it }
            }
                .getOrNull()
        }

        /** How everything on it is dressed, read by what each is and whether it is in a box with others. */
        private fun Layout.stylesFrom(o: JSONObject?): Map<Int, PanelStyle> {
            if (o == null) return emptyMap()
            val within = inside.values.flatMap { it.ids }.toSet()
            return o.keys()
                .asSequence()
                .mapNotNull { k ->
                    val id = k.toIntOrNull()
                    val s = o.optJSONObject(k)
                    if (id == null || s == null) null else id to PanelStyle.fromJson(s, small(id), id in within)
                }
                .toMap()
        }

        private fun itemJson(item: Item): JSONObject =
            when (item) {
                is AppItem -> JSONObject().put("t", "app").put("k", item.key)
                is FolderItem ->
                    JSONObject()
                        .put("t", "folder")
                        .put("id", item.id)
                        .put("n", item.name)
                        .put("a", JSONArray(item.apps))
                        .put("c", item.colour)
                        .put("l", item.look)
                        .put("cv", item.cover)
                        .put("sm", item.smart)
                        .put("out", JSONArray(item.out))
                        .put("e", item.edge)
                        .put("sh", item.shape)
                        .put("o", item.order)
                is PageBreak -> JSONObject().put("t", "page").put("id", item.id)
                is Gap -> JSONObject().put("t", "gap").put("id", item.id)
            }
    }

    fun toJson(): String =
        JSONObject()
            .put("v", 2)
            .put(
                "widgets",
                JSONArray(
                    widgets.map {
                        JSONObject()
                            .put("id", it.widgetId)
                            .put("h", it.heightDp)
                            .put("w", it.widthPct)
                            .put("p", it.page)
                            .put("r", it.row)
                            .put("c", it.col)
                            .put("d", it.down)
                            .also { x -> if (it.over > 0) x.put("o", it.over) }
                    }
                ),
            )
            .put(
                "spots",
                JSONObject().also { o ->
                    spots.forEach { (k, s) -> o.put(k, JSONArray(listOf(s.page, s.row, s.col))) }
                },
            )
            .put("pages", pageCount)
            .put("fit", fitDp.toDouble())
            .put("fitRows", fitRows)
            .put("covers", JSONObject().also { o -> covers.forEach { (k, v) -> o.put(k, v.toJson()) } })
            .put("grid", gridded)
            .put("card", JSONArray(cardItems))
            .put("split", cardSplit)
            .put("panels", JSONArray(panels))
            .put("pv", 2)
            .put("looks", JSONObject().also { o -> panelLooks.forEach { (k, v) -> o.put(k, v.toJson()) } })
            .put("pw", JSONObject().also { o -> panelWidgets.forEach { (k, v) -> o.put(k.toString(), v) } })
            .put("dial", JSONArray(dial))
            .put("dials", JSONObject().also { o -> dials.forEach { (k, v) -> o.put(k.toString(), JSONArray(v)) } })
            .put("dialx", JSONObject().also { o -> dialAcross.forEach { (k, v) -> o.put(k.toString(), v) } })
            .put("dialr", dialRows)
            .put("boxes", JSONObject().also { o -> boxes.forEach { (k, v) -> o.put(k.toString(), JSONArray(v)) } })
            .put("boxr", JSONObject().also { o -> boxRows.forEach { (k, v) -> o.put(k.toString(), v) } })
            .put("in", JSONObject().also { o -> inside.forEach { (k, v) -> o.put(k.toString(), v.toJson()) } })
            .put("grids", grids)
            .put("styles", JSONObject().also { o -> panelStyles.forEach { (k, v) -> o.put(k.toString(), v.toJson()) } })
            .put("bars", JSONObject().also { o -> bars.forEach { (k, v) -> o.put(k.toString(), v.toJson()) } })
            .put("dialn", JSONObject().also { o -> dialNext.forEach { (k, v) -> o.put(k.toString(), v) } })
            .put("dialp", JSONObject().also { o -> dialPhoto.forEach { (k, v) -> o.put(k.toString(), v) } })
            .put("dialw", JSONObject().also { o -> dialName.forEach { (k, v) -> o.put(k.toString(), v) } })
            .put("home", JSONArray(home.map { itemJson(it) }))
            .put("dock", JSONArray(dock.map { itemJson(it) }))
            .put("shutters", JSONObject().also { o -> shutters.forEach { (k, v) -> o.put(k, v) } })
            .toString()

    // Finding things

    fun list(zone: Zone): List<Item> = if (zone == Zone.HOME) home else dock

    private fun with(zone: Zone, items: List<Item>): Layout =
        if (zone == Zone.HOME) copy(home = items) else copy(dock = items)

    /** Where the item with [id] sits: its zone and place. Null when it isn't in the grid or the dock. */
    fun where(id: String): Pair<Zone, Int>? {
        for (zone in Zone.entries) {
            val at = list(zone).indexOfFirst { it.id == id }
            if (at >= 0) return zone to at
        }
        return null
    }

    fun item(id: String): Item? = (home + dock).firstOrNull { it.id == id }

    fun folder(id: String): FolderItem? = item(id) as? FolderItem

    /** Every app key anywhere on the home screen: in the grid, the dock and inside folders. */
    fun keys(): Set<String> = (home + dock).flatMap { it.keysIn() }.toSet()

    fun contains(key: String): Boolean = key in keys()

    /** Whether the app [key] has an icon of its own, on the home screen or in the dock (in a folder or not). */
    fun hasIcon(key: String): Boolean = where(AppItem(key).id) != null

    /** The folder the app [key] is in, or null. */
    fun folderOf(key: String): FolderItem? =
        (home + dock).firstOrNull { it is FolderItem && key in it.apps } as? FolderItem

    // Moving

    /** Takes the item with [id] out of the grid or dock (its apps stay on the phone). */
    fun remove(id: String): Layout = copy(home = home.filter { it.id != id }, dock = dock.filter { it.id != id })

    /**
     * Moves the item with [id] to [index] in [zone], or puts [newItem] there when it isn't on the home screen yet
     * (dragged out of All apps). A full dock swaps: the item that was at the place goes back where the moved one came
     * from (or to the end of the grid when it came from All apps).
     */
    fun move(id: String, zone: Zone, index: Int, newItem: Item? = null, dockMax: Int = DOCK_MAX): Layout {
        val from = where(id)
        val moving = from?.let { list(it.first)[it.second] } ?: newItem ?: return this
        // An app with its own icon already isn't put down a second time.
        if (from == null && moving is AppItem && hasIcon(moving.key)) return this
        var next = remove(id)
        val target = next.list(zone).toMutableList()
        if (zone == Zone.DOCK && target.size >= dockMax) {
            val swapAt = index.coerceIn(0, target.size - 1)
            val pushed = target.removeAt(swapAt)
            target.add(swapAt, moving)
            next = next.with(zone, target)
            val back = from?.takeIf { it.first == Zone.HOME }
            val home = next.home.toMutableList()
            home.add((back?.second ?: home.size).coerceIn(0, home.size), pushed)
            return next.copy(home = home)
        }
        target.add(index.coerceIn(0, target.size), moving)
        return next.with(zone, target)
    }

    /**
     * Drops the item with [dragId] (or [newItem] from All apps) on the item [targetId]: an app on an app makes a folder
     * of the two where the target was; an app on a folder goes into it; a folder on anything just takes the target's
     * place.
     */
    fun dropOnto(dragId: String, targetId: String, folderId: String, newItem: Item? = null): Layout {
        if (dragId == targetId) return this
        val dragged = item(dragId) ?: newItem ?: return this
        val (zone, at) = where(targetId) ?: return this
        val target = list(zone)[at]
        if (dragged !is AppItem) return move(dragId, zone, at, newItem)
        return when (target) {
            is FolderItem -> {
                val inside = if (dragged.key in target.apps) target.apps else target.apps + dragged.key
                unfiled(dragged.key, targetId)
                    .replace(targetId, target.copy(apps = inside))
                    .leaveGap(dragId)
                    .tidyFolders()
            }
            is AppItem -> {
                if (target.key == dragged.key) return this
                val made = FolderItem(folderId, "Folder", listOf(target.key, dragged.key))
                val kept =
                    unfiled(target.key).unfiled(dragged.key).replace(targetId, made).leaveGap(dragId).tidyFolders()
                spots[targetId]?.let { s -> kept.copy(spots = kept.spots + (folderId to s)) } ?: kept
            }
            is PageBreak,
            is Gap -> this
        }
    }

    /** Puts [item] where the item with [id] is. */
    fun replace(id: String, item: Item): Layout =
        copy(home = home.map { if (it.id == id) item else it }, dock = dock.map { if (it.id == id) item else it })

    /**
     * Gives the app [key] an icon at the end of the grid, unless it has its own already. A folder it is in keeps it.
     */
    fun addApp(key: String): Layout = if (hasIcon(key)) this else copy(home = home + AppItem(key))

    // Folders

    /** Puts the app [key] in the folder [folderId], out of any other folder. An icon of its own stays where it is. */
    fun addToFolder(key: String, folderId: String): Layout {
        val f = folder(folderId) ?: return this
        if (key in f.apps) return this
        return unfiled(key, folderId).replace(folderId, f.copy(apps = f.apps + key, out = f.out - key)).tidyFolders()
    }

    /**
     * Takes [key] out of every folder but [except]; an icon of its own stays. A folder left empty is not tidied here.
     */
    fun unfiled(key: String, except: String = ""): Layout {
        val out = { list: List<Item> ->
            list.map {
                if (it is FolderItem && it.id != except && key in it.apps) it.copy(apps = it.apps - key).leaving(key)
                else it
            }
        }
        return copy(home = out(home), dock = out(dock))
    }

    /** Makes a new folder called [name] holding [key], where the app was (or at the end of the grid). */
    fun newFolder(key: String, folderId: String, name: String): Layout {
        val made = FolderItem(folderId, name.ifBlank { "Folder" }, listOf(key))
        val rest = unfiled(key).tidyFolders()
        return if (hasIcon(key)) rest.replace(AppItem(key).id, made) else rest.copy(home = rest.home + made)
    }

    fun renameFolder(folderId: String, name: String): Layout {
        val f = folder(folderId) ?: return this
        return replace(folderId, f.copy(name = name.trim().ifBlank { f.name }))
    }

    /** Takes [key] out of the folder [folderId] and puts it in the grid just after the folder. */
    fun outOfFolder(key: String, folderId: String): Layout {
        val f = folder(folderId) ?: return this
        if (key !in f.apps) return this
        val (zone, at) = where(folderId) ?: return this
        val left = f.apps - key
        val items = list(zone).toMutableList()
        items[at] = f.copy(apps = left).leaving(key)
        var next = with(zone, items)
        if (!hasIcon(key)) {
            val home = next.home.toMutableList()
            val after = if (zone == Zone.HOME) at + 1 else home.size
            home.add(after.coerceIn(0, home.size), AppItem(key))
            next = next.copy(home = home)
        }
        return next.tidyFolders()
    }

    /**
     * Gives [key] an icon of its own just after the folder [folderId] it is in, beside it in the Kue card's rows when
     * the folder is there. The folder keeps it.
     */
    fun besideFolder(key: String, folderId: String): Layout {
        val f = folder(folderId) ?: return this
        if (key !in f.apps || hasIcon(key)) return this
        val item = AppItem(key)
        val i = cardItems.indexOf(folderId)
        if (i >= 0)
            return intoCard(item.id, item, cardItems.getOrNull(i + 1), if (cardSplit < 0 || i < cardSplit) 0 else 1)
        val at = home.indexOfFirst { it.id == folderId }
        return copy(home = home.toMutableList().also { it.add(if (at < 0) it.size else at + 1, item) })
    }

    /**
     * Opens the folder up: its apps go where the folder was, in the grid or in the rows of apps, or into the grid from
     * the dock. Its buttons are put somewhere after.
     */
    fun takeApart(folderId: String): Layout {
        val f = folder(folderId) ?: return this
        val (zone, at) = where(folderId) ?: return this
        val apps = f.apps.filter { !hasIcon(it) && !isButton(it) }.map { AppItem(it) }
        if (zone == Zone.HOME) {
            val home = home.toMutableList()
            home.removeAt(at)
            home.addAll(at, apps)
            val i = cardItems.indexOf(folderId)
            if (i < 0) return copy(home = home)
            return copy(
                home = home,
                cardItems = cardItems.take(i) + apps.map { it.id } + cardItems.drop(i + 1),
                cardSplit = if (i < cardSplit) cardSplit - 1 + apps.size else cardSplit,
            )
        }
        return copy(dock = dock.filter { it.id != folderId }, home = home + apps)
    }

    /** An empty folder goes. One with a single app stays a folder, so every app has one. */
    fun tidyFolders(): Layout {
        val tidy = { list: List<Item> -> list.filter { it !is FolderItem || it.apps.isNotEmpty() } }
        return copy(home = tidy(home), dock = tidy(dock))
    }

    /** Takes off every app that is no longer on the phone ([installed] holds the keys that are). */
    fun prune(installed: Set<String>): Layout {
        val keep = { list: List<Item> ->
            list.mapNotNull {
                when (it) {
                    is AppItem -> if (it.key in installed) it else null
                    is FolderItem -> it.copy(apps = it.apps.filter { k -> k in installed || isButton(k) })
                    is PageBreak -> it
                    is Gap -> it
                }
            }
        }
        return copy(home = keep(home), dock = keep(dock)).tidyFolders()
    }

    /** Changes the folder [folderId] with [change] (its name, colour, look, cover). */
    fun setFolder(folderId: String, change: (FolderItem) -> FolderItem): Layout {
        val f = folder(folderId) ?: return this
        return replace(folderId, change(f))
    }

    /**
     * Makes the folder hold exactly [keys], in that order: apps added come out of any other folder (their own icons
     * stay); apps left out leave the folder (they stay in All apps).
     */
    fun folderApps(folderId: String, keys: List<String>): Layout {
        val f = folder(folderId) ?: return this
        val wanted = keys.distinct()
        var next = this
        for (k in wanted) if (k !in f.apps) next = next.unfiled(k, folderId)
        val now = next.folder(folderId) ?: return next
        val dropped = now.apps.filter { it !in wanted }
        val out = if (now.smart.isEmpty()) now.out else (now.out - wanted.toSet() + dropped).distinct()
        return next.replace(folderId, now.copy(apps = wanted, out = out)).tidyFolders()
    }

    /**
     * Moves the app [key] to place [to] inside the folder [folderId] (dragging inside an open folder), which stands as
     * it is put from then on.
     */
    fun folderMove(folderId: String, key: String, to: Int): Layout =
        setFolder(folderId) { f ->
            if (key !in f.apps) f
            else {
                val list = f.apps.toMutableList()
                list.remove(key)
                list.add(to.coerceIn(0, list.size), key)
                f.copy(apps = list, order = FolderOrder.OWN)
            }
        }

    /**
     * A widget dragged to [page] (the feed, the dock or a home page): it goes just before the widget [beforeId], or
     * after the last widget already on that page when [beforeId] is null.
     */
    fun placeWidget(widgetId: Int, page: Int, beforeId: Int?): Layout {
        val slot = widgets.firstOrNull { it.widgetId == widgetId } ?: return this
        val moved = slot.copy(page = page.coerceAtLeast(DOCK_PAGE))
        val rest = widgets.filter { it.widgetId != widgetId }.toMutableList()
        val before = beforeId?.let { b -> rest.indexOfFirst { it.widgetId == b } }?.takeIf { it >= 0 }
        val at = before ?: (rest.indexOfLast { it.page == moved.page } + 1).takeIf { it > 0 } ?: rest.size
        rest.add(at, moved)
        return copy(widgets = rest)
    }

    // Places on the page

    /** Takes [id] off, leaving an empty place on the home screen or in the dock, so nothing after it moves. */
    fun leaveGap(id: String, gapId: String = newGap()): Layout {
        val i = home.indexOfFirst { it.id == id }
        if (i >= 0) return copy(home = home.toMutableList().also { it[i] = Gap(gapId) }).trimGaps()
        val j = dock.indexOfFirst { it.id == id }
        if (j >= 0) return copy(dock = dock.toMutableList().also { it.removeAt(j) }).trimGaps()
        return remove(id)
    }

    /**
     * Puts [id] (or [newItem], dragged out of All apps) into place [at] of the dock, exactly there. An empty place
     * there is filled. Onto something, it goes in before it and the nearest empty place after (or else before) closes
     * up; with no empty place the dock is full and nothing changes. Where it came from is left empty, on the home
     * screen or in the dock.
     */
    fun placeInDock(id: String, at: Int, newItem: Item? = null, dockMax: Int = DOCK_MAX): Layout {
        val from = where(id)
        val moving = from?.let { list(it.first)[it.second] } ?: newItem ?: return this
        if (moving is PageBreak || moving is Gap) return this
        if (from == null && moving is AppItem && hasIcon(moving.key)) return this
        val h = home.toMutableList()
        val d = dock.toMutableList()
        if (from != null) {
            if (from.first == Zone.HOME) h[from.second] = Gap(newGap()) else d[from.second] = Gap(newGap())
        }
        val spot = at.coerceIn(0, (dockMax - 1).coerceAtLeast(0))
        while (d.size < spot) d.add(Gap(newGap()))
        if (spot < d.size && d[spot] is Gap) d[spot] = moving
        else {
            d.add(spot, moving)
            if (d.count { it !is Gap } > dockMax) return this
            if (d.size > dockMax) {
                val after = (spot + 1 until d.size).firstOrNull { d[it] is Gap }
                val before = (spot - 1 downTo 0).firstOrNull { d[it] is Gap }
                val close = after ?: before ?: return this
                d.removeAt(close)
            }
        }
        return copy(home = h, dock = d).trimGaps()
    }

    /**
     * Puts [id] (or [newItem], dragged out of All apps) at place [at] in the home list, after [pad] empty places: an
     * empty place there is filled; otherwise it goes in before what is there. Where it came from on the home screen is
     * left empty, so nothing else on the page moves.
     */
    fun placeAt(id: String, at: Int, pad: Int = 0, newItem: Item? = null): Layout {
        val from = where(id)
        val moving = from?.let { list(it.first)[it.second] } ?: newItem ?: return this
        if (from == null && moving is AppItem && hasIcon(moving.key)) return this
        val h = home.toMutableList()
        val d = dock.toMutableList()
        if (from != null) {
            if (from.first == Zone.HOME) h[from.second] = Gap(newGap()) else d.removeAt(from.second)
        }
        var i = at.coerceIn(0, h.size)
        repeat(pad.coerceAtLeast(0)) {
            h.add(i, Gap(newGap()))
            i++
        }
        if (i < h.size && h[i] is Gap) h[i] = moving else h.add(i, moving)
        return copy(home = h, dock = d).trimGaps()
    }

    /** Every empty place goes, on the home screen and in the dock: what is left closes up in order. */
    fun closeGaps(): Layout = copy(home = home.filter { it !is Gap }, dock = dock.filter { it !is Gap })

    /** Empty places with nothing after them on their page (before a page mark, or at the very end) go. */
    fun trimGaps(): Layout {
        val h = home.toMutableList()
        var i = h.size - 1
        while (i >= 0) {
            if (h[i] is Gap && (i == h.size - 1 || h[i + 1] is PageBreak)) h.removeAt(i)
            i--
        }
        // The dock: empty places at its end go.
        val d = dock.toMutableList()
        while (d.isNotEmpty() && d.last() is Gap) d.removeAt(d.size - 1)
        return if (h.size == home.size && d.size == dock.size) this else copy(home = h, dock = d)
    }

    // Moving several at once

    /**
     * Moves the apps and folders [ids] together, in their order on the screen, to place [index] of [zone] (counted as
     * the screen was before the move). The dock only takes them if they all fit in [dockMax].
     */
    fun moveGroup(ids: Collection<String>, zone: Zone, index: Int, dockMax: Int = DOCK_MAX): Layout {
        val set = ids.toSet()
        val moving = (home + dock).filter { it.id in set && it !is PageBreak && it !is Gap }
        if (moving.isEmpty()) return this
        val now = list(zone)
        val before = now.take(index.coerceIn(0, now.size)).count { it.id in set }
        val target = now.filter { it.id !in set }.toMutableList()
        if (zone == Zone.DOCK && target.count { it !is Gap } + moving.size > dockMax) return this
        // Empty places in the dock make room, from the end.
        while (zone == Zone.DOCK && target.size + moving.size > dockMax) {
            val g = target.indexOfLast { it is Gap }
            if (g < 0) break
            target.removeAt(g)
        }
        target.addAll((index - before).coerceIn(0, target.size), moving)
        val other = if (zone == Zone.HOME) Zone.DOCK else Zone.HOME
        return with(zone, target).with(other, list(other).filter { it.id !in set })
    }

    /**
     * Puts the apps of [ids] (apps and folders) into one new folder, where the first of them was on the home screen.
     */
    fun groupFolder(ids: Collection<String>, folderId: String, name: String): Layout {
        val set = ids.toSet()
        val apps = (home + dock).filter { it.id in set }.flatMap { it.keysIn() }.distinct()
        if (apps.size < 2) return this
        val rest = apps.fold(this) { acc, k -> acc.unfiled(k) }
        val first = home.indexOfFirst { it.id in set }
        val kept = rest.home.filter { it.id !in set }.toMutableList()
        val at = if (first < 0) kept.size else home.take(first).count { it.id !in set }
        kept.add(at.coerceIn(0, kept.size), FolderItem(folderId, name, apps))
        // The new folder takes the place of the first of them on the home screen.
        val place = home.firstOrNull { it.id in set }?.let { spots[it.id] }
        return copy(
                home = kept,
                dock = rest.dock.filter { it.id !in set },
                spots = if (place == null) spots else spots + (folderId to place),
            )
            .tidyFolders()
    }

    // Smart Folders

    /** Makes the folder [folderId] a Smart Folder for apps of [kind] ("" to stop), forgetting what was taken out. */
    fun smartFolder(folderId: String, kind: String): Layout =
        setFolder(folderId) { it.copy(smart = kind, out = emptyList()) }

    // Pages

    /** Adds an empty page at the end. */
    fun addPage(breakId: String): Layout = copy(home = home + PageBreak(breakId))

    /**
     * Takes page [pageIndex] away (the one that starts at the mark [breakId]): the mark goes, so its apps and folders
     * join the page before, its widgets move to the page before, and later widgets move back one page with their page.
     */
    fun removePage(breakId: String, pageIndex: Int): Layout =
        copy(
            home = home.filter { it.id != breakId },
            widgets = widgets.map { if (it.page >= pageIndex && it.page > 0) it.copy(page = it.page - 1) else it },
        )

    /** Sets (or with null, takes away) the pop-up widget for the app [key]. */
    fun shutter(key: String, widgetId: Int?): Layout =
        copy(shutters = if (widgetId == null) shutters - key else shutters + (key to widgetId))

    // Widgets

    /** Sets a widget's size: height in dp and width in per cent, within the limits. */
    fun sizeWidget(widgetId: Int, heightDp: Int, widthPct: Int): Layout =
        copy(
            widgets =
                widgets.map {
                    if (it.widgetId == widgetId)
                        it.copy(
                            heightDp = heightDp.coerceIn(WIDGET_MIN_DP, WIDGET_MAX_DP),
                            widthPct = widthPct.coerceIn(WIDGET_MIN_PCT, 100),
                        )
                    else it
                }
        )

    /** Moves a widget to another page. */
    fun widgetPage(widgetId: Int, page: Int): Layout =
        copy(
            widgets = widgets.map { if (it.widgetId == widgetId) it.copy(page = page.coerceAtLeast(DOCK_PAGE)) else it }
        )

    fun addWidget(slot: WidgetSlot): Layout =
        if (widgets.any { it.widgetId == slot.widgetId }) this
        else copy(widgets = widgets + slot.copy(heightDp = slot.heightDp.coerceIn(WIDGET_MIN_DP, WIDGET_MAX_DP)))

    fun removeWidget(widgetId: Int): Layout =
        copy(widgets = widgets.filter { it.widgetId != widgetId }, shutters = shutters.filterValues { it != widgetId })

    /** Makes the widget taller ([steps] above 0) or shorter, a step at a time, within the limits. */
    fun resizeWidget(widgetId: Int, steps: Int): Layout =
        copy(
            widgets =
                widgets.map {
                    if (it.widgetId == widgetId)
                        it.copy(
                            heightDp = (it.heightDp + steps * WIDGET_STEP_DP).coerceIn(WIDGET_MIN_DP, WIDGET_MAX_DP)
                        )
                    else it
                }
        )

    /** Moves the widget up (-1) or down (+1) among the widgets. */
    fun moveWidget(widgetId: Int, by: Int): Layout {
        val at = widgets.indexOfFirst { it.widgetId == widgetId }
        if (at < 0) return this
        val to = (at + by).coerceIn(0, widgets.size - 1)
        if (to == at) return this
        val list = widgets.toMutableList()
        val w = list.removeAt(at)
        list.add(to, w)
        return copy(widgets = list)
    }
}

/** Splitting the home screen's apps and folders over pages. */
object Paging {
    /**
     * One page: the places in the home list it shows, and the page mark it starts with (null for the first page, and
     * for pages made only because the one before was full).
     */
    data class Span(val range: IntRange, val breakId: String?)

    /**
     * The pages of [home]: a new page starts at every page mark, and when a page is full ([capacity] gives how many
     * items fit on page n, fewer where widgets sit) the rest carry on to the next page. Always at least one page.
     */
    fun pages(home: List<Item>, capacity: (Int) -> Int): List<Span> {
        val segments = ArrayList<Triple<Int, Int, String?>>()
        var start = 0
        var mark: String? = null
        home.forEachIndexed { i, item ->
            if (item is PageBreak) {
                segments += Triple(start, i, mark)
                mark = item.id
                start = i + 1
            }
        }
        segments += Triple(start, home.size, mark)
        val spans = ArrayList<Span>()
        for ((s, e, m) in segments) {
            var at = s
            var first = true
            do {
                val n = spans.size
                val cap = capacity(n).let { if (it <= 0 && n > 40) 1 else it.coerceAtLeast(0) }
                val end = minOf(e, at + cap)
                spans += Span(at until end, if (first) m else null)
                first = false
                at = end
            } while (at < e)
        }
        return spans
    }

    /** A split by count alone: [first] fit on page one, [per] on every other. */
    fun split(count: Int, first: Int, per: Int): List<IntRange> =
        pages(List(count) { AppItem("x$it") }) { if (it == 0) first else per }.map { it.range }

    /** Widgets packed into rows left to right: a row holds widgets until their widths pass 100 per cent. */
    fun widgetRows(slots: List<WidgetSlot>): List<List<WidgetSlot>> {
        val rows = ArrayList<List<WidgetSlot>>()
        var row = ArrayList<WidgetSlot>()
        var used = 0
        for (w in slots) {
            if (row.isNotEmpty() && used + w.widthPct > 100) {
                rows += row
                row = ArrayList()
                used = 0
            }
            row += w
            used += w.widthPct
        }
        if (row.isNotEmpty()) rows += row
        return rows
    }

    /** How tall the widgets on a page are together, in dp, with [gap] between rows. */
    fun widgetHeight(slots: List<WidgetSlot>, gap: Int): Int =
        widgetRows(slots).sumOf { r -> r.maxOf { it.heightDp } + gap }
}

/** The apps in All apps, grouped under their first letter (anything not A to Z under "#"), in A to Z order. */
object Alphabet {
    /** Small letters with no accents, so RTE finds RTÉ. */
    fun plain(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").trim().lowercase(Locale.ROOT)

    private val MARKS = Regex("\\p{Mn}+")

    /** Whether [name] has what was [typed] anywhere in it, accents or none. */
    fun has(name: String, typed: String): Boolean = plain(typed) in plain(name)

    fun letterOf(label: String): String {
        val c = label.trim().firstOrNull()?.uppercaseChar() ?: return "#"
        // Letters with accents go under their plain letter (É under E).
        val plain = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c
        return if (plain in 'A'..'Z') plain.toString() else "#"
    }

    fun <T> group(items: List<T>, label: (T) -> String): List<Pair<String, List<T>>> {
        val sorted = items.sortedBy { plain(label(it)) }
        val groups = sorted.groupBy { letterOf(label(it)) }
        return groups.keys.sortedWith(compareBy<String> { it == "#" }.thenBy { it }).map { it to groups.getValue(it) }
    }

    /**
     * Whether [label] matches what was typed: any word starting with it ("tube" finds "YouTube" only by the whole name
     * containing it), the name containing it, or the first letters of the words ("bbc w" style: "bw").
     */
    fun matches(label: String, typed: String): Boolean {
        val t = plain(typed)
        if (t.isEmpty()) return true
        val l = plain(label)
        if (l.contains(t)) return true
        val initials = l.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.joinToString("") { it.take(1) }
        return t.length >= 2 && !t.contains(' ') && initials.startsWith(t)
    }

    /** Best matches first: names starting with what was typed, then words starting with it, then the rest. */
    fun <T> search(items: List<T>, typed: String, label: (T) -> String): List<T> {
        val t = plain(typed)
        return items
            .filter { matches(label(it), t) }
            .sortedWith(
                compareBy<T> {
                        val l = plain(label(it))
                        when {
                            l.startsWith(t) -> 0
                            l.split(' ').any { w -> w.startsWith(t) } -> 1
                            else -> 2
                        }
                    }
                    .thenBy { plain(label(it)) }
            )
    }
}

/** A Smart Folder remembers an app taken out of it, so it isn't put back by itself. */
fun FolderItem.leaving(key: String): FolderItem = if (smart.isEmpty() || key in out) this else copy(out = out + key)

/** Every folder in the fill, the border, the shape and the kind of picture that [like] has, and sorted if it is. */
fun Layout.foldersLike(like: FolderItem): Layout =
    (home + dock).filterIsInstance<FolderItem>().fold(this) { l, f ->
        l.setFolder(f.id) {
            it.copy(
                colour = like.colour,
                edge = like.edge,
                shape = like.shape,
                look = like.look,
                order = if (like.order == FolderOrder.OWN) it.order else like.order,
            )
        }
    }

/** A new empty place's own id. */
fun newGap(): String = "gap:" + UUID.randomUUID().toString().take(12)

/**
 * A home screen kept by an earlier version, which drew the bars of Search, Camera and Settings [Bar.DP] high in the
 * middle of whatever place they had. A bar fills its place, so the place is made as high as the bar looked.
 */
fun Layout.barsAsDrawn(): Layout =
    copy(
        widgets =
            widgets.map {
                if (panelWidgets[it.widgetId] != Panels.TOOLS) it
                else
                    it.copy(
                        heightDp =
                            (Bar.DP + if (it.page >= 0) Phone.gapUnderDp else 0).coerceAtLeast(Layout.WIDGET_MIN_DP)
                    )
            }
    )
