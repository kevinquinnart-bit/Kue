// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Looper
import android.speech.RecognitionService
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Listening when the phone is opened stops when another app is opened, however soon. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceLeftTest {
    private val app: Application
        get() = RuntimeEnvironment.getApplication()

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Before
    fun on() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS)
        // A phone with a speech service.
        @Suppress("DEPRECATION")
        shadowOf(app.packageManager)
            .addResolveInfoForIntent(
                Intent(RecognitionService.SERVICE_INTERFACE),
                ResolveInfo().apply {
                    serviceInfo =
                        ServiceInfo().apply {
                            packageName = "speech"
                            name = "speech.Service"
                            applicationInfo = ApplicationInfo().apply { packageName = "speech" }
                        }
                },
            )
        app.getSharedPreferences("voice", Context.MODE_PRIVATE).edit().putBoolean("onOpen", true).commit()
        Voice.load(app)
    }

    @After fun off() = Voice.stop()

    @Test
    fun listensWhenOpened() {
        Voice.opened(app)
        pass(650)
        assertTrue(Voice.waitingFor)
        assertFalse(Voice.left())
        assertFalse(Voice.waitingFor)
    }

    @Test
    fun leftStraightAwayNeverListens() {
        Voice.opened(app)
        pass(200)
        assertTrue(Voice.left())
        for (n in 1..20) {
            pass(100)
            assertFalse("listening after it was left", Voice.waitingFor)
        }
    }
}
