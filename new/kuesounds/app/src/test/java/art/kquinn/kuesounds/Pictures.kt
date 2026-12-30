// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.nio.ByteBuffer
import org.jaudiotagger.tag.FieldKey
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * What the picture tests share: a phone's screen with made-up songs, shows and a book on it, and the ways to open a
 * page, tap through it and keep its picture. Saved in app/build/outputs/roborazzi and kept as the download
 * kuesounds-screens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
abstract class Pictures {
    protected lateinit var c: Context

    /** The picture being made: those named "long…" fill the library with very long names. */
    @get:Rule val test = TestName()
    /** For pictures taken after a tap or two: the screen held by the test, so it can be tapped. */
    @get:Rule val compose = createComposeRule()

    protected val long
        get() = test.methodName.startsWith("long")

    /** A made-up cover: a soft two-colour fade, saved as a picture file. */
    protected fun cover(name: String, top: Int, bottom: Int): File {
        val f = File(c.filesDir, "picture-$name.png")
        if (f.exists()) return f
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, top, bottom, Shader.TileMode.CLAMP) }
        Canvas(b).drawRect(0f, 0f, 300f, 300f, p)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    protected fun song(n: Int, title: String, artist: String, album: String) =
        Track(
            id = "song$n",
            fileName = "$title.mp3",
            mime = "audio/mpeg",
            size = 5_000_000,
            folderId = null,
            modified = "2026-11-0${n}T10:00:00Z",
            title = title,
            artist = artist,
            album = album,
            albumArtist = artist,
            trackNo = n,
            discNo = 1,
            year = 2024,
            durationMs = 238_000,
            genre = "Pop",
            tagged = true,
            checked = true,
        )

    @Before
    fun setUp() {
        c = ApplicationProvider.getApplicationContext()
        // The drawing engine started here, on the test's own thread, before any part of the app starts work in the
        // background: started first from a background thread it can stop the whole run ("Class not found:
        // DoubleBuffer").
        // Copying pixels into a buffer makes the engine look up Java's buffer kinds now, on this thread, once for all.
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            copyPixelsToBuffer(ByteBuffer.allocateDirect(4))
            copyPixelsToBuffer(ByteBuffer.allocate(4))
            recycle()
        }
        // Pictures of the screens as they settle: the phone's "remove animations" setting, which KueSounds follows.
        android.provider.Settings.Global.putFloat(
            c.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        for (start in
            listOf<(Context) -> Unit>(
                { Google.init(it) },
                { Dav.init(it) },
                { Dbx.init(it) },
                { Odr.init(it) },
                { Sources.init(it) },
                { KueSettings.init(it) },
                { Scanner.init(it) },
                { Offline.init(it) },
                { Sync.init(it) },
                { Podcasts.init(it) },
                { Sound.init(it) },
                { Views.init(it) },
                { Lyrics.init(it) },
                { PlayPrefs.init(it) },
                { Smart.init(it) },
                { Books.init(it) },
                { Stats.init(it) },
                { Relax.init(it) },
                { Alarm.init(it) },
                { Meditate.init(it) },
            )) runCatching { start(c) }.onFailure { println("screens: a part didn't start: " + it) }
        runCatching { PlayPrefs.welcomed = true }
        runCatching { fill() }.onFailure { println("screens: the made-up library didn't go in: " + it) }
        // "big…" pictures: KueSounds' largest text on top of the phone's own larger text; the rest at the usual size.
        KueSettings.chooseTextStep(if (test.methodName.startsWith("big")) 4 else 2)
    }

    /** Made-up songs (some played lately), followed shows with episodes started, and a book half read. */
    protected fun fill() {
        val songs =
            if (long)
                listOf(
                    song(
                        1,
                        "The Night We Drove All the Way to the Sea and Back Again (Extended Remastered Version)",
                        "Florence Whitaker-Montgomery and the Midnight Orchestra of Lights",
                        "Everything We Never Said Out Loud: The Complete Recordings 1998–2024",
                    ),
                    song(
                        2,
                        "Somewhere Between the Last Train Home and the First Light of Morning",
                        "The Extraordinarily Long Band Name Collective",
                        "A Very Long Album Title That Goes On and On",
                    ),
                    song(3, "Paper Boats", "The Low Tides", "Harbour"),
                    song(
                        4,
                        "Golden Hour (Live at the Royal Albert Hall, London, 14 February 2019)",
                        "Mara Vale",
                        "Sunward",
                    ),
                    song(
                        5,
                        "Slow River",
                        "Florence Whitaker-Montgomery and the Midnight Orchestra of Lights",
                        "Everything We Never Said Out Loud: The Complete Recordings 1998–2024",
                    ),
                )
            else
                listOf(
                    song(1, "Midnight Horizons", "Northern Skies", "Midnight Horizons"),
                    song(2, "City Lights", "Urban Echoes", "After Hours"),
                    song(3, "Paper Boats", "The Low Tides", "Harbour"),
                    song(4, "Golden Hour", "Mara Vale", "Sunward"),
                    song(5, "Slow River", "Northern Skies", "Midnight Horizons"),
                )
        val colours =
            listOf(
                0xFF3B2A6B.toInt() to 0xFFE08A5B.toInt(),
                0xFF0F2A4A.toInt() to 0xFFE0B040.toInt(),
                0xFF1D4E5F.toInt() to 0xFF9AD0C2.toInt(),
                0xFF5A2D1A.toInt() to 0xFFF2C14E.toInt(),
            )
        val art = HashMap<String, String>()
        songs
            .distinctBy { it.album }
            .forEachIndexed { i, t ->
                val (a, b) = colours[i % colours.size]
                art[Library.albumKey(Library.albumArtistOf(t), t.album)] = cover("album$i", a, b).path
            }
        Scanner.dataForPictures(LibraryData(tracks = songs, art = art, scannedAt = System.currentTimeMillis()))
        songs.take(3).forEach { Smart.played(it.id) }
        val shows =
            if (long)
                listOf(
                    Podcasts.Show(
                        "feed1",
                        "The Extraordinarily Long-Running Conversation About Absolutely Everything Under the Sun",
                        "Philosophy · Society · Culture · History · Science · Ideas",
                        "file://" + cover("show1", 0xFF1B1F2A.toInt(), 0xFFE0A030.toInt()).path,
                        "",
                    ),
                    Podcasts.Show(
                        "feed2",
                        "Makers' Table: Stories From the People Who Build Things With Their Hands",
                        "Business · Making things",
                        "file://" + cover("show2", 0xFF0E5F73.toInt(), 0xFF7FD3E3.toInt()).path,
                        "",
                    ),
                    Podcasts.Show(
                        "feed3",
                        "Off The Record",
                        "News · Culture · Interviews",
                        "file://" + cover("show3", 0xFF253246.toInt(), 0xFF8FA3B8.toInt()).path,
                        "",
                    ),
                    Podcasts.Show(
                        "feed4",
                        "The Quiet Hour",
                        "Poems for every weekday",
                        "file://" + cover("show4", 0xFF2A1A0A.toInt(), 0xFFE0B040.toInt()).path,
                        "",
                    ),
                )
            else
                listOf(
                    Podcasts.Show(
                        "feed1",
                        "The Knowledge Gap",
                        "Philosophy · Society",
                        "file://" + cover("show1", 0xFF1B1F2A.toInt(), 0xFFE0A030.toInt()).path,
                        "",
                    ),
                    Podcasts.Show(
                        "feed2",
                        "Makers' Table",
                        "Business · Making things",
                        "file://" + cover("show2", 0xFF0E5F73.toInt(), 0xFF7FD3E3.toInt()).path,
                        "",
                    ),
                    Podcasts.Show(
                        "feed3",
                        "Off The Record",
                        "News · Culture · Interviews",
                        "file://" + cover("show3", 0xFF253246.toInt(), 0xFF8FA3B8.toInt()).path,
                        "",
                    ),
                    Podcasts.Show(
                        "feed4",
                        "The Quiet Hour",
                        "Poems for every weekday",
                        "file://" + cover("show4", 0xFF2A1A0A.toInt(), 0xFFE0B040.toInt()).path,
                        "",
                    ),
                )
        val now = System.currentTimeMillis()
        val eps =
            shows
                .mapIndexed { i, s ->
                    s.feed to
                        (0 until 4).map { k ->
                            Podcasts.Episode(
                                "ep$i$k",
                                s.feed,
                                "Episode ${40 - k}: " +
                                    (if (long)
                                        listOf(
                                            "The quiet we carry with us through every single ordinary day of our lives, and why it matters more than we think",
                                            "Starting again",
                                            "What the river knows",
                                            "Small hours",
                                        )[k]
                                    else
                                        listOf(
                                            "The quiet we carry",
                                            "Starting again",
                                            "What the river knows",
                                            "Small hours",
                                        )[k]),
                                "https://example.invalid/$i$k.mp3",
                                now - (k + i) * 86_400_000L,
                                1_870,
                                "A short talk about the small things we hold onto.",
                                "",
                                30_000_000,
                            )
                        }
                }
                .toMap()
        Podcasts.forPictures(shows, eps)
        Podcasts.keepPosition("ep30", 1_090_000, false)
        Books.put(
            Books.Book(
                id = "b1",
                title =
                    if (long)
                        "The Remarkable and Entirely True Adventures of Somebody Who Walked Across Three Continents"
                    else "The Turning Tide",
                author = if (long) "Alexandra Penhaligon-Whitmore and Bartholomew St John-Fairweather" else "L. Mercer",
                kind = "audio",
                src = "x",
                parts = listOf(Books.Part("Chapter 1", "x", 1_200_000), Books.Part("Chapter 2", "y", 1_300_000)),
                cover = cover("book1", 0xFF2B2D5C.toInt(), 0xFFE58C6A.toInt()).path,
                from = "Drive",
                added = now,
                looked = true,
                narrator = if (long) "Annabelle Reed-Hargreaves with a full cast" else "Ann Reed",
                series = if (long) "The Long Road Home Trilogy" else null,
                seriesNo = if (long) "2" else null,
            )
        )
        Books.keepListening("b1", 1, 400_000)
    }

    protected fun picture(name: String, pages: List<Screen>, want: String? = null) {
        Ui.startStack = pages
        Front.Nav.want = want
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {})
        }
    }

    protected fun settingsGroup(name: String, at: String) {
        Ui.settingsAt = at
        tapped(name, listOf(Screen.Home, Screen.Settings), settleMs = 300)
    }

    /** What a song's file holds, for its Edit page. */
    protected fun inFile() =
        Tagger.All(
            mapOf(
                FieldKey.TITLE to "Midnight Horizons",
                FieldKey.ARTIST to "Northern Skies",
                FieldKey.ALBUM to "Midnight Horizons",
                FieldKey.YEAR to "1981",
                FieldKey.TRACK to "1",
                FieldKey.GENRE to "Dance and electronic",
            ),
            listOf("TSSE" to "Lavf58.29.100"),
            null,
            238,
            kbps = 128,
            variable = true,
            encoding = "MPEG-1 Layer 3",
        )

    /** Something on screen with [t] as its words, its spoken name or its tap name. */
    protected fun named(t: String) =
        hasText(t) or
            hasContentDescription(t) or
            SemanticsMatcher("tap name $t") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == t
            }

    /** A picture after tapping [taps] in turn: the menus and lists that open over a page. */
    @OptIn(ExperimentalRoborazziApi::class)
    protected fun tapped(
        name: String,
        pages: List<Screen>,
        vararg taps: String,
        want: String? = null,
        settleMs: Long = 0,
        then: (() -> Unit)? = null,
    ) {
        Ui.startStack = pages
        Front.Nav.want = want
        compose.setContent { Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {}) }
        compose.waitForIdle()
        for (t in taps) {
            // Something tappable by that name first, then something spoken by it, then words that say it.
            val byTap =
                SemanticsMatcher("tap name $t") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label.let { l ->
                        l == t || (t.endsWith(":") && l?.startsWith(t) == true)
                    }
                }
            val found =
                listOf(byTap, hasContentDescription(t), hasText(t))
                    .map { compose.onAllNodes(it, useUnmergedTree = true).fetchSemanticsNodes() to it }
                    .firstOrNull { it.first.isNotEmpty() }
            if (found == null) println("screens: nothing called $t to tap")
            else compose.onAllNodes(found.second, useUnmergedTree = true)[0].performClickSafely()
            compose.waitForIdle()
        }
        // Something that happens after the page is up (the next episode coming on).
        if (then != null) {
            then()
            compose.waitForIdle()
        }
        // A picture that appears a moment later (a cover loaded after the page has settled) given time to arrive.
        if (settleMs > 0) {
            Thread.sleep(settleMs)
            ShadowLooper.idleMainLooper()
            compose.waitForIdle()
        }
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    protected fun SemanticsNodeInteraction.performClickSafely() {
        // Brought into view first, as a person would; a tap on a line below the fold landed outside the menu and closed
        // it.
        runCatching { performScrollTo() }
        compose.waitForIdle()
        runCatching { performClick() }.onFailure { println("screens: couldn't tap: " + it.message) }
    }

    protected fun playSong() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(
            t.id,
            t.title,
            t.artist,
            t.album,
            t.durationMs,
            Scanner.artForTrack(t)?.let { Uri.fromFile(it) },
        )
    }
}
