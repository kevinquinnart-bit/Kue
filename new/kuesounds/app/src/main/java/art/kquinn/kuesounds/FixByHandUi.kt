// v2026.12.28
package art.kquinn.kuesounds

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueSettings.field
import coil3.compose.AsyncImage
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey

/**
 * Fix it by hand: for every song or album the fixing couldn't finish, the same page, in the order they'd do it
 * themselves. 1. Listen: Shazam is asked at up to four places in the song. 2. Look it up: Apple and Deezer searched in
 * the app (name, album, year, cover in one tap), plus the web, web pictures and Spotify. 3. Every detail in the file,
 * each one changeable, and anything else in it that can be taken out. Then Save into the file. For an album the details
 * shared by its songs (album, album artist, year, kind of music, cover) go into every song.
 */
object FixByHandUi {
    private val albumKeys =
        listOf(FieldKey.ALBUM, FieldKey.ALBUM_ARTIST, FieldKey.YEAR, FieldKey.GENRE, FieldKey.RECORD_LABEL)

    /** True while the page is open: a picture or link shared to KueSounds from the browser comes here. */
    private var openCount by mutableStateOf(0)
    val isOpen: Boolean
        get() = openCount > 0

    /** Any page that takes a picture shared from the browser (Fix it by hand, Choose the cover) says it is open. */
    fun opened() {
        openCount++
    }

    fun closed() {
        openCount--
    }

    var sharedPicture by mutableStateOf<Uri?>(null)
    var sharedLink by mutableStateOf<String?>(null)

    /** Any picture as a JPEG no bigger than 1200 across, which every kind of music file takes. Off the main thread. */
    fun asJpeg(bytes: ByteArray): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1200) sample *= 2
        val bmp =
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        bmp.recycle()
        out.toByteArray()
    }
        .getOrNull()

    /**
     * Fix it by hand as its own pop-up: the editor under the one Kue header; saved, it shows the final check, then
     * closes.
     */
    @Composable
    fun Page(songs: List<Track>, albumTitle: String?, why: String, onClose: () -> Unit) {
        val scroll = rememberScrollState()
        var finalCheck by remember { mutableStateOf(false) }
        if (finalCheck)
            ReviewUi.FinalCheck(songs.first(), songs.size, onChangeAgain = { finalCheck = false }) {
                finalCheck = false
                onClose()
            }
        Ui.Over("Edit", onClose, form = true, gap = 0.dp) { close ->
            Editor(songs, albumTitle, why, scroll, onSaved = { finalCheck = true }, onClose = close)
        }
    }

    /**
     * Everything for putting one song (or album) right, in one page: the cover, its sound, the web, and every detail in
     * the file, with Save at the foot. [suggest] is put in to start with (Check one at a time's answer), shown as
     * changes to keep or alter before saving; [extra] goes under Save (Check one at a time's "right as it is" and "not
     * now").
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun ColumnScope.Editor(
        songs: List<Track>,
        albumTitle: String?,
        why: String,
        scroll: ScrollState,
        suggest: Covers.Lookup? = null,
        note: String = "",
        extra: (@Composable () -> Unit)? = null,
        onSaved: () -> Unit,
        onClose: () -> Unit,
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val first = songs.first()
        val isAlbum = albumTitle != null
        var opened by remember { mutableStateOf<Track?>(null) }
        opened?.let { t -> Page(listOf(t), null, Scanner.data.fixProblems[t.id].orEmpty()) { opened = null } }

        // What is in the file now (read from the Drive once), and as changed here.
        var read by remember { mutableStateOf<Tagger.All?>(null) }
        var readProblem by remember { mutableStateOf("") }
        val was = remember { mutableStateMapOf<FieldKey, String>() }
        val now = remember { mutableStateMapOf<FieldKey, String>() }
        val removed = remember { mutableStateMapOf<String, Boolean>() }
        var cover by remember { mutableStateOf<ByteArray?>(null) }
        var editing by remember { mutableStateOf<FieldKey?>(null) }
        var saving by remember { mutableStateOf(false) }
        var savedTick by remember { mutableStateOf(false) }
        var saying by remember { mutableStateOf("") }
        var fixed by remember { mutableStateOf(false) }
        var heard by remember { mutableStateOf<Covers.Lookup?>(null) }
        var listening by remember { mutableStateOf("") }
        var heardSaying by remember { mutableStateOf("") }
        var pictureMenu by remember { mutableStateOf(false) }
        var pictureSaying by remember { mutableStateOf("") }

        var pageOpen by remember { mutableStateOf(true) }
        DisposableEffect(first.id) {
            openCount++
            onDispose {
                pageOpen = false
                openCount--
                Fixer.dropCopy(context.applicationContext, first)
            }
        }
        LaunchedEffect(first.id) {
            val got = withContext(Dispatchers.IO) { runCatching { Fixer.readFile(context.applicationContext, first) } }
            got.onSuccess { all ->
                    read = all
                    val keys = if (isAlbum) albumKeys else Tagger.named.map { it.first }
                    for (k in keys) {
                        was[k] = all.known[k].orEmpty()
                        now[k] = all.known[k].orEmpty()
                    }
                }
                .onFailure {
                    readProblem =
                        "The file couldn't be read from your Drive: " + (it.message ?: it.javaClass.simpleName)
                }
        }

        // A picture chosen any way: made a JPEG, shown at the top, written in when saved.
        val takePicture = { b: ByteArray?, from: String ->
            scope.launch {
                val jpeg = withContext(Dispatchers.Default) { b?.let { asJpeg(it) } }
                if (jpeg != null) {
                    cover = jpeg
                    fixed = false
                    pictureSaying = "New cover from $from. It goes into the file when you save."
                    scope.launch { scroll.animateScrollTo(0) }
                } else pictureSaying = "That picture couldn't be used. Try another."
            }
            Unit
        }
        // Shared from the browser while this page is open (Share on a picture or a page in Chrome, then KueSounds).
        LaunchedEffect(sharedPicture) {
            val uri = sharedPicture ?: return@LaunchedEffect
            sharedPicture = null
            // On its own, as clearing the line above starts this over.
            scope.launch {
                takePicture(
                    withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    },
                    "what you shared",
                )
            }
        }
        LaunchedEffect(sharedLink) {
            val link = sharedLink ?: return@LaunchedEffect
            sharedLink = null
            pictureSaying = "Fetching the picture from the link…"
            scope.launch {
                takePicture(withContext(Dispatchers.IO) { Covers.pictureFromLink(link) }, "the link you shared")
            }
        }

        // The album a find put in, so Search the web leaves it out unless it is changed by hand.
        var foundAlbum by remember { mutableStateOf<String?>(null) }
        var foundArtist by remember { mutableStateOf<String?>(null) }
        // A find (by sound or by search) put into the table and as the cover; nothing is written until Save.
        val use: (Covers.Lookup) -> Unit = { f ->
            if (!f.coverOnly && f.album.isNotBlank()) foundAlbum = f.album
            if (!f.coverOnly && f.artist.isNotBlank()) foundArtist = f.artist
            if (!f.coverOnly) {
                // A different record: the old one's year and place on it don't carry over. Left empty when the find
                // doesn't know them; nothing is lost until Save.
                val moved =
                    f.album.isNotBlank() &&
                        !Covers.same(
                            Library.withoutRemaster(f.album),
                            Library.withoutRemaster(now[FieldKey.ALBUM].orEmpty()),
                        )
                // A song settled by hand keeps what the find doesn't know.
                if (moved && !songs.all { it.settled }) {
                    if (f.year.isBlank()) now[FieldKey.YEAR] = ""
                    if (!isAlbum) {
                        if (f.trackNo <= 0) {
                            now[FieldKey.TRACK] = ""
                            now[FieldKey.TRACK_TOTAL] = ""
                        }
                        if (f.discNo <= 0) {
                            now[FieldKey.DISC_NO] = ""
                            now[FieldKey.DISC_TOTAL] = ""
                        }
                    }
                }
                if (!isAlbum) {
                    // Never "(Remastered)" in a name.
                    if (f.title.isNotBlank()) now[FieldKey.TITLE] = Library.withoutRemaster(f.title)
                    // A fuller credit already there stays.
                    if (f.artist.isNotBlank() && !fuller(now[FieldKey.ARTIST].orEmpty(), f.artist))
                        now[FieldKey.ARTIST] = f.artist
                    if (f.trackNo > 0) now[FieldKey.TRACK] = f.trackNo.toString()
                    if (f.trackTotal > 0) now[FieldKey.TRACK_TOTAL] = f.trackTotal.toString()
                    if (f.discNo > 0) now[FieldKey.DISC_NO] = f.discNo.toString()
                }
                if (f.album.isNotBlank())
                    now[FieldKey.ALBUM] = Library.withoutSingleMark(Library.withoutRemaster(f.album))
                if (f.albumArtist.isNotBlank() && !fuller(now[FieldKey.ALBUM_ARTIST].orEmpty(), f.albumArtist))
                    now[FieldKey.ALBUM_ARTIST] = f.albumArtist
                if (f.year.isNotBlank()) now[FieldKey.YEAR] = f.year
                // As its short family, the way files now hold genres ("Singer/Songwriter" is Folk, or the artist's own
                // folk).
                if (f.genre.isNotBlank())
                    now[FieldKey.GENRE] =
                        Library.familyFor(f.genre, now[FieldKey.ARTIST].orEmpty().ifBlank { f.artist }, Scanner.data)
                // The composer, when the file doesn't name one yet.
                if (f.composer.isNotBlank() && now[FieldKey.COMPOSER].isNullOrBlank())
                    now[FieldKey.COMPOSER] = f.composer
                fixed = false
            }
            if (f.big.isNotBlank()) {
                pictureSaying = "Fetching its cover…"
                scope.launch { takePicture(withContext(Dispatchers.IO) { Covers.download(f.big) }, f.from) }
            }
        }

        val changes = now.filter { (k, v) -> v.trim() != was[k].orEmpty() }
        val changed = changes.isNotEmpty() || removed.any { it.value } || cover != null
        val keyboard = LocalSoftwareKeyboardController.current
        val save = {
            keyboard?.hide()
            editing = null
            saving = true
            saying = ""
            val go = {
                // Saved in the app's own scope, so closing the page never stops a save halfway.
                Fixer.saves.launch {
                    val said =
                        withContext(Dispatchers.IO) {
                            Fixer.saveByHand(
                                context.applicationContext,
                                songs,
                                changes.mapValues { (k, v) ->
                                    if (k == FieldKey.DISC_NO || k == FieldKey.DISC_TOTAL) Library.discNumber(v)
                                    else v.trim()
                                },
                                removed.filter { it.value }.keys,
                                cover,
                            )
                        }
                    // Only a full save counts: "Saved into 0 of 1 files" keeps the changes on screen.
                    if (said.startsWith("Saved into the file") || said.startsWith("Saved into all")) {
                        changes.forEach { (k, v) ->
                            was[k] = Normalizer.normalize(v.trim(), Normalizer.Form.NFC)
                            now[k] = was[k].orEmpty()
                        }
                        removed.clear()
                        cover = null
                        editing = null
                        fixed = true
                        // Saved: the button draws its tick, then straight on to the final check of the file itself.
                        if (pageOpen) {
                            savedTick = true
                            delay(750)
                            if (pageOpen) onSaved()
                            savedTick = false
                        }
                    }
                    saying = said
                    saving = false
                    if (!pageOpen)
                        Toast.makeText(
                                context.applicationContext,
                                said,
                                Toast.LENGTH_LONG,
                            )
                            .show()
                }
                Unit
            }
            if (Google.canEdit) go() else Fixer.askPermission { go() }
        }

        // A suggestion (Check one at a time) is put in as soon as the file has been read, to keep or change. Keyed on
        // the suggestion too: the page opens before the suggestion arrives, and when the file was read first the
        // suggestion was never put in.
        var suggested by remember { mutableStateOf(false) }
        LaunchedEffect(read != null, suggest) {
            if (read != null && suggest != null && !suggested) {
                suggested = true
                use(suggest)
                pictureSaying =
                    if (suggest.big.isNotBlank()) "The cover from " + suggest.from + ". Tap it to choose another."
                    else ""
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The names as they are now in the file, not as they were when the list was made.
            val title =
                if (isAlbum) was[FieldKey.ALBUM].orEmpty().ifBlank { albumTitle.orEmpty() }
                else was[FieldKey.TITLE].orEmpty().ifBlank { first.title }
            val who =
                if (isAlbum) was[FieldKey.ALBUM_ARTIST].orEmpty().ifBlank { first.albumArtist.ifBlank { first.artist } }
                else was[FieldKey.ARTIST].orEmpty().ifBlank { first.artist }
            // "No cover found anywhere" goes once a picture shows, picked here or already in the file.
            val coverShown =
                cover != null ||
                    read?.picture != null ||
                    (Scanner.artForTrack(Scanner.data.tracks.firstOrNull { it.id == first.id } ?: first)
                        ?: Scanner.singleArtFor(first)) != null
            if (why.isNotBlank() && !fixed && !(why.startsWith("No cover") && coverShown))
                Ui.Words(why, 15, K.Accent, centre = true, modifier = Modifier.fillMaxWidth())
            if (note.isNotBlank()) Ui.Words(note, 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth())

            // The cover: as it is, or the one chosen here. Tap or hold it for the ways to change it.
            if (pictureMenu)
                PictureMenu(
                    words =
                        listOf(
                                was[FieldKey.ARTIST].orEmpty().ifBlank { first.artist },
                                if (isAlbum) albumTitle.orEmpty()
                                else was[FieldKey.ALBUM].orEmpty().ifBlank { first.album },
                            )
                            .filter { it.isNotBlank() && it != Library.UNKNOWN_ARTIST }
                            .joinToString(" "),
                    onPicture = { b, from ->
                        pictureMenu = false
                        takePicture(b, from)
                    },
                ) {
                    pictureMenu = false
                }
            Box(
                Modifier.fillMaxWidth().combinedClickable(
                    onClickLabel = "Change the cover",
                    onLongClick = { pictureMenu = true },
                ) {
                    pictureMenu = true
                },
                contentAlignment = Alignment.Center,
            ) {
                val shape = RoundedCornerShape(16.dp)
                // A band of light passes over a new cover the moment it is put in.
                Box(
                    Modifier.size(240.dp)
                        .clip(shape)
                        .background(K.Panel)
                        .then(if (cover != null) Modifier.border(3.dp, K.Accent, shape) else Modifier)
                        .then(with(Motion) { Modifier.shine(cover?.let { System.identityHashCode(it) }) })
                ) {
                    val m = Modifier.fillMaxSize()
                    when {
                        cover != null ->
                            AsyncImage(
                                model = cover,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = m,
                            )
                        // The picture saved in the file itself.
                        read?.picture != null ->
                            AsyncImage(
                                model = read?.picture,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = m,
                            )
                        // No picture: the disc sits in the middle of the part above the play bar, not of the whole box,
                        // where the bar hid its lower half.
                        else -> {
                            val art =
                                Scanner.artForTrack(Scanner.data.tracks.firstOrNull { it.id == first.id } ?: first)
                                    ?: Scanner.singleArtFor(first)
                            Ui.Cover(
                                art,
                                if (art == null) m.padding(bottom = 48.dp) else m,
                                corner = 16.dp,
                                glyphSize = 64.dp,
                            )
                        }
                    }
                    // The song's player on its picture, not a bar at the foot.
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f))
                    ) {
                        ReviewUi.Hear(first)
                    }
                    // A pencil on the cover says it can be changed, in place of a line of words under it.
                    Box(
                        Modifier.align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(KueSettings.Icons.EDIT, 17.dp, Color.White, 2f)
                    }
                }
            }
            if (pictureSaying.isNotEmpty())
                Ui.Words(pictureSaying, 13, K.Accent, centre = true, modifier = Modifier.fillMaxWidth())
            // Its name and who it is by under the cover, as on every page with one.
            Column(Modifier.fillMaxWidth()) {
                Ui.Words(title, 20, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                Ui.Words(who, 13, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
            }

            // In groups, as every menu: numbered headings, Delete between two of them, and lines on their own edges
            // before.
            Grouped.Group("Find Its Details", KueSettings.Icons.SEARCH) {
                Grouped.Line(
                    if (listening.isNotEmpty()) "Listening…" else "Name it by its sound",
                    KueSettings.Icons.MIC,
                ) {
                    if (listening.isNotEmpty()) return@Line
                    listening = "Listening…"
                    heard = null
                    heardSaying = ""
                    scope.launch {
                        val got =
                            withContext(Dispatchers.IO) {
                                runCatching { SoundMatch.identifyAnywhere(first) { listening = it } }
                            }
                        val f = got.getOrNull()?.firstOrNull()
                        // Classical: the composer, the work's name on a long file, the album's own cover (Classical).
                        val look = f?.let { s ->
                            listening = "Finding where it first came out…"
                            withContext(Dispatchers.IO) {
                                Covers.firstRelease(
                                    Classical.withAlbumCover(
                                        Classical.adjust(
                                            Covers.Lookup(
                                                s.title,
                                                s.artist,
                                                s.albums.firstOrNull().orEmpty(),
                                                s.artist,
                                                s.year.take(4),
                                                0,
                                                0,
                                                s.genre,
                                                s.cover.orEmpty(),
                                                s.cover.orEmpty(),
                                                s.from,
                                            ),
                                            first,
                                        )
                                    ),
                                    first.title,
                                )
                            }
                        }
                        listening = ""
                        when {
                            look != null -> heard = look
                            got.isFailure ->
                                heardSaying =
                                    "Listening didn't work: " + (got.exceptionOrNull()?.message ?: "no answer")
                            else ->
                                heardSaying =
                                    "Shazam didn't know it at any of the four places it listened. Look it up below."
                        }
                    }
                }
                if (listening.isNotEmpty()) Busy(listening)
                // Said as it is: Shazam's answer, or AcoustID's when Shazam didn't know it.
                heard?.let { f ->
                    Found(f, f.from + " says") {
                        use(f)
                        heard = null
                        pictureSaying =
                            "Put in from " +
                                f.from +
                                ". Check below, then Save." +
                                if (f.big.isBlank()) " " + f.from + " gives no picture: tap the cover for one." else ""
                    }
                }
                if (heardSaying.isNotEmpty()) Ui.Words(heardSaying, 15, K.Accent)
                WebLine(
                    // What the table says now, so a search follows what was put in by hand. An album a find suggested
                    // is not put in the question: the file's own album is used in its place. The question is which
                    // album, so it names no album, neither one a find suggested (Celebration) nor the one in the file
                    // (The Farewell Album: the album being checked). Only an album typed in by hand on this page goes
                    // in. The artist is the file's, unless typed in by hand.
                    start =
                        run {
                            val nowAlbum = now[FieldKey.ALBUM].orEmpty()
                            val typedAlbum =
                                nowAlbum.takeIf { it != was[FieldKey.ALBUM].orEmpty() && it != foundAlbum }.orEmpty()
                            val nowArtist = now[FieldKey.ARTIST].orEmpty()
                            val artist =
                                (if (foundArtist != null && nowArtist == foundArtist) was[FieldKey.ARTIST].orEmpty()
                                    else nowArtist)
                                    .ifBlank { first.artist }
                            if (isAlbum)
                                Library.webSearchWords(
                                    now[FieldKey.ALBUM_ARTIST].orEmpty().ifBlank { artist },
                                    typedAlbum
                                        .ifBlank { was[FieldKey.ALBUM].orEmpty() }
                                        .ifBlank { albumTitle.orEmpty() },
                                    "",
                                )
                            else
                                Library.webSearchWords(
                                    artist,
                                    was[FieldKey.TITLE].orEmpty().ifBlank { first.title },
                                    typedAlbum,
                                )
                        }
                )
            }

            // The cover's own ways in, together.
            Grouped.Group("Cover", KueSettings.Icons.DISC) {
                Grouped.Line("Covers found for it", KueSettings.Icons.PHOTO) { pictureMenu = true }
                PictureLines(takePicture)
            }

            // Delete it, after hearing it. The same red ask as the song's menu; once gone from the Drive this page
            // closes.
            var deleting by remember { mutableStateOf(false) }
            Grouped.Group("File Management", MoreIcons.FOLDER) {
                Grouped.Line(
                    if (isAlbum) "Delete all " + songs.size + " files" else "Delete the file",
                    KueSettings.Icons.BIN,
                    danger = true,
                ) {
                    deleting = true
                }
            }
            if (deleting)
                Ui.DeleteFiles(songs, if (isAlbum) albumTitle else first.title) {
                    deleting = false
                    if (songs.none { s -> Scanner.data.tracks.any { it.id == s.id } }) onClose()
                }

            // 3. Every detail in the file.
            Grouped.Group(
                if (isAlbum) "In the Files, All " + songs.size + " Songs" else "In the File",
                KueSettings.Icons.INFO,
            ) {
                val all = read
                when {
                    readProblem.isNotEmpty() -> Ui.Words(readProblem, 15, K.Accent)
                    all == null -> Busy("Reading the file…")
                    else -> {
                        // The sound's true quality, read from inside the file.
                        if (!isAlbum)
                            Tagger.qualitySaid(all)
                                .takeIf { it.isNotEmpty() }
                                ?.let { q ->
                                    // The first line of the same table, on the same edges as the rest.
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Ui.Words("Sound quality", 13, K.Soft, modifier = Modifier.width(LABEL))
                                        Ui.Words(
                                            q,
                                            15,
                                            if (all.lossless || all.kbps >= Library.LOW_KBPS) K.Ink
                                            else KueSettings.Warn,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                        val keys =
                            if (isAlbum) albumKeys
                            // Every detail a file can hold, always.
                            else Tagger.named.map { it.first }
                        Column(Modifier.fillMaxWidth()) {
                            for (k in keys) {
                                val label = Tagger.named.first { it.first == k }.second
                                val v = now[k].orEmpty()
                                // The genre flagged with the short one KueSounds suggests, never put in by itself.
                                val suggest =
                                    if (k != FieldKey.GENRE || Library.isFamily(v)) ""
                                    else
                                        (if (v.isNotBlank())
                                            Library.familyFor(
                                                    v,
                                                    now[FieldKey.ARTIST].orEmpty().ifBlank { first.artist },
                                                    Scanner.data,
                                                )
                                                .takeIf { it != Library.OTHER }
                                        else null) ?: Library.suggestedGenre(first, Scanner.data)
                                if (editing == k) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Ui.Words(label, 13, K.Soft)
                                        // What was in it when opened, so the choices narrow only once typing starts.
                                        val opened = remember(k) { v }
                                        Field(v) {
                                            now[k] = it
                                            fixed = false
                                        }
                                        if (k == FieldKey.GENRE) {
                                            Ui.Words("Tap one, or type your own", 13, K.Soft)
                                            GenrePills(suggest, if (v == opened) "" else v) {
                                                now[k] = it
                                                fixed = false
                                                editing = null
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClickLabel = "Change $label") { editing = k }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Ui.Words(label, 13, K.Soft, modifier = Modifier.width(LABEL))
                                        Ui.Words(
                                            v.ifBlank { "Not set" }
                                                .let {
                                                    if (k == FieldKey.LYRICS && it.length > 120)
                                                        it.take(120) + " (and more)"
                                                    else it
                                                },
                                            15,
                                            if (v.trim() != was[k].orEmpty()) K.Accent
                                            else if (v.isBlank()) K.Soft else K.Ink,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        )
                                        KueSettings.Icon(KueSettings.Icons.EDIT, 16.dp, K.Soft, 2f)
                                    }
                                    if (suggest.isNotBlank())
                                        Row(
                                            Modifier.fillMaxWidth().padding(start = LABEL, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Ui.Words("Suggested", 13, K.Soft)
                                            Spacer(Modifier.width(8.dp))
                                            Pill(suggest, lit = true) {
                                                now[k] = suggest
                                                fixed = false
                                            }
                                        }
                                }
                            }
                        }
                        // Anything else the file holds, by its own code (encoder, ratings, old tags): each can be taken
                        // out.
                        if (!isAlbum && all.other.isNotEmpty()) {
                            Ui.Words(
                                "Also in the file",
                                13,
                                K.Accent,
                                bold = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                            Column(Modifier.fillMaxWidth()) {
                                for ((id, text) in all.other.distinctBy { it.first }) {
                                    val out = removed[id] == true
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Ui.Words(plainName(id), 13, K.Soft)
                                            Ui.Words(
                                                if (out) "Taken out when you save" else text.take(200),
                                                15,
                                                if (out) K.Accent else K.Ink,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Ui.Button(
                                            if (out) "Keep" else "Take out",
                                            main = false,
                                            modifier = Modifier.height(44.dp),
                                        ) {
                                            removed[id] = !out
                                            fixed = false
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (isAlbum)
                Grouped.Group("Its Songs", KueSettings.Icons.MUSIC) {
                    for (t in songs.sortedWith(compareBy({ it.discNo }, { it.trackNo }, { it.title }))) Grouped.Line(
                        t.title,
                        KueSettings.Icons.EDIT,
                        below = t.artist + " · " + t.fileName,
                    ) {
                        opened = t
                    }
                }
        }
        // The foot of the page, always there: Save and Undo once, what saving is doing, and a small player for the song
        // instead of a big Play button.
        Column(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Save and Undo always. Save with nothing changed keeps the file as it is, never asks about it again, and
            // goes on to the check.
            if (!saving && !savedTick)
                SaveRow(
                    isAlbum,
                    songs.size,
                    canUndo = changed || cover != null,
                    onSave = {
                        if (changed) save()
                        else {
                            keyboard?.hide()
                            editing = null
                            Fixer.leaveAsItIs(songs)
                            fixed = true
                            saying = "Kept as it is."
                            onSaved()
                        }
                    },
                ) {
                    was.forEach { (k, v) -> now[k] = v }
                    removed.clear()
                    cover = null
                    editing = null
                    pictureSaying = ""
                }
            // The Save button closes up round bouncing dots while it saves, then draws a tick (library no. 60).
            if (saving || savedTick)
                Motion.SavingButton(
                    if (isAlbum) "Saving into " + songs.size + " files…" else "Saving into the file…",
                    done = savedTick,
                )
            if (saying.isNotEmpty() && !fixed && !saving) Ui.Words(saying, 15, K.Accent)
            extra?.invoke()
        }
    }

    /**
     * The ways to change the cover, in a pop-up: pictures found for it (shops and Wikipedia, tap one), a picture file
     * on the phone, or a link.
     */
    @Composable
    private fun PictureMenu(words: String, onPicture: (ByteArray?, String) -> Unit, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var found by remember { mutableStateOf<List<Covers.Lookup>?>(null) }
        var fetching by remember { mutableStateOf(false) }
        LaunchedEffect(words) {
            found =
                withContext(Dispatchers.IO) {
                    runCatching {
                            (Covers.lookUp(words, false) + Covers.lookUp(words, true))
                                .filter { it.big.isNotBlank() }
                                .distinctBy { it.big }
                                .take(24)
                        }
                        .getOrDefault(emptyList())
                }
        }
        val fromFile =
            androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    onPicture(
                        withContext(Dispatchers.IO) {
                            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                                .getOrNull()
                        },
                        "the file",
                    )
                }
            }
        Ui.Over("Change the cover", onClose) { close ->
            Grouped.Group("Your Own", KueSettings.Icons.PHOTO) {
                Grouped.Line("Picture file", KueSettings.Icons.PHONE, below = "On your phone") {
                    fromFile.launch(arrayOf("image/*"))
                }
                Grouped.Line("Picture link", KueSettings.Icons.OPEN, below = "The one you copied") {
                    val clip =
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                            ?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                            .orEmpty()
                    if (!clip.contains("http"))
                        Toast.makeText(
                                context,
                                "Copy the link to the picture or its page first.",
                                Toast.LENGTH_LONG,
                            )
                            .show()
                    else {
                        fetching = true
                        scope.launch {
                            val b = withContext(Dispatchers.IO) { Covers.pictureFromLink(clip) }
                            fetching = false
                            if (b == null)
                                Toast.makeText(
                                        context,
                                        Covers.linkTrouble.ifBlank { "No picture came from that link." },
                                        Toast.LENGTH_LONG,
                                    )
                                    .show()
                            else onPicture(b, "the link")
                        }
                    }
                }
            }
            if (fetching) Busy("Fetching the picture…")
            KueSettings.GroupLabel("Found for it", Ui.look)
            val list = found
            when {
                list == null -> Busy("Looking in Apple Music, Deezer and Discogs…")
                list.isEmpty() -> Ui.Words("None found. Upload a picture file or a link above.", 13, K.Soft)
                else ->
                    LazyVerticalGrid(
                        GridCells.Adaptive(104.dp),
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(list.size) { i ->
                            val c = list[i]
                            Column(
                                Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                                    if (fetching) return@clickable
                                    fetching = true
                                    scope.launch {
                                        val b = withContext(Dispatchers.IO) { Covers.download(c.big) }
                                        fetching = false
                                        onPicture(b, c.from)
                                    }
                                },
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Motion.Picture(
                                    c.small,
                                    Modifier.fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(K.Panel),
                                )
                                Ui.Words(c.album.ifBlank { c.title }, 12, bold = true)
                                Ui.Words(c.artist.take(60) + " · " + c.from, 12, K.Soft)
                            }
                        }
                    }
            }
        }
    }

    /** Save and Undo, at the top and at the foot of the page. */
    @Composable
    private fun SaveRow(isAlbum: Boolean, count: Int, canUndo: Boolean, onSave: () -> Unit, onUndo: () -> Unit) {
        FootButtons {
            Ui.Button(
                if (isAlbum) "Save into all $count" else "Save into the file",
                icon = KueSettings.Icons.TICK,
                onClick = onSave,
            )
            // Puts every box and the cover back as they were when this page opened; nothing in the file is touched.
            // Only there once something has been changed.
            if (canUndo) Ui.Button("Undo changes", main = false, onClick = onUndo)
        }
    }

    @Composable
    private fun Busy(text: String) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Three dots bouncing in turn, the motion library's "thinking".
            Motion.ThinkingDots()
            Ui.Words(text, 15, K.Accent, modifier = Modifier.weight(1f))
        }
    }

    /** The labels' column in the table of details. */
    private val LABEL = 124.dp

    /** A find with its cover and what it says, and Use. */
    @Composable
    private fun Found(f: Covers.Lookup, heading: String?, onUse: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .nowMark(heading != null)
                .clickable(onClickLabel = "Use this", onClick = onUse)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Motion.Picture(
                f.small.ifBlank { null },
                Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(K.Panel),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (heading != null) Ui.Words(heading, 12, K.Accent, bold = true)
                Ui.Words(f.title.ifBlank { f.album }, 15, bold = true)
                Ui.Words(f.artist, 13)
                Ui.Words(
                    listOf(
                            if (f.title.isNotBlank()) f.album else "",
                            f.year,
                            f.from,
                            if (f.coverOnly) "picture only" else "",
                        )
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    12,
                    K.Soft,
                )
            }
            Spacer(Modifier.width(8.dp))
            Ui.Words("Use", 15, K.Accent, bold = true)
        }
    }

    /** The web searched for the song's artist and name ([words]), in the browser. */
    @Composable
    private fun WebLine(start: String) {
        val context = LocalContext.current
        // With "album and year", so the answer at the top is the song's album and when it came out.
        Grouped.Line("Search the web", KueSettings.Icons.WEB) {
            runCatching {
                context.startActivity(
                    Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.google.com/search?q=" + Uri.encode(start)),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    /** A cover of your own: a picture file on the phone, or a link to one. */
    @Composable
    private fun PictureLines(onPicture: (ByteArray?, String) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var link by remember { mutableStateOf<String?>(null) }
        var linkBusy by remember { mutableStateOf(false) }
        var linkSaying by remember { mutableStateOf("") }
        // Any picture file on the phone (Downloads, Files, Photos), not just the photo gallery.
        val fromFile =
            androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    onPicture(
                        withContext(Dispatchers.IO) {
                            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                                .getOrNull()
                        },
                        "the file",
                    )
                }
            }
        Grouped.Line("Picture file", KueSettings.Icons.PHONE, below = "On your phone") {
            fromFile.launch(arrayOf("image/*"))
        }
        Grouped.Line(
            "Picture link",
            KueSettings.Icons.OPEN,
            below = "Or share a picture from your browser to KueSounds",
        ) {
            val clip =
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(context)
                    ?.toString()
                    .orEmpty()
            link = if (clip.contains("http")) clip.trim() else ""
        }
        link?.let { l ->
            Ui.Words("Paste the link to a picture, or to a page with it (Wikipedia, a shop):", 13, K.Soft)
            // The box shakes when its link gives nothing.
            var linkShakes by remember { mutableStateOf(0) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).then(with(Motion) { Modifier.shake(linkShakes) })) {
                    Field(l) {
                        link = it
                        linkSaying = ""
                    }
                }
                Ui.Button("Use", modifier = Modifier.height(52.dp)) {
                    if (linkBusy) return@Button
                    val got = l
                    linkBusy = true
                    linkSaying = ""
                    scope.launch {
                        val b = withContext(Dispatchers.IO) { Covers.pictureFromLink(got) }
                        linkBusy = false
                        if (b == null) {
                            linkSaying = Covers.linkTrouble.ifBlank { "No picture came from that link." }
                            linkShakes++
                        } else {
                            link = null
                            onPicture(b, "the link")
                        }
                    }
                }
            }
        }
        // Said here, by the link, not only by the cover at the top of the page, so a link that gives nothing isn't
        // silent.
        if (linkBusy) Busy("Fetching the picture…")
        if (linkSaying.isNotEmpty()) Ui.Words(linkSaying, 15, K.Accent)
    }

    /** True when [have] is a longer credit that starts with [found] ("The Fureys & Davey Arthur" over "The Fureys"). */
    internal fun fuller(have: String, found: String): Boolean {
        val h = Library.sortName(have)
        val f = Library.sortName(found)
        return f.isNotEmpty() && h.length > f.length && h.startsWith(f)
    }

    /** The 18 short genres to tap, the suggested one first and lit. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun GenrePills(suggest: String, typed: String, onPick: (String) -> Unit) {
        // Narrowed to the ones holding what is typed, as it is typed; any word of a choice can match ("folk" finds
        // Irish folk).
        val t = typed.trim()
        val all =
            (listOf(suggest).filter { it.isNotBlank() } + Library.FAMILIES).distinct().filter { g ->
                t.isEmpty() || g.contains(t, ignoreCase = true)
            }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (g in all) Pill(g, lit = g == suggest) { onPick(g) }
        }
    }

    @Composable
    private fun Pill(text: String, lit: Boolean, onClick: () -> Unit) {
        Box(
            // Words, no pill round them: the suggested one yellow.
            Modifier.clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Use $text", onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Ui.Words(text, 15, if (lit) K.Accent else K.Ink, bold = lit)
        }
    }

    @Composable
    private fun Field(value: String, onChange: (String) -> Unit) {
        Box(
            Modifier.field(Ui.look),
            contentAlignment = Alignment.CenterStart,
        ) {
            KueUpdate.Typing(value)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                textStyle =
                    TextStyle(
                        color = K.Ink,
                        fontSize = TextUnit(16f, TextUnitType.Sp),
                        fontFamily = K.Poppins,
                    ),
                cursorBrush = SolidColor(K.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    /** What a file's own code for a detail means, in plain words. */
    fun plainName(id: String): String =
        when (id.uppercase().substringBefore(':')) {
            "TSSE",
            "ENCODER",
            "©TOO",
            "ENCODING" -> "The program that made the file"
            "TENC",
            "ENCODED-BY",
            "ENCODEDBY" -> "Who made the file"
            "TXXX" -> "Extra note" + id.substringAfter(':', "").let { if (it.isNotBlank()) " (" + it + ")" else "" }
            "PRIV" -> "Private data from another program"
            "TCOP",
            "COPYRIGHT",
            "CPRT" -> "Copyright"
            "WXXX",
            "WOAR",
            "WOAF",
            "WCOM",
            "URL" -> "Web address"
            "TMED" -> "Where it came from (CD, record)"
            "TFLT" -> "Kind of sound file"
            "POPM",
            "RATING" -> "Star rating from another player"
            "PCNT" -> "Play count from another player"
            "TPUB",
            "ORGANIZATION",
            "LABEL" -> "Publisher"
            "TSRC",
            "ISRC" -> "ISRC code"
            "MCDI" -> "CD it was copied from"
            "UFID" -> "Code from a music catalogue"
            "TDRC",
            "TYER",
            "DATE" -> "Date"
            "TDAT",
            "TIME",
            "TRDA" -> "Date recorded"
            "TOAL" -> "First album"
            "TOPE" -> "First artist"
            "TSOP",
            "TSOA",
            "TSOT",
            "TSO2",
            "ARTISTSORT",
            "ALBUMSORT",
            "TITLESORT" -> "Name for sorting"
            "ITUNNORM",
            "COMM" -> "Comment"
            "----" -> "Note from iTunes"
            else -> "Other detail"
        } + " · " + id
}
