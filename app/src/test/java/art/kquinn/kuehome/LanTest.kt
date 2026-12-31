// v2026.12.31
package art.kquinn.kuehome

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Wi-Fi lights are told, make by make, what they answer, and the moods. */
class LanTest {
    private val wifi = Protocol.Kind.WIFI
    private val zone = ZoneId.of("Europe/London")

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun said(make: Make, can: String, id: String = "1", vararg c: ByteArray): List<Say> {
        var s = NetState()
        var out = emptyList<Say>()
        for (x in c) {
            s = Lan.next(s, x)
            out = Lan.say(make, id, can, x, s, "KEY")
        }
        return out
    }

    private fun udp(l: List<Say>) = String((l.single() as Say.Udp).bytes)

    private fun web(l: List<Say>) = l.single() as Say.Web

    @Test
    fun whichIsWhich() {
        val t = NetThing(Make.WIZ, "a8bb50112233", "192.168.1.9", "Lamp", "cwd")
        assertEquals("net:wiz:a8bb50112233:cwd", t.address)
        assertTrue(Lan.isNet(t.address) && Lan.make(t.address) == Make.WIZ && Lan.can(t.address) == "cwd")
        assertFalse(Lan.isNet("BE:58:12:00:11:22") || Lan.plug("BE:58:12:00:11:22"))
        assertTrue(Lan.plug("net:kasa:1:"))
        assertEquals(wifi, Protocol.kindOf("Wi-Fi WiZ"))
        assertEquals(Protocol.Kind.LOTUS, Protocol.kindOf("ELK-BLEDOM"))
    }

    @Test
    fun wiz() {
        assertEquals("""{"method":"setPilot","params":{"state":false}}""", udp(said(Make.WIZ, "cwd", "1", Protocol.power(wifi, false))))
        assertEquals("""{"method":"setPilot","params":{"r":255,"g":0,"b":40,"dimming":60}}""", udp(said(Make.WIZ, "cwd", "1", Protocol.brightness(wifi, 60), Protocol.colour(wifi, 255, 0, 40))))
        assertEquals("""{"method":"setPilot","params":{"temp":6500,"dimming":100}}""", udp(said(Make.WIZ, "cwd", "1", Protocol.white(wifi, 100))))
        val t = Lan.wizFound("192.168.1.9", """{"method":"getSystemConfig","env":"pro","result":{"mac":"a8bb50112233","homeId":1,"moduleName":"ESP01_SHRGB1C_31","fwVersion":"1.21.0"}}""")!!
        assertEquals("cwd", t.can)
        assertEquals("", Lan.wizFound("1", """{"result":{"mac":"a8bb50112233","moduleName":"ESP10_SOCKET_06"}}""")!!.can)
    }

    /** The same bytes as the lifxlan program makes, but for the number that counts packets. */
    @Test
    fun lifx() {
        val c = (said(Make.LIFX, "cwd", "d073d5010203", Protocol.power(wifi, true)).single() as Say.Udp).bytes
        assertEquals("2a00001465754b00d073d501020300000000000000000201000000000000000075000000ffffc8000000", hex(c))
        val g = (said(Make.LIFX, "cwd", "d073d5010203", Protocol.brightness(wifi, 50), Protocol.colour(wifi, 0, 255, 0)).single() as Say.Udp).bytes
        assertEquals("3100001465754b00d073d501020300000000000000000201000000000000000066000000005555ffffff7fac0d96000000", hex(g))
        // An answer to "how are you": hue, colour, brightness, warmth, a gap, power, then the name.
        val body = ByteArray(52).also { b -> b[10] = -1; b[11] = -1; "Hall lamp".toByteArray().copyInto(b, 12) }
        val t = Lan.lifxFound("192.168.1.8", Lan.lifxPacket(107, "d073d5010203", body))!!
        assertEquals("Hall lamp" to true, t.name to t.on)
        assertEquals("d073d5010203", t.id)
        assertNull(Lan.lifxFound("1", Lan.lifxPacket(3, "d073d5010203", body)))
    }

    /** The same bytes as the python-kasa program makes. */
    @Test
    fun kasa() {
        assertEquals("d0f281f88bff9af7d5ef94b6d1b4c09fec95e68fe187e8caf08bf68bf6", hex(Lan.kasaAsk))
        val c = (said(Make.KASA, "", "1", Protocol.power(wifi, true)).single() as Say.Tcp).bytes
        assertEquals("""{"system":{"set_relay_state":{"state":1}}}""", Lan.kasaPlain(c, 4))
        assertEquals(c.size - 4, c[3].toInt())
        assertTrue(said(Make.KASA, "", "1", Protocol.colour(wifi, 1, 2, 3)).isEmpty())
        val t = Lan.kasaFound("192.168.1.7", Lan.kasaMix("""{"system":{"get_sysinfo":{"alias":"Kettle","mac":"50:C7:BF:00:11:22","type":"IOT.SMARTPLUGSWITCH","relay_state":0}}}"""))!!
        assertEquals("Kettle", t.name)
        assertTrue(t.can.isEmpty() && !t.on)
    }

    @Test
    fun theRest() {
        assertEquals("{\"id\":1,\"method\":\"set_rgb\",\"params\":[16711720,\"smooth\",200]}\r\n", String((said(Make.YEELIGHT, "cwd", "1", Protocol.colour(wifi, 255, 0, 40)).single() as Say.Tcp).bytes))
        val y = Lan.yeelightFound("HTTP/1.1 200 OK\r\nLocation: yeelight://192.168.1.239:55443\r\nid: 0x000000000015243f\r\nmodel: color\r\nsupport: get_prop set_power set_bright set_ct_abx set_rgb\r\npower: off\r\nname: Desk\r\n")!!
        assertEquals("192.168.1.239" to "cwd", y.ip to y.can)
        assertFalse(y.on)

        assertEquals("""{"on":true,"seg":[{"fx":0,"col":[[255,0,40]]}]}""", web(said(Make.WLED, "cd", "1", Protocol.colour(wifi, 255, 0, 40))).body)
        // It has no whites of its own: they are made from colours.
        assertTrue("\"col\"" in web(said(Make.WLED, "cd", "1", Protocol.white(wifi, 0))).body!!)

        assertEquals("/rpc/Switch.Set?id=0&on=true", web(said(Make.SHELLY, "", "2ABC", Protocol.power(wifi, true))).path)
        assertEquals("/relay/0?turn=off", web(said(Make.SHELLY, "", "1ABC", Protocol.power(wifi, false))).path)
        assertEquals("", Lan.shellyFound("1", """{"name":null,"id":"shellyplusplugs-b0a732","mac":"B0A732","gen":2,"app":"PlusPlugS","auth_en":false}""")!!.can)
        assertNull(Lan.shellyFound("1", """{"type":"SHPLG-S","mac":"B0A732","auth":true}"""))

        assertEquals("/cm?cmnd=CT%20500", web(said(Make.TASMOTA, "wd", "1", Protocol.white(wifi, 0))).path)
        assertEquals("wd", Lan.tasmotaFound("1", """{"Status":{"FriendlyName":["Lamp"]},"StatusNET":{"Mac":"AA:BB:CC:00:11:22"},"StatusSTS":{"POWER":"ON","Dimmer":60,"CT":300}}""")!!.can)

        val h = web(said(Make.HUE, "cwd", "BRIDGE-7", Protocol.brightness(wifi, 50), Protocol.colour(wifi, 0, 0, 255)))
        assertEquals("/api/KEY/lights/7/state" to """{"on":true,"hue":43690,"sat":254,"bri":127}""", h.path to h.body)
        assertTrue(h.put)
        assertEquals("abc123", Lan.hueKey("""[{"success":{"username":"abc123"}}]"""))
        assertNull(Lan.hueKey("""[{"error":{"type":101,"address":"","description":"link button not pressed"}}]"""))
        assertEquals(listOf("cwd", "d"), Lan.hueLights("1", "B", """{"1":{"name":"A","type":"Extended color light","state":{"on":true}},"2":{"name":"C","type":"Dimmable light","state":{"on":false}}}""").map { it.can })
        assertTrue(Lan.hueLights("1", "B", """[{"error":{"type":1}}]""").isEmpty())

        assertEquals("""{"msg":{"cmd":"turn","data":{"value":1}}}""", udp(said(Make.GOVEE, "cwd", "1", Protocol.power(wifi, true))))
        assertEquals("192.168.1.23", Lan.goveeFound("""{"msg":{"cmd":"scan","data":{"ip":"192.168.1.23","device":"1F:80:C5:32:32:36:72:4E","sku":"H6160"}}}""")!!.ip)
        // A lamp with only whites, asked for a colour, gives the nearest white.
        assertTrue("\"ct\"" in web(said(Make.HUE, "wd", "B-1", Protocol.colour(wifi, 0, 0, 255))).body!!)
    }

    private fun at(d: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()

    private val lamp = Light("A", "ELK", "Lamp", show = Show.WHITE)

    @Test
    fun sunrise() {
        val (first, dim) = Moods.rise(0f)
        val (last, bright) = Moods.rise(1f)
        assertTrue(dim == 1 && bright == 100 && Colours.g(first) < 30 && Colours.g(last) > 180)
        assertTrue((0..10).map { Moods.rise(it / 10f).second }.zipWithNext().all { (a, b) -> b >= a })
        // Bright at seven on weekdays over half an hour: begun at half past six. The 31st is a Thursday.
        val w = Wake(on = true)
        assertEquals(at(31, 6, 30), Moods.coming(w, emptySet(), null, emptyList(), at(30, 20, 0), zone).single().at)
        // Bright at ten past midnight on Fridays: begun on the Thursday night.
        assertEquals(at(31, 23, 40), Moods.coming(w.copy(minute = 10, days = 16), emptySet(), null, emptyList(), at(30, 20, 0), zone).single().at)
        assertTrue(Moods.coming(w.copy(on = false), emptySet(), null, emptyList(), at(30, 20, 0), zone).isEmpty())
    }

    @Test
    fun followingTheSun() {
        assertTrue(Moods.warmthAt(at(30, 12, 0), zone) == 85 && Moods.warmthAt(at(30, 22, 30), zone) < 8 && Moods.warmthAt(at(30, 3, 0), zone) < 5)
        val d = Moods.coming(Wake(), setOf("A"), null, listOf(lamp), at(30, 12, 5), zone)
        assertEquals(at(30, 12, 20) to Moods.DAY, d.single().at to d.single().preset)
        // Not while it is off, or showing a colour.
        assertTrue(Moods.coming(Wake(), setOf("A"), null, listOf(lamp.copy(on = false)), at(30, 12, 5), zone).isEmpty())
        assertTrue(Moods.coming(Wake(), setOf("A"), null, listOf(lamp.copy(show = Show.COLOUR)), at(30, 12, 5), zone).isEmpty())
    }

    @Test
    fun somebodyHome() {
        // Wednesday the 23rd: on at 17:40, off at 23:05. On Wednesday the 30th the same, give or take nine minutes.
        val log = listOf(Turned(at(23, 17, 40), "A", true), Turned(at(23, 23, 5), "A", false), Turned(at(23, 18, 0), "gone", true))
        val d = Moods.somebody(log, listOf(lamp), at(30, 12, 0), zone).filter { it.at < at(31, 0, 0) }.sortedBy { it.at }
        assertEquals(listOf(true, false), d.map { it.on })
        assertTrue(kotlin.math.abs(d[0].at - at(30, 17, 40)) <= 9 * 60_000 && kotlin.math.abs(d[1].at - at(30, 23, 5)) <= 9 * 60_000)
        // Worked out twice, it is the same: the alarm and what it does agree.
        assertEquals(d, Moods.somebody(log, listOf(lamp), at(30, 12, 0), zone).filter { it.at < at(31, 0, 0) }.sortedBy { it.at })
        // A kettle that was used last week is left alone, unless its plug is said to have a lamp in it.
        val kettle = Light("net:kasa:1:", "Wi-Fi TP-Link Kasa", "Kettle")
        val brew = listOf(Turned(at(23, 17, 40), kettle.address, true))
        assertTrue(Moods.somebody(brew, listOf(kettle), at(30, 12, 0), zone).isEmpty())
        assertTrue(Moods.somebody(brew, listOf(kettle.copy(lamp = true)), at(30, 12, 0), zone).isNotEmpty())
        assertEquals(listOf(lamp), Preset("p", "All").targets(listOf(lamp, kettle)))
        // Nothing remembered: an evening all the same.
        assertEquals(2, Moods.somebody(emptyList(), listOf(lamp), at(30, 12, 0), zone).count { Instant.ofEpochMilli(it.at).atZone(zone).dayOfMonth == 30 })
    }

    @Test
    fun coloursOfAPicture() {
        // Mostly orange, some blue, a little grey.
        val dots = IntArray(1000) { if (it < 700) Colours.pack(230, 120, 30) else if (it < 900) Colours.pack(30, 60, 190) else Colours.pack(90, 90, 92) }
        val c = Moods.colours(dots, 3)
        assertEquals(3, c.size)
        assertEquals(listOf("Orange", "Blue", "Orange"), c.map { Lights.colourName(it) })
        assertEquals(2, Moods.colours(IntArray(50) { Colours.pack(80, 80, 80) }, 2).size)
    }

    @Test
    fun hearingTheBeat() {
        // Two thumps a second under a high hiss, for four seconds.
        val rate = 16_000
        val b = Beat(rate)
        var beats = 0
        for (piece in 0 until rate * 4 / 512) {
            val s = ShortArray(512) { i ->
                val t = (piece * 512 + i) / rate.toDouble()
                val thump = if (t % 0.5 < 0.08) sin(2 * PI * 70 * t) * 12_000 else 0.0
                (thump + sin(2 * PI * 4_000 * t) * 3_000).toInt().toShort()
            }
            if (b.hear(s).first) beats++
        }
        assertTrue("$beats", beats in 6..8)
        // Steady noise has no beat in it.
        val q = Beat(rate)
        assertEquals(0, (0..100).count { p -> q.hear(ShortArray(512) { i -> (sin(2 * PI * 90 * (p * 512 + i) / rate) * 8_000).toInt().toShort() }).first && p > 5 })
    }
}
