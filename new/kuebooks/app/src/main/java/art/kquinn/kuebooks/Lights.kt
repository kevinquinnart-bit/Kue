// v2026.12.30
package art.kquinn.kuebooks

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale
import java.util.UUID

/** A spot in a chapter or on a page of a PDF: which line of words, and which letter of it. */
data class Spot(val line: Int = 0, val at: Int = 0)

/** Words picked out by a finger. [top] and [bottom]: where on the screen they are, 0 to 1. */
data class Chosen(val from: Spot, val to: Spot, val text: String, val top: Float, val bottom: Float)

/** Words highlighted in chapter or page [part], with a [note] or "". */
data class Light(
    val id: String = UUID.randomUUID().toString(),
    val part: Int = 0,
    val from: Spot = Spot(),
    val to: Spot = Spot(),
    val text: String = "",
    val colour: String = "yellow",
    val note: String = "",
    /** The chapter's name. */
    val name: String = "",
    val at: Long = 0,
    /** On a page of a PDF: where the words are, a box for each row (left, top, right, foot), in parts of the page. */
    val boxes: List<List<Float>> = emptyList(),
)

/** The highlights and notes of each book; kept on the phone (in Android's own backup). */
object Lights {
    /** A colour to highlight in. [line]: a line under the words. */
    class Ink(val id: String, val name: String, val colour: Color, val line: Boolean = false) {
        fun css(alpha: Float): String =
            "rgba(%d,%d,%d,%.2f)"
                .format(
                    Locale.ROOT,
                    (colour.red * 255).toInt(),
                    (colour.green * 255).toInt(),
                    (colour.blue * 255).toInt(),
                    alpha,
                )
    }

    val inks =
        listOf(
            Ink("yellow", "Yellow", Color(0xFFFFD23F)),
            Ink("green", "Green", Color(0xFF66BB6A)),
            Ink("blue", "Blue", Color(0xFF5CCEFF)),
            Ink("pink", "Pink", Color(0xFFFF7EB6)),
            Ink("orange", "Orange", Color(0xFFFF9F43)),
            Ink("line", "Underline", Color(0xFFE5534B), line = true),
        )

    fun ink(id: String): Ink = inks.firstOrNull { it.id == id } ?: inks.first()

    private val gson = Gson()

    /** Changes with every change, for what shows them. */
    var changes by mutableStateOf(0)
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("lights", Context.MODE_PRIVATE)

    fun of(c: Context, book: String): List<Light> = runCatching {
        gson.fromJson<List<Light>>(prefs(c).getString(book, null), object : TypeToken<List<Light>>() {}.type)
    }
        .getOrNull()
        .orEmpty()

    /** Keeps [light], new or changed. */
    fun keep(c: Context, book: String, light: Light) = save(c, book, of(c, book).filter { it.id != light.id } + light)

    fun remove(c: Context, book: String, id: String) = save(c, book, of(c, book).filter { it.id != id })

    private fun save(c: Context, book: String, all: List<Light>) {
        prefs(c).edit().putString(book, gson.toJson(inOrder(all))).apply()
        changes++
    }

    /** As they come in the book. */
    fun inOrder(all: List<Light>): List<Light> =
        all.sortedWith(compareBy({ it.part }, { it.from.line }, { it.from.at }))

    /** What the web page is told of the highlights in a chapter. */
    fun forPage(all: List<Light>, dark: Boolean): String =
        gson.toJson(
            all.map {
                val ink = ink(it.colour)
                mapOf(
                    "id" to it.id,
                    "line" to it.from.line,
                    "at" to it.from.at,
                    "lineTo" to it.to.line,
                    "atTo" to it.to.at,
                    "colour" to ink.css(if (ink.line) 0.9f else if (dark) DARK else BRIGHT),
                    "strong" to ink.css(1f),
                    "under" to ink.line,
                    "note" to it.note.isNotEmpty(),
                )
            }
        )

    /** How strong a highlight is on a dark page, and on a bright one. */
    const val DARK = 0.34f
    const val BRIGHT = 0.5f

    /** All of a book's highlights, notes and bookmarks as words to share. */
    fun asText(book: Book, lights: List<Light>, marks: List<Mark>): String = buildString {
        append(book.title)
        if (book.author.isNotBlank()) append(" by ").append(book.author)
        append('\n')
        var part = -1
        for (l in inOrder(lights)) {
            if (l.part != part) append('\n').append(l.name).append('\n')
            part = l.part
            append("\n\u201C").append(l.text.trim()).append("\u201D\n")
            if (l.note.isNotEmpty()) append("Note: ").append(l.note).append('\n')
        }
        if (marks.isNotEmpty()) {
            append("\nBookmarks\n")
            for (m in marks) append(m.name).append('\n')
        }
    }
}
