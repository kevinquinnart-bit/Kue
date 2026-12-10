package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfilesTest {
    private val work = Profiles.Profile("Work", from = 9 * 60, to = 17 * 60 + 30, days = Profiles.WEEKDAYS)
    private val bed = Profiles.Profile("Bedtime", from = 22 * 60, to = 7 * 60, days = Profiles.EVERY_DAY - (1 shl 5))
    private val list = listOf(Profiles.Profile("Home"), work, bed)

    @Test
    fun theTimedProfileForNow() {
        assertEquals("Work", Profiles.due(list, 0, 10 * 60))        // Monday 10:00
        assertNull(Profiles.due(list, 5, 10 * 60))                  // Saturday 10:00: no work
        assertNull(Profiles.due(list, 0, 17 * 60 + 30))             // Monday 17:30: work has ended
        assertEquals("Bedtime", Profiles.due(list, 0, 23 * 60))     // Monday 23:00
        assertEquals("Bedtime", Profiles.due(list, 1, 6 * 60))      // Tuesday 6:00, from Monday night
        assertNull(Profiles.due(list, 5, 23 * 60))                  // Saturday night is off
        assertNull(Profiles.due(list, 6, 3 * 60))                   // Sunday 3:00 started on Saturday: off
        assertEquals("Bedtime", Profiles.due(list, 0, 3 * 60))      // Monday 3:00 started on Sunday
    }

    @Test
    fun savedAndReadBack() {
        assertEquals(list, Profiles.fromJson(Profiles.toJson(list)))
        assertEquals(emptyList<Profiles.Profile>(), Profiles.fromJson("not json"))
        assertEquals("9:00 to 17:30, weekdays", Profiles.describe(work))
        assertEquals("By hand only", Profiles.describe(Profiles.Profile("Home")))
    }
}
