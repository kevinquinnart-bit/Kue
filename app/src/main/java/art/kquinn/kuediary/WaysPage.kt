// v2026.12.31
package art.kquinn.kuediary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.TextStyle as DayStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The parts of Settings that say how the diary itself works. */
object WaysPage {
    /** The fanned-out list that is open, one at a time. */
    private var fanned by mutableStateOf("")

    @Composable
    private fun Many(label: String, options: List<String>, chosen: Int, onPick: (Int) -> Unit) =
        KueSettings.FanOut(
            label,
            options,
            chosen,
            fanned == label,
            K.look,
            { fanned = if (it) label else "" },
            {
                fanned = ""
                onPick(it)
            },
        )

    /** The diaries side by side: each one's name, colour, whether it shows, and what its new entries remind of. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun Diaries() {
        val look = K.look
        var open by rememberSaveable { mutableStateOf("-") }
        var adding by rememberSaveable { mutableStateOf("") }
        for (v in Shelf.volumes) {
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = v.name) { open = if (open == v.id) "-" else v.id }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(Shelf.colour(v.colour)))
                    Spacer(Modifier.width(12.dp))
                    Words(v.name, 15, if (v.shown) K.Ink else K.Soft)
                }
                IconButton(if (v.shown) KueSettings.Icons.EYE else KueSettings.Icons.EYE_OFF, if (v.shown) "Hide ${v.name}" else "Show ${v.name}") {
                    Shelf.put(v.copy(shown = !v.shown))
                    Diary.mirrorNow()
                }
            }
            KueMotion.Fold(open == v.id) {
                Column(Modifier.fillMaxWidth().padding(start = 26.dp, bottom = 10.dp)) {
                    EditPage.Field(v.name, "Its name", KeyboardCapitalization.Words) { Shelf.put(v.copy(name = it)) }
                    FlowRow {
                        for (n in 1..Shelf.COLOURS.size) Box(
                            Modifier.size(38.dp)
                                .clip(CircleShape)
                                .clickable(onClickLabel = Shelf.COLOURS[n - 1].first) {
                                    Shelf.put(v.copy(colour = n))
                                    Diary.mirrorNow()
                                }
                                .padding(5.dp)
                                .then(if (n == v.colour) Modifier.border(2.dp, K.Accent, CircleShape) else Modifier)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(Shelf.colour(n))
                        )
                    }
                    KueSettings.Toggle("Notices", "", v.notices, look) {
                        Shelf.put(v.copy(notices = it))
                        Notices.schedule()
                    }
                    KueSettings.Heading("New entries remind me", look)
                    Reminds(v.remind, false) { Shelf.put(v.copy(remind = it)) }
                    KueSettings.Heading("New all-day entries remind me", look)
                    Reminds(v.remindDay, true) { Shelf.put(v.copy(remindDay = it)) }
                    if (v.id.isNotEmpty())
                        Button("Take this diary away", icon = KueSettings.Icons.BIN) {
                            Shelf.remove(v.id)
                            Diary.told = "What was in it is in your own diary now"
                        }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val add = {
                if (adding.isNotBlank()) open = Shelf.add(adding).id
                adding = ""
            }
            EditPage.Field(adding, "Another diary: Football, Granny, Choir", KeyboardCapitalization.Words, modifier = Modifier.weight(1f), onDone = add) { adding = it }
            if (adding.isNotBlank()) Chip("Add", KueSettings.Icons.PLUS, main = true) { add() }
        }
    }

    /** Reminders as chips that are on or off. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Reminds(on: List<Int>, allDay: Boolean, onChange: (List<Int>) -> Unit) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (m in (if (allDay) EditPage.DAY_REMINDERS else EditPage.REMINDERS).filter { it >= 0 }) Chip(EditPage.short(m, allDay), on = m in on) {
                onChange((if (m in on) on - m else on + m).sorted())
            }
        }
    }

    @Composable
    fun Dates() {
        val look = K.look
        KueSettings.Choices("Start of the week", Ways.STARTS.map { it.getDisplayName(DayStyle.FULL, Locale.UK) }, Ways.STARTS.indexOf(Ways.weekStart), look) {
            Ways.chooseWeekStart(Ways.STARTS[it])
        }
        KueSettings.Choices("Clock", Ways.CLOCKS, Ways.clock, look) { Ways.chooseClock(it) }
        KueSettings.Toggle("Week numbers", "", Ways.weekNumbers, look) { Ways.chooseWeekNumbers(it) }
        var other by remember { mutableStateOf(Ways.zone.isNotEmpty()) }
        KueSettings.Toggle("Use my phone's time zone", "Off keeps every time in one place's zone, wherever you are.", !other, look) { want ->
            other = !want
            if (want) Ways.chooseZone("")
        }
        if (other) Zones.Pick(Ways.zone, "Use the phone's") { Ways.chooseZone(it) }
        KueSettings.Heading("Another place's time beside the hours", look)
        Zones.Pick(Ways.second, "None") { Ways.chooseSecond(it) }
        Many("Bank holidays", Holidays.PLACES.map { it.second }, Holidays.PLACES.indexOfFirst { it.first == Ways.holidays }.coerceAtLeast(0)) {
            Ways.chooseHolidays(Holidays.PLACES[it].first)
        }
        Many("Another calendar's dates", OtherDates.ALL.map { it.second }, OtherDates.ALL.indexOfFirst { it.first == Ways.other }.coerceAtLeast(0)) {
            Ways.chooseOther(OtherDates.ALL[it].first)
        }
    }

    @Composable
    fun Shows() {
        val look = K.look
        KueSettings.Toggle("Pictures", "A little drawing of what each entry is about.", Ways.pictures, look) { Ways.choosePictures(it) }
        KueSettings.Toggle("Daylight on the page", "The hours are as light or dark as it is outside.", Ways.daylight, look) { Ways.chooseDaylight(it) }
        KueSettings.Toggle("Short entries as tall as half an hour", "So their words can be read.", Ways.roomy, look) { Ways.chooseRoomy(it) }
        KueSettings.Toggle("Finished tasks", "Kept in sight with a line through.", Ways.doneTasks, look) { Ways.chooseDoneTasks(it) }
        KueSettings.Toggle("Invites you said no to", "", Ways.declined, look) { Ways.chooseDeclined(it) }
        KueSettings.Toggle("Say what's due again", "Notices what comes round, like a haircut or lunch with a friend, and says when it's time.", Ways.rhythms, look) { Ways.chooseRhythms(it) }
        Many("A new entry lasts", Ways.LENGTHS.map { EditPage.span(it) }, Ways.LENGTHS.indexOf(Ways.length).coerceAtLeast(0)) { Ways.chooseLength(Ways.LENGTHS[it]) }
    }

    @Composable
    fun Asked() {
        val look = K.look
        KueSettings.Choices("When an invite is opened", Ways.INVITES, Ways.invites, look) { Ways.chooseInvites(it) }
        KueSettings.Heading("Your email, for invites you send", look)
        EditPage.Field(Ways.email, "Answers come back to it", KeyboardCapitalization.None, kind = KeyboardType.Email) { Ways.chooseEmail(it) }
        KueSettings.Choices("Video call for a new meeting", Ways.VIDEO, Ways.video, look) { Ways.chooseVideo(it) }
        if (Ways.video == 1)
            EditPage.Field(Ways.videoLink, "Your own Zoom, Meet or Teams link", KeyboardCapitalization.None, kind = KeyboardType.Uri) { Ways.chooseVideoLink(it) }
        if (Ways.video == 2) KueSettings.Note("Jitsi is free. Whoever starts the call signs in with Google, Facebook or GitHub; everyone else just opens the link.", look)
    }

    @Composable
    fun Quick() {
        KueSettings.Note("One tap on an entry sends one of these to whoever you pick.", K.look)
        val list = Ways.quick
        for ((i, q) in list.withIndex()) Row(verticalAlignment = Alignment.CenterVertically) {
            EditPage.Field(q, "", KeyboardCapitalization.Sentences, lines = 3, modifier = Modifier.weight(1f)) { t ->
                Ways.chooseQuick(list.mapIndexed { n, x -> if (n == i) t.replace("\n", " ") else x })
            }
            IconButton(KueSettings.Icons.CROSS, "Take it away") { Ways.chooseQuick(list.filterIndexed { n, _ -> n != i }) }
        }
        if (list.size < 8) Button("Another", icon = KueSettings.Icons.PLUS) { Ways.chooseQuick(list + "On my way.") }
    }

    @Composable
    fun Weather() {
        val look = K.look
        val scope = rememberCoroutineScope()
        val at = Sky.place
        if (at != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(EditPage.PIN, 20.dp, K.Soft)
                Spacer(Modifier.width(12.dp))
                Words(at.name, 15, modifier = Modifier.weight(1f))
                IconButton(KueSettings.Icons.CROSS, "No weather") { Sky.choose(null) }
            }
            if (Sky.days.isEmpty()) KueSettings.Note("It comes in when the diary is next opened with internet.", look)
        } else {
            var typing by rememberSaveable { mutableStateOf("") }
            var found by remember { mutableStateOf<List<Sky.Place>?>(null) }
            val search = {
                scope.launch {
                    found = null
                    found = withContext(Dispatchers.IO) { Sky.find(typing.trim()) }
                }
                Unit
            }
            KueSettings.Note("The next nine days' weather on every day, and rain on the hours it's due.", look)
            Row(verticalAlignment = Alignment.CenterVertically) {
                EditPage.Field(typing, "Your town", KeyboardCapitalization.Words, modifier = Modifier.weight(1f), onDone = search) { typing = it }
                if (typing.isNotBlank()) Chip("Find", KueSettings.Icons.SEARCH, main = true) { search() }
            }
            if (found?.isEmpty() == true) KueSettings.Note("No place by that name was found. Check you're online, or try the nearest big town.", look)
            for (p in found.orEmpty()) Button(p.name, icon = EditPage.PIN) {
                Sky.choose(p)
                scope.launch { Sky.refresh() }
            }
        }
        KueSettings.Note("Weather: " + Norway.CREDIT + ". Only the place is sent, to about a kilometre.", look)
    }

    private val HOURS = listOf(-1) + (5..23)

    private fun hour(h: Int) = if (h < 0) "Off" else Ways.say(LocalTime.of(h, 0))

    @Composable
    fun Notes() {
        val context = LocalContext.current
        val look = K.look
        KueSettings.Toggle("Entries", "Each diary has its own reminders: KueDiary › Diaries.", Ways.noticeEntries, look) { Ways.chooseNotices(entries = it) }
        KueSettings.Toggle("Tasks", "When one is due.", Ways.noticeTasks, look) { Ways.chooseNotices(tasks = it) }
        KueSettings.Toggle("Late tasks", "At nine the morning after, then once a week.", Ways.noticeOverdue, look) { Ways.chooseNotices(late = it) }
        Many("The day ahead", HOURS.filter { it < 13 }.map { hour(it) }, HOURS.indexOf(Ways.morning).coerceAtLeast(0)) { Ways.chooseMorning(HOURS[it]) }
        val evenings = listOf(-1) + (16..23)
        Many("Tomorrow, the night before", evenings.map { hour(it) }, evenings.indexOf(Ways.evening).coerceAtLeast(0)) { Ways.chooseEvening(evenings[it]) }
        KueSettings.Toggle(
            "Learn how long I take to go",
            when {
                !Ways.learns -> "Press On my way when you go, and the next one comes that much sooner."
                Away.late.size < 3 -> "Press On my way on a Time to go notice, and the next one comes that much sooner."
                Away.sooner == 0 -> "You go as soon as you're told."
                else -> "You usually go ${Away.sooner} min after you're told, so you're told ${Away.sooner} min sooner."
            },
            Ways.learns,
            look,
        ) {
            Ways.chooseLearns(it)
        }
        if (Away.late.isNotEmpty()) Button("Forget what it learned") { Away.forget() }
        if (!Notices.exact(context)) {
            KueSettings.Note("Android is holding KueDiary's reminders back by a few minutes.", look)
            Button("Let them come on time", main = true, icon = KueSettings.Icons.NOTICES) { Notices.openExactSetting(context) }
        }
    }
}
