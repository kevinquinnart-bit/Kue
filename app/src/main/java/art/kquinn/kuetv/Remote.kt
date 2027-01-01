// v2027.1.1
package art.kquinn.kuetv

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * The phone as the TV's remote: its buttons, and anything found on the phone played on the TV.
 *
 * What the phone asks is sealed with the key the two sync with ([Sealed]), so only the person's own phone is listened
 * to. Each thing asked names the TV's present run and has a number higher than the last, so nothing heard on the Wi-Fi
 * can be asked again by somebody else.
 */
internal object Remote {
    const val PATH = "/remote?m="
    private const val ASK = "asked of the TV"
    private const val ANSWER = "the TV's answer to "

    /** The remote's buttons, as the two call them. */
    enum class Button(val code: Int) {
        UP(KeyEvent.KEYCODE_DPAD_UP),
        DOWN(KeyEvent.KEYCODE_DPAD_DOWN),
        LEFT(KeyEvent.KEYCODE_DPAD_LEFT),
        RIGHT(KeyEvent.KEYCODE_DPAD_RIGHT),
        OK(KeyEvent.KEYCODE_DPAD_CENTER),
        HOLD_OK(KeyEvent.KEYCODE_DPAD_CENTER),
        BACK(KeyEvent.KEYCODE_BACK),
        PLAY_PAUSE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
        CHANNEL_UP(KeyEvent.KEYCODE_CHANNEL_UP),
        CHANNEL_DOWN(KeyEvent.KEYCODE_CHANNEL_DOWN),
        HOME(0),
        LOUDER(0),
        QUIETER(0),
        MUTE(0),
    }

    /** What the TV has on. [front]: KueTV is what it shows. */
    data class Showing(val name: String, val live: Boolean, val paused: Boolean, val front: Boolean)

    /** A film or episode to play: its name, its address at the provider, and which it is, for the add-ons to find. */
    data class Title(
        val name: String,
        val url: String,
        val poster: String,
        /** The film's or series' own name. */
        val of: String,
        /** Null for a film. */
        val season: Int? = null,
        val number: Int? = null,
    )

    /** Something for the TV to play: a channel by its id, or titles, the first of them now and the rest after it. */
    sealed interface Wanted {
        data class Channel(val id: String, val url: String, val name: String) : Wanted

        data class Titles(val titles: List<Title>) : Wanted

        /** What the TV plays for it, out of its own lists: a channel with the ones around it to change to. */
        fun found(lib: Library, favourites: Favourites, addOns: List<AddOn>, lang: Lang): Pick =
            when (this) {
                is Channel -> {
                    val index = lib.liveIndex
                    val group = index.byId[id] ?: index.at(listOf(url)).firstOrNull()
                    if (group == null) Pick(listOf(Playable(name, url)), 0, true, "")
                    else {
                        val list = index.around(group, favourites)
                        Pick(
                            list.map { livePlayable(it, lib.account, lib.serverAheadSec) },
                            list.indexOf(group),
                            true,
                            "live:" + group.id,
                        )
                    }
                }
                is Titles ->
                    Pick(
                        titles.map { t ->
                            val kind = if (t.season == null) "movie" else "series"
                            val find = streamFinder(addOns, kind, t.of, t.season, t.number, lang)
                            Playable(t.name, t.url, find = find, poster = t.poster)
                        },
                        0,
                        false,
                        "",
                    )
            }
    }

    /** What to play, as a page of KueTV's hands it on: the list, the place in it, its kind, and the row it was on. */
    class Pick(val items: List<Playable>, val index: Int, val live: Boolean, val key: String)

    // On the TV

    private val run = Sealed.written(Sealed.bytes(9))
    private val numbers = HashMap<String, Long>()
    private val main = Handler(Looper.getMainLooper())

    /** Asked for by the phone, for the app's screen to play. */
    var wanted by mutableStateOf<Wanted?>(null)

    /** What the player has on, as it says itself; null with nothing playing. */
    @Volatile var playing: Showing? = null

    /** The TV's answer to what the phone [sealed]; null when it isn't this TV's own phone, or was asked before. */
    fun answer(context: Context, sealed: String): String? {
        val app = context.applicationContext
        val key = Sync.key(app).ifEmpty { null } ?: return null
        val ask =
            Sealed.open(key, sealed, ASK)?.let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() }
                ?: return null
        val said = JsonObject()
        if (ask.text("run") != run) said.addProperty("run", run)
        else {
            val number = ask.get("number")?.asLong ?: return null
            synchronized(numbers) {
                if (number <= (numbers[ask.text("who")] ?: 0L)) return null
                numbers[ask.text("who")] = number
            }
            doIt(app, ask)
            val now = playing
            said.addProperty("name", now?.name.orEmpty())
            said.addProperty("live", now?.live == true)
            said.addProperty("paused", now?.paused == true)
            said.addProperty("front", TvRemote.inFront)
        }
        return Sealed.seal(key, said.toString(), ANSWER + sealed)
    }

    private fun doIt(app: Context, ask: JsonObject) {
        ask.text("press")
            .takeIf { it.isNotEmpty() }
            ?.let { name -> Button.entries.firstOrNull { it.name == name } }
            ?.let { press(app, it) }
        val play = ask.get("play")?.takeIf { it.isJsonObject }?.asJsonObject ?: return
        val what = read(play) ?: return
        Report.note(
            "TV remote",
            "the phone asked for " + if (what is Wanted.Channel) what.name else "a film or episode",
        )
        main.post { wanted = what }
        if (!TvRemote.inFront) TvRemote.showKueTv(app)
    }

    private fun press(app: Context, button: Button) {
        when (button) {
            Button.LOUDER -> sound(app, AudioManager.ADJUST_RAISE)
            Button.QUIETER -> sound(app, AudioManager.ADJUST_LOWER)
            Button.MUTE -> sound(app, AudioManager.ADJUST_TOGGLE_MUTE)
            Button.HOME -> {
                if (TvRemote.inFront) main.post { HomePresses.count++ }
                else runCatching { app.startActivity(OneScreen.intent(app, home = true)) }
            }
            else -> if (TvRemote.inFront) main.post { RemoteKeys.press(button) } else elsewhere(button)
        }
    }

    private fun sound(app: Context, way: Int) {
        runCatching {
            app.getSystemService(AudioManager::class.java)
                .adjustStreamVolume(AudioManager.STREAM_MUSIC, way, AudioManager.FLAG_SHOW_UI)
        }
    }

    /** With another app on the TV: what the Home button watcher, where it is running, may press for KueTV. */
    private fun elsewhere(button: Button) {
        val guard = HomeGuard.running ?: return
        val action =
            when {
                button == Button.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
                Build.VERSION.SDK_INT < 33 -> return
                button == Button.UP -> AccessibilityService.GLOBAL_ACTION_DPAD_UP
                button == Button.DOWN -> AccessibilityService.GLOBAL_ACTION_DPAD_DOWN
                button == Button.LEFT -> AccessibilityService.GLOBAL_ACTION_DPAD_LEFT
                button == Button.RIGHT -> AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT
                button == Button.OK -> AccessibilityService.GLOBAL_ACTION_DPAD_CENTER
                else -> return
            }
        runCatching { guard.performGlobalAction(action) }
    }

    // What is sent

    private fun JsonObject.text(name: String): String = get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.number(name: String): Int? = get(name)?.takeIf { it.isJsonPrimitive }?.asInt

    internal fun write(what: Wanted): JsonObject =
        JsonObject().apply {
            when (what) {
                is Wanted.Channel -> {
                    addProperty("channel", what.id)
                    addProperty("url", what.url)
                    addProperty("name", what.name)
                }
                is Wanted.Titles ->
                    add(
                        "titles",
                        JsonArray().apply {
                            for (t in what.titles) add(
                                JsonObject().apply {
                                    addProperty("name", t.name)
                                    addProperty("url", t.url)
                                    addProperty("poster", t.poster)
                                    addProperty("of", t.of)
                                    addProperty("season", t.season)
                                    addProperty("number", t.number)
                                }
                            )
                        },
                    )
            }
        }

    internal fun read(from: JsonObject): Wanted? = runCatching {
        val titles = from.get("titles")?.asJsonArray
        if (titles == null) Wanted.Channel(from.text("channel"), from.text("url"), from.text("name"))
        else
            Wanted.Titles(
                    titles
                        .map { it.asJsonObject }
                        .map { o ->
                            Title(
                                o.text("name"),
                                o.text("url"),
                                o.text("poster"),
                                o.text("of"),
                                o.number("season"),
                                o.number("number"),
                            )
                        }
                )
                .takeIf { it.titles.isNotEmpty() }
    }
        .getOrNull()

    // On the phone

    /** What came of asking the TV. */
    sealed interface Said {
        class Shows(val showing: Showing) : Said

        /** In words for the person. */
        class Trouble(val words: String) : Said
    }

    /** One phone's asking, one thing after the other. Used off the screen's thread. */
    class Link(context: Context) {
        private val app = context.applicationContext
        private val who = Sealed.written(Sealed.bytes(6))
        private var number = 0L
        private var run = ""
        private var tv: String? = null

        fun look(): Said = ask {}

        fun press(button: Button): Said = ask { addProperty("press", button.name) }

        fun play(what: Wanted): Said = ask { add("play", write(what)) }

        @Synchronized
        private fun ask(what: JsonObject.() -> Unit): Said {
            val key = Sync.key(app)
            if (key.isEmpty()) return Said.Trouble("Turn on Sync with other device first.")
            val mine = PhoneSetup.localAddress() ?: return Said.Trouble("Your phone isn't on Wi-Fi.")
            val host =
                tv ?: TvRemote.findTv(app, mine)?.also { tv = it } ?: return Said.Trouble("TV not found. Is it on?")
            return ask(key, what) { Neighbours.ask(host, TvRemote.PORT, PATH + it, 1_500)?.second }
        }

        /** The same by any [way] of sending: what is sealed goes in, and the TV's answer comes back. */
        internal fun ask(key: String, what: JsonObject.() -> Unit, way: (String) -> String?): Said {
            // The TV is told which of its runs is meant; told wrong, it says which it is, and is asked again.
            repeat(2) {
                val asked =
                    JsonObject().apply {
                        addProperty("run", run)
                        addProperty("who", who)
                        addProperty("number", ++number)
                        what()
                    }
                val sealed = Sealed.seal(key, asked.toString(), ASK)
                val said = way(sealed)
                if (said == null) {
                    tv = null
                    return Said.Trouble("The TV didn't answer.")
                }
                if (said.startsWith("<!doctype")) return Said.Trouble("Update KueTV on the TV first.")
                val answer =
                    Sealed.open(key, said, ANSWER + sealed)?.let {
                        runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull()
                    } ?: return Said.Trouble("Not synced with the TV yet. Keep KueTV open on both for a minute.")
                val other = answer.text("run")
                if (other.isEmpty())
                    return Said.Shows(
                        Showing(
                            answer.text("name"),
                            answer.get("live")?.asBoolean == true,
                            answer.get("paused")?.asBoolean == true,
                            answer.get("front")?.asBoolean == true,
                        )
                    )
                run = other
            }
            return Said.Trouble("The TV didn't answer.")
        }
    }
}

/** The remote's buttons, pressed inside KueTV as if by the TV's own. On the screen's thread. */
internal object RemoteKeys {
    private const val HELD_MS = 600L

    fun press(button: Remote.Button) {
        val to = front() ?: return
        val now = SystemClock.uptimeMillis()
        if (button == Remote.Button.HOLD_OK) {
            // Held: down, still down a good half second on, and up.
            val from = now - HELD_MS
            to.dispatchKeyEvent(event(from, now, KeyEvent.ACTION_DOWN, button.code, 0))
            to.dispatchKeyEvent(event(from, now, KeyEvent.ACTION_DOWN, button.code, 1))
            to.dispatchKeyEvent(event(from, now, KeyEvent.ACTION_UP, button.code, 0))
            return
        }
        to.dispatchKeyEvent(event(now, now, KeyEvent.ACTION_DOWN, button.code, 0))
        val heard = to.dispatchKeyEvent(event(now, now, KeyEvent.ACTION_UP, button.code, 0))
        // Where Android takes Back before any key is heard, it is asked for by name.
        if (button == Remote.Button.BACK && !heard) OneScreen.screen?.onBackPressedDispatcher?.onBackPressed()
    }

    private fun event(from: Long, at: Long, action: Int, code: Int, again: Int) =
        KeyEvent(
            from,
            at,
            action,
            code,
            again,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            0,
            InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD,
        )

    /** What the TV's own remote would press: the pop-up over KueTV's screen when there is one, else that screen. */
    private fun front(): View? {
        val screen = OneScreen.screen?.window?.decorView
        return windows().lastOrNull { it.hasWindowFocus() } ?: screen
    }

    /** Every window KueTV has open, the top one last. */
    private fun windows(): List<View> = runCatching {
        if (Build.VERSION.SDK_INT >= 29) return WindowInspector.getGlobalWindowViews()
        val all = Class.forName("android.view.WindowManagerGlobal")
        val views = all.getDeclaredField("mViews").apply { isAccessible = true }
        (views.get(all.getMethod("getInstance").invoke(null)) as List<*>).filterIsInstance<View>()
    }
        .getOrDefault(emptyList())
}
