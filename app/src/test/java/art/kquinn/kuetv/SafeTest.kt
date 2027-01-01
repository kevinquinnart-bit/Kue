// v2027.1.1
package art.kquinn.kuetv

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sign-ins are kept locked, nothing is lost by locking them, and nothing of them is left to read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val before = Safe.guard

    /** A key store that can be made to fail, or to have lost its key. */
    private class Store : Safe.Guard {
        var secret: ByteArray? = Sealed.bytes(32)
        var works = true

        private fun key() = if (works) secret ?: throw IOException("no key") else throw IOException("busy")

        override fun lock(key: ByteArray) = Sealed.seal(key(), key, "key")

        override fun unlock(locked: ByteArray) = Sealed.open(key(), locked, "key") ?: throw IOException("wrong key")

        override fun holds() = secret != null

        override fun forget() {
            secret = Sealed.bytes(32)
        }
    }

    private val store = Store()

    @Before
    fun start() {
        Safe.guard = store
        restart()
    }

    @After
    fun end() {
        Safe.guard = before
        restart()
    }

    /** As if KueTV had been closed and opened again. */
    private fun restart() {
        Safe.javaClass.getDeclaredField("app").apply { isAccessible = true }.set(Safe, null)
    }

    private fun plain(name: String) = app.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** Everything KueTV has on the device, as whoever copied it would see it. */
    private fun everything(): String =
        File(app.applicationInfo.dataDir)
            .walk()
            .filter { it.isFile }
            .joinToString("\n") { it.name + "\n" + it.readText(Charsets.ISO_8859_1) }

    private val account = Account("http://tv.example:8080", "anna", "s3cretPass", "")

    @Test
    fun aSignInIsLockedAndOpensAgain() {
        AccountStore.save(app, account)
        assertEquals(account, AccountStore.load(app))
        restart()
        assertEquals(account, AccountStore.load(app))
        plain("account").edit().commit()
        assertFalse("nothing of it can be read", "s3cretPass" in everything() || "tv.example" in everything())
    }

    @Test
    fun whatWasKeptBeforeIsLockedOnce() {
        plain("account").edit().putString("server", "http://tv.example").putString("user", "anna").commit()
        plain("account").edit().putString("pass", "s3cretPass").putString("playlist", "").commit()
        plain("positions").edit().putLong("123", 61_000L).putString("p.123", "61000,90000,5").commit()
        plain("combined").edit().putStringSet("on", setOf("a", "b")).commit()
        plain("drive").edit().putInt("n", 3).putBoolean("b", true).putFloat("f", 1.5f).commit()
        assertEquals("s3cretPass", AccountStore.load(app).pass)
        assertEquals(61_000L, Safe.prefs(app, "positions").getLong("123", 0))
        assertEquals(setOf("a", "b"), Safe.prefs(app, "combined").getStringSet("on", null))
        val drive = Safe.prefs(app, "drive")
        assertEquals(mapOf("n" to 3, "b" to true, "f" to 1.5f), drive.all)
        for (name in listOf("account", "positions", "combined", "drive")) assertEquals(
            name,
            setOf("locked"),
            plain(name).all.keys,
        )
        assertFalse("s3cretPass" in everything())
        restart()
        assertEquals("s3cretPass", AccountStore.load(app).pass)
        assertEquals(61_000L, Safe.prefs(app, "positions").getLong("123", 0))
    }

    @Test
    fun changesAreMadeAsInAnySettingsFile() {
        val p = Safe.prefs(app, "sync")
        p.edit().putString("a", "1").putString("b", "2").apply()
        p.edit().remove("a").putString("c", null).putInt("d", 4).apply()
        assertEquals(mapOf("b" to "2", "d" to 4), p.all)
        p.edit().putString("e", "5").clear().apply()
        assertEquals("cleared first, whatever the order", mapOf("e" to "5"), p.all)
        restart()
        assertEquals(mapOf("e" to "5"), Safe.prefs(app, "sync").all)
        assertNull(p.getString("none", null))
    }

    @Test
    fun withTheKeyNotGivenNothingIsLost() {
        AccountStore.save(app, account)
        store.works = false
        restart()
        assertFalse("nothing to read", AccountStore.load(app).isSet)
        assertTrue(Safe.shut)
        // What is set meanwhile lasts only as long as KueTV is open, and no backup is made of it.
        AccountStore.save(app, Account("http://other.example", "b", "c", ""))
        assertEquals("http://other.example", AccountStore.load(app).server)
        AutoBackup.keep(app, "{}")
        assertFalse(File(app.filesDir, "phone-backup.json").exists())
        store.works = true
        restart()
        Safe.ready(app)
        assertFalse(Safe.shut)
        assertEquals("as it was", account, AccountStore.load(app))
    }

    @Test
    fun aKeyThatIsGoneIsReplaced() {
        AccountStore.save(app, account)
        store.secret = null
        restart()
        store.secret = null
        assertFalse(AccountStore.load(app).isSet)
        assertFalse("started afresh at once: it will never open", Safe.shut)
        AccountStore.save(app, account)
        restart()
        assertEquals(account, AccountStore.load(app))
    }

    @Test
    fun aKeyNeverGivenIsGivenUpInTheEnd() {
        AccountStore.save(app, account)
        store.secret = Sealed.bytes(32)
        repeat(4) {
            restart()
            AccountStore.load(app)
            assertTrue("start ${it + 1}", Safe.shut)
        }
        restart()
        AccountStore.load(app)
        assertFalse(Safe.shut)
        AccountStore.save(app, account)
        restart()
        assertEquals(account, AccountStore.load(app))
    }

    @Test
    fun aDeviceWithNoKeyStoreKeepsThemAsTheyAre() {
        store.works = false
        AccountStore.save(app, account)
        assertFalse(Safe.shut)
        restart()
        assertEquals(account, AccountStore.load(app))
        assertEquals("s3cretPass", plain("account").getString("pass", ""))
    }

    private fun library() =
        Library(
            listOf(Category("1", "UK")),
            List(300) { Channel("$it", "Channel $it", "", "1", "http://tv.example/live/anna/s3cretPass/$it.ts", 0) },
            listOf(Category("2", "All")),
            listOf(Film("f", "A Film", "", "2", "http://tv.example/movie/anna/s3cretPass/f.mkv")),
            account = account,
        )

    @Test
    fun theListsAreLocked() {
        Safe.ready(app)
        val file = LibraryCache.file(app)
        LibraryCache.write(file, account, library())
        assertTrue(Safe.isLocked(file))
        assertEquals(300, LibraryCache.read(file, account)!!.library.channels.size)
        assertEquals("A Film", LibraryCache.read(file, account)!!.library.films[0].name)
        restart()
        store.works = false
        Safe.ready(app)
        assertNull("fetched again", LibraryCache.read(file, account))
    }

    @Test
    fun listsKeptBeforeAreReadAndThenLocked() {
        store.works = false
        Safe.ready(app)
        val file = LibraryCache.file(app)
        LibraryCache.write(file, account, library(), 5_000L)
        assertFalse(Safe.isLocked(file))
        store.works = true
        restart()
        Safe.ready(app)
        assertEquals(5_000L, LibraryCache.read(file, account)!!.at)
        val until = System.currentTimeMillis() + 10_000
        while (!Safe.isLocked(file) && System.currentTimeMillis() < until) Thread.sleep(20)
        assertTrue(Safe.isLocked(file))
        assertEquals(5_000L, LibraryCache.read(file, account)!!.at)
    }

    @Test
    fun androidsBackupIsReadableOnlyWhileItIsCopied() {
        val parts = Backup.pack(mapOf("account" to "http://tv.example\nanna\ns3cretPass\n"))
        val readable = File(app.filesDir, "phone-backup.json")
        readable.writeText("from before")
        AutoBackup.keep(app, parts)
        assertFalse(readable.exists())
        assertFalse("s3cretPass" in everything())
        var copied = ""
        AutoBackup.lend(app) { copied = readable.readText() }
        assertEquals(parts, copied)
        assertFalse("gone again", readable.exists())
        // On a new device there is only what was copied.
        File(app.filesDir, "phone-backup.locked").delete()
        app.getSharedPreferences("auto_backup", Context.MODE_PRIVATE).edit().clear().commit()
        readable.writeText(copied)
        assertEquals(parts, AutoBackup.waiting(app))
    }
}
