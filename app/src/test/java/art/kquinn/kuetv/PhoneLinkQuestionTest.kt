// v2026.12.28
package art.kquinn.kuetv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowVpnService

/** The TV's one question about the phone's connection, as KueTV's own screen puts it up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class PhoneLinkQuestionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val key = "0123456789abcdef0123456789abcdef"

    @Before
    fun aTvThatSyncs() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        Sync.setKey(app, key)
        ShadowSettings.setCanDrawOverlays(true)
        ShadowVpnService.setPrepareResult(Intent("the question"))
        rule.setContent { PhoneLinkQuestion() }
    }

    @After
    fun off() {
        if (PhoneLink.asking) PhoneLink.answered(app, false)
        PhoneLink.asked(app, "127.0.0.1", mapOf("on" to "0", "k" to PhoneLink.proof(key, "phone")))
        ShadowVpnService.setPrepareResult(null)
        rule.waitForIdle()
    }

    private fun turnedOnOnThePhone(): String {
        val said =
            PhoneLink.asked(app, "127.0.0.1", mapOf("on" to "1", "new" to "1", "k" to PhoneLink.proof(key, "phone")))
        rule.waitForIdle()
        return said
    }

    /** Another app over KueTV. */
    private fun behind() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.waitForIdle()
    }

    private fun toTheFront() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.runOnIdle { Resumes.count++ }
        rule.waitForIdle()
    }

    /** The question, if it has been put up since the last look. KueTV coming forward is a screen too, but not that. */
    private fun putUp(): String? = generateSequence {
        shadowOf(rule.activity).nextStartedActivityForResult?.intent
    }
        .mapNotNull { it.action }
        .firstOrNull { it == "the question" }

    @Test
    fun behindAnotherAppTheQuestionWaitsForKueTv() {
        behind()
        assertEquals("Press OK on the TV", turnedOnOnThePhone())
        assertTrue("the TV has to ask", PhoneLink.asking)
        assertNull("nothing is put up behind another app, where KueTV coming forward would close it", putUp())
        toTheFront()
        assertEquals("with KueTV in front it goes up", "the question", putUp())
    }

    @Test
    fun theQuestionGoesUpOnce() {
        toTheFront()
        turnedOnOnThePhone()
        assertEquals("with KueTV in front already, it goes up at once", "the question", putUp())
        turnedOnOnThePhone()
        toTheFront()
        assertNull("told again, the TV puts up no second one", putUp())
    }

    @Test
    fun theAnswerIsHeard() {
        toTheFront()
        turnedOnOnThePhone()
        putUp()
        rule.runOnIdle {
            shadowOf(rule.activity).receiveResult(Intent("the question"), Activity.RESULT_CANCELED, null)
        }
        rule.waitForIdle()
        assertFalse("answered", PhoneLink.asking)
        assertFalse("Cancel leaves it off", PhoneLink.isOn(app))
    }

    @Test
    fun aQuestionClosedLaterChangesNothing() {
        toTheFront()
        turnedOnOnThePhone()
        ShadowVpnService.setPrepareResult(null)
        rule.runOnIdle { PhoneLink.answered(app, true) }
        assertTrue("OK turns it on", PhoneLink.isOn(app))
        rule.runOnIdle { PhoneLink.answered(app, false) }
        assertTrue("with nothing being asked, a question that closes doesn't turn it off", PhoneLink.isOn(app))
    }
}
