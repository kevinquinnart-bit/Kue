// v2026.12.24
package art.kquinn.kuehealth

/** Bluetooth's standard heart rate and battery, which many makes of watch and every chest strap can send. */
object HeartService {
    const val HEART = 0x180D
    const val BEAT = 0x2A37
    const val BATTERY = 0x180F
    const val LEVEL = 0x2A19

    /** Beats a minute from one message; null when it isn't on skin, or isn't a reading. */
    fun beat(b: ByteArray): Int? {
        if (b.size < 2) return null
        val flags = b[0].toInt()
        // It can tell whether it is being worn, and it isn't.
        if (flags and 0x04 != 0 && flags and 0x02 == 0) return null
        return (if (flags and 1 != 0) Ido.u16(b, 1) else Ido.u8(b, 1)).takeIf { it in 30..230 }
    }

    fun level(b: ByteArray?): Int? = b?.takeIf { it.isNotEmpty() }?.let { Ido.u8(it, 0) }?.takeIf { it in 1..100 }
}
