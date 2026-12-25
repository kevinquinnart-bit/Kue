// v2026.12.25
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
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.geometry.Offset
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * Android widgets on the home screen (BBC Weather, the clock, the battery, and the Kue apps' own as they get them):
 * KuePhone is their "host", asks Android for each one's number, and shows it. A hold on a widget opens its menu; a hold
 * and drag moves it; Fit to content measures it; KuePhone's own cards are left alone; a widget just put on fits itself
 * once drawn.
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
        return all.groupBy { it.provider.packageName }
            .map { (pkg, list) ->
                val app = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }
                    .getOrDefault(pkg)
                Offer(app, pkg, list.sortedBy { it.loadLabel(pm) })
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.app })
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
                @Suppress("DEPRECATION") view.updateAppWidgetSize(Bundle(), widthDp, heightDp, widthDp, heightDp)
            }
        }
    }

    /** Each widget's view as last drawn, so "Fit to its content" can measure it. */
    val views = HashMap<Int, WeakReference<View>>()

    /**
     * How tall the widget's own content is, in dp. First the bottom of the lowest thing it draws (text, pictures, a
     * panel with its own background), as laid out now; when that fills the whole box, how tall it asks to be at its
     * width. The numbers go into the report. Null when it can't be told.
     */
    fun contentHeightDp(id: Int): Int? = runCatching {
        val v = views[id]?.get() as? ViewGroup ?: return null
        val density = v.resources.displayMetrics.density
        val box = v.height
        if (box <= 0 || v.childCount == 0) return null
        var lowest = 0
        fun walk(x: View, top: Int, outer: Boolean) {
            if (x.visibility != View.VISIBLE || x.height == 0 || x.width == 0) return
            val t = top + x.top
            if (x is ViewGroup && x.childCount > 0) {
                if (!outer && x.background != null) lowest = maxOf(lowest, t + x.height)
                for (i in 0 until x.childCount) walk(x.getChildAt(i), t, false)
            } else lowest = maxOf(lowest, t + x.height)
        }
        for (i in 0 until v.childCount) walk(v.getChildAt(i), 0, true)
        val child = v.getChildAt(0)
        val w = v.width - v.paddingLeft - v.paddingRight
        var measured = 0
        if (child != null && w > 0) {
            child.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            measured = child.measuredHeight + v.paddingTop + v.paddingBottom
            v.requestLayout()
        }
        val px = if (lowest in 1 until box - 4) lowest + v.paddingBottom else measured
        val dp = Math.round(px / density) + 2
        Report.note(
            "fit widget $id: drawn ${Math.round(lowest / density)} dp, asks ${Math.round(measured / density)} dp, box ${Math.round(box / density)} dp → $dp dp"
        )
        if (px <= 0) null else dp
    }
        .getOrNull()

    /** Widgets just put on, waiting to fit themselves to what they draw. */
    val fitPending = mutableStateListOf<Int>()

    /** Takes a widget off for good: Android forgets its number. */
    fun delete(id: Int) {
        if (id < 0) return // KuePhone's own cards aren't Android's widgets.
        runCatching { host.deleteAppWidgetId(id) }
    }
}

/** The host: makes each widget's view one that notices a hold. */
class KueWidgetHost(context: Context, id: Int) : AppWidgetHost(context, id) {
    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView = KueWidgetView(context)
}

/**
 * A widget's view that notices a hold: after the long-press time without moving, the rest of that touch is kept from
 * the widget (so it doesn't also take it as a tap). Let go without moving: [onHold] (the widget's menu). Moved while
 * held: the widget is dragged, [onDragStart], [onDrag] and [onDrop] with the finger's place on the screen.
 */
class KueWidgetView(context: Context) : AppWidgetHostView(context) {
    var onHold: (() -> Unit)? = null
    var onDragStart: ((Float, Float) -> Unit)? = null
    var onDrag: ((Float, Float) -> Unit)? = null
    var onDrop: (() -> Unit)? = null
    private val wait = ViewConfiguration.getLongPressTimeout().toLong()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var held = false
    private var dragging = false
    /** Pulled with the layout locked, and told so. */
    private var stuck = false
    private var childrenTold = false
    private val hold = Runnable {
        held = true
        if (Phone.buzz) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        // Asked not to let the page (or a scrolling list) take the touch from here on.
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    /** The finger's place on the screen, in the same terms as the home screen's own places. */
    private fun onScreen(ev: MotionEvent): Pair<Float, Float> {
        val root = IntArray(2)
        rootView.getLocationOnScreen(root)
        return (ev.rawX - root[0]) to (ev.rawY - root[1])
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = false
                dragging = false
                stuck = false
                childrenTold = false
                downX = ev.x
                downY = ev.y
                removeCallbacks(hold)
                postDelayed(hold, wait)
            }
            MotionEvent.ACTION_MOVE ->
                if (!held && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) removeCallbacks(hold)
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_POINTER_DOWN -> removeCallbacks(hold)
        }
        if (held) {
            if (!childrenTold) {
                childrenTold = true
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val start = onDragStart
                    if (!dragging && !stuck && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) {
                        dragging = start != null
                        val (x, y) = onScreen(ev)
                        val from = Offset(x - (ev.x - downX), y - (ev.y - downY))
                        if (start != null) start(from.x, from.y) else stuck = LayoutLock.pulled(from)
                    }
                    if (dragging) {
                        val (x, y) = onScreen(ev)
                        onDrag?.invoke(x, y)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) onDrop?.invoke() else if (!stuck) onHold?.invoke()
                    dragging = false
                    held = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) onDrop?.invoke()
                    dragging = false
                    held = false
                }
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
