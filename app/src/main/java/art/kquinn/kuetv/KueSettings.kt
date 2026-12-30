// v2026.12.30
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp

/** What KueTV shares with the other Kue apps: the icons drawn for all of them, and the list of the apps. */
object KueSettings {
    /** A Kue app: its name, its package, where it is downloaded from and its logo. */
    data class KueApp(val name: String, val pkg: String, val download: String, val logo: Int)

    /** Every Kue app, in the order they all list them. Only the first three are any use on a TV. */
    private val apps =
        listOf(
            "KueTV" to R.drawable.kue_app_tv,
            "KueSounds" to R.drawable.kue_app_sounds,
            "KueVault" to R.drawable.kue_app_vault,
            "KuePhotos" to R.drawable.kue_app_photos,
            "KuePhone" to R.drawable.kue_app_phone,
            "KueHome" to R.drawable.kue_app_home,
            "KueCar" to R.drawable.kue_app_car,
            "KueBooks" to R.drawable.kue_app_books,
            "KueMoney" to R.drawable.kue_app_money,
            "KueHealth" to R.drawable.kue_app_health,
            "KueTools" to R.drawable.kue_app_tools,
            "KueDiary" to R.drawable.kue_app_diary,
            "KueGo" to R.drawable.kue_app_go,
        )

    /** The other Kue apps to offer here: all of them on a [phone], those that work on a TV on a TV. */
    fun others(phone: Boolean): List<KueApp> =
        apps.drop(1).take(if (phone) apps.size else 2).map { (name, logo) ->
            val id = name.lowercase()
            val download = "https://github.com/kevinquinnart-bit/Kue/releases/download/$id/$name.apk"
            KueApp(name, "art.kquinn.$id", download, logo)
        }

    /**
     * The Kue icons, as lines on a 24 by 24 grid. Drawn for Kue, never stock icons. DOT, PLAY and STAR are also drawn
     * filled.
     */
    object Icons {
        const val ACCOUNT = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20c1.2-3.6 4-5.5 7.5-5.5s6.3 1.9 7.5 5.5"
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
        const val CROSS = "M6.5 6.5l11 11M17.5 6.5l-11 11"
        const val BOX = "M5 5h14v14H5z"
        const val BOX_TICK = "M5 5h14v14H5zM8 12.5l3 3 5-6"
        const val BACK = "M15 5l-7 7 7 7"
        const val SEARCH = "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM15.2 15.2L20 20"
        const val HUB = "M4 11l8-7 8 7M6 9.5V20h12V9.5M10 20v-5h4v5"
        const val THINGS = "M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8"
        const val FILM = "M4 5h16v14H4zM8 5v14M16 5v14M4 9.5h4M4 14.5h4M16 9.5h4M16 14.5h4"
        const val DOCUMENT = "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"
        const val PLUS = "M12 5v14M5 12h14"
        const val DOT = "M12 8a4 4 0 1 1 0 8 4 4 0 0 1 0-8z"
        const val PLAY_NEXT = "M4 6h11M4 11h11M4 16h6M14 13.5l6 3.5-6 3.5z"
        const val EDIT = "M4 20l1-4.5L15.5 5a2.1 2.1 0 0 1 3 3L8 18.5zM13.5 7l3 3"
        const val BIN = "M5 7h14M10 7V4.5h4V7M7 7l1 13h8l1-13M10.5 11v5.5M13.5 11v5.5"
        // A spanner, drawn even: an open jaw and a straight handle.
        const val FIX =
            "M17.8 3.7L13.7 7.8L16.2 10.3L20.3 6.2A5.06 5.06 0 0 1 13.5 12.9L6.1 20.2A1.67 1.67 0 0 1 3.8 17.9L11.1 10.5A5.06 5.06 0 0 1 17.8 3.7z"
        const val PLAY = "M8 5l11 7-11 7z"
        /** Sliders: the equaliser and sound settings. */
        const val EQUALISER = "M6 4v16M12 4v16M18 4v16M4 14h4M10 8h4M16 16h4"
        /** A crescent moon: the sleep timer. */
        const val SLEEP = "M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5z"
        /** An "i" in a circle: details about something. */
        const val INFO = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v6M12 7.5v.5"
        /** How a list is shown: plain rows, rows with pictures, big covers. */
        const val VIEW_LIST = "M4 6h16M4 12h16M4 18h16"
        /** A screen with a play mark: a video to watch. */
        const val VIDEO = "M3 6h18v12H3zM10 9.5l5 2.5-5 2.5z"
        /** A globe: the web. */
        const val WEB =
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.5 2.6 3.7 5.6 3.7 9s-1.2 6.4-3.7 9c-2.5-2.6-3.7-5.6-3.7-9S9.5 5.6 12 3z"
        /** A screen with waves: send to a TV or speaker. */
        const val CAST =
            "M3 18.5a2.5 2.5 0 0 1 2.5 2.5M3 14.5a6.5 6.5 0 0 1 6.5 6.5M3 10.5A10.5 10.5 0 0 1 13.5 21M3 7V5h18v14h-5"
        /** A person, round head over shoulders. */
        const val PERSON = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 21c.6-3.8 3.6-6 7.5-6s6.9 2.2 7.5 6"
        /** A padlock: kept upright. */
        const val LOCK = "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3"
        const val UP = "M12 6l8 12H4z"
        const val DOWN = "M12 18L4 6h16z"
        const val PLAY_BACK = "M16 5L5 12l11 7z"
        const val FETCH = "M12 4v11M7.5 10.5L12 15l4.5-4.5M5 19.5h14"
        const val MOVE = "M12 4v16M8 8l4-4 4 4M8 16l4 4 4-4"
        const val AGAIN = "M5 5v5h5M5.5 10a7.5 7.5 0 1 1-1 4.5"
        const val LIVE_DOT = "M12 6a6 6 0 1 0 0 12a6 6 0 1 0 0-12z"

        /** Profile pictures. Each is kept by the sign a profile has saved. */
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
    }

    @Composable
    fun Icon(path: String, size: Dp, colour: Color, width: Float = 1.8f, filled: Boolean = false) {
        val drawn = remember(path) { PathParser().parsePathString(path).toPath() }
        Canvas(Modifier.size(size)) {
            val s = this.size.minDimension / 24f
            withTransform({ scale(s, s, pivot = Offset.Zero) }) {
                if (filled) drawPath(drawn, colour)
                drawPath(drawn, colour, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

    /** Opens this app's page in the device's own settings, where its permissions are. */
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
