// v2027.01.01
package android.app

import android.content.Context
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kue.base.readBytes

class WallpaperManager private constructor() {
    fun getWallpaperColors(which: Int): Any? = null

    /** An iPhone's wallpaper is the person's own to change, so the picture goes to the app's own page. */
    fun setStream(from: InputStream) {
        takes?.invoke(from.readBytes())
    }

    fun setBitmap(picture: Bitmap): Int {
        val out = ByteArrayOutputStream()
        picture.compress(Bitmap.CompressFormat.JPEG, 92, out)
        takes?.invoke(out.toByteArray())
        return FLAG_SYSTEM
    }

    companion object {
        var takes: ((ByteArray) -> Unit)? = null
        const val FLAG_SYSTEM = 1

        fun getInstance(context: Context): WallpaperManager = WallpaperManager()
    }
}

class AppOpsManager {
    fun checkOpNoThrow(what: String, uid: Int, pkg: String): Int = MODE_IGNORED

    fun unsafeCheckOpNoThrow(what: String, uid: Int, pkg: String): Int = MODE_IGNORED

    companion object {
        const val OPSTR_GET_USAGE_STATS = "android:get_usage_stats"
        const val MODE_ALLOWED = 0
        const val MODE_IGNORED = 1
    }
}
