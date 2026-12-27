// v2026.12.27.2
package art.kquinn.kuetv

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * KueTV's opening: the pieces of the logo arrive, lock together and turn to face front as the logo itself. It plays
 * over KueTV while that loads underneath, so it holds nothing up, and any button or a tap ends it at once. Not shown
 * when KueTV is opened at something (a search, a panel), when it only comes back from another app, with the device's
 * animations off, or when switched off in Settings › Look and feel.
 */
internal object Opening {
    /** On screen: KueTV underneath is covered. */
    var showing by mutableStateOf(false)
        private set

    /** When it was ended by a button (uptime); 0 while it runs its course. */
    @Volatile
    var endedAt = 0L
        private set

    /** The button that ended it: the rest of that press goes nowhere. */
    private var swallowed = 0
    private val main = Handler(Looper.getMainLooper())
    /** Whatever happens to the picture, KueTV is never left covered. */
    private val atLatest = Runnable { over() }

    private fun prefs(context: Context) = context.getSharedPreferences("choices", Context.MODE_PRIVATE)

    fun on(context: Context): Boolean = prefs(context).getBoolean("opening", true)

    fun on(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("opening", on).apply()
        Choices.touch()
    }

    /**
     * Whether opening with [intent] is KueTV just being opened, not opened at something. The Home button is KueTV
     * coming back, unless the TV has only just come on ([tvJustOn]).
     */
    fun suits(intent: Intent?, tvJustOn: Boolean): Boolean =
        when {
            intent == null || intent.action == null -> true
            intent.action != Intent.ACTION_MAIN -> false
            else -> !intent.hasCategory(Intent.CATEGORY_HOME) || tvJustOn
        }

    /** Puts the opening over [activity]'s screen, if it is wanted. */
    fun start(activity: Activity) {
        if (!on(activity) || !ValueAnimator.areAnimatorsEnabled()) return
        val justOn =
            SystemClock.elapsedRealtime() < 3 * 60_000L ||
                SystemClock.uptimeMillis() - HomeGuard.screenOnAt < 20_000L
        if (!suits(activity.intent, justOn)) return
        begin()
        activity.addContentView(
            OpeningView(activity),
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    fun begin() {
        endedAt = 0
        swallowed = 0
        showing = true
        main.removeCallbacks(atLatest)
        main.postDelayed(atLatest, LATEST_MS)
    }

    /** KueTV's screen can be seen: from here it has its own time and a little over. */
    fun seen() {
        if (!showing) return
        main.removeCallbacks(atLatest)
        main.postDelayed(atLatest, OpeningReel.OVER_MS + 4_000L)
    }

    /** Ends it early: it fades away and KueTV is there. */
    fun end() {
        if (!showing) return
        if (endedAt == 0L) endedAt = SystemClock.uptimeMillis()
        showing = false
    }

    /** It has run its course, or its screen has gone. */
    fun over() {
        main.removeCallbacks(atLatest)
        showing = false
    }

    /** True for a button that only ends the opening, so it does nothing to the page underneath, which can't be seen. */
    fun takes(event: KeyEvent): Boolean {
        val code = event.keyCode
        val fresh = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        if (!showing) {
            if (code != swallowed || fresh) return false
            if (event.action == KeyEvent.ACTION_UP) swallowed = 0
            return true
        }
        if (code in LET_THROUGH) return false
        if (fresh) {
            swallowed = code
            end()
        }
        return true
    }

    /** A TV just switched on, or with KueTV just updated, can take this long to show its first page. */
    private const val LATEST_MS = 20_000L

    private val LET_THROUGH =
        setOf(
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_POWER,
        )
}

/** KueTV's own background over everything while the opening plays, fading as it ends. Its picture is [OpeningView]. */
@Composable
internal fun OpeningCover() {
    val seen = remember { Animatable(if (Opening.showing) 1f else 0f) }
    LaunchedEffect(Opening.showing) {
        when {
            Opening.showing -> seen.snapTo(1f)
            // The loading page has the same logo in the same place, so the opening's stays as it goes.
            LoadStep.onScreen -> seen.snapTo(0f)
            else -> seen.animateTo(0f, tween(OpeningReel.FADE_MS.toInt()))
        }
    }
    if (Opening.showing || seen.value > 0f)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value }.background(Looks.backdrop))
}

/**
 * The opening's pictures (assets/opening, made in Blender from the logo's own shapes) and when each is due. The last
 * of them gives way to the logo as the device draws it, so it ends sharp on any screen.
 */
internal class OpeningReel(private val assets: AssetManager, private val logo: (Int) -> Bitmap) {
    /** Three to decode into in turn, so the one on screen is never written over. */
    private val pages = arrayOfNulls<Bitmap>(3)
    private var turn = 0
    private var held = -1
    private var picture: Bitmap? = null
    private var mark: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val place = RectF()

    /** The picture due at [ms], or the one before it when it can't be read. */
    private fun pictureAt(ms: Long): Bitmap? {
        val due = (ms * PER_SECOND / 1000).toInt().coerceIn(0, PICTURES - 1)
        if (due == held) return picture
        val options =
            BitmapFactory.Options().apply {
                inMutable = true
                inBitmap = pages[turn]
            }
        val next = runCatching {
            assets.open("opening/%02d.webp".format(java.util.Locale.ROOT, due)).use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }
            .getOrNull()
        if (next != null) {
            pages[turn] = next
            turn = (turn + 1) % pages.size
            picture = next
        }
        held = due
        return picture
    }

    /**
     * Draws the opening as it is [ms] in, [seen] of it left as it fades out. It is as big as [room] allows, a screen's
     * height, with its middle [middle] down.
     */
    fun draw(canvas: Canvas, ms: Long, seen: Float, room: Int = canvas.height, middle: Float? = null) {
        canvas.drawColor(0, PorterDuff.Mode.CLEAR)
        val side = side(canvas.width.toFloat(), room.toFloat())
        val x = canvas.width / 2f
        val y = middle ?: (canvas.height / 2f)
        // How far the last picture has turned into the logo.
        val drawn = ((ms - LOGO_MS) / (FACES_FRONT_MS - LOGO_MS).toFloat()).coerceIn(0f, 1f)
        if (drawn < 1f) {
            place.set(x - side / 2, y - side / 2, x + side / 2, y + side / 2)
            paint.alpha = (255 * seen).toInt()
            pictureAt(ms)?.let { canvas.drawBitmap(it, null, place, paint) }
        }
        if (drawn > 0f) {
            val size = side / AROUND
            val m = mark?.takeIf { it.width == size.toInt() } ?: logo(size.toInt()).also { mark = it }
            place.set(x - size / 2, y - size / 2, x + size / 2, y + size / 2)
            paint.alpha = (255 * seen * drawn).toInt()
            canvas.drawBitmap(m, null, place, paint)
        }
    }

    companion object {
        /** How wide and high the pictures are on a screen. */
        fun side(width: Float, height: Float) = minOf(width * 0.84f, height * 0.62f)

        const val PICTURES = 66
        const val PER_SECOND = 30
        /** Each picture takes in 1.6 times the logo, for the pieces to arrive from. */
        const val AROUND = 1.6f
        private const val LOGO_MS = 2_000L
        const val FACES_FRONT_MS = 2_200L
        /** The logo stays a moment, then all of it fades. */
        const val FADES_MS = 2_450L
        const val FADE_MS = 180L
        const val OVER_MS = FADES_MS + FADE_MS
    }
}

/**
 * The opening's picture, over KueTV's screen. It draws on a thread of its own, so it runs smoothly while the lists load
 * and the first page is put together, which can hold a TV stick's screen up.
 *
 * It begins once KueTV's screen can be seen. Android makes the place it draws in before that: on a slow TV most of the
 * opening had gone by unseen while the first page was being put together.
 */
@SuppressLint("ViewConstructor")
internal class OpeningView(activity: Activity) : SurfaceView(activity), SurfaceHolder.Callback {
    @Volatile private var drawing = false
    /** KueTV's first page has been drawn under it. */
    @Volatile private var inSight = false
    /** How far in it is. Kept here, so it goes on from there if Android makes its place to draw in anew. */
    @Volatile private var at = 0L
    @Volatile private var done = false
    /** The part of the screen KueTV's pages use: clear of a phone's bars and its camera. */
    @Volatile private var top = 0
    @Volatile private var bottom = 0
    private var hand: Thread? = null
    private val reel =
        OpeningReel(activity.assets) { size ->
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
                activity.getDrawable(R.drawable.kuetv_mark)?.apply {
                    setBounds(0, 0, size, size)
                    draw(Canvas(b))
                }
            }
        }

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val drawn =
            object : ViewTreeObserver.OnDrawListener {
                private var told = false

                override fun onDraw() {
                    if (told) return
                    told = true
                    // Asked for as the page is being drawn, so it comes just after.
                    Handler(Looper.getMainLooper()).postAtFrontOfQueue {
                        if (viewTreeObserver.isAlive) viewTreeObserver.removeOnDrawListener(this)
                        ViewCompat.getRootWindowInsets(this@OpeningView)
                            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                            ?.let {
                                top = it.top
                                bottom = it.bottom
                            }
                        inSight = true
                        Opening.seen()
                    }
                }
            }
        viewTreeObserver.addOnDrawListener(drawn)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Opening.over()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (drawing) return
        // Ended before it could begin.
        if (done || !Opening.showing) {
            post { takeAway() }
            return
        }
        drawing = true
        hand = Thread({ play(holder) }, "KueTV opening").apply { start() }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        drawing = false
        runCatching { hand?.join(200) }
    }

    private fun takeAway() {
        (parent as? ViewGroup)?.removeView(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!Opening.showing) return false
        if (event.action == MotionEvent.ACTION_UP) Opening.end()
        return true
    }

    private fun play(holder: SurfaceHolder) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
        while (drawing && !inSight && Opening.showing) runCatching { Thread.sleep(STEP_MS) }
        var last = SystemClock.uptimeMillis()
        var told = false
        while (drawing) {
            val now = SystemClock.uptimeMillis()
            // A TV held up for a moment holds the opening up too: none of it is skipped.
            at += (now - last).coerceAtMost(LONGEST_STEP_MS)
            last = now
            // Fading: from the button that ended it, or once it has run its course.
            val ended = Opening.endedAt
            val fading = if (ended > 0) now - ended else at - OpeningReel.FADES_MS
            if (fading >= 0 && !told) {
                told = true
                post { Opening.over() }
            }
            if (fading >= OpeningReel.FADE_MS) {
                done = true
                break
            }
            val seen = 1f - fading.coerceAtLeast(0) / OpeningReel.FADE_MS.toFloat()
            // The surface can go between one picture and the next: then there is nothing left to draw on.
            val shown = runCatching {
                val canvas = holder.lockHardwareCanvas() ?: return@runCatching false
                try {
                    val room = canvas.height - top - bottom
                    reel.draw(canvas, at, seen, room, top + room / 2f)
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
                true
            }
            if (shown.getOrDefault(false) != true) {
                // It can't be drawn here, though its place is still there: then it isn't kept over KueTV.
                if (drawing) done = true
                break
            }
            val spare = STEP_MS - (SystemClock.uptimeMillis() - now)
            if (spare > 0) runCatching { Thread.sleep(spare) }
        }
        // Stopped part way, its place to draw in has gone: it goes on when there is one again.
        if (done)
            post {
                Opening.over()
                takeAway()
            }
    }

    private companion object {
        /** Twice as often as the pictures change, so each is on time and the fades are smooth. */
        const val STEP_MS = 16L
        const val LONGEST_STEP_MS = 50L
    }
}
