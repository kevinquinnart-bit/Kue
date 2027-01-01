// v2027.1.1
package art.kquinn.kuephone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueSettings.nowMark
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * KuePhone's own dialler: the recent calls, everyone in the contacts, a keypad that finds people by their letters, and
 * the unwanted calls ([Spam]). With the person's yes it is the phone's calling app, and calls then have KuePhone's own
 * screen ([InCall]). Off, none of it is there as far as Android knows.
 */
object Dialler {
    const val ROLE = 4711

    /** Counted up when Android has answered or the calls have changed, so what depends on it is looked at again. */
    var seen by mutableIntStateOf(0)

    /**
     * Whether the Phone button opens it: chosen, or as the home screen style has it. The store's KuePhone doesn't have
     * it.
     */
    val on: Boolean
        get() = !BuildConfig.STORE && Phone.dialler

    /** Tells Android it is there, or isn't. */
    fun sync(context: Context) {
        if (BuildConfig.STORE) return
        for (c in listOf(DiallerActivity::class.java, CallActivity::class.java, CallLine::class.java)) runCatching {
            // The call's page is for calls by WhatsApp as well.
            val want =
                if (on || c == CallActivity::class.java) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val n = ComponentName(context, c)
            if (context.packageManager.getComponentEnabledSetting(n) != want)
                context.packageManager.setComponentEnabledSetting(n, want, PackageManager.DONT_KILL_APP)
        }
            .onFailure { Report.note("dialler: " + it.message) }
    }

    /** Whether it is the phone's calling app. */
    fun main(context: Context): Boolean = runCatching {
        context.getSystemService(TelecomManager::class.java).defaultDialerPackage == context.packageName
    }
        .getOrDefault(false)

    /** Android's own question, whether KuePhone may be the phone's calling app. */
    fun become(context: Context) {
        val i =
            if (Build.VERSION.SDK_INT >= 29)
                runCatching {
                    context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER)
                }
                    .getOrNull()
            else
                @Suppress("DEPRECATION")
                Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                    .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        if (i == null) return
        runCatching {
            (context as? Activity)?.startActivityForResult(i, ROLE)
                ?: context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Report.note("calling app: " + it.message) }
    }

    /** The recent calls show only the ones with a recording. */
    internal var recorded by mutableStateOf(false)

    fun open(context: Context, number: String = "", tab: Int? = null, recorded: Boolean = false) {
        if (recorded) this.recorded = true
        val i = Intent(context, DiallerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (number.isNotEmpty()) i.data = Uri.fromParts("tel", number, null)
        if (tab != null) i.putExtra("tab", tab)
        runCatching { context.startActivity(i) }
            .onFailure {
                Report.note("dialler: " + it.message)
                Boot.say("The dialler wouldn't open")
            }
    }

    /** [number] written the way it is where the phone is from. */
    fun shown(context: Context, number: String): String =
        runCatching { PhoneNumberUtils.formatNumber(number, Spam.country(context)) }.getOrNull() ?: number

    /** Rings [number]; one that is a code for the network or the phone does what it does. */
    @SuppressLint("MissingPermission")
    fun ring(context: Context, number: String) {
        val n = number.trim()
        if (n.isEmpty()) return
        val urgent = runCatching {
            if (Build.VERSION.SDK_INT >= 29) context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(n)
            else @Suppress("DEPRECATION") PhoneNumberUtils.isEmergencyNumber(n)
        }
            .getOrDefault(false)
        if (urgent) Spam.emergency(context)
        val tel = context.getSystemService(TelecomManager::class.java)
        if (n.startsWith("*#") && n.endsWith("#") && runCatching { tel.handleMmi(n) }.getOrDefault(false)) return
        // An emergency number is only ever rung by the phone's own app, which this opens with the number in.
        if (
            urgent && !main(context) ||
                context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED &&
                    !main(context)
        ) {
            if (urgent) {
                system(context, n)
                return
            }
            asking = n
            (context as? Activity)?.requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), ROLE)
            return
        }
        runCatching { tel.placeCall(Uri.fromParts("tel", n, null), Bundle()) }
            .onFailure {
                Report.note("call: " + it.message)
                system(context, n)
            }
    }

    /** Waiting for Android's yes to ring it. */
    internal var asking: String? = null

    /** The phone's own dialler, with [number] in it. */
    private fun system(context: Context, number: String) {
        val i = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pkg =
            context.packageManager
                .queryIntentActivities(i, 0)
                .map { it.activityInfo.packageName }
                .firstOrNull { it != context.packageName }
        runCatching { context.startActivity(i.setPackage(pkg)) }
    }

    @SuppressLint("MissingPermission")
    private fun voicemail(context: Context) = runCatching {
        context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("voicemail", "", null), Bundle())
    }
        .onFailure { Boot.say("No voicemail number is set") }

    // The recent calls

    /** Calls with one number, one after another: the newest first. */
    data class Recent(
        val ids: List<Long>,
        val number: String,
        val name: String?,
        val type: Int,
        val date: Long,
        val secs: Long,
        val hidden: Boolean,
        /** When each of them was. */
        val dates: List<Long> = listOf(date),
    ) {
        val missed
            get() = type == CallLog.Calls.MISSED_TYPE
    }

    /** Calls next to each other with the same number and the same kind of answer, as one. */
    fun grouped(all: List<Recent>): List<Recent> {
        val out = ArrayList<Recent>()
        for (r in all) {
            val l = out.lastOrNull()
            if (l != null && l.number == r.number && l.missed == r.missed && !l.hidden)
                out[out.size - 1] = l.copy(ids = l.ids + r.ids, dates = l.dates + r.dates)
            else out += r
        }
        return out
    }

    fun mayRead(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    fun recents(context: Context, most: Int = 400): List<Recent> = runCatching {
        if (!mayRead(context)) return emptyList()
        context.contentResolver
            .query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION,
                    CallLog.Calls.NUMBER_PRESENTATION,
                ),
                null,
                null,
                CallLog.Calls.DATE + " DESC",
            )
            ?.use { c ->
                val names = HashMap<String, String?>()
                val out = ArrayList<Recent>()
                while (c.moveToNext() && out.size < most) {
                    val n = c.getString(1).orEmpty()
                    val name =
                        names.getOrPut(n) {
                            c.getString(2)?.takeIf { it.isNotBlank() }
                                ?: if (n.isEmpty()) null else Spam.nameOf(context, n)
                        }
                    out +=
                        Recent(
                            listOf(c.getLong(0)),
                            n,
                            name,
                            c.getInt(3),
                            c.getLong(4),
                            c.getLong(5),
                            n.isEmpty() || c.getInt(6) != CallLog.Calls.PRESENTATION_ALLOWED,
                        )
                }
                grouped(out)
            } ?: emptyList()
    }
        .onFailure { Report.note("recents: " + it.message) }
        .getOrDefault(emptyList())

    private fun forget(context: Context, ids: List<Long>?) {
        runCatching {
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                if (ids == null) null else CallLog.Calls._ID + " IN (" + ids.joinToString(",") + ")",
                null,
            )
        }
            .onFailure { Boot.say("Android wouldn't delete it") }
        seen++
    }

    /** The missed calls have been looked at. */
    @SuppressLint("MissingPermission")
    internal fun looked(context: Context) {
        runCatching {
            context.contentResolver.update(
                CallLog.Calls.CONTENT_URI,
                ContentValues().apply {
                    put(CallLog.Calls.NEW, 0)
                    put(CallLog.Calls.IS_READ, 1)
                },
                CallLog.Calls.NEW + " = 1",
                null,
            )
        }
        if (main(context))
            runCatching { context.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification() }
    }

    internal fun whenWas(t: Long): String {
        val d = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()
        val today = LocalDate.now()
        return when {
            d == today -> Clocks.at(Date(t))
            d == today.minusDays(1) -> "Yesterday " + Clocks.at(Date(t))
            d.isAfter(today.minusDays(7)) ->
                d.format(DateTimeFormatter.ofPattern("EEEE", Locale.UK)) + " " + Clocks.at(Date(t))
            else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
        }
    }

    // Its pages

    private val TABS =
        listOf(
            "Recents" to "M12 20.5a8.5 8.5 0 1 0 0-17 8.5 8.5 0 0 0 0 17zM12 7.5V12l3 2",
            "Contacts" to PhoneIcons.CONTACT,
            "Keypad" to PhoneIcons.APPS,
            "Spam" to Spam.SHIELD,
        )

    internal var tab by mutableIntStateOf(0)
    internal var typed by mutableStateOf("")

    @Composable
    fun Page(onClose: () -> Unit) {
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Column(Modifier.fillMaxSize().background(K.Page).systemBarsPadding().imePadding()) {
                Box(Modifier.weight(1f)) {
                    KueMotion.Stack(listOf("dialler"), K.Page) {
                        Column(Modifier.fillMaxSize()) {
                            BackHandler(enabled = tab == 2 && typed.isNotEmpty()) { typed = "" }
                            Title(TABS[tab].first, onClose)
                            if (tab < 2) CallingApp()
                            KueMotion.Side(tab, TABS.indices.toList(), Modifier.weight(1f).fillMaxWidth()) { t ->
                                when (t) {
                                    0 -> Recents()
                                    1 -> People()
                                    2 -> Keypad()
                                    else ->
                                        Column(
                                            Modifier.fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Spam.Settings()
                                        }
                                }
                            }
                        }
                    }
                }
                KueSettings.Bar(TABS.mapIndexed { i, t -> Triple(i, t.first, t.second) }, tab, K.look) { tab = it }
            }
        }
    }

    /** Until it is the phone's calling app: the way to make it so. */
    @Composable
    private fun CallingApp() {
        val context = LocalContext.current
        if (remember(seen, Nav.resumes) { main(context) }) return
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { become(context) }
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(PhoneIcons.CALL, 22.dp, K.Accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words("Make KuePhone your calling app", 15, K.Accent, bold = true)
                Words("For its call screen and spam checks", 13, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
        }
    }

    /** The page's edges, for its lists. */
    private val EDGES = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)

    @Composable
    private fun Allow(what: String, vararg p: String) {
        val context = LocalContext.current
        Sheets.LinkRow(what, picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) }) {
            (context as? Activity)?.requestPermissions(arrayOf(*p), ROLE)
        }
    }

    /** A face, or the first letter on a disc. */
    @Composable
    internal fun Face(id: Long?, name: String?, size: Int, red: Boolean = false) {
        val context = LocalContext.current
        val photo by
            produceState<ImageBitmap?>(null, id) {
                value = if (id == null) null else withContext(Dispatchers.IO) { Contacts.photo(context, id) }
            }
        Box(
            Modifier.size(size.dp).clip(CircleShape).background(if (red) K.Bad.copy(alpha = 0.25f) else K.Raised),
            contentAlignment = Alignment.Center,
        ) {
            val p = photo
            if (p != null)
                Image(p, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (!name.isNullOrBlank()) Words(Dial.initials(name), (size * 0.36f).toInt(), K.Ink, bold = true)
            else
                KueSettings.Icon(
                    if (red) Spam.SHIELD else PhoneIcons.CONTACT,
                    (size * 0.5f).dp,
                    if (red) K.Bad else K.Soft,
                )
        }
    }

    @Composable
    internal fun Round(icon: String, label: String, colour: Color = K.CallGreen, onTap: () -> Unit) {
        Box(
            Modifier.offset(x = 12.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onTap),
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 24.dp, colour, 2f)
        }
    }

    @Composable
    private fun Recents() {
        val context = LocalContext.current
        var missed by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf<Long?>(null) }
        val may = remember(seen, Nav.resumes) { mayRead(context) }
        val all by
            produceState<List<Recent>?>(null, seen, may, Spam.changes) {
                value = withContext(Dispatchers.IO) { recents(context) }
                if (may) withContext(Dispatchers.IO) { looked(context) }
            }
        if (!may) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Allow(
                    "Allow your recent calls",
                    Manifest.permission.READ_CALL_LOG,
                    Manifest.permission.WRITE_CALL_LOG,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.CALL_PHONE,
                )
            }
            return
        }
        val tapes by
            produceState(emptyList<Tape>(), seen, CallTape.changes, CallTape.job) {
                value =
                    withContext(Dispatchers.IO) {
                        Tapes.rescue(context)
                        Tapes.all(context)
                    }
            }
        DisposableEffect(Unit) { onDispose { TapePlayer.stop() } }
        val list = (all ?: return).filter { !missed || it.missed }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = EDGES) {
            item(key = "ways") {
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KueSettings.MainChip("All", !missed && !recorded, K.look) {
                        missed = false
                        recorded = false
                    }
                    KueSettings.MainChip("Missed", missed && !recorded, K.look) {
                        missed = true
                        recorded = false
                    }
                    if (tapes.isNotEmpty() || recorded)
                        KueSettings.MainChip("Recorded", recorded, K.look) { recorded = true }
                }
            }
            if (recorded) {
                if (tapes.isEmpty())
                    item { Words("No recordings yet", 15, K.Soft, modifier = Modifier.padding(vertical = 16.dp)) }
                items(tapes, key = { it.file.name }) { Taped(it) }
                return@LazyColumn
            }
            if (!missed) item(key = "between") { BetweenUi.Top(all.orEmpty()) }
            if (list.isEmpty())
                item {
                    Words(
                        if (missed) "No missed calls" else "No calls yet",
                        15,
                        K.Soft,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            items(list, key = { it.ids.first() }) { r ->
                val lit = open == r.ids.first()
                val side by animateDpAsState(if (lit) 12.dp else 0.dp, tween(KueMotion.FOLD), label = "side")
                Column(with(KueMotion) { glides() }.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .nowMark(lit, K.look)
                            .clickable(role = Role.Button, onClickLabel = "More") {
                                open = if (lit) null else r.ids.first()
                            }
                            .padding(start = side, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val who by
                            produceState<Pair<Long, String>?>(null, r.number) {
                                value =
                                    if (r.number.isEmpty()) null
                                    else withContext(Dispatchers.IO) { Spam.look(context, r.number) }
                            }
                        val bad =
                            remember(Spam.changes, r.number) {
                                r.number.isNotEmpty() && Spam.isBlocked(context, r.number)
                            }
                        Face(who?.first, r.name, 44, bad)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Words(
                                (if (r.hidden) "Number hidden" else r.name ?: shown(context, r.number)) +
                                    if (r.ids.size > 1) " (" + r.ids.size + ")" else "",
                                15,
                                if (r.missed) K.Bad else K.Ink,
                                bold = r.missed,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KueSettings.Icon(
                                    if (r.type == CallLog.Calls.OUTGOING_TYPE) "M7 17L17 7M9 7h8v8"
                                    else "M17 7L7 17M15 17H7V9",
                                    13.dp,
                                    if (r.missed || bad) K.Bad else K.Good,
                                    2.4f,
                                )
                                // It has a recording.
                                if (r.dates.any { d -> Tapes.of(tapes, d, r.number).isNotEmpty() }) {
                                    Spacer(Modifier.width(6.dp))
                                    KueSettings.Icon(KueSettings.Icons.MIC, 13.dp, K.Accent, 2.2f)
                                }
                                Spacer(Modifier.width(4.dp))
                                Words(
                                    when (r.type) {
                                        CallLog.Calls.BLOCKED_TYPE -> "Blocked, "
                                        CallLog.Calls.REJECTED_TYPE -> "Turned down, "
                                        CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail, "
                                        else -> ""
                                    } + whenWas(r.date),
                                    13,
                                    K.Soft,
                                )
                            }
                        }
                        if (!r.hidden)
                            Round(PhoneIcons.CALL, "Call " + (r.name ?: r.number)) { ring(context, r.number) }
                    }
                    KueMotion.Fold(lit) { Details(r, tapes) }
                }
            }
            if (list.isNotEmpty() && !missed)
                item(key = "clear") {
                    var sure by remember { mutableStateOf(false) }
                    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        if (!sure) Button("Clear recent calls", icon = KueSettings.Icons.BIN) { sure = true }
                        else {
                            Button("Delete them all", icon = KueSettings.Icons.BIN) {
                                sure = false
                                forget(context, null)
                            }
                            Button("Keep", main = true) { sure = false }
                        }
                    }
                }
        }
    }

    @Composable
    private fun RowScope.Act(icon: String, word: String, colour: Color = K.Accent, onTap: () -> Unit) {
        Column(
            Modifier.weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = word, onClick = onTap)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            KueSettings.Icon(icon, 22.dp, colour)
            Words(word, 12, K.Ink, centre = true)
        }
    }

    /** One recording by itself: who it was with, and when. */
    @Composable
    private fun Taped(t: Tape) {
        val context = LocalContext.current
        val who by
            produceState(if (t.number.isEmpty()) "Number hidden" else shown(context, t.number), t.number) {
                if (t.number.isNotEmpty())
                    withContext(Dispatchers.IO) { Spam.nameOf(context, t.number) }?.let { value = it }
            }
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Words(who, 15, K.Ink, bold = true)
            val at = whenWas(t.at).replaceFirst("Yesterday", "yesterday")
            Words((if (t.out) "You rang, " else "They rang, ") + at, 13, K.Soft)
            TapePlayer.Row(t, who, Modifier.padding(top = 6.dp))
        }
    }

    @Composable
    private fun Details(r: Recent, tapes: List<Tape>) {
        val context = LocalContext.current
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp)) {
            for (t in r.dates.flatMap { Tapes.of(tapes, it, r.number) }.distinct()) TapePlayer.Row(
                t,
                r.name ?: r.number,
                Modifier.padding(end = 12.dp, bottom = 6.dp),
            )
            if (r.secs > 0)
                Words(
                    "Talked for " + InCall.clock(r.secs),
                    13,
                    K.Soft,
                    modifier = Modifier.padding(start = 56.dp, bottom = 4.dp),
                )
            if (r.name != null && !r.hidden)
                Words(shown(context, r.number), 13, K.Soft, modifier = Modifier.padding(start = 56.dp, bottom = 4.dp))
            if (!r.hidden) BetweenUi.InDetails(r.number, r.name ?: shown(context, r.number))
            // On one line where their words fit; big writing or a narrow phone takes two.
            val room = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
            FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (room >= 300f) 5 else 3) {
                if (!r.hidden) {
                    Act(PhoneIcons.MESSAGE, "Text") { Texts.to(context, r.number) }
                    Act(PhoneIcons.COPY, "Copy") { copy(context, r.number) }
                    val known by
                        produceState<Pair<Long, String>?>(null, r.number) {
                            value = withContext(Dispatchers.IO) { Spam.look(context, r.number) }
                        }
                    val k = known
                    if (k != null) Act(PhoneIcons.CONTACT, "Contact") { Contacts.show(context, k.first) }
                    else Act(KueSettings.Icons.PLUS, "Save") { add(context, r.number) }
                    val bad = remember(Spam.changes) { Spam.isBlocked(context, r.number) }
                    if (bad) Act(Spam.SHIELD, "Unblock") { Spam.trust(context, r.number) }
                    else if (k == null) Act(Spam.SHIELD, "Block", K.Bad) { Spam.block(context, r.number, true) }
                }
                Act(KueSettings.Icons.BIN, "Delete") { forget(context, r.ids) }
            }
        }
    }

    /** [number] as the phone has it, with no spaces, ready to paste anywhere. */
    internal fun copy(context: Context, number: String) {
        context
            .getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Phone number", number)) ?: return
        Boot.say("Number copied")
    }

    private fun add(context: Context, number: String) {
        runCatching {
            context.startActivity(
                Intent(ContactsContract.Intents.Insert.ACTION, ContactsContract.Contacts.CONTENT_URI)
                    .putExtra(ContactsContract.Intents.Insert.PHONE, number)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .onFailure { Boot.say("This phone has no contacts app") }
    }

    /** Everyone with a number, and their first number, once read. */
    internal data class Entry(val id: Long, val name: String, val number: String, val starred: Boolean)

    internal fun everyone(context: Context): List<Entry> = runCatching {
        if (!Contacts.allowed(context)) return emptyList()
        context.contentResolver
            .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.STARRED,
                ),
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC",
            )
            ?.use { c ->
                val out = ArrayList<Entry>()
                while (c.moveToNext()) out +=
                    Entry(c.getLong(0), c.getString(1) ?: continue, c.getString(2) ?: continue, c.getInt(3) == 1)
                // One number written two ways is one number.
                out.distinctBy { it.id to PhoneNumberUtils.toCallerIDMinMatch(it.number) }
            } ?: emptyList()
    }
        .getOrDefault(emptyList())

    @Composable
    private fun People() {
        val context = LocalContext.current
        var find by remember { mutableStateOf("") }
        val may = remember(seen, Nav.resumes) { Contacts.allowed(context) }
        val all by
            produceState<List<Entry>?>(null, seen, may) { value = withContext(Dispatchers.IO) { everyone(context) } }
        if (!may) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Allow("Allow your contacts", Manifest.permission.READ_CONTACTS)
            }
            return
        }
        val list =
            (all ?: return).filter {
                find.isBlank() ||
                    it.name.contains(find.trim(), true) ||
                    it.number.filter { c -> c.isDigit() }.contains(find.filter { c -> c.isDigit() }.ifEmpty { "?" })
            }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
                Find(find, "Find someone") { find = it }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = EDGES) {
                val stars = if (find.isBlank()) list.filter { it.starred } else emptyList()
                if (stars.isNotEmpty()) {
                    item(key = "f") { Head("Favourites") }
                    items(stars, key = { "s" + it.id + it.number }) { One(it) }
                }
                var last = ' '
                for (e in list) {
                    val l = e.name.trim().firstOrNull()?.uppercaseChar() ?: '#'
                    if (l != last) {
                        last = l
                        item(key = "l$l" + e.id + e.number) { Head(l.toString()) }
                    }
                    item(key = "p" + e.id + e.number) { One(e) }
                }
                if (list.isEmpty())
                    item { Words("Nobody by that name", 15, K.Soft, modifier = Modifier.padding(vertical = 16.dp)) }
            }
        }
    }

    @Composable
    private fun Head(text: String) = KueSettings.GroupLabel(text, K.look, Modifier.padding(top = 12.dp, bottom = 4.dp))

    @Composable
    private fun One(e: Entry) {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Open " + e.name) { Contacts.show(context, e.id) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Face(e.id, e.name, 44)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(e.name, 15, K.Ink)
                Words(shown(context, e.number), 13, K.Soft)
            }
            Round(PhoneIcons.MESSAGE, "Text " + e.name, K.KueBlue) { Texts.to(context, e.number) }
            Round(PhoneIcons.CALL, "Call " + e.name) { ring(context, e.number) }
        }
    }

    /**
     * The keypad. Its letters find people as they are typed; held, 1 rings the voicemail, 2 to 9 the first eight on
     * quick dial, 0 is +.
     */
    @Composable
    private fun Keypad() {
        val context = LocalContext.current
        val all by produceState(emptyList<Entry>(), seen) { value = withContext(Dispatchers.IO) { everyone(context) } }
        val last by
            produceState("", seen) {
                value =
                    withContext(Dispatchers.IO) {
                        recents(context, 60).firstOrNull { it.type == CallLog.Calls.OUTGOING_TYPE }?.number.orEmpty()
                    }
            }
        val tone = remember {
            runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 60) }.getOrNull()
        }
        DisposableEffect(Unit) { onDispose { tone?.release() } }
        val found =
            remember(typed, all) {
                if (typed.isEmpty()) emptyList()
                else
                    all.mapNotNull { e -> Keys.match(typed, e.name, e.number)?.let { it to e } }
                        .sortedBy { it.first }
                        .map { it.second }
                        .take(20)
            }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = EDGES) {
                items(found, key = { "k" + it.id + it.number }) { One(it) }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp)) {
                    if (
                        typed.isNotEmpty() &&
                            found.none { it.number.filter { c -> c.isDigit() } == typed.filter { c -> c.isDigit() } }
                    )
                        IconButton(KueSettings.Icons.PLUS, "Save this number") { add(context, typed) }
                }
                val paste = {
                    (context
                            .getSystemService(ClipboardManager::class.java)
                            .primaryClip
                            ?.getItemAt(0)
                            ?.text
                            ?.toString()
                            .orEmpty())
                        .filter { it.isDigit() || it in "+*#" }
                        .let { if (it.length in 3..20) typed = it }
                }
                val words =
                    if (typed.length > 6 && typed.all { it.isDigit() || it == '+' }) shown(context, typed) else typed
                Box(
                    Modifier.weight(1f).combinedClickable(onLongClickLabel = "Paste", onLongClick = { paste() }) {},
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Words(words, if (words.length > 14) 20 else 32, K.Ink, centre = true)
                        if (typed.length > 6) BetweenUi.Dialling(typed)
                    }
                }
                Box(
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .then(
                            if (typed.isEmpty()) Modifier
                            else
                                Modifier.combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = "Delete",
                                    onLongClickLabel = "Clear",
                                    onLongClick = { typed = "" },
                                ) {
                                    typed = typed.dropLast(1)
                                }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (typed.isNotEmpty())
                        KueSettings.Icon("M9 6h11.5v12H9l-5.5-6zM12 9.5l5 5M17 9.5l-5 5", 26.dp, K.Soft)
                }
            }
            // Big writing gets bigger keys, where the phone has the room.
            val screen = LocalConfiguration.current
            val grow =
                if (screen.screenHeightDp < 700 || screen.screenWidthDp < 350) 1f
                else LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (row in listOf("123", "456", "789", "*0#")) Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (d in row) Key(
                        d,
                        {
                            typed += d
                            tone?.startTone(
                                if (d.isDigit()) d - '0'
                                else if (d == '*') ToneGenerator.TONE_DTMF_S else ToneGenerator.TONE_DTMF_P,
                                90,
                            )
                        },
                        grow,
                    ) {
                        when (d) {
                            '0' -> typed += '+'
                            '1' -> voicemail(context)
                            in '2'..'9' -> quick(context, d - '2')
                            else -> {}
                        }
                    }
                }
            }
            Raised(
                "Call",
                K.CallGreen,
                CircleShape,
                Modifier.padding(vertical = 10.dp).size(width = 68.dp, height = 71.dp),
                onTap = { if (typed.isEmpty()) typed = last else ring(context, typed) },
            ) {
                KueSettings.Icon(PhoneIcons.CALL, 30.dp, Color.White, 2.2f)
            }
        }
    }

    /** Rings the [n]th on quick dial. */
    private fun quick(context: Context, n: Int) {
        val l = Store.layout
        val id =
            (l.panelWidgets.filterValues { it == Panels.DIAL }.keys.flatMap { l.dialFor(it) } + l.dialFor(0))
                .distinct()
                .getOrNull(n)
        if (id == null) {
            Boot.say("Nobody is " + (n + 2) + " yet: 2 to 9 are the first on quick dial")
            return
        }
        thread {
            Contacts.person(context, id)?.number?.let { num ->
                Handler(Looper.getMainLooper()).post { ring(context, num) }
            }
        }
    }

    /** One key, raised off the page. [grow]: how much bigger than usual; its words never outgrow it. */
    @Composable
    internal fun Key(d: Char, onTap: () -> Unit, grow: Float = 1f, onHold: () -> Unit) {
        val haptic = LocalHapticFeedback.current
        Raised(
            d.toString(),
            if (Phone.light) K.Panel else K.Raised,
            RoundedCornerShape(16.dp),
            Modifier.size(width = 84.dp * grow.coerceAtMost(1.15f), height = 60.dp * grow),
            onHold = {
                if (Phone.buzz) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onHold()
            },
            onTap = onTap,
        ) {
            val dens = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(dens.density, dens.fontScale.coerceAtMost(1.15f * grow))
            ) {
                Words(d.toString(), 24, K.Ink, bold = true)
                val under =
                    Keys.LETTERS[d]
                        ?: when (d) {
                            '0' -> "+"
                            '1' -> "voicemail"
                            else -> null
                        }
                if (under != null) Words(under, 12, K.Soft)
            }
        }
    }

    /** Its place in KuePhone's settings. */
    @Composable
    fun Choices() {
        val context = LocalContext.current
        KueSettings.Toggle("KuePhone's dialler", "", Phone.dialler, K.look) {
            Phone.chooseDialler(it)
            sync(context)
        }
        if (Phone.dialler) {
            KueSettings.Go(
                "Phone's calling app",
                if (remember(seen, Nav.resumes) { main(context) }) "KuePhone" else "Another app",
                K.look,
            ) {
                if (main(context)) phoneApps(context) else become(context)
            }
            KueSettings.Go("Open the dialler", "", K.look) { open(context) }
        }
        if (Phone.dialler && Ear.can)
            KueSettings.Go("Record calls", remember(CallTape.changes, Ear.now) { CallTape.standing(context) }, K.look) {
                Nav.sheet = Sheet.CallTape
            }
        if (AppCall.here())
            KueSettings.Go(
                "WhatsApp calls",
                remember(Nav.resumes, KueAccess.on) { AppCall.standing(context) },
                K.look,
            ) {
                Nav.sheet = Sheet.StayCalls
            }
        KueSettings.Go(
            "Spam calls",
            if (remember(seen, Nav.resumes) { Spam.working(context) })
                Spam.rules(context).let { if (it.on) it.likely.word else "Off" }
            else "Off",
            K.look,
        ) {
            Nav.sheet = Sheet.SpamCalls
        }
    }

    private fun phoneApps(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/** The dialler's own window, opened by the Phone button or by a number tapped in another app. */
class DiallerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Boot.start(this)
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (savedInstanceState == null) take(intent)
        setContent { Dialler.Page { finish() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(i: Intent) {
        val n = i.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        if (n != null) {
            Dialler.typed = n.filter { it.isDigit() || it in "+*#," }
            Dialler.tab = 2
        } else if (i.hasExtra("tab")) Dialler.tab = i.getIntExtra("tab", 0)
        else if (i.action == Intent.ACTION_DIAL) Dialler.tab = 2
    }

    override fun onResume() {
        super.onResume()
        Dialler.seen++
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        Dialler.seen++
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Dialler.seen++
        val n = Dialler.asking ?: return
        Dialler.asking = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) Dialler.ring(this, n)
    }
}
