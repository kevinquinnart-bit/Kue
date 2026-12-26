package art.kquinn.kuehealth

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app opened as on a phone: its front page, its settings, and one group of them open. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h761dp-xhdpi")
class FrontPictures {
    @get:Rule(order = 0) val first = object : org.junit.rules.ExternalResource() {
        override fun before() { runCatching {
            val b = Class.forName("androidx.work.Configuration\$Builder").getDeclaredConstructor().newInstance()
            Class.forName("androidx.work.WorkManager").getMethod("initialize", android.content.Context::class.java, Class.forName("androidx.work.Configuration")).invoke(null, androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(), b.javaClass.getMethod("build").invoke(b))
        } }
    }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()
    private fun push(n: Int = 12) = repeat(n) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(300); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(40) }
    private fun shot(n: String) = captureScreenRoboImage("build/outputs/roborazzi/$n.png")
    private fun byLabel(t: String) = compose.onAllNodes(SemanticsMatcher(t) { it.config.getOrNull(SemanticsActions.OnClick)?.label?.contains(t, true) == true })
    @Test fun front() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4)); recycle() }
        compose.mainClock.autoAdvance = false
        push(); shot("1-front")
        val gear = byLabel("Settings"); val n = gear.fetchSemanticsNodes().size
        java.io.File("build/outputs/roborazzi/size.txt").apply { parentFile!!.mkdirs() }.appendText("gear $n\n")
        if (n > 0) { gear[0].performSemanticsAction(SemanticsActions.OnClick); push(); shot("2-settings"); val g = byLabel("Look and feel"); if (g.fetchSemanticsNodes().isNotEmpty()) { g[0].performSemanticsAction(SemanticsActions.OnClick); push(); shot("3-group") } }
    }
}
