package art.kquinn.kuesounds

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures of KueSounds' main screens at a phone's size (8 December 2026), made after each build so the screens can be
 * set against the spec's pictures without guessing. Saved in app/build/outputs/roborazzi.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreensTest {
    @Before
    fun setUp() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        // Pictures of the screens as they settle: the phone's "remove animations" setting, which KueSounds follows.
        android.provider.Settings.Global.putFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        for (start in listOf<(Context) -> Unit>(
            { Google.init(it) }, { Dav.init(it) }, { Dbx.init(it) }, { Odr.init(it) }, { Sources.init(it) },
            { KueSettings.init(it) }, { Scanner.init(it) }, { Offline.init(it) }, { Sync.init(it) }, { Podcasts.init(it) },
            { Sound.init(it) }, { Views.init(it) }, { Lyrics.init(it) }, { PlayPrefs.init(it) }, { Smart.init(it) },
            { Books.init(it) }, { Stats.init(it) }, { Relax.init(it) }, { Alarm.init(it) }, { Meditate.init(it) },
        )) runCatching { start(c) }.onFailure { println("screens: a part didn't start: " + it) }
        runCatching { PlayPrefs.welcomed = true }
    }

    private fun picture(name: String, pages: List<Screen>, want: String? = null) {
        Ui.startStack = pages
        Front.Nav.want = want
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {})
        }
    }

    @Test fun home() = picture("1-home", listOf(Screen.Home))
    @Test fun podcasts() = picture("2-podcasts", listOf(Screen.Home), "tab:PODCASTS")
    @Test fun sleep() = picture("3-sleep", listOf(Screen.Home, Screen.Relax("sleep")))
    @Test fun mixer() = picture("4-mixer", listOf(Screen.Home, Screen.RelaxMix("sleep", "")))
    @Test fun nowPlaying() = picture("5-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    @Test fun settings() = picture("6-settings", listOf(Screen.Home, Screen.Settings))
}
