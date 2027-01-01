// v2027.1.1.1
package art.kquinn.kuephone

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.withContext

/**
 * What is behind the count on a button, seen without opening the app: who rang or wrote and when, to ring back, answer,
 * open or clear. Opened by a tap on the button while it has a count. Voice's button still listens when it is tapped:
 * there it is the count alone that opens this.
 */
object Waiting {
    /** Somebody who rang and wasn't answered: [times] in all, the last of them [at] (0: not known). */
    data class Rang(val id: Long?, val name: String, val number: String?, val at: Long, val times: Int = 1)

    /**
     * The conversations button [key]'s count tells of, the newest first; none while notices keep their words hidden.
     */
    @Composable
    private fun talks(key: String): List<Messages.Waiting> {
        val apps = Functions.tells(key)
        return when {
            !Phone.dots || Phone.hideWords -> emptyList()
            key == Voice.KEY -> Messages.unheard()
            key == Voice.READ -> Messages.waiting
            else -> Messages.waiting.filter { it.pkg in apps && it.pkg !in Phone.noDots }
        }.reversed()
    }

    /** The other notices it is made of, the newest first. */
    @Composable
    private fun notes(key: String, talks: List<Messages.Waiting>): List<Dots.Note> {
        if (!Phone.dots) return emptyList()
        val told = talks.map { Messages.notice(it) }
        val all =
            if (key == Voice.KEY || key == Voice.READ) {
                // Its messages are all in the conversations, unless their words are hidden.
                val some = if (Phone.hideWords) Messages.waiting.map { Messages.notice(it) } else emptyList()
                Dots.notes.values.flatten().filter { it.key in some }
            } else Functions.tells(key).flatMap { Dots.of(it) }
        return all.filter { it.key !in told }.sortedByDescending { it.time }
    }

    /**
     * The place to tap on a button whose own tap does something else: the top corner its count is in, as much of it as
     * a finger needs, and never more than half of a small button, so the button itself can still be pressed.
     */
    @Composable
    fun BoxScope.Corner(key: String, count: Int) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            val wide = minOf(FINGER, maxWidth / 2)
            val tall = minOf(FINGER, maxHeight / 2)
            Spacer(
                with(KueCard) {
                    Modifier.size(wide, tall).cardTap("See what the $count on " + Panels.name(key) + " is") {
                        Nav.sheet = Sheet.Waiting(key)
                    }
                }
            )
        }
    }

    private val FINGER = 48.dp

    /**
     * The newest [count] missed calls of [calls] (the newest first, those from one number in a row as one), as who
     * rang: each person once, with how many times.
     */
    internal fun newest(calls: List<Dialler.Recent>, count: Int): List<Dialler.Recent> {
        var left = count
        val out = LinkedHashMap<String, Dialler.Recent>()
        for (c in calls) {
            if (left <= 0) break
            if (!c.missed) continue
            val n = minOf(left, c.ids.size)
            left -= n
            val who = if (c.hidden) "" else c.number
            val was = out[who]
            out[who] =
                if (was == null) c.copy(ids = c.ids.take(n), dates = c.dates.take(n))
                else was.copy(ids = was.ids + c.ids.take(n), dates = was.dates + c.dates.take(n))
        }
        return out.values.toList()
    }

    /** A notice of a missed call says who in its title or its words: the part that isn't only "Missed call". */
    internal fun nameIn(title: String, text: String): String =
        listOf(text, title)
            .map { it.lineSequence().first().trim() }
            .firstOrNull { it.isNotEmpty() && !it.contains("missed", ignoreCase = true) } ?: title.ifEmpty { text }

    /** Who the missed calls in [notes] were from: out of the phone's list of calls, else as the notices say it. */
    private fun rang(context: Context, notes: List<Dots.Note>): List<Rang> {
        val listed =
            if (!Dialler.mayRead(context)) emptyList()
            else newest(Dialler.recents(context, 200), notes.sumOf { it.count })
        if (listed.isNotEmpty())
            return listed.map { c ->
                val who = if (c.hidden) null else Spam.look(context, c.number)
                Rang(
                    who?.first,
                    if (c.hidden) "Number hidden" else who?.second ?: c.name ?: c.number,
                    c.number.takeIf { !c.hidden },
                    c.date,
                    c.ids.size,
                )
            }
        return notes.map { n ->
            val name = nameIn(n.title, n.text)
            val who = Contacts.search(context, name, 5).firstOrNull { it.name.equals(name, ignoreCase = true) }
            Rang(who?.id, name, who?.number, n.time, n.count)
        }
    }

    /** All of [notes] cleared; the missed calls among them are marked as seen in the phone's list too. */
    fun clear(context: Context, notes: List<Dots.Note>) {
        notes.filter { it.clearable }.forEach { Dots.clear(it) }
        if (notes.any { it.missed }) Dialler.looked(context)
    }

    /** What the card is headed: "2 missed calls", "New message", or the button's own name. */
    internal fun title(key: String, notes: List<Dots.Note>, messages: Int = 0): String {
        val calls = notes.filter { it.missed }.sumOf { it.count }
        return when {
            notes.isEmpty() && messages > 0 -> if (messages == 1) "New message" else "$messages new messages"
            calls == 0 || calls < notes.sumOf { it.count } + messages -> Panels.name(key)
            calls == 1 -> "Missed call"
            else -> "$calls missed calls"
        }
    }

    @Composable
    fun Show(key: String) {
        val context = LocalContext.current
        val apps = Dots.behind(Functions.tells(key))
        val talks = talks(key)
        val notes = notes(key, talks)
        // The last of them cleared, here or anywhere else: nothing is left to show.
        if (notes.isEmpty() && talks.isEmpty()) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val missed = notes.filter { it.missed }
        val who by
            produceState<List<Rang>?>(null, missed) {
                value =
                    if (missed.isEmpty() || Phone.hideWords) emptyList()
                    else withContext(Dispatchers.IO) { rang(context, missed) }
            }
        Sheets.Frame(title(key, notes, talks.sumOf { it.lines.size }), { Sheets.Emblem(Functions.iconOf(key)) }) {
            val people = who ?: return@Frame
            for (r in people) key(r) {
                Caller(r) {
                    clear(context, missed)
                    Nav.sheet = null
                }
            }
            // With the words hidden (Privacy Centre), a missed call is a notice like any other.
            for (n in if (people.isEmpty()) notes else notes - missed.toSet()) key(n.key) { Sheets.Notice(n) }
            for (m in talks) key(m.key) { Texts.Fresh(m) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                // One message alone has its own just above.
                if (notes.any { it.clearable } || talks.size > 1)
                    Button(if (talks.isEmpty()) "Clear" else "Clear all", main = true, icon = PhoneIcons.CLEAR) {
                        for (m in talks) Messages.clear(context, m)
                        clear(context, notes)
                        Dots.clearAll(apps)
                    }
                val voice = key == Voice.KEY || key == Voice.READ
                Button(if (voice) "Read them out" else "Open " + Panels.name(key), icon = Functions.iconOf(key)) {
                    Nav.sheet = null
                    Functions.go(context, if (voice) Voice.READ else key)
                }
            }
        }
    }

    /**
     * One who rang: their face, when, and ways to text them or ring them back, by phone or as is set for them. [after]
     * runs once it is ringing.
     */
    @Composable
    private fun Caller(r: Rang, after: () -> Unit) {
        val context = LocalContext.current
        val back = {
            val number = r.number
            if (r.id != null) Calls.person(context, Contacts.Person(r.id, r.name, number), MainScope(), after)
            else if (number != null) {
                Contacts.callNow(context, number)
                after()
            }
        }
        val can = r.id != null || r.number != null
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (can) Modifier.clickable(role = Role.Button, onClickLabel = "Call " + r.name, onClick = back)
                    else Modifier
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dialler.Face(r.id, r.name, 52)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(r.name + if (r.times > 1) " (" + r.times + ")" else "", 17, bold = true)
                if (r.at > 0) Words(Dialler.whenWas(r.at), 13, K.Soft)
            }
            if (r.number != null)
                Dialler.Round(PhoneIcons.MESSAGE, "Text " + r.name, K.Accent) {
                    Nav.sheet = null
                    Texts.to(context, r.number)
                }
            if (can) Dialler.Round(PhoneIcons.CALL, "Call " + r.name, onTap = back)
        }
    }
}
