// v2026.12.24
package art.kquinn.kuephone

// The card's steps settle as KueHealth's do, with what KueHealth has counted on this phone.

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepsTest {
    /** Stands in for KueHealth: 9 to 10 in the morning, 3,000 steps on this phone. */
    class Fake : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor =
            MatrixCursor(arrayOf("start", "end", "count")).apply {
                extras = Bundle().apply { putBoolean("together", together) }
                if (together) addRow(arrayOf<Any>(nine.toEpochMilli(), nine.plusSeconds(3600).toEpochMilli(), 3000L))
            }

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    companion object {
        var together = true
        val zone: ZoneId = ZoneId.of("Europe/London")
        val day: LocalDate = LocalDate.of(2026, 12, 18)
        val nine: Instant = day.atTime(9, 0).atZone(zone).toInstant()
    }

    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun theWatchAndThisPhoneSettleOnOneCount() {
        together = true
        Robolectric.buildContentProvider(Fake::class.java).create("art.kquinn.kuehealth.steps")
        val kue = Steps.fromKueHealth(context)!!
        assertTrue(kue.together)
        // The watch went on at 2: the morning is this phone's, the afternoon the watch's.
        val afternoon = Piece("com.veryfit", nine.plusSeconds(5 * 3600), nine.plusSeconds(5 * 3600 + 3000), 1200)
        assertEquals(4200L, Consensus.settle(kue.pieces + afternoon, day, zone).total)
    }

    @Test
    fun kueHealthsSwitchIsFollowed() {
        together = false
        Robolectric.buildContentProvider(Fake::class.java).create("art.kquinn.kuehealth.steps")
        assertFalse(Steps.fromKueHealth(context)!!.together)
    }

    @Test fun noKueHealthOnThisPhone() = assertNull(Steps.fromKueHealth(context))
}
