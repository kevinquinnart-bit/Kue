// v2026.12.30
package art.kquinn.kuetv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kue.base.format
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

/**
 * KueTV's opening: the pieces of the logo arrive, lock together and turn to face front as the logo itself. It plays
 * over KueTV while that loads underneath, and a tap ends it at once. Not shown when KueTV is opened at something, with
 * Reduce Motion on, or when switched off in Settings › Look and feel.
 */
internal object Opening {
    /** On screen: KueTV underneath is covered. */
    var showing by mutableStateOf(false)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("choices", Context.MODE_PRIVATE)

    fun on(context: Context): Boolean = prefs(context).getBoolean("opening", true)

    fun on(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("opening", on).apply()
        Choices.touch()
    }

    fun start(activity: Activity) {
        val asked = activity.intent?.action
        if (asked != null && asked != Intent.ACTION_MAIN) return
        showing = on(activity) && !UIAccessibilityIsReduceMotionEnabled()
    }

    fun end() {
        showing = false
    }

    fun takes(@Suppress("UNUSED_PARAMETER") event: KeyEvent): Boolean = false
}

/** The cover hides all that is under it. */
internal fun Modifier.underOpening(): Modifier = this

/**
 * The opening's pictures (assets/opening, made in Blender from the logo's own shapes), unpacked before they are due,
 * with no more than a few in hand at once.
 */
private class OpeningPictures(private val assets: AssetManager) {
    private val ready = ConcurrentHashMap<Int, ImageBitmap>()
    private val room = Semaphore(IN_HAND)
    private var now: ImageBitmap? = null
    private var number = -1

    suspend fun unpack() = coroutineScope {
        val next = AtomicInteger()
        repeat(2) {
            launch(Dispatchers.Default) {
                while (true) {
                    room.acquire()
                    val n = next.getAndIncrement()
                    if (n >= PICTURES) break
                    ready[n] = read(n) ?: NOTHING
                }
            }
        }
    }

    private fun read(n: Int): ImageBitmap? = runCatching {
        assets.open("opening/%03d.webp".format(Locale.ROOT, n)).use(BitmapFactory::decodeStream)?.asImageBitmap()
    }
        .getOrNull()

    /** Goes on to picture [due], or as far as they are ready; answers which one that is. */
    fun to(due: Int): Int {
        while (number < due) {
            val one = ready.remove(number + 1) ?: break
            number++
            room.release()
            if (one !== NOTHING) now = one
        }
        return number
    }

    fun picture(): ImageBitmap? = now

    private companion object {
        const val IN_HAND = 40
        /** One that can't be read isn't waited for. */
        val NOTHING = ImageBitmap(1, 1)
    }
}

/** How large the opening is, which the loading page's logo goes by too. */
internal object OpeningReel {
    /** How wide and high the pictures are on a screen. */
    fun side(width: Float, height: Float) = minOf(width * 0.84f, height * 0.62f)

    /** Each picture takes in 1.6 times the logo, for the pieces to arrive from. */
    const val AROUND = 1.6f
}

/** The opening over all of KueTV, fading as it ends. */
@Composable
internal fun OpeningCover() {
    val seen = remember { Animatable(if (Opening.showing) 1f else 0f) }
    LaunchedEffect(Opening.showing) {
        when {
            Opening.showing -> seen.snapTo(1f)
            // The loading page has the same logo in the same place, so the opening's stays as it goes.
            LoadStep.onScreen -> seen.snapTo(0f)
            else -> seen.animateTo(0f, tween(FADE_MS))
        }
    }
    if (!Opening.showing && seen.value == 0f) return
    val context = LocalContext.current
    val pictures = remember { OpeningPictures(context.assets) }
    val logo = painterResource(R.drawable.kuetv_mark)
    var at by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { pictures.unpack() }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (at < FADES_MS) {
            withFrameNanos { now ->
                // A phone held up for a moment holds the opening up too: none of it is skipped.
                val to = at + ((now - last) / 1_000_000).coerceIn(0, LONGEST_STEP_MS)
                last = now
                if (pictures.to(due(to)) >= due(to)) at = to
            }
        }
        Opening.end()
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = seen.value }
            .background(Looks.backdrop)
            .pointerInput(Unit) { detectTapGestures { Opening.end() } }
            .clearAndSetSemantics {}
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val side = OpeningReel.side(size.width, size.height)
            // How far the last picture has turned into the logo as the phone draws it, sharp on any screen.
            val drawn = ((at - LOGO_MS) / (FACES_FRONT_MS - LOGO_MS).toFloat()).coerceIn(0f, 1f)
            if (drawn < 1f)
                pictures.picture()?.let {
                    drawImage(
                        it,
                        dstOffset =
                            IntOffset(((size.width - side) / 2).roundToInt(), ((size.height - side) / 2).roundToInt()),
                        dstSize = IntSize(side.roundToInt(), side.roundToInt()),
                    )
                }
            if (drawn > 0f) {
                val mark = side / OpeningReel.AROUND
                translate((size.width - mark) / 2, (size.height - mark) / 2) {
                    with(logo) { draw(Size(mark, mark), alpha = drawn) }
                }
            }
        }
    }
}

private const val PICTURES = 132
private const val PER_SECOND = 60

/** The number of the picture for [ms] in. */
private fun due(ms: Long): Int = (ms * PER_SECOND / 1000).toInt().coerceIn(0, PICTURES - 1)

private const val LOGO_MS = 2_000L
private const val FACES_FRONT_MS = 2_200L
/** The logo stays a moment, then all of it fades. */
private const val FADES_MS = 2_450L
private const val FADE_MS = 180
private const val LONGEST_STEP_MS = 50L
