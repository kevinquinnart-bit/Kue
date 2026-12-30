// v2026.12.30
package androidx.media3.exoplayer

/** How many pictures have been shown. */
class DecoderCounters(val renderedOutputBufferCount: Int) {
    val droppedBufferCount = 0
    val skippedOutputBufferCount = 0
    /** The iPhone's players don't say how much has gone in. */
    val queuedInputBufferCount = 0

    fun ensureUpdated() {}
}

/** How much is held in hand while playing, which the iPhone's players settle for themselves. */
interface LoadControl

class DefaultLoadControl private constructor() : LoadControl {
    class Builder {
        fun setAllocator(to: Any?): Builder = this

        fun setBufferDurationsMs(least: Int, most: Int, toPlay: Int, toCarryOn: Int): Builder = this

        fun setTargetBufferBytes(to: Int): Builder = this

        fun setPrioritizeTimeOverSizeThresholds(to: Boolean): Builder = this

        fun setBackBuffer(ms: Int, keep: Boolean): Builder = this

        fun build(): DefaultLoadControl = DefaultLoadControl()
    }
}
