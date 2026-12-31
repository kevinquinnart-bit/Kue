// v2026.12.31
package art.kquinn.kuephotos

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Prefs.init(this)
        Archive.init(this)
        Seen.init(this)
        Locked.init(this)
        // Photos and the first frame of each video, drawn small for the grid and kept for quick scrolling.
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.build()
        }
        // The notices question is asked after the photos question, not beside it: Android takes one question at a time
        // and answers a second one asked at the same moment as "no" without showing it. See Ui.App. Words on screen can
        // be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onResume() {
        super.onResume()
        // Photos taken or deleted while away show on coming back.
        lifecycleScope.launch {
            Media.load(this@MainActivity)
            // The page first; looking inside photos waits its turn.
            delay(4_000)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) Seen.begin()
        }
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KuePhotos opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KuePhotos: a downloaded update goes on in a while. */
    override fun onStop() {
        super.onStop()
        Seen.stop()
        if (!isChangingConfigurations) Updates.left(applicationContext)
    }
}
