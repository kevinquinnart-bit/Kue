package art.kquinn.kuephotos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Prefs.init(this)
        Archive.init(this)
        // Photos and the first frame of each video, drawn small for the grid and kept for quick scrolling.
        SingletonImageLoader.setSafe { context -> ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.build() }
        // The notices question is asked after the photos question, not beside it: Android takes one question at a
        // time and answers a second one asked at the same moment as "no" without showing it (that left KuePhotos on
        // "Allow in the phone's settings" on Kevin's first open, 1 December 2026). See Ui.App.
        // Words on screen can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue apps until
        // completion then they can be disabled").
        setContent { androidx.compose.foundation.text.selection.SelectionContainer { Ui.App() } }
    }

    override fun onResume() {
        super.onResume()
        // Photos taken or deleted while away show on coming back.
        lifecycleScope.launch { Media.load(this@MainActivity) }
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** Leaving KuePhotos: a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Updates.installIfReady(applicationContext)
    }
}
