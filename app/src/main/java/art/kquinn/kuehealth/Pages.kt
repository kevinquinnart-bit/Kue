// v2026.12.27.4
package art.kquinn.kuehealth

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import art.kquinn.kuehealth.Motion.arriving
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Colours for sleep stages, the same everywhere they are shown. */
object Shades {
    val Deep: Color
        get() = KueSettings.deepened(Color(0xFF3F51B5))

    val Light: Color
        get() = KueSettings.deepened(Color(0xFF5CCEFF))

    val Rem: Color
        get() = KueSettings.deepened(Color(0xFFB388FF))

    val Awake: Color
        get() = KueSettings.deepened(Color(0xFFFFB74D))

    val Heart: Color
        get() = KueSettings.deepened(Color(0xFFE5534B))

    /** Who counted the steps: this phone, or the watch alone (both together: Kue blue). */
    val Phone: Color
        get() = KueSettings.deepened(Color(0xFF3DDC97))

    val Watch: Color
        get() = KueSettings.deepened(Color(0xFFB388FF))
}

/** The front page: today, last night, heart rate, the week, and where it all comes from. */
object TodayPage {
    @Composable
    fun Show(tab: String, tabs: List<String>, onHome: () -> Unit, onSettings: () -> Unit, onGo: (Screen) -> Unit) {
        val onDay = { d: LocalDate, p: Part -> onGo(Screen.Day(d, p)) }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        val ask =
            rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { got ->
                Report.note("allowed: " + got.size + " of " + Health.wanted.size)
                scope.launch { Health.refresh(context) }
            }
        // The "KueHealth … is on" notice needs Android's yes (13 on). Asked once, after the other questions: Android
        // takes one at a time.
        val askNotices =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                Report.note("notices allowed: $ok")
                if (ok) Reopen.catchUp(context)
            }
        val notices = { if (Reopen.mayAsk(context)) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS) }
        // The phone's own steps: asked once by itself, then only from the line under today's steps.
        val askPhone =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                Report.note("phone steps allowed: $ok")
                if (!ok) notices()
                if (ok) scope.launch { Health.refresh(context) }
                else Health.told = "Not allowed. It's under Settings, Privacy and storage, Device permissions."
            }
        LaunchedEffect(Health.reading != null, Health.phone) {
            if (Health.reading == null) return@LaunchedEffect
            if (Health.phone == "ask" && Health.firstAsk()) askPhone.launch(PhoneSteps.PERMISSION) else notices()
        }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings)
            // A newer KueHealth: under the title, as KueSounds shows it.
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            // The newer kinds of reading: asked for once, the first time Readings is opened, then only from its line.
            LaunchedEffect(tab, Health.notAllowed > 0) {
                if (tab == "readings" && Health.state == "ok" && Health.notAllowed > 0 && Health.firstMore())
                    ask.launch(Health.wanted)
            }
            KueMotion.Side(tab, tabs) { shown ->
                // Readings can be typed in and the record is the person's own, so both work without Health Connect.
                if (shown == "record") RecordTab.Show(onGo)
                else if (shown == "readings") ReadingsTab.Show({ ask.launch(Health.wanted) }, onGo)
                else
                    when (Health.state) {
                        "missing",
                        "update" ->
                            Middle(
                                HealthIcons.HEART,
                                if (Health.state == "missing") "Health Connect isn't on this phone"
                                else "Health Connect needs updating",
                                "KueHealth reads your steps, sleep and heart rate through it.",
                                if (Health.state == "missing") "Get Health Connect" else "Update Health Connect",
                            ) {
                                Health.getIt(context)
                            }
                        "ask" ->
                            Middle(
                                HealthIcons.HEART,
                                "Let KueHealth read your health",
                                "Steps, sleep, heart rate and more, from your watch's app through Android's Health Connect.",
                                "Allow",
                            ) {
                                ask.launch(Health.wanted)
                            }
                        "ok" -> Body(Health.reading, look, onDay, onGo) { askPhone.launch(PhoneSteps.PERMISSION) }
                        else -> {}
                    }
            }
        }
    }

    @Composable
    private fun Middle(icon: String, title: String, line: String, action: String, onClick: () -> Unit) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KueSettings.Icon(icon, 72.dp, K.KueBlue, 1.6f)
            Spacer(Modifier.height(16.dp))
            Words(title, 20, bold = true, centre = true)
            Spacer(Modifier.height(8.dp))
            Words(line, 15, K.Soft, centre = true)
            Spacer(Modifier.height(20.dp))
            Button(action, main = true, onClick = onClick)
        }
    }

    @Composable
    private fun Body(
        r: Reading?,
        look: KueSettings.Look,
        onDay: (LocalDate, Part) -> Unit,
        onGo: (Screen) -> Unit,
        onCount: () -> Unit,
    ) {
        val context = LocalContext.current
        val zone = ZoneId.systemDefault()
        if (r == null) {
            Working("Reading Health Connect")
            return
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // The watch has gone quiet: said once, at the top, with the way to wake it.
            r.watch
                ?.takeIf { Duration.between(it.second, r.at).toHours() >= 12 }
                ?.let { (pkg, at) ->
                    val name = Health.appName(context, pkg)
                    Column(Modifier.arriving(0).padding(top = 12.dp)) {
                        val own = pkg == context.packageName
                        Words(
                            "Nothing from " +
                                (if (own) "your watch" else name) +
                                " since " +
                                Sums.since(at, r.at, zone),
                            13,
                            K.Soft,
                        )
                        Button(
                            if (own) "Read my watch" else "Open $name to catch up",
                            main = true,
                            icon = HealthIcons.WATCH,
                        ) {
                            if (own) onGo(Screen.Watch) else Health.openWatchApp(context, pkg)
                        }
                    }
                }

            // Medicines today, and anything in the next week.
            val now = LocalDateTime.now()
            val soon = Records.coming(Mine.kept.appointments, now).filter { it.at < now.plusDays(7).toString() }
            val doses = Records.doses(Mine.kept.medicines, Mine.kept.taken, now.toLocalDate())
            if (soon.isNotEmpty() || doses.isNotEmpty())
                Column(Modifier.arriving(0)) {
                    Label(HealthIcons.CAL, "Coming up", look, first = true)
                    for (a in soon) Fields.OpenRow(
                        HealthIcons.CAL,
                        a.what,
                        Records.whenIs(a.at, now.toLocalDate()) + if (a.place.isEmpty()) "" else " · " + a.place,
                    ) {
                        onGo(Screen.Visit(a.id))
                    }
                    Doses(now.toLocalDate())
                }

            // Today's steps.
            val today = r.days.last()
            Column(Modifier.arriving(0).clickable(onClickLabel = "Today in full") { onDay(today.date, Part.STEPS) }) {
                Label(HealthIcons.STEPS, "Today", look, first = soon.isEmpty() && doses.isEmpty())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Words(Sums.count(Motion.counted(today.steps)), 32, bold = true)
                        Words("steps of " + Sums.count(Health.stepGoal), 15, K.Soft)
                        Words(
                            (if (today.metres > 0) Sums.distance(today.metres) + " · " else "") +
                                if (today.steps >= Health.stepGoal) "goal reached"
                                else Sums.count(Health.stepGoal - today.steps) + " to go",
                            13,
                            if (today.steps >= Health.stepGoal) K.Accent else K.Soft,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Figures.Ring(
                        today.steps.toFloat() / Health.stepGoal,
                        if (today.steps >= Health.stepGoal) K.Accent else K.KueBlue,
                        HealthIcons.STEPS,
                    )
                }
                // How today is going beside the days before, once there is enough to say.
                val usual = Sums.usualBy(r.days.dropLast(1), r.at.atZone(zone).toLocalTime())
                if (usual != null && maxOf(usual, today.steps) >= 500)
                    Sums.against(today.steps, usual)?.let {
                        Words("$it usual by this time", 13, K.Soft, modifier = Modifier.padding(top = 2.dp))
                    }
                // What each counted, and what only the phone caught.
                if (today.parts.size > 1)
                    Words(
                        today.parts.entries
                            .sortedBy { it.key == Consensus.PHONE }
                            .joinToString(" · ") { Health.appName(context, it.key) + " " + Sums.count(it.value) },
                        13,
                        K.Soft,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                if (today.parts.keys == setOf(Consensus.PHONE))
                    Words("All counted by this phone", 13, K.KueBlue, modifier = Modifier.padding(top = 2.dp))
                if (today.phoneAdded >= 100)
                    Words(
                        "This phone added " + Sums.count(today.phoneAdded) + " your watch missed",
                        13,
                        K.KueBlue,
                        modifier = Modifier.padding(top = 2.dp),
                    )
            }
            if (Health.phone == "ask")
                Button("Count steps on this phone too", main = true, icon = HealthIcons.STEPS, onClick = onCount)

            // Last night.
            val night = r.nights.firstOrNull { it.date == LocalDate.now(zone) }
            Column(
                Modifier.arriving(1).fillMaxWidth().clickable(onClickLabel = "Last night in full") {
                    onDay(today.date, Part.SLEEP)
                }
            ) {
                Label(HealthIcons.MOON, "Last night", look)
                if (night == null) Words("No sleep recorded for last night.", 15, K.Soft)
                else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words(Sums.hours(Motion.counted(night.asleep)), 32, bold = true)
                            Words(Sums.time(night.start, zone) + " to " + Sums.time(night.end, zone), 13, K.Soft)
                        }
                        Figures.Moon(night.asleep.toFloat() / Health.sleepGoal)
                    }
                    if (night.deep + night.light + night.rem > 0) {
                        Spacer(Modifier.height(8.dp))
                        StageBar(night)
                        Spacer(Modifier.height(6.dp))
                        // Two to a line, so the words never break on a phone.
                        Row(Modifier.fillMaxWidth()) {
                            Box(Modifier.weight(1f)) { Key(Shades.Deep, "Deep " + Sums.hours(night.deep)) }
                            Box(Modifier.weight(1f)) { Key(Shades.Light, "Light " + Sums.hours(night.light)) }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            Box(Modifier.weight(1f)) { Key(Shades.Rem, "REM " + Sums.hours(night.rem)) }
                            Box(Modifier.weight(1f)) {
                                if (night.awake > 0) Key(Shades.Awake, "Awake " + Sums.hours(night.awake))
                            }
                        }
                    }
                }
            }

            // Heart rate.
            Column(
                Modifier.arriving(2).fillMaxWidth().clickable(onClickLabel = "Heart rate in full") {
                    onDay(today.date, Part.HEART)
                }
            ) {
                Label(HealthIcons.HEART, "Heart rate", look)
                val h = r.heart
                if (h.latest == null && h.average == null) Words("No heart rate recorded today.", 15, K.Soft)
                else {
                    h.latest?.let { (bpm, at) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Words(Motion.counted(bpm).toString(), 32, bold = true)
                                Words("beats a minute at " + Sums.time(at, zone), 15, K.Soft)
                            }
                            Figures.Heart(bpm.toInt())
                        }
                    }
                    if (h.low != null && h.high != null)
                        Figures.Range(
                            h.low,
                            h.high,
                            h.latest?.takeIf { it.second.atZone(zone).toLocalDate() == today.date }?.first,
                        )
                    if (h.low != null && h.high != null)
                        Words(
                            "Today " + h.low + " to " + h.high + (h.average?.let { " · average $it" } ?: ""),
                            13,
                            K.Soft,
                        )
                    h.resting?.let { Words("Resting $it", 13, K.Soft) }
                }
            }

            // The week: tap a day to open it in full.
            Column(Modifier.arriving(3)) {
                Label(HealthIcons.CHART, "This week", look)
                Words("Tap a day to see it in full", 13, K.KueBlue, modifier = Modifier.padding(bottom = 6.dp))
                // Today isn't over, so it is left out of the average.
                Words(
                    "Steps" +
                        (Sums.averageSteps(r.days.dropLast(1))?.let { " · " + Sums.count(it) + " a day on average" }
                            ?: ""),
                    13,
                    K.Soft,
                )
                Charts.Columns(
                    r.days.map {
                        Column1(
                            it.steps.toFloat(),
                            if (it.steps >= Health.stepGoal) K.Accent else K.KueBlue,
                            Sums.dayName(it.date),
                            Sums.dayName(it.date) + ", " + Sums.count(it.steps) + " steps",
                            it === today,
                        )
                    },
                    Health.stepGoal.toFloat(),
                    110.dp,
                    null,
                ) {
                    onDay(r.days[it].date, Part.STEPS)
                }
                Spacer(Modifier.height(16.dp))
                val nights = r.days.map { d -> r.nights.firstOrNull { it.date == d.date } }
                val slept = nights.filterNotNull().filter { it.asleep > 0 }
                Words(
                    "Sleep" +
                        (Sums.averageSleep(slept)?.let {
                            " · " +
                                Sums.hours(it) +
                                if (slept.size == 7) " a night on average"
                                else if (slept.size == 1) " on the one night recorded"
                                else " a night over " + slept.size + " nights"
                        } ?: ""),
                    13,
                    K.Soft,
                )
                Charts.Columns(
                    r.days.mapIndexed { i, d ->
                        (nights[i]?.asleep ?: 0L).let {
                            Column1(
                                it.toFloat(),
                                if (it >= Health.sleepGoal) K.Accent else Shades.Rem,
                                Sums.dayName(d.date),
                                Sums.dayName(d.date) +
                                    ", " +
                                    if (it > 0) Sums.hours(it) + " asleep" else "no sleep recorded",
                                d === today,
                            )
                        }
                    },
                    Health.sleepGoal.toFloat(),
                    110.dp,
                    null,
                ) {
                    onDay(r.days[it].date, Part.SLEEP)
                }
            }

            // Where it comes from: which apps share with Health Connect.
            Label(HealthIcons.WATCH, "Where it comes from", look)
            Source("Steps", r.stepsFrom)
            Source("Sleep", r.sleepFrom)
            Source("Heart rate", r.heartFrom)
            Button("Open Health Connect", icon = KueSettings.Icons.OPEN, modifier = Modifier.padding(top = 6.dp)) {
                Health.openSettings(context)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    @Composable
    private fun Source(what: String, from: Set<String>) {
        val context = LocalContext.current
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Words(what, 15, modifier = Modifier.width(100.dp))
            if (from.isEmpty()) Words("No app is sharing this yet", 15, K.Accent)
            else Words(from.joinToString(", ") { Health.appName(context, it) }, 13, K.Soft)
        }
    }

    @Composable
    private fun Label(icon: String, text: String, look: KueSettings.Look, first: Boolean = false) {
        Row(
            Modifier.padding(top = if (first) 4.dp else 20.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 18.dp, K.KueBlue)
            Spacer(Modifier.width(8.dp))
            KueSettings.GroupLabel(text, look)
        }
    }

    @Composable
    private fun Key(colour: Color, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colour))
            Spacer(Modifier.width(4.dp))
            Words(text, 12, K.Soft)
        }
    }

    /** The night drawn as one bar, its stages in order. */
    @Composable
    private fun StageBar(n: Night) {
        val total = (n.deep + n.light + n.rem + n.awake).coerceAtLeast(1)
        val at = Motion.grown(Unit, 1000, 300, Motion.draw)
        // Uncovered from left to right, as the night went.
        Row(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).drawWithContent {
                clipRect(right = size.width * at()) { this@drawWithContent.drawContent() }
            }
        ) {
            for ((m, c) in
                listOf(n.deep to Shades.Deep, n.light to Shades.Light, n.rem to Shades.Rem, n.awake to Shades.Awake)) {
                if (m > 0) Box(Modifier.weight(m.toFloat() / total).fillMaxHeight().background(c))
            }
        }
    }
}
