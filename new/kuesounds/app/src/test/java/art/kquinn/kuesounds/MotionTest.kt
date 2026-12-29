// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/** The numbers in a line roll from old to new; times and version numbers are left alone. */
class MotionTest {
    @Test
    fun numbersRollHalfway() {
        assertEquals("38 of 329", Motion.blend("36 of 329", "40 of 329", 0.5f))
        assertEquals(
            "Finished 11:19 · 2,609 fixed · 3 to check",
            Motion.blend(
                "Finished 11:19 · 2,600 fixed · 3 to check",
                "Finished 11:19 · 2,618 fixed · 3 to check",
                0.5f,
            ),
        )
        assertEquals("Step 2 of 4", Motion.blend("Step 1 of 4", "Step 2 of 4", 1f))
    }

    @Test
    fun aDifferentLineShowsAtOnce() {
        assertEquals("Finished 11:20 · 9 fixed", Motion.blend("Working 3 of 5", "Finished 11:20 · 9 fixed", 0.5f))
    }
}
