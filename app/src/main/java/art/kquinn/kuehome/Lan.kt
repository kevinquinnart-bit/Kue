// v2026.12.31
package art.kquinn.kuehome

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Who makes a Wi-Fi light or plug, and so how it is spoken to. */
enum class Make(val word: String) {
    WIZ("WiZ"),
    LIFX("LIFX"),
    YEELIGHT("Yeelight"),
    WLED("WLED"),
    SHELLY("Shelly"),
    TASMOTA("Tasmota"),
    HUE("Philips Hue"),
    KASA("TP-Link Kasa"),
    GOVEE("Govee"),
}

/** Something found on the home Wi-Fi. [can]: c colour, w warm to cool white, d dimming; none of them is a plug. */
data class NetThing(val make: Make, val id: String, val ip: String, val name: String, val can: String, val on: Boolean = true) {
    /** How it is known in KueHome: its own number, not where it is on the Wi-Fi, which can change. */
    val address: String
        get() = "net:" + make.name.lowercase() + ":" + id.replace(":", "") + ":" + can
}

/** What one is told, by whichever way it listens. */
sealed class Say {
    class Udp(val port: Int, val bytes: ByteArray, val answers: Boolean = true) : Say()

    class Tcp(val port: Int, val bytes: ByteArray) : Say()

    class Web(val path: String, val body: String? = null, val put: Boolean = false) : Say()
}

/** How a light is, which some makes have to be told whole every time. */
data class NetState(val on: Boolean = true, val r: Int = 255, val g: Int = 140, val b: Int = 40, val warmth: Int = 20, val bright: Int = 100, val white: Boolean = false)

/**
 * The words each make of Wi-Fi light and plug understands on the home network itself, with no account and no cloud.
 * Plain Kotlin, so every one is checked by the tests. A command comes as [Protocol] sends it to [Protocol.Kind.WIFI]:
 * a letter and up to three numbers.
 */
object Lan {
    fun isNet(address: String) = address.startsWith("net:")

    fun make(address: String): Make? = Make.entries.firstOrNull { it.name.lowercase() == address.split(':').getOrNull(1) }

    fun id(address: String): String = address.split(':').getOrNull(2).orEmpty()

    /** What it can do; a Bluetooth light can do everything. */
    fun can(address: String): String = if (isNet(address)) address.split(':').getOrNull(3).orEmpty() else "cwde"

    fun plug(address: String): Boolean = isNet(address) && can(address).isEmpty()

    /** The state after a command. */
    fun next(s: NetState, c: ByteArray): NetState {
        fun n(i: Int) = c[i].toInt() and 0xFF
        return when (c[0].toInt().toChar()) {
            'P' -> s.copy(on = n(1) == 1)
            'C' -> s.copy(r = n(1), g = n(2), b = n(3), white = false)
            'W' -> s.copy(warmth = n(1), white = true)
            'B' -> s.copy(bright = n(1))
            else -> s
        }
    }

    /** 0 is candle warm, 100 is daylight. */
    fun kelvin(warmth: Int, low: Int = 2200, high: Int = 6500): Int = low + (high - low) * warmth.coerceIn(0, 100) / 100

    /** What to say to a [make] for command [c], with the light as [s] once it is done. [id]: its own number. */
    fun say(make: Make, id: String, can: String, c: ByteArray, s: NetState, key: String = ""): List<Say> {
        val op = c[0].toInt().toChar()
        // Asked for something it can't do: the nearest it has.
        if (op != 'P' && can.isEmpty()) return emptyList()
        if (op == 'C' && 'c' !in can) return if ('w' in can) say(make, id, can, byteArrayOf('W'.code.toByte(), coolness(s).toByte(), 0, 0), s.copy(white = true, warmth = coolness(s)), key) else emptyList()
        if (op == 'W' && 'w' !in can) {
            if ('c' !in can) return emptyList()
            val (r, g, b) = Colours.white(s.warmth)
            return say(make, id, can, byteArrayOf('C'.code.toByte(), r.toByte(), g.toByte(), b.toByte()), s.copy(r = r, g = g, b = b, white = false), key)
        }
        return when (make) {
            Make.WIZ -> wiz(op, s)
            Make.LIFX -> lifx(op, id, s)
            Make.YEELIGHT -> yeelight(op, s)
            Make.WLED -> wled(op, s)
            Make.SHELLY -> shelly(op, id, can, s)
            Make.TASMOTA -> tasmota(op, s)
            Make.HUE -> hue(op, id, s, key)
            Make.KASA -> kasa(op, can, s)
            Make.GOVEE -> govee(op, s)
        }
    }

    /** How cool a colour looks, for a lamp that only has whites. */
    private fun coolness(s: NetState): Int = ((s.b - s.r + 255) * 100 / 510).coerceIn(0, 100)

    private fun json(vararg p: Pair<String, Any>): JsonObject =
        JsonObject().apply {
            for ((k, v) in p)
                when (v) {
                    is Boolean -> addProperty(k, v)
                    is Number -> addProperty(k, v)
                    is String -> addProperty(k, v)
                    is JsonObject -> add(k, v)
                    is JsonArray -> add(k, v)
                }
        }

    private fun list(vararg v: Any): JsonArray = JsonArray().apply { for (x in v) if (x is Number) add(x) else if (x is JsonArray) add(x) else if (x is JsonObject) add(x) else add(x.toString()) }

    // WiZ: short notes over UDP

    const val WIZ_PORT = 38899

    private fun wiz(op: Char, s: NetState): List<Say> {
        val bright = s.bright.coerceIn(10, 100)
        val p =
            when (op) {
                'P' -> json("state" to s.on)
                'C' -> json("r" to s.r, "g" to s.g, "b" to s.b, "dimming" to bright)
                'W' -> json("temp" to kelvin(s.warmth), "dimming" to bright)
                'B' -> json("dimming" to bright)
                'E' -> json("sceneId" to 4)
                else -> return emptyList()
            }
        return listOf(Say.Udp(WIZ_PORT, json("method" to "setPilot", "params" to p).toString().toByteArray()))
    }

    val wizAsk: ByteArray = """{"method":"getSystemConfig","params":{}}""".toByteArray()

    fun wizFound(ip: String, text: String): NetThing? {
        val r = JsonParser.parseString(text).asJsonObject.getAsJsonObject("result") ?: return null
        val mac = r.get("mac")?.asString ?: return null
        val kind = r.get("moduleName")?.asString.orEmpty().uppercase()
        val can = if ("SOCKET" in kind) "" else if ("RGB" in kind) "cwd" else if ("TW" in kind) "wd" else if (kind.isEmpty()) "cwd" else "d"
        return NetThing(Make.WIZ, mac, ip, (if (can.isEmpty()) "WiZ plug " else "WiZ light ") + mac.takeLast(4).uppercase(), can)
    }

    // LIFX: small packets over UDP

    const val LIFX_PORT = 56700

    /** A LIFX packet: 36 bytes that say who it is for and what it is, then [body]. An answer is asked for. */
    fun lifxPacket(type: Int, mac: String, body: ByteArray = ByteArray(0), source: Int = 0x4B7565): ByteArray {
        val all = mac.isEmpty()
        val b = ByteBuffer.allocate(36 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort((36 + body.size).toShort())
        // Protocol 1024, addressable, and "to everyone" when no one is named.
        b.putShort((1024 or 0x1000 or (if (all) 0x2000 else 0)).toShort())
        b.putInt(source)
        b.put(ByteArray(8).also { t -> mac.chunked(2).take(6).forEachIndexed { i, h -> t[i] = h.toInt(16).toByte() } })
        b.put(ByteArray(6))
        // An answer to a question, a tick to an order.
        b.put((if (all) 1 else 2).toByte())
        b.put(1)
        b.putLong(0)
        b.putShort(type.toShort())
        b.putShort(0)
        b.put(body)
        return b.array()
    }

    private fun lifx(op: Char, id: String, s: NetState): List<Say> {
        if (op == 'E') return emptyList()
        val body =
            if (op == 'P') ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putShort((if (s.on) 0xFFFF else 0).toShort()).putInt(200).array()
            else {
                val (h, sat) = Colours.rgbToHs(s.r, s.g, s.b)
                val b = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
                b.put(0)
                b.putShort((if (s.white) 0 else (h / 360f * 65535).roundToInt()).toShort())
                b.putShort((if (s.white) 0 else (sat * 65535).roundToInt()).toShort())
                b.putShort((s.bright * 65535 / 100).toShort())
                b.putShort((if (s.white) kelvin(s.warmth, 2500, 6500) else 3500).toShort())
                b.putInt(150)
                b.array()
            }
        return listOf(Say.Udp(LIFX_PORT, lifxPacket(if (op == 'P') 117 else 102, id, body)))
    }

    /** Asks every LIFX light how it is; each answers with its name. */
    val lifxAsk: ByteArray = lifxPacket(101, "")

    fun lifxFound(ip: String, b: ByteArray): NetThing? {
        if (b.size < 88) return null
        val n = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        if (n.getShort(32).toInt() != 107) return null
        val mac = b.copyOfRange(8, 14).joinToString("") { "%02x".format(it) }
        val name = String(b, 36 + 12, 32, Charsets.UTF_8).trimEnd('\u0000').trim()
        return NetThing(Make.LIFX, mac, ip, name.ifEmpty { "LIFX " + mac.takeLast(4) }, "cwd", n.getShort(36 + 10).toInt() != 0)
    }

    // Yeelight: a line of JSON over TCP. "LAN control" has to be on in its own app.

    private fun yeelight(op: Char, s: NetState): List<Say> {
        val bright = s.bright.coerceIn(1, 100)
        fun line(method: String, vararg p: Any) = json("id" to 1, "method" to method, "params" to list(*p)).toString() + "\r\n"
        val text =
            when (op) {
                'P' -> line("set_power", if (s.on) "on" else "off", "smooth", 300)
                'C' -> line("set_rgb", (s.r shl 16) or (s.g shl 8) or s.b, "smooth", 200)
                'W' -> line("set_ct_abx", kelvin(s.warmth, 2700, 6500), "smooth", 200)
                'B' -> line("set_bright", bright, "smooth", 200)
                else -> return emptyList()
            }
        return listOf(Say.Tcp(55443, text.toByteArray()))
    }

    val yeelightAsk: ByteArray = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1982\r\nMAN: \"ssdp:discover\"\r\nST: wifi_bulb\r\n".toByteArray()

    fun yeelightFound(text: String): NetThing? {
        val h = text.lines().mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.take(it).trim().lowercase() to l.drop(it + 1).trim() } }.toMap()
        val ip = h["location"]?.substringAfter("yeelight://", "")?.substringBefore(':')?.ifEmpty { null } ?: return null
        val id = h["id"] ?: return null
        val does = h["support"].orEmpty().split(' ')
        val can = (if ("set_rgb" in does) "c" else "") + (if ("set_ct_abx" in does) "w" else "") + "d"
        return NetThing(Make.YEELIGHT, id.removePrefix("0x"), ip, h["name"].orEmpty().ifEmpty { "Yeelight " + id.takeLast(4) }, can, h["power"] != "off")
    }

    // WLED: JSON over the web

    private fun wled(op: Char, s: NetState): List<Say> {
        val o =
            when (op) {
                'P' -> json("on" to s.on)
                'C' -> json("on" to true, "seg" to list(json("fx" to 0, "col" to list(list(s.r, s.g, s.b)))))
                'B' -> json("bri" to (s.bright * 255 / 100).coerceAtLeast(1))
                'E' -> json("on" to true, "seg" to list(json("fx" to 9)))
                else -> return emptyList()
            }
        return listOf(Say.Web("/json/state", o.toString()))
    }

    fun wledFound(ip: String, info: String): NetThing? {
        val o = JsonParser.parseString(info).asJsonObject
        val mac = o.get("mac")?.asString ?: return null
        return NetThing(Make.WLED, mac, ip, o.get("name")?.asString.orEmpty().ifEmpty { "WLED" }, "cd")
    }

    // Shelly: addresses with the order in them. The number starts with 1 or 2 for which kind it is.

    private fun shelly(op: Char, id: String, can: String, s: NetState): List<Say> {
        val on = if (s.on) "on" else "off"
        val path =
            if (id.startsWith("1"))
                when {
                    op == 'P' -> (if (can.isEmpty()) "/relay/0" else if (can == "cd") "/color/0" else "/light/0") + "?turn=$on"
                    op == 'C' -> "/color/0?turn=on&mode=color&red=${s.r}&green=${s.g}&blue=${s.b}&white=0&gain=${s.bright}"
                    op == 'W' -> "/light/0?turn=on&brightness=${s.bright}&temp=" + kelvin(s.warmth, 2700, 6500)
                    op == 'B' && 'c' in can -> "/color/0?gain=${s.bright}"
                    op == 'B' -> "/light/0?brightness=${s.bright}"
                    else -> return emptyList()
                }
            else
                when {
                    op == 'P' -> (if (can.isEmpty()) "/rpc/Switch.Set" else if ('c' in can) "/rpc/RGB.Set" else "/rpc/Light.Set") + "?id=0&on=${s.on}"
                    op == 'C' -> "/rpc/RGB.Set?id=0&on=true&brightness=${s.bright}&rgb=%5B${s.r},${s.g},${s.b}%5D"
                    op == 'B' -> (if ('c' in can) "/rpc/RGB.Set" else "/rpc/Light.Set") + "?id=0&brightness=${s.bright}"
                    else -> return emptyList()
                }
        return listOf(Say.Web(path))
    }

    /** From what a Shelly says at /shelly. Null for one that wants a password: it can't be driven from here. */
    fun shellyFound(ip: String, text: String): NetThing? {
        val o = JsonParser.parseString(text).asJsonObject
        val mac = o.get("mac")?.asString ?: return null
        if (o.get("auth")?.asBoolean == true || o.get("auth_en")?.asBoolean == true) return null
        val named = o.get("name")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        if ((o.get("gen")?.asInt ?: 1) >= 2) {
            val app = o.get("app")?.asString.orEmpty()
            val can = if ("RGB" in app || "Bulb" in app) "cd" else if ("Dim" in app || "Dali" in app) "d" else ""
            return NetThing(Make.SHELLY, "2$mac", ip, named.ifEmpty { "Shelly $app" }, can)
        }
        val type = o.get("type")?.asString ?: return null
        val can =
            when {
                type.startsWith("SHRGBW") || type.startsWith("SHBLB") || type.startsWith("SHCB") -> "cd"
                type.startsWith("SHBDUO") -> "wd"
                type.startsWith("SHDM") || type.startsWith("SHVIN") -> "d"
                else -> ""
            }
        return NetThing(Make.SHELLY, "1$mac", ip, named.ifEmpty { if (can.isEmpty()) "Shelly plug" else "Shelly light" }, can)
    }

    // Tasmota: its own words in the address

    private fun tasmota(op: Char, s: NetState): List<Say> {
        val said =
            when (op) {
                'P' -> "Power%20" + if (s.on) "On" else "Off"
                'C' -> "Backlog%20Color2%20${s.r},${s.g},${s.b};Dimmer%20${s.bright}"
                // From 153 (daylight) to 500 (candle).
                'W' -> "CT%20" + (500 - 347 * s.warmth / 100)
                'B' -> "Dimmer%20${s.bright}"
                else -> return emptyList()
            }
        return listOf(Say.Web("/cm?cmnd=$said"))
    }

    fun tasmotaFound(ip: String, text: String): NetThing? {
        val o = JsonParser.parseString(text).asJsonObject
        val mac = o.getAsJsonObject("StatusNET")?.get("Mac")?.asString ?: return null
        val now = o.getAsJsonObject("StatusSTS") ?: JsonObject()
        val name = runCatching { o.getAsJsonObject("Status").getAsJsonArray("FriendlyName")[0].asString }.getOrDefault("Tasmota")
        val can = (if (now.has("Color") && now.has("HSBColor")) "c" else "") + (if (now.has("CT")) "w" else "") + (if (now.has("Dimmer")) "d" else "")
        return NetThing(Make.TASMOTA, mac.replace(":", ""), ip, name, can, now.get("POWER")?.asString != "OFF")
    }

    // Philips Hue: through its bridge, once its round button has been pressed. The number is the bridge's, then the light's.

    private fun hue(op: Char, id: String, s: NetState, key: String): List<Say> {
        val (h, sat) = Colours.rgbToHs(s.r, s.g, s.b)
        val bri = (s.bright * 254 / 100).coerceAtLeast(1)
        val o =
            when (op) {
                'P' -> json("on" to s.on)
                'C' -> json("on" to true, "hue" to (h / 360f * 65535).roundToInt(), "sat" to (sat * 254).roundToInt(), "bri" to bri)
                'W' -> json("on" to true, "ct" to (500 - 347 * s.warmth / 100), "bri" to bri)
                'B' -> json("on" to true, "bri" to bri)
                'E' -> json("on" to true, "effect" to "colorloop")
                else -> return emptyList()
            }
        return listOf(Say.Web("/api/" + key + "/lights/" + id.substringAfter('-') + "/state", o.toString(), put = true))
    }

    /** The key a bridge gives once its button has been pressed, or null while it hasn't. */
    fun hueKey(text: String): String? = runCatching { JsonParser.parseString(text).asJsonArray[0].asJsonObject.getAsJsonObject("success").get("username").asString }.getOrNull()

    fun hueLights(ip: String, bridge: String, text: String): List<NetThing> {
        val o = JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject ?: return emptyList()
        return o.entrySet().mapNotNull { (n, e) ->
            val l = e.asJsonObject
            val type = l.get("type")?.asString.orEmpty().lowercase()
            val can = if ("extended color" in type) "cwd" else if ("color light" in type) "cd" else if ("temperature" in type) "wd" else if ("dimmable" in type) "d" else ""
            NetThing(Make.HUE, "$bridge-$n", ip, l.get("name")?.asString ?: "Hue $n", can, l.getAsJsonObject("state")?.get("on")?.asBoolean != false)
        }
    }

    // TP-Link Kasa: JSON, each letter mixed with the one before

    fun kasaMix(text: String): ByteArray {
        var k = 171
        return ByteArray(text.length) { i ->
            k = k xor text[i].code
            k.toByte()
        }
    }

    fun kasaPlain(b: ByteArray, from: Int = 0, to: Int = b.size): String {
        var k = 171
        return buildString {
            for (i in from until to) {
                val c = b[i].toInt() and 0xFF
                append((c xor k).toChar())
                k = c
            }
        }
    }

    private fun kasa(op: Char, can: String, s: NetState): List<Say> {
        val (h, sat) = Colours.rgbToHs(s.r, s.g, s.b)
        val o =
            if (can.isEmpty()) json("system" to json("set_relay_state" to json("state" to if (s.on) 1 else 0)))
            else {
                val to =
                    when (op) {
                        'P' -> json("on_off" to if (s.on) 1 else 0)
                        'C' -> json("on_off" to 1, "hue" to h.roundToInt().coerceAtMost(360), "saturation" to (sat * 100).roundToInt(), "color_temp" to 0, "brightness" to s.bright)
                        'W' -> json("on_off" to 1, "color_temp" to kelvin(s.warmth, 2700, 6500), "brightness" to s.bright)
                        'B' -> json("brightness" to s.bright)
                        else -> return emptyList()
                    }
                to.addProperty("ignore_default", 1)
                json("smartlife.iot.smartbulb.lightingservice" to json("transition_light_state" to to))
            }
        val mixed = kasaMix(o.toString())
        return listOf(Say.Tcp(9999, ByteBuffer.allocate(4 + mixed.size).putInt(mixed.size).put(mixed).array()))
    }

    val kasaAsk: ByteArray = kasaMix("""{"system":{"get_sysinfo":{}}}""")

    fun kasaFound(ip: String, b: ByteArray): NetThing? {
        val o = JsonParser.parseString(kasaPlain(b)).asJsonObject.getAsJsonObject("system")?.getAsJsonObject("get_sysinfo") ?: return null
        val id = (o.get("mac") ?: o.get("mic_mac"))?.asString?.replace(":", "") ?: return null
        val bulb = "BULB" in (o.get("mic_type") ?: o.get("type"))?.asString.orEmpty().uppercase()
        fun yes(n: String) = o.get(n)?.asInt == 1
        val can = if (!bulb) "" else (if (yes("is_color")) "c" else "") + (if (yes("is_variable_color_temp")) "w" else "") + "d"
        return NetThing(Make.KASA, id, ip, o.get("alias")?.asString.orEmpty().ifEmpty { "Kasa" }, can, o.get("relay_state")?.asInt != 0)
    }

    // Govee: "LAN Control" has to be on in its own app

    private fun govee(op: Char, s: NetState): List<Say> {
        fun word(cmd: String, data: JsonObject) = listOf(Say.Udp(4003, json("msg" to json("cmd" to cmd, "data" to data)).toString().toByteArray(), answers = false))
        return when (op) {
            'P' -> word("turn", json("value" to if (s.on) 1 else 0))
            'C' -> word("colorwc", json("color" to json("r" to s.r, "g" to s.g, "b" to s.b), "colorTemInKelvin" to 0))
            'W' -> word("colorwc", json("color" to json("r" to 0, "g" to 0, "b" to 0), "colorTemInKelvin" to kelvin(s.warmth, 2700, 6500)))
            'B' -> word("brightness", json("value" to s.bright.coerceIn(1, 100)))
            else -> emptyList()
        }
    }

    val goveeAsk: ByteArray = """{"msg":{"cmd":"scan","data":{"account_topic":"reserve"}}}""".toByteArray()

    fun goveeFound(text: String): NetThing? {
        val d = JsonParser.parseString(text).asJsonObject.getAsJsonObject("msg")?.getAsJsonObject("data") ?: return null
        val id = d.get("device")?.asString ?: return null
        return NetThing(Make.GOVEE, id.replace(":", ""), d.get("ip")?.asString ?: return null, "Govee " + d.get("sku")?.asString.orEmpty(), "cwd")
    }
}
