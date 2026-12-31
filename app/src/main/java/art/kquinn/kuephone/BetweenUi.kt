// v2026.12.31
package art.kquinn.kuephone

import android.app.KeyguardManager
import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueSettings.field
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How [Between] is seen: on the call, in the recent calls, in a text, and before an app. */
object BetweenUi {
    const val CLOCK = "M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17zM12 7.5V12l3 2"
    const val PIN = "M8 3.5h8l-1 6 3 3.5H6L9 9.5zM12 13v7.5"

    /** Under someone's name as they ring or are rung: when they last spoke, the time where they are, what to remember. */
    @Composable
    fun OnCall(number: String?, writes: Boolean) {
        val c = LocalContext.current
        if (number.isNullOrBlank()) return
        val last by produceState("", number) { value = withContext(Dispatchers.IO) { Between.lastSpoke(Dialler.recents(c), number, System.currentTimeMillis()) } }
        val there = remember(number) { Between.timeThere(number) }
        val notes = Between.changes.let { Between.next(c, number) }
        var writing by remember(number) { mutableStateOf(false) }
        var words by remember(number) { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (last.isNotEmpty()) Words(last, 13, K.Soft, centre = true)
            if (there.isNotEmpty()) Words(there, 13, K.Soft, centre = true)
            // On a locked phone lying on a table, only that there is something.
            val shut = !writes && remember(number) { c.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true }
            if (shut && notes.isNotEmpty()) Words(if (notes.size == 1) "1 thing to remember" else notes.size.toString() + " things to remember", 13, K.Accent, centre = true)
            else for (n in notes)
                Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(K.Accent.copy(alpha = 0.16f)).clickable(role = Role.Button, onClickLabel = "Done with it") { Between.done(c, number, n) }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words(n, 15, K.Ink, bold = true, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(10.dp))
                    KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, K.Accent)
                }
            if (writes)
                if (!writing) Button("Remember for next time", icon = PIN) { writing = true }
                else
                    Written(words, "For next time you speak", { words = it }) {
                        if (words.isNotBlank()) Between.remember(c, number, words)
                        words = ""
                        writing = false
                    }
        }
    }

    @Composable
    private fun Written(value: String, hint: String, onType: (String) -> Unit, onKeep: () -> Unit) =
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) { Typed(value, hint, onDone = onKeep, onType = onType) }
            Spacer(Modifier.width(10.dp))
            Button("Keep", main = true, onClick = onKeep)
        }

    /** A time to choose, or type. */
    @Composable
    fun When(onPick: (Long) -> Unit) {
        val now = remember { LocalDateTime.now() }
        var typed by remember { mutableStateOf("") }
        val at = Between.read(typed, now)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for ((n, t) in Between.times(now)) KueSettings.MainChip(n, false, K.look) { onPick(Between.ms(t)) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) { Typed(typed, "Or: 8 pm, tomorrow 7:30, 3 Jan 9:00") { typed = it } }
                if (at != null) {
                    Spacer(Modifier.width(10.dp))
                    Button("Set", main = true) { onPick(Between.ms(at)) }
                }
            }
            if (at != null) Words(Between.whenIs(Between.ms(at), now).replaceFirstChar { it.uppercase() }, 13, K.Soft)
        }
    }

    /** At the top of the recent calls: who to ring back and when, and who it has been a while since. */
    @Composable
    fun Top(calls: List<Dialler.Recent>) {
        val c = LocalContext.current
        val later = Between.changes.let { Between.all(c) }.sortedBy { it.at }
        val away = remember(calls, Between.changes) { Between.away(calls, System.currentTimeMillis(), Between.quiet(c)) }
        if (later.isEmpty() && away.isEmpty()) return
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            for (l in later) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(if (l.words.isEmpty()) CLOCK else PhoneIcons.MESSAGE, 22.dp, K.KueBlue)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Words(if (l.words.isEmpty()) "Ring " + l.name else "Text to " + l.name, 15, bold = true)
                    Words(Between.whenIs(l.at).replaceFirstChar { it.uppercase() } + (if (l.words.isEmpty()) "" else ": " + l.words), 13, K.Soft)
                }
                IconButton(KueSettings.Icons.CROSS, "Don't") { Between.drop(c, l) }
            }
            for (a in away) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val who by produceState<Pair<Long, String>?>(null, a.number) { value = withContext(Dispatchers.IO) { Spam.look(c, a.number) } }
                Dialler.Face(who?.first, a.name, 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Words("It's been a while, " + a.name.substringBefore(' '), 15, bold = true)
                    Words(Between.awayWords(a), 13, K.Soft)
                }
                IconButton(KueSettings.Icons.CROSS, "Not for a fortnight") { Between.hush(c, a.number, 14) }
                IconButton(PhoneIcons.CALL, "Call " + a.name) { Dialler.ring(c, a.number) }
            }
        }
    }

    /** In a call's details: what is to be remembered, and when to ring them back. */
    @Composable
    fun InDetails(number: String, name: String) {
        val c = LocalContext.current
        var open by remember(number) { mutableIntStateOf(0) }
        var words by remember(number) { mutableStateOf("") }
        val notes = Between.changes.let { Between.next(c, number) }
        val there = remember(number) { Between.timeThere(number) }
        Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 12.dp)) {
            if (there.isNotEmpty()) Words(there + (if (Between.asleep(there)) ", so they may be asleep" else ""), 13, if (Between.asleep(there)) K.Accent else K.Soft)
            for (n in notes) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(PIN, 16.dp, K.Accent)
                Spacer(Modifier.width(8.dp))
                Words(n, 15, modifier = Modifier.weight(1f))
                IconButton(KueSettings.Icons.TICK, "Done with it") { Between.done(c, number, n) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Remind me", main = open == 1, icon = CLOCK) { open = if (open == 1) 0 else 1 }
                Button("Next time", main = open == 2, icon = PIN) { open = if (open == 2) 0 else 2 }
            }
            KueMotion.Fold(open == 1) {
                When {
                    Between.put(c, number, name, it)
                    open = 0
                    Boot.say("You'll be told to ring " + name + " " + Between.whenIs(it))
                }
            }
            KueMotion.Fold(open == 2) {
                Written(words, "Shown when you next speak", { words = it }) {
                    if (words.isNotBlank()) Between.remember(c, number, words)
                    words = ""
                    open = 0
                }
            }
        }
    }

    /** Under a text being written: to send it later, and those waiting to go. */
    @Composable
    fun UnderText(number: String, name: String, words: String, onKept: () -> Unit) {
        val c = LocalContext.current
        var open by remember(number) { mutableStateOf(false) }
        for (l in Between.changes.let { Between.all(c) }.filter { it.words.isNotEmpty() && Between.tail(it.number) == Between.tail(number) }) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KueSettings.Icon(CLOCK, 16.dp, K.KueBlue)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Words(l.words, 15)
                Words("Goes " + Between.whenIs(l.at), 12, K.Soft)
            }
            IconButton(KueSettings.Icons.CROSS, "Don't send it") { Between.drop(c, l) }
        }
        if (words.isBlank()) return
        Button("Send it later", main = open, icon = CLOCK) { open = !open }
        KueMotion.Fold(open) {
            When {
                if (c.checkSelfPermission(android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) Boot.say("Send one text from here first, so Android lets KuePhone send them")
                else {
                    Between.put(c, number, name, it, words.trim())
                    onKept()
                    Boot.say("Goes " + Between.whenIs(it))
                }
                open = false
            }
        }
    }

    /** The time where a number being dialled is. */
    @Composable
    fun Dialling(number: String) {
        val there = remember(number) { Between.timeThere(number) }
        if (there.isNotEmpty()) Words(there, 13, if (Between.asleep(there)) K.Accent else K.Soft, centre = true)
    }

    // A breath first

    private fun usedToday(c: Context, pkg: String): Long =
        runCatching {
                val from = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                c.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(from, System.currentTimeMillis())[pkg]?.totalTimeInForeground ?: 0L
            }
            .getOrDefault(0L)

    /** Five seconds, how often it has been today, and then the choice. */
    @Composable
    fun Breath(key: String, go: () -> Unit) {
        val c = LocalContext.current
        val name = Apps.labelOf(key)
        val today = LocalDate.now().toEpochDay()
        var left by remember { mutableIntStateOf(5) }
        var big by remember { mutableStateOf(false) }
        val size by Motion.breath(big)
        val counts = remember { Between.counted(c, key, left = false, today) }
        val used by produceState(0L) { value = withContext(Dispatchers.IO) { Apps.byKey[key]?.pkg?.let { usedToday(c, it) } ?: 0L } }
        LaunchedEffect(Unit) {
            big = true
            while (left > 0) {
                delay(1_000)
                left--
            }
        }
        Sheets.Frame(name, { AppIcon(key, 40.dp) }) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(150.dp).padding(8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(134.dp).scale(size).clip(CircleShape).background(K.KueBlue.copy(alpha = 0.3f)))
                    if (left > 0) Words("Breathe in", 15, K.Ink, bold = true, centre = true)
                }
                Words(
                    "The " + Between.ordinal(counts.first) + " time today" + (if (used >= 60_000) ", " + (used / 60_000).let { if (it >= 60) "${it / 60} h ${it % 60} min" else "$it min" } + " so far" else "") + (if (counts.second > 0) ". Left alone " + (if (counts.second == 1) "once" else counts.second.toString() + " times") else "") + ".",
                    15,
                    K.Soft,
                    centre = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Button("Leave it", main = true) {
                        Between.counted(c, key, left = true, today)
                        Nav.sheet = null
                    }
                    if (left > 0) Words(left.toString(), 15, K.Soft, modifier = Modifier.padding(vertical = 12.dp))
                    else
                        Button("Open it") {
                            Nav.sheet = null
                            go()
                        }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
