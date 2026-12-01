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
        // Photos and the first frame of each video, drawn small for the grid and kept for quick scrolling.
        SingletonImageLoader.setSafe { context -> ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.build() }
        // Android 13 and later: allow notices once, so the "KuePhotos is on" notice after an update can show, as in
        // the other Kue apps.
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("notices", MODE_PRIVATE).getBoolean("asked", false)
        ) {
            getSharedPreferences("notices", MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 33)
        }
        setContent { Ui.App() }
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
