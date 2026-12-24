// v2026.12.24
package art.kquinn.kuephone

/**
 * Whether the phone has only just been opened to the home screen. Android can bring the home screen to the front a
 * moment before it says the phone is unlocked, so the unlocking is waited for; and a phone opened to another app
 * doesn't count when home is come back to later. Pure Kotlin, so it is tested on a computer. [clock]: milliseconds,
 * always going up.
 */
class Opening(private val clock: () -> Long) {
    private var slept = false
    private var openedAt = 0L

    /** The screen has gone off. */
    fun off() {
        slept = true
        openedAt = 0L
    }

    /** The phone has been unlocked, or its screen has come on with no lock. */
    fun unlocked() {
        if (slept) openedAt = clock()
    }

    /**
     * True once for each opening: with the home screen in [front] and the phone not [locked], soon after it was
     * unlocked.
     */
    fun due(front: Boolean, locked: Boolean): Boolean {
        if (!slept || !front || locked) return false
        if (openedAt == 0L) openedAt = clock()
        slept = false
        return clock() - openedAt < SOON
    }

    /**
     * Stopped before it could begin, as when the home screen is brought forward twice: it may still be done, if soon.
     */
    fun cut() {
        slept = true
    }

    private companion object {
        const val SOON = 8_000L
    }
}
