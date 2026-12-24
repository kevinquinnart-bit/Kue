// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Nuvio account: reading its add-on list, and what is sent back to save it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NuvioTest {
    @Test
    fun readsTheListInItsOrder() {
        val rows =
            Nuvio.rowsOf(
                """[{"url":"https://b.example/manifest.json","name":"B","enabled":false,"sort_order":1},
               {"url":"https://a.example/x/manifest.json","name":"A","enabled":true,"sort_order":0},
               {"name":"no link"}]"""
            )
        assertEquals(listOf("A", "B"), rows.map { it.name })
        assertEquals(false, rows[1].enabled)
        assertEquals("https://a.example/x", Stremio.baseOf(rows[0].url))
    }

    @Test
    fun unreadableListIsEmpty() {
        assertTrue(Nuvio.rowsOf("{\"message\":\"no\"}").isEmpty())
    }

    @Test
    fun saveSendsTheWholeListAsNuvioDoes() {
        val o =
            Nuvio.saveRequest(
                listOf(Nuvio.Row("https://a.example/manifest.json", "A", true, 0)),
                "kuetv-abcdefghijklmnopqrstuvwxyz012345",
            )
        assertEquals(1, o.get("p_profile_id").asInt)
        assertEquals("kuetv-abcdefghijklmnopqrstuvwxyz012345", o.get("p_origin_client_id").asString)
        val a = o.getAsJsonArray("p_addons")[0].asJsonObject
        assertEquals("https://a.example/manifest.json", a.get("url").asString)
        assertEquals(0, a.get("sort_order").asInt)
        assertEquals(true, a.get("enabled").asBoolean)
    }

    @Test
    fun saysWhichAccountTheyWentFrom() {
        assertEquals(
            "Nothing new to add. Removed, as they're gone from Nuvio: X.",
            Stremio.say(Stremio.Brought(emptyList(), emptyList(), emptyList(), listOf("X")), "Nuvio"),
        )
    }
}
