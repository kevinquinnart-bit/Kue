// v2026.12.27.3
package art.kquinn.kuetv

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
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
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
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
import androidx.compose.ui.draw.drawWithContent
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

    /**
     * The logo is moving. KueTV's own pages aren't drawn meanwhile, as they can't be seen: drawing them took the time
     * the logo needed. They are drawn from when it stands still, which hides how long the first time takes.
     */
    var moving by mutableStateOf(false)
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
            OpeningPlace(activity),
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    fun begin() {
        endedAt = 0
        swallowed = 0
        showing = true
        moving = true
        Cores.kept = 1
        main.removeCallbacks(atLatest)
        main.postDelayed(atLatest, LATEST_MS)
    }

    /** KueTV's screen can be seen: from here it has its own time and a little over. */
    fun seen() {
        if (!showing) return
        main.removeCallbacks(atLatest)
        main.postDelayed(atLatest, OpeningReel.OVER_MS + 4_000L)
    }

    /** The logo has come to rest. */
    fun still() {
        moving = false
        Cores.kept = 0
    }

    /** Ends it early: it fades away and KueTV is there. */
    fun end() {
        if (!showing) return
        if (endedAt == 0L) endedAt = SystemClock.uptimeMillis()
        showing = false
        still()
    }

    /** It has run its course, or its screen has gone. */
    fun over() {
        main.removeCallbacks(atLatest)
        showing = false
        still()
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

/** On all of KueTV: only its background is drawn while the opening's logo is moving over it. */
internal fun Modifier.underOpening(): Modifier = drawWithContent {
    if (Opening.moving) drawRect(Looks.backdrop) else drawContent()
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
 * The opening's pictures (assets/opening, made in Blender from the logo's own shapes) unpacked before they are due, on
 * threads of their own. Unpacked one at a time as each was drawn, they came late whenever KueTV was busy loading, and
 * the logo moved in jerks. No more than [room] are held at once; those shown are written over.
 */
internal class OpeningFeed(private val assets: AssetManager, private val room: Int) {
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") private val lock = Object()
    private val ready = HashMap<Int, Bitmap>()
    private val spare = ArrayDeque<Bitmap>()
    /** The last few shown: the screen may still be drawing them. */
    private val shown = ArrayDeque<Pair<Int, Bitmap>>()
    private var next = 0
    private val pending = HashSet<Int>()
    private var held = 0
    private var closed = false
    private var spent = 0L
    private var made = 0
    /** Every picture, or every second one on a device too slow to unpack them all in time. */
    var every = 1
        private set

    /** Time to unpack a picture, all the threads together, in milliseconds. */
    val pace: Float
        get() = synchronized(lock) { if (made == 0) 0f else spent / 1_000_000f / made / THREADS }

    fun start() {
        repeat(THREADS) { n -> Thread({ work() }, "KueTV opening pictures $n").start() }
    }

    private fun work() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
        while (true) {
            var into: Bitmap? = null
            val n =
                synchronized(lock) {
                    while (!closed && (next >= OpeningReel.PICTURES || held >= room)) lock.wait()
                    if (closed) return
                    held++
                    into = spare.removeFirstOrNull()
                    next.also {
                        pending += it
                        next += every
                    }
                }
            val began = System.nanoTime()
            val got = read(assets, n, into)
            synchronized(lock) {
                spent += System.nanoTime() - began
                made++
                pending -= n
                if (got != null && !closed) ready[n] = got else held--
                lock.notifyAll()
            }
        }
    }

    /** As many as are held at a time are ready, or all of them. */
    fun full(): Boolean = synchronized(lock) { ready.size >= minOf(room, OpeningReel.PICTURES) }

    /** From what has been unpacked so far: whether there is time for them all, or for every second one. */
    fun settle() {
        synchronized(lock) {
            if (made == 0) return
            val left = OpeningReel.PICTURES - next
            if (left * (spent / 1_000_000f / made / THREADS) <= OpeningReel.FACES_FRONT_MS * 0.85f) return
            every = 2
            next += next % 2
        }
    }

    /** The newest picture ready, up to number [due]; the one before it while it isn't. */
    fun at(due: Int): Bitmap? =
        synchronized(lock) {
            val n = ready.keys.filter { it <= due }.maxOrNull()
            if (n != null) {
                for (old in ready.keys.filter { it < n }) letGo(ready.remove(old)!!)
                shown.addLast(n to ready.remove(n)!!)
                while (shown.size > KEPT) letGo(shown.removeFirst().second)
                lock.notifyAll()
            }
            shown.lastOrNull()?.second
        }

    private fun letGo(b: Bitmap) {
        held--
        spare.addLast(b)
    }

    /** The number of the last picture that can be shown with none before it still to come: the opening waits there. */
    fun upTo(): Int =
        synchronized(lock) {
            var n = shown.lastOrNull()?.first ?: -1
            // (One left out on a slow device, or that can't be read, isn't waited for.)
            while (n + 1 < minOf(next, OpeningReel.PICTURES) && n + 1 !in pending) n++
            n
        }

    fun close() {
        synchronized(lock) {
            closed = true
            ready.clear()
            spare.clear()
            shown.clear()
            lock.notifyAll()
        }
    }

    companion object {
        private const val THREADS = 2
        /** The one on screen and the two before it. */
        private const val KEPT = 3

        /** Picture [n], written into [into] when it can be. */
        fun read(assets: AssetManager, n: Int, into: Bitmap?): Bitmap? =
            runCatching {
                    val options =
                        BitmapFactory.Options().apply {
                            inMutable = true
                            inBitmap = into
                        }
                    assets.open("opening/%03d.webp".format(java.util.Locale.ROOT, n)).use {
                        BitmapFactory.decodeStream(it, null, options)
                    }
                }
                .getOrNull()

        /** How many to hold on a device with [ram] bytes of memory: 1 MB each, for the few seconds it plays. */
        fun room(ram: Long): Int = (ram / 64 / (512 * 512 * 4)).toInt().coerceIn(8, 48)
    }
}

/**
 * Draws the opening. The last of its pictures gives way to the logo as the device draws it, so it ends sharp on any
 * screen. [picture] gives the one with a number, or the one before it.
 */
internal class OpeningReel(private val picture: (Int) -> Bitmap?, private val logo: (Int) -> Bitmap) {
    private var mark: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val place = RectF()

    /** Draws the opening as it is [ms] in, [side] wide in the middle of [canvas], [seen] of it left as it fades out. */
    fun draw(
        canvas: Canvas,
        ms: Long,
        seen: Float,
        side: Float = side(canvas.width.toFloat(), canvas.height.toFloat()),
    ) {
        canvas.drawColor(0, PorterDuff.Mode.CLEAR)
        val x = canvas.width / 2f
        val y = canvas.height / 2f
        // How far the last picture has turned into the logo.
        val drawn = ((ms - LOGO_MS) / (FACES_FRONT_MS - LOGO_MS).toFloat()).coerceIn(0f, 1f)
        if (drawn < 1f) {
            place.set(x - side / 2, y - side / 2, x + side / 2, y + side / 2)
            paint.alpha = (255 * seen).toInt()
            picture(due(ms))?.let { canvas.drawBitmap(it, null, place, paint) }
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

        const val PICTURES = 132
        const val PER_SECOND = 60

        /** The number of the picture for [ms] in. */
        fun due(ms: Long): Int = (ms * PER_SECOND / 1000).toInt().coerceIn(0, PICTURES - 1)
        /** Each picture takes in 1.6 times the logo, for the pieces to arrive from. */
        const val AROUND = 1.6f
        const val LOGO_MS = 2_000L
        const val FACES_FRONT_MS = 2_200L
        /** The logo stays a moment, then all of it fades. */
        const val FADES_MS = 2_450L
        const val FADE_MS = 180L
        const val OVER_MS = FADES_MS + FADE_MS
    }
}

/**
 * Holds the opening's picture over KueTV's screen, no bigger than it needs: with the whole screen to put over KueTV's
 * again for every picture, a TV couldn't keep up. In the middle of the part KueTV's pages use, clear of a phone's bars
 * and its camera, as the loading page's logo is.
 */
@SuppressLint("ViewConstructor")
internal class OpeningPlace(activity: Activity) : ViewGroup(activity) {
    private val picture = OpeningView(activity) { takeAway() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(picture)
    }

    private fun takeAway() {
        (parent as? ViewGroup)?.removeView(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wide = MeasureSpec.getSize(widthMeasureSpec)
        val high = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(wide, high)
        val (top, bottom) = clear()
        val side = OpeningReel.side(wide.toFloat(), (high - top - bottom).toFloat()).toInt()
        val exactly = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY)
        picture.measure(exactly, exactly)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val (top, bottom) = clear()
        val side = picture.measuredWidth
        val x = (r - l - side) / 2
        val y = top + (b - t - top - bottom - side) / 2
        picture.layout(x, y, x + side, y + side)
    }

    /** What a phone's bars and camera take at the top and the bottom. */
    private fun clear(): Pair<Int, Int> =
        ViewCompat.getRootWindowInsets(this)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            ?.let { it.top to it.bottom } ?: (0 to 0)

    /** A tap ends it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!Opening.showing) return false
        if (event.action == MotionEvent.ACTION_UP) Opening.end()
        return true
    }
}

/**
 * The opening's picture, over KueTV's screen. It draws on a thread of its own, in step with the screen, so it runs
 * smoothly while the lists load and the first page is put together, which can hold a TV stick's screen up.
 *
 * It begins once KueTV's screen can be seen. Android makes the place it draws in before that: on a slow TV most of the
 * opening had gone by unseen while the first page was being put together.
 */
@SuppressLint("ViewConstructor")
internal class OpeningView(
    activity: Activity,
    /** Off the screen, at its end. */
    private val takeAway: () -> Unit,
) : SurfaceView(activity), SurfaceHolder.Callback {
    @Volatile private var drawing = false
    /** KueTV's first page has been drawn under it. */
    @Volatile private var inSight = false
    /** How far in it is. Kept here, so it goes on from there if Android makes its place to draw in anew. */
    @Volatile private var at = 0L
    @Volatile private var done = false
    private var hand: HandlerThread? = null
    private val feed = OpeningFeed(activity.assets, OpeningFeed.room(memory(activity)))
    private val reel =
        OpeningReel(feed::at) { size ->
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
                activity.getDrawable(R.drawable.kuetv_mark)?.apply {
                    setBounds(0, 0, size, size)
                    draw(Canvas(b))
                }
            }
        }

    private fun memory(activity: Activity): Long =
        ActivityManager.MemoryInfo()
            .also { (activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
            .totalMem

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // The first pictures are unpacked while Android gets the screen ready.
        feed.start()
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
                        inSight = true
                        Opening.seen()
                    }
                }
            }
        viewTreeObserver.addOnDrawListener(drawn)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        feed.close()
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
        hand =
            HandlerThread("KueTV opening", Process.THREAD_PRIORITY_DISPLAY).also {
                it.start()
                Handler(it.looper).post { Play(holder).begin() }
            }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        drawing = false
        hand?.quit()
        runCatching { hand?.join(200) }
    }

    /** The playing of it, on the opening's own thread: a picture for each time the screen is redrawn. */
    private inner class Play(private val holder: SurfaceHolder) : Choreographer.FrameCallback {
        private val screen = Choreographer.getInstance()
        private var last = 0L
        private var told = false
        private var rested = false
        private var waitedFrom = 0L
        private var going = false
        /** What was last drawn: the same again is left as it is. */
        private var drawn = -1L to 0f
        /** For the report: how often it waited for a picture, and how often the screen was redrawn late. */
        private var held = 0
        private var late = 0

        fun begin() = screen.postFrameCallback(this)

        override fun doFrame(nanos: Long) {
            if (!drawing) return
            val now = nanos / 1_000_000
            if (!going) {
                // Once the page can be seen, and with some pictures in hand. A slow device isn't waited for long.
                if (Opening.showing && inSight && waitedFrom == 0L) waitedFrom = now
                val set = inSight && (feed.full() || now - waitedFrom > WAIT_MS)
                if (Opening.showing && !set) return begin()
                if (at == 0L) feed.settle()
                going = true
                last = now
            }
            val step = (now - last).coerceAtLeast(0)
            last = now
            // A device held up for a moment holds the opening up too: none of it is skipped.
            var to = at + step.coerceAtMost(LONGEST_STEP_MS)
            val most = (feed.upTo() + 1) * 1000L / OpeningReel.PER_SECOND
            if (OpeningReel.due(to) < OpeningReel.PICTURES - 1 && to > most) {
                to = most.coerceAtLeast(at)
                held++
            }
            if (step > LATE_MS) late++
            at = to
            if (at >= OpeningReel.LOGO_MS && !rested) {
                rested = true
                post { Opening.still() }
            }
            // Fading: from the button that ended it, or once it has run its course.
            val ended = Opening.endedAt
            val fading = if (ended > 0) SystemClock.uptimeMillis() - ended else at - OpeningReel.FADES_MS
            if (fading >= 0 && !told) {
                told = true
                post { Opening.over() }
            }
            if (fading >= OpeningReel.FADE_MS) return finish()
            val seen = 1f - fading.coerceAtLeast(0) / OpeningReel.FADE_MS.toFloat()
            // The still logo at the end, and on a faster screen the turns between two pictures.
            val moment =
                if (at < OpeningReel.LOGO_MS) OpeningReel.due(at).toLong()
                else at.coerceAtMost(OpeningReel.FACES_FRONT_MS)
            val what = moment to seen
            if (what == drawn) return begin()
            drawn = what
            // The surface can go between one picture and the next: then there is nothing left to draw on.
            val shown = runCatching {
                val canvas = holder.lockHardwareCanvas() ?: return@runCatching false
                try {
                    reel.draw(canvas, at, seen, canvas.width.toFloat())
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
                true
            }
            if (shown.getOrDefault(false)) begin()
            // It can't be drawn here, though its place is still there: then it isn't kept over KueTV. With its place
            // gone, it goes on when there is one again.
            else if (drawing) finish()
        }

        private fun finish() {
            done = true
            Report.note(
                "Opening",
                (if (Opening.endedAt > 0) "ended by a button" else "played") +
                    ", " +
                    OpeningReel.PER_SECOND / feed.every +
                    " pictures a second, waited for " +
                    held +
                    ", the screen late " +
                    late +
                    " times, " +
                    "%.0f ms to unpack one".format(java.util.Locale.ROOT, feed.pace),
            )
            feed.close()
            post {
                Opening.over()
                takeAway()
            }
        }
    }

    private companion object {
        const val LONGEST_STEP_MS = 50L
        /** Longer than two of a 60-a-second screen's turns: seen as a jerk. */
        const val LATE_MS = 40L
        /** The longest wait for the first pictures, with the page there. */
        const val WAIT_MS = 600L
    }
}
