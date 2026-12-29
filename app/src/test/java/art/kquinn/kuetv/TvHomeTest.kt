// v2026.12.29
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which home screens are switched off when KueTV becomes the TV's home screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvHomeTest {
    @Test
    fun googleTvHomesGoTheSettingsStay() {
        // The home screens a TCL Google TV listed, as the TV's debugging lists them.
        val answer =
            """
            com.google.android.apps.tv.launcherx/.home.HomeActivity
            com.google.android.tungsten.setupwraith/.RecoveryActivity
            com.android.tv.settings/.FallbackHome
            art.kquinn.kuetv/.TvHome
            """
                .trimIndent()
        assertEquals(
            listOf("com.google.android.apps.tv.launcherx", "com.google.android.tungsten.setupwraith"),
            TvHome.othersIn(answer),
        )
    }

    @Test
    fun nothingElseNothingSwitchedOff() {
        assertEquals(
            emptyList<String>(),
            TvHome.othersIn("art.kquinn.kuetv/.TvHome\ncom.android.tv.settings/.FallbackHome"),
        )
    }
}

/** People found from part of their name. */
class PeopleSearchTest {
    private val answer =
        """{"search":[
      {"id":"Q2263","label":"Tom Hanks","description":"American actor and filmmaker (born 1956)"},
      {"id":"Q999","label":"Tom Hankins","description":"British politician"},
      {"id":"Q1001","label":"Colin Hanks","description":"American actor"},
      {"id":"Q2263","label":"Tom Hanks","description":"American actor and filmmaker (born 1956)"}
    ]}"""

    @Test
    fun partOfTheLastNameFindsHim() {
        assertEquals(listOf("Tom Hanks"), Credits.pickPeople(answer, "tom hank").map { it.name })
    }

    @Test
    fun lastNameAloneFindsEveryActor() {
        assertEquals(listOf("Tom Hanks", "Colin Hanks"), Credits.pickPeople(answer, "hanks").map { it.name })
    }

    @Test
    fun accentsDontMatter() {
        assertEquals(listOf("penelope", "cruz"), Credits.nameWords("Penélope Cruz"))
    }
}

/** The lists date a series differently; within two years it is the same series. */
class CloseYearsTest {
    @Test
    fun nearYearsAreTheSameSeries() {
        assertEquals(true, closeYears("2002", "2000"))
        assertEquals(true, closeYears("2000–", "2002-2024"))
        assertEquals(false, closeYears("2002", "1996–"))
        assertEquals(false, closeYears("", "2000"))
    }
}
