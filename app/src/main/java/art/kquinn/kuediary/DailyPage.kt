// v2026.12.27.2
package art.kquinn.kuediary

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object DailyPage {
    /** A printed page. */
    const val PRINTED = "M5 4h14v16H5zM8.5 8h7v3.5h-7zM8.5 14.5h7M8.5 17h4.5"
    private const val CROSS = "M12 3v18M7 8.5h10"
    private const val HANDS = "M12 20V9.5M12 9.5c0-2.4-.8-4.3-1.8-6L6 13.5V20h12v-6.5L13.8 3.5c-1 1.7-1.8 3.6-1.8 6z"
    private const val CLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3.5 2"
    private const val CAKE =
        "M4 20h16M5.5 20v-7h13v7M5.5 16.5c2 1.5 4.5 1.5 6.5 0 2 1.5 4.5 1.5 6.5 0M12 13V9M12 6.5v-1"

    @Composable
    fun Show(onHome: () -> Unit, onSettings: () -> Unit, onExtras: () -> Unit) {
        val context = LocalContext.current
        val day = Diary.picked
        val web = Daily.shows("history") || Daily.shows("born")
        LaunchedEffect(day, web) {
            if (web) {
                delay(250)
                History.load(context, day)
            }
        }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = onHome, onSettings = onSettings) {
                IconButton(KueSettings.Icons.PLUS, "Choose what's here", onClick = onExtras)
            }
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            key(day) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Parts.DayBar()
                    if (Daily.shows("thought"))
                        Daily.thought(day)?.let { t ->
                            Parts.Card {
                                Words(t.text, 20, bold = true, modifier = Modifier.padding(top = 8.dp))
                                Words(t.from, 13, K.Soft, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                            }
                        }
                    Group(listOf("fact", "history", "born")) { part ->
                        when (part) {
                            "fact" -> Piece(KueSettings.Icons.INFO, "Did you know") { Words(Daily.fact(day).orEmpty()) }
                            "history" -> Past(context, day)
                            else -> Born(context, day)
                        }
                    }
                    Group(listOf("saint", "prayer")) { part ->
                        if (part == "saint")
                            Piece(CROSS, Church.season(day)) {
                                val names = listOfNotNull(Church.moving(day)) + Daily.saints(day)
                                Words(names.firstOrNull().orEmpty(), bold = true)
                                if (names.size > 1) Words(names.drop(1).joinToString("\n"), 13, K.Soft)
                            }
                        else
                            Daily.prayer(day)?.let { p ->
                                Piece(HANDS, "Prayer") {
                                    Words(p.text)
                                    Words(p.from, 13, K.Soft)
                                }
                            }
                    }
                    Group(listOf("stars")) { Sky(day) }
                }
            }
        }
    }

    /** Choosing what is on the Daily page. */
    @Composable
    fun Extras(onDone: () -> Unit) {
        BackHandler(onBack = onDone)
        Column(Modifier.fillMaxSize()) {
            Title("Daily", onDone)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Words("Add what you'd like. It gets a page of its own.", 17, K.Soft)
                Switches()
            }
        }
    }

    /** What Daily can have, each on or off, here and in Settings. */
    @Composable
    fun Switches() {
        for ((part, name) in Daily.PARTS) KueSettings.Toggle(name, "", Daily.shows(part), K.look) {
            Daily.choose(part, it)
        }
        if (Daily.shows("stars"))
            KueSettings.Choices("Your star sign", listOf("Not picked") + Stars.SIGNS, Daily.sign + 1, K.look) {
                Daily.chooseSign(it - 1)
            }
    }

    /** One box with those of [parts] that are switched on, a thin line between them. */
    @Composable
    private fun Group(parts: List<String>, each: @Composable (String) -> Unit) {
        val on = parts.filter { Daily.shows(it) }
        if (on.isEmpty()) return
        Parts.Card {
            on.forEachIndexed { i, p ->
                if (i > 0) Parts.Rule()
                each(p)
            }
        }
    }

    /** One thing in a box: its icon, its name small, and its words. */
    @Composable
    private fun Piece(
        icon: String,
        name: String,
        onTap: (() -> Unit)? = null,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .then(if (onTap != null) Modifier.clickable(onClickLabel = name, onClick = onTap) else Modifier)
                .padding(vertical = 10.dp)
        ) {
            KueSettings.Icon(icon, 20.dp, K.Soft)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Words(name, 13, K.KueBlue, bold = true)
                content()
            }
        }
    }

    private fun year(y: Int): String = if (y <= 0) "" + -y + " BC" else y.toString()

    /** One thing that happened; a tap opens the rest, and a tap on one of them its page. */
    @Composable
    private fun Past(context: Context, day: LocalDate) {
        val got = History.days[Daily.key(day)]?.events
        var open by rememberSaveable { mutableStateOf(false) }
        Piece(CLOCK, "On this day", onTap = if (got != null) ({ open = !open }) else null) {
            if (got == null) Waiting(day)
            else if (got.isEmpty()) Words("Nothing found", 15, K.Soft)
            else if (open) All(context, got)
            else {
                val one = got[Math.floorMod(day.year, got.size)]
                Words(year(one.year) + ": " + one.text)
                if (got.size > 1) Words("" + (got.size - 1) + " more", 13, K.Accent, bold = true)
            }
        }
    }

    /** The three best-known people born on the day; a tap opens the rest. */
    @Composable
    private fun Born(context: Context, day: LocalDate) {
        val got = History.days[Daily.key(day)]?.born
        var open by rememberSaveable { mutableStateOf(false) }
        Piece(CAKE, "Born on this day", onTap = if (got != null) ({ open = !open }) else null) {
            if (got == null) Waiting(day)
            else if (got.isEmpty()) Words("Nobody found", 15, K.Soft)
            else if (open) All(context, got)
            else {
                Words(got.take(3).joinToString(", ") { it.text.substringBefore(',') + " (" + year(it.year) + ")" })
                if (got.size > 3) Words("" + (got.size - 3) + " more", 13, K.Accent, bold = true)
            }
        }
    }

    /** All of [list], oldest first, each opening its page on Wikipedia. */
    @Composable
    private fun All(context: Context, list: List<History.Item>) {
        for (i in list.sortedBy { it.year }) Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Read more") {
                    runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(History.page(i)))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                        .onFailure { Diary.told = "There's no browser to open that" }
                }
                .padding(vertical = 6.dp)
        ) {
            Words(year(i.year), 15, K.KueBlue, bold = true, modifier = Modifier.width(62.dp))
            Words(i.text, 15, modifier = Modifier.weight(1f))
        }
        Words("From Wikipedia, CC BY-SA. Tap one to read more.", 12, K.Soft)
    }

    /** While Wikipedia is asked, and when it can't be reached. */
    @Composable
    private fun Waiting(day: LocalDate) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        if (Daily.key(day) in History.failed)
            Row(
                Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { scope.launch { History.load(context, day) } }
                    .heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Words("Couldn't reach Wikipedia. Tap to try again.", 13, K.Soft)
            }
        else Words("Looking it up", 13, K.Soft)
    }

    /** The Sun's sign, the Moon, and a line for the person's own sign, which is picked here. */
    @Composable
    private fun Sky(day: LocalDate) {
        val sun = remember(day) { Stars.sunSign(day) }
        val moon = remember(day) { Stars.phase(day) + " in " + Stars.SIGNS[Stars.moonSign(day)] }
        Piece(KueSettings.Icons.SLEEP, "Stars") {
            Words("Sun in " + Stars.SIGNS[sun] + " · " + moon, 13, K.Soft)
            KueSettings.Drop(
                Stars.SIGNS,
                Daily.sign,
                K.look,
                "Your star sign",
                { Daily.chooseSign(it) },
                atStart = true,
            ) {
                Row(
                    Modifier.heightIn(min = 40.dp).padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Words(
                        if (Daily.sign < 0) "Pick your star sign" else Stars.SIGNS[Daily.sign],
                        15,
                        K.Accent,
                        bold = true,
                    )
                }
            }
            if (Daily.sign >= 0) Words(Stars.reading(Daily.sign, day))
            Spacer(Modifier.height(2.dp))
        }
    }
}
