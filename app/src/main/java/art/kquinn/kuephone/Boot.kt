// v2026.12.24
package art.kquinn.kuephone

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * What KuePhone's other windows need read before they can show, when the home screen hasn't been opened since the phone
 * started.
 */
object Boot {
    private var done = false

    @SuppressLint("StaticFieldLeak") private var app: Context? = null

    /** The home screen has read it all itself. */
    fun ready(context: Context) {
        done = true
        app = context.applicationContext
    }

    /** A few words over whichever of KuePhone's windows is in front. */
    fun say(words: String) {
        Handler(Looper.getMainLooper()).post { app?.let { Toast.makeText(it, words, Toast.LENGTH_LONG).show() } }
    }

    fun start(context: Context) {
        val app = context.applicationContext
        this.app = app
        if (done) return
        done = true
        Report.init(app)
        KueSettings.init(app)
        Phone.init(app)
        Store.init(app)
        Clocks.follow(app)
        Voice.load(app)
        Sos.load(app)
    }
}
