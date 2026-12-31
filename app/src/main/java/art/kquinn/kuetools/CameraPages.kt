// v2026.12.31
package art.kquinn.kuetools

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorManager
import android.speech.tts.TextToSpeech
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

/** The camera looking through a page, with what drives it. */
@Composable
private fun Look(controller: LifecycleCameraController, modifier: Modifier, onView: (PreviewView) -> Unit = {}) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        controller.bindToLifecycle(owner)
        onDispose { controller.unbind() }
    }
    AndroidView(
        { c ->
            PreviewView(c).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                // Drawn as part of the page, so what it shows can be kept still.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
                onView(this)
            }
        },
        modifier,
    )
}

/** Small print made large, kept still, put in stronger colours, and read out loud. */
object MagnifyPage {
    private val PLAIN = ColorMatrix()
    private val STRONG = ColorMatrix().apply { setToSaturation(0f) }.also { grey ->
        // Pulled apart about the middle, so grey print goes black.
        for (r in 0..2) {
            for (c in 0..2) grey[r, c] = grey[r, c] * 2.2f
            grey[r, 4] = -150f
        }
    }
    private val TURNED = ColorMatrix().also { m ->
        for (r in 0..2) {
            for (c in 0..2) m[r, c] = -STRONG[r, c]
            m[r, 4] = 405f
        }
    }

    @Composable
    fun Show(onBack: () -> Unit) {
        var words by remember { mutableStateOf<String?>(null) }
        val said = words
        if (said != null) return Read(said) { words = null }
        Column(Modifier.fillMaxSize()) {
            Title("Magnifier", onBack)
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Need(Manifest.permission.CAMERA, "It needs the camera to see with. No picture is kept.", "the camera") { Glass { words = it } }
            }
        }
    }

    @Composable
    private fun Glass(onWords: (String) -> Unit) {
        val context = LocalContext.current
        val controller = remember { LifecycleCameraController(context) }
        var view by remember { mutableStateOf<PreviewView?>(null) }
        var still by remember { mutableStateOf<Bitmap?>(null) }
        var zoom by rememberSaveable { mutableFloatStateOf(0.35f) }
        var lit by rememberSaveable { mutableStateOf(false) }
        var ink by rememberSaveable { mutableIntStateOf(0) }
        var big by remember { mutableFloatStateOf(1f) }
        var moved by remember { mutableStateOf(Offset.Zero) }
        var reading by remember { mutableStateOf(false) }
        LaunchedEffect(zoom) { runCatching { controller.setLinearZoom(zoom) } }
        LaunchedEffect(lit) { runCatching { controller.enableTorch(lit) } }
        BackHandler(enabled = still != null) { still = null }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).clipToBounds()) {
                Look(controller, Modifier.fillMaxSize()) { view = it }
                still?.let { b ->
                    Image(
                        b.asImageBitmap(),
                        "Kept still",
                        Modifier.fillMaxSize()
                            .pointerInput(b) {
                                detectTransformGestures { _, pan, z, _ ->
                                    big = (big * z).coerceIn(1f, 8f)
                                    val room = Offset(size.width * (big - 1) / 2, size.height * (big - 1) / 2)
                                    moved = Offset((moved.x + pan.x).coerceIn(-room.x, room.x), (moved.y + pan.y).coerceIn(-room.y, room.y))
                                }
                            }
                            .graphicsLayer {
                                scaleX = big
                                scaleY = big
                                translationX = moved.x
                                translationY = moved.y
                            },
                        contentScale = ContentScale.Crop,
                        colorFilter = ColorFilter.colorMatrix(listOf(PLAIN, STRONG, TURNED)[ink]),
                    )
                }
            }
            if (still == null)
                Slider(zoom, { zoom = it }, colors = SliderDefaults.colors(thumbColor = K.Accent, activeTrackColor = K.Accent, inactiveTrackColor = K.Raised))
            else Picks(listOf("As it is", "Black on white", "White on black"), ink) { ink = it }
            if (reading) Working("Reading it")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Press(if (still == null) "Hold it still" else "Go on", modifier = Modifier.weight(1f)) {
                    if (still == null) {
                        still = view?.bitmap
                        big = 1f
                        moved = Offset.Zero
                    } else still = null
                }
                Press("Read it to me", main = false, modifier = Modifier.weight(1f)) {
                    val b = still ?: view?.bitmap ?: return@Press
                    reading = true
                    read(b) { t ->
                        reading = false
                        if (t.isNullOrBlank()) Tools.told = "There were no words to read. Move closer, or put the light on." else onWords(t)
                    }
                }
            }
            Button(if (lit) "Light off" else "Light on", icon = ToolIcons.TORCH) { lit = !lit }
        }
    }

    private fun read(b: Bitmap, then: (String?) -> Unit) {
        runCatching {
            val eyes = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            eyes
                .process(InputImage.fromBitmap(b, 0))
                .addOnSuccessListener { then(it.text) }
                .addOnFailureListener {
                    Report.note("reading: " + it.message)
                    then(null)
                }
                .addOnCompleteListener { eyes.close() }
        }
            .onFailure { then(null) }
    }

    /** What was read, in large letters, and out loud. */
    @Composable
    private fun Read(text: String, onDone: () -> Unit) {
        val context = LocalContext.current
        var size by rememberSaveable { mutableIntStateOf(24) }
        BackHandler(onBack = onDone)
        DisposableEffect(text) {
            Voice.say(context, text)
            onDispose { Voice.stop() }
        }
        Page("What it says", onDone) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Say it again", icon = KueSettings.Icons.PLAY) { Voice.say(context, text) }
                Button("Stop") { Voice.stop() }
            }
            Picks(listOf("Large", "Larger", "Largest"), listOf(24, 32, 40).indexOf(size)) { size = listOf(24, 32, 40)[it] }
            Words(text, size, bold = true)
        }
    }
}

/** The phone's own voice. */
object Voice {
    private var voice: TextToSpeech? = null

    fun say(context: Context, text: String) {
        val v = voice
        if (v != null) {
            v.speak(text, TextToSpeech.QUEUE_FLUSH, null, "read")
            return
        }
        voice =
            TextToSpeech(context.applicationContext) { ok ->
                if (ok == TextToSpeech.SUCCESS) {
                    voice?.language = Locale.UK
                    voice?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "read")
                } else {
                    voice = null
                    Tools.told = "This phone has no voice to read with"
                }
            }
    }

    fun stop() {
        voice?.stop()
    }
}

/** How tall a tree, a house or a ceiling is, and how far off: the phone pointed at its foot, then at its top. */
object TallPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        // How far above level the camera is pointed, in degrees.
        var up by remember { mutableDoubleStateOf(0.0) }
        var foot by remember { mutableStateOf<Double?>(null) }
        var top by remember { mutableStateOf<Double?>(null) }
        var you by rememberSaveable { mutableStateOf(Tools.kept("height", "170")) }
        val turn = remember { FloatArray(9) }
        val ok =
            Feel(Sensor.TYPE_ROTATION_VECTOR) { v, _ ->
                SensorManager.getRotationMatrixFromVector(turn, v)
                // The camera looks out of the back: how much of that is upward.
                up = up * 0.7 + Math.toDegrees(Math.asin((-turn[8]).toDouble().coerceIn(-1.0, 1.0))) * 0.3
            }
        Column(Modifier.fillMaxSize()) {
            Title("How tall?", onBack)
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ok) return@Column Words("This phone can't tell which way it's pointing.", 15, K.Soft)
                Need(Manifest.permission.CAMERA, "It needs the camera to aim with. No picture is kept.", "the camera") {
                    val controller = remember { LifecycleCameraController(context) }
                    val f = foot
                    val t = top
                    Words(
                        when {
                            f == null -> "1. Stand up straight and aim at its foot, where it meets the ground."
                            t == null -> "2. Without moving, aim at its top."
                            else -> "There it is."
                        },
                        17,
                        bold = true,
                    )
                    Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                        Look(controller, Modifier.fillMaxSize())
                        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                            val m = Offset(size.width / 2, size.height / 2)
                            for ((c, w) in listOf(Color.Black.copy(alpha = 0.5f) to 9f, Color(0xFFFFD23F) to 4f)) {
                                drawCircle(c, 34f, m, style = Stroke(w))
                                drawLine(c, Offset(m.x - 90, m.y), Offset(m.x - 34, m.y), w)
                                drawLine(c, Offset(m.x + 34, m.y), Offset(m.x + 90, m.y), w)
                                drawCircle(c, w, m)
                            }
                        }
                    }
                    if (f != null && t != null) {
                        // Held up to look through, a phone is at about the eyes: 11 cm below the top of the head.
                        val eye = ((you.number() ?: 170.0) - 11) / 100
                        val got = Sums.tall(eye, -f, t)
                        if (got == null) Words("That didn't work out. Aim lower for the foot, and stand further back for the top.", 15, KueSettings.Warn)
                        else
                            Card {
                                Line("Tall", "%.1f m".format(got.first) + ", " + feet(got.first), strong = true, colour = K.Accent)
                                Line("Away from you", "%.1f m".format(got.second))
                            }
                        Press("Again", ToolIcons.REFRESH, main = false, modifier = Modifier.fillMaxWidth()) {
                            foot = null
                            top = null
                        }
                    } else {
                        Ask("You are", you, "cm tall") {
                            you = it
                            Tools.keep("height", it)
                        }
                        Press(if (f == null) "That's its foot" else "That's its top", modifier = Modifier.fillMaxWidth()) { if (f == null) foot = up else top = up }
                    }
                    Words("On level ground it's usually within a tenth. Further back is better.", 13, K.Soft)
                }
            }
        }
    }

    private fun feet(m: Double): String {
        val inches = Math.round(m / 0.0254)
        return "${inches / 12} ft ${inches % 12} in"
    }
}
