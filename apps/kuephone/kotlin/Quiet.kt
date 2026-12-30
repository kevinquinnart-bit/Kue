// v2026.12.30
package art.kquinn.kuephone

import android.app.PendingIntent
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Shape
import java.lang.ref.WeakReference
import java.util.Locale

/** What the other apps' notices say. An iPhone shows them to nobody else, so there are none here. */
object Dots {
    data class Note(
        val key: String,
        val title: String,
        val text: String,
        val time: Long,
        val open: PendingIntent?,
        val clearable: Boolean,
    )

    val counts: Map<String, Int> = emptyMap()
    val notes: Map<String, List<Note>> = emptyMap()
    const val connected = false

    fun countOf(pkg: String?): Int = 0

    fun look(context: Context) {}

    fun allowed(context: Context): Boolean = false

    fun open(context: Context, note: Note) {}

    fun clear(note: Note) {}

    fun ask(context: Context) {}

    fun wake(context: Context) {}
}

/** What another app is playing, which an iPhone keeps to itself. */
object Media {
    val controller: Any? = null
    const val title = ""
    const val artist = ""
    val art: Bitmap? = null
    const val playing = false
    const val skips = false
    const val canBack = false
    const val canOn = false

    fun start(context: Context) {}

    fun playPause() {}

    fun next() {}

    fun previous() {}

    fun openApp(context: Context) {}
}

/** Apps no longer on the phone cleared off the home screen, the dock and out of folders. */
object Gone {
    fun missing(layout: Layout, onPhone: Set<String>): Set<String> =
        layout.keys().filter { !Pins.isPin(it) && '/' in it && it !in onPhone }.toSet()

    suspend fun clear(context: Context) {
        if (!Apps.loaded || Apps.all.isEmpty()) return
        val left = missing(Store.layout, Apps.byKey.keys)
        if (left.isEmpty()) return
        Store.update { l -> l.prune(l.keys() - left) }
        Phone.knownApps?.let { Phone.knowApps(it - left) }
        Report.note("cleared " + left.size + " no longer on the phone")
    }
}

/** The shape icons are drawn in. */
object IconLook {
    data class Pack(val pkg: String, val label: String)

    val SHAPES = listOf("The iPhone's own", "Rounded square", "Circle", "Squircle", "Square", "Teardrop")

    fun composeShape(shape: Int): Shape =
        when (shape) {
            2 -> CircleShape
            3 -> RoundedCornerShape(38)
            4 -> RoundedCornerShape(6)
            5 ->
                RoundedCornerShape(
                    topStartPercent = 50,
                    topEndPercent = 50,
                    bottomEndPercent = 12,
                    bottomStartPercent = 50,
                )
            else -> RoundedCornerShape(24)
        }

    fun packs(context: Context): List<Pack> = emptyList()

    fun reset() {}
}

/** Messages waiting in other apps, which an iPhone reads out itself. */
object Messages {
    const val TEXT = "text"
    class Answer {
        fun send(context: Context, words: String): Boolean = false
    }

    data class Waiting(
        val key: String,
        val pkg: String,
        val from: String,
        val group: String?,
        val lines: List<Pair<String, String>>,
        val time: Long,
        val answer: Answer?,
    )

    val waiting: List<Waiting> = emptyList()
    val all: List<Waiting> = emptyList()
    var texts: List<Waiting> = emptyList()

    fun unheard(): List<Waiting> = emptyList()

    fun wasHeard(list: List<Waiting>) {}

    fun report(context: Context): String = "Messages: an iPhone shows them to no other app"

    fun seen() {}

    fun fresh(key: String): Waiting? = null

    fun spoken(w: Waiting): String = ""
}

/** Calls can be recorded only by the iPhone itself, from its own call page. */
object Ear {
    const val can = false

    fun follow(context: Context) {}

    fun back(context: Context) {}
}

object CallTape {
    const val OPEN = "tapes"

    @Composable fun Settings() {}
}

/** Texts are read, written and sent on the iPhone's own page. */
object Texts {
    const val on = false

    fun unread(context: Context): List<Messages.Waiting> = emptyList()

    fun open(context: Context, number: String? = null) = to(context, number.orEmpty())

    fun to(context: Context, number: String) = Contacts.text(context, number)

    /** Made ready on the iPhone's page, where the person sends it: [done] hears that it hasn't gone by itself. */
    fun send(context: Context, number: String, words: String, done: (Boolean) -> Unit = {}) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number, "+"))).putExtra("sms_body", words)
            )
        }
        done(false)
    }
}

object Spam {
    const val SHIELD = "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6zM12 8v4.5M12 15.5v.01"

    fun country(context: Context): String = Locale.getDefault().country.ifEmpty { "GB" }

    @Composable fun Settings() {}
}

/** The clock for a phone on its charger: the iPhone has its own, StandBy. */
object Screensaver {
    fun chosen(context: Context): Boolean? = null

    fun phoneSettings(context: Context) {}

    @Composable fun Choose() {}
}

object Sim {
    const val KEY = "fn_sim"
    const val ICON = "M7 3.5h7l4 4v13H7zM10 11h5v6h-5z"

    @Composable fun Show() {}
}

object InCall {
    fun clock(secs: Long): String {
        val s = secs % 60
        val m = secs / 60 % 60
        val two = { n: Long -> n.toString().padStart(2, '0') }
        return if (secs >= 3600) (secs / 3600).toString() + ":" + two(m) + ":" + two(s) else "$m:" + two(s)
    }
}

/** Other apps' boxes, which an iPhone puts only on its own home screen. */
object Widgets {
    lateinit var host: AppWidgetHost
        private set

    lateinit var manager: AppWidgetManager
        private set

    val views = HashMap<Int, WeakReference<View>>()
    val fitPending = mutableStateListOf<Int>()

    data class Offer(val app: String, val pkg: String, val widgets: List<AppWidgetProviderInfo>)

    fun init(context: Context) {
        host = AppWidgetHost(context, 1)
        manager = AppWidgetManager.getInstance(context)
    }

    fun info(id: Int): AppWidgetProviderInfo? = null

    fun offers(context: Context): List<Offer> = emptyList()

    fun startHeight(context: Context, info: AppWidgetProviderInfo): Int = 160

    fun tellSize(view: AppWidgetHostView, widthDp: Int, heightDp: Int) {}

    fun contentHeightDp(id: Int): Int? = null

    fun delete(id: Int) {
        fitPending -= id
    }
}

class KueWidgetView(context: Context) : AppWidgetHostView(context) {
    var onHold: (() -> Unit)? = null
    var onDragStart: ((Float, Float) -> Unit)? = null
    var onDrag: ((Float, Float) -> Unit)? = null
    var onDrop: (() -> Unit)? = null
}
