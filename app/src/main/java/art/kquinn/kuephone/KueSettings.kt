// v2026.12.30
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Kue settings: one settings layout for every Kue app. The same eight groups in the same order with the same drawn
 * icons: Account, the app itself, Look and feel, Notifications, Backup and sync, Privacy and storage, Your Kue apps,
 * Help and about. Each group opens in place, one at a time.
 *
 * How each kind of setting behaves, the same in every app:
 * - A few choices: one row saying the chosen one; tapped, a list drops down ([Choices]).
 * - 5 or more choices: the row fans out underneath, one dot each ([FanOut]).
 * - A size or a number: − and + on one row ([Scale], [Stepper]).
 * - On or off: a switch in the app's colour ([Toggle]).
 * - Something to do: a filled button (each app's own).
 *
 * This file is the same in every Kue app, bar its package name and the settings' rows: KuePhone's are short, with a
 * thin line between, to keep its many settings to a page.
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
    val Good = Color(0xFF66BB6A)
    val Warn = Color(0xFFFFA62B)
    val Bad = Color(0xFFE5534B)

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

    /** A button at the top of a page, and Home's title row. */
    val TITLE_ROW = 48.dp
    const val TITLE_SP = 20
    /** The page header, the same in every Kue app: a strip with the handle, then one title line. */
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
        const val CROSS = "M6.5 6.5l11 11M17.5 6.5l-11 11"
        const val BOX = "M5 5h14v14H5z"
        const val BOX_TICK = "M5 5h14v14H5zM8 12.5l3 3 5-6"

        // Drawn for every screen of the Kue apps, in place of text signs and stock pictures. MORE, DOT and PLAY are
        // drawn filled.
        const val BACK = "M15 5l-7 7 7 7"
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
        const val MINUS = "M5 12h14"
        const val PLUS = "M12 5v14M5 12h14"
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
        /** An eye, open or crossed out: a password box shows what was typed, or hides it. */
        const val EYE =
            "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"
        const val EYE_OFF = EYE + "M3 3l18 18"
        const val SHUFFLE =
            "M4 7h3c4 0 6 10 10 10h3M17.5 14l2.5 3-2.5 3M4 17h3c1.5 0 2.6-1.3 3.6-3M13.4 10c1-1.7 2.1-3 3.6-3h3M17.5 4l2.5 3-2.5 3"
    }

    // Look and feel, kept on this phone and in Android's backup

    /** Text size, 0 to 4: 2 is normal. */
    var textStep by mutableIntStateOf(2)
        private set

    /** Stronger contrast: the soft grey text drawn nearly white. */
    var contrast by mutableStateOf(false)
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("kue-look", Context.MODE_PRIVATE)
        prefs = p
        textStep = p.getInt("textStep", 2).coerceIn(0, 4)
        contrast = p.getBoolean("contrast", false)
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

    /** Icons that are solid shapes, not lines (an outline as well would run them together). An app adds its own. */
    val solid = mutableSetOf<String>()

    // The parts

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

    /** One of the eight groups: its icon, name and a line saying how it is set now. Tapping opens it in place. */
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
        val turn by animateFloatAsState(if (open) 90f else 0f, tween(KueMotion.FOLD), label = "chevron")
        val opener = rememberOpener(open)
        // An open group's header lights up with a soft fade from the raised shade down to the panel, and the group gets
        // a thin edge, so a group stands apart from the sections inside it. It fades in as the group opens.
        val lit by animateFloatAsState(if (open) 1f else 0f, tween(KueMotion.FOLD), label = "lit")
        val groupShape = RoundedCornerShape(16.dp)
        Column(
            Modifier.fillMaxWidth()
                .opener(opener)
                .surface(look, groupShape)
                .border(1.dp, look.accent.copy(alpha = 0.35f * lit), groupShape)
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .background(
                        Brush.verticalGradient(listOf(look.raised.copy(alpha = lit), look.raised.copy(alpha = 0f)))
                    )
                    .clickable(role = Role.Button, onClickLabel = title, onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The app's own group has its logo; the rest a drawn icon.
                if (icon == Icons.APP) Image(painterResource(R.drawable.kue_app_phone), null, Modifier.size(38.dp))
                else
                    Box(
                        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(look.raised),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, 24.dp, look.accent)
                    }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    // One line each, so every group fits on the page without scrolling.
                    Say(title, 17, look.ink, look, bold = true, lines = 1)
                    Say(summary, 13, look.soft(), look, lines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.rotate(turn)) { Icon(Icons.CHEVRON, 18.dp, look.soft(), 2.2f) }
            }
            KueMotion.Fold(open) {
                Rows(look, Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 6.dp)) {
                    CompositionLocalProvider(LocalOpener provides opener) { content() }
                }
            }
        }
    }

    /**
     * A section inside a group: its name as a row that opens in place, and closes again. Closed until tapped, unless
     * Search all settings opened it.
     */
    @Composable
    fun Section(
        title: String,
        open: Boolean,
        look: Look,
        onToggle: () -> Unit,
        note: String = "",
        content: @Composable () -> Unit,
    ) {
        // Its name moves in to make room for its mark when open.
        val side by animateDpAsState(if (open) 12.dp else 0.dp, tween(KueMotion.FOLD), label = "side")
        val turn by animateFloatAsState(if (open) 90f else 0f, tween(KueMotion.FOLD), label = "section")
        val opener = rememberOpener(open)
        // Flat: no box round a section; open, it gets the cyan mark.
        Column(Modifier.fillMaxWidth().opener(opener).clip(RoundedCornerShape(12.dp))) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .nowMark(open, look)
                    .clickable(role = Role.Button, onClickLabel = title, onClick = onToggle)
                    .padding(start = side),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Say(title, 15, look.ink, look, bold = open, modifier = Modifier.weight(1f))
                // How it is set now, so it can be seen without opening it.
                if (note.isNotEmpty()) {
                    Say(note, 13, look.soft(), look, end = true, modifier = Modifier.widthIn(max = 180.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.rotate(turn)) { Icon(Icons.CHEVRON, 16.dp, look.soft(), 2.2f) }
            }
            KueMotion.Fold(open) {
                Rows(look, Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 6.dp)) {
                    CompositionLocalProvider(LocalOpener provides opener) { content() }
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

    /**
     * One setting for Search all settings: the group it is in ([group] is the group's own id), its section if any, its
     * name.
     */
    class Place(val group: String, val groupTitle: String, val section: String?, val label: String) {
        /** Where it lives, as Settings shows it: "Look and feel › Text size". */
        val trail: String
            get() = listOfNotNull(groupTitle, section).joinToString(" › ")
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

    /** Marks a row of a list for what lays it out ([Flow]): how far in the thin line by it starts. */
    private class RowOf(val from: Dp) : ParentDataModifier {
        override fun Density.modifyParentData(parentData: Any?): Any = this@RowOf
    }

    /** This is a row of a list, its words starting [from] in. */
    fun Modifier.row(from: Dp = 0.dp): Modifier = this then RowOf(from)

    private fun Modifier.row(icon: String?): Modifier = row(if (icon == null) 0.dp else SIGN)

    /**
     * What a pop-up holds, one under another with [gap] between; rows of a list close up, with a thin line between them
     * that starts under their words. So every pop-up reads as the lists in Settings do.
     */
    @Composable
    fun Flow(look: Look, modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable () -> Unit) {
        var lines by remember { mutableStateOf(emptyList<Pair<Int, Int>>()) }
        val colour = look.soft().copy(alpha = 0.14f)
        androidx.compose.ui.layout.Layout(
            content,
            modifier.drawBehind {
                for ((x, y) in lines) drawLine(
                    colour,
                    Offset(x.toFloat(), y.toFloat()),
                    Offset(size.width, y.toFloat()),
                    1.dp.toPx(),
                )
            },
        ) { parts, room ->
            val placed = parts.map {
                it.measure(room.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity))
            }
            val tops = IntArray(placed.size)
            val found = ArrayList<Pair<Int, Int>>()
            var y = 0
            // The last one with any height: whether it is a row, and there is one at all.
            var over: RowOf? = null
            var any = false
            placed.forEachIndexed { i, p ->
                if (p.height > 0) {
                    val row = parts[i].parentData as? RowOf
                    val above = over
                    if (row != null && above != null) found += minOf(row.from, above.from).roundToPx() to y
                    else if (any) y += gap.roundToPx()
                    over = row
                    any = true
                }
                tops[i] = y
                y += p.height
            }
            lines = found
            layout(room.maxWidth, y) { placed.forEachIndexed { i, p -> p.placeRelative(0, tops[i]) } }
        }
    }

    /** The sign a row of a menu starts with, so the words of every row start on one line. */
    @Composable
    private fun Sign(icon: String?, look: Look, colour: Color = look.accent) {
        if (icon != null) Box(Modifier.width(SIGN)) { Icon(icon, 22.dp, colour) }
    }

    /** How far in the words of a row start when it has a sign. */
    val SIGN = 40.dp

    /** One thing to do: its sign, a word or two, and what it does. */
    class Act(val icon: String, val word: String, val action: () -> Unit)

    /**
     * The few things done most, side by side at the head of a menu, each with the same room: a sign over its word. The
     * rest of the menu is rows under them.
     */
    @Composable
    fun Quick(acts: List<Act>, look: Look) {
        Row(Modifier.row().fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.Top) {
            for (a in acts) {
                val touch = remember {
                    MutableInteractionSource()
                }
                Column(
                    with(KueMotion) { Modifier.weight(1f).dips(touch) }
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            touch,
                            LocalIndication.current,
                            role = Role.Button,
                            onClickLabel = a.word,
                            onClick = a.action,
                        )
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(a.icon, 24.dp, look.accent)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        a.word,
                        color = look.ink,
                        fontSize = 12.sp,
                        fontFamily = look.font,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }

    /** A row that does something there and then. [bad]: it takes something away for good. */
    @Composable
    fun Do(label: String, look: Look, icon: String? = null, bad: Boolean = false, onClick: () -> Unit) {
        val ink = if (bad) Bad else look.ink
        Row(
            Modifier.row(icon)
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sign(icon, look, if (bad) Bad else look.accent)
            Say(label, 15, ink, look, modifier = Modifier.weight(1f))
        }
    }

    /** A few choices on one row: the name, the chosen one, and a list that drops down. */
    @Composable
    fun Choices(
        label: String,
        options: List<String>,
        chosen: Int,
        look: Look,
        icon: String? = null,
        onPick: (Int) -> Unit,
    ) {
        Drop(options, chosen, look, label, onPick, Modifier.row(icon)) { turn ->
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                Sign(icon, look)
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
                    border = BorderStroke(1.5.dp, look.soft().copy(alpha = 0.7f)),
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

    /** A size, 1 to [steps]: one row, like any other number. */
    @Composable
    fun Scale(label: String, steps: Int, chosen: Int, look: Look, onPick: (Int) -> Unit) =
        Stepper(label, chosen + 1, 1, steps, look) { onPick(it - 1) }

    /** A number with − and + either side, from [min] to [max] ([zeroWord] shown for 0, when 0 is allowed). */
    @Composable
    fun Stepper(
        label: String,
        value: Int,
        min: Int,
        max: Int,
        look: Look,
        zeroWord: String? = null,
        icon: String? = null,
        onChange: (Int) -> Unit,
    ) {
        Row(
            Modifier.row(icon).fillMaxWidth().heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sign(icon, look)
            Say(label, 15, look.ink, look, modifier = Modifier.weight(1f))
            val down = if (zeroWord != null && value == min) 0 else (value - 1).coerceAtLeast(min)
            val up = if (zeroWord != null && value == 0) min else (value + 1).coerceAtMost(max)
            Step(Icons.MINUS, "$label, less", down != value, look) { onChange(down) }
            Say(
                if (value == 0 && zeroWord != null) zeroWord else value.toString(),
                15,
                look.ink,
                look,
                bold = true,
                modifier = Modifier.width(34.dp).wrapContentWidth(),
            )
            Step(Icons.PLUS, "$label, more", up != value, look) { onChange(up) }
        }
    }

    /** One step of a [Stepper]: its drawn sign, greyed at the end of the range. */
    @Composable
    private fun Step(sign: String, label: String, can: Boolean, look: Look, onClick: () -> Unit) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label) {
                if (can) onClick()
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(sign, 20.dp, if (can) look.ink else look.soft().copy(alpha = 0.4f), 2.2f)
        }
    }

    /** A row that opens something: its name, how it is set now, and an arrow. */
    @Composable
    fun Go(label: String, value: String, look: Look, icon: String? = null, onClick: () -> Unit) {
        Row(
            Modifier.row(icon)
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sign(icon, look)
            Say(label, 15, look.ink, look, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (value.isNotEmpty())
                Say(value, 13, look.soft(), look, end = true, modifier = Modifier.widthIn(max = 180.dp))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.CHEVRON, 14.dp, look.soft(), 2.2f)
        }
    }

    /** Rows one under another with a thin line between, so they read as one list. */
    @Composable
    fun Rows(look: Look, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        var lines by remember { mutableStateOf(emptyList<Int>()) }
        val colour = look.soft().copy(alpha = 0.14f)
        androidx.compose.ui.layout.Layout(
            content,
            modifier.drawBehind {
                for (y in lines) drawLine(colour, Offset(0f, y.toFloat()), Offset(size.width, y.toFloat()), 1.dp.toPx())
            },
        ) { parts, room ->
            val placed = parts.map {
                it.measure(room.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity))
            }
            val tops = ArrayList<Int>()
            var y = 0
            for (p in placed) {
                tops += y
                y += p.height
            }
            lines = tops.filterIndexed { i, t -> t > 0 && placed[i].height > 0 }
            layout(room.maxWidth, y) { placed.forEachIndexed { i, p -> p.placeRelative(0, tops[i]) } }
        }
    }

    /** On or off: a switch in the app's colour, with a line saying what it does. */
    @Composable
    fun Toggle(
        label: String,
        detail: String,
        on: Boolean,
        look: Look,
        icon: String? = null,
        onChange: (Boolean) -> Unit,
    ) {
        Row(
            Modifier.row(icon)
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Switch, onClickLabel = label) { onChange(!on) }
                .padding(vertical = if (detail.isEmpty()) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sign(icon, look)
            Column(Modifier.weight(1f)) {
                Say(label, 15, look.ink, look)
                if (detail.isNotEmpty()) Say(detail, 12, look.soft(), look)
            }
            Spacer(Modifier.width(10.dp))
            Switch(on, look)
        }
    }

    /** The switch itself, for a row of another kind. */
    @Composable
    fun Switch(on: Boolean, look: Look, modifier: Modifier = Modifier) {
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
        Box(modifier.width(40.dp).height(24.dp).clip(RoundedCornerShape(50)).background(track)) {
            Box(Modifier.offset(x = 3.dp + 16.dp * x, y = 3.dp).size(18.dp).clip(CircleShape).background(Color.White))
        }
    }

    /** A plain line of information inside a group: a name and its value. */
    @Composable
    fun Fact(label: String, value: String, look: Look) {
        Row(Modifier.row().fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(label, 15, look.ink, look, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Say(value, 13, look.soft(), look, end = true, modifier = Modifier.widthIn(max = 200.dp))
        }
    }

    /** Words inside a group, as many lines as they need. */
    @Composable
    fun Note(text: String, look: Look) {
        Say(text, 13, look.soft(), look, modifier = Modifier.padding(vertical = 8.dp))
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
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
