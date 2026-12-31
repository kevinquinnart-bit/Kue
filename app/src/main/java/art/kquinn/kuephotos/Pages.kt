// v2026.12.31.4
package art.kquinn.kuephotos

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephotos.KueMotion.glides
import art.kquinn.kuephotos.KueSettings.field
import art.kquinn.kuephotos.KueSettings.surface
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pages of KuePhotos. */
object Pages {
    /** Every photo and video, newest first, with On this day at the top. */
    @Composable
    fun Photos(
        access: Access,
        onAllowAll: () -> Unit,
        onHome: () -> Unit,
        onSettings: () -> Unit,
        onOpen: (List<Shot>, Int) -> Unit,
    ) {
        val shots =
            remember(Media.all, Prefs.videosInPhotos) {
                if (Prefs.videosInPhotos) Media.all else Media.all.filter { !it.video }
            }
        val memories = remember(Media.all) { Media.onThisDay() }
        val lines = (if (access == Access.SOME) 1 else 0) + (if (memories.isNotEmpty()) 1 else 0)
        ShotsPage(
            shots,
            header = {
                Column {
                    TopBar(onHome, onSettings)
                    // A newer KuePhotos: under the title, as KueSounds shows it.
                    UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
                }
            },
            onOpen = onOpen,
            empty = "No photos or videos on this phone yet.",
            topCount = lines,
            top = {
                if (access == Access.SOME)
                    item(key = "some", span = { GridItemSpan(maxLineSpan) }) {
                        // Android 14 on: only some photos were allowed.
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .surface(K.look, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Words("Showing only the photos you picked.", 13, K.Soft, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(10.dp))
                            Button("Allow all", main = true, onClick = onAllowAll)
                        }
                    }
                if (memories.isNotEmpty())
                    item(key = "memories", span = { GridItemSpan(maxLineSpan) }) { OnThisDay(memories, onOpen) }
            },
        )
    }

    /** On this day: a card for each earlier year with photos taken on today's date. */
    @Composable
    private fun OnThisDay(memories: List<Pair<Int, List<Shot>>>, onOpen: (List<Shot>, Int) -> Unit) {
        val context = LocalContext.current
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
            KueSettings.GroupLabel("On this day", K.look, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for ((years, shots) in memories) {
                    Box(
                        Modifier.width(140.dp).aspectRatio(0.78f).surface(K.look).clickable(
                            role = Role.Button,
                            onClickLabel = Dates.yearsAgo(years),
                        ) {
                            onOpen(shots, 0)
                        }
                    ) {
                        AsyncImage(
                            model =
                                remember(shots.first().id) {
                                    ImageRequest.Builder(context).data(shots.first().uri).size(480).build()
                                },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier.fillMaxSize()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                        )
                        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                            Words(Dates.yearsAgo(years), 15, Color.White, bold = true)
                            Words(
                                shots.size.toString() + if (shots.size == 1) " photo" else " photos",
                                12,
                                KueSettings.Dark.soft,
                            )
                        }
                    }
                }
            }
        }
    }

    /** Favourites: the hearts. */
    @Composable
    fun Favourites(onHome: () -> Unit, onSettings: () -> Unit, onOpen: (List<Shot>, Int) -> Unit) {
        val shots = remember(Media.all) { Media.favourites() }
        ShotsPage(
            shots,
            header = { TopBar(onHome, onSettings) },
            onOpen = onOpen,
            empty =
                if (Build.VERSION.SDK_INT >= 30) "No favourites yet. Tap the heart on a photo to add it."
                else "Favourites need Android 11 or later.",
        )
    }

    /** Albums: the phone's own folders, plus Videos, Screenshots and the bin. */
    @Composable
    fun Albums(onHome: () -> Unit, onSettings: () -> Unit, onOpen: (Screen) -> Unit) {
        val videos = remember(Media.all) { Media.videos() }
        val screens = remember(Media.all) { Media.screenshots() }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome, onSettings)
            if (Media.loading && Media.albumList.isEmpty()) Working("Reading your albums")
            LazyVerticalGrid(
                GridCells.Fixed(2),
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "label-made", span = { GridItemSpan(maxLineSpan) }) {
                    KueSettings.GroupLabel("Made for you", K.look)
                }
                if (videos.isNotEmpty())
                    item(key = "videos") {
                        AlbumTile("Videos", videos.size, videos.first(), KueSettings.Icons.VIDEO) {
                            onOpen(Screen.Album("Videos", "videos"))
                        }
                    }
                if (screens.isNotEmpty())
                    item(key = "screens") {
                        AlbumTile("Screenshots", screens.size, screens.first(), PhotoIcons.SCREEN) {
                            onOpen(Screen.Album("Screenshots", "screenshots"))
                        }
                    }
                item(key = "places") {
                    val places = remember(Seen.all, Media.all) { Seen.places() }
                    AlbumTile(
                        "Places",
                        places.size,
                        places.firstOrNull()?.second?.firstOrNull(),
                        PhotoIcons.PIN,
                        when (places.size) {
                            0 -> "Where they were taken"
                            1 -> "1 place"
                            else -> places.size.toString() + " places"
                        },
                    ) {
                        onOpen(Screen.Places)
                    }
                }
                item(key = "locked") {
                    AlbumTile("Locked", 0, null, PhotoIcons.LOCK, "Opens with your fingerprint") {
                        onOpen(Screen.Locked)
                    }
                }
                item(key = "archive") {
                    val first = Archive.kept.firstOrNull()
                    val cover = first?.let { k -> Media.all.firstOrNull { Archive.key(it) == k.key } }
                    AlbumTile("Archive", Archive.kept.size, cover, KueSettings.Icons.BACKUP) { onOpen(Screen.Archive) }
                }
                item(key = "bringin") {
                    AlbumTile("Bring photos in", 0, null, KueSettings.Icons.PLUS, "Shutterfly, zips, folders") {
                        onOpen(Screen.BringIn)
                    }
                }
                item(key = "copies") {
                    val n = Tidy.copies.sumOf { it.size - 1 }
                    AlbumTile(
                        "Copies",
                        n,
                        null,
                        KueSettings.Icons.VIEW_COVERS,
                        if (Tidy.looked) (if (n == 0) "None found" else "$n to delete") else "Find and delete",
                    ) {
                        onOpen(Screen.Copies)
                    }
                }
                if (Build.VERSION.SDK_INT >= 30)
                    item(key = "bin") {
                        AlbumTile("Bin", Media.trash.size, Media.trash.firstOrNull(), KueSettings.Icons.BIN) {
                            onOpen(Screen.Bin)
                        }
                    }
                item(key = "label-phone", span = { GridItemSpan(maxLineSpan) }) {
                    KueSettings.GroupLabel("On this phone", K.look)
                }
                items(Media.albumList, key = { "a" + it.id }) { a ->
                    AlbumTile(
                        a.name,
                        a.count,
                        a.cover,
                        if (a.name.equals("Camera", true)) PhotoIcons.CAMERA else null,
                    ) {
                        onOpen(Screen.Album(a.name, a.id))
                    }
                }
            }
        }
    }

    /** An album: its cover, square, its name and how many. */
    @Composable
    private fun AlbumTile(
        name: String,
        count: Int,
        cover: Shot?,
        icon: String?,
        line: String? = null,
        onClick: () -> Unit,
    ) {
        val context = LocalContext.current
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = name, onClick = onClick)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).surface(K.look)) {
                if (cover != null)
                    AsyncImage(
                        model = remember(cover.id) { ImageRequest.Builder(context).data(cover.uri).size(480).build() },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        KueSettings.Icon(icon ?: PhotoIcons.PICTURES, 40.dp, K.Soft)
                    }
                if (icon != null && cover != null) {
                    Box(
                        Modifier.align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(32.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x99000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(icon, 18.dp, Color.White)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Words(name, 15, bold = true)
            Words(line ?: (count.toString() + if (count == 1) " item" else " items"), 13, K.Soft)
        }
    }

    /** One album's photos. */
    @Composable
    fun Album(album: Screen.Album, onBack: () -> Unit, onOpen: (List<Shot>, Int) -> Unit) {
        val shots =
            remember(Media.all, album.key) {
                when {
                    album.key == "videos" -> Media.videos()
                    album.key == "screenshots" -> Media.screenshots()
                    album.key.startsWith("place:") ->
                        Seen.places().firstOrNull { it.first == album.key.drop(6) }?.second.orEmpty()
                    else -> Media.inAlbum(album.key)
                }
            }
        ShotsPage(
            shots,
            header = { Title(album.title, onBack) { Words(shots.size.toString(), 13, K.Soft) } },
            onOpen = onOpen,
            empty = "Nothing in " + album.title + " now.",
        )
    }

    /** The bin: what was deleted, kept 30 days. Pick to put back or delete for good. */
    @Composable
    fun Bin(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var chosen by remember { mutableStateOf(setOf<Long>()) }
        var after by remember { mutableStateOf("") }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                if (r.resultCode == Activity.RESULT_OK) {
                    Media.told = after
                    chosen = emptySet()
                }
                scope.launch { Media.load(context) }
            }
        val shots = Media.trash
        val picked = shots.filter { it.id in chosen }
        Column(Modifier.fillMaxSize()) {
            Title("Bin", onBack) {
                if (shots.isNotEmpty())
                    Words(
                        if (chosen.size == shots.size) "Pick none" else "Pick all",
                        15,
                        K.Accent,
                        bold = true,
                        modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    chosen = if (chosen.size == shots.size) emptySet() else shots.map { it.id }.toSet()
                                }
                                .padding(8.dp),
                    )
            }
            Words(
                "Deleted photos stay here for 30 days, then go for good.",
                13,
                K.Soft,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            if (picked.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        "Put back " + picked.size,
                        main = true,
                        icon = PhotoIcons.RESTORE,
                        modifier = Modifier.weight(1f),
                    ) {
                        after = picked.size.toString() + " put back"
                        Media.binRequest(context, picked, false)?.let {
                            ask.launch(IntentSenderRequest.Builder(it).build())
                        }
                    }
                    Button("Delete for good", icon = KueSettings.Icons.BIN, modifier = Modifier.weight(1f)) {
                        after = picked.size.toString() + " deleted for good"
                        Media.deleteRequest(context, picked)?.let {
                            ask.launch(IntentSenderRequest.Builder(it).build())
                        }
                    }
                }
            }
            if (shots.isEmpty())
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Words("The bin is empty.", 15, K.Soft, centre = true)
                }
            else
                LazyVerticalGrid(
                    GridCells.Fixed(Prefs.columns),
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(shots, key = { it.id }) { s ->
                        Box(glides()) {
                            Thumb(
                                s,
                                s.id in chosen,
                                true,
                                onTap = { chosen = if (s.id in chosen) chosen - s.id else chosen + s.id },
                                onHold = { chosen = if (s.id in chosen) chosen - s.id else chosen + s.id },
                            )
                            val days = ((s.expires - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)
                            Box(
                                Modifier.align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x99000000))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Words(if (days == 0L) "Today" else "$days days", 12, Color.White)
                            }
                        }
                    }
                }
        }
    }

    /** Search: by name, album, folder, year, month or day ("2023", "March", "camera", "video"). */
    @Composable
    fun Search(onHome: () -> Unit, onSettings: () -> Unit, onOpen: (List<Shot>, Int) -> Unit) {
        var typed by rememberSaveable { mutableStateOf("") }
        var found by remember { mutableStateOf<List<Shot>>(emptyList()) }
        var looking by remember { mutableStateOf(false) }
        LaunchedEffect(typed, Media.all, Seen.all.size / 50) {
            looking = true
            found = withContext(Dispatchers.Default) { Media.search(typed) }
            looking = false
        }
        val years = remember(Media.all) { Media.years() }
        // What there is most of; not worked out again for every photo looked at.
        val some = Seen.all.size / 50
        val common = remember(some) { Seen.common() }
        val focus = remember { FocusRequester() }
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome, onSettings)
            Row(
                Modifier.padding(horizontal = 16.dp).field(K.look, KueSettings.FIELD_ROW),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (typed.isEmpty()) Words("Search your photos", 15, K.Soft)
                    BasicTextField(
                        typed,
                        { typed = it },
                        singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                        cursorBrush = SolidColor(K.Accent),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (typed.isNotEmpty()) KueSettings.Clear(K.look) { typed = "" }
            }
            Spacer(Modifier.height(10.dp))
            // Quick picks: the years there are photos from, and the kinds.
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (pick in listOf("Videos", "Favourites") + common + years.map { it.toString() }) {
                    KueSettings.SubChip(pick, typed.equals(pick, true), K.look) {
                        typed = if (typed.equals(pick, true)) "" else pick
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                typed.isBlank() ->
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Words(
                            if (!Seen.on) "Type a year, month, day, album or name."
                            else
                                "Type what's in it, words in it, a place, a year or a name: dog, receipt, York, March 2023." +
                                    if (Seen.left > 0) "\n\n%,d photos still to be looked at.".format(Seen.left) else "",
                            15,
                            K.Soft,
                            centre = true,
                        )
                    }
                looking && found.isEmpty() -> Working("Looking")
                found.isEmpty() ->
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Words("Nothing found for \"$typed\".", 15, K.Soft, centre = true)
                    }
                else -> {
                    Words(found.size.toString() + " found", 13, K.Soft, modifier = Modifier.padding(horizontal = 16.dp))
                    ShotGrid(
                        found,
                        emptySet(),
                        onTap = { onOpen(found, it) },
                        onHold = { onOpen(found, it) },
                        onPickDay = {},
                    )
                }
            }
        }
    }
}
