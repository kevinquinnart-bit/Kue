// v2026.12.30
package art.kquinn.kuediary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The name on the cover: initials stand out, and a long name is on two lines. */
class CoverTest {
    @Test
    fun initialsAreToldFromAName() {
        for (it in listOf("KQ", "K.Q.", "K Q", "K & Q", "J.R.R.")) assertTrue(it, Cover.initials(it))
        for (it in listOf("Kevin", "Mary's", "Kevin Quinn")) assertFalse(it, Cover.initials(it))
    }

    @Test
    fun aLongNameIsCutAtTheWordNearestItsMiddle() {
        assertEquals("Alexandra\nPenhaligon-Whitmore", Cover.halves("Alexandra Penhaligon-Whitmore"))
        assertEquals("Mary Anne\nO'Sullivan", Cover.halves("Mary Anne O'Sullivan"))
        assertNull(Cover.halves("Kevin"))
        assertNull(Cover.halves(""))
    }
}
