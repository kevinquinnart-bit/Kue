// v2026.12.31
package art.kquinn.kuehealth

// The Record tab: appointments, medicines, test results, and a summary for the doctor.

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import art.kquinn.kuehealth.Motion.arriving
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Today's medicines, each ticked with one tap. Shown on Today and on the Record tab. */
@Composable
internal fun Doses(today: LocalDate) {
    DisableSelection {
        for (x in Records.doses(Mine.kept.medicines, Mine.kept.taken, today)) Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Checkbox, onClickLabel = if (x.taken) "Not taken" else "Taken") {
                    Mine.take(x.key, !x.taken)
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(
                if (x.taken) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
                24.dp,
                if (x.taken) Fields.Good else K.KueBlue,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Words(x.medicine.name, 15, if (x.taken) K.Soft else K.Ink, bold = true)
                if (x.medicine.dose.isNotEmpty()) Words(x.medicine.dose, 12, K.Soft)
            }
            Words(if (x.taken) "Taken" else Records.time(x.time), 15, if (x.taken) Fields.Good else K.Ink)
        }
    }
}

object RecordTab {
    @Composable
    fun Show(onGo: (Screen) -> Unit) {
        val k = Mine.kept
        val today = LocalDate.now()
        val now = LocalDateTime.now()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Column(Modifier.arriving(0)) {
                Fields.OpenRow(
                    HealthIcons.FACE,
                    "How you feel",
                    if (k.symptoms.isEmpty()) "Write down a headache or a bad back, and see what goes with it"
                    else
                        k.symptoms.maxByOrNull { it.at }!!.let {
                            it.name + ", " + it.strength + " of 10 · tap to add"
                        },
                    colour = Shades.Rem,
                ) {
                    onGo(Screen.Feel)
                }
                Fields.OpenRow(
                    HealthIcons.CARE,
                    "Emergency card",
                    if (k.card.shown) "On your lock screen" else "What someone helping you should know",
                    colour = Shades.Heart,
                ) {
                    onGo(Screen.Card)
                }
                Fields.Head("Appointments")
                for (a in Records.coming(k.appointments, now)) Fields.OpenRow(
                    HealthIcons.CAL,
                    a.what,
                    Records.whenIs(a.at, today) + if (a.place.isEmpty()) "" else " · " + a.place,
                ) {
                    onGo(Screen.Visit(a.id))
                }
                Button("Add an appointment", icon = KueSettings.Icons.PLUS) { onGo(Screen.Visit("")) }
            }
            Column(Modifier.arriving(1)) {
                Fields.Head("Medicines")
                Doses(today)
                for (m in k.medicines.filter { !it.stopped }) Fields.OpenRow(
                    HealthIcons.PILL,
                    m.name,
                    listOf(
                            m.dose,
                            if (m.times.isEmpty()) "When needed" else m.times.joinToString(", ") { Records.time(it) },
                        )
                        .filter { it.isNotEmpty() }
                        .joinToString(" · "),
                    colour = Shades.Rem,
                ) {
                    onGo(Screen.Pill(m.id))
                }
                Button("Add a medicine", icon = KueSettings.Icons.PLUS) { onGo(Screen.Pill("")) }
                // Straight to where repeats are ordered, where there is one place for everyone.
                val context = LocalContext.current
                val repeats = Care.land(k.land, Units.country)?.links?.firstOrNull { it.repeats }
                if (repeats != null && k.medicines.any { !it.stopped })
                    Button("Order a repeat, " + repeats.name, icon = KueSettings.Icons.OPEN) {
                        Out.web(context, repeats.web)
                    }
                Fields.Head("Your care")
                Fields.OpenRow(
                    HealthIcons.CARE,
                    "GP, prescriptions, private cover",
                    if (k.care.isEmpty()) "Contacts and official pages"
                    else k.care.sortedBy { Care.KINDS.indexOf(it.kind) }.take(3).joinToString(" · ") { it.name },
                ) {
                    onGo(Screen.Care)
                }
            }
            Column(Modifier.arriving(2)) {
                Fields.Head("Test results")
                for (l in Records.byTest(k.results)) l.first().let { r ->
                    Fields.OpenRow(
                        HealthIcons.FLASK,
                        r.name,
                        (if (r.day.isEmpty()) "" else Records.date(r.day) + " · ") + Records.against(r),
                        Records.number(r.value),
                        Fields.Good,
                        if (Records.outside(r)) Fields.Warn else K.Soft,
                        r.unit,
                    ) {
                        onGo(Screen.Tests(r.name))
                    }
                }
                Button("Add a test result", icon = KueSettings.Icons.PLUS) { onGo(Screen.Test("", "")) }
            }
            Column(Modifier.arriving(3)) {
                Fields.Head("For the doctor")
                Fields.OpenRow(
                    KueSettings.Icons.DOCUMENT,
                    "Summary to share",
                    "Your last 30 days, medicines and results on one page",
                ) {
                    onGo(Screen.Doctor)
                }
                val past = Records.past(k.appointments, now)
                if (past.isNotEmpty()) {
                    Fields.Head("Past appointments")
                    for (a in past.take(10)) Fields.OpenRow(
                        HealthIcons.CAL,
                        a.what,
                        Records.whenIs(a.at, today),
                        colour = K.Soft,
                    ) {
                        onGo(Screen.Visit(a.id))
                    }
                }
                val stopped = k.medicines.filter { it.stopped }
                if (stopped.isNotEmpty()) {
                    Fields.Head("Stopped medicines")
                    for (m in stopped) Fields.OpenRow(HealthIcons.PILL, m.name, m.dose, colour = K.Soft) {
                        onGo(Screen.Pill(m.id))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** A page of fields under a title, scrolling. */
@Composable
internal fun Form(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Title(title, onBack, form = true)
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            content()
        }
    }
}

/** One appointment; a new one when [id] is blank. */
object VisitPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val old = Mine.kept.appointments.firstOrNull { it.id == id }
        var what by rememberSaveable { mutableStateOf(old?.what ?: "") }
        var day by rememberSaveable { mutableStateOf(old?.at?.substringBefore("T") ?: "") }
        var time by rememberSaveable { mutableStateOf(old?.at?.substringAfter("T")?.take(5) ?: "09:00") }
        var place by rememberSaveable { mutableStateOf(old?.place ?: "") }
        var notes by rememberSaveable { mutableStateOf(old?.notes ?: "") }
        var said by rememberSaveable { mutableStateOf("") }
        Form(if (old == null) "Add an appointment" else "Appointment", onBack) {
            Fields.Field("What it's for", what, "Blood test") { what = it.take(80) }
            if (old == null)
                Fields.Chips(
                    listOf("GP", "Dentist", "Optician", "Blood test", "Hospital", "Hearing") +
                        (if (Mine.women) listOf("Smear test", "Mammogram", "Midwife", "Baby scan") else emptyList()),
                    what,
                ) {
                    what = it
                }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Fields.Pick(
                    "Day",
                    if (day.isEmpty()) "Choose" else Records.date(day),
                    HealthIcons.CAL,
                    Modifier.weight(1f),
                ) {
                    Fields.pickDate(context, day) { day = it }
                }
                Fields.Pick("Time", Records.time(time), HealthIcons.CLOCK, Modifier.weight(1f)) {
                    Fields.pickTime(context, time) { time = it }
                }
            }
            Fields.Field("Where", place, "The surgery") { place = it.take(120) }
            Fields.Field("Notes, or questions to ask", notes, "Ask about the results") { notes = it.take(500) }
            if (said.isNotEmpty()) Words(said, 15, Fields.Wrong)
            Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                said = if (what.isBlank()) "Say what it's for." else if (day.isEmpty()) "Choose the day." else ""
                if (said.isEmpty()) {
                    val a =
                        Appointment(old?.id ?: Mine.newId(), what.trim(), day + "T" + time, place.trim(), notes.trim())
                    Mine.change { k -> k.copy(appointments = k.appointments.filterNot { it.id == a.id } + a) }
                    Health.told =
                        if (Mine.remindAppointments) "Saved. You'll be reminded the evening before and 2 hours before."
                        else "Saved."
                    onBack()
                }
            }
            if (old != null) {
                Button("Put it in my phone's calendar", icon = HealthIcons.CAL) {
                    val at = LocalDateTime.parse(old.at).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                                .putExtra(CalendarContract.Events.TITLE, old.what)
                                .putExtra(CalendarContract.Events.EVENT_LOCATION, old.place)
                                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at)
                                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + 1_800_000)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                        .onFailure { Health.told = "No calendar app answered." }
                }
                if (old.place.isNotEmpty())
                    Button("Show it on a map", icon = KueSettings.Icons.OPEN) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("geo:0,0?q=" + Uri.encode(old.place)),
                                    )
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                            .onFailure { Health.told = "No map app answered." }
                    }
                Fields.Remove(old.what) {
                    Mine.change { k -> k.copy(appointments = k.appointments.filterNot { it.id == old.id }) }
                    Health.told = "Removed."
                    onBack()
                }
            }
        }
    }
}

/** One medicine; a new one when [id] is blank. */
object PillPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val old = Mine.kept.medicines.firstOrNull { it.id == id }
        var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
        var dose by rememberSaveable { mutableStateOf(old?.dose ?: "") }
        var times by rememberSaveable { mutableStateOf(old?.times?.joinToString(",") ?: "") }
        var notes by rememberSaveable { mutableStateOf(old?.notes ?: "") }
        var said by rememberSaveable { mutableStateOf("") }
        val list = times.split(",").filter { it.isNotEmpty() }
        Form(if (old == null) "Add a medicine" else old.name, onBack) {
            Fields.Field("Name", name, "As it says on the box") { name = it.take(80) }
            Fields.Field("How much, from the label", dose, "1 tablet, 10 mg") { dose = it.take(80) }
            Column {
                Words("Times", 13, K.Soft)
                if (list.isEmpty()) Words("None: taken when needed, with no reminders", 13, K.Soft)
                for (t in list) Row(verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(HealthIcons.CLOCK, 20.dp, K.KueBlue)
                    Spacer(Modifier.width(10.dp))
                    Words(Records.time(t), 15, modifier = Modifier.weight(1f))
                    KueSettings.CloseButton(K.look, "Take off " + Records.time(t), 40.dp) {
                        times = (list - t).joinToString(",")
                    }
                }
                Button("Add a time", icon = KueSettings.Icons.PLUS) {
                    Fields.pickTime(context, "08:00") { times = (list + it).distinct().sorted().joinToString(",") }
                }
            }
            Fields.Field("Notes", notes, "With food") { notes = it.take(300) }
            if (said.isNotEmpty()) Words(said, 15, Fields.Wrong)
            Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                said = if (name.isBlank()) "Give it a name." else ""
                if (said.isEmpty()) {
                    val m =
                        Medicine(
                            old?.id ?: Mine.newId(),
                            name.trim(),
                            dose.trim(),
                            list,
                            notes.trim(),
                            old?.stopped ?: false,
                        )
                    Mine.change { k -> k.copy(medicines = k.medicines.filterNot { it.id == m.id } + m) }
                    Health.told = m.name + " saved."
                    onBack()
                }
            }
            if (list.isNotEmpty() && !Nudges.exact(context)) {
                Words("Android may hold reminders back by a few minutes to save battery.", 13, K.Soft)
                Button("Remind me on the minute", icon = KueSettings.Icons.RING) { Nudges.openExactSetting(context) }
            }
            if (old != null) {
                Button(if (old.stopped) "I'm taking it again" else "I've stopped taking it", icon = HealthIcons.PILL) {
                    Mine.change { k ->
                        k.copy(
                            medicines = k.medicines.map { if (it.id == old.id) it.copy(stopped = !it.stopped) else it }
                        )
                    }
                    Health.told =
                        old.name +
                            if (old.stopped) " is back on your list." else " marked as stopped. No more reminders."
                    onBack()
                }
                Fields.Remove(old.name) {
                    Mine.change { k -> k.copy(medicines = k.medicines.filterNot { it.id == old.id }) }
                    Health.told = "Removed."
                    onBack()
                }
            }
            Words(
                "KueHealth only reminds you. For how much to take, or a missed dose, follow the label or ask your pharmacist.",
                13,
                K.Soft,
            )
        }
    }
}

/** One test over time. */
object TestsPage {
    @Composable
    fun Show(name: String, onGo: (Screen) -> Unit, onBack: () -> Unit) {
        val list =
            Records.byTest(Mine.kept.results).firstOrNull { l -> l.any { it.name.equals(name, ignoreCase = true) } }
        val first = list?.first()
        Column(Modifier.fillMaxSize()) {
            Title(first?.name ?: name, onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (list != null && first != null) {
                    val old = list.reversed()
                    var picked by remember(list.size) { mutableIntStateOf(old.lastIndex) }
                    val p = old[picked.coerceIn(old.indices)]
                    Row(verticalAlignment = Alignment.Bottom) {
                        Words(Records.number(p.value), 40, bold = true)
                        Spacer(Modifier.width(8.dp))
                        Words(p.unit, 15, K.Soft, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Words(
                        (if (p.day.isEmpty()) "" else Records.date(p.day) + " · ") +
                            Records.against(p) +
                            if (Records.range(p).isEmpty()) "" else " (" + Records.range(p) + ")",
                        15,
                        if (Records.outside(p)) Fields.Warn else K.Soft,
                    )
                    if (old.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        val points =
                            remember(old) { old.mapIndexed { i, r -> i / (old.size - 1f) to r.value.toFloat() } }
                        Charts.ScrubLine(points, Fields.Good, 140.dp, picked) { picked = it }
                        val gap = old.last().value - old[old.lastIndex - 1].value
                        if (gap != 0.0)
                            Words(
                                (if (gap > 0) "Up " else "Down ") +
                                    Records.number(Math.round(Math.abs(gap) * 100) / 100.0) +
                                    " since the one before",
                                13,
                                K.Soft,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                    }
                    Button("Add another", main = true, icon = KueSettings.Icons.PLUS) {
                        onGo(Screen.Test("", first.name))
                    }
                    Fields.Head("Every result")
                    for (r in list) Fields.OpenRow(
                        HealthIcons.FLASK,
                        if (r.day.isEmpty()) "No date" else Records.date(r.day),
                        Records.against(r) + if (r.notes.isEmpty()) "" else " · " + r.notes,
                        Records.number(r.value),
                        Fields.Good,
                        if (Records.outside(r)) Fields.Warn else K.Soft,
                        r.unit,
                    ) {
                        onGo(Screen.Test(r.id, r.name))
                    }
                    Words(
                        "The range is the one printed on your result. Outside it isn't always a worry, and in it isn't always the whole story: ask whoever ordered the test.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else Words("Nothing here now.", 15, K.Soft)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** One test result typed in; a new one when [id] is blank, started from the last one of [name]. */
object TestPage {
    /** Common tests and the units UK labs print. The range is always the one on the person's own result. */
    private val common =
        listOf(
            "Cholesterol" to "mmol/L",
            "HbA1c" to "mmol/mol",
            "Blood sugar" to "mmol/L",
            "Kidney (eGFR)" to "mL/min",
            "Iron (ferritin)" to "µg/L",
            "Vitamin D" to "nmol/L",
            "Thyroid (TSH)" to "mU/L",
            "PSA" to "µg/L",
        )

    @Composable
    fun Show(id: String, start: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val old = Mine.kept.results.firstOrNull { it.id == id }
        val like =
            old
                ?: Mine.kept.results
                    .filter { start.isNotEmpty() && it.name.equals(start, ignoreCase = true) }
                    .maxByOrNull { it.day }
        var name by rememberSaveable { mutableStateOf(old?.name ?: start) }
        var value by rememberSaveable { mutableStateOf(old?.let { Records.number(it.value) } ?: "") }
        var unit by rememberSaveable { mutableStateOf(like?.unit ?: "") }
        var low by rememberSaveable { mutableStateOf(like?.low?.let { Records.number(it) } ?: "") }
        var high by rememberSaveable { mutableStateOf(like?.high?.let { Records.number(it) } ?: "") }
        var day by rememberSaveable { mutableStateOf(old?.day ?: LocalDate.now().toString()) }
        var notes by rememberSaveable { mutableStateOf(old?.notes ?: "") }
        var said by rememberSaveable { mutableStateOf("") }
        Form(if (old == null) "Add a test result" else "Test result", onBack) {
            Fields.Field("Test", name, "Cholesterol") { name = it.take(60) }
            if (old == null && start.isEmpty())
                Fields.Chips(common.map { it.first }, name) { c ->
                    name = c
                    unit = common.first { it.first == c }.second
                }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Fields.Field("Result", value, "4.8", true, Modifier.weight(1f)) { value = it.take(10) }
                Fields.Field("Unit", unit, "mmol/L", false, Modifier.weight(1f)) { unit = it.take(20) }
            }
            Words("The range printed on it, if there is one", 13, K.Soft)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Fields.Field("From", low, "", true, Modifier.weight(1f)) { low = it.take(10) }
                Fields.Field("To", high, "5", true, Modifier.weight(1f)) { high = it.take(10) }
            }
            Fields.Pick("Day", Records.date(day), HealthIcons.CAL) { Fields.pickDate(context, day) { day = it } }
            Fields.Field("Notes", notes, "Fasting") { notes = it.take(300) }
            if (said.isNotEmpty()) Words(said, 15, Fields.Wrong)
            Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                val v = Records.typed(value)
                val l = Records.typed(low)
                val h = Records.typed(high)
                said =
                    when {
                        name.isBlank() -> "Say which test it is."
                        v == null -> "The result isn't a number."
                        (low.isNotBlank() && l == null) || (high.isNotBlank() && h == null) ->
                            "The range isn't a number."
                        l != null && h != null && l > h -> "The range is the wrong way round."
                        else -> ""
                    }
                if (said.isEmpty() && v != null) {
                    val r = TestResult(old?.id ?: Mine.newId(), name.trim(), v, unit.trim(), l, h, day, notes.trim())
                    Mine.change { k -> k.copy(results = k.results.filterNot { it.id == r.id } + r) }
                    Health.told = r.name + " saved."
                    onBack()
                }
            }
            if (old != null)
                Fields.Remove("this result") {
                    Mine.change { k -> k.copy(results = k.results.filterNot { it.id == old.id }) }
                    Health.told = "Removed."
                    onBack()
                }
        }
    }
}

/** The summary for a doctor, sent only where the person sends it. */
object DoctorPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var women by rememberSaveable { mutableStateOf(true) }
        val has = Mine.women && Cycle.summary(Mine.kept.women, LocalDate.now()).isNotEmpty()
        val called = Care.numberName(Care.land(Mine.kept.land, Units.country)).takeIf { Mine.kept.health.isNotEmpty() }
        var numbered by rememberSaveable { mutableStateOf(false) }
        val text =
            remember(Mine.kept, Health.month, women && has, numbered && called != null) {
                Readings.doctor(
                    Mine.kept,
                    Health.month,
                    ZoneId.systemDefault(),
                    women && has,
                    if (numbered && called != null) called + ": " + Care.spaced(Mine.kept.health) else "",
                )
            }
        Form("For the doctor", onBack) {
            Words("Read it through first. It goes nowhere unless you share it.", 13, K.Soft)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Share it", main = true, icon = KueSettings.Icons.OPEN) {
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                    Intent(Intent.ACTION_SEND)
                                        .setType("text/plain")
                                        .putExtra(Intent.EXTRA_SUBJECT, "Health summary")
                                        .putExtra(Intent.EXTRA_TEXT, text),
                                    "Share your summary",
                                )
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                Button("Copy", icon = KueSettings.Icons.DOCUMENT) {
                    context
                        .getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Health summary", text))
                    Health.told = "Copied."
                }
            }
            if (called != null)
                KueSettings.Toggle("Include my $called", "So it can be matched to your record.", numbered, K.look) {
                    numbered = it
                }
            if (has)
                KueSettings.Toggle(
                    "Include women's health",
                    "Turn it off if someone else will read this.",
                    women,
                    K.look,
                ) {
                    women = it
                }
            Box(Modifier.fillMaxWidth()) { Words(text, 15) }
        }
    }
}
