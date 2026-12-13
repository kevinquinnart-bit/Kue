package art.kquinn.kuesounds

// v2026.12.12: no box buttons on a phone (Kevin, 12 December 2026).

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Experience pages (Kevin, 30 November 2026): Sleep, Relax, Focus and Meditation. Each has ready mixes, your own
 * mixes, a mixer to make one, and its timer: the sleep timer fading out, the focus timer, or the meditation timer with
 * its bells.
 */
object RelaxUi {
    private val look get() = Ui.look

    private class PageInfo(val title: String, val icon: String, val line: String, val mixes: List<Relax.Mix>, val minutes: List<Int>, val timerName: String)

    private fun info(part: String) = when (part) {
        "sleep" -> PageInfo("Sleep", MoreIcons.MOON, "Sounds to fall asleep to, fading out when the timer ends", Relax.sleepMixes, listOf(15, 30, 45, 60, 90, 0), "Stop after")
        "focus" -> PageInfo("Focus", MoreIcons.FOCUS, "Steady sounds to work to, with a focus timer", Relax.focusMixes, listOf(25, 50, 90, 0), "Focus for")
        "meditate" -> PageInfo("Meditation", SongIcons.MEDITATE, "A timer with a bell at the start and end", Relax.meditateMixes, listOf(5, 10, 15, 20, 30), "Sit for")
        else -> PageInfo("Relax", SongIcons.RELAX, "Nature, water, fire and noise, made on your phone", Relax.relaxMixes, listOf(30, 60, 0), "Stop after")
    }

    @Composable
    fun Page(part: String, back: () -> Unit, go: (Screen) -> Unit) {
        val ctx = LocalContext.current
        LaunchedEffect(Unit) { Relax.init(ctx); Meditate.init(ctx) }
        val p = info(part)
        val scope = rememberCoroutineScope()
        var making by remember { mutableStateOf("") }
        var minutes by rememberSaveable(part) { mutableStateOf(if (part == "meditate") 10 else if (part == "focus") 25 else 30) }
        var bellsEvery by rememberSaveable { mutableStateOf(0) }
        var own by remember { mutableStateOf(Relax.ownMixes()) }
        val play = { name: String, below: String, parts: Map<String, Float>, pans: Map<String, Float> ->
            making = name
            scope.launch {
                val f = withContext(Dispatchers.Default) { Relax.fileFor(parts, pans) }
                making = ""
                Playing.playRelax(f, parts.keys.sorted().joinToString("+"), name, p.title + " · " + below)
                when {
                    part == "meditate" -> Meditate.start(minutes, bellsEvery)
                    minutes > 0 -> Playing.sleepIn(minutes)
                    else -> Playing.sleepIn(0)
                }
            }
        }
        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Spacer(Modifier.height(6.dp)); Front.SectionTop(p.icon, p.title, p.line, back) }
            // What is playing now, with its timer.
            if (Playing.isRelax) item { NowCard(part) }
            // The timer, as pills in one box, cyan when picked (the spec's Sleep picture, 7 December 2026).
            item {
                Column(
                    Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(look, 18.dp) }).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in p.minutes) KueSettings.SubChip(if (m == 0) "Off" else if (m >= 60 && m % 60 == 0) (m / 60).toString() + " hour" + (if (m > 60) "s" else "") else "$m min", minutes == m, look) {
                            minutes = m
                            if (Playing.isRelax && part != "meditate") Playing.sleepIn(m)
                        }
                    }
                    if (part == "meditate") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ui.Words("Bells", 13, K.Soft, modifier = Modifier.padding(horizontal = 6.dp))
                        for (b in listOf(0, 1, 2, 5)) KueSettings.SubChip(if (b == 0) "Start and end" else "Every $b min", bellsEvery == b, look) { bellsEvery = b }
                    }
                }
            }
            for (m in p.mixes) item(key = "mix:" + m.name) { MixRow(m, making == m.name) { play(m.name, m.below, m.parts, m.pans) } }
            if (own.isNotEmpty()) {
                item { KueSettings.GroupLabel("Your mixes", look) }
                for (m in own) item(key = "own:" + m.name) {
                    MixRow(
                        m, making == m.name,
                        onEdit = { go(Screen.RelaxMix(part, m.name)) },
                        onForget = { Relax.forgetMix(m.name); own = Relax.ownMixes() },
                    ) { play(m.name, m.below, m.parts, m.pans) }
                }
            }
            // The mixer, as the spec's picture has it: a card of its own under the sounds, yellow edge and a yellow +.
            item { MakeCard { go(Screen.RelaxMix(part, "")) } }
            if (part == "relax" || part == "focus") {
                item { KueSettings.GroupLabel("Ambient radio · SomaFM", look) }
                for ((name, below, url) in Relax.stations) item(key = "radio:$name") {
                    Front.LinkRow(KueSettings.Icons.RADIO, name, below) {
                        Playing.playRadio(Radio.Station("soma-" + name.lowercase().replace(' ', '-'), "SomaFM " + name, url, "", below, "GB", 128))
                        if (minutes > 0 && part != "focus") Playing.sleepIn(minutes)
                        go(Screen.NowPlaying)
                    }
                }
            }
            if (part == "meditate") item {
                Front.LinkRow(KueSettings.Icons.PODCAST, "Guided meditations", "Free meditation podcasts") { go(Screen.PodcastFind) }
            }
            if (part == "sleep") item {
                Front.LinkRow(MoreIcons.BOOK, "A book to fall asleep to", "Audiobooks stop at the end of a chapter with the sleep timer") { go(Screen.Books) }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    /**
     * Your own mix, on a page of its own (Kevin, 7 December 2026: own relaxing-sound mixes first). Add sounds one at a
     * time; each has how loud it is and where it sits from left to right. Play it, then keep it by name. While it plays,
     * a change is heard a second or two after the finger lifts (the minute of sound is drawn again each time).
     */
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    fun MixPage(part: String, editing: String, back: () -> Unit) {
        val ctx = LocalContext.current
        LaunchedEffect(Unit) { Relax.init(ctx) }
        val scope = rememberCoroutineScope()
        val start = remember(editing) { if (editing.isBlank()) null else Relax.ownMixes().firstOrNull { it.name == editing } }
        val order = remember(editing) { androidx.compose.runtime.mutableStateListOf<String>().apply { start?.parts?.keys?.let { addAll(it) } } }
        val levels = remember(editing) { mutableStateMapOf<String, Float>().apply { start?.parts?.let { putAll(it) } } }
        val pans = remember(editing) { mutableStateMapOf<String, Float>().apply { start?.pans?.let { putAll(it) } } }
        var name by remember(editing) { mutableStateOf(editing) }
        var making by remember { mutableStateOf(false) }
        var again by remember { mutableStateOf(false) }
        var heard by remember { mutableStateOf("") }
        var kept by remember { mutableStateOf("") }
        val playName = name.trim().ifBlank { "My mix" }
        val playingThis = Playing.isRelax && heard.isNotEmpty() && Playing.title == heard
        val below = order.mapNotNull { Relax.sound(it)?.name }.joinToString(" · ")

        fun play() {
            if (order.isEmpty()) return
            if (making) { again = true; return }
            making = true
            val parts = order.associateWith { levels[it] ?: 0.6f }
            val sides = order.associateWith { pans[it] ?: 0f }
            val title = playName
            val line = "Your mix · " + below
            scope.launch {
                val f = withContext(Dispatchers.Default) { Relax.fileFor(parts, sides) }
                making = false
                heard = title
                Playing.playRelax(f, parts.keys.sorted().joinToString("+"), title, line)
                if (again) { again = false; play() }
            }
        }
        // A change is heard straight away only while this mix is the one playing.
        val retune = { if (playingThis) play() }
        val keep = {
            val n = name.trim()
            if (n.isNotEmpty() && order.isNotEmpty()) {
                if (editing.isNotBlank() && editing != n) Relax.forgetMix(editing)
                Relax.saveMix(n, order.associateWith { levels[it] ?: 0.6f }, order.associateWith { pans[it] ?: 0f })
                kept = n
            }
        }

        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Spacer(Modifier.height(6.dp))
                // Kevin's mixer mock-up (13 December 2026): the title, the line under it, and a short rule with a cyan dot.
                Ui.PageTop(editing.ifBlank { "Make your own mix" }, "Layer ambient sounds. Adjust. Create your perfect atmosphere.", back)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(1.dp).background(K.Edge))
                    Box(Modifier.padding(horizontal = 10.dp).size(7.dp).clip(CircleShape).background(K.KueBlue))
                    Box(Modifier.weight(1f).height(1.dp).background(K.Edge))
                }
            }
            // Play (or pause) and what happens with a change.
            item {
                Row(Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueHero(look) }).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Ui.Words(if (playingThis) "PLAYING NOW" else "YOUR MIX", 11, K.KueBlue, bold = true)
                        Ui.Words(if (order.isEmpty()) "Add a sound below" else below, 15, bold = true, lines = 3)
                        Ui.Words(
                            when {
                                making -> "Making the sound…"
                                playingThis -> "Changes play a second or two after you let go"
                                order.isEmpty() -> "Then play it, and change it as it plays"
                                else -> "Tap play to hear it"
                            },
                            12, K.Soft, lines = 2,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(56.dp).clip(CircleShape)
                            .clickable(enabled = order.isNotEmpty(), onClickLabel = if (playingThis && Playing.isPlaying) "Pause" else "Play") {
                                if (playingThis) Playing.toggle() else play()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (making) CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        else Sign(if (playingThis && Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 36.dp, if (order.isEmpty()) K.Soft else K.Accent)
                    }
                }
            }
            // Each sound in the mix: how loud, and where from left to right.
            for (key in order.toList()) {
                val s = Relax.sound(key) ?: continue
                item(key = "layer:$key") {
                    // As Kevin's mixer mock-up (13 December 2026): a round sign, the name with Volume and its % beside it,
                    // the volume line under it, then Pan from L to R. The made sounds (fan, white, pink and brown noise) in
                    // yellow, the rest in cyan, as in the mock-up.
                    val level = levels[key] ?: 0.6f
                    val tint = if (key in setOf("fan", "white", "pink", "brown")) K.Accent else K.KueBlue
                    Row(
                        Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(look, 16.dp) }).padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(tint.copy(alpha = 0.10f)).border(1.5.dp, tint, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { KueSettings.Icon(s.icon, 26.dp, tint, 1.8f) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Ui.Words(s.name, 15, bold = true, modifier = Modifier.weight(1f))
                                Ui.Words("Volume", 12, tint)
                                Spacer(Modifier.width(10.dp))
                                Ui.Words((level * 100).toInt().toString() + "%", 14, tint, bold = true)
                                Box(
                                    Modifier.size(36.dp).clickable(onClickLabel = "Take " + s.name + " out") {
                                        order.remove(key); levels.remove(key); pans.remove(key); retune()
                                    },
                                    contentAlignment = Alignment.Center,
                                ) { KueSettings.Icon(KueSettings.Icons.BIN, 16.dp, K.Soft, 2f) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(48.dp))
                                KueSlider(
                                    value = level, onValueChange = { levels[key] = it }, onValueChangeFinished = { retune() },
                                    valueRange = 0.05f..1f, modifier = Modifier.weight(1f).height(32.dp),
                                    // The empty part of the line darker than the card, so it shows (screen pictures, 9 December 2026).
                                    colors = SliderDefaults.colors(thumbColor = K.Ink, activeTrackColor = tint, inactiveTrackColor = K.Page.copy(alpha = 0.6f)),
                                )
                                Spacer(Modifier.width(30.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.width(48.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Ui.Words("Pan", 12, K.KueBlue)
                                    Spacer(Modifier.weight(1f))
                                    Ui.Words("L", 12, K.Soft)
                                    Spacer(Modifier.width(6.dp))
                                }
                                // Near the middle it settles in the middle, so the middle is easy to find again.
                                KueSlider(
                                    value = pans[key] ?: 0f, onValueChange = { pans[key] = if (kotlin.math.abs(it) < 0.08f) 0f else it }, onValueChangeFinished = { retune() },
                                    valueRange = -1f..1f, modifier = Modifier.weight(1f).height(32.dp),
                                    // Left to right is one even line, darker than the card so it shows (it matched the card: screen pictures,
                                    // 9 December 2026).
                                    colors = SliderDefaults.colors(thumbColor = K.Ink, activeTrackColor = K.Page.copy(alpha = 0.6f), inactiveTrackColor = K.Page.copy(alpha = 0.6f)),
                                )
                                Ui.Words("R", 12, K.Soft, modifier = Modifier.width(30.dp).padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
            // The sounds not in it yet; a tap adds one in the middle at a medium level.
            item {
                val left = Relax.sounds.filter { it.key !in order }
                if (left.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KueSettings.GroupLabel(if (order.isEmpty()) "Add a sound" else "Add another sound", look)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (so in left) KueSettings.SubChip(so.name, false, look) {
                            order.add(so.key); levels[so.key] = 0.6f; pans[so.key] = 0f; retune()
                        }
                    }
                }
            }
            // Name it, then the big yellow Save mix button (the spec's mixer picture).
            item {
                val can = name.isNotBlank() && order.isNotEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel)
                            .border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (name.isEmpty()) Ui.Words("Name this mix", 15, K.Soft)
                        androidx.compose.foundation.text.BasicTextField(
                            value = name, onValueChange = { name = it }, singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = K.Ink, fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = K.Poppins),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(K.Accent),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { keep() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = can, onClickLabel = "Save mix") { keep() },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The keep sign as in the mock-up; yellow words, no box round them (no box buttons on a phone).
                        KueSettings.Icon(MoreIcons.BOOKMARK, 24.dp, if (can) K.Accent else K.Soft, 2.2f)
                        Spacer(Modifier.width(10.dp))
                        Ui.Words(if (editing.isNotBlank()) "Save changes" else "Save Mix", 20, if (can) K.Accent else K.Soft, bold = true)
                    }
                    Ui.Words(
                        when {
                            order.isEmpty() -> "Add a sound first."
                            name.isBlank() -> "Give it a name to save it."
                            else -> "Kept on this phone, under Your mixes on Sleep, Relax, Focus and Meditation."
                        },
                        12, K.Soft, lines = 2, modifier = Modifier.fillMaxWidth(), centre = true,
                    )
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
        if (kept.isNotEmpty()) Ui.DonePop("Kept", "\"" + kept + "\" is under Your mixes.") { kept = ""; back() }
    }

    @Composable
    private fun MixRow(m: Relax.Mix, making: Boolean, onEdit: (() -> Unit)? = null, onForget: (() -> Unit)? = null, onPlay: () -> Unit) {
        val now = Playing.isRelax && Playing.title == m.name
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).nowMark(now)
                .clickable(onClickLabel = "Play " + m.name, onClick = onPlay).padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(m.icon, 34.dp, if (now) K.KueBlue else K.Accent, 1.8f)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(m.name, 16, bold = true)
                Ui.Words(m.below, 12, K.Soft)
            }
            if (onEdit != null) Box(Modifier.size(36.dp).clickable(onClickLabel = "Change this mix", onClick = onEdit), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.EDIT, 18.dp, K.Soft, 2f)
            }
            if (onForget != null) Box(Modifier.size(36.dp).clickable(onClickLabel = "Forget this mix", onClick = onForget), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.BIN, 18.dp, K.Soft, 2f)
            }
            Spacer(Modifier.width(6.dp))
            // A yellow play sign, no ring round it (12 December 2026); cyan with a pause sign while this one plays.
            val ring = if (now) K.KueBlue else K.Accent
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                if (making) CircularProgressIndicator(color = K.KueBlue, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                else Sign(if (now && Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 28.dp, ring)
            }
        }
    }

    /** "Make your own mix": the sliders sign, the words and a yellow +, no box round it (12 December 2026). */
    @Composable
    private fun MakeCard(onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Make your own mix", onClick = onClick).padding(horizontal = 8.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.EQUALISER, 34.dp, K.Accent, 1.8f)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words("Make your own mix", 16, bold = true)
                Ui.Words("Layer any of " + Relax.sounds.size + " sounds, each as loud as you like, left or right", 12, K.Soft, lines = 2)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.PLUS, 28.dp, K.Accent, 2.6f)
            }
        }
    }

    /** What is playing, play/pause, and the time left on its timer. */
    @Composable
    private fun NowCard(part: String) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
        Row(Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueHero(look) }).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Ui.Words("PLAYING NOW", 11, K.KueBlue, bold = true)
                Ui.Words(Playing.title, 17, bold = true)
                Ui.Words(timerWords(part, now), 13, K.Soft)
            }
            Box(
                Modifier.size(56.dp).clip(CircleShape).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() },
                contentAlignment = Alignment.Center,
            ) { Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 36.dp, K.Accent) }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Stop") { Meditate.stop(); Playing.sleepIn(0); Playing.stopAll() },
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, K.Ink, 2f) }
        }
    }

    private fun timerWords(part: String, now: Long): String {
        val end = if (Meditate.endsAt > 0) Meditate.endsAt else Playing.sleepAt
        if (end <= 0) return "No timer: plays until you stop it"
        val left = ((end - now) / 1000).coerceAtLeast(0)
        val clock = String.format("%d:%02d", left / 60, left % 60)
        return when {
            Meditate.endsAt > 0 -> "$clock left · bell at the end"
            part == "focus" -> "$clock of focus left"
            else -> "Fades out in $clock"
        }
    }

    /** The player's buttons while a sound plays: play/pause and the timer. */
    @Composable
    fun Controls() {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Box(
                Modifier.size(80.dp).clip(CircleShape).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() },
                contentAlignment = Alignment.Center,
            ) { Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 48.dp, K.Accent) }
            Ui.Words(timerWords("relax", now), 14, K.KueBlue)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in listOf(15, 30, 45, 60, 90, 0)) KueSettings.SubChip(if (m == 0) "No timer" else "$m min", false, look) { Meditate.stop(); Playing.sleepIn(m) }
            }
        }
    }
}

/** The meditation timer: a bell to begin, bells along the way if chosen, a bell to end, then the sound fades. */
object Meditate {
    var endsAt by mutableStateOf(0L)
        private set
    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private var pool: android.media.SoundPool? = null
    private var bell = 0
    private lateinit var app: android.content.Context

    fun init(context: android.content.Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
    }

    private fun ring() {
        val p = pool ?: android.media.SoundPool.Builder().setMaxStreams(2)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .build().also { pool = it }
        if (bell == 0) {
            bell = p.load(Relax.bell().path, 1)
            // The bell as loud as the rest: the volume inside KueSounds put on it too.
            p.setOnLoadCompleteListener { sp, id, ok -> if (ok == 0) FineVolume.current().let { g -> sp.play(id, g, g, 1, 0, 1f) } }
        } else FineVolume.current().let { g -> p.play(bell, g, g, 1, 0, 1f) }
    }

    fun start(minutes: Int, every: Int) {
        stop()
        if (!::app.isInitialized) return
        Playing.sleepIn(0)
        endsAt = System.currentTimeMillis() + minutes * 60_000L
        ring()
        if (every > 0) {
            var t = every
            while (t < minutes) { clock.postDelayed({ ring() }, t * 60_000L); t += every }
        }
        clock.postDelayed({ ring(); endsAt = 0; Playing.sleepIn(1) }, minutes * 60_000L)
    }

    fun stop() {
        clock.removeCallbacksAndMessages(null)
        endsAt = 0
    }
}
