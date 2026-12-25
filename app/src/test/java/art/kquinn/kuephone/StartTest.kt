// v2026.12.25
package art.kquinn.kuephone

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.Looper
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

/** KuePhone drawn on a stand-in phone, so a crash at start shows its real cause in the build. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class StartTest {
    /** Set once the card has really been laid out, so a pass means it was drawn, not skipped. */
    private var drawn = false

    /** The rows of apps in their box. */
    @Composable private fun Rows() = KueCard.Standalone(Panels.ROWS, 360, Modifier, id = KueCard.ID)

    /** Sixty pictures a second, as on a phone; the stand-in's own thousand took minutes. */
    @Before fun phoneSpeed() = ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))

    private fun settle() {
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
    }

    @Test
    fun kueCardDrawsFullPage() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        activity.setContent {
            Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) { Rows() }
        }
        settle()
        assertTrue("the card was never laid out", drawn)
    }

    /** As on the phone: ten folders in the card, an alarm set. */
    @Test
    fun kueCardDrawsFilled() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        val folders = (1..10).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }
        Store.update { it.copy(home = folders, cardItems = folders.map { f -> f.id }) }
        val am = activity.getSystemService(AlarmManager::class.java)
        val pi =
            PendingIntent.getBroadcast(
                activity,
                0,
                Intent("x"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 3 * 3600_000L, null), pi)
        activity.setContent {
            Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) { Rows() }
        }
        settle()
        assertTrue("the card was never laid out", drawn)
    }

    /** The rows in every order, one row and two, with an app that has its own icon and is in a folder too. */
    @Test
    fun kueCardDrawsItsRowsInEveryOrder() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        val folders = (1..14).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }
        Store.update { l ->
            l.copy(
                home = folders + AppItem("a1") + AppItem("z"),
                cardItems = folders.map { it.id } + "app:a1" + "app:z",
            )
        }
        Phone.opened("a9")
        for (rows in 1..2) for (order in CardRows.NAMES.indices) for (above in listOf(false, true)) {
            Phone.chooseCardAppRows(rows)
            Phone.chooseCardOrder(order)
            Phone.chooseCardFoldersAbove(above)
            // Drawn from new each time: the stand-in phone now and then stops following changes.
            drawn = false
            val card = ComposeView(activity)
            card.setContent {
                Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) {
                    Rows()
                }
            }
            activity.setContentView(card)
            settle()
            assertTrue("the card was never laid out", drawn)
            assertTrue(
                "rows $rows, order $order, shown " + RowsView.shownRows,
                RowsView.shownRows.size == rows && RowsView.shownRows.flatten().size == 16,
            )
            if (order == CardRows.MOST_USED)
                assertTrue("the most used folder is first", RowsView.shownRows[0][0] == "f9")
        }
    }

    /** What the Simple home screen has: the clock alone, big, and quick dial. */
    @Test
    fun simpleScreenDraws() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        drawn = false
        activity.setContent {
            Column(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) {
                Box(Modifier.size(360.dp, 200.dp)) { KueCard.Standalone(Panels.TIME, 360, Modifier) }
                Box(Modifier.size(360.dp, 500.dp)) { KueCard.Standalone(Panels.DIAL, 360, Modifier) }
            }
        }
        settle()
        assertTrue("the Simple screen was never laid out", drawn)
    }

    /** Only a clock app's alarm shows by the time, not another app's own booking. */
    @Test
    fun onlyRealAlarmsShow() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val am = activity.getSystemService(AlarmManager::class.java)
        val pi =
            PendingIntent.getActivity(
                activity,
                0,
                Intent("x"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 3 * 3600_000L, pi), pi)
        assertTrue(KueCard.alarmLine(activity), "left out" in KueCard.alarmLine(activity))
        val clock =
            ResolveInfo().apply {
                activityInfo =
                    ActivityInfo().apply {
                        packageName = activity.packageName
                        name = "Clock"
                        applicationInfo = activity.applicationInfo
                    }
            }
        @Suppress("DEPRECATION")
        shadowOf(activity.packageManager).addResolveInfoForIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS), clock)
        assertTrue(KueCard.alarmLine(activity), "left out" !in KueCard.alarmLine(activity))
    }
}
