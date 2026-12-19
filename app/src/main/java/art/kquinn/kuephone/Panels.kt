package art.kquinn.kuephone

import org.json.JSONObject

/**
 * The Kue card's panels, each its own piece (v1, 19 December 2026, Kevin: "make all these panels splittable so that they
 * can all be added in settings or not and configured and sized ... the current panels and size of panels to be the
 * default"). Kept apart from Android so it can be tested on a computer.
 *
 * Which panels show and in what order is [Layout.panels]; how each is drawn is its [PanelLook]. Panels next to each other
 * can share one box ([PanelLook.joined]); two half-width panels side by side share a line. Out of the box this is the card
 * as it was: the weather on its own, then the time and health side by side over the diary in one box, then Search, Camera
 * and Settings.
 */
object Panels {
    const val WEATHER = "weather"
    const val TIME = "time"
    const val HEALTH = "health"
    const val DIARY = "diary"
    const val TOOLS = "tools"
    const val DIAL = "dial"

    /** Every panel, in the order they start in. */
    val ALL = listOf(WEATHER, TIME, HEALTH, DIARY, TOOLS, DIAL)

    /** The ones on to start. */
    val START = listOf(WEATHER, TIME, HEALTH, DIARY, TOOLS)

    /** Each panel's name in Settings. */
    fun name(key: String): String = when (key) {
        WEATHER -> "Weather"
        TIME -> "Time and date"
        HEALTH -> "Health"
        DIARY -> "Diary"
        TOOLS -> "Search, Camera and Settings"
        DIAL -> "Quick dial"
        else -> key
    }

    /** What each one shows, for Settings. */
    fun about(key: String): String = when (key) {
        WEATHER -> "The five days ahead. Tap for the week."
        TIME -> "The time, date and next alarm."
        HEALTH -> "Your chosen readings from Health Connect. Tap one for the data behind it."
        DIARY -> "Today's and the next appointments."
        TOOLS -> "One bar with Search, Camera and Settings. Shown when the card runs its page with apps in it."
        DIAL -> "Up to six people to ring with one tap."
        else -> ""
    }

    /** The sizes a panel can be drawn at, and their names. */
    val SIZES = listOf(0.85f, 1f, 1.15f, 1.3f)
    val SIZE_NAMES = listOf("Smaller", "Normal", "Bigger", "Biggest")

    /** How a panel starts out, so the card looks as it always has. */
    fun standard(key: String): PanelLook = when (key) {
        TIME -> PanelLook(half = true, grow = true)
        HEALTH -> PanelLook(half = true, joined = true)
        DIARY -> PanelLook(joined = true)
        else -> PanelLook()
    }

    /**
     * Panels saved before they were split (before 19 December 2026): "diary" then meant the weather, the diary and the
     * Search bar together. Turned into today's panels, in the order the card drew them.
     */
    fun upgrade(old: List<String>): List<String> {
        val was = old.map { if (it == "weather" || it == "agenda") DIARY else it }.toSet()
        return buildList {
            if (DIARY in was) add(WEATHER)
            if (TIME in was) add(TIME)
            if (HEALTH in was) add(HEALTH)
            if (DIARY in was) { add(DIARY); add(TOOLS) }
            if (DIAL in was) add(DIAL)
        }
    }

    /** One line inside a box: one full-width panel, or up to two half-width ones side by side. */
    data class Line(val keys: List<String>)

    /** One rounded box on the card and the lines in it. [grow]: it takes the spare height when the card runs its page. */
    data class Box(val lines: List<Line>, val grow: Boolean) {
        val keys: List<String> get() = lines.flatMap { it.keys }
    }

    /**
     * The panels [on], in order, put into boxes and lines. A panel joins the box before it when it says so (Search,
     * Camera and Settings is always a bar of its own); two half-width panels next to each other in a box share a line.
     */
    fun boxes(on: List<String>, look: (String) -> PanelLook): List<Box> {
        val groups = ArrayList<MutableList<String>>()
        for (k in on) {
            val join = look(k).joined && k != TOOLS && groups.isNotEmpty() && groups.last().last() != TOOLS
            if (join) groups.last() += k else groups += mutableListOf(k)
        }
        return groups.map { g ->
            val lines = ArrayList<Line>()
            var i = 0
            while (i < g.size) {
                val a = g[i]
                val b = g.getOrNull(i + 1)
                if (look(a).half && b != null && look(b).half) { lines += Line(listOf(a, b)); i += 2 } else { lines += Line(listOf(a)); i++ }
            }
            Box(lines, g.any { look(it).grow })
        }
    }
}

/**
 * How one panel is drawn: half the width (beside another half) or the full width; taking the spare height when the card
 * runs its page; its size ([Panels.SIZES], 1 = normal); and whether it shares a box with the panel before it.
 */
data class PanelLook(val half: Boolean = false, val grow: Boolean = false, val size: Float = 1f, val joined: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("h", half).put("g", grow).put("s", size.toDouble()).put("j", joined)

    companion object {
        fun fromJson(o: JSONObject?, key: String): PanelLook {
            val d = Panels.standard(key)
            if (o == null) return d
            return PanelLook(
                o.optBoolean("h", d.half), o.optBoolean("g", d.grow),
                o.optDouble("s", d.size.toDouble()).toFloat().let { s -> Panels.SIZES.minByOrNull { kotlin.math.abs(it - s) } ?: 1f },
                o.optBoolean("j", d.joined),
            )
        }
    }
}

/** How panel [key] is drawn on this home screen. */
fun Layout.look(key: String): PanelLook = panelLooks[key] ?: Panels.standard(key)

/** Changes how panel [key] is drawn. */
fun Layout.withLook(key: String, change: (PanelLook) -> PanelLook): Layout = copy(panelLooks = panelLooks + (key to change(look(key))))

/** Moves panel [key] one place earlier ([by] -1) or later (+1) among those showing. */
fun Layout.movePanel(key: String, by: Int): Layout {
    val i = panels.indexOf(key)
    val j = i + by
    if (i < 0 || j !in panels.indices) return this
    val l = panels.toMutableList()
    l[i] = l[j].also { l[j] = l[i] }
    return copy(panels = l)
}

/** The panels and their looks as they start out. */
fun Layout.standardPanels(): Layout = copy(panels = Panels.START, panelLooks = emptyMap())
