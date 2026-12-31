// v2026.12.31
package art.kquinn.kuehome

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every command checked byte for byte against the stock Lotus Lantern app's own (Rxflex/LotusLantern, PROTOCOL.md). */
class ProtocolTest {
    private fun hex(s: String): ByteArray = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun lotusOnAndOff() {
        assertArrayEquals(hex("7E 04 04 01 00 01 FF 00 EF"), Protocol.power(Protocol.Kind.LOTUS, true))
        assertArrayEquals(hex("7E 04 04 00 00 00 FF 00 EF"), Protocol.power(Protocol.Kind.LOTUS, false))
    }

    @Test
    fun lotusColourBrightnessEffectSpeed() {
        assertArrayEquals(hex("7E 07 05 03 FF 00 80 10 EF"), Protocol.colour(Protocol.Kind.LOTUS, 255, 0, 128))
        assertArrayEquals(hex("7E 04 01 50 00 FF FF 00 EF"), Protocol.brightness(Protocol.Kind.LOTUS, 80))
        assertArrayEquals(hex("7E 05 03 8A 03 FF FF 00 EF"), Protocol.effect(Protocol.Kind.LOTUS, 0x8A))
        assertArrayEquals(hex("7E 04 02 32 FF FF FF 00 EF"), Protocol.speed(Protocol.Kind.LOTUS, 50))
    }

    @Test
    fun everyCommandIsNineBytesFrom7EtoEF() {
        for (k in Protocol.Kind.values().filter { it != Protocol.Kind.WIFI }) for (c in
            listOf(
                Protocol.power(k, true),
                Protocol.power(k, false),
                Protocol.colour(k, 1, 2, 3),
                Protocol.brightness(k, 140),
                Protocol.effect(k, 0x87),
                Protocol.speed(k, -5),
            )) {
            assertEquals(9, c.size)
            assertEquals(0x7E.toByte(), c[0])
            assertEquals(0xEF.toByte(), c[8])
        }
    }

    @Test
    fun brightnessAndSpeedStayInRange() {
        assertEquals(100, Protocol.brightness(Protocol.Kind.LOTUS, 140)[3].toInt())
        assertEquals(0, Protocol.speed(Protocol.Kind.LOTUS, -5)[3].toInt())
    }

    @Test
    fun namesAndKinds() {
        assertTrue(Protocol.known("ELK-BLEDOM   "))
        assertTrue(Protocol.known("ELK-BLEDOB"))
        assertTrue(Protocol.known("MELK-OA10"))
        assertTrue(Protocol.known("LEDBLE-1234"))
        assertTrue(Protocol.known("LED LIGHT STRIP"))
        assertTrue(Protocol.known("XSL-123"))
        assertFalse(Protocol.known("JBL Flip 5"))
        assertFalse(Protocol.known(null))
        assertEquals(Protocol.Kind.LOTUS, Protocol.kindOf("ELK-BLEDOM"))
        assertEquals(Protocol.Kind.MELK, Protocol.kindOf("MELK-OA10"))
        assertEquals(Protocol.Kind.LEDBLE, Protocol.kindOf("LEDBLE"))
    }

    @Test
    fun plainControllersAreNotScrambled() {
        val on = Protocol.power(Protocol.Kind.LOTUS, true)
        assertArrayEquals(on, Protocol.wire("ELK-BLEDOM", on))
    }

    @Test
    fun scrambledControllersGet21BytesThatUnscrambleBack() {
        val on = Protocol.power(Protocol.Kind.LOTUS, true)
        val rnd = ByteArray(12) { (it * 37 + 5).toByte() }
        val wire = Protocol.wire("ELK-*1234", on, rnd)
        assertEquals(21, wire.size)
        val plain = Protocol.unscramble(wire)
        assertEquals(0xAA.toByte(), plain[0])
        assertEquals(0x55.toByte(), plain[8])
        assertArrayEquals(on.copyOfRange(1, 8), plain.copyOfRange(1, 8))
        // Colour (command 5) is never scrambled.
        val colour = Protocol.colour(Protocol.Kind.LOTUS, 9, 9, 9)
        assertArrayEquals(colour, Protocol.wire("ELK-*1234", colour, rnd))
    }
}
