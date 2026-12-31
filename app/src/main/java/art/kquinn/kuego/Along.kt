// v2026.12.31
package art.kquinn.kuego

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.roundToInt

/** A journey made often: where between, on which days (1 Monday to 7 Sunday), and when to be there or to set off. */
data class Regular(
    val id: Long,
    val name: String,
    val from: Place,
    val to: Place,
    val days: Set<Int>,
    val hour: Int,
    val minute: Int,
    val arrive: Boolean = true,
    /** What the journey usually takes in minutes, learned from TfL the first few times; 0 until then. */
    val usual: Int = 0,
)

/** Where someone following a journey has got to. [leg] counts from 0; [off]: time to get off or to stop walking. */
data class Spot(val leg: Int, val left: Double, val off: Boolean, val there: Boolean, val words: String)

/** Following a journey, getting off, the last way home, and a fair place to meet. Plain Kotlin, so it can be checked. */
object Along {
    /** How far before a stop to wake someone: a bus is slower than a train. */
    fun wake(mode: String): Double =
        when (mode) {
            "bus" -> 350.0
            "tram", "dlr", "river-bus" -> 600.0
            else -> 1_000.0
        }

    /** Metres still to go along [path] from [at], and how far off it [at] is. */
    fun left(path: List<Pt>, at: Pt): Pair<Double, Double> {
        if (path.isEmpty()) return 0.0 to Double.MAX_VALUE
        val near = path.indices.minByOrNull { Maths.metres(path[it], at) }!!
        val off = Maths.metres(path[near], at)
        var sum = 0.0
        for (i in near until path.size - 1) sum += Maths.metres(path[i], path[i + 1])
        return sum to off
    }

    /** The day and time each leg ends, from the journey's clocks: past midnight rolls over to the next day. */
    fun ends(j: Journey, began: LocalDateTime): List<LocalDateTime> {
        var last = began.minusMinutes(5)
        return j.legs.map { l ->
            val t = runCatching { LocalTime.parse(l.arrives) }.getOrNull() ?: return@map last.plusMinutes(l.minutes.toLong()).also { last = it }
            var at = last.toLocalDate().atTime(t)
            if (at.isBefore(last.minusMinutes(1))) at = at.plusDays(1)
            last = at
            at
        }
    }

    /**
     * Where they are. [at] is the phone's own place, or null when it has none (in a tunnel), and then the timetable is
     * gone by. [before] is the leg they were on: nobody is ever put back to an earlier one.
     */
    fun spot(j: Journey, began: LocalDateTime, now: LocalDateTime, at: Pt?, before: Int): Spot {
        val end = j.legs.lastIndex
        var leg = before.coerceIn(0, end)
        if (at != null) {
            // The furthest on leg whose line they are on, looking only at this one and the next.
            val here = left(j.legs[leg].path, at)
            val next = j.legs.getOrNull(leg + 1)?.let { left(it.path, at) }
            val walk = j.legs[leg].mode == "walking"
            if (next != null && next.second < 150 && (here.first < (if (walk) 60.0 else 120.0) || next.second + 80 < here.second)) leg++
        } else {
            val by = ends(j, began).indexOfFirst { it.isAfter(now) }
            leg = maxOf(leg, if (by < 0) end else by)
        }
        val l = j.legs[leg]
        val (metres, away) = if (at != null) left(l.path, at) else 0.0 to 0.0
        val minutes = java.time.Duration.between(now, ends(j, began)[leg]).toMinutes()
        // Well off the line, the phone's place says nothing about how far is left.
        val lost = at == null || away > 700
        val riding = l.mode != "walking" && l.mode != "cycle"
        val off = riding && if (lost) minutes <= 2 else metres < wake(l.mode)
        val there = leg == end && if (lost) minutes < 0 else metres < 60
        val to = l.to.ifEmpty { "the end" }
        val line = l.line.ifEmpty { Tfl.modeWord(l.mode) }
        val say =
            when {
                there -> "You're there"
                off -> "Get off at $to"
                riding -> line + " to " + to + (if (lost) ", about " + minutes.coerceAtLeast(0) + " min" else ", " + Maths.distance(metres) + " to go")
                else -> "Walk to " + to + (if (lost) "" else ", " + Maths.distance(metres))
            }
        return Spot(leg, if (lost) -1.0 else metres, off, there, say)
    }

    /** What to send someone waiting: when you get there and how, and how far on you are. */
    fun share(j: Journey, to: String, now: Spot?): String {
        val by = j.legs.filter { it.mode != "walking" }.map { it.line.ifEmpty { Tfl.modeWord(it.mode) } }.distinct()
        return "I'll be at " + to + " about " + j.arrives + (if (by.isEmpty()) ", on foot" else ", by " + by.joinToString(" then ")) + "." + (if (now != null && !now.there) " Now: " + now.words + "." else "")
    }

    /** About how long the whole way takes on foot: streets are a third longer than a straight line. */
    fun onFoot(a: Pt, b: Pt): Int = (Maths.metres(a, b) * 1.3 / 80).roundToInt()

    /** Whether walking is as quick, or near enough, for a journey this short. */
    fun walkInstead(a: Pt?, b: Pt?, quickest: Int?): Int? {
        if (a == null || b == null || quickest == null) return null
        val w = onFoot(a, b)
        return if (w <= 45 && w <= quickest + 5) w else null
    }

    // Regular journeys

    /** The next time a regular journey is made, after [now]: the time to be there, or to set off. */
    fun next(r: Regular, now: LocalDateTime): LocalDateTime? =
        (0L..7L).map { now.toLocalDate().plusDays(it).atTime(r.hour, r.minute) }.firstOrNull { it.isAfter(now) && it.dayOfWeek.value in r.days }

    /** When to look at how the trains are: three quarters of an hour before they would usually set off. */
    fun lookAt(r: Regular, now: LocalDateTime): LocalDateTime? {
        val usual = if (r.arrive) (if (r.usual > 0) r.usual else 60) else 0
        val early = (usual + 45).toLong()
        val at = next(r, now) ?: return null
        val look = at.minusMinutes(early)
        return if (look.isAfter(now)) look else next(r, at)?.minusMinutes(early)
    }

    /** What to say before a regular journey: the title and the line under it. Worse than usual says so first. */
    fun morning(r: Regular, list: List<Journey>): Pair<String, String>? {
        val best = (if (r.arrive) list.maxByOrNull { it.leaves } else list.minByOrNull { it.minutes }) ?: return null
        val extra = if (r.usual > 0) best.minutes - r.usual else 0
        val trouble = best.legs.filter { it.trouble.isNotEmpty() }.map { it.line.ifEmpty { Tfl.modeWord(it.mode) } }.distinct()
        val title =
            when {
                extra >= 5 -> "Leave at " + best.leaves + ", " + extra + " min longer than usual"
                trouble.isNotEmpty() -> "Leave at " + best.leaves + ", trouble on " + trouble.joinToString(" and ")
                else -> "Leave at " + best.leaves + " for " + r.name
            }
        val by = best.legs.filter { it.mode != "walking" }.map { it.line.ifEmpty { Tfl.modeWord(it.mode) } }.distinct().joinToString(", ")
        return title to listOf(by, "there at " + best.arrives, Maths.minutes(best.minutes)).filter { it.isNotEmpty() }.joinToString(", ")
    }

    /** The usual length once another has been seen: most of what it was, a little of the new, and never led by a bad day. */
    fun learn(usual: Int, seen: Int): Int = if (usual == 0) seen else if (seen > usual * 1.4) usual else ((usual * 3 + seen) / 4.0).roundToInt()

    fun days(d: Set<Int>): String =
        when (d) {
            setOf(1, 2, 3, 4, 5) -> "Weekdays"
            setOf(6, 7) -> "Weekends"
            (1..7).toSet() -> "Every day"
            else -> d.sorted().joinToString(", ") { DayOfWeek.of(it).name.take(3).lowercase().replaceFirstChar(Char::uppercase) }
        }

    // The last way home

    private val rails = setOf("tube", "overground", "elizabeth-line", "dlr", "tram", "national-rail")

    /**
     * Out of what TfL gave for one time after another through the night, the last that goes by train and starts before
     * [until]: each with the day and time it leaves. Null when no train goes at all.
     */
    fun lastTrain(found: List<Pair<LocalDateTime, Journey>>, until: LocalDateTime): Pair<LocalDateTime, Journey>? =
        found.filter { (at, j) -> at.isBefore(until) && j.legs.any { it.mode in rails } }.maxByOrNull { it.first }

    /** The night a time belongs to: until five in the morning it is still last night. */
    fun night(now: LocalDateTime): LocalDate = if (now.hour < 5) now.toLocalDate().minusDays(1) else now.toLocalDate()

    /** The times to ask TfL about: every half hour from ten at night (or now) to three in the morning. */
    fun asks(now: LocalDateTime): List<LocalDateTime> {
        val n = night(now)
        return generateSequence(n.atTime(22, 0)) { it.plusMinutes(30) }.takeWhile { it <= n.plusDays(1).atTime(3, 0) }.filter { it.isAfter(now.minusMinutes(5)) }.toList()
    }

    // Meeting

    /** Everyone's middle. */
    fun middle(all: List<Pt>): Pt = Pt(all.map { it.lat }.average(), all.map { it.lon }.average())

    /** Stations worth trying: the best joined up near the middle, and near half way from it to each person. */
    fun worth(all: List<Pt>, hubs: List<Place>, most: Int = 6): List<Place> {
        val m = middle(all)
        return hubs.filter { it.pt != null }.sortedBy { h -> all.maxOf { Maths.metres(it, h.pt!!) } + Maths.metres(m, h.pt!!) * 0.5 }.take(most)
    }

    /**
     * The fairest of [each] (a station and each person's minutes): where whoever travels longest travels least, the
     * whole of it counting a little too. Places someone can't get to are left out.
     */
    fun fairest(each: List<Pair<Place, List<Int?>>>): List<Pair<Place, List<Int>>> =
        each.mapNotNull { (p, m) -> if (m.any { it == null }) null else p to m.filterNotNull() }.sortedBy { (_, m) -> m.max() + m.average() * 0.3 }

    /** London's best joined up stations. */
    val hubs: List<Place> =
        """
        King's Cross St Pancras,51.5308,-0.1238;Euston,51.5282,-0.1337;Baker Street,51.5226,-0.1571;Paddington,51.5154,-0.1755
        Oxford Circus,51.5152,-0.1419;Tottenham Court Road,51.5165,-0.1310;Bank,51.5133,-0.0886;Liverpool Street,51.5178,-0.0823
        London Bridge,51.5052,-0.0864;Waterloo,51.5036,-0.1143;Victoria,51.4965,-0.1447;Green Park,51.5067,-0.1428
        Farringdon,51.5203,-0.1053;Moorgate,51.5186,-0.0886;Stratford,51.5416,-0.0042;Canary Wharf,51.5035,-0.0186
        Canada Water,51.4982,-0.0502;Whitechapel,51.5194,-0.0612;Highbury & Islington,51.5461,-0.1040;Finsbury Park,51.5642,-0.1065
        Camden Town,51.5392,-0.1426;Hammersmith,51.4928,-0.2233;Earl's Court,51.4920,-0.1973;Clapham Junction,51.4642,-0.1703
        Stockwell,51.4723,-0.1230;Brixton,51.4627,-0.1145;Wimbledon,51.4214,-0.2064;Balham,51.4431,-0.1525
        East Croydon,51.3750,-0.0928;Lewisham,51.4657,-0.0142;Woolwich,51.4916,0.0716;Ealing Broadway,51.5148,-0.3017
        Shepherd's Bush,51.5046,-0.2187;Wembley Park,51.5635,-0.2795;Harrow-on-the-Hill,51.5793,-0.3371;Willesden Junction,51.5322,-0.2433
        West Hampstead,51.5469,-0.1906;Seven Sisters,51.5822,-0.0749;Tottenham Hale,51.5882,-0.0594;Walthamstow Central,51.5830,-0.0195
        Barking,51.5396,0.0810;Romford,51.5748,0.1832;Richmond,51.4633,-0.3013;Peckham Rye,51.4700,-0.0694
        Greenwich,51.4781,-0.0149;Shoreditch High Street,51.5234,-0.0752;Angel,51.5322,-0.1058;Bond Street,51.5143,-0.1497
        """
            .trimIndent()
            .split(';', '\n')
            .map { h -> h.split(',').let { Place(it[0].trim(), "Station", Pt(it[1].toDouble(), it[2].toDouble())) } }

    // The Hopper

    /** London buses and trams are free for an hour after the first is paid for. */
    const val HOPPER = 60 * 60_000L

    /** Minutes of free buses left, or null. */
    fun hopper(tapped: Long, now: Long): Int? = ((tapped + HOPPER - now) / 60_000).toInt().takeIf { tapped > 0 && now - tapped < HOPPER }
}
