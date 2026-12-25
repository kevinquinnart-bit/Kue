// v2026.12.25
package art.kquinn.kuephone

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One person's photo on a page or in the dock, to tap and ring. A small panel like the Camera button, held to size,
 * move and dress; it rings as quick dial does (by phone, by the app chosen there, or asking).
 */
object People {
    private const val WHO = "who_"

    fun key(id: Long): String = WHO + id

    fun idOf(key: String?): Long? =
        if (key == null || !key.startsWith(WHO)) null else key.removePrefix(WHO).toLongOrNull()

    /** Names read so far, by contact. */
    private val names = mutableStateMapOf<Long, String>()

    fun name(key: String): String? = idOf(key)?.let { names[it]?.substringBefore(' ') ?: "Person" }

    data class Who(val person: Contacts.Person?, val photo: ImageBitmap?)

    /** The person behind [key] with their photo; null while being read. */
    @Composable
    fun who(key: String): Who? {
        val context = LocalContext.current
        val id = idOf(key) ?: return null
        val who by
            produceState<Who?>(null, id, Nav.resumes) {
                value =
                    withContext(Dispatchers.IO) { Who(Contacts.person(context, id), Contacts.photo(context, id)) }
                        .also { w -> w.person?.let { names[id] = it.name } }
            }
        return who
    }

    /** Rings the person behind [key], read first: from a folder, where only their icon is. */
    fun ring(context: Context, key: String) {
        val id = idOf(key) ?: return
        MainScope().launch {
            val who = withContext(Dispatchers.IO) { Who(Contacts.person(context, id), null) }
            tapped(context, who, this)
        }
    }

    fun tapped(context: Context, w: Who?, scope: CoroutineScope) {
        when {
            !Contacts.allowed(context) -> Host.askContacts()
            w == null -> {}
            w.person == null -> Ui.say("They aren't in your contacts now. Hold to take them off.")
            else -> Calls.person(context, w.person, scope) {}
        }
    }

    /**
     * The photo as big as the place allows with the first name under it, or beside it where that was asked for;
     * initials for someone with no photo.
     */
    @Composable
    fun Face(w: Who?, s: PanelStyle) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // Very small, the photo alone; a name is worth keeping longer than a button's word.
            val beside = s.asked && s.put == 1
            val says = s.asked || s.word && maxHeight.value >= 44f
            val most = if (beside) minOf(maxHeight.value * 0.3f, 24f) else minOf(maxHeight.value * 0.17f, 20f)
            val text = if (says) (most * s.letters / 100f).coerceAtLeast(10f) else 0f
            val across = maxWidth.value
            val room =
                if (beside) minOf(across * 0.45f, maxHeight.value)
                else minOf(across, maxHeight.value - (if (says) text * 1.5f + 2f else 0f))
            val size = (room * minOf(s.size, 100) / 100f).coerceAtLeast(16f)
            val shape =
                when (s.shape) {
                    0 -> RoundedCornerShape((size * 0.24f).dp)
                    2 -> RoundedCornerShape((size * 0.06f).dp)
                    3 -> RoundedCornerShape((size * 0.36f).dp)
                    4 -> RectangleShape
                    else -> CircleShape
                }
            val ring = Paint.of(s.ink)
            val name = w?.person?.name.orEmpty()
            val first = name.substringBefore(' ')
            val picture: @Composable () -> Unit = {
                Box(
                    Modifier.size(size.dp)
                        .clip(shape)
                        .background(K.KueBlue.copy(alpha = 0.25f))
                        .then(if (ring != null) Modifier.border(2.dp, ring, shape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (w?.photo != null)
                        Image(
                            w.photo,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    else if (name.isNotEmpty())
                        with(Styles) { Label(Dial.initials(name), size * 0.36f, K.Ink, bold = true) }
                    else KueSettings.Icon(PhoneIcons.CONTACT, (size * 0.5f).dp, K.Soft)
                }
            }
            if (beside)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    picture()
                    Spacer(Modifier.width(6.dp))
                    Styles.Fitted(first, text, across - size - 6f, Pen.words)
                }
            else
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    picture()
                    if (says) {
                        Spacer(Modifier.height(2.dp))
                        Styles.Label(
                            first,
                            minOf(text, across / (first.length.coerceAtLeast(1) * 0.62f)),
                            Pen.words,
                        )
                    }
                }
        }
    }

    /**
     * Someone to find and tap: [pick] gives what a tap on them does, or null to leave them out, and [on] whether they
     * are ticked. The likeliest are first.
     */
    @Composable
    fun Finder(on: (Long) -> Boolean = { false }, pick: (Long) -> (() -> Unit)?) {
        val context = LocalContext.current
        if (!Contacts.allowed(context)) {
            Sheets.LinkRow("Allow contacts", picture = { KueSettings.Icon(PhoneIcons.CONTACT, 26.dp, K.KueBlue) }) {
                Host.askContacts()
            }
            return
        }
        var typed by remember { mutableStateOf("") }
        val all by
            produceState<List<Contacts.Person>?>(null, Nav.resumes) {
                value = withContext(Dispatchers.IO) { Contacts.everyone(context) }
            }
        Find(typed, "Find someone") { typed = it }
        val people = all
        if (people == null) {
            Working("Reading your contacts")
            return
        }
        val l = Store.layout
        val dial =
            (l.panelWidgets.filterValues { it == Panels.DIAL }.keys.flatMap { l.dialFor(it) } + l.dialFor(0)).distinct()
        val found =
            people
                .filter { typed.isBlank() || it.name.contains(typed.trim(), ignoreCase = true) }
                .sortedBy { p -> dial.indexOf(p.id).let { if (it < 0) Int.MAX_VALUE else it } }
        for (p in found.take(40)) pick(p.id)?.let { go ->
            Tick(p.name, on(p.id), Modifier.fillMaxWidth()) {
                names[p.id] = p.name
                go()
            }
        }
        if (found.size > 40) Words("Type a name to find others.", 13, K.Soft)
    }

    /**
     * Everyone in the contacts to tick on or off, on the page showing or in the dock ([dock]); each goes on as it is
     * tapped.
     */
    @Composable
    fun Pick(dock: Boolean) {
        val context = LocalContext.current
        var at by remember(dock) { mutableIntStateOf(if (dock) 1 else 0) }
        var typed by remember { mutableStateOf("") }
        val all by
            produceState<List<Contacts.Person>?>(null, Nav.resumes) {
                value = withContext(Dispatchers.IO) { Contacts.everyone(context) }
            }
        Sheets.Frame("People", { Sheets.Emblem(PhoneIcons.CONTACT) }) {
            Styles.Chips(listOf("On this page", "In the dock"), at) { at = it }
            if (!Contacts.allowed(context)) {
                Sheets.LinkRow("Allow contacts", picture = { KueSettings.Icon(PhoneIcons.CONTACT, 26.dp, K.KueBlue) }) {
                    Host.askContacts()
                }
                return@Frame
            }
            Find(typed, "Find someone") { typed = it }
            val people = all
            if (people == null) {
                Working("Reading your contacts")
                return@Frame
            }
            val l = Store.layout
            val page = if (at == 1) Layout.DOCK_PAGE else if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
            val here =
                l.panelWidgets
                    .filterKeys { l.slotOf(it)?.page == page }
                    .mapNotNull { (n, k) -> idOf(k)?.let { it to n } }
                    .toMap()
            // Those on quick dial first: the likeliest.
            val dial =
                (l.panelWidgets.filterValues { it == Panels.DIAL }.keys.flatMap { l.dialFor(it) } + l.dialFor(0))
                    .distinct()
            val found =
                people
                    .filter { typed.isBlank() || it.name.contains(typed.trim(), ignoreCase = true) }
                    .sortedBy { p -> dial.indexOf(p.id).let { if (it < 0) Int.MAX_VALUE else it } }
            if (found.isEmpty()) Words("Nobody called that.", 13, K.Soft)
            for (p in found.take(MOST)) androidx.compose.runtime.key(p.id) {
                val on = here[p.id]
                Tick(p.name, on != null, Modifier.fillMaxWidth()) {
                    names[p.id] = p.name
                    if (on != null) Store.update { it.takeOff(on) } else put(p.id, page)
                }
            }
            if (found.size > MOST)
                Words((found.size - MOST).toString() + " more. Type a name to find them.", 13, K.Soft)
        }
    }

    private const val MOST = 150

    /** Person [id]'s photo put on page [page], or in the dock. */
    fun put(id: Long, page: Int, name: String? = null) {
        if (name != null) names[id] = name
        if (page == Layout.DOCK_PAGE)
            Store.update { it.addPanelWidget(key(id), page).let { m -> m.intoDock(m.panelWidgets.keys.min()) } }
        else PanelsSheet.put(key(id), page)
    }
}
