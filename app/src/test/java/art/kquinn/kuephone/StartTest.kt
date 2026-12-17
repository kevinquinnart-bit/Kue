package art.kquinn.kuephone

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.layout.onGloballyPositioned
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * KuePhone drawn on a stand-in phone, so a crash at start shows its real cause in the build (v3, 16 December 2026: the rows in every order; v2, 12 December 2026:
 * Kevin's phone said "KuePhone keeps stopping"; v2: the Simple profile's card too and KuePhone's own report can't be opened while it does).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class StartTest {
    /** Set once the card has really been laid out, so a pass means it was drawn, not skipped. */
    private var drawn = false

    /** Sixty pictures a second, as on a phone; the stand-in's own thousand took minutes. */
    @org.junit.Before
    fun phoneSpeed() = org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))

    private fun settle() { repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) } }

    @Test
    fun kueCardDrawsFullPage() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        activity.setContent { Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) { KueCard.Card(fill = true) } }
        settle()
        assertTrue("the card was never laid out", drawn)
    }

    /** As on Kevin's phone: ten folders in the card, an alarm set. */
    @Test
    fun kueCardDrawsFilled() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        val folders = (1..10).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }
        Store.update { it.copy(home = folders, cardItems = folders.map { f -> f.id }) }
        val am = activity.getSystemService(android.app.AlarmManager::class.java)
        val pi = android.app.PendingIntent.getBroadcast(activity, 0, android.content.Intent("x"), android.app.PendingIntent.FLAG_IMMUTABLE)
        am.setAlarmClock(android.app.AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 3 * 3600_000L, null), pi)
        activity.setContent { Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) { KueCard.Card(fill = true) } }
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
        Store.update { l -> l.copy(home = folders + AppItem("a1") + AppItem("z"), cardItems = folders.map { it.id } + "app:a1" + "app:z") }
        Phone.opened("a9")
        activity.setContent { Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) { KueCard.Card(fill = true) } }
        for (rows in 1..2) for (order in CardRows.NAMES.indices) for (above in listOf(false, true)) {
            Phone.chooseCardAppRows(rows)
            Phone.chooseCardOrder(order)
            Phone.chooseCardFoldersAbove(above)
            settle()
            assertTrue("the card was never laid out", drawn)
            assertTrue("rows $rows, order $order", KueCard.shownRows.size == rows && KueCard.shownRows.flatten().size == 16)
            if (order == CardRows.MOST_USED) assertTrue("the most used folder is first", KueCard.shownRows[0][0] == "f9")
        }
    }

    /** The Simple profile's card: the clock alone, big, and quick dial. */
    @Test
    fun simpleCardDraws() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        Store.update { it.copy(panels = listOf("time", "dial")) }
        drawn = false
        activity.setContent { Box(Modifier.size(360.dp, 700.dp).onGloballyPositioned { drawn = true }) { KueCard.Card(fill = true) } }
        settle()
        assertTrue("the Simple card was never laid out", drawn)
    }

    @Test
    fun kuePhoneStarts() {
        Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        settle()
    }
}
