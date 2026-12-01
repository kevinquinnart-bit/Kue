package art.kquinn.kuesounds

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
        var mixer by rememberSaveable { mutableStateOf(false) }
        val levels = remember { mutableStateMapOf<String, Float>() }
        val play = { name: String, below: String, parts: Map<String, Float> ->
            making = name
            scope.launch {
                val f = withContext(Dispatchers.Default) { Relax.fileFor(parts) }
                making = ""
                Playing.playRelax(f, parts.keys.sorted().joinToString("+"), name, p.title + " · " + below)
                when {
                    part == "meditate" -> Meditate.start(minutes, bellsEvery)
                    minutes > 0 -> Playing.sleepIn(minutes)
                    else -> Playing.sleepIn(0)
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Spacer(Modifier.height(6.dp)); Front.SectionTop(p.icon, p.title, p.line, back) }
            // What is playing now, with its timer.
            if (Playing.isRelax) item { NowCard(part) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KueSettings.GroupLabel(p.timerName, look)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in p.minutes) KueSettings.SubChip(if (m == 0) "Keep playing" else if (m >= 60 && m % 60 == 0) (m / 60).toString() + " hour" + (if (m > 60) "s" else "") else "$m min", minutes == m, look) {
                            minutes = m
                            if (Playing.isRelax && part != "meditate") Playing.sleepIn(m)
                        }
                    }
                    if (part == "meditate") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Ui.Words("Bells", 14, K.Soft, modifier = Modifier.padding(top = 8.dp))
                        for (b in listOf(0, 1, 2, 5)) KueSettings.SubChip(if (b == 0) "Start and end" else "Every $b min", bellsEvery == b, look) { bellsEvery = b }
                    }
                }
            }
            item { KueSettings.GroupLabel(if (part == "meditate") "Sound while you sit" else "Sounds", look) }
            for (m in p.mixes) item(key = "mix:" + m.name) { MixRow(m, making == m.name) { play(m.name, m.below, m.parts) } }
            if (own.isNotEmpty()) {
                item { KueSettings.GroupLabel("Your mixes", look) }
                for (m in own) item(key = "own:" + m.name) {
                    MixRow(m, making == m.name, onForget = { Relax.forgetMix(m.name); own = Relax.ownMixes() }) { play(m.name, m.below, m.parts) }
                }
            }
            item {
                Front.LinkRow(KueSettings.Icons.EQUALISER, if (mixer) "Hide the mixer" else "Make your own mix", "Any of 17 sounds, each as loud as you like") { mixer = !mixer }
            }
            if (mixer) {
                for (s in Relax.sounds) item(key = "slider:" + s.key) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Panel).padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(s.icon, 20.dp, if ((levels[s.key] ?: 0f) > 0f) K.KueBlue else K.Soft, 2f)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.width(110.dp)) {
                            Ui.Words(s.name, 13, bold = true)
                            if (s.note.isNotEmpty()) Ui.Words(s.note, 10, K.Soft, lines = 2)
                        }
                        Slider(
                            value = levels[s.key] ?: 0f, onValueChange = { levels[s.key] = it }, modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(thumbColor = K.KueBlue, activeTrackColor = K.KueBlue, inactiveTrackColor = K.Raised),
                        )
                    }
                }
                item {
                    var name by remember { mutableStateOf("") }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val chosen = levels.filterValues { it > 0.01f }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Ui.Button(if (making == "My mix") "Making it…" else "Play this mix", modifier = Modifier.weight(1f), glyph = Glyph.PLAY) {
                                if (chosen.isNotEmpty()) play(name.ifBlank { "My mix" }, chosen.keys.mapNotNull { Relax.sound(it)?.name }.joinToString(" · "), chosen)
                            }
                        }
                        Front.Field(name, "Name it to keep it", { name = it }) {
                            if (chosen.isNotEmpty() && name.isNotBlank()) { Relax.saveMix(name.trim(), chosen); own = Relax.ownMixes(); name = "" }
                        }
                        Ui.Words("Type a name, then the arrow, to keep this mix under Your mixes.", 12, K.Soft, lines = 2)
                    }
                }
            }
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
                Front.LinkRow(KueSettings.Icons.MIC, "Guided meditations", "Free meditation podcasts") { go(Screen.PodcastFind) }
            }
            if (part == "sleep") item {
                Front.LinkRow(MoreIcons.BOOK, "A book to fall asleep to", "Audiobooks stop at the end of a chapter with the sleep timer") { go(Screen.Books) }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    @Composable
    private fun MixRow(m: Relax.Mix, making: Boolean, onForget: (() -> Unit)? = null, onPlay: () -> Unit) {
        val now = Playing.isRelax && Playing.title == m.name
        Row(
            Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(look, 16.dp) })
                .then(if (now) Modifier.border(1.dp, K.KueBlue.copy(alpha = 0.7f), RoundedCornerShape(16.dp)) else Modifier)
                .clickable(onClickLabel = "Play " + m.name, onClick = onPlay).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(m.icon, 26.dp, if (now) K.KueBlue else K.Accent, 2f)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(m.name, 16, bold = true)
                Ui.Words(m.below, 12, K.Soft)
            }
            if (onForget != null) Box(Modifier.size(36.dp).clickable(onClickLabel = "Forget this mix", onClick = onForget), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.BIN, 18.dp, K.Soft, 2f)
            }
            if (making) CircularProgressIndicator(color = K.KueBlue, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else if (now && Playing.isPlaying) Ui.Words("Playing", 12, K.KueBlue, bold = true)
            else Sign(Glyph.PLAY, 22.dp, K.Ink)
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
                Modifier.size(56.dp).clip(CircleShape).background(K.Accent).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() },
                contentAlignment = Alignment.Center,
            ) { Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 26.dp, K.Page) }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(K.Panel).clickable(onClickLabel = "Stop") { Meditate.stop(); Playing.sleepIn(0); Playing.stopAll() },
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
                Modifier.size(80.dp).clip(CircleShape).background(K.Accent).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() },
                contentAlignment = Alignment.Center,
            ) { Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 34.dp, K.Page) }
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
            p.setOnLoadCompleteListener { sp, id, ok -> if (ok == 0) sp.play(id, 1f, 1f, 1, 0, 1f) }
        } else p.play(bell, 1f, 1f, 1, 0, 1f)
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
