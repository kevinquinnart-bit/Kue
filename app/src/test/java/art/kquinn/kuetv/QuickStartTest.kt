// v2026.12.27.2
package art.kquinn.kuetv

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import java.io.File
import java.time.Duration
import java.util.Random
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** KueTV opening quickly: its lists kept packed, its channels sorted by a quicker reading of the same rules. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class QuickStartTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val account = Account("http://tv.example:8080", "maeve", "secret", "")

    private fun library() =
        Library(
            listOf(Category("1", "UK | Entertainment"), Category("2", "IE | Éire ᶠᴴᴰ")),
            listOf(
                Channel("10", "BBC One HD", "http://img/a.png", "1", "http://tv.example:8080/live/10.ts", 7),
                Channel("11", "BBC One FHD", "", "1", "http://tv.example:8080/live/11.ts", 0, "clearkey|k:v", "UK"),
                Channel("12", "", "", "2", "http://tv.example:8080/live/12.ts", -1, null, "IRE"),
            ),
            listOf(Category("5", "Horror")),
            listOf(
                Film("55", "The Thing", "http://img/t.jpg", "5", "u", 1_700_000_000L, 8.2f, 1982),
                Film("56", "Señor 映画 😀", "", "5", "u"),
            ),
            listOf(Category("9", "Comedy")),
            listOf(
                Show("90", "Taskmaster", "", "9", About("Five comedians.", "Comedy", "2015", "9.0", 60, null, "b"), 5),
                Show("91", "Another", "", "9", About(trailer = "abc"), -5),
            ),
            account,
            -3600,
        )

    @Test
    fun theListsComeBackFromThePackingAsTheyWere() {
        val file = File.createTempFile("lists", ".kept")
        LibraryCache.write(file, account, library(), at = 1234)
        val read = LibraryCache.read(file, account)!!
        assertEquals(1234L, read.at)
        assertTrue(LibraryCache.same(library(), read.library))
        assertNull(read.library.shows[0].about.trailer)
        assertNull("another account's", LibraryCache.read(file, account.copy(user = "someone-else")))
        // Cut short, it is no lists, not some of them.
        val whole = file.readBytes()
        for (part in listOf(0, 10, whole.size / 2, whole.size - 6)) {
            file.writeBytes(whole.copyOf(part))
            assertNull("cut at $part", LibraryCache.read(file, account))
        }
    }

    @Test
    fun manyOfThemComeBackAsTheyWere() {
        val random = Random(3)
        val words = listOf("Sky", "Sports", "Cinema", "É", "日本", "", "HD", "x".repeat(700))
        val films =
            List(40_000) {
                Film(
                    "$it",
                    words[random.nextInt(8)] + it,
                    words[random.nextInt(8)],
                    "${it / 500}",
                    "http://a/b/$it.mkv",
                    random.nextLong(),
                    it / 7f,
                    it,
                )
            }
        val many = Library(emptyList(), emptyList(), emptyList(), films, account = account)
        val file = File.createTempFile("lists", ".kept")
        LibraryCache.write(file, account, many)
        assertTrue(LibraryCache.same(many, LibraryCache.read(file, account)!!.library))
    }

    @Test
    fun theListsKeptAsTextBeforeTheUpdateAreStillThereAfterIt() {
        val lib = library()
        val file = File(File.createTempFile("lists", "").path + ".kept")
        val old = LibraryCache.asText(file)
        val kept =
            mapOf(
                "who" to LibraryCache.who(account),
                "at" to 99L,
                "ahead" to lib.serverAheadSec,
                "v" to 3,
                "liveCategories" to lib.liveCategories,
                "channels" to lib.channels,
                "filmCategories" to lib.filmCategories,
                "films" to lib.films,
                "showCategories" to lib.showCategories,
                "shows" to lib.shows,
            )
        GZIPOutputStream(old.outputStream()).bufferedWriter().use { it.write(Gson().toJson(kept)) }
        val read = LibraryCache.read(file, account)!!
        assertEquals(99L, read.at)
        assertTrue(LibraryCache.same(lib, read.library))
        // And packed, for the next time.
        for (i in 0 until 100) if (old.exists()) Thread.sleep(50)
        assertFalse("the text is gone", old.exists())
        val again = LibraryCache.read(file, account)!!
        assertEquals(99L, again.at)
        assertTrue(LibraryCache.same(lib, again.library))
    }

    @Test
    fun readFromTheFirstMomentTheyAreReadOnce() {
        val context: Context = ApplicationProvider.getApplicationContext()
        AccountStore.save(context, account)
        LibraryCache.write(LibraryCache.file(context), account, library())
        LibraryCache.readEarly(context)
        assertTrue(
            "what was read early",
            LibraryCache.same(library(), LibraryCache.readOnce(context, account)!!.library),
        )
        LibraryCache.file(context).delete()
        assertNull("then from the device", LibraryCache.readOnce(context, account))
    }

    /** How names were read before: the rules themselves, which the quick way must agree with. */
    private object Before {
        val word =
            Regex(
                "(?<![A-Za-z0-9])(4K|UHD|2160P|FHD|FULL ?HD|1080[PI]|HD|720P|SD|576[PI]|480P|HEVC|H\\.?265|[56]0 ?FPS|NOW ?TV)(?![A-Za-z0-9])",
                RegexOption.IGNORE_CASE,
            )
        val small = listOf("ᶠᴴᴰ" to " FHD ", "ᵁᴴᴰ" to " UHD ", "ᴴᴰ" to " HD ", "ˢᴰ" to " SD ", "⁴ᴷ" to " 4K ")
        val marks = Regex("[^\\p{L}\\p{N}+]+")

        fun name(full: String): String {
            var text = full
            for ((from, to) in small) text = text.replace(from, to)
            return word
                .replace(text, " ")
                .replace(Regex("[(\\[]\\s*[)\\]]"), " ")
                .replace(Regex("\\s+"), " ")
                .trimStart { !it.isLetterOrDigit() && it !in "([+'\"#" }
                .trimEnd { !it.isLetterOrDigit() && it !in ")]+!?.'\"&%" }
                .ifEmpty { full.trim() }
        }

        fun key(name: String) = name.lowercase().replace(marks, "").ifEmpty { name.lowercase() }
    }

    @Test
    fun namesAreReadTheQuickWayAsTheyWereBefore() {
        val bits =
            ("BBC|One|ITV1|Sky Sports|Premier Sports 1|IRE|UK:|IE |US|HD|FHD|FULL HD|FULLHD|fhd|4K|UHD|2160p|1080i|720P|SD|576p|480P|" +
                    "HEVC|H.265|H265|50FPS|60 fps|NOW TV|NowTV|NOTV|HDTV|XHD|HD1|4Kids|24|210|Full House|( )|(HD)|[4K]|[]|(Backup)|" +
                    "ᴴᴰ|ᶠᴴᴰ|⁴ᴷ|ˢᴰ|É|Éire|日本|😀|𝐇𝐃|½|²|\u00a0|\t|  |-|–|•|★|+1|+|'|\"|&|%|!|?|.|:|_|/|#|Kanal D|No 1|RTÉ2|ÇHD|HDÇ|K|ſd")
                .split("|") + "|"
        val joins = listOf("", " ", " ", " ", "  ", " | ", "-", ": ")
        val random = Random(11)
        repeat(60_000) {
            val name = buildString {
                repeat(1 + random.nextInt(6)) {
                    append(bits[random.nextInt(bits.size)])
                    append(joins[random.nextInt(joins.size)])
                }
            }
            assertEquals("“$name”", Before.name(name), Versions.read(name).name)
            assertEquals("“$name”", Before.key(name), Versions.keyOf(name))
        }
    }

    @Test
    fun workSharedOutComesBackInOrderAndSaysWhatWentWrong() {
        val list = List(10_123) { it }
        assertEquals(list.map { it * 2 }, sharedOut(list) { it * 2 })
        val wrong = IllegalStateException("no")
        val said = runCatching { sharedOut(list) { if (it == 7_000) throw wrong else it } }.exceptionOrNull()
        assertSame(wrong, said)
    }

    @Test
    fun theLoadingPageOffersAReportOnlyWhenItIsStuck() {
        LoadStep.set("Reading the lists kept on this device")
        rule.setContent { Box(Modifier.fillMaxSize().background(Looks.backdrop)) { LoadingScreen {} } }
        rule.mainClock.advanceTimeBy(1_100)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        rule.mainClock.advanceTimeBy(1_100)
        rule.onNodeWithText("Problem report").assertDoesNotExist()
        picture("loading")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        rule.mainClock.advanceTimeBy(1_100)
        rule.onNodeWithText("Problem report").assertExists()
        rule.onNodeWithText("Exit").assertExists()
        picture("loading-stuck")
        assertTrue(SystemClock.uptimeMillis() > 0)
    }

    private fun picture(name: String) {
        val folder = System.getenv("KUE_PICTURES") ?: return
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use {
            rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
