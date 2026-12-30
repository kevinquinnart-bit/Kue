// v2026.12.30
package art.kquinn.kuesounds

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What older versions left on the list: folders named only for books, taken for audiobooks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NamelessBooksTest {
    private val c: Context = ApplicationProvider.getApplicationContext()

    private fun heard(id: String, title: String, vararg files: String) =
        Books.Book(id = id, title = title, parts = files.map { Books.Part(src = "drive:$it") }, from = "Drive")

    @Test
    fun theyAreTakenOffAndStayOff() {
        val books =
            listOf(
                heard("d:rinsed", "Rinsed", "1"),
                heard("d:ebooks", "eBooks", "2", "3"),
                heard("d:audiobook", "Audiobook", "4"),
                Books.Book(id = "e:5", title = "Books", kind = "epub", src = "drive:5", from = "Drive"),
            )
        File(c.filesDir, "books.json").writeText("{\"books\":" + Gson().toJson(books) + "}")
        Books.init(c)
        assertEquals(listOf("d:rinsed", "e:5"), Books.books.map { it.id })
        // Nor does any of their files come back as a book of its own.
        assertTrue(Books.takenOff().containsAll(listOf("d:ebooks", "d:audiobook", "f:2", "f:3", "f:4")))
    }
}
