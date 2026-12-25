// v2026.12.25
package android.media.audiofx

import kotlin.concurrent.Volatile

/** What is asked of each player's sound, by the player's number: taken up by whatever makes the sound. */
object SoundEffects {
    class Asked {
        /** From 0, none, to 1, the most. */
        @Volatile var bass = 0f
        @Volatile var surround = 0f
    }

    private val all = HashMap<Int, Asked>()

    fun of(session: Int): Asked = kue.base.synchronized(all) { all.getOrPut(session) { Asked() } }
}

abstract class AudioEffect internal constructor(session: Int) {
    internal val asked = SoundEffects.of(session)
    private var strength = 0f

    var enabled = false
        set(to) {
            field = to
            tell(if (to) strength else 0f)
        }

    val strengthSupported = true

    val roundedStrength: Short
        get() = (strength * 1000).toInt().toShort()

    /** From 0 to 1,000. */
    fun setStrength(to: Short) {
        strength = to / 1000f
        if (enabled) tell(strength)
    }

    internal abstract fun tell(strength: Float)

    fun release() = tell(0f)
}

/** The low notes brought up. */
class BassBoost(priority: Int, session: Int) : AudioEffect(session) {
    override fun tell(strength: Float) {
        asked.bass = strength
    }
}

/** The sound made wider than the headphones. */
class Virtualizer(priority: Int, session: Int) : AudioEffect(session) {
    override fun tell(strength: Float) {
        asked.surround = strength
    }
}
