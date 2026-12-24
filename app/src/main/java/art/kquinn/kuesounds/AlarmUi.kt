// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The Wake-up music page: on or off, the time, the days, what to wake to, and how slowly it rises. */
object AlarmUi {
    private val look
        get() = Ui.look

    @Composable
    fun Page(back: () -> Unit) {
        val ctx = LocalContext.current
        Alarm.init(ctx)
        var s by remember { mutableStateOf(Alarm.read(ctx)) }
        val save = { n: Alarm.Plan ->
            s = n
            Alarm.write(ctx, n)
        }
        val next = Alarm.next(s)
        Column(Modifier.fillMaxSize()) {
            Front.SectionTop(
                MoreIcons.ALARM,
                "Wake-up music",
                if (!s.on) "Off" else "Next: " + SimpleDateFormat("EEEE HH:mm", Locale.UK).format(Date(next)),
                back,
            )
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                KueSettings.Toggle(
                    "Wake me with music",
                    "Starts quiet and rises. With no internet, birdsong plays instead, so it never stays silent.",
                    s.on,
                    look,
                ) {
                    save(Alarm.Plan(it, s.hour, s.minute, s.days, s.what, s.fade))
                }
                if (s.on && !Alarm.canRing(ctx))
                    Front.LinkRow(
                        MoreIcons.ALARM,
                        "Let KueSounds set alarms",
                        "Android asks once. Without it the alarm can't go off on time.",
                        tint = K.Accent,
                    ) {
                        if (Build.VERSION.SDK_INT >= 31)
                            runCatching {
                                ctx.startActivity(
                                    Intent(
                                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            Uri.parse("package:" + ctx.packageName),
                                        )
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                    }
                // The time: big, with buttons either side of the hour and minutes.
                Row(
                    Modifier.fillMaxWidth()
                        .then(with(KueSettings) { Modifier.kueHero(look) })
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Stepper(
                        String.format("%02d", s.hour),
                        "hour",
                        { save(Alarm.Plan(s.on, (s.hour + 23) % 24, s.minute, s.days, s.what, s.fade)) },
                    ) {
                        save(Alarm.Plan(s.on, (s.hour + 1) % 24, s.minute, s.days, s.what, s.fade))
                    }
                    Ui.Words(":", 40, bold = true, modifier = Modifier.padding(horizontal = 8.dp))
                    Stepper(
                        String.format("%02d", s.minute),
                        "minutes",
                        { save(Alarm.Plan(s.on, s.hour, (s.minute + 55) % 60, s.days, s.what, s.fade)) },
                    ) {
                        save(Alarm.Plan(s.on, s.hour, (s.minute + 5) % 60, s.days, s.what, s.fade))
                    }
                }
                KueSettings.GroupLabel("Days", look)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((i, d) in Alarm.dayNames.withIndex()) {
                        val on = s.days and (1 shl i) != 0
                        KueSettings.SubChip(d.take(2), on, look, Modifier.weight(1f), tight = true) {
                            save(Alarm.Plan(s.on, s.hour, s.minute, s.days xor (1 shl i), s.what, s.fade))
                        }
                    }
                }
                Ui.Words(
                    Alarm.daysWords(s.days) + if (s.days == 0) ": goes off once, then turns itself off" else "",
                    13,
                    K.Soft,
                )
                KueSettings.GroupLabel("Wake to", look)
                val lists = remember { Playlists.all() }
                val options = Alarm.choices + lists.map { ("playlist:" + it.id) to ("Playlist: " + it.name) }
                for ((key, name) in options) Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = name) {
                            save(Alarm.Plan(s.on, s.hour, s.minute, s.days, key, s.fade))
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(18.dp)
                            .clip(CircleShape)
                            .border(2.dp, if (s.what == key) K.KueBlue else K.Soft.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (s.what == key) Box(Modifier.size(9.dp).clip(CircleShape).background(K.KueBlue))
                    }
                    Spacer(Modifier.width(12.dp))
                    Ui.Words(name, 15, if (s.what == key) K.Ink else K.Soft, bold = s.what == key)
                }
                KueSettings.GroupLabel("Rises over", look)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (f in listOf(15, 30, 60, 120, 300)) KueSettings.SubChip(
                        if (f < 60) "$f s" else (f / 60).toString() + " min",
                        s.fade == f,
                        look,
                    ) {
                        save(Alarm.Plan(s.on, s.hour, s.minute, s.days, s.what, f))
                    }
                }
                Ui.Button("Try it now", main = false, modifier = Modifier.fillMaxWidth(), icon = MoreIcons.ALARM) {
                    Alarm.ring(ctx)
                }
                Ui.Words(
                    "The phone's music volume is raised to half if it is lower, and put back when you tap Stop.",
                    12,
                    K.Soft,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    @Composable
    private fun Stepper(value: String, what: String, down: () -> Unit, up: () -> Unit) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Later $what", onClick = up),
                contentAlignment = Alignment.Center,
            ) {
                Ui.Words("+", 24, bold = true)
            }
            Ui.Words(value, 56, bold = true)
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Earlier $what", onClick = down),
                contentAlignment = Alignment.Center,
            ) {
                Ui.Words("−", 24, bold = true)
            }
        }
    }
}

/**
 * Car mode: big buttons you can hit without looking, the screen kept on, a microphone to say what to play, and the
 * quickest ways in to your music, books and podcasts. With Android Auto, the car's own screen shows KueSounds' library
 * too, now with Books.
 */
object CarUi {
    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        val view = LocalView.current
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        var heard by remember { mutableStateOf("") }
        val say =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                val words = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
                if (words.isNotBlank()) heard = Voice.play(words)
            }
        Column(Modifier.fillMaxSize().background(K.Back)) {
            // The one Kue page header, the voice button on its right.
            Ui.PageTop("Car mode", "", back) {
                Box(
                    Modifier.size(KueSettings.TITLE_ROW).clip(RoundedCornerShape(12.dp)).clickable(
                        onClickLabel = "Say what to play"
                    ) {
                        runCatching {
                            say.launch(
                                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                    .putExtra(
                                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                    )
                                    .putExtra(
                                        RecognizerIntent.EXTRA_PROMPT,
                                        "Say a song, artist, album, playlist or book",
                                    )
                            )
                        }
                            .onFailure { heard = "This phone has no speech service." }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Icon(KueSettings.Icons.MIC, 24.dp, K.Accent, 2.2f)
                }
            }
            Column(
                Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (heard.isNotEmpty()) Ui.Words(heard, 15, K.KueBlue)
                // What is playing, large.
                Row(
                    Modifier.fillMaxWidth()
                        .then(with(KueSettings) { Modifier.kueHero(Ui.look) })
                        .clickable { go(Screen.NowPlaying) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
                        contentAlignment = Alignment.Center,
                    ) {
                        val art = Playing.cover
                        if (art != null)
                            AsyncImage(
                                model = art,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        else KueSettings.Icon(MoreIcons.CAR, 44.dp, K.Soft, 2f)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Ui.Words(Playing.title.ifEmpty { "Nothing playing" }, 20, bold = true)
                        Ui.Words(Playing.artist, 17, K.Soft)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Big(if (Playing.isBook || Playing.isPodcast) "Back 30 seconds" else "Previous", 92.dp) {
                        if (Playing.isBook || Playing.isPodcast) Ui.Words("−30", 24, bold = true)
                        else Sign(Glyph.PREVIOUS, 40.dp, K.Ink)
                    }
                    Box(
                        // Big enough to hit while driving, with no circle filled in.
                        Modifier.size(120.dp).clip(CircleShape).clickable(
                            onClickLabel = if (Playing.isPlaying) "Pause" else "Play"
                        ) {
                            Playing.toggle()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 80.dp, K.Accent)
                    }
                    Big(if (Playing.isBook || Playing.isPodcast) "On 30 seconds" else "Next", 92.dp) {
                        if (Playing.isBook || Playing.isPodcast) Ui.Words("+30", 24, bold = true)
                        else Sign(Glyph.NEXT, 40.dp, K.Ink)
                    }
                }
                val favs = Sync.favouriteIds()
                val songs = Scanner.view.songs
                val book = Books.inProgress().firstOrNull { it.audio }
                val episodes = Podcasts.inProgress()
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile("Favourites", KueSettings.Icons.STAR, Modifier.weight(1f)) {
                        songs
                            .filter { it.id in favs }
                            .ifEmpty { songs }
                            .let { if (it.isNotEmpty()) Playing.play(it, 0, shuffled = true) }
                    }
                    Tile("Shuffle all", KueSettings.Icons.MUSIC, Modifier.weight(1f)) {
                        if (songs.isNotEmpty()) Playing.play(songs, 0, shuffled = true)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(
                        if (book != null) "Carry on: " + book.title else "Books",
                        MoreIcons.BOOK,
                        Modifier.weight(1f),
                    ) {
                        if (book != null) Playing.playBook(book) else go(Screen.Books)
                    }
                    Tile(
                        if (episodes.isNotEmpty()) "Carry on podcast" else "Podcasts",
                        KueSettings.Icons.PODCAST,
                        Modifier.weight(1f),
                    ) {
                        if (episodes.isNotEmpty()) Playing.playEpisodes(episodes, 0) else go(Screen.Home)
                    }
                }
                Ui.Words(
                    "With Android Auto, KueSounds' music, playlists and books are on the car's own screen too.",
                    13,
                    K.Soft,
                )
            }
        }
    }

    @Composable
    private fun Big(label: String, size: Dp, content: @Composable () -> Unit) {
        Box(
            Modifier.size(size).clip(CircleShape).clickable(onClickLabel = label) {
                when {
                    label.startsWith("Back") -> Playing.skip(-30_000)
                    label.startsWith("On") -> Playing.skip(30_000)
                    label == "Previous" -> Playing.previous()
                    else -> Playing.next()
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }

    @Composable
    private fun Tile(name: String, icon: String, modifier: Modifier, onClick: () -> Unit) {
        // The icon above the name, both in the middle, so a long name has the whole width and isn't broken mid-word.
        Column(
            modifier
                .height(96.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = name, onClick = onClick)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            KueSettings.Icon(icon, 28.dp, K.Accent, SongIcons.lineFor(icon, 2.2f))
            Spacer(Modifier.height(6.dp))
            Ui.Words(name, 15, bold = true, centre = true)
        }
    }
}

/**
 * "Play …" by voice: from KueSounds' microphone, its home-screen shortcut, car mode, or "Hey Google, play … on
 * KueSounds". A playlist, a book, "song by artist", "artist song", an artist, an album or a song, the closest match
 * first.
 */
object Voice {
    /** Plays what was said once the music is read in and the player is ready (from Google or the shortcut). */
    fun playWhenReady(context: Context, said: String, done: (String) -> Unit) {
        val app = context.applicationContext
        val clock = Handler(Looper.getMainLooper())
        val start = System.currentTimeMillis()
        Playing.whenReady(app) {
            val check =
                object : Runnable {
                    override fun run() {
                        if (Scanner.view.songs.isNotEmpty() || System.currentTimeMillis() - start > 20_000)
                            done(play(said))
                        else clock.postDelayed(this, 300)
                    }
                }
            clock.post(check)
        }
    }

    fun play(said: String): String {
        var words =
            said
                .trim()
                .replace(Regex("^(please\\s+)?(play|put on|listen to)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+(on|in|with)\\s+(kue ?sounds|q ?sounds|cue ?sounds)$", RegexOption.IGNORE_CASE), "")
                .trim()
        val view = Scanner.view
        val songs = view.songs
        // Nothing said: carry on, or shuffle the favourites.
        if (words.isEmpty() || words.equals("music", true) || words.equals("some music", true)) {
            if (Playing.active) {
                if (!Playing.isPlaying) Playing.toggle()
                return "Carrying on"
            }
            val favs = Sync.favouriteIds()
            val list = songs.filter { it.id in favs }.ifEmpty { songs }
            if (list.isNotEmpty()) {
                Playing.play(list, 0, shuffled = true)
                return "Shuffling your favourites"
            }
            return "No music found yet"
        }
        if (words.equals("my favourites", true) || words.equals("favourites", true)) {
            val favs = Sync.favouriteIds()
            val list = songs.filter { it.id in favs }
            if (list.isNotEmpty()) {
                Playing.play(list, 0, shuffled = true)
                return "Shuffling your favourites"
            }
        }
        words = words.removePrefix("the playlist ").removePrefix("my playlist ").removeSuffix(" playlist")
        val c = Catalogue.compact(words)
        if (c.isEmpty()) return ""
        Playlists.all()
            .firstOrNull { Catalogue.compact(it.name) == c }
            ?.let { list ->
                val byId = songs.associateBy { it.id }
                val tracks = list.ids.mapNotNull { byId[it] }
                if (tracks.isNotEmpty()) {
                    Playing.play(tracks, 0)
                    return "Playing your playlist " + list.name
                }
            }
        Books.books
            .firstOrNull {
                it.audio &&
                    Catalogue.compact(it.title).let { t ->
                        t.isNotEmpty() && (t == c || t.contains(c) && c.length >= 5)
                    }
            }
            ?.let {
                Playing.playBook(it)
                return "Carrying on with " + it.title
            }
        val same = { a: String, b: String -> Catalogue.compact(a) == Catalogue.compact(b) }
        fun songOf(artist: Artist, title: String): Track? {
            val all = artist.albums.flatMap { it.tracks }
            return all.firstOrNull { same(Library.withoutBrackets(it.title), title) }
                ?: all.firstOrNull { Catalogue.compact(it.title).startsWith(Catalogue.compact(title)) }
        }
        fun playSong(t: Track, artist: Artist): String {
            val rest = artist.albums.flatMap { it.tracks }.filter { it.id != t.id }.shuffled()
            Playing.play(listOf(t) + rest, 0)
            return "Playing " + t.title + " by " + t.artist
        }
        // "One by U2".
        val by = Regex("^(.+?)\\s+by\\s+(.+)$", RegexOption.IGNORE_CASE).find(words)
        if (by != null) {
            val (title, who) = by.destructured
            view.artists
                .firstOrNull { same(it.name, who) }
                ?.let { a ->
                    songOf(a, title)?.let {
                        return playSong(it, a)
                    }
                }
        }
        // "U2 One" or "One U2": an artist's name at the start or the end, a song of theirs in the rest.
        for (a in view.artists.sortedByDescending { Catalogue.compact(it.name).length }) {
            val an = Catalogue.compact(a.name)
            if (an.length < 2 || an == c) continue
            if (c.startsWith(an) || c.endsWith(an)) {
                val rest =
                    words
                        .lowercase()
                        .let { w ->
                            val n = a.name.lowercase()
                            when {
                                w.startsWith(n) -> w.removePrefix(n)
                                w.endsWith(n) -> w.removeSuffix(n)
                                else -> ""
                            }
                        }
                        .trim(' ', ',', '-')
                if (rest.isNotEmpty())
                    songOf(a, rest)?.let {
                        return playSong(it, a)
                    }
            }
        }
        view.artists
            .firstOrNull { Catalogue.compact(it.name) == c }
            ?.let { a ->
                val all = a.albums.flatMap { it.tracks }
                if (all.isNotEmpty()) {
                    Playing.play(all, 0, shuffled = true)
                    return "Playing " + a.name
                }
            }
        view.albums
            .firstOrNull { Catalogue.compact(it.title) == c }
            ?.let { al ->
                Playing.play(al.tracks, 0)
                return "Playing the album " + al.title
            }
        songs
            .firstOrNull { Catalogue.compact(Library.withoutBrackets(it.title)) == c }
            ?.let { t ->
                Playing.play(listOf(t) + songs.filter { it.artist == t.artist && it.id != t.id }.shuffled(), 0)
                return "Playing " + t.title + " by " + t.artist
            }
        val r = Library.search(words, songs, view.albums, view.artists)
        r.songs.firstOrNull()?.let { t ->
            Playing.play(r.songs, 0)
            return "Playing " + t.title + " by " + t.artist
        }
        r.albums.firstOrNull()?.let { al ->
            Playing.play(al.tracks, 0)
            return "Playing the album " + al.title
        }
        r.artists.firstOrNull()?.let { a ->
            Playing.play(a.albums.flatMap { it.tracks }, 0, shuffled = true)
            return "Playing " + a.name
        }
        return "Nothing found for \"" + said + "\""
    }

    /** Android's speech screen, asking what to play. */
    fun askIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song, artist, album, playlist or book")
}
