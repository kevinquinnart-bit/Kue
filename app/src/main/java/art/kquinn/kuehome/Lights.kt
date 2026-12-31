// v2026.12.31
package art.kquinn.kuehome

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/** What a light is showing. */
enum class Show {
    COLOUR,
    WHITE,
    EFFECT,
}

/**
 * One saved light. KueHome keeps what it last sent, because these controllers don't say what they are showing. [days]
 * is Monday to Sunday as bits 0 to 6 (127 = every day). Times are minutes after midnight, -1 = not set.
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
    /** The room it is in, or null. */
    val room: String? = null,
    /** A plug with a lamp in it. Any other plug (a heater, a kettle) is only ever switched by itself. */
    val lamp: Boolean? = null,
) {
    /** Whether it goes with the others: All lights, presets for all, and Somebody home. */
    val isLight: Boolean
        get() = !Lan.plug(address) || lamp == true

    val kind: Protocol.Kind
        get() = Protocol.kindOf(btName)
}

/**
 * A saved look (colour, white or effect, with brightness and speed) for some lights or all of them ([lights] empty =
 * every light, including ones added later), with its own daily on and off times. "On at" puts the look on.
 */
data class Preset(
    val id: String,
    val name: String,
    val lights: List<String> = emptyList(),
    val show: Show = Show.COLOUR,
    val colour: Int = Colours.pack(255, 140, 40),
    val warmth: Int = 20,
    val effect: Int = 0x8A,
    val speed: Int = 50,
    val brightness: Int = 100,
    val onAt: Int = -1,
    val offAt: Int = -1,
    val days: Int = 127,
) {
    /** The saved lights this preset is for. */
    fun targets(all: List<Light>): List<Light> = if (lights.isEmpty()) all.filter { it.isLight } else all.filter { it.address in lights }
}

/** How a light can be reached right now. */
enum class Reach {
    UNKNOWN,
    CONNECTING,
    READY,
    OUT_OF_REACH,
}

/** Something nearby seen while finding lights. */
data class Found(val address: String, val name: String, val known: Boolean, val strength: Int)

/** The saved lights, the whole-app switches, and every change a person makes, sent on to the lights. */
object Lights {
    val list = mutableStateListOf<Light>()
    val presets = mutableStateListOf<Preset>()
    val reach = mutableStateMapOf<String, Reach>()
    /** True while KueHome is on the screen. */
    @Volatile var inFront = false

    /** A short line saying what just happened, shown for a moment at the bottom. */
    var told by mutableStateOf("")

    // Whole-app switches.
    var addByItself by mutableStateOf(true)
        private set

    var letGoOnLeave by mutableStateOf(true)
        private set

    var connectOnOpen by mutableStateOf(true)
        private set

    /** No Bluetooth lights here: it isn't asked for. */
    var wifiOnly by mutableStateOf(false)
        private set

    private var prefs: SharedPreferences? = null
    private val gson = Gson()
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE)
        prefs = p
        addByItself = p.getBoolean("addByItself", true)
        letGoOnLeave = p.getBoolean("letGoOnLeave", true)
        connectOnOpen = p.getBoolean("connectOnOpen", true)
        wifiOnly = p.getBoolean("wifiOnly", false)
        if (list.isEmpty()) list.addAll(load(context))
        if (presets.isEmpty()) presets.addAll(loadPresets(context))
    }

    /** The saved presets, read straight from the phone (also used by the timers when the app isn't open). */
    fun loadPresets(context: Context): List<Preset> {
        val text =
            context.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE).getString("presets", null)
                ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<Preset>>() {}.type
            val raw: List<Preset?> = gson.fromJson(text, type) ?: emptyList()
            raw.filterNotNull()
                .filter { (it.id as String?) != null }
                .map {
                    val nm: String? = it.name
                    val ls: List<String>? = it.lights
                    val sh: Show? = it.show
                    it.copy(
                        name = nm ?: "Preset",
                        lights = ls ?: emptyList(),
                        show = sh ?: Show.COLOUR,
                        days = if (it.days == 0) 127 else it.days,
                    )
                }
        }
            .getOrElse {
                Report.note("couldn't read the saved presets: " + it.message)
                emptyList()
            }
    }

    fun savePresets(context: Context? = appContext, all: List<Preset> = presets.toList()) {
        val p = context?.applicationContext?.getSharedPreferences("home", Context.MODE_PRIVATE) ?: prefs ?: return
        p.edit().putString("presets", gson.toJson(all)).apply()
    }

    /** The saved lights, read straight from the phone (also used by the timers when the app isn't open). */
    fun load(context: Context): List<Light> {
        val text =
            context.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE).getString("lights", null)
                ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<Light>>() {}.type
            val raw: List<Light?> = gson.fromJson(text, type) ?: emptyList()
            // Anything missing from an older save comes back as its default.
            raw.filterNotNull()
                .filter { it.address.isNotEmpty() }
                .map {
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
        }
            .getOrElse {
                Report.note("couldn't read the saved lights: " + it.message)
                emptyList()
            }
    }

    fun save(context: Context? = appContext, lights: List<Light> = list.toList()) {
        val p = context?.applicationContext?.getSharedPreferences("home", Context.MODE_PRIVATE) ?: prefs ?: return
        p.edit().putString("lights", gson.toJson(lights)).apply()
    }

    fun chooseAddByItself(on: Boolean) {
        addByItself = on
        prefs?.edit()?.putBoolean("addByItself", on)?.apply()
    }

    fun chooseLetGoOnLeave(on: Boolean) {
        letGoOnLeave = on
        prefs?.edit()?.putBoolean("letGoOnLeave", on)?.apply()
    }

    fun chooseConnectOnOpen(on: Boolean) {
        connectOnOpen = on
        prefs?.edit()?.putBoolean("connectOnOpen", on)?.apply()
    }

    fun chooseWifiOnly(on: Boolean) {
        wifiOnly = on
        prefs?.edit()?.putBoolean("wifiOnly", on)?.apply()
    }

    fun byAddress(address: String): Light? = list.firstOrNull { it.address == address }

    /** The ones that are off now: they are turned on first, and only they, so a colour drag isn't doubled. */
    private fun offOnes(addresses: Collection<String>): Set<String> =
        addresses.filter { byAddress(it)?.on == false }.toSet()

    private fun change(addresses: Collection<String>, how: (Light) -> Light) {
        for (i in list.indices) if (list[i].address in addresses) list[i] = how(list[i])
        save()
    }

    /** A name for a newly found light: its own Bluetooth name the first time, numbered if that's taken. */
    fun nameFor(btName: String): String {
        val base =
            when {
                btName.isBlank() -> "Light"
                btName.uppercase().startsWith("ELK") ||
                    btName.uppercase().contains("BLEDOM") ||
                    btName.uppercase().startsWith("MELK") ||
                    btName.uppercase().startsWith("LEDBLE") -> "Light"
                else -> btName.trim()
            }
        var n = list.size + 1
        var name = "$base $n"
        while (list.any { it.name == name }) {
            n++
            name = "$base $n"
        }
        return name
    }

    fun add(found: Found): Light {
        byAddress(found.address)?.let {
            return it
        }
        val light = Light(address = found.address, btName = found.name, name = nameFor(found.name))
        list.add(light)
        save()
        Report.note("added " + found.name + " (" + light.kind.name.lowercase() + ")")
        return light
    }

    /** One found on the Wi-Fi, with the name its own app gave it. */
    fun addNet(t: NetThing): Light {
        val light =
            Light(
                address = t.address,
                btName = "Wi-Fi " + t.make.word,
                name = if (list.any { it.name == t.name }) t.name + " " + (list.size + 1) else t.name,
                on = t.on,
                show = if ('w' in t.can) Show.WHITE else Show.COLOUR,
            )
        list.add(light)
        reach[t.address] = Reach.READY
        save()
        Report.note("added " + t.make.word + " (" + t.can.ifEmpty { "plug" } + ")")
        return light
    }

    fun setLamp(address: String, on: Boolean) = change(listOf(address)) { it.copy(lamp = on) }

    fun setRoom(address: String, room: String) = change(listOf(address)) { it.copy(room = room.trim().ifEmpty { null }) }

    /** The rooms there are, in the order they were first named. */
    fun rooms(): List<String> = list.mapNotNull { it.room }.distinct()

    fun forget(address: String) {
        Ble.drop(address)
        list.removeAll { it.address == address }
        // Presets for chosen lights lose this one; a preset left with none goes back to all lights.
        for (i in presets.indices) if (address in presets[i].lights)
            presets[i] = presets[i].copy(lights = presets[i].lights - address)
        savePresets()
        reach.remove(address)
        save()
        appContext?.let { Times.schedule(it) }
    }

    fun rename(address: String, name: String) = change(listOf(address)) { it.copy(name = name.ifBlank { it.name }) }

    // What a person does, sent to the lights

    fun setPower(context: Context, addresses: Collection<String>, on: Boolean) {
        change(addresses) { it.copy(on = on) }
        Moods.noted(context, addresses, on)
        for (a in addresses) byAddress(a)?.let { Ble.send(context, it, "power", Protocol.power(it.kind, on)) }
    }

    fun setColour(context: Context, addresses: Collection<String>, colour: Int) {
        val wasOff = offOnes(addresses)
        change(addresses) { it.copy(colour = colour, show = Show.COLOUR, on = true) }
        for (a in addresses) byAddress(a)?.let { l ->
            if (l.address in wasOff) Ble.send(context, l, "power", Protocol.power(l.kind, true))
            Ble.send(
                context,
                l,
                "colour",
                Protocol.colour(l.kind, Colours.r(colour), Colours.g(colour), Colours.b(colour)),
            )
        }
    }

    fun setWhite(context: Context, addresses: Collection<String>, warmth: Int) {
        val wasOff = offOnes(addresses)
        change(addresses) { it.copy(warmth = warmth, show = Show.WHITE, on = true) }
        for (a in addresses) byAddress(a)?.let { l ->
            if (l.address in wasOff) Ble.send(context, l, "power", Protocol.power(l.kind, true))
            Ble.send(context, l, "colour", Protocol.white(l.kind, warmth))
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

    /** A light put back to how [was] says it was. */
    fun putBack(context: Context, was: Light) {
        val one = listOf(was.address)
        when (was.show) {
            Show.COLOUR -> setColour(context, one, was.colour)
            Show.WHITE -> setWhite(context, one, was.warmth)
            Show.EFFECT -> setEffect(context, one, was.effect)
        }
        setBrightness(context, one, was.brightness)
        if (!was.on) setPower(context, one, false)
    }

    /** Off in [minutes] (0 = no timer). */
    fun setOffTimer(context: Context, addresses: Collection<String>, minutes: Int) {
        val at = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        change(addresses) { it.copy(offTimerAt = at) }
        Times.schedule(context)
    }

    fun setDaily(
        context: Context,
        addresses: Collection<String>,
        on: Int? = null,
        off: Int? = null,
        days: Int? = null,
    ) {
        change(addresses) { it.copy(dailyOn = on ?: it.dailyOn, dailyOff = off ?: it.dailyOff, days = days ?: it.days) }
        Times.schedule(context)
    }

    fun clearDaily(context: Context, addresses: Collection<String>, which: String) {
        change(addresses) { if (which == "on") it.copy(dailyOn = -1) else it.copy(dailyOff = -1) }
        Times.schedule(context)
    }

    // Presets

    fun preset(id: String): Preset? = presets.firstOrNull { it.id == id }

    /** A plain name for a look: "Red", "Warm white", "Fade: all colours". */
    fun lookName(show: Show, colour: Int, warmth: Int, effect: Int): String =
        when (show) {
            Show.EFFECT -> Effects.named(effect)
            Show.WHITE -> if (warmth < 34) "Warm white" else if (warmth < 67) "Natural white" else "Cool white"
            Show.COLOUR -> colourName(colour)
        }

    /** "All lights · Warm white · 60%", and the times when set. */
    fun presetLine(p: Preset): String {
        val who =
            if (p.lights.isEmpty()) "All lights"
            else p.lights.mapNotNull { byAddress(it)?.name }.joinToString(", ").ifEmpty { "No lights" }
        val look =
            lookName(p.show, p.colour, p.warmth, p.effect) +
                if (p.show == Show.EFFECT) "" else " · " + p.brightness + "%"
        val times =
            listOfNotNull(
                    if (p.onAt >= 0) "on " + clock(p.onAt) else null,
                    if (p.offAt >= 0) "off " + clock(p.offAt) else null,
                )
                .joinToString(", ")
        return who + " · " + look + if (times.isEmpty()) "" else " · " + times
    }

    fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    /** Saves what [from] is showing now as a new preset for [addresses] (empty = all lights). */
    fun savePreset(from: Light, addresses: List<String>): Preset {
        val base = lookName(from.show, from.colour, from.warmth, from.effect)
        var name = base
        var n = 2
        while (presets.any { it.name == name }) {
            name = "$base $n"
            n++
        }
        val p =
            Preset(
                id = UUID.randomUUID().toString(),
                name = name,
                lights = addresses,
                show = from.show,
                colour = from.colour,
                warmth = from.warmth,
                effect = from.effect,
                speed = from.speed,
                brightness = from.brightness,
            )
        presets.add(p)
        savePresets()
        Report.note("preset saved: $name")
        return p
    }

    fun changePreset(context: Context, id: String, how: (Preset) -> Preset) {
        val i = presets.indexOfFirst { it.id == id }
        if (i < 0) return
        presets[i] = how(presets[i])
        savePresets()
        Times.schedule(context)
    }

    fun deletePreset(context: Context, id: String) {
        presets.removeAll { it.id == id }
        savePresets()
        Times.schedule(context)
    }

    /** The commands that put a preset's look on one light: on, the colour, white or effect, then brightness. */
    fun presetCommands(p: Preset, l: Light): List<Pair<String, ByteArray>> {
        val k = l.kind
        val out = ArrayList<Pair<String, ByteArray>>()
        out += "power" to Protocol.power(k, true)
        when (p.show) {
            Show.EFFECT -> {
                out += "effect" to Protocol.effect(k, p.effect)
                out += "speed" to Protocol.speed(k, p.speed)
            }
            Show.WHITE -> out += "colour" to Protocol.white(k, p.warmth)
            Show.COLOUR ->
                out += "colour" to Protocol.colour(k, Colours.r(p.colour), Colours.g(p.colour), Colours.b(p.colour))
        }
        if (p.show != Show.EFFECT) out += "brightness" to Protocol.brightness(k, p.brightness)
        return out
    }

    /** What a light shows once a preset is on it. */
    fun withPreset(l: Light, p: Preset): Light =
        l.copy(
            on = true,
            show = p.show,
            colour = p.colour,
            warmth = p.warmth,
            effect = p.effect,
            speed = p.speed,
            brightness = if (p.show == Show.EFFECT) l.brightness else p.brightness,
        )

    fun applyPreset(context: Context, p: Preset) {
        val targets = p.targets(list.toList())
        for (l in targets) {
            val i = list.indexOfFirst { it.address == l.address }
            if (i >= 0) list[i] = withPreset(list[i], p)
            for ((slot, bytes) in presetCommands(p, l)) Ble.send(context, l, slot, bytes)
        }
        save()
        Moods.noted(context, targets.map { it.address }, true)
        told = p.name + " on."
    }

    /** One plain line saying what a light is doing. */
    fun line(l: Light): String =
        when {
            !l.on -> "Off"
            Lan.plug(l.address) -> "On"
            l.show == Show.EFFECT -> "On · " + Effects.named(l.effect)
            l.show == Show.WHITE ->
                "On · " +
                    l.brightness +
                    "% · " +
                    when {
                        l.warmth < 34 -> "Warm white"
                        l.warmth < 67 -> "Natural white"
                        else -> "Cool white"
                    }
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
