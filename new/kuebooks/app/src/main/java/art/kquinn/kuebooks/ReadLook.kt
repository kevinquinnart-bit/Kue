// v2026.12.30.3
package art.kquinn.kuebooks

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.google.gson.Gson

/** How an open book looks, the same for every book: chosen in the reader, kept on the phone. */
data class Looks(
    /** Of the letters, per cent. */
    val size: Int = 110,
    val letters: String = "book",
    val page: String = "night",
    /** The same for PDFs and comics, whose own colours are mostly best. */
    val pictures: String = "white",
    /** Space between lines, 0 close to 3 wide. */
    val spacing: Int = 1,
    /** Space at the sides, 0 narrow to 3 wide. */
    val margin: Int = 1,
    /** Both edges of the words straight. */
    val straight: Boolean = false,
    /** The start of each word heavier. */
    val leads: Boolean = false,
    /** All but a few lines dimmed. */
    val ruler: Boolean = false,
    /** Of the screen, 0.02 to 1; below 0 as the phone has it. */
    val light: Float = -1f,
    /** The volume buttons turn the page. */
    val volume: Boolean = false,
    /** The screen stays on while a book is open. */
    val awake: Boolean = true,
    /** A touch near the edge turns the page. */
    val edges: Boolean = true,
    /** The time and the phone's own signs are away while only the page shows. */
    val whole: Boolean = true,
)

/** The look chosen, and what it is made of. */
object ReadLook {
    /** A colour of page: what it is called, the page, the words, and links on it. */
    class Paper(val id: String, val name: String, val page: Long, val ink: Long, val link: String) {
        val dark: Boolean
            get() = (page shr 8 and 0xFF) < 0x80
    }

    val papers =
        listOf(
            Paper("night", "Night", 0xFF0E1626, 0xFFE8EDF5, "#5CCEFF"),
            Paper("black", "Black", 0xFF000000, 0xFFC9CED8, "#5CCEFF"),
            Paper("dusk", "Dusk", 0xFF2B2E33, 0xFFD9DADB, "#7FD3FF"),
            Paper("paper", "Paper", 0xFFF6F1E7, 0xFF2A2520, "#0A6C9B"),
            Paper("sepia", "Sepia", 0xFFEAD9B8, 0xFF41301C, "#7A4A12"),
            Paper("mint", "Mint", 0xFFD5E8D4, 0xFF1F2F22, "#0B6B4A"),
            Paper("white", "White", 0xFFFFFFFF, 0xFF16181C, "#0A6CC4"),
        )

    /** A kind of letters. [file]: its name among the app's own fonts, or "" for one the phone has. */
    class Letters(val id: String, val name: String, val css: String, val file: String = "", val slanted: Boolean = true)

    val letters =
        listOf(
            Letters("book", "Book", "Georgia,'Noto Serif',serif"),
            Letters("literata", "Literata", "Literata,serif", "literata"),
            Letters("plain", "Plain", "Poppins,sans-serif"),
            Letters("clear", "Clear", "Atkinson,sans-serif", "atkinson-hyperlegible"),
            Letters("easy", "Easy", "Lexend,sans-serif", "lexend", slanted = false),
            Letters("dyslexia", "Dyslexia", "OpenDyslexic,sans-serif", "opendyslexic", slanted = false),
        )

    val SIZES = 70..260
    private val lineHeights = listOf("1.4", "1.65", "1.9", "2.2")
    private val sides = listOf(12, 22, 34, 48)

    var now by mutableStateOf(Looks())
        private set

    val paper: Paper
        get() = papers.firstOrNull { it.id == now.page } ?: papers.first()

    val page: Color
        get() = Color(paper.page)

    val ink: Color
        get() = Color(paper.ink)

    private val gson = Gson()

    private fun prefs(c: Context) = c.getSharedPreferences("reader", Context.MODE_PRIVATE)

    fun init(c: Context) {
        val p = prefs(c)
        val kept = runCatching { gson.fromJson(p.getString("looks", null), Looks::class.java) }.getOrNull()
        now =
            kept
                // As it was chosen before there was more to choose.
                ?: Looks(
                    size = p.getInt("size", 110),
                    page = listOf("night", "paper", "black").getOrElse(p.getInt("theme", 0)) { "night" },
                    letters = if (p.getBoolean("serif", true)) "book" else "plain",
                )
    }

    fun choose(c: Context, to: Looks) {
        now = to.copy(size = to.size.coerceIn(SIZES))
        prefs(c).edit().putString("looks", gson.toJson(now)).apply()
    }

    private fun hex(c: Long) = "#%06X".format(c and 0xFFFFFF)

    private const val FACE = "@font-face{font-family:'%s';src:url('file:///android_asset/fonts/%s.woff2');%s}"

    private fun faces(l: Letters): String {
        if (l.file.isEmpty())
            return "@font-face{font-family:'Poppins';src:url('file:///android_res/font/poppins_regular.ttf');}"
        val name = l.css.substringBefore(',')
        return FACE.format(name, l.file + "-400-normal", "font-weight:400;") +
            FACE.format(name, l.file + "-700-normal", "font-weight:700;") +
            if (l.slanted) FACE.format(name, l.file + "-400-italic", "font-style:italic;") else ""
    }

    /** What lies over the words doesn't take their look. */
    private const val OVER =
        ".kue-over{position:absolute !important;left:0 !important;top:0 !important;width:0 !important;" +
            "height:0 !important;margin:0 !important;padding:0 !important;pointer-events:none;z-index:2147483000;}" +
            ".kue-over,.kue-over *{max-width:none !important;}.kue-over div{position:absolute;border-radius:3px;}"

    /** How a chapter looks: the reader's own page colour, letters and size, over whatever the book says. */
    fun css(layout: Layout, l: Looks = now): String {
        val p = papers.firstOrNull { it.id == l.page } ?: papers.first()
        val page = hex(p.page)
        // A page the book draws itself keeps its own look.
        if (layout == Layout.DRAWN) return "html{background:$page !important;overflow:hidden !important;}$OVER"
        val face = letters.firstOrNull { it.id == l.letters } ?: letters.first()
        val side = sides[l.margin.coerceIn(sides.indices)]
        val words =
            "html,body{background:$page !important;color:${hex(p.ink)} !important;}" +
                "body{font-size:${l.size}% !important;line-height:${lineHeights[l.spacing.coerceIn(lineHeights.indices)]} " +
                "!important;font-family:${face.css} !important;margin:0 !important;word-wrap:break-word;" +
                "-webkit-text-size-adjust:none;}" +
                "p,li,blockquote,dd,div{line-height:inherit !important;font-family:inherit !important;}" +
                (if (l.straight) "p,li,blockquote,dd{text-align:justify !important;hyphens:auto !important;}" else "") +
                "*{color:inherit !important;background-color:transparent !important;max-width:100% !important;}" +
                (if (l.size > BIG) "h1,h2,h3{font-size:min(1.4em,${if (face.id == "dyslexia") 8 else 9}vw) !important;}"
                else "") +
                "img,svg{height:auto !important;}a{color:${p.link} !important;}" +
                ".kue-lead{font-weight:700 !important;}::selection{background:rgba(92,206,255,0.4) !important;}" +
                faces(face) +
                OVER
        if (layout == Layout.SCROLLED)
            return words + "body{position:relative !important;padding:18px ${side}px 120px !important;}"
        // Columns as wide as the screen and as tall, side by side: each is a page.
        return words +
            "html{width:100vw !important;height:100vh !important;margin:0 !important;padding:0 !important;" +
            "overflow:hidden !important;columns:auto !important;}" +
            "body{box-sizing:border-box !important;position:static !important;float:none !important;" +
            "width:100vw !important;max-width:none !important;height:100vh !important;min-height:0 !important;" +
            "max-height:none !important;padding:20px ${side}px 24px !important;border:0 !important;" +
            "overflow:visible !important;column-count:auto !important;" +
            "column-width:calc(100vw - ${2 * side}px) !important;" +
            "column-gap:${2 * side}px !important;column-fill:auto !important;column-rule:none !important;" +
            "transform-origin:0 0 !important;}" +
            "img,svg,video{max-height:calc(100vh - 60px) !important;object-fit:contain;break-inside:avoid;}" +
            "h1,h2,h3,h4,h5,h6{break-after:avoid;}p{orphans:2;widows:2;}td,th{overflow-wrap:anywhere;}" +
            "pre{white-space:pre-wrap !important;overflow:visible !important;}"
    }

    /** The colours the words being read aloud are lit in: the sentence, and the word. */
    val spoken: Pair<String, String>
        get() =
            if (paper.dark) "rgba(92,206,255,0.20)" to "rgba(255,210,63,0.45)"
            else "rgba(20,140,200,0.16)" to "rgba(255,190,0,0.50)"

    const val FOUND = "rgba(255,140,60,0.50)"

    /** Beyond this, in parts of a hundred, a heading as much larger again would be broken in the middle of a word. */
    private const val BIG = 140
}
