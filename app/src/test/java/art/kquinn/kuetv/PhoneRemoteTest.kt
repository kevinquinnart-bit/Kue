// v2027.1.1
package art.kquinn.kuetv

import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** The phone as the TV's remote: only the person's own phone is listened to, and the TV plays what it asks for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneRemoteTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val key = "a".repeat(32)
    private val sent = ArrayList<String>()

    @Before
    fun start() {
        Sync.setKey(app, key)
        TvRemote.inFront = true
    }

    @After
    fun end() {
        Sync.setKey(app, "")
        TvRemote.inFront = false
        Remote.wanted = null
        Remote.playing = null
        HomePresses.count = 0
    }

    private val toTv: (String) -> String? = {
        sent += it
        Remote.answer(app, it) ?: "no"
    }

    private fun idle() = Shadows.shadowOf(Looper.getMainLooper()).idle()

    private fun ask(link: Remote.Link, way: (String) -> String? = toTv, what: JsonObject.() -> Unit = {}) =
        link.ask(key, what, way)

    @Test
    fun itSaysWhatIsOn() {
        val link = Remote.Link(app)
        Remote.playing = Remote.Showing("BBC One", live = true, paused = false, front = true)
        val said = ask(link) as Remote.Said.Shows
        assertEquals(Remote.Showing("BBC One", true, false, true), said.showing)
        assertEquals("told which run is meant, then asked again", 2, sent.size)
        ask(link)
        assertEquals("known from then on", 3, sent.size)
        assertFalse("none of it can be read", sent.any { "press" in it || "run" in it })
    }

    @Test
    fun whatWasHeardCannotBeAskedAgain() {
        val link = Remote.Link(app)
        ask(link) { addProperty("press", "HOME") }
        idle()
        assertEquals(1, HomePresses.count)
        assertNull("heard on the Wi-Fi and sent again", Remote.answer(app, sent.last()))
        idle()
        assertEquals(1, HomePresses.count)
    }

    @Test
    fun anotherKeyIsNotListenedTo() {
        val other = "b".repeat(32)
        val said = Remote.Link(app).ask(other, { addProperty("press", "HOME") }, toTv)
        assertTrue((said as Remote.Said.Trouble).words.startsWith("Not synced"))
        idle()
        assertEquals(0, HomePresses.count)
        assertNull(Remote.answer(app, "nonsense"))
        Sync.setKey(app, "")
        assertNull(Remote.answer(app, sent.last()))
    }

    @Test
    fun whatGoesWrongIsSaid() {
        val link = Remote.Link(app)
        assertEquals("The TV didn't answer.", (ask(link, { null }) as Remote.Said.Trouble).words)
        assertEquals(
            "Update KueTV on the TV first.",
            (ask(link, { "<!doctype html>" }) as Remote.Said.Trouble).words,
        )
    }

    private val library =
        Library(
            listOf(Category("1", "UK"), Category("2", "Sport")),
            listOf(
                Channel("10", "BBC One", "", "1", "http://tv.example/10.ts", 0),
                Channel("11", "BBC Two", "", "1", "http://tv.example/11.ts", 0),
                Channel("12", "ITV1", "", "1", "http://tv.example/12.ts", 0),
                Channel("20", "Sky Sports", "", "2", "http://tv.example/20.ts", 0),
            ),
            emptyList(),
            emptyList(),
        )

    private fun found(what: Remote.Wanted, favourites: Favourites = Favourites(app)) =
        what.found(library, favourites, emptyList(), Langs.of("en"))

    @Test
    fun aChannelComesWithTheOnesAroundIt() {
        ask(Remote.Link(app)) {
            add("play", Remote.write(Remote.Wanted.Channel("11", "http://tv.example/11.ts", "BBC Two")))
        }
        idle()
        val pick = found(Remote.wanted!!)
        assertEquals(listOf("BBC One", "BBC Two", "ITV1"), pick.items.map { it.name })
        assertEquals("BBC Two", pick.items[pick.index].name)
        assertTrue(pick.live)
        // A favourite: the favourites.
        val favourites = Favourites(app)
        library.channels
            .filter { it.id == "11" || it.id == "20" }
            .forEach { favourites.toggle(Favourites.key(it, false)) }
        assertEquals(listOf("BBC Two", "Sky Sports"), found(Remote.wanted!!, favourites).items.map { it.name })
        // One the TV's lists haven't got plays by its address.
        val none = found(Remote.Wanted.Channel("99", "http://tv.example/99.ts", "Other"))
        assertEquals("http://tv.example/99.ts", none.items.single().url)
    }

    @Test
    fun anEpisodeComesWithTheOnesAfterIt() {
        val show = Show("7", "Some Show", "poster.jpg", "1")
        val all = (1..3).map { Episode("e$it", 1, it, "Part $it", "http://tv.example/e$it.mp4") }
        val what = RemotePage.from(show, all, all[1])
        assertEquals(what, Remote.read(JsonParser.parseString(Remote.write(what).toString()).asJsonObject))
        val pick = found(what)
        assertEquals(listOf("Some Show · S1 E2", "Some Show · S1 E3"), pick.items.map { it.name })
        assertEquals("http://tv.example/e2.mp4", pick.items[pick.index].url)
        assertFalse(pick.live)
        val film = Remote.Wanted.Titles(listOf(Remote.Title("Heat", "http://tv.example/h.mkv", "", "Heat")))
        assertEquals(film, Remote.read(JsonParser.parseString(Remote.write(film).toString()).asJsonObject))
        assertNull("nothing to play", Remote.read(JsonParser.parseString("{\"titles\": []}").asJsonObject))
    }

    /** A screen with two things on it to press, as the buttons find it. */
    class Screen : ComponentActivity() {
        val done = ArrayList<String>()

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val first = FocusRequester()
            setContent {
                BackHandler { done += "back" }
                Column {
                    Box(Modifier.size(50.dp).focusRequester(first).press({ done += "one" }, { done += "one held" }))
                    Box(Modifier.size(50.dp).clickable { done += "two" })
                }
                LaunchedEffect(Unit) { first.requestFocus() }
            }
        }
    }

    @Test
    fun theButtonsPressWhatTheTvsOwnWould() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val screen = Robolectric.buildActivity(Screen::class.java).setup().windowFocusChanged(true).get()
        val press: (Remote.Button) -> Unit = {
            RemoteKeys.press(it)
            idle()
        }
        idle()
        press(Remote.Button.OK)
        press(Remote.Button.HOLD_OK)
        press(Remote.Button.DOWN)
        press(Remote.Button.OK)
        press(Remote.Button.UP)
        press(Remote.Button.OK)
        press(Remote.Button.BACK)
        assertEquals(listOf("one", "one held", "two", "one", "back"), screen.done)
    }

    @Test
    fun everyButtonHasItsOwnKey() {
        val codes = Remote.Button.entries.filter { it.code != 0 && it != Remote.Button.HOLD_OK }.map { it.code }
        assertEquals(codes.size, codes.toSet().size)
    }
}
