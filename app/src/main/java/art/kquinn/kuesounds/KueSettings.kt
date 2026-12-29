// v2026.12.29
package art.kquinn.kuesounds

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

/**
 * Kue settings: one settings layout for every Kue app. The same eight groups in the same order with the same drawn
 * icons: Account, the app itself, Look and feel, Notifications, Backup and sync, Privacy and storage, Your Kue apps,
 * Help and about. Each group opens in place, one at a time.
 *
 * How each kind of setting behaves, the same in every app:
 * - A few choices: one row saying the chosen one; tapped, a list drops down ([Choices]).
 * - 5 or more choices: the row fans out underneath, one dot each ([FanOut]).
 * - A size: dots that grow ([Scale]).
 * - On or off: a switch in the app's colour ([Toggle]).
 * - Something to do: a filled button (each app's own).
 *
 * What the Kue apps share is the same here as in their own KueSettings.kt: change it in all of them.
 */
object KueSettings {
    /** An app's colours and font, handed to every part of the settings. */
    data class Look(
        val page: Color,
        val panel: Color,
        val raised: Color,
        val accent: Color,
        val onAccent: Color,
        val ink: Color,
        val soft: () -> Color,
        val font: FontFamily,
        /**
         * The third Kue colour, cyan: the light blue of the Kue K. Only for where you are and how far: the chosen
         * filter, progress bars, section labels and the header box's glow. Yellow stays the colour of the main thing to
         * do.
         */
        val cue: Color = Color(0xFF5CCEFF),
    )

    /**
     * What a colour says, in words and signs, the same in every Kue app: [Good] is done or safe, [Warn] is worth a
     * look, [Bad] is wrong or can't be undone.
     */
    val Good: Color
        get() = if (light) Color(0xFF2E7D32) else Color(0xFF66BB6A)

    val Warn: Color
        get() = if (light) Color(0xFFA85A00) else Color(0xFFFFA62B)

    val Bad: Color
        get() = if (light) Color(0xFFC62828) else Color(0xFFE5534B)

    /** A theme's colours. Each app's own K takes them from here, so a theme is the same in every Kue app. */
    class Colours(
        val page: Color,
        val panel: Color,
        val raised: Color,
        val accent: Color,
        /** What is drawn on something filled with [accent]. */
        val onAccent: Color,
        val ink: Color,
        val soft: Color,
        /** [soft] with Stronger contrast on. */
        val strong: Color,
        val cue: Color,
    ) {
        fun look(font: FontFamily): Look =
            Look(page, panel, raised, accent, onAccent, ink, { if (contrast) strong else soft }, font, cue)
    }

    /** Dark blue, deeper blue boxes, yellow, and the K's light blue. */
    val Dark =
        Colours(
            page = Color(0xFF0E1626),
            panel = Color(0xFF16213A),
            raised = Color(0xFF263A63),
            accent = Color(0xFFFFD23F),
            onAccent = Color(0xFF111111),
            ink = Color.White,
            soft = Color(0xFFB9C2D3),
            strong = Color(0xFFE8EDF5),
            cue = Color(0xFF5CCEFF),
        )

    /** A pale page and white boxes, the yellow and the blue deepened so that words in them can be read. */
    val Light =
        Colours(
            page = Color(0xFFF2F5FA),
            panel = Color(0xFFFFFFFF),
            raised = Color(0xFFE2E8F2),
            accent = Color(0xFF946300),
            onAccent = Color.White,
            ink = Color(0xFF101828),
            soft = Color(0xFF4B5563),
            strong = Color(0xFF1F2937),
            cue = Color(0xFF0A6FB0),
        )

    /** The colours of the theme showing. */
    val colours: Colours
        get() = if (light) Light else Dark

    /** A bright colour of an app's own, deepened on the light theme so a thin line or a word in it shows on white. */
    fun deepened(colour: Color): Color = if (light) lerp(colour, Color.Black, 0.32f) else colour

    /** The phone's own date and time pickers, on the theme showing. */
    val dialogs: Int
        get() =
            if (light) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            else android.R.style.Theme_DeviceDefault_Dialog_Alert

    /**
     * Once in each app, at the top of everything: the strips along the top and foot of the phone in the page's colour,
     * with signs that show on it, and the phone's own theme watched for Same as the phone. [clear]: the app draws under
     * the strips itself. [over]: something dark covers the whole screen, a picture or a cover, whatever the theme.
     */
    @Composable
    fun Bars(clear: Boolean = false, over: Boolean = false) {
        val night = isSystemInDarkTheme()
        val view = LocalView.current
        val page = if (over) android.graphics.Color.BLACK else colours.page.toArgb()
        val bright = light && !over
        SideEffect {
            phoneLight = !night
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = bright
                isAppearanceLightNavigationBars = bright
            }
            if (!clear) {
                window.setBackgroundDrawable(ColorDrawable(page))
                @Suppress("DEPRECATION")
                window.statusBarColor = page
                @Suppress("DEPRECATION")
                window.navigationBarColor = page
            }
        }
    }

    /**
     * The edge of what is typed in, dropped down or chosen from: thin and quiet, the same in every Kue app. Boxes have
     * the [hairline]. Use these rather than a one-off colour.
     */
    fun edgeColour(look: Look): Color = look.soft().copy(alpha = 0.28f)

    /** The edge of every box, as if lit from above: a hair of light along its top, nearly gone at its foot. */
    fun hairline(look: Look): Brush =
        Brush.verticalGradient(listOf(look.ink.copy(alpha = 0.18f), look.ink.copy(alpha = 0.05f)))

    /** The light on a box from above: next to nothing, and none on a light page, where a box is white as it is. */
    fun glow(look: Look): Brush =
        Brush.verticalGradient(
            listOf(
                look.raised.copy(alpha = if (look.ink.luminance() > 0.5f) 0.42f else 0f),
                look.raised.copy(alpha = 0f),
            )
        )

    /**
     * Every box in the Kue apps, on a page, in Settings and popping up: a shade off the page, a little light from
     * above, and a [hairline]. The shade tells the box from the page; the edge only finishes it.
     */
    fun Modifier.surface(
        look: Look,
        shape: Shape = RoundedCornerShape(16.dp),
        fill: Color = look.panel,
    ): Modifier = clip(shape).background(fill).background(glow(look)).border(1.dp, hairline(look), shape)

    /** The open or chosen row: a short cyan bar at its left, in place of a box. */
    fun Modifier.nowMark(on: Boolean, look: Look): Modifier =
        if (!on) this
        else
            this.drawBehind {
                val w = 3.dp.toPx()
                val h = size.height * 0.6f
                drawRoundRect(
                    look.cue,
                    topLeft = Offset(0f, (size.height - h) / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(w / 2f),
                )
            }

    fun Modifier.kueEdge(look: Look, shape: Shape = RoundedCornerShape(12.dp)): Modifier =
        this.border(1.dp, edgeColour(look), shape)

    /** The room inside a typed box: round words alone; beside a sign or a cross; with the [Eye] at its end. */
    val FIELD = PaddingValues(14.dp)
    val FIELD_ROW = PaddingValues(start = 14.dp, end = 8.dp)
    val FIELD_EYE = PaddingValues(start = 14.dp, top = 4.dp, end = 4.dp, bottom = 4.dp)

    /**
     * The box round anything typed, the same in every Kue app: 52 high or more, the panel's shade, the thin Kue edge.
     */
    fun Modifier.field(look: Look, inside: PaddingValues = FIELD): Modifier {
        val shape = RoundedCornerShape(12.dp)
        return fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(look.panel)
            .kueEdge(look, shape)
            .padding(inside)
    }

    /**
     * The Kue box: a card that fades from the raised shade at the top down to the panel shade, with the thin edge of
     * every box. Used for every box a person taps to go somewhere, in every Kue app.
     */
    fun Modifier.kueBox(look: Look, corner: Dp = 16.dp): Modifier {
        val shape = RoundedCornerShape(corner)
        return this.clip(shape)
            .background(Brush.verticalGradient(listOf(look.raised, look.panel)))
            .border(1.dp, hairline(look), shape)
    }

    /**
     * The header box at the top of a section's page: a Kue box with a soft cyan glow in its top left corner and a cyan
     * edge, so the page's own header stands apart from the boxes under it.
     */
    fun Modifier.kueHero(look: Look, corner: Dp = 16.dp): Modifier {
        val shape = RoundedCornerShape(corner)
        return this.clip(shape)
            .background(Brush.verticalGradient(listOf(look.raised, look.panel)))
            .background(
                Brush.radialGradient(
                    listOf(look.cue.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(0f, 0f),
                    radius = 700f,
                )
            )
            .border(1.dp, look.cue.copy(alpha = 0.24f), shape)
    }

    /** A label over a group of boxes ("LISTEN"): small capitals with a short cyan bar before them. */
    @Composable
    fun GroupLabel(text: String, look: Look, modifier: Modifier = Modifier) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 16.dp).clip(RoundedCornerShape(2.dp)).background(look.cue))
            Spacer(Modifier.size(8.dp))
            Say(text.uppercase(), 13, look.ink, look, bold = true)
        }
    }

    /** The one close button: a drawn cross, no box round it. */
    @Composable
    fun CloseButton(look: Look, label: String = "Close", size: Dp = 44.dp, onClick: () -> Unit) {
        Box(
            Modifier.size(size)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.CROSS, size * 0.42f, look.ink, 2.2f)
        }
    }

    /** The standard page header in every Kue app: a handle strip, then one title line. */
    val HANDLE_STRIP = 26.dp
    // A little taller than 40.
    val TITLE_ROW = 48.dp
    const val TITLE_SP = 20
    // The header itself, on pages and pop-ups alike: a third shorter, so more of the page shows. The handle is only a
    // mark: a pull anywhere at the top closes the page.
    val HEAD_STRIP = 16.dp
    val HEAD_ROW = 40.dp

    /**
     * The mark at the top of a page that says it pulls down. It widens with the pull ([near], 0 to 1) and turns yellow
     * once letting go would close the page.
     */
    @Composable
    fun Handle(near: Float, look: Look) {
        Box(
            Modifier.size(width = (44 + 20 * near).dp, height = 5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (near >= 1f) look.accent else look.soft().copy(alpha = 0.6f))
        )
    }

    /**
     * The one header for every pop-up page in the Kue apps: a grab handle, the title in the middle, one close cross on
     * the right (no second back arrow). Pull the header down to close. When the page under it is scrolled, the header
     * rolls up: the title gets smaller and the space round it closes up.
     */
    @Composable
    fun PanelHeader(title: String, look: Look, onClose: () -> Unit) {
        val page = KueMotion.page(onClose)
        Column(
            Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
                .surface(look)
                .draggable(
                    rememberDraggableState { page?.drag(it) },
                    Orientation.Vertical,
                    onDragStopped = { page?.letGo(it) ?: onClose() },
                )
        ) {
            Box(
                Modifier.fillMaxWidth().height(HEAD_STRIP).clickable(onClickLabel = "Close", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Handle(page?.stretch ?: 0f, look)
            }
            Box(
                Modifier.fillMaxWidth().heightIn(min = HEAD_ROW).padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                // On one line: a long name gets smaller to keep to it.
                BasicText(
                    title,
                    Modifier.padding(horizontal = 8.dp),
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(color = look.ink, fontFamily = look.font, fontWeight = FontWeight.SemiBold),
                    autoSize =
                        TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = TITLE_SP.sp, stepSize = 0.5.sp),
                )
            }
        }
    }

    /** The Kue apps, for "Your Kue apps". */
    data class KueApp(val name: String, val pkg: String, val download: String, val colour: Color, val logo: Int)

    // Every Kue phone app.
    val apps =
        listOf(
            KueApp(
                "KueTV",
                "art.kquinn.kuetv",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuetv/KueTV.apk",
                Color(0xFF0FB5A6),
                R.drawable.kue_app_tv,
            ),
            KueApp(
                "KueSounds",
                "art.kquinn.kuesounds",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuesounds/KueSounds.apk",
                Color(0xFFF5A524),
                R.drawable.kue_app_sounds,
            ),
            KueApp(
                "KueVault",
                "art.kquinn.kuevault",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuevault/KueVault.apk",
                Color(0xFF8A3FE0),
                R.drawable.kue_app_vault,
            ),
            KueApp(
                "KuePhotos",
                "art.kquinn.kuephotos",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuephotos/KuePhotos.apk",
                Color(0xFFF0479E),
                R.drawable.kue_app_photos,
            ),
            KueApp(
                "KuePhone",
                "art.kquinn.kuephone",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuephone/KuePhone.apk",
                Color(0xFF2461EB),
                R.drawable.kue_app_phone,
            ),
            KueApp(
                "KueHome",
                "art.kquinn.kuehome",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuehome/KueHome.apk",
                Color(0xFF8CC63F),
                R.drawable.kue_app_home,
            ),
            KueApp(
                "KueCar",
                "art.kquinn.kuecar",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuecar/KueCar.apk",
                Color(0xFFF7D417),
                R.drawable.kue_app_car,
            ),
            KueApp(
                "KueBooks",
                "art.kquinn.kuebooks",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuebooks/KueBooks.apk",
                Color(0xFF9A5F3C),
                R.drawable.kue_app_books,
            ),
            KueApp(
                "KueMoney",
                "art.kquinn.kuemoney",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuemoney/KueMoney.apk",
                Color(0xFF12904A),
                R.drawable.kue_app_money,
            ),
            KueApp(
                "KueHealth",
                "art.kquinn.kuehealth",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuehealth/KueHealth.apk",
                Color(0xFFE5262F),
                R.drawable.kue_app_health,
            ),
            KueApp(
                "KueTools",
                "art.kquinn.kuetools",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuetools/KueTools.apk",
                Color(0xFF7D8A97),
                R.drawable.kue_app_tools,
            ),
            KueApp(
                "KueDiary",
                "art.kquinn.kuediary",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuediary/KueDiary.apk",
                Color(0xFF38B6F2),
                R.drawable.kue_app_diary,
            ),
            KueApp(
                "KueGo",
                "art.kquinn.kuego",
                "https://github.com/kevinquinnart-bit/Kue/releases/download/kuego/KueGo.apk",
                Color(0xFFFF6A13),
                R.drawable.kue_app_go,
            ),
        )

    /** The eight groups' drawn icons, as lines on a 24 by 24 grid. Drawn for Kue, never stock icons. */
    object Icons {
        /** An eye, open or crossed out: a password box shows what was typed, or hides it. */
        const val EYE =
            "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"
        const val EYE_OFF = EYE + "M3 3l18 18"
        /** Four small squares: a place with more parts in it. The three dots are only for what can be done here. */
        const val PARTS = "M4.5 4.5h6v6h-6zM13.5 4.5h6v6h-6zM4.5 13.5h6v6h-6zM13.5 13.5h6v6h-6z"
        /** A house, for Home on the bar along the bottom. */
        const val HOME = "M4 11l8-6.5 8 6.5v8.5a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z"
        /** Three upright bars of different heights, for Library on the bar along the bottom. */
        const val LIBRARY = "M6 20V10M12 20V4M18 20V13"
        /** Round again: a circle with an arrow head, for Check everything again. */
        const val REFRESH = "M20 12a8 8 0 1 1-2.3-5.7M20 4.5v4.8h-4.8"
        const val ACCOUNT = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20c1.2-3.6 4-5.5 7.5-5.5s6.3 1.9 7.5 5.5"
        const val APP = "M5 4h14v16H5zM9.5 9v6M9.5 12l4-3M11 12l3 3"
        /** Look and feel: an artist's palette with four dabs of paint. */
        const val LOOK =
            "M12 3a9 9 0 0 0 0 18c1.2 0 2-.8 2-1.9 0-.5-.2-.9-.5-1.3-.3-.3-.5-.7-.5-1.2 0-1 .8-1.8 1.8-1.8H17a4 4 0 0 0 4-4C21 6.6 17 3 12 3z" +
                "M7.5 12.5a1.2 1.2 0 1 0 0-.01M9.5 8a1.2 1.2 0 1 0 0-.01M14 7a1.2 1.2 0 1 0 0-.01M17 10.5a1.2 1.2 0 1 0 0-.01"
        const val NOTICES = "M6 17V11a6 6 0 0 1 12 0v6l1.5 2h-15zM10 21h4"
        const val BACKUP = "M7 18a4.5 4.5 0 0 1-.5-9A6 6 0 0 1 18 8.5a4.5 4.5 0 0 1-.5 9.5M12 12v8M9 15l3-3 3 3"
        const val PRIVACY = "M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6zM9.5 12l2 2 3.5-4"
        const val KUE = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"
        const val HELP = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v6M12 7.5v.5"
        const val CHEVRON = "M9 5l7 7-7 7"
        // A cog with eight teeth.
        const val GEAR =
            "M10.31 5.21L10.5 2.52L13.5 2.52L13.69 5.21A7 7 0 0 1 15.61 6.0L17.64 4.23L19.77 6.36L18.0 8.39A7 7 0 0 1 18.79 10.31L21.48 10.5L21.48 13.5L18.79 13.69A7 7 0 0 1 18.0 15.61L19.77 17.64L17.64 19.77L15.61 18.0A7 7 0 0 1 13.69 18.79L13.5 21.48L10.5 21.48L10.31 18.79A7 7 0 0 1 8.39 18.0L6.36 19.77L4.23 17.64L6.0 15.61A7 7 0 0 1 5.21 13.69L2.52 13.5L2.52 10.5L5.21 10.31A7 7 0 0 1 6.0 8.39L4.23 6.36L6.36 4.23L8.39 6.0A7 7 0 0 1 10.31 5.21ZM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"
        const val TICK = "M5 12.5l4.5 4.5L19 7.5"
        const val STAR = "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 17l-5.2 2.7 1-5.9-4.3-4.1 5.9-.8z"
        const val MIC =
            "M12 3a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M9 21h6"
        /**
         * Podcasts: a play sign in a speech bubble, people talking that you press play on. The microphone stays for
         * saying what to play and naming a song by its sound.
         */
        const val PODCAST =
            "M6.5 4h11A3.5 3.5 0 0 1 21 7.5v7a3.5 3.5 0 0 1-3.5 3.5H12l-4.5 3.5V18h-1A3.5 3.5 0 0 1 3 14.5v-7A3.5 3.5 0 0 1 6.5 4zM10 8.2v5.6l4.8-2.8z"
        const val CROSS = "M6.5 6.5l11 11M17.5 6.5l-11 11"
        const val BOX = "M5 5h14v14H5z"
        const val BOX_TICK = "M5 5h14v14H5zM8 12.5l3 3 5-6"

        // Drawn for every screen of the Kue apps, in place of text signs and stock pictures. MORE, DOT and PLAY are
        // drawn filled.
        const val BACK = "M15 5l-7 7 7 7"
        // Three dots one above the other.
        const val MORE =
            "M12 4.6a1.4 1.4 0 1 1 0 2.8 1.4 1.4 0 0 1 0-2.8zM12 10.6a1.4 1.4 0 1 1 0 2.8 1.4 1.4 0 0 1 0-2.8zM12 16.6a1.4 1.4 0 1 1 0 2.8 1.4 1.4 0 0 1 0-2.8z"
        const val SEARCH = "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM15.2 15.2L20 20"
        const val HUB = "M4 11l8-7 8 7M6 9.5V20h12V9.5M10 20v-5h4v5"
        const val PLACES =
            "M4 6c0-1.7 3.6-3 8-3s8 1.3 8 3-3.6 3-8 3-8-1.3-8-3zM4 6v6c0 1.7 3.6 3 8 3s8-1.3 8-3V6M4 12v6c0 1.7 3.6 3 8 3s8-1.3 8-3v-6"
        const val THINGS = "M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8"
        const val PHOTO = "M4 6h16v13H4zM8.5 11a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM4 16.5l5-4.5 4 3.5 3-2.5 4 3.5"
        const val MUSIC =
            "M9 18V5.5l10-2.5v13M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z"
        const val FILM = "M4 5h16v14H4zM8 5v14M16 5v14M4 9.5h4M4 14.5h4M16 9.5h4M16 14.5h4"
        const val DOCUMENT = "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"
        const val PLUS = "M12 5v14M5 12h14"
        /** A minus, for making something shorter or less. */
        const val MINUS = "M5 12h14"
        const val DOT = "M12 8a4 4 0 1 1 0 8 4 4 0 0 1 0-8z"
        const val PLAY_NEXT = "M4 6h11M4 11h11M4 16h6M14 13.5l6 3.5-6 3.5z"
        const val QUEUE = "M4 6h14M4 11h14M4 16h7M17 13.5v7M13.5 17h7"
        // A whole note, stem and flag, with a plus.
        const val PLAYLIST = "M9 17V4c2.6.7 5 2.2 5 5.5M9 17a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM18 12v8M14 16h8"
        const val EDIT = "M4 20l1-4.5L15.5 5a2.1 2.1 0 0 1 3 3L8 18.5zM13.5 7l3 3"
        const val BIN = "M5 7h14M10 7V4.5h4V7M7 7l1 13h8l1-13M10.5 11v5.5M13.5 11v5.5"
        const val PHONE = "M7 3h10v18H7zM12 7v6.5M9.3 10.8L12 13.5l2.7-2.7M10.5 17.5h3"
        // A spanner, drawn even: an open jaw and a straight handle.
        const val FIX =
            "M17.8 3.7L13.7 7.8L16.2 10.3L20.3 6.2A5.06 5.06 0 0 1 13.5 12.9L6.1 20.2A1.67 1.67 0 0 1 3.8 17.9L11.1 10.5A5.06 5.06 0 0 1 17.8 3.7z"
        const val OPEN = "M14 4h6v6M20 4l-9 9M18 14v6H4V6h6"
        const val DISC = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 14a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"
        const val PLAY = "M8 5l11 7-11 7z"
        /** Sliders: the equaliser and sound settings. */
        const val EQUALISER = "M6 4v16M12 4v16M18 4v16M4 14h4M10 8h4M16 16h4"
        /** A crescent moon: the sleep timer. */
        const val SLEEP = "M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5z"
        /** An "i" in a circle: details about something. */
        const val INFO = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v6M12 7.5v.5"
        /** How a list is shown: plain rows, rows with pictures, big covers. */
        const val VIEW_LIST = "M4 6h16M4 12h16M4 18h16"
        const val VIEW_PICTURES = "M4 4h5v5H4zM12 6.5h8M4 15h5v5H4zM12 17.5h8"
        const val VIEW_COVERS = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"
        /** A screen with a play mark: a video to watch. */
        const val VIDEO = "M3 6h18v12H3zM10 9.5l5 2.5-5 2.5z"
        /** A globe: the web. */
        const val WEB =
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.5 2.6 3.7 5.6 3.7 9s-1.2 6.4-3.7 9c-2.5-2.6-3.7-5.6-3.7-9S9.5 5.6 12 3z"
        /** Lines of words with a note: lyrics. */
        const val LYRICS = "M4 5h11M4 9.5h11M4 14h6M18 16V5.5l3 1M18 16a2 2 0 1 1-4 0 2 2 0 0 1 4 0z"
        /** A tag: a kind of music. */
        const val GENRE = "M4 4h7.5l8.5 8.5-7.5 7.5L4 11.5zM8.5 8.5v.5"
        /** Up and down arrows with lines: sort. */
        const val SORT = "M7 4v16M4 17l3 3 3-3M13 6h7M13 11h5M13 16h3"
        /** A screen with waves: send to a TV or speaker. */
        const val CAST =
            "M3 18.5a2.5 2.5 0 0 1 2.5 2.5M3 14.5a6.5 6.5 0 0 1 6.5 6.5M3 10.5A10.5 10.5 0 0 1 13.5 21M3 7V5h18v14h-5"
        /** Three lines to hold and move: drag. */
        const val DRAG = "M6 8h12M6 12h12M6 16h12"
        /** A calendar: a date. */
        const val CALENDAR = "M4 6h16v14H4zM4 10.5h16M8.5 3.5v5M15.5 3.5v5"
        /** A bell with waves: a ringtone. */
        const val RING =
            "M7 16V11a5 5 0 0 1 10 0v5l1.5 2h-13zM10.5 21h3M3 9c.4-2 1.3-3.6 2.6-4.8M21 9c-.4-2-1.3-3.6-2.6-4.8"
        /** A person, round head over shoulders. */
        const val PERSON = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 21c.6-3.8 3.6-6 7.5-6s6.9 2.2 7.5 6"
        /** A pen nib with a line: who wrote it. */
        const val COMPOSER = "M14.5 4.5l5 5-8 8-6 1.5 1.5-6zM12 7l5 5M4 21h16"
        /** A radio: a box with a dial and an aerial. */
        const val RADIO = "M4 9h16v11H4zM8 9l9-5M14.5 14.5a2.5 2.5 0 1 0 0 .01M7 13h3M7 16h3"
        /** A padlock: kept upright. */
        const val LOCK = "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3"
        const val SHUFFLE =
            "M4 7h3c4 0 6 10 10 10h3M17.5 14l2.5 3-2.5 3M4 17h3c1.5 0 2.6-1.3 3.6-3M13.4 10c1-1.7 2.1-3 3.6-3h3M17.5 4l2.5 3-2.5 3"

        /** Profile pictures, drawn. Kept by the sign each profile has saved. */
        val pictures =
            linkedMapOf(
                "🙂" to
                    ("Smile" to
                        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM8.5 14.5c1 1.4 2.2 2 3.5 2s2.5-.6 3.5-2M9 9.5v1M15 9.5v1"),
                "🦊" to ("Fox" to "M4 4l4 5h8l4-5-1 9-7 7-7-7zM9.5 12.5v.5M14.5 12.5v.5M11 16h2"),
                "🐼" to
                    ("Panda" to
                        "M12 20a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM5 8a2 2 0 1 1 3-2.5M19 8a2 2 0 1 0-3-2.5M8.5 11.5l2 1.5M15.5 11.5l-2 1.5M11 16h2"),
                "🦁" to
                    ("Lion" to
                        "M12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10zM12 2.5l2 2.2 3-.8.4 3 2.8 1.3-1.3 2.8 1.3 2.8-2.8 1.3-.4 3-3-.8-2 2.2-2-2.2-3 .8-.4-3-2.8-1.3 1.3-2.8-1.3-2.8 2.8-1.3.4-3 3 .8zM10 11v.5M14 11v.5M11 14h2"),
                "🐸" to
                    ("Frog" to
                        "M4 15c0-4 3.5-6 8-6s8 2 8 6-3.5 5-8 5-8-1-8-5zM8 6.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM16 6.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM8.5 15.5c2 1.3 5 1.3 7 0"),
                "🐙" to
                    ("Octopus" to
                        "M6 11a6 6 0 0 1 12 0v2H6zM7 13c0 3-2 4-3 5M10 13v5c0 1-1 2-2 2M14 13v5c0 1 1 2 2 2M17 13c0 3 2 4 3 5M10 9.5v.5M14 9.5v.5"),
                "🚀" to
                    ("Rocket" to
                        "M12 2.5c3 2 4.5 5.5 4.5 9.5l-2 4h-5l-2-4c0-4 1.5-7.5 4.5-9.5zM12 8a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3zM7.5 12.5L5 15v3l4.5-2M16.5 12.5L19 15v3l-4.5-2M10.5 18.5L12 21.5l1.5-3"),
                "⚽" to
                    ("Football" to
                        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 8l3.3 2.4-1.3 3.8h-4l-1.3-3.8zM12 3v5M15.3 10.4l5-1.6M14 14.2l3 4.2M10 14.2l-3 4.2M8.7 10.4l-5-1.6"),
                "🎮" to
                    ("Game" to
                        "M7 8h10a4 4 0 0 1 4 4v3a3 3 0 0 1-5.4 1.8L14.5 15h-5l-1.1 1.8A3 3 0 0 1 3 15v-3a4 4 0 0 1 4-4zM7.5 11v3M6 12.5h3M15.5 12h.5M17.5 13.5h.5"),
                "🎸" to
                    ("Guitar" to
                        "M14 10l6.5-6.5M18.5 2.5l3 3M12.8 8.7a3.5 3.5 0 0 0-5.3.3c-.9 1.1-.4 2.6-1.6 3.4-1.4.9-3.4.9-3.4 3.4 0 2.7 2.4 5.2 5.2 5.2 2.5 0 2.5-2 3.4-3.4.8-1.2 2.3-.7 3.4-1.6a3.5 3.5 0 0 0 .3-5.3zM9 13.5a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3z"),
                "🌟" to ("Star" to STAR),
                "🍕" to
                    ("Pizza" to
                        "M4 6c5-2.7 11-2.7 16 0L12 21zM5.5 8.5c4-1.8 9-1.8 13 0M10 10.5v.5M14 12v.5M11.5 15v.5"),
            )

        /**
         * A tick, cross, star or box written at the start of a line ("✓ working"), as a drawn icon and the words left:
         * (icon, filled, words). No icon when the line starts with none of them.
         */
        fun lead(text: String): Triple<String?, Boolean, String> {
            val marks =
                listOf(
                    "★" to (STAR to true),
                    "✓" to (TICK to false),
                    "✗" to (CROSS to false),
                    "☑" to (BOX_TICK to false),
                    "☐" to (BOX to false),
                )
            for ((m, icon) in marks) if (text.startsWith("$m "))
                return Triple(icon.first, icon.second, text.removePrefix(m).trimStart())
            return Triple(null, false, text)
        }
    }

    // Look and feel, kept on this phone and in Android's backup

    /** Text size, 0 to 4: 2 is normal. */
    var textStep by mutableIntStateOf(2)
        private set

    /** Stronger contrast: the soft grey text drawn nearly white. */
    var contrast by mutableStateOf(false)
        private set

    /** The themes to choose from, named and ordered the same in every Kue app. */
    val THEMES = listOf("Dark", "Light", "Same as the phone")

    /** Which of [THEMES]. */
    var theme by mutableIntStateOf(0)
        private set

    /** Whether the phone itself is on its light theme. */
    private var phoneLight by mutableStateOf(false)

    /** Whether the light theme is showing. */
    val light: Boolean
        get() = theme == 1 || (theme == 2 && phoneLight)

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("kue-look", Context.MODE_PRIVATE)
        prefs = p
        theme = p.getInt("theme", 0).coerceIn(THEMES.indices)
        phoneLight =
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK !=
                Configuration.UI_MODE_NIGHT_YES
        textStep = p.getInt("textStep", 2).coerceIn(0, 4)
        contrast = p.getBoolean("contrast", false)
    }

    fun chooseTheme(to: Int) {
        theme = to.coerceIn(THEMES.indices)
        prefs?.edit()?.putInt("theme", theme)?.apply()
    }

    fun chooseTextStep(step: Int) {
        textStep = step.coerceIn(0, 4)
        prefs?.edit()?.putInt("textStep", textStep)?.apply()
    }

    fun chooseContrast(on: Boolean) {
        contrast = on
        prefs?.edit()?.putBoolean("contrast", on)?.apply()
    }

    /** How much bigger or smaller every word in the app is drawn. */
    val textScale: Float
        get() = floatArrayOf(0.85f, 0.92f, 1f, 1.12f, 1.25f)[textStep]

    // The parts

    /** Icons that are solid shapes, not lines (an outline as well would run them together). An app adds its own. */
    val solid = mutableSetOf<String>()

    @Composable
    fun Icon(path: String, size: Dp, colour: Color, width: Float = 1.8f, filled: Boolean = false) {
        val drawn = remember(path) { PathParser().parsePathString(path).toPath() }
        Canvas(Modifier.size(size)) {
            val s = this.size.minDimension / 24f
            withTransform({ scale(s, s, pivot = Offset.Zero) }) {
                if (filled || path in solid) drawPath(drawn, colour)
                if (path !in solid)
                    drawPath(
                        drawn,
                        colour,
                        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
            }
        }
    }

    /** Words in settings: as many lines as they need, unless [lines] says otherwise. */
    @Composable
    private fun Say(
        text: String,
        size: Int,
        colour: Color,
        look: Look,
        bold: Boolean = false,
        lines: Int = Int.MAX_VALUE,
        modifier: Modifier = Modifier,
        end: Boolean = false,
    ) {
        Text(
            text,
            modifier = modifier,
            textAlign = if (end) TextAlign.End else null,
            color = colour,
            fontSize = size.sp,
            fontFamily = look.font,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            lineHeight = (size * 1.3f).sp,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
    }

    /** Something that opens in place (a group or a section), so the page can move up to show it. */
    class Opener {
        val bring = BringIntoViewRequester()
        var coords: LayoutCoordinates? = null
    }

    /** Inside a settings box, where an action starts on the left rather than in the middle. */
    val LocalLeft = staticCompositionLocalOf { false }

    /** The group or section the current one sits in. */
    val LocalOpener = staticCompositionLocalOf<Opener?> { null }

    /**
     * Once it has opened, the page moves up to show it. Inside a group it shows from its own name down to the foot of
     * the group, so what comes after it shows too. At most 80% of the screen, so the name stays in sight. Nothing moves
     * when it shows.
     */
    @Composable
    fun rememberOpener(open: Boolean): Opener {
        val me = remember { Opener() }
        val parent = LocalOpener.current
        val most =
            with(LocalDensity.current) {
                (LocalConfiguration.current.screenHeightDp * 0.8f).dp.toPx()
            }
        androidx.compose.runtime.LaunchedEffect(open) {
            if (!open) return@LaunchedEffect
            delay(KueMotion.FOLD + 80L) // after it has opened out
            val mine = me.coords?.takeIf { it.isAttached } ?: return@LaunchedEffect
            val outer = parent?.coords?.takeIf { it.isAttached }
            if (parent != null && outer != null) {
                val top = outer.localPositionOf(mine, Offset.Zero).y
                parent.bring.bringIntoView(Rect(0f, top, 1f, minOf(outer.size.height.toFloat(), top + most)))
            } else {
                me.bring.bringIntoView(Rect(0f, 0f, 1f, minOf(mine.size.height.toFloat(), most)))
            }
        }
        return me
    }

    private fun Modifier.opener(o: Opener): Modifier =
        bringIntoViewRequester(o.bring).onGloballyPositioned { o.coords = it }

    /**
     * One of the groups: a line with its sign, name, how it is set now and an arrow. Tapped, it opens as a page of its
     * own, its sections as boxes with yellow headings, rather than opening in place inside the list. KueSounds first;
     * once settled, the same in every Kue app.
     */
    @Composable
    fun Group(
        icon: String,
        title: String,
        summary: String,
        open: Boolean,
        look: Look,
        onToggle: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        val opener = rememberOpener(open)
        // A line inside its box (Headed), as a line on a sheet: white sign, words, arrow.
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = title, onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { Icon(icon, 20.dp, look.ink) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Say(title, 15, look.ink, look, bold = true, lines = 1)
                Say(summary, 13, look.soft(), look, lines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.CHEVRON, 16.dp, look.soft(), 2.2f)
        }
        if (open)
            KueMotion.Over(onToggle, look.page) { close ->
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    PanelHeader(title, look, close)
                    Column(
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CompositionLocalProvider(LocalOpener provides opener) { content() }
                    }
                }
            }
    }

    /**
     * Groups of lines under a yellow heading, in a box: Settings' own groups on its first page, and anything else
     * listed the same way.
     */
    @Composable
    fun Headed(title: String, icon: String, look: Look, content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier.fillMaxWidth()
                .surface(look, shape, look.raised)
                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, 16.dp, look.accent)
                Spacer(Modifier.width(8.dp))
                Say(title, 13, look.accent, look, bold = true)
            }
            content()
        }
    }

    /**
     * A section inside a group's page: a box with its name as a yellow heading, and what is waiting in it under that,
     * then everything in it. Always open; Search all settings scrolls to it.
     *
     * [filled]: for one that is set up once and left, such as an account or a key. Not null when it is done: a few
     * words on what is there. It is then one line with a yellow tick; a tap opens it and another folds it. [typed] is
     * what is being typed in it: once that is done and has stood still a moment, it folds by itself, never while still
     * being typed.
     */
    @Composable
    fun Section(
        title: String,
        open: Boolean,
        look: Look,
        note: String = "",
        filled: String? = null,
        typed: Any? = null,
        content: @Composable () -> Unit,
    ) {
        val opener = rememberOpener(open)
        val shape = RoundedCornerShape(16.dp)
        var shown by remember { mutableStateOf(filled == null || open) }
        val first = remember { typed }
        androidx.compose.runtime.LaunchedEffect(typed, filled != null) {
            if (typed != first && filled != null) {
                delay(2_500)
                shown = false
            }
        }
        androidx.compose.runtime.LaunchedEffect(open) { if (open) shown = true }
        val showing = filled == null || shown
        Column(Modifier.fillMaxWidth().opener(opener).surface(look, shape).padding(horizontal = 14.dp)) {
            // The heading alone folds and opens it, so a tap inside doesn't close it.
            Row(
                Modifier.fillMaxWidth()
                    .then(
                        if (filled != null)
                            Modifier.clickable(onClickLabel = (if (showing) "Fold up " else "Open ") + title) {
                                shown = !shown
                            }
                        else Modifier
                    )
                    .padding(top = 14.dp, bottom = if (showing) 10.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Say(headingCase(title), 15, look.accent, look, bold = true)
                    if (note.isNotEmpty()) Say(note, 13, look.ink, look, bold = true)
                    if (!filled.isNullOrEmpty() && !showing) Say(filled, 13, look.soft(), look)
                }
                if (filled != null) Icon(Icons.TICK, 22.dp, look.accent, 2.6f)
            }
            KueMotion.Fold(showing) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CompositionLocalProvider(
                        LocalOpener provides opener,
                        LocalLeft provides true,
                    ) {
                        content()
                    }
                }
            }
        }
    }

    // The Kue rows of choices

    /** The first row of choices: yellow with dark bold words when chosen, a dark panel with white words when not. */
    @Composable
    fun MainChip(text: String, on: Boolean, look: Look, modifier: Modifier = Modifier, onClick: () -> Unit) {
        val fill by animateColorAsState(if (on) look.accent else look.panel, tween(KueMotion.SWAP), label = "chip")
        Box(
            modifier
                .height(40.dp)
                .clip(RoundedCornerShape(50))
                .background(fill)
                .clickable(role = Role.Tab, onClickLabel = text, onClick = onClick)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Say(text, 15, if (on) look.onAccent else look.ink, look, bold = on)
        }
    }

    /**
     * The second row, under the first: filters. Chosen is filled cyan with dark bold words; the rest are an outline
     * with soft words. [tight]: little room either side, for a row of narrow ones such as the days of the week.
     */
    @Composable
    fun SubChip(
        text: String,
        on: Boolean,
        look: Look,
        modifier: Modifier = Modifier,
        tight: Boolean = false,
        onClick: () -> Unit,
    ) {
        val fill by
            animateColorAsState(if (on) look.cue else look.cue.copy(alpha = 0f), tween(KueMotion.SWAP), label = "chip")
        Box(
            modifier
                .height(32.dp)
                .clip(RoundedCornerShape(50))
                .background(fill)
                .then(if (on) Modifier else Modifier.border(1.dp, look.raised, RoundedCornerShape(50)))
                .clickable(role = Role.Tab, onClickLabel = text, onClick = onClick)
                .padding(horizontal = if (tight) 2.dp else 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Say(text, 13, if (on) look.page else look.soft(), look, bold = on)
        }
    }

    /**
     * One setting for Search all settings: the group it is in ([group] is the group's own id), its section if any, its
     * name.
     */
    class Place(val group: String, val groupTitle: String, val section: String?, val label: String) {
        /** Where it lives, as Settings shows it: "Look and feel › Text size". */
        val trail: String
            get() = listOfNotNull(groupTitle, section?.let { headingCase(it) }).joinToString(" › ")
    }

    /** The settings among [all] whose name, section or group hold every word typed, those named for it first. */
    fun find(all: List<Place>, typed: String): List<Place> {
        val words = typed.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return all.filter { p ->
                val text = (p.label + " " + p.trail).lowercase()
                words.all { it in text }
            }
            .sortedBy { p -> if (words.all { it in p.label.lowercase() }) 0 else 1 }
            .take(20)
    }

    /**
     * Search all settings: a box at the top of Settings; each setting found shows where it lives, and tapping it opens
     * its group and section.
     */
    @Composable
    fun Search(
        query: String,
        all: List<Place>,
        look: Look,
        onQuery: (String) -> Unit,
        focus: Boolean = false,
        onPick: (Place) -> Unit,
    ) {
        // Opened from the search icon: the typing goes straight into the box.
        val typing = remember { FocusRequester() }
        if (focus) androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { typing.requestFocus() } }
        Row(
            Modifier.field(look, FIELD_ROW),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.SEARCH, 20.dp, look.soft())
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Say("Search all settings", 15, look.soft(), look)
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = look.ink, fontSize = 15.sp, fontFamily = look.font),
                    cursorBrush = SolidColor(look.accent),
                    modifier = Modifier.fillMaxWidth().focusRequester(typing),
                )
            }
            if (query.isNotEmpty()) Clear(look) { onQuery("") }
        }
        if (query.isNotBlank()) {
            val hits = find(all, query)
            if (hits.isEmpty()) Note("No setting has that word in it.", look)
            for (p in hits) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClickLabel = p.label) { onPick(p) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Say(p.label, 15, look.ink, look, bold = true)
                    Say("Settings › " + p.trail, 13, look.soft(), look)
                }
            }
        }
    }

    /** Search all settings as an icon at the top right of Settings: yellow while the search box is showing. */
    @Composable
    fun SearchButton(on: Boolean, look: Look, onClick: () -> Unit) {
        Box(
            Modifier.size(TITLE_ROW)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Search all settings", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.SEARCH, 22.dp, if (on) look.accent else look.ink, 2.2f)
        }
    }

    /**
     * A yellow heading's words: each word capitalised but the small ones, and "and" as "&" ("Playback & Listening").
     * Lines stay as written.
     */
    fun headingCase(words: String): String {
        val small = setOf("a", "an", "of", "on", "to", "the", "for", "in", "or", "by", "with")
        return words
            .split(' ')
            .mapIndexed { i, w ->
                when {
                    w == "and" -> "&"
                    i > 0 && w in small -> w
                    w.isEmpty() -> w
                    else -> w.replaceFirstChar { it.uppercaseChar() }
                }
            }
            .joinToString(" ")
    }

    /** A heading over Settings' groups on its first page, yellow. */
    @Composable
    fun GroupHeading(text: String, look: Look) {
        Say(text, 15, look.accent, look, bold = true, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
    }

    /** The eye at the end of a password box: tapped, what was typed shows; tapped again, it is dots. */
    @Composable
    fun Eye(shown: Boolean, look: Look, onClick: () -> Unit) {
        Box(
            Modifier.size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (shown) "Hide password" else "Show password",
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (shown) Icons.EYE_OFF else Icons.EYE, 22.dp, look.soft())
        }
    }

    /** The cross at the end of a typed box: empties it. */
    @Composable
    fun Clear(look: Look, onClick: () -> Unit) {
        Box(
            Modifier.size(36.dp)
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Clear", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.CROSS, 16.dp, look.soft(), 2.2f)
        }
    }

    /**
     * The bar along the bottom of an app with parts side by side: [parts] are each part's own value, its name and its
     * sign. The one showing is yellow, its sign a little higher (104), and the line at the top edge slides to it (1).
     */
    @Composable
    fun <T> Bar(parts: List<Triple<T, String, String>>, at: T, look: Look, onPick: (T) -> Unit) {
        val n = parts.indexOfFirst { it.first == at }
        val slide by
            animateFloatAsState(
                n.coerceAtLeast(0).toFloat(),
                tween(KueMotion.SWITCH, easing = KueMotion.settle),
                label = "bar",
            )
        Row(
            Modifier.fillMaxWidth().height(60.dp).background(look.panel).drawBehind {
                val each = size.width / parts.size
                if (n >= 0)
                    drawRoundRect(
                        look.accent,
                        Offset(each * (slide + 0.2f), 0f),
                        Size(each * 0.6f, 3.dp.toPx()),
                        CornerRadius(1.5.dp.toPx()),
                    )
            }
        ) {
            for ((i, p) in parts.withIndex()) {
                val lift by
                    animateFloatAsState(
                        if (i == n) 1f else 0f,
                        tween(KueMotion.PRESS, easing = KueMotion.spring),
                        label = "lift",
                    )
                val colour = if (i == n) look.accent else look.soft()
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab, onClickLabel = p.second) {
                        onPick(p.first)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.graphicsLayer { translationY = -2.dp.toPx() * lift }) { Icon(p.third, 22.dp, colour) }
                    Spacer(Modifier.height(4.dp))
                    Say(p.second, 12, colour, look, bold = i == n, lines = 1)
                }
            }
        }
    }

    /** A small heading inside a group. */
    @Composable
    fun Heading(text: String, look: Look) {
        Say(text, 13, look.soft(), look, modifier = Modifier.padding(top = 6.dp))
    }

    /** One dot: filled when chosen. */
    @Composable
    private fun Dot(on: Boolean, look: Look, size: Dp = 18.dp) {
        Box(
            Modifier.size(size)
                .clip(CircleShape)
                .border(2.dp, if (on) look.accent else look.soft().copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (on) Box(Modifier.size(size * 0.48f).clip(CircleShape).background(look.accent))
        }
    }

    /** A few choices on one row: the name, the chosen one, and a list that drops down. */
    @Composable
    fun Choices(label: String, options: List<String>, chosen: Int, look: Look, onPick: (Int) -> Unit) {
        Drop(options, chosen, look, label, onPick) { turn ->
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                Say(label, 15, look.ink, look, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Say(
                    options.getOrElse(chosen) { "" },
                    13,
                    look.soft(),
                    look,
                    modifier = Modifier.widthIn(max = 180.dp),
                    end = true,
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.rotate(turn)) { Icon(Icons.CHEVRON, 14.dp, look.soft(), 2.2f) }
            }
        }
    }

    /**
     * Anything tapped to choose from a short list: [anchor] is what shows (given the arrow's turn), the list drops over
     * the page beside it, so nothing on the page moves.
     */
    @Composable
    fun Drop(
        options: List<String>,
        chosen: Int,
        look: Look,
        label: String,
        onPick: (Int) -> Unit,
        modifier: Modifier = Modifier,
        atStart: Boolean = false,
        anchor: @Composable (Float) -> Unit,
    ) {
        var open by remember { mutableStateOf(false) }
        val turn by animateFloatAsState(if (open) 270f else 90f, tween(KueMotion.FOLD), label = "drop")
        Box(
            modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.DropdownList, onClickLabel = label) {
                open = true
            }
        ) {
            anchor(turn)
            Box(Modifier.align(if (atStart) Alignment.BottomStart else Alignment.BottomEnd)) {
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    shape = RoundedCornerShape(12.dp),
                    containerColor = look.raised,
                    border = BorderStroke(1.dp, edgeColour(look)),
                ) {
                    options.forEachIndexed { i, o ->
                        Row(
                            Modifier.heightIn(min = 46.dp)
                                .fillMaxWidth()
                                .clickable(role = Role.RadioButton, onClickLabel = o) {
                                    open = false
                                    onPick(i)
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Dot(i == chosen, look)
                            Spacer(Modifier.width(12.dp))
                            Say(o, 15, look.ink, look)
                        }
                    }
                }
            }
        }
    }

    /** 5 or more choices: one row saying the chosen one; tapped, the options fan out underneath, one dot each. */
    @Composable
    fun FanOut(
        label: String,
        options: List<String>,
        chosen: Int,
        open: Boolean,
        look: Look,
        onOpen: (Boolean) -> Unit,
        onPick: (Int) -> Unit,
    ) {
        val turn by animateFloatAsState(if (open) 90f else 0f, tween(KueMotion.FOLD), label = "fan")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(12.dp)).clickable(
                role = Role.Button,
                onClickLabel = label,
            ) {
                onOpen(!open)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Say(label, 15, look.ink, look, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Say(options.getOrElse(chosen) { "" }, 13, look.soft(), look, modifier = Modifier.weight(1f), end = true)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.rotate(turn)) { Icon(Icons.CHEVRON, 16.dp, look.soft(), 2.2f) }
        }
        KueMotion.Fold(open) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp)) {
                options.forEachIndexed { i, o ->
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.RadioButton, onClickLabel = o) {
                                onPick(i)
                                onOpen(false)
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(i == chosen, look)
                        Spacer(Modifier.width(12.dp))
                        Say(o, 15, look.ink, look)
                    }
                }
            }
        }
    }

    /** A size: dots that grow, the chosen one filled. */
    @Composable
    fun Scale(label: String, steps: Int, chosen: Int, look: Look, onPick: (Int) -> Unit) {
        Heading(label, look)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Say("Aa", 12, look.ink, look)
            for (i in 0 until steps) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape).clickable(
                        role = Role.RadioButton,
                        onClickLabel = "$label ${i + 1} of $steps",
                    ) {
                        onPick(i)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    val d = (10 + i * 4).dp
                    if (i == chosen) Box(Modifier.size(d).clip(CircleShape).background(look.accent))
                    else
                        Box(
                            Modifier.size(d)
                                .clip(CircleShape)
                                .border(2.dp, look.soft().copy(alpha = 0.55f), CircleShape)
                        )
                }
            }
            Say("Aa", 20, look.ink, look, bold = true)
        }
    }

    /**
     * On or off: a switch in the app's colour, with a line saying what it does. [locked]: another choice settles it, so
     * it is dimmed and can't be tapped.
     */
    @Composable
    fun Toggle(
        label: String,
        detail: String,
        on: Boolean,
        look: Look,
        locked: Boolean = false,
        onChange: (Boolean) -> Unit,
    ) {
        val x by
            animateFloatAsState(
                if (on) 1f else 0f,
                tween(KueMotion.SWITCH, easing = KueMotion.settle),
                label = "switch",
            )
        val track by
            animateColorAsState(
                if (on) look.accent else look.soft().copy(alpha = 0.35f),
                tween(KueMotion.FOLD),
                label = "track",
            )
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .toggleable(on, enabled = !locked, role = Role.Switch, onValueChange = onChange)
                .alpha(if (locked) 0.5f else 1f)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Say(label, 15, look.ink, look)
                if (detail.isNotEmpty()) Say(detail, 12, look.soft(), look, lines = 4)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(50)).background(track)) {
                Box(
                    Modifier.offset(x = 3.dp + 20.dp * x, y = 3.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
    }

    /** A plain line of information inside a group: a name and its value. */
    @Composable
    fun Fact(label: String, value: String, look: Look) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(label, 15, look.ink, look, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Say(value, 13, look.soft(), look, modifier = Modifier.weight(1f), end = true)
        }
    }

    /** Words inside a group, as many lines as they need. */
    @Composable
    fun Note(text: String, look: Look, lines: Int = 8) {
        Say(text, 13, look.soft(), look, lines = lines)
    }

    /** The line under "Your Kue apps": how many of the others are on this phone. */
    fun appsLine(context: Context): String {
        val others = apps.filter { it.pkg != context.packageName }
        val on = others.count { context.packageManager.getLaunchIntentForPackage(it.pkg) != null }
        return "$on of " + others.size + " on this phone"
    }

    /** Your Kue apps: the other Kue apps, Open when it is on this phone, Get when it is not. */
    @Composable
    fun KueApps(self: String, look: Look) {
        val context = LocalContext.current
        apps
            .filter { it.pkg != self }
            .forEach { app ->
                val launch = context.packageManager.getLaunchIntentForPackage(app.pkg)
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = (if (launch != null) "Open " else "Get ") + app.name,
                        ) {
                            val intent = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(app.download))
                            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The app's own logo, as on its icon.
                    Image(
                        painter = painterResource(app.logo),
                        contentDescription = null,
                        modifier = Modifier.size(38.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Say(app.name, 15, look.ink, look, bold = true, modifier = Modifier.weight(1f))
                    Say(
                        if (launch != null) "Open" else "Get",
                        15,
                        if (launch != null) look.accent else look.ink,
                        look,
                        bold = true,
                    )
                }
            }
    }

    /** Opens this app's page in the phone's own settings, where its permissions are. */
    fun openPermissions(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
