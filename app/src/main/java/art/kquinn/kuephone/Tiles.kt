// v2026.12.24
package art.kquinn.kuephone

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** A side of something in a box. */
enum class Side(val across: Boolean, val after: Boolean) {
    LEFT(true, false),
    RIGHT(true, true),
    OVER(false, false),
    UNDER(false, true),
}

/** Where something in a box is, in dp from the corner of the box's inside. */
data class Place(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right: Float
        get() = x + w

    val foot: Float
        get() = y + h

    /** How far the point is from it: 0 anywhere on it. */
    fun away(px: Float, py: Float): Float = maxOf(x - px, px - right, 0f) + maxOf(y - py, py - foot, 0f)
}

/** How wide and tall, in dp. */
data class Room(val w: Float, val h: Float)

/**
 * What is in a box on the home screen: one thing, or a few side by side and one over another, each with its share of
 * the box in thousandths. There is never a hole in a box: what one gives up, the one beside it has. A thing is known by
 * its number, the same as it has on a page of its own. Pure Kotlin, tested on a computer.
 */
sealed class Tiles {
    data class One(val id: Int) : Tiles()

    /** [parts] side by side ([across]) or one under another. */
    data class Split(val across: Boolean, val parts: List<Tiles>, val shares: List<Int>) : Tiles()

    /** Everything in it, left to right and down. */
    val ids: List<Int>
        get() =
            when (this) {
                is One -> listOf(id)
                is Split -> parts.flatMap { it.ids }
            }

    /** Where each thing is in a box [w] by [h], with [gap] between them. */
    fun places(w: Float, h: Float, gap: Float = GAP, x: Float = 0f, y: Float = 0f): Map<Int, Place> =
        when (this) {
            is One -> mapOf(id to Place(x, y, w, h))
            is Split -> {
                val out = LinkedHashMap<Int, Place>()
                var at = 0f
                sizes(if (across) w else h, gap).forEachIndexed { i, s ->
                    out +=
                        if (across) parts[i].places(s, h, gap, x + at, y) else parts[i].places(w, s, gap, x, y + at)
                    at += s + gap
                }
                out
            }
        }

    /** The least room it can have, when each thing in it needs [of]. */
    fun least(of: (Int) -> Room, gap: Float = GAP): Room =
        when (this) {
            is One -> of(id)
            is Split -> {
                val all = parts.map { it.least(of, gap) }
                val between = gap * (parts.size - 1)
                if (across) Room(all.map { it.w }.sum() + between, all.maxOf { it.h })
                else Room(all.maxOf { it.w }, all.map { it.h }.sum() + between)
            }
        }

    /** It with each line as tall as what is in it wants to be, and how tall that comes to. */
    fun asTall(want: (Int) -> Float, gap: Float = GAP): Pair<Tiles, Float> =
        when (this) {
            is One -> this to want(id)
            is Split -> {
                val all = parts.map { it.asTall(want, gap) }
                if (across) copy(parts = all.map { it.first }) to all.maxOf { it.second }
                else
                    copy(parts = all.map { it.first }, shares = thousandths(all.map { it.second })) to
                        all.map { it.second }.sum() + gap * (parts.size - 1)
            }
        }

    /** Side by side, nothing narrower than it needs while the others have width to spare. */
    fun wideEnough(w: Float, of: (Int) -> Room, gap: Float = GAP): Tiles =
        when (this) {
            is One -> this
            is Split ->
                if (!across) copy(parts = parts.map { it.wideEnough(w, of, gap) })
                else {
                    val has = eased(sizes(w, gap), parts.map { it.least(of, gap).w })
                    Split(true, parts.mapIndexed { i, t -> t.wideEnough(has[i], of, gap) }, thousandths(has))
                }
        }

    /** It without [id]; null when that was all there was. */
    fun without(id: Int): Tiles? =
        when (this) {
            is One -> takeIf { it.id != id }
            is Split -> {
                val kept = parts.indices.mapNotNull { i -> parts[i].without(id)?.let { it to shares[i] } }
                split(across, kept.map { it.first }, kept.map { it.second.toFloat() })
            }
        }

    /** The same with [other] in the place of [id]. */
    fun swapped(id: Int, other: Int): Tiles =
        when (this) {
            is One -> if (this.id == id) One(other) else this
            is Split -> copy(parts = parts.map { it.swapped(id, other) })
        }

    /** Two things in it, each in the other's place. */
    fun changed(a: Int, b: Int): Tiles = swapped(a, Int.MIN_VALUE).swapped(b, a).swapped(Int.MIN_VALUE, b)

    /** What is at [path]: which part of it, which part of that, and so on. */
    fun at(path: List<Int>): Tiles = path.fold(this) { t, i -> (t as Split).parts[i] }

    /** The way to [id]; null when it isn't here. */
    fun pathTo(id: Int): List<Int>? =
        when (this) {
            is One -> if (this.id == id) emptyList() else null
            is Split -> parts.indices.firstNotNullOfOrNull { i -> parts[i].pathTo(id)?.let { listOf(i) + it } }
        }

    /** The way to every part of it, itself first. */
    private fun paths(): List<List<Int>> =
        when (this) {
            is One -> listOf(emptyList())
            is Split ->
                listOf(emptyList<Int>()) + parts.indices.flatMap { i -> parts[i].paths().map { listOf(i) + it } }
        }

    /** [id] put in on [side] of what is at [path]. */
    private fun put(id: Int, path: List<Int>, side: Side): Tiles {
        fun two(t: Tiles) =
            split(side.across, if (side.after) listOf(t, One(id)) else listOf(One(id), t), listOf(1f, 1f))!!
        if (this is Split && path.size < 2 && across == side.across) {
            val n = parts.size
            val i = if (path.isEmpty()) (if (side.after) n else 0) else path[0] + if (side.after) 1 else 0
            val s = shares.map { it.toFloat() }
            return split(
                across,
                parts.take(i) + One(id) + parts.drop(i),
                s.take(i) + (s.sum() / n) + s.drop(i),
            )!!
        }
        if (path.isEmpty()) return two(this)
        this as Split
        return split(
            across,
            parts.mapIndexed { i, t -> if (i == path[0]) t.put(id, path.drop(1), side) else t },
            shares.map { it.toFloat() },
        )!!
    }

    /** A box as it could be, and how tall that wants to be. */
    data class Fit(val tiles: Tiles, val tall: Float)

    /** The most small things there are together in it, and the way to them. */
    private fun together(small: (Int) -> Boolean): List<Int>? =
        paths().filter { p -> at(p).ids.all(small) }.maxByOrNull { p -> at(p).ids.size * 10 - p.size }

    /**
     * Where one more goes with the [small] things together at [path], which are [wide] wide: at the end of their last
     * line while that has fewer than the others and room for it, else in a new line under them.
     */
    private fun lastOf(path: List<Int>, wide: Float, least: (Int) -> Room, id: Int): Pair<List<Int>, Side> {
        val all = at(path)
        val lines = if (all is Split && !all.across) all.parts else listOf(all)
        fun many(t: Tiles) = if (t is Split && t.across) t.parts.size else 1
        val last = lines.last()
        val most = if (lines.size > 1) lines.dropLast(1).maxOf { many(it) } else Int.MAX_VALUE
        val room = last.least(least).w + GAP + least(id).w <= wide + 0.5f
        val way = if (lines.size > 1) path + lines.lastIndex else path
        return if (many(last) < most && room) way to Side.RIGHT else path to Side.UNDER
    }

    /**
     * [id] put into a box [has] big, in the place where it and the rest look most themselves: nothing under [least],
     * [id] near its [usual] size, and what was there changed as little as can be. [among]: the places to choose from;
     * all of them when not said, and then a small thing goes in line with the other [small] ones.
     */
    fun putBest(
        id: Int,
        has: Room,
        least: (Int) -> Room,
        usual: (Int) -> Room,
        small: (Int) -> Boolean = { false },
        among: List<Pair<List<Int>, Side>>? = null,
    ): Fit {
        val was = places(has.w, has.h)
        fun made(path: List<Int>, side: Side): Fit {
            val t = put(id, path, side).wideEnough(has.w, least)
            val (tall, h) = t.asTall({ if (it == id) usual(id).h else was.getValue(it).h })
            return Fit(tall, h)
        }
        if (among == null && small(id))
            together(small)?.let { p ->
                val wide = at(p).ids.map { was.getValue(it) }.let { l -> l.maxOf { it.right } - l.minOf { it.x } }
                val (path, side) = lastOf(p, wide, least, id)
                return made(path, side)
            }
        fun cost(f: Fit): Float {
            var c = maxOf(0f, f.tall - has.h) / has.h.coerceAtLeast(1f)
            for ((k, p) in f.tiles.places(has.w, f.tall)) {
                val need = least(k)
                if (p.w < need.w - 0.5f) c += 3f + 10f * (need.w / p.w.coerceAtLeast(1f) - 1f)
                if (p.h < need.h - 0.5f) c += 3f + 10f * (need.h / p.h.coerceAtLeast(1f) - 1f)
                val like = if (k == id) usual(id) else was.getValue(k).let { Room(it.w, it.h) }
                c += abs(ln(p.w / like.w)) + abs(ln(p.h / like.h)) * (if (k == id) 0.5f else 1f)
            }
            return c
        }
        return (among ?: paths().flatMap { p -> Side.entries.map { p to it } })
            .map { (p, s) -> made(p, s).let { f -> f to cost(f) + if (s.after) 0f else 0.02f } }
            .minBy { it.second }
            .first
    }

    /**
     * Where something held over the box at [x], [y] would go in: by the side of what is under it that is nearest, or of
     * the lines that end at the same edge.
     */
    fun aimed(x: Float, y: Float, has: Room): List<Pair<List<Int>, Side>> {
        val (id, p) = places(has.w, has.h).entries.minBy { it.value.away(x, y) }.toPair()
        val across = ((x - p.x) / p.w.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val down = ((y - p.y) / p.h.coerceAtLeast(1f)).coerceIn(0f, 1f)
        // Something long and low is gone over or under, but for its ends.
        val ends = if (p.w > p.h * 2.5f) 0.22f else 0.5f
        val beside = minOf(across, 1 - across)
        val side =
            if (beside < ends && beside * p.w < minOf(down, 1 - down) * p.h * (if (ends < 0.5f) 4f else 1f))
                (if (across < 0.5f) Side.LEFT else Side.RIGHT)
            else if (down < 0.5f) Side.OVER else Side.UNDER
        val path = pathTo(id)!!
        val out = arrayListOf(path to side)
        for (n in path.size - 1 downTo 0) {
            val up = at(path.take(n)) as Split
            val last = if (side.after) up.parts.lastIndex else 0
            if (up.across == side.across && path[n] != last) break
            out += path.take(n) to side
        }
        return out
    }

    /**
     * The line between [id] and what is on that [side] of it: the way to the split it is in, and the part before it.
     * Null when that side of it is the box's own.
     */
    fun lineBy(id: Int, side: Side): Pair<List<Int>, Int>? {
        val path = pathTo(id) ?: return null
        for (n in path.size - 1 downTo 0) {
            val up = at(path.take(n)) as Split
            if (up.across != side.across) continue
            val i = path[n]
            if (side.after && i < up.parts.lastIndex) return path.take(n) to i
            if (!side.after && i > 0) return path.take(n) to i - 1
        }
        return null
    }

    /**
     * The line by [id] after part [n] of the split at [path] moved on by [by] dp in a box [has] big: [id] has all of
     * what its side of it gains or gives, the other side as a whole the rest, and nothing goes under its [least]. With
     * it, how much of [by] there was no room for.
     */
    fun lineMoved(id: Int, path: List<Int>, n: Int, by: Float, has: Room, least: (Int) -> Room): Pair<Tiles, Float> {
        this as Split
        val all = if (across) has.w else has.h
        val s = sizes(all, GAP).toMutableList()
        if (path.isNotEmpty()) {
            val i = path[0]
            val room = if (across) Room(s[i], has.h) else Room(has.w, s[i])
            val (t, over) = parts[i].lineMoved(id, path.drop(1), n, by, room, least)
            return copy(parts = parts.toMutableList().also { it[i] = t }) to over
        }
        fun give(i: Int) =
            if (id in parts[i].ids) parts[i].spare(id, s[i], across, least)
            else (s[i] - parts[i].least(least).along(across)).coerceAtLeast(0f)
        val go = by.coerceIn(-give(n), give(n + 1))
        val made = parts.toMutableList()
        for ((i, d) in listOf(n to go, n + 1 to -go)) {
            if (id in made[i].ids) made[i] = made[i].grown(id, d, s[i], across)
            s[i] += d
        }
        return Split(across, made, thousandths(s)) to by - go
    }

    private fun Room.along(across: Boolean) = if (across) w else h

    /**
     * It for a box [by] bigger than [size], across ([wider]) or down, all of that going to [id] and what is level with
     * it: the rest stay as they are.
     */
    fun grown(id: Int, by: Float, size: Float, wider: Boolean): Tiles =
        when (this) {
            is One -> this
            is Split ->
                if (across != wider)
                    copy(parts = parts.map { if (id in it.ids) it.grown(id, by, size, wider) else it })
                else {
                    val s = sizes(size, GAP).toMutableList()
                    val i = parts.indexOfFirst { id in it.ids }
                    val t = parts[i].grown(id, by, s[i], wider)
                    s[i] = (s[i] + by).coerceAtLeast(1f)
                    copy(parts = parts.toMutableList().also { it[i] = t }, shares = thousandths(s))
                }
        }

    /** How much smaller it can get, from [size] across ([wider]) or down, by [id] and what is level with it alone. */
    fun spare(id: Int, size: Float, wider: Boolean, least: (Int) -> Room): Float =
        when (this) {
            is One -> size - least(id).along(wider)
            is Split ->
                if (across == wider) {
                    val i = parts.indexOfFirst { id in it.ids }
                    parts[i].spare(id, sizes(size, GAP)[i], wider, least)
                } else
                    parts.minOf {
                        if (id in it.ids) it.spare(id, size, wider, least) else size - it.least(least).along(wider)
                    }
        }.coerceAtLeast(0f)

    /**
     * Every line between two parts of it, for the ones drawn: where it runs, whether it is upright, and what is on
     * either side of it.
     */
    data class Line(val x: Float, val y: Float, val long: Float, val upright: Boolean, val by: List<Int>)

    fun lines(w: Float, h: Float, x: Float = 0f, y: Float = 0f): List<Line> {
        if (this !is Split) return emptyList()
        val out = ArrayList<Line>()
        var at = 0f
        sizes(if (across) w else h, GAP).forEachIndexed { i, s ->
            out += if (across) parts[i].lines(s, h, x + at, y) else parts[i].lines(w, s, x, y + at)
            at += s
            if (i < parts.lastIndex) {
                val by = parts[i].ids + parts[i + 1].ids
                val mid = at + GAP / 2
                out += if (across) Line(x + mid, y, h, true, by) else Line(x, y + mid, w, false, by)
                at += GAP
            }
        }
        return out
    }

    fun toJson(): Any =
        when (this) {
            is One -> id
            is Split ->
                JSONObject()
                    .put("a", across)
                    .put("p", JSONArray(parts.map { it.toJson() }))
                    .put("s", JSONArray(shares))
        }

    companion object {
        /** The room between two things in a box, in dp. */
        const val GAP = 8f

        /** [parts] made one: one alone is just that, and lines in lines are all one's lines. */
        fun split(across: Boolean, parts: List<Tiles>, shares: List<Float>): Tiles? {
            if (parts.size < 2) return parts.firstOrNull()
            val sum = shares.sum().coerceAtLeast(0.001f)
            val all = ArrayList<Pair<Tiles, Float>>()
            parts.forEachIndexed { i, t ->
                if (t is Split && t.across == across)
                    t.parts.forEachIndexed { j, u -> all += u to shares[i] / sum * t.shares[j] / 1000f }
                else all += t to shares[i] / sum
            }
            return Split(across, all.map { it.first }, thousandths(all.map { it.second }))
        }

        fun row(vararg parts: Tiles): Tiles = split(true, parts.toList(), parts.map { 1f })!!

        fun column(vararg parts: Tiles): Tiles = split(false, parts.toList(), parts.map { 1f })!!

        fun fromJson(o: Any?): Tiles? = runCatching {
            when (o) {
                is Number -> One(o.toInt())
                is JSONObject -> {
                    val p = o.getJSONArray("p")
                    val s = o.getJSONArray("s")
                    val parts = (0 until p.length()).map { fromJson(p.get(it)) to s.getInt(it).toFloat() }
                    val good = parts.filter { it.first != null }
                    split(o.getBoolean("a"), good.map { it.first!! }, good.map { it.second })
                }
                else -> null
            }
        }
            .getOrNull()

        private fun Split.sizes(all: Float, gap: Float): List<Float> {
            val free = (all - gap * (parts.size - 1)).coerceAtLeast(1f)
            return shares.map { free * it / 1000f }
        }

        /** [of] as thousandths of all of it, none of them nothing. */
        private fun thousandths(of: List<Float>): List<Int> {
            val sum = of.sum().coerceAtLeast(0.001f)
            val out = of.map { (it / sum * 1000).roundToInt().coerceAtLeast(1) }.toMutableList()
            out[out.indexOf(out.max())] += 1000 - out.sum()
            return out
        }

        /** [has] with none under its [least], from what the others have over theirs; as it was when that won't do. */
        private fun eased(has: List<Float>, least: List<Float>): List<Float> {
            val short = has.indices.map { maxOf(0f, least[it] - has[it]) }.sum()
            val over = has.indices.map { maxOf(0f, has[it] - least[it]) }
            if (short <= 0f) return has
            // Not enough for them all: each has a share of what there is, by what it needs.
            if (over.sum() < short) return has.sum().let { all -> least.map { it / least.sum() * all } }
            return has.indices.map { if (has[it] < least[it]) least[it] else has[it] - short * over[it] / over.sum() }
        }
    }
}
