// v2026.12.30
package androidx.media3.common.text

/** Words shown over a film for a while. */
class Cue private constructor(b: Builder) {
    val text: CharSequence? = b.text
    /** Subtitles sent as pictures are drawn by the players themselves. */
    val bitmap: android.graphics.Bitmap? = null
    val line: Float = b.line
    val lineType: Int = b.lineKind
    val lineAnchor: Int = b.lineAnchor
    val position: Float = b.position
    val positionAnchor: Int = b.positionAnchor
    val size: Float = b.size

    fun buildUpon(): Builder =
        Builder().also {
            it.text = text
            it.line = line
            it.lineKind = lineType
            it.lineAnchor = lineAnchor
            it.position = position
            it.positionAnchor = positionAnchor
            it.size = size
        }

    class Builder {
        internal var text: CharSequence? = null
        internal var line = DIMEN_UNSET
        internal var lineKind = TYPE_UNSET
        internal var lineAnchor = TYPE_UNSET
        internal var position = DIMEN_UNSET
        internal var positionAnchor = TYPE_UNSET
        internal var size = DIMEN_UNSET

        fun setText(to: CharSequence?): Builder = apply { text = to }

        fun setLine(to: Float, kind: Int): Builder = apply {
            line = to
            lineKind = kind
        }

        fun setLineAnchor(to: Int): Builder = apply { lineAnchor = to }

        fun setPosition(to: Float): Builder = apply { position = to }

        fun setPositionAnchor(to: Int): Builder = apply { positionAnchor = to }

        fun setSize(to: Float): Builder = apply { size = to }

        fun build(): Cue = Cue(this)
    }

    companion object {
        const val DIMEN_UNSET = -Float.MAX_VALUE
        const val TYPE_UNSET = Int.MIN_VALUE
        const val LINE_TYPE_FRACTION = 0
        const val LINE_TYPE_NUMBER = 1
        const val ANCHOR_TYPE_START = 0
        const val ANCHOR_TYPE_MIDDLE = 1
        const val ANCHOR_TYPE_END = 2
    }
}

class CueGroup(val cues: List<Cue>, val presentationTimeUs: Long) {
    companion object {
        val EMPTY_TIME_ZERO = CueGroup(emptyList(), 0)
    }
}
