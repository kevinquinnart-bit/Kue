// v2026.12.28
package art.kquinn.kuediary

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.CalendarContract
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A FragmentActivity (still a ComponentActivity), as the phone's fingerprint and face check needs one. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Diary.init(this)
        Daily.init(this)
        Lock.init(this)
        Book.init(this)
        // The leather goes right to the edges of the screen.
        val bar = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bar, bar)
        lookAtPhone(resources.configuration)
        // What it was started with has been seen to when the phone only brings it back.
        if (savedInstanceState == null) handle(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    /** The phone going to its light or dark theme, for Same as the phone; what is being written stays as it is. */
    override fun onConfigurationChanged(now: Configuration) {
        super.onConfigurationChanged(now)
        lookAtPhone(now)
    }

    private fun lookAtPhone(now: Configuration) {
        Book.phoneLight = now.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** An invite or calendar file opened or shared here, or a place asked for from KuePhone's panel. */
    private fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(KuePanelProvider.OPEN)?.let { where ->
            intent.removeExtra(KuePanelProvider.OPEN)
            // By its cover, unless it is to add something.
            if (where == "add") Book.straightIn() else Book.opening()
            // From KuePhone's dashboard, feed or search: "event:<phone calendar row>:<start>" opens that entry when it
            // is KueDiary's own, or its day when it is another calendar's.
            if (where.startsWith("event:")) {
                val parts = where.split(':')
                val row = parts.getOrNull(1)?.toLongOrNull()
                val begin = parts.getOrNull(2)?.toLongOrNull() ?: System.currentTimeMillis()
                val ours = row?.let { PhoneCalendar.uidOf(this, it) }
                Diary.asked =
                    if (ours != null && Diary.events[ours] != null) "edit:$ours"
                    else "day:" + Say.local(begin).toLocalDate()
            } else if (where.isNotEmpty()) Diary.asked = where
            return
        }
        if (intent.action == Intent.ACTION_MAIN) Book.opening()
        if (calendarAsk(intent)) {
            if (intent.action == Intent.ACTION_VIEW) Book.opening() else Book.straightIn()
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        val uri: Uri? =
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data
                Intent.ACTION_SEND -> @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
                else -> null
            }
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        if (uri == null && shared.isNullOrBlank()) return
        Book.straightIn()
        lifecycleScope.launch {
            val text =
                shared?.takeIf { "BEGIN:VCALENDAR" in it }
                    ?: withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.openInputStream(uri!!)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        }
                            .getOrNull()
                    }
            if (text == null) {
                Diary.told = "That file couldn't be opened"
                return@launch
            }
            val read = runCatching { Ics.read(text) }.getOrNull()
            if (read == null || read.events.isEmpty()) {
                Diary.told = "There's no calendar entry in that"
                return@launch
            }
            Report.note("invite opened: " + read.events.size + (if (read.cancels) " (cancel)" else ""))
            Diary.invite = read
        }
        setIntent(Intent(this, MainActivity::class.java))
    }

    /**
     * What other apps ask of the phone's calendar app, done by KueDiary: "Add to calendar" (INSERT, with the title,
     * times, place and notes filled in), changing an entry (EDIT), and showing a day or an entry (VIEW of the phone's
     * calendar).
     */
    private fun calendarAsk(intent: Intent): Boolean {
        val data = intent.data
        val type = intent.type ?: data?.let { runCatching { contentResolver.getType(it) }.getOrNull() }
        val isEvent = type?.contains("/event") == true || data?.authority == "com.android.calendar"
        when (intent.action) {
            Intent.ACTION_INSERT,
            Intent.ACTION_EDIT -> {
                if (!isEvent && intent.action == Intent.ACTION_EDIT) return false
                val row = data?.lastPathSegment?.toLongOrNull()?.takeIf { data.pathSegments.firstOrNull() == "events" }
                val ours = row?.let { PhoneCalendar.uidOf(this, it) }
                if (ours != null && Diary.events[ours] != null) {
                    Diary.asked = "edit:$ours"
                    return true
                }
                val from = row?.let { PhoneCalendar.event(this, it) }
                val begin = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from?.start ?: 0L)
                val allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, from?.allDay ?: false)
                val start = if (begin > 0) begin else System.currentTimeMillis()
                val end =
                    intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, from?.end ?: 0L).takeIf { it > start }
                        ?: (start + if (allDay) 86_400_000L else 3_600_000L)
                val rule = Ics.repeat(intent.getStringExtra(CalendarContract.Events.RRULE), ZoneId.systemDefault())
                Diary.draft =
                    Event(
                        uid = Diary.newUid(),
                        title = intent.getStringExtra(CalendarContract.Events.TITLE) ?: from?.title.orEmpty(),
                        start = start,
                        end = end,
                        allDay = allDay,
                        place = intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION) ?: from?.place.orEmpty(),
                        notes = intent.getStringExtra(CalendarContract.Events.DESCRIPTION) ?: from?.notes.orEmpty(),
                        freq = if (rule.freq != Freq.NONE) rule.freq else from?.freq ?: Freq.NONE,
                        interval = if (rule.freq != Freq.NONE) rule.interval else from?.interval ?: 1,
                    )
                Diary.asked = "add"
                Report.note("asked to add from another app")
                return true
            }
            Intent.ACTION_VIEW -> {
                if (data == null || data.authority != "com.android.calendar") return false
                val segs = data.pathSegments
                when (segs.firstOrNull()) {
                    "time" -> {
                        val at = segs.getOrNull(1)?.toLongOrNull() ?: System.currentTimeMillis()
                        Diary.asked = "day:" + Say.local(at).toLocalDate()
                    }
                    "events" -> {
                        val row = segs.getOrNull(1)?.toLongOrNull()
                        val ours = row?.let { PhoneCalendar.uidOf(this, it) }
                        Diary.asked =
                            if (ours != null && Diary.events[ours] != null) "edit:$ours"
                            else
                                "day:" +
                                    Say.local(
                                            row?.let { PhoneCalendar.event(this, it)?.start }
                                                ?: System.currentTimeMillis()
                                        )
                                        .toLocalDate()
                    }
                    else -> Diary.asked = "day:" + LocalDate.now()
                }
                return true
            }
        }
        return false
    }

    override fun onStart() {
        super.onStart()
        Lock.back()
        Book.back()
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KueDiary opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KueDiary: the journal is saved, the lock's clock starts, and a downloaded update goes on in a while. */
    override fun onStop() {
        super.onStop()
        Voice.stop()
        Journal.saveNow()
        Sittings.saveNow()
        if (isChangingConfigurations) return
        Lock.leaving()
        Book.leaving()
        Updates.left(applicationContext)
    }
}
