// v2026.12.25
package kue.base

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Handler
import androidx.core.app.NotificationCompat
import java.lang.System

/** Starting again from nothing, once everything the app keeps has been put back from a backup. */
object Fresh {
    fun start(name: String) {
        Notices.keep(NotificationChannel("fresh", "Ready", NotificationManager.IMPORTANCE_DEFAULT))
        val notice =
            NotificationCompat.Builder(Phone.app, "fresh")
                .setContentTitle("$name is ready")
                .setContentText("Everything is back. Tap to open it.")
                .build()
        Notices.plan("fresh", nowMillis() + 2_000, notice)
        Handler().postDelayed({ System.exit(0) }, 700)
    }
}
