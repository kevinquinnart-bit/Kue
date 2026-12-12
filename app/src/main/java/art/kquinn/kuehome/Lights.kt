package art.kquinn.kuehome

// v0.1 (12 December 2026): the first KueHome.

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** What a light is showing. */
enum class Show { COLOUR, WHITE, EFFECT }

/**
 * One saved light. KueHome keeps what it last sent, because these controllers don't say what they are showing.
 * [days] is Monday to Sunday as bits 0 to 6 (127 = every day). Times are minutes after midnight, -1 = not set.
 */
data class Light(
    val address: String,
    val btName: String,
    val name: String,
    val on: Boolean = true,
    val colour: Int = Colours.pack(255, 140, 40),
    val brightness: Int = 100,
    val show: Show = Show.COLOUR,
    val warmth: Int = 20,
    val effect: Int = 0x8A,
    val speed: Int = 50,
    val offTimerAt: Long = 0L,
    val dailyOn: Int = -1,
    val dailyOff: Int = -1,
    val days: Int = 127,
) {
    val kind: Protocol.Kind get() = Protocol.kindOf(btName)
}

/** How a light can be reached right now. */
enum class Reach { UNKNOWN, CONNECTING, READY, OUT_OF_REACH }

/** Something nearby seen while finding lights. */
data class Found(val address: String, val name: String, val known: Boolean, val strength: Int)

/** The saved lights, the whole-app switches, and every change a person makes, sent on to the lights. */
object Lights {
    val list = mutableStateListOf<Light>()
    val reach = mutableStateMapOf<String, Reach>()
    /** True while KueHome is on the screen. */
    @Volatile var inFront = false

    /** A short line saying what just happened, shown for a moment at the bottom. */
    var told by mutableStateOf("")

    // Whole-app switches (Kevin, 12 December 2026: every automatic rule is one switch for the whole app, on to start).
    var addByItself by mutableStateOf(true)
        private set
    var letGoOnLeave by mutableStateOf(true)
        private set
    var connectOnOpen by mutableStateOf(true)
        private set

    private var prefs: android.content.SharedPreferences? = null
    private val gson = Gson()
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE)
        prefs = p
        addByItself = p.getBoolean("addByItself", true)
        letGoOnLeave = p.getBoolean("letGoOnLeave", true)
        connectOnOpen = p.getBoolean("connectOnOpen", true)
        if (list.isEmpty()) list.addAll(load(context))
    }

    /** The saved lights, read straight from the phone (also used by the timers when the app isn't open). */
    fun load(context: Context): List<Light> {
        val text = context.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE).getString("lights", null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<Light>>() {}.type
            val raw: List<Light?> = gson.fromJson(text, type) ?: emptyList()
            // Anything missing from an older save comes back as its default.
            raw.filterNotNull().filter { it.address.isNotEmpty() }.map {
                // Gson can leave a field empty (null) whatever Kotlin says, when an older save didn't have it.
                val bt: String? = it.btName
                val nm: String? = it.name
                val sh: Show? = it.show
                it.copy(
                    btName = bt ?: "",
                    name = nm ?: bt ?: "Light",
                    show = sh ?: Show.COLOUR,
                    days = if (it.days == 0) 127 else it.days,
                )
            }
        }.getOrElse { Report.note("couldn't read the saved lights: " + it.message); emptyList() }
    }

    fun save(context: Context? = appContext, lights: List<Light> = list.toList()) {
        val p = context?.applicationContext?.getSharedPreferences("home", Context.MODE_PRIVATE) ?: prefs ?: return
        p.edit().putString("lights", gson.toJson(lights)).apply()
    }

    fun chooseAddByItself(on: Boolean) { addByItself = on; prefs?.edit()?.putBoolean("addByItself", on)?.apply() }
    fun chooseLetGoOnLeave(on: Boolean) { letGoOnLeave = on; prefs?.edit()?.putBoolean("letGoOnLeave", on)?.apply() }
    fun chooseConnectOnOpen(on: Boolean) { connectOnOpen = on; prefs?.edit()?.putBoolean("connectOnOpen", on)?.apply() }

    fun byAddress(address: String): Light? = list.firstOrNull { it.address == address }

    /** The ones that are off now: they are turned on first, and only they, so a colour drag isn't doubled. */
    private fun offOnes(addresses: Collection<String>): Set<String> = addresses.filter { byAddress(it)?.on == false }.toSet()

    private fun change(addresses: Collection<String>, how: (Light) -> Light) {
        for (i in list.indices) if (list[i].address in addresses) list[i] = how(list[i])
        save()
    }

    /** A name for a newly found light: its own Bluetooth name the first time, numbered if that's taken. */
    fun nameFor(btName: String): String {
        val base = when {
            btName.isBlank() -> "Light"
            btName.uppercase().startsWith("ELK") || btName.uppercase().contains("BLEDOM") || btName.uppercase().startsWith("MELK") || btName.uppercase().startsWith("LEDBLE") -> "Light"
            else -> btName.trim()
        }
        var n = list.size + 1
        var name = "$base $n"
        while (list.any { it.name == name }) { n++; name = "$base $n" }
        return name
    }

    fun add(found: Found): Light {
        byAddress(found.address)?.let { return it }
        val light = Light(address = found.address, btName = found.name, name = nameFor(found.name))
        list.add(light)
        save()
        Report.note("added " + found.name + " (" + light.kind.name.lowercase() + ")")
        return light
    }

    fun forget(address: String) {
        Ble.drop(address)
        list.removeAll { it.address == address }
        reach.remove(address)
        save()
        appContext?.let { Times.schedule(it) }
    }

    fun rename(address: String, name: String) = change(listOf(address)) { it.copy(name = name.ifBlank { it.name }) }

    // ---- What a person does, sent to the lights ------------------------------------------------------------------

    fun setPower(context: Context, addresses: Collection<String>, on: Boolean) {
        change(addresses) { it.copy(on = on) }
        for (a in addresses) byAddress(a)?.let { Ble.send(context, it, "power", Protocol.power(it.kind, on)) }
    }

    fun setColour(context: Context, addresses: Collection<String>, colour: Int) {
        val wasOff = offOnes(addresses)
        change(addresses) { it.copy(colour = colour, show = Show.COLOUR, on = true) }
        for (a in addresses) byAddress(a)?.let { l ->
            if (l.address in wasOff) Ble.send(context, l, "power", Protocol.power(l.kind, true))
            Ble.send(context, l, "colour", Protocol.colour(l.kind, Colours.r(colour), Colours.g(colour), Colours.b(colour)))
        }
    }

    fun setWhite(context: Context, addresses: Collection<String>, warmth: Int) {
        val wasOff = offOnes(addresses)
        val (r, g, b) = Colours.white(warmth)
        change(addresses) { it.copy(warmth = warmth, show = Show.WHITE, on = true) }
        for (a in addresses) byAddress(a)?.let { l ->
            if (l.address in wasOff) Ble.send(context, l, "power", Protocol.power(l.kind, true))
            Ble.send(context, l, "colour", Protocol.colour(l.kind, r, g, b))
        }
    }

    fun setBrightness(context: Context, addresses: Collection<String>, percent: Int) {
        val wasOff = offOnes(addresses)
        change(addresses) { it.copy(brightness = percent, on = true) }
        for (a in addresses) byAddress(a)?.let { l ->
            if (l.address in wasOff) Ble.send(context, l, "power", Protocol.power(l.kind, true))
            Ble.send(context, l, "brightness", Protocol.brightness(l.kind, percent))
        }
    }

    fun setEffect(context: Context, addresses: Collection<String>, code: Int) {
        val wasOff = offOnes(addresses)
        change(addresses) { it.copy(effect = code, show = Show.EFFECT, on = true) }
        for (a in addresses) byAddress(a)?.let { l ->
            if (l.address in wasOff) Ble.send(context, l, "power", Protocol.power(l.kind, true))
            Ble.send(context, l, "effect", Protocol.effect(l.kind, code))
            Ble.send(context, l, "speed", Protocol.speed(l.kind, l.speed))
        }
    }

    fun setSpeed(context: Context, addresses: Collection<String>, percent: Int) {
        change(addresses) { it.copy(speed = percent) }
        for (a in addresses) byAddress(a)?.let { l -> Ble.send(context, l, "speed", Protocol.speed(l.kind, percent)) }
    }

    /** Off in [minutes] (0 = no timer). */
    fun setOffTimer(context: Context, addresses: Collection<String>, minutes: Int) {
        val at = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        change(addresses) { it.copy(offTimerAt = at) }
        Times.schedule(context)
    }

    fun setDaily(context: Context, addresses: Collection<String>, on: Int? = null, off: Int? = null, days: Int? = null) {
        change(addresses) { it.copy(dailyOn = on ?: it.dailyOn, dailyOff = off ?: it.dailyOff, days = days ?: it.days) }
        Times.schedule(context)
    }

    fun clearDaily(context: Context, addresses: Collection<String>, which: String) {
        change(addresses) { if (which == "on") it.copy(dailyOn = -1) else it.copy(dailyOff = -1) }
        Times.schedule(context)
    }

    /** One plain line saying what a light is doing. */
    fun line(l: Light): String = when {
        !l.on -> "Off"
        l.show == Show.EFFECT -> "On · " + Effects.named(l.effect)
        l.show == Show.WHITE -> "On · " + l.brightness + "% · " + when { l.warmth < 34 -> "Warm white"; l.warmth < 67 -> "Natural white"; else -> "Cool white" }
        else -> "On · " + l.brightness + "% · " + colourName(l.colour)
    }

    /** A plain name for a colour, from its hue. */
    fun colourName(c: Int): String {
        val (h, s) = Colours.rgbToHs(Colours.r(c), Colours.g(c), Colours.b(c))
        if (s < 0.18f) return "White"
        return when {
            h < 15 || h >= 340 -> "Red"
            h < 40 -> "Orange"
            h < 70 -> "Yellow"
            h < 160 -> "Green"
            h < 200 -> "Cyan"
            h < 255 -> "Blue"
            h < 290 -> "Purple"
            else -> "Pink"
        }
    }
}
