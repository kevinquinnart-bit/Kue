// v2026.12.30
package art.kquinn.kueapp

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** An iPhone lets no app work another's player or ask it for its books, so Audible's stay in Audible, a tap away. */
object Audible {
    class Book(val title: String, val author: String = "", val done: Boolean = false) {
        val key: String
            get() = Catalogue.compact(title)
    }

    /** A spot kept in one of them. */
    class Mark(val key: String)

    val books: List<Book> = emptyList()
    val marks: List<Mark> = emptyList()
    const val on = false

    fun init(context: Context) {}

    fun join(context: Context) {}

    fun shown(on: Boolean) {}

    fun current(): Book? = null

    fun started(): List<Book> = emptyList()

    fun shared(context: Context, text: String): Boolean = false
}

object AudibleUi {
    /** Opens the Audible app, where the books bought there play; its App Store page when it isn't here. */
    @Composable
    internal fun Way(@Suppress("UNUSED_PARAMETER") open: () -> Unit) {
        val context = LocalContext.current
        val app = Books.Apps.all.first { it.name == "Audible" }
        Front.LinkRow(
            MoreIcons.HEADPHONES,
            app.name,
            app.what + if (Books.Apps.installed(context, app)) "" else " · get it on the App Store",
        ) {
            Books.Apps.open(context, app)
        }
    }

    @Composable internal fun BookRow(b: Audible.Book, onPlay: () -> Unit = {}) {}

    @Composable internal fun Page(back: () -> Unit, go: (Screen) -> Unit) {}
}

object AudiblePlayer {
    @Composable internal fun MarkRow(m: Audible.Mark, named: Boolean, went: () -> Unit) {}

    @Composable internal fun Page(back: () -> Unit, go: (Screen) -> Unit) {}

    @Composable internal fun Car(back: () -> Unit) {}
}
