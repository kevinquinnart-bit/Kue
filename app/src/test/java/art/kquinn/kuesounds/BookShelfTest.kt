// v2026.12.30
package art.kquinn.kuesounds

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.FileNotFoundException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What KueBooks is told of the audiobooks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BookShelfTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val shelf = Uri.parse("content://art.kquinn.kuesounds.books/audiobooks")

    private fun cover(id: String) = Uri.parse("content://art.kquinn.kuesounds.books/cover").buildUpon().appendPath(id)

    @Test
    fun audiobooksForTheShelf() {
        val picture = File(app.filesDir, "art/emma.jpg").apply { parentFile!!.mkdirs() }
        picture.writeBytes(byteArrayOf(1, 2, 3))
        File(app.filesDir, "books.json")
            .writeText(
                """{ "books": [
                { "id": "d:1/a", "title": "Emma", "author": "Jane Austen", "kind": "audio", "cover": "${picture.path}",
                  "parts": [{ "src": "drive:1", "ms": 1000 }, { "src": "drive:2", "ms": 3000 }] },
                { "id": "d:2", "title": "Persuasion", "kind": "audio", "cover": "https://example.com/p.jpg",
                  "parts": [{ "src": "drive:3", "ms": 1000 }] },
                { "id": "d:5", "title": "Documents", "author": "KueVault", "kind": "audio",
                  "parts": [{ "src": "drive:5" }] },
                { "id": "d:6", "title": "KueVault", "kind": "audio", "parts": [{ "src": "drive:6" }] },
                { "id": "d:7", "title": "eBooks", "author": "Somebody", "kind": "audio", "from": "Drive",
                  "parts": [{ "src": "drive:7" }, { "src": "drive:8" }] },
                { "id": "d:8", "title": "Horses", "author": "Maeve Example", "kind": "audio", "from": "Drive",
                  "parts": [{ "src": "drive:9" }] },
                { "id": "d:9", "title": "Horses", "author": "Maeve Example", "kind": "audio", "from": "Drive", "sound": true,
                  "parts": [{ "src": "drive:10" }] },
                { "id": "d:10", "title": "Rinsed", "kind": "audio", "from": "Drive", "parts": [{ "src": "drive:11" }] },
                { "id": "e:4", "title": "Horses", "author": "Maeve Example", "kind": "pdf", "src": "drive:12" },
                { "id": "e:3", "title": "Read, not heard", "kind": "epub", "src": "drive:4" },
                { "id": "d:4", "title": "Nothing in it", "kind": "audio" }
            ] }"""
            )
        app.getSharedPreferences("book-places", 0).edit().putString("d:1/a", "0|500|0|10|0|1").commit()
        // Heard further on another device, and not yet opened here.
        File(app.filesDir, "changes.json")
            .writeText("""{ "book:pos:d:1/a": { "value": "1|1000|0|20|0|1", "at": 20 } }""")
        Robolectric.buildContentProvider(BookShelfProvider::class.java).create("art.kquinn.kuesounds.books")

        val told = ArrayList<List<String>>()
        app.contentResolver.query(shelf, null, null, null, null)!!.use { c ->
            assertEquals(
                listOf("id", "title", "author", "cover", "heard", "at", "done", "sound"),
                c.columnNames.toList(),
            )
            while (c.moveToNext()) told += (0 until c.columnCount).map { c.getString(it) }
        }
        // One of papers and pictures, kept from before that was looked at, is not among them.
        assertEquals(listOf("d:1/a", "d:2", "d:9", "d:10"), told.map { it[0] })
        assertEquals(listOf("1", "1", "1", "0"), told.map { it[7] })
        assertEquals("Emma", told[0][1])
        assertTrue(told[0][3], told[0][3].startsWith("here emma.jpg "))
        assertEquals(listOf("0.5", "20", "0", "1"), told[0].drop(4))
        assertEquals("https://example.com/p.jpg", told[1][3])

        val bytes = app.contentResolver.openInputStream(cover("d:1/a").build())!!.use { it.readBytes() }
        assertArrayEquals(byteArrayOf(1, 2, 3), bytes)
        for (none in listOf("d:2", "../books.json", "nobody's")) assertThrows(FileNotFoundException::class.java) {
            app.contentResolver.openInputStream(cover(none).build())
        }
    }
}
