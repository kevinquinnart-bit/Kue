// v2026.12.31
package art.kquinn.kuesounds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueSettings.surface
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Doing more with the music: walking to it, guessing it, learning to play it, and the songs of someone's own years. */
object FunUi {
    private val look
        get() = Ui.look

    @Composable
    private fun Page(title: String, line: String, back: () -> Unit, body: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop(title, line, back)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                body()
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable private fun Say(text: String, size: Int = 13) = Ui.Words(text, size, K.Soft)

    @Composable
    private fun Card(body: @Composable () -> Unit) =
        Column(Modifier.fillMaxWidth().surface(look, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { body() }

    /** A value along a line, moved by a finger. */
    @Composable
    internal fun Slide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, said: String, modifier: Modifier = Modifier, onMove: (Float) -> Unit) {
        val part = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val line = K.Soft.copy(alpha = 0.35f)
        val (done, knob) = K.KueBlue to K.Accent
        Canvas(
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    contentDescription = "$label, $said"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                    setProgress { to ->
                        onMove(to.coerceIn(range))
                        true
                    }
                }
                .pointerInput(range) {
                    val edge = 10.dp.toPx()
                    fun at(x: Float) = range.start + ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f) * (range.endInclusive - range.start)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        onMove(at(down.position.x))
                        horizontalDrag(down.id) {
                            it.consume()
                            onMove(at(it.position.x))
                        }
                    }
                }
        ) {
            val edge = 10.dp.toPx()
            val y = size.height / 2
            val thick = 4.dp.toPx()
            val x = edge + (size.width - 2 * edge) * part
            val round = CornerRadius(thick / 2)
            drawRoundRect(line, Offset(edge, y - thick / 2), Size(size.width - 2 * edge, thick), round)
            drawRoundRect(done, Offset(edge, y - thick / 2), Size(x - edge, thick), round)
            drawCircle(knob, 9.dp.toPx(), Offset(x, y))
        }
    }

    // In step

    @Composable
    fun Step(back: () -> Unit) {
        val c = LocalContext.current
        val songs = Scanner.view.songs
        var again by remember { mutableIntStateOf(0) }
        // Read again as songs are listened to.
        LaunchedEffect(Unit) {
            while (true) {
                delay(5_000)
                again++
            }
        }
        val beats = remember(again, InStep.finding) { Beat.all() }
        val known = songs.count { (beats[it.id] ?: 0f) > 0 }
        val aim = InStep.aim
        val fit = remember(beats, (aim / 3).roundToInt(), songs) { if (aim < 60) 0 else songs.count { t -> (beats[t.id] ?: 0f).let { it > 0 && Beat.fits(it, aim) } } }
        Page("In step", "Music that keeps to your feet", back) {
            Card {
                Row(verticalAlignment = Alignment.Bottom) {
                    Ui.Words(if (aim < 1) "0" else aim.roundToInt().toString(), 56, K.Accent, bold = true)
                    Spacer(Modifier.width(10.dp))
                    Ui.Words(if (InStep.chosen > 0) "steps a minute, as you chose" else "steps a minute", 15, K.Soft, modifier = Modifier.padding(bottom = 12.dp))
                }
                val bpm = beats[Playing.currentId] ?: 0f
                Say(
                    when {
                        !InStep.on -> "Start, put the phone in a pocket and walk or run."
                        aim < 60 -> "Waiting for you to move."
                        !Playing.isPlaying || Playing.title.isEmpty() -> "Nothing is playing. Play songs that fit."
                        bpm <= 0f -> Playing.title + ": its beat isn't known yet. It is being listened to now."
                        !Beat.fits(bpm, aim) -> Playing.title + " is too far from your steps to be fitted to them."
                        else -> Playing.title + ", a step on every beat" + (((InStep.speed - 1) * 100).roundToInt().let { if (it == 0) "." else if (it > 0) ", $it% quicker than it is." else ", ${-it}% slower than it is." })
                    },
                    15,
                )
                Ui.Button(if (InStep.on) "Stop" else "Start", icon = if (InStep.on) KueSettings.Icons.CROSS else KueSettings.Icons.PLAY) { if (InStep.on) InStep.stop() else InStep.start(c) }
            }
            KueSettings.Toggle("Set the pace yourself", "For a treadmill or a race. Off, it follows your feet.", InStep.chosen > 0, look) { InStep.chosen = if (it) (InStep.steps.roundToInt().takeIf { s -> s > 90 } ?: 160) else 0 }
            if (InStep.chosen > 0) {
                Slide("Pace", InStep.chosen.toFloat(), 80f..200f, "${InStep.chosen} steps a minute") { InStep.chosen = it.roundToInt() }
                Say("A walk is about 100 to 120, a run 150 to 180.")
            }
            if (aim >= 60) {
                Ui.Words(if (fit == 0) "None of the songs listened to fits yet" else if (fit == 1) "1 song fits" else "$fit songs fit", 17, bold = true)
                if (fit > 0) Ui.Button("Play songs that fit", icon = KueSettings.Icons.PLAY) { Playing.play(InStep.fitting(songs, beats, aim), 0) }
            }
            Say("The beat of $known of your " + "%,d".format(songs.size) + " songs is known. Each one played is listened to as it plays, or KueSounds can go through them now.")
            if (InStep.finding.isEmpty()) Ui.Button("Find the beat of my songs", main = false, icon = SongIcons.WAVE) { InStep.find(c, songs) }
            else {
                Ui.Words(InStep.finding, 15)
                Ui.Button("Stop there", main = false) { InStep.stopFinding() }
            }
            if (!PlayPrefs.fixOnMobile) Say("Songs not kept on this phone are listened to on Wi-Fi only, half a minute of each.")
        }
    }

    // Name that tune

    private class Player(val name: String, var points: Int = 0)

    @Composable
    fun Tunes(back: () -> Unit) {
        val songs = Scanner.view.songs
        var names by remember { mutableStateOf("") }
        var asks by remember { mutableStateOf(setOf(Quiz.Ask.SONG, Quiz.Ask.ARTIST)) }
        var count by remember { mutableIntStateOf(10) }
        var rounds by remember { mutableStateOf<List<Quiz.Round>>(emptyList()) }
        var players by remember { mutableStateOf<List<Player>>(emptyList()) }
        var at by remember { mutableIntStateOf(0) }
        var ready by remember { mutableStateOf(false) }
        var picked by remember { mutableIntStateOf(-1) }
        var left by remember { mutableStateOf(Quiz.SECONDS.toFloat()) }
        var said by remember { mutableStateOf("") }
        val r = rounds.getOrNull(at)
        val who = players.getOrNull(if (players.isEmpty()) 0 else at % players.size)
        DisposableEffect(Unit) { onDispose { if (rounds.isNotEmpty()) Playing.pause() } }
        fun answer(i: Int) {
            if (picked >= 0 || r == null) return
            picked = i
            if (i == r.right) who?.let { it.points += Quiz.points(Quiz.SECONDS - left) }
        }
        LaunchedEffect(at, ready) {
            if (r == null || !ready) return@LaunchedEffect
            left = Quiz.SECONDS.toFloat()
            Playing.play(listOf(r.song), 0)
            Playing.seekTo(r.fromMs)
            // The time starts with the sound, not before it.
            var waited = 0
            while ((!Playing.isPlaying || Playing.buffering || Playing.currentId != r.song.id) && waited < 150) {
                delay(100)
                waited++
            }
            while (left > 0 && picked < 0) {
                delay(100)
                left -= 0.1f
            }
            if (picked < 0) picked = r.answers.size
        }
        Page("Name that tune", if (r == null) "From your own music" else "Song " + (at + 1) + " of " + rounds.size, back) {
            when {
                rounds.isEmpty() -> {
                    Say("A bit from the middle of one of your songs, and four answers. The sooner you know it, the more it's worth.", 15)
                    Ui.Words("Who's playing?", 13, K.Soft)
                    Ui.EditField(names) { names = it }
                    Say("Names with a comma between, for turns about: Anna, Tom. Or nobody, to play alone.")
                    Ui.Words("Asked for", 13, K.Soft)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (a in Quiz.Ask.entries) KueSettings.SubChip(a.title, a in asks, look) { asks = if (a in asks) asks - a else asks + a } }
                    Ui.Words("How many songs", 13, K.Soft)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf(5, 10, 20)) KueSettings.SubChip(n.toString(), count == n, look) { count = n } }
                    if (said.isNotEmpty()) Ui.Words(said, 15, K.Accent)
                    Ui.Button("Begin", icon = KueSettings.Icons.PLAY) {
                        val p = names.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.take(8)
                        val each = p.size.coerceAtLeast(1)
                        val made = Quiz.make(songs, Quiz.Ask.entries.filter { it in asks }, (count + each - 1) / each * each, Random(System.nanoTime())) { Smart.playsOf(it.id).first }
                        said = if (asks.isEmpty()) "Choose what is asked for." else if (made.isEmpty()) "There aren't enough songs with names to play this yet." else ""
                        if (said.isEmpty()) {
                            players = p.ifEmpty { listOf("") }.map { Player(it) }
                            rounds = made
                            at = 0
                            picked = -1
                            // On their own there is nobody to hand the phone to.
                            ready = players.size == 1
                        }
                    }
                }
                r == null -> {
                    val order = players.sortedByDescending { it.points }
                    Ui.Words(if (players.size == 1) order[0].points.toString() + " points" else if (order[0].points == order[1].points) "A draw" else order[0].name + " wins", 32, K.Accent, bold = true)
                    if (players.size == 1) Say("Out of " + rounds.size * 100 + ".", 15)
                    else for (p in order) Row { Ui.Words(p.name, 17, bold = true, modifier = Modifier.weight(1f)); Ui.Words(p.points.toString(), 17) }
                    Ui.Button("Play again", icon = KueSettings.Icons.PLAY) { rounds = emptyList() }
                    Say("The songs were " + rounds.joinToString("; ") { it.song.title + ", " + it.song.artist } + ".")
                }
                !ready -> {
                    Ui.Words(who?.name.orEmpty(), 32, K.Accent, bold = true)
                    Say("Your turn. " + r.ask.words, 15)
                    Ui.Button("Play it", icon = KueSettings.Icons.PLAY) { ready = true }
                }
                else -> {
                    if (players.size > 1) Ui.Words(who?.name + ", " + who?.points + " points", 13, K.Soft)
                    Ui.Words(r.ask.words, 24, bold = true)
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(K.Raised)) { Box(Modifier.fillMaxWidth((left / Quiz.SECONDS).coerceIn(0f, 1f)).height(6.dp).background(K.KueBlue)) }
                    for ((i, a) in r.answers.withIndex()) {
                        val right = picked >= 0 && i == r.right
                        val wrong = picked == i && !right
                        Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).surface(look, RoundedCornerShape(12.dp)).clickable(enabled = picked < 0) { answer(i) }.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Ui.Words(a, 17, if (right) KueSettings.Good else if (wrong) K.Soft else K.Ink, bold = right, modifier = Modifier.weight(1f))
                                if (right) KueSettings.Icon(KueSettings.Icons.TICK, 20.dp, KueSettings.Good) else if (wrong) KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, K.Soft)
                            }
                        }
                    }
                    if (picked >= 0) {
                        Ui.Words(if (picked == r.right) "Yes, " + Quiz.points(Quiz.SECONDS - left) + " points" else if (picked == r.answers.size) "Out of time" else "Not that one", 17, if (picked == r.right) K.Accent else K.Ink, bold = true)
                        Say(r.song.title + ", " + r.song.artist + (if (r.song.year > 0) ", " + r.song.year else ""), 15)
                        Ui.Button(if (at + 1 < rounds.size) "Next" else "See the points") {
                            picked = -1
                            ready = players.size == 1
                            at++
                            if (at >= rounds.size) Playing.pause()
                        }
                    }
                }
            }
        }
    }

    // Practise

    @Composable
    fun Practice(back: () -> Unit) {
        val c = LocalContext.current
        DisposableEffect(Unit) {
            // Two that both change the song's speed would pull against each other.
            InStep.stop()
            Practise.open()
            onDispose { Practise.close() }
        }
        val id = Playing.currentId
        val song = Playing.active && Scanner.data.tracks.any { it.id == id }
        var now by remember { mutableLongStateOf(0L) }
        LaunchedEffect(Unit) {
            while (true) {
                now = Playing.positionMs()
                delay(100)
            }
        }
        var kept by remember(id) { mutableStateOf(Practise.kept(c, id)) }
        var name by remember(id) { mutableStateOf("") }
        var taps by remember(id) { mutableStateOf<List<Long>>(emptyList()) }
        var bpm by remember(id) { mutableStateOf(Beat.of(id) ?: 0f) }
        Page("Practise", if (song) Playing.title else "Play a song first", back) {
            if (!song) {
                Say("Play the song you are learning, then come back here: slow it down, change its key, and go over a part again and again.", 15)
                return@Page
            }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ui.Words(Practise.time(now), 24, bold = true, modifier = Modifier.weight(1f))
                    Ui.Button(if (Playing.isPlaying) "Pause" else "Play", icon = KueSettings.Icons.PLAY.takeIf { !Playing.isPlaying }) { Playing.toggle() }
                }
                if (Playing.durationMs > 0) Slide("Place in the song", now.toFloat(), 0f..Playing.durationMs.toFloat(), Practise.time(now)) { Playing.seekTo(it.toLong()) }
                val (a, b) = Practise.a to Practise.b
                Say(if (b > 0) "Going round from " + Practise.time(a.coerceAtLeast(0)) + " to " + Practise.time(b) + (if (Practise.rounds > 0) ", " + Practise.rounds + (if (Practise.rounds == 1) " time" else " times") + " so far" else "") else if (a >= 0) "From " + Practise.time(a) + ". Now mark where it ends." else "Mark where the hard part starts as it plays.", 15)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Ui.Button("Starts here", main = a < 0) { Practise.from(Playing.positionMs()) }
                    Ui.Button("Ends here", main = a >= 0 && b < 0) { Practise.to(Playing.positionMs()) }
                    if (a >= 0) Ui.Button("Clear", main = false) { Practise.clear() }
                }
                if (b > 0) {
                    for ((what, by) in listOf("Start" to true, "End" to false)) Row(verticalAlignment = Alignment.CenterVertically) {
                        Ui.Words(what, 13, K.Soft, modifier = Modifier.width(48.dp))
                        for ((n, d) in listOf("Earlier" to -200L, "Later" to 200L)) Ui.Button(n, main = false) { if (by) Practise.a = (Practise.a + d).coerceIn(0, Practise.b - Practise.LEAST) else Practise.b = (Practise.b + d).coerceAtLeast(Practise.a + Practise.LEAST) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Ui.EditField(name) { name = it } }
                        Ui.Button("Keep it", main = false) {
                            kept = kept + Bit(name.trim().ifEmpty { "Part " + (kept.size + 1) }, Practise.a.coerceAtLeast(0), Practise.b)
                            Practise.keep(c, id, kept)
                            name = ""
                        }
                    }
                }
            }
            for (k in kept) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { Practise.a = k.a; Practise.to(k.b) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Ui.Words(k.name, 15, bold = true, modifier = Modifier.weight(1f))
                Ui.Words(Practise.time(k.a) + " to " + Practise.time(k.b), 13, K.Soft)
                KueSettings.CloseButton(look, "Take out " + k.name, 40.dp) {
                    kept = kept - k
                    Practise.keep(c, id, kept)
                }
            }
            Row { Ui.Words("Speed", 15, bold = true, modifier = Modifier.weight(1f)); Ui.Words((Practise.speed * 100).roundToInt().toString() + "%", 15) }
            Slide("Speed", Practise.speed, 0.4f..1.2f, (Practise.speed * 100).roundToInt().toString() + "%") { Practise.set(speed = it) }
            KueSettings.Toggle("Build up", "Every third time round, a little quicker, until it is at full speed.", Practise.climbing, look) { Practise.climbing = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ui.Words("Key", 15, bold = true, modifier = Modifier.weight(1f))
                Ui.Button("Lower", main = false) { Practise.set(key = Practise.key - 1) }
                Ui.Words(if (Practise.key == 0) "As it is" else (if (Practise.key > 0) "+" else "") + Practise.key, 15)
                Ui.Button("Higher", main = false) { Practise.set(key = Practise.key + 1) }
            }
            Say("Each step is a semitone, the next fret on a guitar.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ui.Words(if (bpm > 0) (bpm * Practise.speed).roundToInt().toString() + " beats a minute" else "Beat not known yet", 15, bold = true, modifier = Modifier.weight(1f))
                Ui.Button("Tap along", main = false) {
                    val t = System.currentTimeMillis()
                    taps = (if (taps.isNotEmpty() && t - taps.last() > 2_500) emptyList() else taps) + t
                    val b = Practise.tapped(taps) / Practise.speed
                    if (b in 40f..220f) {
                        bpm = b
                        Beat.set(id, (b * 10).roundToInt() / 10f)
                    }
                }
            }
            Say("To turn the singer down and take their place, use Karaoke on the player.")
        }
    }

    // When you were young

    @Composable
    fun Young(back: () -> Unit, go: (Screen) -> Unit) {
        val c = LocalContext.current
        val prefs = remember { c.getSharedPreferences("play", android.content.Context.MODE_PRIVATE) }
        var typed by remember { mutableStateOf(prefs.getInt("bornIn", 0).takeIf { it > 0 }?.toString().orEmpty()) }
        val born = typed.trim().toIntOrNull()?.takeIf { it in 1900..LocalDate.now().year }
        val songs = Scanner.view.songs
        Page("When you were young", "The songs of your own years", back) {
            Say("The music heard growing up is what stays longest. Put in the year you were born, or your mother's, or whoever is in the car.", 15)
            Ui.EditField(typed) {
                typed = it
                it.trim().toIntOrNull()?.let { y -> if (y in 1900..LocalDate.now().year) prefs.edit().putInt("bornIn", y).apply() }
            }
            if (born == null) return@Page
            var any = false
            for ((n, a, b) in listOf(Triple("At primary school", 5, 11), Triple("From 12 to 15", 12, 15), Triple("From 16 to 19", 16, 19), Triple("In your twenties", 20, 29), Triple("In your thirties", 30, 39))) {
                val list = Quiz.when_(songs, born, a, b)
                if (list.isEmpty()) continue
                any = true
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { Playing.play(list.shuffled(), 0); go(Screen.NowPlaying) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Ui.Words(n, 17, bold = true)
                        Ui.Words((born + a).toString() + " to " + (born + b) + ", " + (if (list.size == 1) "1 song" else list.size.toString() + " songs"), 13, K.Soft)
                    }
                    KueSettings.Icon(KueSettings.Icons.PLAY, 22.dp, K.Accent, filled = true)
                }
            }
            if (!any) Say("None of your songs is from those years.", 15)
            Say("By the year in each song's file. A later copy of an old song may give the later year.")
        }
    }

    // Headphones

    @Composable
    fun Headphones(back: () -> Unit) {
        val scope = rememberCoroutineScope()
        val on = Phones.connected
        var typed by remember { mutableStateOf("") }
        var said by remember { mutableStateOf("") }
        val all by produceState<List<Phones.Pair>?>(null) { value = runCatching { Phones.list() }.getOrElse { said = "The list of headphones needs the internet."; emptyList() } }
        val found by produceState(emptyList<Phones.Pair>(), all, typed, on) { value = withContext(Dispatchers.Default) { all.orEmpty().let { l -> if (typed.isBlank()) if (on.isEmpty() || on == Phones.WIRED) emptyList() else Phones.like(l, on) else Phones.find(l, typed) } } }
        Page("Your headphones", if (on.isEmpty()) "None connected" else on, back) {
            Say("Every make has its own faults: too much bass here, a dip there. They have been measured, and KueSounds can even yours out, under whatever sound you choose.", 15)
            if (on.isEmpty()) {
                Ui.Words("Put your headphones on first, so it is kept for them and not for the phone's speaker.", 15, K.Accent)
                return@Page
            }
            Phones.now?.let { n ->
                Card {
                    Ui.Words("Evened out as " + n.name, 17, bold = true)
                    Say("Used whenever $on is connected.")
                    Ui.Button("Stop using it", main = false, icon = KueSettings.Icons.CROSS) { Phones.use(null) }
                }
            }
            Ui.Words(if (typed.isBlank() && found.isNotEmpty()) "These look like yours" else "Find yours", 15, bold = true)
            Ui.EditField(typed) { typed = it }
            if (said.isNotEmpty()) Ui.Words(said, 15, K.Accent) else if (all == null) Say("Fetching the list", 15)
            for (p in found) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Ui.Words(p.name, 15, bold = true)
                    Ui.Words("Measured by " + p.by, 12, K.Soft)
                }
                if (Phones.now?.name == p.name) KueSettings.Icon(KueSettings.Icons.TICK, 20.dp, KueSettings.Good)
                else
                    Ui.Button("Use") {
                        scope.launch {
                            val got = runCatching { Phones.fetch(p) }.getOrNull()
                            said = if (got == null) "Those figures couldn't be fetched. Try again." else ""
                            if (got != null) Phones.use(got)
                        }
                    }
            }
            if (typed.isNotBlank() && all != null && found.isEmpty()) Say("Not in the list. Try the model's number alone.", 15)
            Say("Measurements gathered by AutoEq (Jaakko Pasanen, MIT licence).")
        }
    }
}
