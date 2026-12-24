// v2026.12.24
package art.kquinn.kuediary

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.sin

/**
 * Where the Sun and Moon are (the Astronomical Almanac's short sums, right to about a third of a degree), the sign each
 * is in, the Moon's phase, and a line for a person's own sign. The line goes by the old rule: the house the Moon is in,
 * counted from their sign. Pure Kotlin, tested on a computer.
 */
object Stars {
    val SIGNS =
        listOf(
            "Aries",
            "Taurus",
            "Gemini",
            "Cancer",
            "Leo",
            "Virgo",
            "Libra",
            "Scorpio",
            "Sagittarius",
            "Capricorn",
            "Aquarius",
            "Pisces",
        )

    private fun julian(ms: Long): Double = ms / 86_400_000.0 + 2_440_587.5

    private fun turn(deg: Double): Double = deg - 360.0 * floor(deg / 360.0)

    private fun s(deg: Double): Double = sin(Math.toRadians(deg))

    /** How far round the zodiac the Sun is (degrees from the start of Aries). */
    fun sun(ms: Long): Double {
        val n = julian(ms) - 2_451_545.0
        val g = 357.528 + 0.9856003 * n
        return turn(280.460 + 0.9856474 * n + 1.915 * s(g) + 0.020 * s(2 * g))
    }

    /** How far round the zodiac the Moon is. */
    fun moon(ms: Long): Double {
        val t = (julian(ms) - 2_451_545.0) / 36_525.0
        return turn(
            218.32 + 481_267.881 * t + 6.29 * s(135.0 + 477_198.87 * t) - 1.27 * s(259.3 - 413_335.36 * t) +
                0.66 * s(235.7 + 890_534.22 * t) +
                0.21 * s(269.9 + 954_397.74 * t) - 0.19 * s(357.5 + 35_999.05 * t) - 0.11 * s(186.5 + 966_404.03 * t)
        )
    }

    private fun noon(day: LocalDate, zone: ZoneId): Long = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    fun sunSign(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        (sun(noon(day, zone)) / 30.0).toInt().coerceIn(0, 11)

    fun moonSign(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        (moon(noon(day, zone)) / 30.0).toInt().coerceIn(0, 11)

    /** The Moon's phase on [day]: new, a quarter or full on the day it happens, else what it is doing. */
    fun phase(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val a = turn(moon(from) - sun(from))
        val b = a + turn(turn(moon(to) - sun(to)) - a)
        return when {
            b >= 360.0 -> "New moon"
            a <= 90.0 && b > 90.0 -> "First quarter"
            a <= 180.0 && b > 180.0 -> "Full moon"
            a <= 270.0 && b > 270.0 -> "Last quarter"
            a < 90.0 -> "Waxing crescent"
            a < 180.0 -> "Waxing gibbous"
            a < 270.0 -> "Waning gibbous"
            else -> "Waning crescent"
        }
    }

    /** The house the Moon is in for [sign] (1 to 12). */
    fun house(sign: Int, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int =
        Math.floorMod(moonSign(day, zone) - sign, 12) + 1

    /** The line for [sign] on [day]. */
    fun reading(sign: Int, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        val lines = HOUSES[house(sign, day, zone) - 1]
        return lines[Math.floorMod(day.toEpochDay(), lines.size.toLong()).toInt()]
    }

    private val HOUSES =
        listOf(
            // 1: yourself
            listOf(
                "The Moon is in your own sign. Your mood shows, so be kind to yourself first.",
                "A day to start fresh. Go with your first instinct.",
                "People notice you today. Say what you would like.",
            ),
            // 2: money and worth
            listOf(
                "Look after what you have. A small sort-out pays off.",
                "Comfort matters today. Spend on something that lasts, or not at all.",
                "Remember what you are worth, and don't undersell it.",
            ),
            // 3: talk and errands
            listOf(
                "Busy with messages and errands. One good chat makes the day.",
                "Ask the question. The answer is nearer than you think.",
                "A good day to write, ring or call round.",
            ),
            // 4: home
            listOf(
                "Home is calling. A quiet evening does more than it looks.",
                "Family is on your mind. Make the call.",
                "Tidy one corner and the rest feels lighter.",
            ),
            // 5: play and making
            listOf(
                "Do something just for fun. It counts.",
                "Make something today, however rough.",
                "Warm and playful. Let yourself enjoy it.",
            ),
            // 6: routine and health
            listOf(
                "Little habits win today. Pick one and do it.",
                "Clear one nagging job and breathe out.",
                "Look after the body and the mood follows.",
            ),
            // 7: other people
            listOf(
                "Two heads are better than one. Share the load.",
                "Listen first today. It changes the conversation.",
                "Someone close could do with your time.",
            ),
            // 8: depth and change
            listOf(
                "Something runs deeper than it looks. Take your time with it.",
                "Let go of one thing you have outgrown.",
                "A good day for an honest talk, even with yourself.",
            ),
            // 9: far away and learning
            listOf(
                "Itchy feet. Plan a trip, or read about one.",
                "Learn one new thing today. It opens a door.",
                "Look at the big picture. The small stuff can wait.",
            ),
            // 10: work and standing
            listOf(
                "Your work is seen today. Finish what you start.",
                "Aim for the thing that matters most and leave the rest.",
                "Take the lead. You are readier than you feel.",
            ),
            // 11: friends and hopes
            listOf(
                "Friends lift you today. Say yes to company.",
                "A hope from a while back is worth another look.",
                "Good news likes a crowd. Share yours.",
            ),
            // 12: rest
            listOf(
                "Go gently. Rest is doing something.",
                "Listen to the quiet. An answer may be in it.",
                "Close a chapter tonight. Tomorrow starts clean.",
            ),
        )
}
