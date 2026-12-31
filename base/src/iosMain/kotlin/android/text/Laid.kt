// v2026.12.31
package android.text

import android.graphics.Canvas
import android.graphics.Letters
import android.graphics.Paint
import kotlin.math.ceil
import org.jetbrains.skia.paragraph.Alignment as Side
import org.jetbrains.skia.paragraph.Paragraph

/** What words are laid out with. */
class TextPaint(flags: Int = 0) : Paint(flags) {
    constructor(of: Paint) : this() {
        set(of)
    }
}

abstract class Layout {
    enum class Alignment {
        ALIGN_NORMAL,
        ALIGN_OPPOSITE,
        ALIGN_CENTER,
    }
}

/** Words in lines no wider than they are given, to be drawn on a picture. */
class StaticLayout
internal constructor(private val text: String, private val made: Paragraph, private val p: Paint, val width: Int) :
    Layout() {
    val height: Int
        get() = ceil(made.height).toInt()

    val lineCount: Int
        get() = made.lineNumber

    fun draw(c: Canvas) = c.drawLaid(text, made, p)

    class Builder private constructor(private val text: String, private val p: TextPaint, private val width: Int) {
        private var side = Side.LEFT
        private var spread = 1f
        private var more = 0f
        private var most = 0
        private var cut = false

        fun setAlignment(to: Alignment): Builder = apply {
            side =
                when (to) {
                    Alignment.ALIGN_NORMAL -> Side.START
                    Alignment.ALIGN_OPPOSITE -> Side.END
                    Alignment.ALIGN_CENTER -> Side.CENTER
                }
        }

        fun setLineSpacing(add: Float, times: Float): Builder = apply {
            more = add
            spread = times
        }

        fun setMaxLines(n: Int): Builder = apply { most = n }

        fun setEllipsize(where: TextUtils.TruncateAt?): Builder = apply { cut = where != null }

        fun setIncludePad(on: Boolean): Builder = this

        fun build(): StaticLayout =
            StaticLayout(text, Letters.laid(text, p, width.toFloat(), side, spread, more, most, cut), p, width)

        companion object {
            fun obtain(text: CharSequence, from: Int, to: Int, p: TextPaint, width: Int): Builder =
                Builder(text.substring(from, to), p, width)
        }
    }
}
