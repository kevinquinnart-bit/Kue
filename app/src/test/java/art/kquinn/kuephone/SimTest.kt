// v2026.12.30
package art.kquinn.kuephone

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.telephony.TelephonyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** The SIM card panel: the order of its facts, its number put right by hand, and its contacts read either way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SimTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    /** Android 12's way: the SIM is turned away, as one that keeps its contacts in the newer phone book is. */
    private class Turned : ContentProvider() {
        override fun onCreate() = true

        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor =
            if ("elementary_files" in u.pathSegments && u.pathSegments.size < 4) MatrixCursor(p ?: emptyArray())
            else throw IllegalArgumentException("ADN is not supported for SIM with subscription ID 1")

        override fun getType(u: Uri): String? = null

        override fun insert(u: Uri, v: ContentValues?): Uri? = throw IllegalArgumentException("not supported")

        override fun delete(u: Uri, s: String?, a: Array<String>?): Int = throw IllegalArgumentException("no")

        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int =
            throw IllegalArgumentException("no")
    }

    /** The way before it, as Android's own does it: "tag='…' AND number='…'" cut up, not read as SQL. */
    private class Before12 : ContentProvider() {
        val kept = mutableListOf("O'Neill" to "028901", "Ann" to "028902", "" to "")

        override fun onCreate() = true

        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor =
            MatrixCursor(arrayOf("name", "number", "emails", "_id")).apply {
                kept.forEachIndexed { i, (n, d) -> addRow(arrayOf<Any?>(n, d, null, i)) }
            }

        override fun getType(u: Uri): String? = null

        override fun insert(u: Uri, v: ContentValues?): Uri? {
            kept += v!!.getAsString("tag") to v.getAsString("number")
            return u
        }

        override fun delete(u: Uri, s: String?, a: Array<String>?): Int {
            val parts = s!!.split(" AND ").associate { it.substringBefore("=") to it.substringAfter("=").trim('\'') }
            return if (kept.remove(parts["tag"]!! to parts["number"]!!)) 1 else 0
        }

        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int {
            val at = kept.indexOf(v!!.getAsString("tag") to v.getAsString("number"))
            if (at < 0) return 0
            kept[at] = v.getAsString("newTag") to v.getAsString("newNumber")
            return 1
        }
    }

    @Before
    fun allowed() =
        shadowOf(context as Application)
            .grantPermissions(
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.WRITE_CONTACTS,
                Manifest.permission.READ_PHONE_STATE,
            )

    @Test
    fun roamingComesUnderTheNetwork() {
        val tm = context.getSystemService(TelephonyManager::class.java)
        shadowOf(tm).apply {
            setSimState(TelephonyManager.SIM_STATE_READY)
            setNetworkOperatorName("SMARTY")
            setNetworkCountryIso("gb")
            setIsNetworkRoaming(true)
        }
        val facts = Sim.cards(context).single().facts
        val names = facts.map { it.first }
        assertEquals(names.toString(), names.indexOf("Network now") + 1, names.indexOf("In roaming"))
        assertEquals(names.toString(), names.indexOf("In roaming") + 1, names.indexOf("Country now"))
        assertEquals("Yes", facts.toMap()["In roaming"])
    }

    @Test
    fun aNumberTypedInIsKeptUntilPutBack() {
        assertNull(Sim.typed(context, 1))
        Sim.type(context, 1, "+447700900123")
        assertEquals("+447700900123", Sim.typed(context, 1))
        assertNull("another SIM has its own", Sim.typed(context, 2))
        Sim.type(context, 1, null)
        assertNull(Sim.typed(context, 1))
    }

    @Test
    fun onlyAFullNumberIsTaken() {
        assertEquals("+447700900123", Sim.own(" +44 7700 900 123 "))
        assertEquals("07700900123", Sim.own("07700-900123"))
        assertNull(Sim.own(""))
        assertNull(Sim.own("12345"))
        assertNull(Sim.own("1234567890123456"))
    }

    @Test
    fun contactsTurnedAwayTheNewWayAreReadAndChangedTheOlderWay() {
        val sim = Robolectric.buildContentProvider(Before12::class.java).create("icc").get()
        val new = Robolectric.buildContentProvider(Turned::class.java).create("com.android.simphonebook").get()
        ShadowContentResolver.registerProviderInternal("icc", sim)
        ShadowContentResolver.registerProviderInternal("com.android.simphonebook", new)

        fun read() = Sim.book(context, 1)
        val book = read()
        assertTrue(book.older)
        assertEquals(listOf("Ann", "O'Neill"), book.entries?.map { it.name })

        val ann = book.entries!![0]
        assertNull(Sim.keep(context, 1, ann, "Anna", "028903", book))
        assertNull(Sim.keep(context, 1, null, "Bob", "028904", book))
        assertEquals(listOf("Anna", "Bob", "O'Neill"), read().entries?.map { it.name })

        assertTrue(Sim.delete(context, read().entries!!.last()))
        assertEquals(listOf("Anna" to "028903", "Bob" to "028904"), read().entries?.map { it.name to it.number })
    }

    @Test
    fun noWayInSaysSo() = assertNull(Sim.book(context, 1).entries)
}
