// v2026.12.24
package art.kquinn.kuetv

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * The sizes lettering comes in, so every page matches Settings. Settings › Text size scales them all. On a TV words are
 * only ever 12, 14, 16, 18, 21, 26, 34 or 48, and on a phone the Kue phone apps' own sizes.
 */
object Sizes {
    /** A page's name at its top. */
    val TITLE: TextUnit
        @Composable get() = size(tv = 26, phone = 20)

    /** A row to press, and anything said as plainly as a row. */
    val ROW: TextUnit
        @Composable get() = size(tv = 21, phone = 15)

    /** Explanations, notes and answers in boxes. */
    val BODY: TextUnit
        @Composable get() = size(tv = 18, phone = 13)

    /** What a programme is about, in the panel at the side and in the row the remote is on: one size everywhere. */
    val ABOUT: TextUnit
        @Composable get() = size(tv = 18, phone = 15)

    /** A row's second line. */
    val SUB: TextUnit
        @Composable get() = size(tv = 16, phone = 13)

    /** The small capitals over a group of rows. */
    val HEADING: TextUnit
        @Composable get() = size(tv = 14, phone = 13)

    /** Something to read off the screen and type elsewhere: an address or a code. */
    val CODE: TextUnit
        @Composable get() = size(tv = 34, phone = 32)

    @Composable private fun size(tv: Int, phone: Int): TextUnit = (if (LocalPhone.current) phone else tv).sp

    /** The TV's sizes, each with the phone's step that stands for it. */
    private val onPhone = mapOf(14f to 13, 16f to 13, 18f to 15, 21f to 17, 26f to 20, 34f to 24, 48f to 40)

    /** [size], or on a phone the step that stands for it there. Every Text of KueTV's passes through this. */
    @Composable fun here(size: TextUnit): TextUnit = if (LocalPhone.current) onPhone[size.value]?.sp ?: size else size
}
