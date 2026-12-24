// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** New apps found, whether KuePhone was running or not. */
class NewAppsTest {
    private fun a(pkg: String, name: String = "Main", unopened: Boolean = false, other: Boolean = false) =
        NewApps.App("$pkg/.$name" + if (other) "@10" else "", pkg, other, unopened)

    @Test
    fun theFirstTimeEveryAppIsFiledAndOnlyTheNewOnesGetIcons() {
        val p = NewApps.plan(listOf(a("old"), a("dream", unopened = true)), null, first = true, added = null)
        assertTrue(p.everything)
        assertEquals(listOf("dream/.Main"), p.icons)
    }

    @Test
    fun anAppPutOnWhileKuePhoneWasAwayIsFound() {
        val known = setOf("old/.Main")
        val p = NewApps.plan(listOf(a("old"), a("new")), known, first = true, added = null)
        assertEquals(listOf("new/.Main"), p.fresh)
        assertEquals(listOf("new/.Main"), p.icons)
        assertFalse(p.everything)
        // Dealt with: nothing more, so an icon taken off doesn't come back.
        assertTrue(
            NewApps.plan(listOf(a("old"), a("new")), known + p.fresh, first = true, added = "new").fresh.isEmpty()
        )
    }

    @Test
    fun anUpdateThatRenamesItsScreenIsFiledButGetsNoNewIcon() {
        val p = NewApps.plan(listOf(a("bolt", "NewHome")), setOf("bolt/.Main"), first = true, added = null)
        assertEquals(listOf("bolt/.NewHome"), p.fresh)
        assertTrue(p.icons.isEmpty())
    }

    @Test
    fun oneIconAnAppNoneForTheWorkCopyAndOnlyTheAddedOneOnAnotherProfile() {
        val all = listOf(a("x"), a("x", "Second"), a("x", other = true), a("y"))
        val p = NewApps.plan(all, emptySet(), first = true, added = null)
        assertEquals(listOf("x/.Main", "y/.Main"), p.icons)
        assertEquals(4, p.fresh.size)
        assertEquals(listOf("y/.Main"), NewApps.plan(all, null, first = false, added = "y").fresh)
        assertTrue(NewApps.plan(all, null, first = false, added = null).fresh.isEmpty())
    }

    @Test
    fun nothingGoesOnTheSimpleHomeScreen() {
        val all = listOf(a("old"), a("new", unopened = true))
        for (first in listOf(true, false)) for (known in listOf(null, setOf("old/.Main"))) {
            val p = NewApps.plan(all, known, first, added = "new", simple = true)
            assertTrue(p.fresh.isEmpty() && p.icons.isEmpty() && !p.everything)
        }
        // Back on the first home screen it is still new, so it is filed there.
        assertEquals(listOf("new/.Main"), NewApps.plan(all, setOf("old/.Main"), first = true, added = null).fresh)
    }
}
