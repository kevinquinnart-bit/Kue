package art.kquinn.kuehealth

// v0.2 (18 December 2026): what the watch and the phone each counted, under today's steps.
// v0.1 (13 December 2026): the first KueHealth. No box buttons, no boxes round rows (Kevin, 12 December 2026).

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Colours for sleep stages, the same everywhere they are shown. */
object Shades {
    val Deep = Color(0xFF3F51B5)
    val Light = Color(0xFF5CCEFF)
    val Rem = Color(0xFFB388FF)
    val Awake = Color(0xFFFFB74D)
    val Heart = Color(0xFFE5534B)
}

/** The front page: today, last night, heart rate, the week, and where it all comes from. */
object TodayPage {
    @Composable
    fun Show(onSettings: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { got ->
            Report.note("allowed: " + got.size + " of " + Health.wanted.size)
            scope.launch { Health.refresh(context) }
        }
        // The phone's own steps: asked once by itself, then only from the line under today's steps.
        val askPhone = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
            Report.note("phone steps allowed: $ok")
            if (ok) scope.launch { Health.refresh(context) } else Health.told = "Not allowed. It's under Settings, Privacy and storage, Device permissions."
        }
        LaunchedEffect(Health.phone) { if (Health.phone == "ask" && Health.firstAsk()) askPhone.launch(PhoneSteps.PERMISSION) }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueHealth: under the title, as KueSounds shows it (Kevin, 13 December 2026).
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            when (Health.state) {
                "missing", "update" -> Middle(
                    HealthIcons.HEART,
                    if (Health.state == "missing") "Health Connect isn't on this phone" else "Health Connect needs updating",
                    "KueHealth reads your steps, sleep and heart rate through it.",
                    if (Health.state == "missing") "Get Health Connect" else "Update Health Connect",
                ) { Health.getIt(context) }
                "ask" -> Middle(
                    HealthIcons.HEART,
                    "Let KueHealth read your health",
                    "Steps, sleep and heart rate, from your watch's app through Android's Health Connect. Read only: nothing is changed.",
                    "Allow",
                ) { ask.launch(Health.wanted) }
                "ok" -> Body(Health.reading, look) { askPhone.launch(PhoneSteps.PERMISSION) }
                else -> {}
            }
        }
    }

    @Composable
    private fun Middle(icon: String, title: String, line: String, action: String, onClick: () -> Unit) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            KueSettings.Icon(icon, 72.dp, K.KueBlue, 1.6f)
            Spacer(Modifier.height(18.dp))
            Words(title, 22, bold = true)
            Spacer(Modifier.height(8.dp))
            Words(line, 15, K.Soft)
            Spacer(Modifier.height(20.dp))
            Button(action, main = true, onClick = onClick)
        }
    }

    @Composable
    private fun Body(r: Reading?, look: KueSettings.Look, onCount: () -> Unit) {
        val context = LocalContext.current
        val zone = ZoneId.systemDefault()
        if (r == null) { Working("Reading Health Connect"); return }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // Today's steps.
            val today = r.days.last()
            Label(HealthIcons.STEPS, "Today", look)
            Row(verticalAlignment = Alignment.Bottom) {
                Words(Sums.count(today.steps), 34, bold = true)
                Spacer(Modifier.width(8.dp))
                Words("steps of " + Sums.count(Health.stepGoal), 15, K.Soft, modifier = Modifier.padding(bottom = 6.dp))
            }
            Line(today.steps.toFloat() / Health.stepGoal, if (today.steps >= Health.stepGoal) K.Accent else K.KueBlue)
            Words(
                (if (today.metres > 0) Sums.distance(today.metres) + " · " else "") +
                    if (today.steps >= Health.stepGoal) "goal reached" else Sums.count(Health.stepGoal - today.steps) + " to go",
                13, if (today.steps >= Health.stepGoal) K.Accent else K.Soft, modifier = Modifier.padding(top = 4.dp),
            )
            // What each counted, and what only the phone caught.
            if (today.parts.size > 1) Words(today.parts.entries.sortedBy { it.key == Consensus.PHONE }.joinToString(" · ") { Health.appName(context, it.key) + " " + Sums.count(it.value) }, 13, K.Soft, modifier = Modifier.padding(top = 2.dp))
            if (today.parts.keys == setOf(Consensus.PHONE)) Words("All counted by this phone", 13, K.KueBlue, modifier = Modifier.padding(top = 2.dp))
            if (today.phoneAdded >= 100) Words("This phone added " + Sums.count(today.phoneAdded) + " your watch missed", 13, K.KueBlue, modifier = Modifier.padding(top = 2.dp))
            if (Health.phone == "ask") Button("Count steps on this phone too", main = true, icon = HealthIcons.STEPS, onClick = onCount)

            // Last night.
            val night = r.nights.firstOrNull { it.date == LocalDate.now(zone) }
            Label(HealthIcons.MOON, "Last night", look)
            if (night == null) Words("No sleep recorded for last night.", 15, K.Soft)
            else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Words(Sums.hours(night.asleep), 34, bold = true)
                    Spacer(Modifier.width(8.dp))
                    Words("asleep", 15, K.Soft, modifier = Modifier.padding(bottom = 6.dp))
                }
                Words(Sums.time(night.start, zone) + " to " + Sums.time(night.end, zone), 14, K.Soft)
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
                        Box(Modifier.weight(1f)) { if (night.awake > 0) Key(Shades.Awake, "Awake " + Sums.hours(night.awake)) }
                    }
                }
            }

            // Heart rate.
            Label(HealthIcons.HEART, "Heart rate", look)
            val h = r.heart
            if (h.latest == null && h.average == null) Words("No heart rate recorded today.", 15, K.Soft)
            else {
                h.latest?.let { (bpm, at) ->
                    Row(verticalAlignment = Alignment.Bottom) {
                        Words(bpm.toString(), 34, bold = true)
                        Spacer(Modifier.width(8.dp))
                        Words("beats a minute at " + Sums.time(at, zone), 15, K.Soft, modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
                if (h.low != null && h.high != null) Words("Today " + h.low + " to " + h.high + (h.average?.let { " · average $it" } ?: ""), 14, K.Soft)
                h.resting?.let { Words("Resting $it", 14, K.Soft) }
            }

            // The week.
            Label(HealthIcons.CHART, "This week", look)
            Words("Steps" + (Sums.averageSteps(r.days)?.let { " · " + Sums.count(it) + " a day on average" } ?: ""), 14, K.Soft)
            Bars(r.days.map { it.date to it.steps.toFloat() }, Health.stepGoal.toFloat(), K.KueBlue)
            Spacer(Modifier.height(12.dp))
            val week = r.days.map { d -> d.date to (r.nights.firstOrNull { it.date == d.date }?.asleep ?: 0L).toFloat() }
            Words("Sleep" + (Sums.averageSleep(r.nights.filter { n -> r.days.any { it.date == n.date } })?.let { " · " + Sums.hours(it) + " a night on average" } ?: ""), 14, K.Soft)
            Bars(week, Health.sleepGoal.toFloat(), Shades.Rem)

            // Where it comes from: which apps share with Health Connect.
            Label(HealthIcons.WATCH, "Where it comes from", look)
            Source("Steps", r.stepsFrom)
            Source("Sleep", r.sleepFrom)
            Source("Heart rate", r.heartFrom)
            Button("Open Health Connect", icon = KueSettings.Icons.OPEN, modifier = Modifier.padding(top = 6.dp)) { Health.openSettings(context) }
            Spacer(Modifier.height(28.dp))
        }
    }

    @Composable
    private fun Source(what: String, from: Set<String>) {
        val context = LocalContext.current
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Words(what, 14, modifier = Modifier.width(100.dp))
            if (from.isEmpty()) Words("No app is sharing this yet", 14, K.Accent)
            else Words(from.joinToString(", ") { Health.appName(context, it) }, 14, K.Soft)
        }
    }

    @Composable
    private fun Label(icon: String, text: String, look: KueSettings.Look) {
        Row(Modifier.padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            KueSettings.Icon(icon, 18.dp, K.KueBlue)
            Spacer(Modifier.width(8.dp))
            KueSettings.GroupLabel(text, look)
        }
    }

    @Composable
    private fun Line(frac: Float, colour: Color) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(K.Raised)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).clip(RoundedCornerShape(3.dp)).background(colour))
        }
    }

    @Composable
    private fun Key(colour: Color, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(colour))
            Spacer(Modifier.width(5.dp))
            Words(text, 12, K.Soft)
        }
    }

    /** The night drawn as one bar, its stages in order. */
    @Composable
    private fun StageBar(n: Night) {
        val total = (n.deep + n.light + n.rem + n.awake).coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
            for ((m, c) in listOf(n.deep to Shades.Deep, n.light to Shades.Light, n.rem to Shades.Rem, n.awake to Shades.Awake)) {
                if (m > 0) Box(Modifier.weight(m.toFloat() / total).fillMaxHeight().background(c))
            }
        }
    }

    /** Seven bars, a dashed line at the goal, the day names under them. */
    @Composable
    private fun Bars(values: List<Pair<LocalDate, Float>>, goal: Float, colour: Color) {
        val top = maxOf(goal * 1.15f, values.maxOfOrNull { it.second } ?: 0f, 1f)
        val soft = K.Soft
        val raised = K.Raised
        Canvas(Modifier.fillMaxWidth().height(110.dp).padding(top = 8.dp)) {
            val gap = size.width / values.size
            val w = gap * 0.55f
            for ((i, v) in values.withIndex()) {
                val x = gap * i + (gap - w) / 2
                drawRoundRect(raised, Offset(x, 0f), Size(w, size.height), CornerRadius(6f, 6f))
                val h = size.height * (v.second / top)
                if (h > 0) drawRoundRect(colour, Offset(x, size.height - h), Size(w, h), CornerRadius(6f, 6f))
            }
            val y = size.height * (1 - goal / top)
            drawLine(soft, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            for ((d, _) in values) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Words(Sums.dayName(d), 11, if (d == values.last().first) K.KueBlue else K.Soft) }
        }
    }
}
