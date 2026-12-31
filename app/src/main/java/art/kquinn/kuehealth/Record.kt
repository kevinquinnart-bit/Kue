// v2026.12.31
package art.kquinn.kuehealth

// What the person adds themselves: readings, appointments, test results and medicines.

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** A reading typed in: [kind] is a [Measure]'s name; [b] only for blood pressure's lower number. */
data class Entry(val id: String, val kind: String, val at: Long, val a: Double, val b: Double = 0.0)

/** [at]: the day and time, "2027-01-14T09:30". */
data class Appointment(val id: String, val what: String, val at: String, val place: String = "", val notes: String = "")

/** One test result. [low] and [high]: the range printed on it, when there is one. */
data class TestResult(
    val id: String,
    val name: String,
    val value: Double,
    val unit: String = "",
    val low: Double? = null,
    val high: Double? = null,
    val day: String = "",
    val notes: String = "",
)

/** A medicine and the [times] it is taken ("08:00"). No times: only when needed, so no reminders. */
data class Medicine(
    val id: String,
    val name: String,
    val dose: String = "",
    val times: List<String> = emptyList(),
    val notes: String = "",
    val stopped: Boolean = false,
)

/** One time of one medicine on one day. */
data class Dose(val medicine: Medicine, val time: String, val taken: Boolean, val key: String)

/**
 * Everything added, kept as one. [taken]: "medicine|day|time"; [later]: "when|medicine|day|time" for "in 30 minutes".
 */
data class Kept(
    val born: String = "",
    val height: Double = 0.0,
    val entries: List<Entry> = emptyList(),
    val appointments: List<Appointment> = emptyList(),
    val results: List<TestResult> = emptyList(),
    val medicines: List<Medicine> = emptyList(),
    val taken: List<String> = emptyList(),
    val later: List<String> = emptyList(),
    val ages: Map<String, Double> = emptyMap(),
    val goalWeight: Double = 0.0,
    val bed: String = "",
    val women: Women = Women(),
    val care: List<Carer> = emptyList(),
    /** The NHS (or CHI, or Health and Care) number, ten digits. */
    val health: String = "",
    /** The country picked on Your care; empty goes by the phone. */
    val land: String = "",
    val symptoms: List<Symptom> = emptyList(),
    val checks: List<Check> = emptyList(),
    val card: Card = Card(),
    val quits: List<Quit> = emptyList(),
)

/** A reminder to come. [dose]: its key, for a medicine's "Taken" and "In 30 minutes". */
data class Nudge(val at: Long, val key: String, val title: String, val body: String, val dose: String? = null)

/** The sums and words for the record, so the checks can test them. */
object Records {
    private val nice = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val niceYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
    private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.UK)

    fun time(t: String): String = runCatching { LocalTime.parse(t).format(clock).lowercase() }.getOrDefault(t)

    fun date(d: String): String = runCatching { LocalDate.parse(d).format(niceYear) }.getOrDefault(d)

    fun shortDay(d: LocalDate, today: LocalDate): String =
        when (d) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> d.format(if (d.year == today.year) nice else niceYear)
        }

    /** "Tomorrow, 9:30 am", "Thu 14 Jan, 9:30 am". */
    fun whenIs(at: String, today: LocalDate): String = runCatching {
        LocalDateTime.parse(at).let { shortDay(it.toLocalDate(), today) + ", " + it.format(clock).lowercase() }
    }
        .getOrDefault(at)

    /** "6", "6.4": no needless noughts. */
    fun number(n: Double): String =
        if (n == Math.rint(n) && Math.abs(n) < 1e12) n.toLong().toString()
        else "%.2f".format(Locale.UK, n).trimEnd('0').trimEnd('.')

    /** What was typed as a number: "6,4" and "6.4" alike; null when it isn't one. */
    fun typed(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

    fun doses(medicines: List<Medicine>, taken: List<String>, day: LocalDate): List<Dose> =
        medicines
            .filter { !it.stopped }
            .flatMap { m -> m.times.map { t -> (m.id + "|" + day + "|" + t).let { Dose(m, t, it in taken, it) } } }
            .sortedWith(compareBy({ it.time }, { it.medicine.name }))

    fun coming(list: List<Appointment>, now: LocalDateTime): List<Appointment> =
        list
            .filter { a -> runCatching { LocalDateTime.parse(a.at).plusHours(1) > now }.getOrDefault(false) }
            .sortedBy { it.at }

    fun past(list: List<Appointment>, now: LocalDateTime): List<Appointment> =
        (list - coming(list, now).toSet()).sortedByDescending { it.at }

    /** Against the range printed on the result, never one of ours. */
    fun against(r: TestResult): String =
        when {
            r.low == null && r.high == null -> "No range given"
            r.low != null && r.value < r.low -> "Below the range"
            r.high != null && r.value > r.high -> "Above the range"
            else -> "In range"
        }

    fun outside(r: TestResult) = against(r).let { it.startsWith("Above") || it.startsWith("Below") }

    /** "3 to 5", "under 5", "over 60". */
    fun range(r: TestResult): String =
        when {
            r.low != null && r.high != null -> number(r.low) + " to " + number(r.high)
            r.high != null -> "under " + number(r.high)
            r.low != null -> "over " + number(r.low)
            else -> ""
        }

    /**
     * Each test's results, newest first; the tests themselves by their newest. Names differing only in capitals are one
     * test.
     */
    fun byTest(list: List<TestResult>): List<List<TestResult>> =
        list
            .groupBy { it.name.trim().lowercase() }
            .values
            .map { l -> l.sortedByDescending { it.day } }
            .sortedByDescending { it.first().day }

    /** Every reminder after [from] and up to [to], soonest first. */
    fun nudges(
        k: Kept,
        medicines: Boolean,
        appointments: Boolean,
        from: Long,
        to: Long,
        zone: ZoneId,
        periods: Boolean = true,
    ): List<Nudge> {
        val out = ArrayList<Nudge>()
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        val first = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        val last = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
        if (medicines) {
            var d = first
            while (!d.isAfter(last)) {
                for (x in doses(k.medicines, k.taken, d)) if (!x.taken)
                    runCatching { out += doseNudge(ms(d.atTime(LocalTime.parse(x.time))), x) }
                d = d.plusDays(1)
            }
            for (l in k.later) {
                val (at, key) = l.split("|", limit = 2).takeIf { it.size == 2 } ?: continue
                if (key in k.taken) continue
                val m = k.medicines.firstOrNull { it.id == key.substringBefore("|") && !it.stopped } ?: continue
                out += doseNudge(at.toLongOrNull() ?: continue, Dose(m, key.substringAfterLast("|"), false, key))
            }
        }
        if (appointments)
            for (a in k.appointments) {
                val t = runCatching { LocalDateTime.parse(a.at) }.getOrNull() ?: continue
                val where = if (a.place.isEmpty()) "" else " · " + a.place
                out +=
                    Nudge(
                        ms(t.toLocalDate().minusDays(1).atTime(18, 0)),
                        a.id + "|day",
                        "Tomorrow: " + a.what,
                        time(t.toLocalTime().toString()) + where,
                    )
                out +=
                    Nudge(
                        ms(t.minusHours(2)),
                        a.id + "|soon",
                        a.what + " at " + time(t.toLocalTime().toString()),
                        "In 2 hours" + where,
                    )
            }
        // Two days before the next period is likely, at 9 in the morning. Only once a real cycle is known.
        if (periods && k.women.stage == "periods")
            Cycle.next(k.women.periods)
                ?.takeIf { it.known }
                ?.let { n ->
                    out +=
                        Nudge(
                            ms(n.day.minusDays(2).atTime(9, 0)),
                            "period|" + n.day,
                            "Your period may start soon",
                            "Around " + n.day.format(nice) + ", going by your own cycles",
                        )
                }
        if (k.bed.isNotEmpty()) {
            var d = first
            while (!d.isAfter(last.plusDays(1))) {
                // A bed time after midnight belongs to the evening before.
                runCatching { LocalTime.parse(k.bed) }
                    .getOrNull()
                    ?.let {
                        out +=
                            Nudge(
                                ms(d.atTime(it).minusMinutes(45)),
                                "bed|$d",
                                "Time to wind down",
                                "Bed in 45 minutes, at " + time(k.bed),
                            )
                    }
                d = d.plusDays(1)
            }
        }
        return out.filter { it.at in (from + 1)..to }.distinctBy { it.key + it.at }.sortedBy { it.at }
    }

    private fun doseNudge(at: Long, x: Dose) =
        Nudge(
            at,
            "dose|" + x.key,
            x.medicine.name,
            (if (x.medicine.dose.isEmpty()) "" else x.medicine.dose + " · ") + time(x.time),
            x.key,
        )

    /** How many of [nights] began within half an hour of [bed]. */
    fun onTime(nights: List<Night>, bed: String, zone: ZoneId): Int {
        val want = runCatching { LocalTime.parse(bed) }.getOrNull() ?: return 0
        return nights.count { n ->
            val gap = Math.abs(Duration.between(want, n.start.atZone(zone).toLocalTime()).toMinutes())
            minOf(gap, 1440 - gap) <= 30
        }
    }

    /** This week's walking target: the week before's average and 500 more, in hundreds, never past the goal. */
    fun walkTarget(weekBefore: List<Day>, goal: Long): Long? =
        Sums.averageSteps(weekBefore)?.let { minOf((it + 500 + 50) / 100 * 100, maxOf(goal, 0)) }

    /** Body mass index; null without a height. */
    fun bmi(kg: Double, cm: Double): Double? = if (cm < 50 || kg <= 0) null else kg / (cm / 100 * cm / 100)
}

/** What the person has added, kept on this phone (and in Android's own backup). Every change is saved at once. */
object Mine {
    var kept by mutableStateOf(Kept())
        private set

    /** Two whole-app switches, on to start. */
    var remindMedicines by mutableStateOf(true)
        private set

    var remindAppointments by mutableStateOf(true)
        private set

    /** Women's health shown at all (Settings, or "Not for me" on its page), and its reminder. Both on to start. */
    var women by mutableStateOf(true)
        private set

    var remindPeriods by mutableStateOf(true)
        private set

    private val gson = Gson()
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
        remindMedicines = prefs().getBoolean("medicines", true)
        remindAppointments = prefs().getBoolean("appointments", true)
        women = prefs().getBoolean("women", true)
        remindPeriods = prefs().getBoolean("periods", true)
        Units.init(app)
        kept = prefs().getString("kept", null)?.let { read(it) } ?: Kept()
    }

    fun ready() = ::app.isInitialized

    private fun prefs() = app.getSharedPreferences("record", Context.MODE_PRIVATE)

    /** From a saved copy; null when it isn't one. Anything missing from an older copy is filled in. */
    fun read(text: String): Kept? = runCatching {
        val k: Kept? = gson.fromJson(text, Kept::class.java)
        if (k == null) return null
        val born: String? = k.born
        val bed: String? = k.bed
        val e: List<Entry>? = k.entries
        val a: List<Appointment>? = k.appointments
        val r: List<TestResult>? = k.results
        val m: List<Medicine>? = k.medicines
        val t: List<String>? = k.taken
        val l: List<String>? = k.later
        val g: Map<String, Double>? = k.ages
        val c: List<Carer>? = k.care
        val n: String? = k.health
        val at: String? = k.land
        val s: List<Symptom>? = k.symptoms
        val x: List<Check>? = k.checks
        val card: Card? = k.card
        val q: List<Quit>? = k.quits
        Kept(
            born.orEmpty(),
            k.height,
            e.orEmpty(),
            a.orEmpty(),
            r.orEmpty(),
            m.orEmpty(),
            t.orEmpty(),
            l.orEmpty(),
            g.orEmpty(),
            k.goalWeight,
            bed.orEmpty(),
            readWomen(k.women),
            c.orEmpty(),
            n.orEmpty(),
            at.orEmpty(),
            s.orEmpty(),
            x.orEmpty(),
            card ?: Card(),
            q.orEmpty(),
        )
    }
        .onFailure { Report.note("couldn't read what was added: " + it.message) }
        .getOrNull()

    private fun readWomen(w: Women?): Women {
        if (w == null) return Women()
        val s: String? = w.stage
        val p: List<Period>? = w.periods
        val d: Map<String, DayNote>? = w.days
        val g: List<String>? = w.gone
        val u: String? = w.due
        return Women(s ?: "periods", p.orEmpty(), d.orEmpty(), g.orEmpty(), u.orEmpty())
    }

    fun text(): String = gson.toJson(kept)

    /** Changes what is kept, saves it and sets the next reminder. */
    @Synchronized
    fun change(f: (Kept) -> Kept) {
        kept = f(kept)
        prefs().edit().putString("kept", gson.toJson(kept)).apply()
        Nudges.schedule(app)
    }

    fun chooseMedicines(on: Boolean) {
        remindMedicines = on
        prefs().edit().putBoolean("medicines", on).apply()
        Nudges.schedule(app)
    }

    fun chooseAppointments(on: Boolean) {
        remindAppointments = on
        prefs().edit().putBoolean("appointments", on).apply()
        Nudges.schedule(app)
    }

    fun chooseWomen(on: Boolean) {
        women = on
        prefs().edit().putBoolean("women", on).apply()
        Nudges.schedule(app)
    }

    fun choosePeriods(on: Boolean) {
        remindPeriods = on
        prefs().edit().putBoolean("periods", on).apply()
        Nudges.schedule(app)
    }

    /** A medicine's time marked as taken, or not. Three months are kept. */
    fun take(key: String, yes: Boolean) = change { k ->
        val old = LocalDate.now().minusDays(92).toString()
        k.copy(
            taken =
                (if (yes) k.taken + key else k.taken - key).distinct().filter {
                    it.split("|").getOrElse(1) { "" } >= old
                },
            later = k.later.filterNot { it.endsWith(key) },
        )
    }

    fun add(m: Measure, a: Double, b: Double = 0.0, at: Long = System.currentTimeMillis()) = change {
        it.copy(entries = it.entries + Entry(newId(), m.name, at, a, b))
    }

    fun newId(): String = UUID.randomUUID().toString()
}
