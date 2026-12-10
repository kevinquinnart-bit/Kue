package art.kquinn.kuephone

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Android widgets on the home screen (BBC Weather, the clock, the battery, and the Kue apps' own as they get them):
 * KuePhone is their "host", asks Android for each one's number, and shows it. A hold on a widget opens its menu.
 */
object Widgets {
    private const val HOST_ID = 4711
    lateinit var host: AppWidgetHost
        private set
    lateinit var manager: AppWidgetManager
        private set

    fun init(context: Context) {
        if (::host.isInitialized) return
        manager = AppWidgetManager.getInstance(context.applicationContext)
        host = KueWidgetHost(context.applicationContext, HOST_ID)
    }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    /** One app's widgets, for the widget picker. */
    data class Offer(val app: String, val pkg: String, val widgets: List<AppWidgetProviderInfo>)

    /** Every widget on the phone, grouped by app, apps in A to Z order. */
    fun offers(context: Context): List<Offer> {
        val pm = context.packageManager
        val all = runCatching { manager.installedProviders }.getOrDefault(emptyList())
        return all.groupBy { it.provider.packageName }.map { (pkg, list) ->
            val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            Offer(app, pkg, list.sortedBy { it.loadLabel(pm) })
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.app })
    }

    /** How tall a new widget starts, in dp: what it asks for, with room to breathe. */
    fun startHeight(context: Context, info: AppWidgetProviderInfo): Int {
        val density = context.resources.displayMetrics.density
        val asks = (info.minHeight / density).toInt()
        return (asks + 16).coerceIn(Layout.WIDGET_MIN_DP, 360)
    }

    /** Tells the widget how much room it has, so it lays itself out for that size. */
    fun tellSize(view: AppWidgetHostView, widthDp: Int, heightDp: Int) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp.toFloat(), heightDp.toFloat())))
            } else {
                @Suppress("DEPRECATION")
                view.updateAppWidgetSize(Bundle(), widthDp, heightDp, widthDp, heightDp)
            }
        }
    }

    /** Takes a widget off for good: Android forgets its number. */
    fun delete(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
    }
}

/** The host: makes each widget's view one that notices a hold. */
class KueWidgetHost(context: Context, id: Int) : AppWidgetHost(context, id) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView = KueWidgetView(context)
}

/**
 * A widget's view that notices a hold: after the long-press time without moving, [onHold] is called and the rest of
 * that touch is kept from the widget, so the widget doesn't also take it as a tap.
 */
class KueWidgetView(context: Context) : AppWidgetHostView(context) {
    var onHold: (() -> Unit)? = null
    private val wait = ViewConfiguration.getLongPressTimeout().toLong()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var held = false
    private var childrenTold = false
    private val hold = Runnable {
        held = true
        if (Phone.buzz) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onHold?.invoke()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = false
                childrenTold = false
                downX = ev.x
                downY = ev.y
                removeCallbacks(hold)
                postDelayed(hold, wait)
            }
            MotionEvent.ACTION_MOVE -> if (!held && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) removeCallbacks(hold)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> removeCallbacks(hold)
        }
        if (held) {
            if (!childrenTold) {
                childrenTold = true
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }
            return true
        }
        val used = super.dispatchTouchEvent(ev)
        // Keep the rest of the touch even when the widget doesn't want it, so a hold is always seen.
        return if (ev.actionMasked == MotionEvent.ACTION_DOWN) true else used
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }
}
