// v2026.12.25
package android.content.res

import android.os.LocaleList
import android.util.DisplayMetrics
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Locale
import kue.base.Phone
import kue.base.Res
import platform.Foundation.NSBundle

/** The screen the app has. */
data class Configuration(
    val screenWidthDp: Int = Phone.width(),
    val screenHeightDp: Int = Phone.height(),
    val fontScale: Float = 1f,
) {
    val orientation: Int
        get() = if (screenWidthDp > screenHeightDp) ORIENTATION_LANDSCAPE else ORIENTATION_PORTRAIT

    val smallestScreenWidthDp: Int
        get() = minOf(screenWidthDp, screenHeightDp)

    val uiMode: Int
        get() = UI_MODE_TYPE_NORMAL or if (Phone.dark()) UI_MODE_NIGHT_YES else UI_MODE_NIGHT_NO

    val locale: Locale
        get() = Locale.getDefault()

    val locales: LocaleList
        get() = LocaleList.getDefault()

    companion object {
        const val ORIENTATION_PORTRAIT = 1
        const val ORIENTATION_LANDSCAPE = 2
        const val UI_MODE_TYPE_MASK = 15
        const val UI_MODE_TYPE_NORMAL = 1
        const val UI_MODE_TYPE_TELEVISION = 4
        const val UI_MODE_NIGHT_MASK = 48
        const val UI_MODE_NIGHT_NO = 16
        const val UI_MODE_NIGHT_YES = 32
    }
}

object Resources {
    class NotFoundException(message: String? = null) : RuntimeException(message)

    val configuration: Configuration
        get() = Configuration()

    val displayMetrics: DisplayMetrics
        get() = DisplayMetrics()

    fun getString(id: Int): String = Res.string(id)

    fun openRawResource(id: Int): InputStream = Res.raw(id)

    fun getSystem(): Resources = this
}

/** Files that came with the app. */
object AssetManager {
    private fun at(path: String) = File((NSBundle.mainBundle.resourcePath ?: "") + "/assets/" + path)

    fun open(path: String): InputStream {
        val f = at(path)
        if (!f.isFile) throw FileNotFoundException(path)
        return FileInputStream(f)
    }

    fun list(path: String): Array<String>? = at(path).list()
}
