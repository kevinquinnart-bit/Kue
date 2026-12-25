// v2026.12.25
package android.database

import android.net.Uri
import android.os.Handler

/** Hears that something kept on the phone has changed. */
abstract class ContentObserver(private val on: Handler?) {
    open fun onChange(selfChange: Boolean) {}

    open fun onChange(selfChange: Boolean, uri: Uri?) = onChange(selfChange)

    internal fun tell(uri: Uri) {
        if (on == null) onChange(false, uri) else on.post { onChange(false, uri) }
    }
}
