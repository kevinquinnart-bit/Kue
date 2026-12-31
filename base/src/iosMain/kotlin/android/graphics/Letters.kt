// v2026.12.31
package android.graphics

import kotlin.math.ceil
import kue.base.Res
import kue.base.synchronized
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMetrics
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontSlant
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Rect
import org.jetbrains.skia.paragraph.Alignment
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.Paragraph
import org.jetbrains.skia.paragraph.ParagraphBuilder
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skia.paragraph.TextStyle
import org.jetbrains.skia.paragraph.TypefaceFontProvider
import platform.UIKit.UIFont
import platform.UIKit.UIFontDescriptor
import platform.UIKit.UIFontDescriptorFamilyAttribute
import platform.UIKit.UIFontDescriptorTraitBold
import platform.UIKit.UIFontDescriptorTraitItalic

/** The letters words are drawn in: the iPhone's own by their family, or the app's by the name they were taken in under. */
class Typeface internal constructor(internal val families: List<String>, val style: Int) {
    val isBold: Boolean
        get() = style and BOLD != 0

    val isItalic: Boolean
        get() = style and ITALIC != 0

    internal val how: FontStyle
        get() = FontStyle(if (isBold) 700 else 400, 5, if (isItalic) FontSlant.ITALIC else FontSlant.UPRIGHT)

    /** The same for the iPhone's own way of drawing words. */
    internal fun ui(size: Float): UIFont {
        val family = families.firstOrNull { UIFont.fontNamesForFamilyName(it).isNotEmpty() } ?: PLAIN.first()
        val plain = UIFontDescriptor.fontDescriptorWithFontAttributes(mapOf<Any?, Any?>(UIFontDescriptorFamilyAttribute to family))
        val bold = if (isBold) UIFontDescriptorTraitBold else 0u
        val traits = bold or if (isItalic) UIFontDescriptorTraitItalic else 0u
        val to = if (traits == 0u) plain else plain.fontDescriptorWithSymbolicTraits(traits) ?: plain
        return UIFont.fontWithDescriptor(to, size.toDouble())
    }

    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        const val ITALIC = 2
        const val BOLD_ITALIC = 3
        private val PLAIN = listOf("Helvetica Neue", "Helvetica")
        val SANS_SERIF = Typeface(PLAIN, NORMAL)
        val DEFAULT = SANS_SERIF
        val DEFAULT_BOLD = Typeface(PLAIN, BOLD)
        val SERIF = Typeface(listOf("Georgia", "Times New Roman"), NORMAL)
        val MONOSPACE = Typeface(listOf("Menlo", "Courier New"), NORMAL)

        fun create(family: Typeface?, style: Int): Typeface = Typeface((family ?: DEFAULT).families, style)

        fun create(family: String?, style: Int): Typeface =
            create(
                when {
                    family == null -> DEFAULT
                    family == "serif" -> SERIF
                    family == "monospace" -> MONOSPACE
                    else -> DEFAULT
                },
                style,
            )
    }
}

/** Words laid out for a picture. Signs the letters haven't got, such as emoji, come from the iPhone's own. */
internal object Letters {
    private val own = TypefaceFontProvider()
    private val all =
        FontCollection().apply {
            setAssetFontManager(own)
            setDefaultFontManager(FontMgr.default)
        }
    private val taken = HashMap<Int, Typeface>()

    /** One of the app's own fonts, by the number its code calls it by. */
    fun own(id: Int): Typeface? =
        synchronized(this) {
            taken[id]
                ?: FontMgr.default.makeFromData(Data.makeFromBytes(Res.font(id)))?.let {
                    own.registerTypeface(it, "kue-letters-$id")
                    val style = (if (it.isBold) Typeface.BOLD else 0) or (if (it.isItalic) Typeface.ITALIC else 0)
                    Typeface(listOf("kue-letters-$id"), style).also { t -> taken[id] = t }
                }
        }

    /** [text] in the letters of [p], no wider than [wide] and, unless [most] is 0, in no more lines than that. */
    fun laid(
        text: String,
        p: Paint,
        wide: Float,
        side: Alignment = Alignment.LEFT,
        spread: Float = 1f,
        more: Float = 0f,
        most: Int = 0,
        cut: Boolean = false,
    ): Paragraph =
        synchronized(this) {
            val face = p.typeface ?: Typeface.DEFAULT
            val words = TextStyle()
            words.setFontFamilies(face.families.toTypedArray())
            words.setFontStyle(if (p.isFakeBoldText) face.how.withWeight(700) else face.how)
            words.setFontSize(p.textSize)
            words.setForeground(p.skia)
            if (p.letterSpacing != 0f) words.setLetterSpacing(p.letterSpacing * p.textSize)
            // How far apart lines stand is told as a part of the letters' size, and Android's as a part of the line's.
            if (spread != 1f || more != 0f)
                words.setHeight((words.fontMetrics.let { it.descent - it.ascent } * spread + more) / p.textSize)
            val page = ParagraphStyle()
            page.alignment = side
            page.textStyle = words
            if (most > 0) page.maxLinesCount = most
            if (cut) page.ellipsis = "\u2026"
            ParagraphBuilder(page, all).pushStyle(words).addText(text).build().layout(wide)
        }

    private fun font(p: Paint): Font {
        val face = p.typeface ?: Typeface.DEFAULT
        return synchronized(this) { Font(all.findTypefaces(face.families.toTypedArray(), face.how).firstOrNull(), p.textSize) }
    }

    fun metrics(p: Paint): FontMetrics = font(p).metrics

    /** The box round the letters of one line, from where it starts. */
    fun box(text: String, p: Paint): Rect = font(p).measureText(text, p.skia)

    /** One line of it, as wide as it needs. */
    fun line(text: String, p: Paint): Paragraph =
        laid(text.replace('\n', ' '), p, Float.POSITIVE_INFINITY).let { it.layout(ceil(it.maxIntrinsicWidth) + 1) }
}
