package art.kquinn.kuetv

// v1 (13 December 2026, Kevin: "id like to play this YouTube link that I found on my phone on TV ... I don't want to cast it").

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import kotlin.concurrent.thread

/**
 * "Play on the TV" in the phone's share list: a YouTube link shared from the YouTube app, a browser or a message
 * goes to the TV with KueTV on the same Wi-Fi, which opens it in the TV's own YouTube app. Not casting: the TV
 * plays it by itself and the phone is free. No screen of its own: a short message says how it went.
 */
class PlayOnTv : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            Intent.ACTION_VIEW -> intent.dataString.orEmpty()
            else -> ""
        }
        val app = applicationContext
        Report.note("Play on the TV", if (YouTubeLink.parse(text) != null) "sending a YouTube link" else "not a YouTube link")
        kueToast(app, "Sending to the TV", long = false)
        thread(isDaemon = true, name = "play-on-tv") {
            val said = runCatching { TvRemote.playFromPhone(app, text) }.getOrDefault("The TV didn't answer. Try again.")
            Report.note("Play on the TV", said)
            runOnUiThread { kueToast(app, said) }
        }
        finish()
    }
}
