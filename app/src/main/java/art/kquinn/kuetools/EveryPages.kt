// v2026.12.31
package art.kquinn.kuetools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.delay

/** Timers, as many as are wanted at once, each with a name. */
object TimerPage {
    private val READY = listOf(1, 3, 5, 10, 15, 20, 30, 45, 60)

    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var name by rememberSaveable { mutableStateOf("") }
        var h by rememberSaveable { mutableStateOf("") }
        var m by rememberSaveable { mutableStateOf("") }
        var s by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                // With KueTools open it rings to the second, whatever Android's alarm is allowed.
                if (Timers.all.any { it.going && it.ends <= now }) Timers.ring(now)
                delay(200)
            }
        }
        Page("Timers", onBack) {
            for (t in Timers.all.sortedBy { it.left(now) }) Card {
                val left = t.left(now)
                val up = t.going && left == 0L
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Words(t.name.ifEmpty { Clock.say(t.whole) }, 15, K.Soft)
                        Words(if (up) "Time's up" else Clock.show(left), 40, if (up) K.Accent else if (t.going) K.Ink else K.Soft, bold = true)
                    }
                    IconButton(KueSettings.Icons.CROSS, "Take it away") { Timers.remove(t.id) }
                }
                Gauge(left.toFloat() / t.whole.coerceAtLeast(1L), if (left < 30_000) K.Accent else K.KueBlue, 8)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (up) Button("Again", icon = ToolIcons.REFRESH) { Timers.again(t) }
                    else Button(if (t.going) "Hold" else "Carry on", main = true) { Timers.hold(t) }
                    Button("1 more minute", icon = KueSettings.Icons.PLUS) { Timers.add(t, 60_000L) }
                }
            }
            Ask("What it's for: eggs, washing, bath", name, words = true) { name = it.take(40) }
            Picks(READY.map { if (it == 60) "1 hour" else "$it min" }, -1) {
                Timers.start(name, READY[it] * 60_000L)
                name = ""
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ask("h", h, modifier = Modifier.weight(1f)) { h = it.take(2) }
                Ask("min", m, modifier = Modifier.weight(1f)) { m = it.take(3) }
                Ask("s", s, modifier = Modifier.weight(1f)) { s = it.take(3) }
            }
            val ms = ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000
            if (ms > 0)
                Press("Start " + Clock.say(ms), KueSettings.Icons.PLAY, modifier = Modifier.fillMaxWidth()) {
                    Timers.start(name, ms)
                    name = ""
                    h = ""
                    m = ""
                    s = ""
                }
            if (!Timers.exact(context)) {
                Words("With KueTools closed, Android may ring them a few minutes late.", 13, K.Soft)
                Button("Let them ring on time", main = true, icon = KueSettings.Icons.NOTICES) { Timers.openExact(context) }
            }
        }
    }
}

object StopwatchPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val w = Timers.watch
        val on = w.began > 0
        LaunchedEffect(on) {
            while (on) {
                now = System.currentTimeMillis()
                delay(33)
            }
        }
        val t = w.now(maxOf(now, w.began))
        Page("Stopwatch", onBack, awake = true) {
            Big(Clock.fine(t), "")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Press(if (on) "Stop" else if (t > 0) "Carry on" else "Start", if (on) ToolIcons.STOP else KueSettings.Icons.PLAY, modifier = Modifier.weight(1f)) {
                    now = System.currentTimeMillis()
                    Timers.go(now)
                }
                if (on) Press("Lap", main = false, modifier = Modifier.weight(1f)) { Timers.lap() }
                else if (t > 0) Press("Clear", main = false, modifier = Modifier.weight(1f)) { Timers.clear() }
            }
            if (w.laps.isNotEmpty()) {
                val each = w.laps.mapIndexed { i, l -> l - if (i == 0) 0L else w.laps[i - 1] }
                Card {
                    for (i in w.laps.indices.reversed()) {
                        val best = each.size > 1 && each[i] == each.min()
                        val worst = each.size > 1 && each[i] == each.max()
                        Row(Modifier.fillMaxWidth()) {
                            Words("Lap ${i + 1}", 15, K.Soft, modifier = Modifier.weight(1f))
                            Words(Clock.fine(each[i]), 15, if (best) KueSettings.Good else if (worst) KueSettings.Warn else K.Ink, bold = true, modifier = Modifier.weight(1f))
                            Words(Clock.fine(w.laps[i]), 15, K.Soft)
                        }
                    }
                }
            }
            Words("It carries on with KueTools closed.", 13, K.Soft)
        }
    }
}

/** Counting things: people through a door, lengths of the pool, rows of knitting. */
object CountPage {
    private fun kept(): List<Pair<String, Int>> =
        Tools.kept("counts", "Count|0").split('\n').mapNotNull { l ->
            l.substringBeforeLast('|', "").takeIf { it.isNotEmpty() }?.let { it to (l.substringAfterLast('|').toIntOrNull() ?: 0) }
        }

    @Composable
    fun Show(onBack: () -> Unit) {
        var all by remember { mutableStateOf(kept()) }
        var name by rememberSaveable { mutableStateOf("") }
        val touch = LocalHapticFeedback.current
        fun keep(to: List<Pair<String, Int>>) {
            all = to
            Tools.keep("counts", to.joinToString("\n") { it.first + "|" + it.second })
        }
        Page("Counter", onBack, awake = true) {
            for ((i, c) in all.withIndex()) {
                fun set(n: Int) = keep(all.mapIndexed { k, x -> if (k == i) x.first to n.coerceAtLeast(0) else x })
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words(c.first, 15, K.Soft, modifier = Modifier.weight(1f))
                        IconButton(EverydayPage.MINUS, "One less") { set(c.second - 1) }
                        IconButton(ToolIcons.REFRESH, "Back to none") { set(0) }
                        if (all.size > 1) IconButton(KueSettings.Icons.CROSS, "Take it away") { keep(all.filterIndexed { k, _ -> k != i }) }
                    }
                    // The whole of it is the button, so it needn't be looked at.
                    Box(
                        Modifier.fillMaxWidth().height(if (all.size == 1) 220.dp else 110.dp).clip(RoundedCornerShape(16.dp)).background(K.Raised).clickable(onClickLabel = "One more") {
                            touch.performHapticFeedback(HapticFeedbackType.LongPress)
                            set(c.second + 1)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Words("%,d".format(c.second), if (all.size == 1) 88 else 56, K.Accent, bold = true)
                    }
                }
            }
            val add = {
                if (name.isNotBlank()) keep(all + (name.trim().replace("|", "") to 0))
                name = ""
            }
            Ask("Count something else too", name, words = true, onDone = add) { name = it.take(30) }
            if (name.isNotBlank()) Button("Add it", main = true, icon = KueSettings.Icons.PLUS) { add() }
        }
    }
}

/** A coin, dice, a number, a name out of the hat, or fair teams. */
object DecidePage {
    private val luck = SecureRandom()

    @Composable
    fun Show(onBack: () -> Unit) {
        var at by rememberSaveable { mutableIntStateOf(0) }
        var said by rememberSaveable { mutableStateOf("") }
        var rolling by remember { mutableIntStateOf(0) }
        var dice by rememberSaveable { mutableIntStateOf(2) }
        var low by rememberSaveable { mutableStateOf("1") }
        var high by rememberSaveable { mutableStateOf("100") }
        var names by rememberSaveable { mutableStateOf(Tools.kept("names", "")) }
        var teams by rememberSaveable { mutableIntStateOf(2) }
        val list = names.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }
        fun one(): String =
            when (at) {
                0 -> if (luck.nextBoolean()) "Heads" else "Tails"
                1 -> (0 until dice).joinToString(" ") { (luck.nextInt(6) + 1).toString() }
                2 -> {
                    val a = low.toIntOrNull() ?: 1
                    val b = high.toIntOrNull() ?: 100
                    (minOf(a, b) + luck.nextInt(Math.abs(b - a) + 1)).toString()
                }
                3 -> if (list.isEmpty()) "" else list[luck.nextInt(list.size)]
                else -> Sums.teams(list, teams) { it.shuffled(luck) }.mapIndexed { i, t -> "Team ${i + 1}: " + t.joinToString(", ") }.joinToString("\n")
            }
        // A moment of not knowing is half the fun.
        LaunchedEffect(rolling) {
            if (rolling == 0) return@LaunchedEffect
            if (at != 4) repeat(9) {
                said = one()
                delay(40L + it * 14L)
            }
            said = one()
        }
        Page("Decide for me", onBack) {
            Picks(listOf("Coin", "Dice", "Number", "Name from a hat", "Teams"), at) {
                at = it
                said = ""
            }
            when (at) {
                1 -> Picks((1..6).map { if (it == 1) "1 die" else "$it dice" }, dice - 1) { dice = it + 1 }
                2 ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Ask("From", low, modifier = Modifier.weight(1f)) { low = it.filter { c -> c != '.' }.take(9) }
                        Ask("To", high, modifier = Modifier.weight(1f)) { high = it.filter { c -> c != '.' }.take(9) }
                    }
                3,
                4 -> {
                    Ask("Names, one on each line", names, words = true, lines = 8) {
                        names = it
                        Tools.keep("names", it)
                    }
                    if (at == 4) Picks((2..6).map { "$it teams" }, teams - 2) { teams = it + 2 }
                }
            }
            Press(listOf("Toss it", "Roll", "Pick a number", "Pick a name", "Make the teams")[at], ToolIcons.DICE, modifier = Modifier.fillMaxWidth()) { rolling++ }
            if (said.isNotEmpty()) {
                if (at == 4) Card { for (l in said.lines()) Words(l, 17, bold = true) }
                else Words(said, if (said.length > 9) 40 else 72, K.Accent, bold = true, centre = true, modifier = Modifier.fillMaxWidth())
                if (at == 1) Words("That's " + said.split(' ').sumOf { it.toIntOrNull() ?: 0 }, 20, centre = true, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** Codes read with the camera, saying where a link really goes before it opens; and codes made to be read. */
object CodesPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        var at by rememberSaveable { mutableIntStateOf(0) }
        var got by rememberSaveable { mutableStateOf("") }
        val scan = {
            GmsBarcodeScanning.getClient(context)
                .startScan()
                .addOnSuccessListener { got = it.rawValue.orEmpty() }
                .addOnFailureListener {
                    Report.note("scan: " + it.message)
                    Tools.told = "The scanner isn't ready yet. Try again in a minute, with the internet on."
                }
            Unit
        }
        Page("Codes", onBack) {
            Picks(listOf("Read one", "Make one"), at) { at = it }
            if (at == 0) {
                Press("Scan a code", ToolIcons.CODES, modifier = Modifier.fillMaxWidth(), onClick = scan)
                Words("QR codes and barcodes.", 13, K.Soft)
                if (got.isNotEmpty()) Found(context, got)
            } else Make(context)
        }
    }

    private fun go(context: Context, i: Intent) =
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Tools.told = "There's no app here for that" }

    @Composable
    private fun Found(context: Context, text: String) {
        when (val w = Scanned.read(text)) {
            is Scanned.What.Web ->
                Card {
                    Words("A web page", 13, K.KueBlue, bold = true)
                    Words(w.host, 20, bold = true)
                    Words(w.address, 13, K.Soft)
                    if (w.worry != null) Words(w.worry, 15, KueSettings.Warn, bold = true)
                    Button(if (w.worry == null) "Open it" else "Open it anyway", main = w.worry == null, icon = KueSettings.Icons.WEB) {
                        go(context, Intent(Intent.ACTION_VIEW, Uri.parse(w.address)))
                    }
                }
            is Scanned.What.Wifi ->
                Card {
                    Words("Wi-Fi", 13, K.KueBlue, bold = true)
                    Words(w.name, 20, bold = true)
                    if (w.password.isNotEmpty()) Line("Password", w.password)
                    Button("Copy the password and open Wi-Fi", main = true) {
                        copy(context, w.password)
                        go(context, Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
                    }
                }
            is Scanned.What.Contact ->
                Card {
                    Words("A contact", 13, K.KueBlue, bold = true)
                    Words(w.name, 20, bold = true)
                    fun line(k: String) = w.text.lines().firstOrNull { it.startsWith(k, true) }?.substringAfter(':')?.trim().orEmpty()
                    for (k in listOf("TEL", "EMAIL")) line(k).takeIf { it.isNotEmpty() }?.let { Words(it, 15, K.Soft) }
                    Button("Add to contacts", main = true, icon = KueSettings.Icons.PERSON) {
                        go(
                            context,
                            Intent(ContactsContract.Intents.Insert.ACTION)
                                .setType(ContactsContract.RawContacts.CONTENT_TYPE)
                                .putExtra(ContactsContract.Intents.Insert.NAME, w.name)
                                .putExtra(ContactsContract.Intents.Insert.PHONE, line("TEL"))
                                .putExtra(ContactsContract.Intents.Insert.EMAIL, line("EMAIL")),
                        )
                    }
                }
            is Scanned.What.Event ->
                Card {
                    Words("Something for the diary", 13, K.KueBlue, bold = true)
                    Words(w.name, 20, bold = true)
                    Button("Put it in the diary", main = true, icon = KueSettings.Icons.CALENDAR) {
                        val t = if ("BEGIN:VCALENDAR" in w.text) w.text else "BEGIN:VCALENDAR\nVERSION:2.0\n" + w.text + "\nEND:VCALENDAR"
                        go(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null))
                    }
                }
            is Scanned.What.Words -> Card { Words(w.text, 17) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button("Copy") { copy(context, text) }
            Button("Send") { go(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
        }
    }

    private fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("KueTools", text))
        Tools.told = "Copied"
    }

    @Composable
    private fun Make(context: Context) {
        var kind by rememberSaveable { mutableIntStateOf(0) }
        var a by rememberSaveable { mutableStateOf("") }
        var b by rememberSaveable { mutableStateOf("") }
        var c by rememberSaveable { mutableStateOf("") }
        Picks(listOf("Wi-Fi for guests", "Link or words", "Contact"), kind) {
            kind = it
            a = ""
            b = ""
            c = ""
        }
        when (kind) {
            0 -> {
                Ask("The Wi-Fi's name", a, words = true) { a = it }
                Ask("Its password", b, words = true) { b = it }
            }
            1 -> Ask("A link, or anything to say", a, words = true, lines = 5) { a = it }
            else -> {
                Ask("Name", a, words = true) { a = it }
                Ask("Phone", b, words = true) { b = it }
                Ask("Email", c, words = true) { c = it }
            }
        }
        if (a.isBlank()) return
        val text = when (kind) {
            0 -> Scanned.wifi(a, b)
            1 -> a
            else -> Scanned.contact(a, b, c)
        }
        val qr = remember(text) { Qr.of(text) } ?: return Words("That's too much for one code.", 15, KueSettings.Warn)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(260.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)) {
                val each = size.minDimension / (qr.size + 8)
                for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y])
                    drawRect(Color.Black, Offset((x + 4) * each, (y + 4) * each), Size(each + 0.5f, each + 0.5f))
            }
        }
        Words(if (kind == 0) "A guest's camera pointed at this joins your Wi-Fi. Print it for the fridge." else "Any phone's camera reads it.", 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth())
        Press("Send or print it", KueSettings.Icons.OPEN, main = false, modifier = Modifier.fillMaxWidth()) {
            val px = 16
            val n = (qr.size + 8) * px
            val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y])
                for (j in 0 until px) for (i in 0 until px) bmp.setPixel((x + 4) * px + i, (y + 4) * px + j, android.graphics.Color.BLACK)
            val f = File(File(context.cacheDir, "shared").apply { mkdirs() }, "code.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
            go(
                context,
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply {
                        clipData = ClipData.newRawUri("", uri)
                    },
                    null,
                ),
            )
        }
    }
}
