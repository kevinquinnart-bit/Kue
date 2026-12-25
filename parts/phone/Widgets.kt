// v2026.12.25
package android.appwidget

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.UserHandle
import android.view.View

/** Other apps' boxes for a home screen, which an iPhone shows only on its own. */
class AppWidgetProviderInfo internal constructor() {
    val provider = ComponentName("", "")
    val profile = UserHandle()
    val configure: ComponentName? = null
    val widgetFeatures = 0
    val minWidth = 0
    val minHeight = 0
    val label = ""

    fun loadLabel(by: Any?): String = ""

    fun loadPreviewImage(context: Context, density: Int): Drawable? = null

    fun loadIcon(context: Context, density: Int): Drawable? = null

    companion object {
        const val WIDGET_FEATURE_CONFIGURATION_OPTIONAL = 4
    }
}

open class AppWidgetHostView(context: Context) : View(context)

open class AppWidgetHost(context: Context, id: Int) {
    fun allocateAppWidgetId(): Int = throw IllegalStateException("an iPhone has no boxes for other apps")

    fun deleteAppWidgetId(id: Int) {}

    fun startListening() {}

    fun stopListening() {}

    fun createView(context: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView =
        AppWidgetHostView(context)

    fun startAppWidgetConfigureActivityForResult(from: Activity, id: Int, flags: Int, code: Int, how: Bundle?) {}
}

class AppWidgetManager {
    fun getAppWidgetInfo(id: Int): AppWidgetProviderInfo? = null

    fun bindAppWidgetIdIfAllowed(id: Int, user: UserHandle, what: ComponentName, how: Bundle?): Boolean = false

    companion object {
        const val ACTION_APPWIDGET_BIND = "android.appwidget.action.APPWIDGET_BIND"
        const val EXTRA_APPWIDGET_ID = "appWidgetId"
        const val EXTRA_APPWIDGET_PROVIDER = "appWidgetProvider"
        const val EXTRA_APPWIDGET_PROVIDER_PROFILE = "appWidgetProviderProfile"

        fun getInstance(context: Context): AppWidgetManager = AppWidgetManager()
    }
}
