// v2026.12.26
package art.kquinn.kuephone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import art.kquinn.kuephone.KueSettings.nowMark
import java.text.Collator
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quick dial.
 *
 * As many people as wanted, chosen from a tick list, each change kept as it is made with Undo to step back, in the
 * order set there. Each quick dial is its own: the card's (id 0) and every Quick dial panel on its own (its widget
 * number). Photos are their set size (110 dp at 1 across, 84 at 2, 60 at 3, 50 at 4, 42 at 5, times the photo size
 * chosen), or as big as their place, and never wider than it; they shrink a little to fit, for as long as they must;
 * anyone still not fitting is behind a "+N" that opens everyone, where "Put them on a new page" moves them to a quick
 * dial page of their own. Tap rings; hold opens what is theirs: how they are called, their ringtone, and taking them
 * off.
 */
object Dial {
    /** A telephone handset, in lines. */
    private const val PHONE =
        "M5 4h3.5l1.8 4.5-2.3 1.4a11 11 0 0 0 6.1 6.1l1.4-2.3L20 15.5V19a1.5 1.5 0 0 1-1.6 1.5A16.5 16.5 0 0 1 3.5 5.6 1.5 1.5 0 0 1 5 4z"

    /** Shown at most in the tick list before a name is typed. */
    private const val LIST_MAX = 150

    data class Shown(val person: Contacts.Person, val photo: ImageBitmap?)

    /** A place in the grid: a person, Add ([shown] null, [more] 0) or "+N" ([more] above 0). */
    private data class Cell(val shown: Shown?, val more: Int = 0)

    private val PHOTO_SCALE = floatArrayOf(0.8f, 1f, 1.25f, 1.5f)
    /** The photo size above those: as big as each has room for. */
    const val FILL = 4
    /** The sizes a name can be given; until then it goes by its photo. */
    private val NAMES = listOf(12, 13, 15, 17, 20, 24)
    /** The most a name takes by itself under a photo that fills its place, so the photo has the room. */
    private const val FILL_NAME = 13

    /**
     * The photo's size at [across] and photo size [step]: 3 across standard as the person liked it, bigger at 1 and 2,
     * smaller at 4 and 5.
     */
    private fun photoAt(across: Int, step: Int = 1): Int =
        (when (across) {
                1 -> 110
                2 -> 84
                3 -> 60
                4 -> 50
                else -> 42
            } * PHOTO_SCALE[step.coerceIn(0, 3)])
            .toInt()

    /** The smallest a photo of [size] is made to fit everyone in, before the rest go behind "+N". */
    private fun least(size: Int): Int = size * 6 / 7

    /** The name's size under a photo [photo] dp across. */
    private fun nameSp(photo: Int): Int = (photo * 0.25f).toInt().coerceIn(11, 18)

    /** How tall one row of people is with photos [photo] dp across and names [name] big, [air] dp round them. */
    private fun rowDp(photo: Int, name: Int = nameSp(photo), air: Int = AIR): Float =
        photo + air + name * 1.4f * KueSettings.textScale

    /** Over, between and under a photo and its name. */
    private const val AIR = 20
    private const val FILL_AIR = 8

    /**
     * How people [across] are fitted into [wide] by [tall] dp (NaN: as tall as it takes): photos of size [step], names
     * the size [named] or by their photo. Where there isn't room they are drawn smaller, by a seventh, or down to the
     * smallest there is when they fill their places or are [pressed] to one page; the size chosen stays as it is.
     */
    internal class Fit(
        private val across: Int,
        wide: Float,
        private val tall: Float,
        step: Int,
        private val named: Int?,
        pressed: Boolean,
    ) {
        private val fill = step == FILL
        val air = if (fill) FILL_AIR else AIR
        private val byWidth = (wide / across - if (fill) 4f else 10f).toInt().coerceAtLeast(16)
        private val set = photoAt(across, step)
        private val most = if (fill) byWidth else minOf(set, byWidth)
        private val smallest = minOf(most, least(photoAt(across, 0)))
        private val low = if (fill || pressed) smallest else least(set)

        fun name(photo: Int): Int = named ?: nameSp(photo).let { if (fill) minOf(it, FILL_NAME) else it }

        private fun row(photo: Int) = rowDp(photo, name(photo), air)

        /** The most places there is room for. */
        val cap: Int =
            if (tall.isNaN()) Int.MAX_VALUE
            else (tall / row(if (fill || pressed) smallest else least(most))).toInt().coerceAtLeast(1) * across

        /** How big across the photos of [cells] places are. */
        fun photo(cells: Int): Int {
            val rows = (cells + across - 1) / across
            var photo = most
            if (!tall.isNaN()) while (photo > low && rows * row(photo) > tall) photo -= 1
            return photo
        }
    }

    /** The Simple home screen keeps everyone on its one page for as long as they can be seen. */
    private val pressed
        get() = SimpleLayout.on && Phone.onePage

    /** The header row: the handset, "Quick dial" and the pencil. */
    private const val HEADER_DP = 52

    /**
     * How tall a panel on its own needs to be for [cells] places (people and Add) at [across] with photos [photo] dp.
     */
    fun heightFor(cells: Int, across: Int, photo: Int = photoAt(across), name: Int? = null): Int =
        (16 + HEADER_DP + ((cells + across - 1) / across) * rowDp(photo, name ?: nameSp(photo))).toInt()

    /**
     * [people] put on quick dial [id], growing it to hold them where its page has room. Chosen for the dashboard's (0)
     * while no quick dial shows anywhere, as in setting up, one is put on the home page with them on it. Gives back the
     * quick dial they are now on.
     */
    fun choose(id: Int, people: List<Long>): Int {
        val more = people.size > Store.layout.dialWhole(id).size
        Store.update { l -> l.withWholeDial(id, people) }
        if (id != 0) {
            if (more) grow(id)
            return id
        }
        if (people.isEmpty() || all().isNotEmpty()) return id
        val made =
            PanelsSheet.put(Panels.DIAL, Phone.homePage.coerceIn(0, (Store.layout.pageCount - 1).coerceAtLeast(0)))
        Store.update { l ->
            l.withDial(made, people)
                .copy(
                    dialAcross = l.dialAcross + (made to l.acrossFor(0)),
                    dialPhoto = l.dialPhoto + (made to l.photoStepFor(0)),
                    dialName = l.dialName + listOfNotNull(l.nameFor(0)?.let { made to it }),
                )
        }
        grow(made)
        return made
    }

    /** Every quick dial on the home screen, by itself or in a box, the first page's first. */
    private fun all(): List<Int> =
        Store.layout.let { l ->
            l.panelWidgets
                .filterValues { it == Panels.DIAL }
                .keys
                .filter { l.slotOf(it) != null }
                .sortedBy { l.slotOf(it)?.page ?: 0 }
        }

    /** The quick dial setup chooses people for: the first there is, else 0 (one is made). */
    fun mainId(): Int = all().firstOrNull() ?: 0

    /** How tall quick dial [id] on its own is with everyone on it at their set size (at least two rows' worth). */
    fun naturalFor(id: Int): Int {
        val l = Store.layout
        val a = l.acrossFor(id)
        return heightFor(maxOf(l.dialFor(id).size + 1, a * 2), a, photoAt(a, l.photoStepFor(id)), l.nameFor(id))
    }

    /** The most room quick dial panel [id] has: from where it sits to the foot of its page. */
    private fun pageRoom(id: Int): Int? {
        val slot = Store.layout.widgets.firstOrNull { it.widgetId == id } ?: return null
        val g = Store.grid ?: return null
        if (slot.row < 0) return null
        // From where its top is drawn, which can be up in what the panel above leaves of its row.
        val sits = if (slot.page >= 0) Store.layout.drawnOn(slot.page, g)[id]?.sits ?: 0f else 0f
        return ((g.end(slot.page) - slot.row) * g.rowDp - sits).toInt()
    }

    /**
     * Quick dial [id] on its own made as tall as the room down to the foot of its page; false while not laid out yet.
     */
    fun toFoot(id: Int): Boolean {
        val slot = Store.layout.widgets.firstOrNull { it.widgetId == id } ?: return false
        val room = pageRoom(id) ?: return false
        if (room > slot.heightDp) setHeight(id, room)
        return true
    }

    /**
     * A panel on its own, when people are added: made taller to hold them at their set size, never past the foot of its
     * page and never shorter than it is.
     */
    fun grow(id: Int) {
        if (id == 0) return
        val l = Store.layout
        val slot = l.widgets.firstOrNull { it.widgetId == id } ?: return
        val picked = l.dialFor(id)
        if (picked.isEmpty()) return
        val a = l.acrossFor(id)
        val need = heightFor(picked.size + 1, a, photoAt(a, l.photoStepFor(id)), l.nameFor(id))
        if (slot.heightDp >= need) return
        val h = need.coerceAtMost(pageRoom(id) ?: need)
        if (h > slot.heightDp) setHeight(id, h)
    }

    /** How many were on quick dial when a second page was last asked about. */
    private var asked = -1

    /** Shares quick dial [id]'s people over its page and the next, [cap] here; the one after gets room for its own. */
    private fun flow(id: Int, cap: Int) {
        val g = Store.grid ?: return
        val was = Store.layout
        val made = was.flowDial(id, cap, g)
        if (made === was || made == was) return
        // The Simple home screen makes the most of its one page first: quick dial down to the dock.
        if (pressed && made.pageCount > was.pageCount) {
            toFoot(id)
            if (Store.layout != was) return
        }
        // Kept to one page: those who don't fit are behind "+N", and once, for this many, the way to a second page is
        // asked.
        if (Phone.onePage && made.pageCount > was.pageCount) {
            val n = was.dialWhole(id).size
            if (n != asked) {
                asked = n
                Pages.more((n - cap + 1).toString() + " don't fit. Add a page?") { flow(id, cap) }
            }
            return
        }
        val homeAt = Phone.homePage
        val at = was.widgets.firstOrNull { it.widgetId == id }?.page ?: return
        Store.update { made }
        // A page put in or taken out before the home page moves it along.
        if (homeAt > at && Store.layout.pageCount != was.pageCount)
            Phone.chooseHomePage((homeAt + Store.layout.pageCount - was.pageCount).coerceAtLeast(0))
        val next = Store.layout.dialNext[id]
        if (next != null) grow(next)
        if (next != null && was.dialNext[id] == null) {
            Report.note("quick dial carried on to page " + (at + 2))
            Ui.say(Store.layout.dialFor(next).size.toString() + " more on the next page")
        }
    }

    /**
     * Quick dial [id]'s people with their photos (the phone's favourites while none are chosen); null while reading.
     */
    @Composable
    private fun people(context: Context, id: Int): List<Shown>? {
        val picked = Store.layout.dialFor(id)
        val across = Store.layout.acrossFor(id)
        var list by remember(id) { mutableStateOf<List<Shown>?>(null) }
        LaunchedEffect(id, picked, across, Nav.resumes) {
            list =
                withContext(Dispatchers.IO) {
                    if (!Contacts.allowed(context)) emptyList()
                    else
                        picked
                            .ifEmpty {
                                if (Store.layout.dialHead(id) != id) emptyList()
                                else Contacts.starred(context, across * 2)
                            }
                            .mapNotNull { pid ->
                                Contacts.person(context, pid)?.let { Shown(it, Contacts.photo(context, pid)) }
                            }
                }
        }
        return list
    }

    /**
     * The panel, on the card ([id] 0) or on its own. [fit]: it has a set size (a panel on its own), so its people share
     * that room, their photos as big as fits (up to 72 dp at 3 across, 60 at 4, 50 at 5), rows spread evenly down it.
     */
    @Composable
    fun Panel(context: Context, id: Int, fit: Boolean = false) {
        val card = id == 0
        val shown = people(context, id)
        val across = Store.layout.acrossFor(id)
        BoxWithConstraints(if (fit) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            val roomW = maxWidth.value
            val roomH = if (fit && constraints.hasBoundedHeight) maxHeight.value else Float.NaN
            Column(if (fit) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                Row(Modifier.height(HEADER_DP.dp), verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(PHONE, 22.dp, Pen.words, 2f)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Quick dial",
                        color = Pen.words,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f),
                    )
                    if (Contacts.allowed(context))
                        IconButton(KueSettings.Icons.EDIT, "Choose who is on quick dial") {
                            Nav.sheet = Sheet.DialEdit(id)
                        }
                }
                if (!Contacts.allowed(context)) {
                    Words(
                        "Tap to allow contacts",
                        15,
                        Pen.cue,
                        modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable { Host.askContacts() }
                                .padding(vertical = 8.dp),
                    )
                    return@Column
                }
                val list = shown ?: return@Column
                val size =
                    Fit(
                        across,
                        roomW,
                        roomH - HEADER_DP,
                        Store.layout.photoStepFor(id),
                        Store.layout.nameFor(id),
                        pressed,
                    )
                val cap = if (card) Store.layout.dialRows * across else size.cap
                // Everyone when they just fit, with Add after them when there is a place for it (the pencil adds too).
                val all =
                    list.map { Cell(it) } +
                        (if (
                            list.size == cap ||
                                !card && list.isNotEmpty() && list.size % across == 0 ||
                                !card && Store.layout.dialNext[id] != null
                        )
                            emptyList()
                        else listOf(Cell(null)))
                val cells =
                    if (all.size <= cap) all
                    else list.take(cap - 1).map { Cell(it) } + Cell(null, list.size - (cap - 1))
                // On a page of its own to spill to: once nothing is being changed, those who don't fit go on to the
                // next.
                val picked = Store.layout.dialFor(id).size
                val still =
                    Nav.sheet == null &&
                        !Nav.settings &&
                        Nav.resizing == null &&
                        Drags.widget == null &&
                        id !in Widgets.fitPending &&
                        Nav.homePresses >= 0
                if (!card && fit && cap != Int.MAX_VALUE)
                    LaunchedEffect(
                        cap,
                        picked,
                        Store.layout.dialNext[id]?.let { Store.layout.dialFor(it).size },
                        still,
                    ) {
                        if (!still || picked == 0) return@LaunchedEffect
                        delay(500)
                        flow(id, cap)
                    }
                val photo = size.photo(cells.size)
                if (fit)
                    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                        Grid(cells, across, id, photo, size.name(photo), size.air)
                    }
                else Grid(cells, across, id, photo, size.name(photo), size.air)
            }
        }
    }

    /** Three lines, to say a row can be picked up. */
    private const val GRIP = "M5 8h14M5 12h14M5 16h14"

    enum class Sort(val word: String) {
        AZ("A to Z"),
        ZA("Z to A"),
        LAST("Surname"),
        STAR("Starred"),
    }

    /**
     * [people] put in order by [name]; anyone no longer in the contacts goes last. Favourites come first and otherwise
     * keep their order.
     */
    internal fun sorted(people: List<Long>, how: Sort, starred: Set<Long>, name: (Long) -> String?): List<Long> {
        if (how == Sort.STAR) return people.sortedBy { if (it in starred) 0 else 1 }
        val by = Collator.getInstance(Locale.UK).apply { strength = Collator.PRIMARY }
        val (known, gone) = people.partition { !name(it).isNullOrBlank() }
        fun last(n: String) = n.trim().split(Regex("\\s+")).let { it.last() + " " + it.dropLast(1).joinToString(" ") }
        val up = known.sortedWith { a, b ->
            if (how == Sort.LAST) by.compare(last(name(a)!!), last(name(b)!!))
            else by.compare(name(a)!!.trim(), name(b)!!.trim())
        }
        return (if (how == Sort.ZA) up.reversed() else up) + gone
    }

    /** [people] with [who] put in the [to]th place, the others in the order they were. */
    internal fun moved(people: List<Long>, who: Long, to: Int): List<Long> =
        (people - who).toMutableList().also { it.add(to.coerceIn(0, it.size), who) }

    /**
     * Quick dial [id]'s people after those [seen] were put in this order: anyone not seen (behind "+N") stays after
     * them.
     */
    internal fun reordered(all: List<Long>, seen: List<Long>): List<Long> = seen + (all - seen.toSet())

    /**
     * People [across] in rows. [after]: run once a call has started (the sheet of everyone closes). Tapped, one is
     * rung; held and moved, they go where they are let go and the others make way; held and let go, what is theirs
     * opens. Not moved while the layout is locked.
     */
    @Composable
    private fun Grid(
        given: List<Cell>,
        across: Int,
        id: Int,
        photo: Int,
        name: Int,
        air: Int = AIR,
        after: () -> Unit = {},
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current
        // The one being moved, how far they are from the place they have now, and the order as it stands (kept until
        // the photos have been read again in it).
        var held by remember(id) { mutableStateOf<Long?>(null) }
        var finger by remember(id) { mutableStateOf(Offset.Zero) }
        var order by remember(id) { mutableStateOf<List<Long>?>(null) }
        val places = remember(id) { HashMap<Int, LayoutCoordinates>() }
        val ids = given.mapNotNull { it.shown?.person?.id }
        LaunchedEffect(ids) { if (held == null) order = null }
        val now = order?.takeIf { o -> o.size == ids.size && o.toSet() == ids.toSet() }
        val cells =
            if (now == null) given
            else now.map { o -> given.first { it.shown?.person?.id == o } } + given.filter { it.shown == null }
        val latest by rememberUpdatedState(cells)
        val seen by rememberUpdatedState(now ?: ids)
        for ((r, row) in cells.chunked(across).withIndex()) {
            Row(
                Modifier.fillMaxWidth()
                    .zIndex(if (held != null && row.any { it.shown?.person?.id == held }) 1f else 0f)
                    .padding(vertical = (air / 10).dp)
            ) {
                for ((c, cell) in row.withIndex()) {
                    val who = cell.shown?.person
                    val n = r * across + c
                    val up = held != null && who?.id == held
                    Column(
                        // The touch belongs to the place, not the person in it, so it carries on while they change
                        // about.
                        Modifier.weight(1f)
                            .zIndex(if (up) 1f else 0f)
                            .onGloballyPositioned { places[n] = it }
                            .pointerInput(id, n) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    val me = latest.getOrNull(n) ?: return@awaitEachGesture
                                    val person = me.shown?.person
                                    Drags.taken = if (person != null) down.id else null
                                    var lifted: PointerInputChange? = null
                                    val long =
                                        try {
                                            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                                lifted = waitForUpOrCancellation()
                                            }
                                            false
                                        } catch (e: PointerEventTimeoutCancellationException) {
                                            true
                                        }
                                    if (!long) {
                                        lifted?.let {
                                            it.consume()
                                            when {
                                                person != null -> Calls.person(context, person, scope, after)
                                                me.more > 0 -> Nav.sheet = Sheet.DialAll(id)
                                                else -> Nav.sheet = Sheet.DialEdit(id)
                                            }
                                        }
                                        return@awaitEachGesture
                                    }
                                    val start = seen
                                    val can = person != null && !Phone.layoutLocked && start.size > 1
                                    if (can && Phone.buzz) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    var moving = false
                                    var whole = false
                                    // Lit as soon as it is held; it goes nowhere until it is really moved.
                                    if (can) {
                                        finger = Offset.Zero
                                        held = person.id
                                    }
                                    try {
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                            ev.changes.forEach { it.consume() }
                                            if (!ch.pressed) {
                                                whole = true
                                                break
                                            }
                                            if (!can) continue
                                            if (
                                                !moving &&
                                                    (ch.position - down.position).getDistance() >
                                                        viewConfiguration.touchSlop * 2
                                            ) {
                                                moving = true
                                                order = start
                                            }
                                            if (!moving) continue
                                            val at =
                                                places[n]?.takeIf { it.isAttached }?.localToRoot(ch.position)
                                                    ?: continue
                                            // Over another person's place: they take it. Not past the last of them.
                                            val to =
                                                places.entries
                                                    .firstOrNull { (k, v) ->
                                                        k < start.size && v.isAttached && v.boundsInRoot().contains(at)
                                                    }
                                                    ?.key
                                            if (to != null && seen.indexOf(person.id) != to)
                                                order = moved(order ?: start, person.id, to)
                                            val mine =
                                                places[(order ?: start).indexOf(person.id)]
                                                    ?.takeIf { it.isAttached }
                                                    ?.boundsInRoot()
                                            if (mine != null) finger = at - mine.center
                                        }
                                    } finally {
                                        val put = order
                                        held = null
                                        if (moving) {
                                            if (whole && put != null && put != start)
                                                Store.update { it.withDial(id, reordered(it.dialFor(id), put)) }
                                            else order = null
                                        }
                                    }
                                    if (whole && !moving && person != null)
                                        Nav.sheet = Sheet.DialHeld(id, person.id, person.name)
                                }
                            }
                            .graphicsLayer {
                                if (up) {
                                    translationX = finger.x
                                    translationY = finger.y
                                    scaleX = 1.12f
                                    scaleY = 1.12f
                                    alpha = 0.92f
                                }
                            }
                            .clip(RoundedCornerShape(12.dp))
                            .padding(vertical = (air / 5).dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(photo.dp)
                                .clip(CircleShape)
                                .then(
                                    if (cell.shown == null && cell.more == 0) Modifier
                                    else Modifier.background(Pen.cue.copy(alpha = 0.25f))
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                cell.more > 0 ->
                                    Text(
                                        "+" + cell.more,
                                        color = Pen.words,
                                        fontSize = (photo / 3).sp,
                                        fontFamily = K.Poppins,
                                        fontWeight = FontWeight.Bold,
                                    )
                                cell.shown == null ->
                                    KueSettings.Icon(KueSettings.Icons.PLUS, (photo / 2).dp, Pen.sign, 2f)
                                cell.shown.photo != null ->
                                    Image(
                                        cell.shown.photo,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                    )
                                else ->
                                    Text(
                                        initials(cell.shown.person.name),
                                        color = Pen.words,
                                        fontSize = (photo * 0.36f).sp,
                                        fontFamily = K.Poppins,
                                        fontWeight = FontWeight.Bold,
                                    )
                            }
                        }
                        Spacer(Modifier.height((air / 5).dp))
                        // A name too long for its place is written smaller, never cut.
                        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Styles.Fitted(
                                when {
                                    who != null -> who.name.substringBefore(' ')
                                    cell.more > 0 -> "Everyone"
                                    else -> "Add"
                                },
                                name * LocalDensity.current.fontScale,
                                maxWidth.value - 4f,
                                if (who == null) Pen.sign else Pen.words,
                            )
                        }
                    }
                }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    internal fun initials(name: String): String =
        name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase(Locale.UK) }

    /** Everyone on quick dial [id], big, from the card's "+N". */
    @Composable
    fun All(id: Int) {
        val context = LocalContext.current
        val shown = people(context, id)
        Sheets.Frame(
            "Quick dial",
            { Sheets.Emblem(PhoneIcons.CALL) },
            end = {
                IconButton(KueSettings.Icons.EDIT, "Choose who is on quick dial") { Nav.sheet = Sheet.DialEdit(id) }
            },
        ) {
            if (shown == null) Working("Getting your people")
            else {
                val a = Store.layout.acrossFor(id)
                val w = (LocalConfiguration.current.screenWidthDp - 60) / a - 10
                val photo = minOf(photoAt(a, Store.layout.photoStepFor(id)), w)
                Grid(
                    shown.map { Cell(it) },
                    a,
                    id,
                    photo,
                    Store.layout.nameFor(id) ?: nameSp(photo),
                    after = { Nav.sheet = null },
                )
            }
        }
    }

    /** Someone held on quick dial [id]: how they are called, their ringtone, and taking them off. */
    @Composable
    fun Held(id: Int, person: Long, name: String) {
        Sheets.Frame(name, { Sheets.Emblem(PhoneIcons.CONTACT) }) {
            Calls.Own(person, name)
            Sheets.LinkRow(
                "Put their photo on this page",
                picture = { KueSettings.Icon(PhoneIcons.CONTACT, 24.dp, K.Accent) },
            ) {
                Nav.sheet = null
                People.put(person, if (Nav.onFeed) Layout.FEED_PAGE else Nav.page, name)
            }
            KueSettings.Go("Photo and name size", "", K.look, PhoneIcons.RESIZE) { Nav.sheet = Sheet.Arrange(id) }
            if (id != 0 && !Phone.layoutLocked)
                Sheets.LinkRow(
                    "Size or move this quick dial",
                    picture = { KueSettings.Icon(PhoneIcons.RESIZE, 24.dp, K.Accent) },
                ) {
                    Nav.sheet = null
                    Nav.resizing = id
                }
            // While nobody is chosen it shows the phone's favourites, and there is nobody to take off.
            if (person in Store.layout.dialFor(id))
                KueSettings.Do("Take off quick dial", K.look, KueSettings.Icons.CROSS) {
                    val was = Store.layout
                    Store.update { l -> l.withDial(id, l.dialFor(id) - person) }
                    Nav.sheet = null
                    KueCard.offerUndo("$name is off quick dial", was)
                }
        }
    }

    /**
     * Choosing quick dial [id]'s people: a tick list of everyone with a number (those on first, in their order, with
     * arrows to change it). Its sizes are changed on the home screen itself ([Sizes]). Every change is kept at once;
     * Undo steps back through them.
     */
    @Composable
    fun Edit(asked: Int) {
        // One carrying on from another is chosen with it, all in one list.
        val id = Store.layout.dialHead(asked)
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val card = id == 0
        // Setting up, the first one chosen makes a quick dial: the rest go on that one.
        var on by remember(id) { mutableStateOf(id) }
        var picked by remember(id) { mutableStateOf(Store.layout.dialWhole(id)) }
        // What was kept before each change, the latest last.
        var past by remember(id) { mutableStateOf<List<List<Long>>>(emptyList()) }
        var kept by remember(id) { mutableStateOf(picked) }
        var everyone by remember { mutableStateOf<List<Contacts.Person>?>(null) }
        LaunchedEffect(Nav.resumes) { everyone = withContext(Dispatchers.IO) { Contacts.everyone(context) } }
        var typed by remember { mutableStateOf("") }
        // The one being moved stays lit until another is, and stays under the thumb: the sheet slides by as much as
        // they move, so the same arrow can be tapped again.
        var moving by remember(id) { mutableStateOf<Long?>(null) }
        val scroll = rememberScrollState()
        val tall = remember { HashMap<Long, Int>() }
        val between = with(LocalDensity.current) { 8.dp.toPx() }
        fun move(pid: Long, to: Int) {
            val from = picked.indexOf(pid)
            val at = to.coerceIn(0, picked.size - 1)
            moving = pid
            if (from < 0 || at == from) return
            val passed = if (at < from) picked.subList(at, from) else picked.subList(from + 1, at + 1)
            val by = passed.sumOf { (tall[it] ?: 0).toDouble() }.toFloat() + passed.size * between
            picked = picked.toMutableList().also { it.add(at, it.removeAt(from)) }
            scroll.dispatchRawDelta(if (at < from) -by else by)
        }
        // Held and dragged: who, where the finger is on the screen, how far down their row it took hold, and where
        // their place in the list is now.
        var held by remember(id) { mutableStateOf<Long?>(null) }
        var finger by remember { mutableFloatStateOf(0f) }
        var grab by remember { mutableFloatStateOf(0f) }
        var heldTop by remember { mutableFloatStateOf(0f) }
        val at = remember { HashMap<Long, LayoutCoordinates>() }
        val list = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val haptic = LocalHapticFeedback.current
        var starred by remember { mutableStateOf<Set<Long>>(emptySet()) }
        LaunchedEffect(Nav.resumes) {
            starred =
                withContext(Dispatchers.IO) {
                    if (Contacts.allowed(context)) Contacts.starred(context, 500).toSet() else emptySet()
                }
        }
        /** The one held changes places with each it has been dragged more than half way over. */
        fun settle() {
            val pid = held ?: return
            for (n in picked.indices) {
                val i = picked.indexOf(pid)
                val top = finger - grab
                val over = picked.getOrNull(i - 1)?.let { (tall[it] ?: 0) + between }
                val under = picked.getOrNull(i + 1)?.let { (tall[it] ?: 0) + between }
                if (over != null && top < heldTop - over / 2) {
                    picked = picked.toMutableList().also { it.add(i - 1, it.removeAt(i)) }
                    heldTop -= over
                } else if (under != null && top > heldTop + under / 2) {
                    picked = picked.toMutableList().also { it.add(i + 1, it.removeAt(i)) }
                    heldTop += under
                } else return
            }
        }
        // Held near the top or the foot of what shows, the list runs on under it.
        val near = with(LocalDensity.current) { 64.dp.toPx() }
        LaunchedEffect(held) {
            while (held != null) {
                withFrameNanos {}
                val c = list[0]?.takeIf { it.isAttached } ?: continue
                val seen = c.boundsInRoot()
                val top = c.positionInRoot().y
                val want =
                    when {
                        finger < seen.top + near && top < seen.top - 1f -> -(seen.top + near - finger)
                        finger > seen.bottom - near && top + c.size.height > seen.bottom + 1f ->
                            finger - (seen.bottom - near)
                        else -> 0f
                    }
                if (want != 0f) {
                    heldTop -= scroll.dispatchRawDelta((want * 0.2f).coerceIn(-near / 4, near / 4))
                    settle()
                }
            }
        }
        // Kept once let go, not at every place it is dragged over.
        val keep = {
            if (picked != kept) {
                past = past + listOf(kept)
                kept = picked
                on = choose(on, picked)
            }
        }
        LaunchedEffect(picked, held) { if (held == null) keep() }
        // Closed with a change just made: that one is kept too. The first people on it: Android is asked, once, for the
        // yes to ring them straight away.
        val end by rememberUpdatedState {
            keep()
            if (
                past.firstOrNull()?.isEmpty() == true &&
                    kept.isNotEmpty() &&
                    context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
            )
                Host.ask(Manifest.permission.CALL_PHONE)
        }
        DisposableEffect(id) { onDispose { end() } }
        @Composable
        fun TopRow() {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Words(
                    if (picked.isEmpty()) "Your phone's favourites" else picked.size.toString() + " chosen",
                    13,
                    K.Soft,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val undo = {
            val was = past.last()
            past = past.dropLast(1)
            kept = was
            picked = was
            moving = null
            on = choose(on, was)
        }
        Sheets.Frame(
            "Quick dial",
            { Sheets.Emblem(PhoneIcons.CALL) },
            scroll = scroll,
            end = {
                if (past.isNotEmpty()) IconButton(PhoneIcons.UNDO, "Undo") { undo() }
                else Spacer(Modifier.size(KueSettings.TITLE_ROW))
            },
        ) {
            if (!Contacts.allowed(context)) {
                Words("Quick dial needs your contacts.", 13, K.Soft)
                Button("Allow contacts", main = true, icon = PhoneIcons.CONTACT) { Host.askContacts() }
                return@Frame
            }
            TopRow()
            if (!Setup.showing) Calls.DialChoice(id)
            // Not while setting up: the home screen isn't in view yet.
            if (!Setup.showing)
                KueSettings.Go("Size and rows", Store.layout.acrossFor(id).toString() + " across", K.look) {
                    keep()
                    Nav.sheet = Sheet.Arrange(id)
                }
            if (!Setup.showing)
                Button("Add a page of quick dial", icon = KueSettings.Icons.PLUS) {
                    keep()
                    Pages.more("Add another page?") {
                        var made = 0
                        Store.update { l ->
                            l.addDialPage().let { (next, newId) ->
                                made = newId
                                next
                            }
                        }
                        if (made != 0) {
                            Widgets.fitPending += made
                            Nav.goToPage = Store.layout.pageCount - 1
                            Nav.sheet = Sheet.DialEdit(made)
                            Ui.say("A new page of quick dial. Tick who goes on it.")
                        }
                    }
                }

            val all = everyone
            if (all == null) {
                Working("Reading your contacts")
                return@Frame
            }
            val byId = all.associateBy { it.id }
            if (picked.isNotEmpty()) {
                KueSettings.GroupLabel("On quick dial", K.look, Modifier.padding(top = 8.dp))
                if (picked.size > 1) {
                    // Each is lit while they stand in that order.
                    fun by(how: Sort) = sorted(picked, how, starred) { byId[it]?.name }
                    // Starred is there only when it would change something, or has.
                    val some = picked.count { it in starred }
                    val ways = Sort.entries.filter { it != Sort.STAR || some in 1 until picked.size }
                    Styles.Chips(ways.map { it.word }, ways.indexOfFirst { by(it) == picked }) { n ->
                        val next = by(ways[n])
                        picked = next
                        moving = null
                    }
                    Words("Hold a name, then drag it.", 13, K.Soft)
                }
                Column(
                    Modifier.fillMaxWidth().onGloballyPositioned { list[0] = it },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((i, pid) in picked.withIndex()) key(pid) {
                        val lit = pid == moving
                        val up = pid == held
                        val side by animateDpAsState(if (lit) 12.dp else 0.dp, tween(KueMotion.FOLD), label = "side")
                        Row(
                            Modifier.fillMaxWidth()
                                .zIndex(if (up) 1f else 0f)
                                .onSizeChanged { tall[pid] = it.height }
                                .onGloballyPositioned {
                                    at[pid] = it
                                    if (pid == held) heldTop = it.positionInRoot().y
                                }
                                .pointerInput(pid) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown()
                                        // A scroll or a tap is left alone: only a hold picks one up.
                                        if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
                                        val mine = at[pid]?.takeIf { it.isAttached } ?: return@awaitEachGesture
                                        if (Phone.buzz) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        moving = pid
                                        heldTop = mine.positionInRoot().y
                                        grab = down.position.y
                                        finger = heldTop + grab
                                        held = pid
                                        try {
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                                ev.changes.forEach { it.consume() }
                                                if (!ch.pressed) break
                                                at[pid]
                                                    ?.takeIf { it.isAttached }
                                                    ?.let { finger = it.localToRoot(ch.position).y }
                                                settle()
                                            }
                                        } finally {
                                            held = null
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    if (up) {
                                        translationY = finger - grab - heldTop
                                        shadowElevation = 12.dp.toPx()
                                        shape = RoundedCornerShape(12.dp)
                                        clip = true
                                    }
                                }
                                .clip(RoundedCornerShape(12.dp))
                                .then(if (up) Modifier.background(K.Raised) else Modifier)
                                .heightIn(min = 48.dp)
                                .nowMark(lit, K.look)
                                .padding(start = side),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Only the box takes someone off, so a touch on the name can't.
                            val name = byId[pid]?.name ?: "Not in your contacts now"
                            Box(
                                Modifier.size(width = 36.dp, height = 48.dp).clickable(
                                    role = Role.Checkbox,
                                    onClickLabel = "Take off $name",
                                ) {
                                    picked = picked - pid
                                    if (moving == pid) moving = null
                                },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                KueSettings.Icon(KueSettings.Icons.BOX_TICK, 24.dp, K.Accent)
                            }
                            Words(name, 15, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
                            // Held once, it can be stepped too: for a long way, or a hand that can't drag.
                            if (lit) {
                                Arrow(TO_TOP, "To the top", i > 0, repeats = false) { move(pid, 0) }
                                Arrow(PhoneIcons.UP, "Move up", i > 0) { move(pid, picked.indexOf(pid) - 1) }
                                Arrow(PhoneIcons.DOWN, "Move down", i < picked.size - 1) {
                                    move(pid, picked.indexOf(pid) + 1)
                                }
                            } else KueSettings.Icon(GRIP, 22.dp, K.Soft)
                        }
                    }
                }
                Button("Untick everyone", icon = KueSettings.Icons.BIN) { picked = emptyList() }
            }
            Button("Tick your phone's favourites", icon = KueSettings.Icons.STAR) {
                scope.launch {
                    val starred = withContext(Dispatchers.IO) { Contacts.starred(context, 500) }
                    if (starred.isEmpty()) Ui.say("No favourites in your contacts")
                    else picked = (picked + starred).distinct()
                }
            }
            KueSettings.GroupLabel("Everyone else", K.look, Modifier.padding(top = 8.dp))
            Find(typed, "Find someone") { typed = it }
            val rest = all.filter {
                it.id !in picked && (typed.isBlank() || Alphabet.has(it.name, typed))
            }
            if (rest.isEmpty())
                Words(if (typed.isBlank()) "Everyone with a number is ticked." else "Nobody called that.", 13, K.Soft)
            for (p in rest.take(LIST_MAX)) key(p.id) {
                Tick(p.name, false, Modifier.fillMaxWidth()) { picked = picked + p.id }
            }
            if (rest.size > LIST_MAX)
                Words((rest.size - LIST_MAX).toString() + " more. Type a name to find them.", 13, K.Soft)
            TopRow()
        }
    }

    /** Quick dial [id]'s sizes, each changed at once on the home screen (the [Arrange] panel). */
    @Composable
    fun Sizes(asked: Int) {
        val id = Store.layout.dialHead(asked)
        val l = Store.layout
        val across = l.acrossFor(id)
        val people = l.dialWhole(id).size + 1
        // How each would look, to tap.
        Shapes(id, people, across) { n ->
            // From the page as it was, so looking at one doesn't leave its mark on the next.
            Store.update { it.copy(dialAcross = it.dialAcross + (id to n), widgets = base ?: it.widgets) }
            // Taller when some would be left out, if the page has the room.
            grow(id, heightFor(people, n, least(photoAt(n, l.photoStepFor(id))), l.nameFor(id)), keep = false)
        }
        KueSettings.Stepper("Photo size", l.photoStepFor(id) + 1, 1, FILL + 1, K.look) { n ->
            val bigger = n - 1 > l.photoStepFor(id)
            Store.update { it.copy(dialPhoto = it.dialPhoto + (id to n - 1)) }
            // Photos never outgrow the panel, so it gets taller for bigger ones. At the top they take the room there
            // is.
            if (
                bigger &&
                    !grow(id, heightFor(people, across, photoAt(across, n - 1), l.nameFor(id))) &&
                    n - 1 != FILL &&
                    !pressed
            )
                Ui.say("That's as big as fits on this page")
        }
        // By their photos until set here; then the photos can change and the names stay.
        val auto = nameSp(photoAt(across, l.photoStepFor(id))).let { if (l.photoStepFor(id) == FILL) FILL_NAME else it }
        val name = NAMES.indexOfLast { it <= (l.nameFor(id) ?: auto) }.coerceAtLeast(0)
        KueSettings.Stepper("Name size", name + 1, 1, NAMES.size, K.look) { n ->
            Store.update { it.copy(dialName = it.dialName + (id to NAMES[n - 1])) }
            if (n - 1 > name) grow(id, heightFor(people, across, photoAt(across, l.photoStepFor(id)), NAMES[n - 1]))
        }
        if (id == 0)
            KueSettings.Stepper("Rows", l.dialRows, 1, 6, K.look) { n -> Store.update { it.copy(dialRows = n) } }
        else {
            val w = l.widgets.firstOrNull { it.widgetId == id }
            val room = pageRoom(id)
            val g = Store.grid
            if (w != null && g != null && w.page >= 0) {
                val most = g.end(w.page) - g.top(w.page)
                KueSettings.Stepper("Height", (w.heightDp / g.rowDp).roundToInt().coerceIn(1, most), 1, most, K.look) {
                    n ->
                    if (!setHeight(id, (n * g.rowDp).toInt())) Ui.say("That's as tall as fits on this page")
                }
            }
            if (w != null)
                Row(Modifier.fillMaxWidth()) {
                    Button("Fit to people", modifier = Modifier.weight(1f)) {
                        val now = Store.layout
                        setHeight(id, heightFor(people, across, photoAt(across, now.photoStepFor(id)), now.nameFor(id)))
                    }
                    if (room != null) Button("Fill the page", modifier = Modifier.weight(1f)) { setHeight(id, room) }
                }
        }
    }

    /** The panel [id] made [tall] dp high where it is, what is round it making way. Whether it could be. */
    private fun setHeight(id: Int, tall: Int): Boolean = fitTo(id, tall).also { base = Store.layout.widgets }

    /** The page's panels as last set by hand, while the size sheet is open. */
    private var base: List<WidgetSlot>? = null

    fun sizing(on: Boolean) {
        base = if (on) Store.layout.widgets else null
    }

    private fun fitTo(id: Int, tall: Int): Boolean {
        val g = Store.grid
        val l = Store.layout
        val w = l.widgets.firstOrNull { it.widgetId == id } ?: return false
        if (g != null && w.page >= 0 && w.row >= 0) {
            val y = w.row * g.rowDp + (l.drawnOn(w.page, g)[id]?.sits ?: 0f)
            l.fitPanel(id, w.page, y, tall.toFloat(), w.col, w.spanOn(g, w.page).second, g, y, sized = true)?.let { made
                ->
                Store.update { made }
                return (Store.layout.widgets.firstOrNull { it.widgetId == id }?.heightDp ?: 0) >= tall - 4
            }
        }
        Store.update { it.sizeWidget(id, tall, w.widthPct) }
        return (Store.layout.widgets.firstOrNull { it.widgetId == id }?.heightDp ?: 0) >= tall - 4
    }

    /** As [setHeight], but only ever taller. */
    private fun grow(id: Int, tall: Int, keep: Boolean = true): Boolean {
        val w = Store.layout.widgets.firstOrNull { it.widgetId == id } ?: return true
        return w.heightDp >= tall || if (keep) setHeight(id, tall) else fitTo(id, tall)
    }

    /**
     * One to five across, each drawn small in the panel's own proportions with the people there are; the one it has is
     * lit.
     */
    @Composable
    private fun Shapes(id: Int, people: Int, across: Int, onPick: (Int) -> Unit) {
        val g = Store.grid
        val w = Store.layout.widgets.firstOrNull { it.widgetId == id }
        val wide =
            (if (w == null) 1f else w.widthPct.coerceIn(20, 100) / 100f) * LocalConfiguration.current.screenWidthDp
        val high = if (w == null || g == null) wide else w.heightDp.toFloat()
        val inner = high - 16f
        val ratio = (high / wide).coerceIn(0.5f, 1.5f)
        Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Words("How many across", 13, K.Soft, modifier = Modifier.padding(bottom = 6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (n in 1..5) {
                    val on = n == across
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton, onClickLabel = "$n across") { onPick(n) }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val blue = K.KueBlue
                        val ink = K.Soft
                        Canvas(
                            Modifier.fillMaxWidth()
                                .aspectRatio(1f / ratio)
                                .clip(RoundedCornerShape(8.dp))
                                .background(K.Raised)
                                .border(if (on) 2.dp else 1.dp, if (on) K.Accent else K.Edge, RoundedCornerShape(8.dp))
                        ) {
                            val top = size.height * (HEADER_DP / high).coerceIn(0.06f, 0.3f)
                            drawRoundRect(
                                ink,
                                Offset(size.width * 0.1f, top * 0.45f),
                                Size(size.width * 0.4f, 2.dp.toPx()),
                                CornerRadius(1.dp.toPx()),
                            )
                            // As the panel does it: photos as big as the width allows, smaller until every row fits,
                            // and what still doesn't fit left out.
                            val scale = size.width / wide
                            val rows = (people + n - 1) / n
                            val l = Store.layout
                            val fit =
                                Fit(n, wide - n * 4f, inner - HEADER_DP, l.photoStepFor(id), l.nameFor(id), pressed)
                            val fits = (fit.cap / n).coerceIn(1, rows)
                            val photo = fit.photo(minOf(people, fits * n))
                            val stepY = (size.height - top) / fits
                            for (c in 0 until minOf(people, fits * n)) {
                                val last = c == people - 1 || (c == fits * n - 1 && people > fits * n)
                                drawCircle(
                                    if (last) K.Accent.copy(alpha = 0.7f) else blue,
                                    photo * scale / 2f,
                                    Offset(
                                        size.width * (c % n + 0.5f) / n,
                                        top + stepY * (c / n + 0.42f),
                                    ),
                                )
                            }
                        }
                        Words(
                            n.toString(),
                            13,
                            if (on) K.Accent else K.Ink,
                            bold = on,
                            centre = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    /** An arrow up to a line: right to the top. */
    private const val TO_TOP = "M5 4.5h14M12 20V8.5M6.5 14l5.5-5.5 5.5 5.5"

    /**
     * One of the arrows beside a person: a tap moves them a place; held, they keep going. Dim when they can go no
     * further.
     */
    @Composable
    private fun Arrow(icon: String, label: String, can: Boolean, repeats: Boolean = true, onMove: () -> Unit) {
        val act by rememberUpdatedState(onMove)
        val able by rememberUpdatedState(can)
        val scope = rememberCoroutineScope()
        Box(
            Modifier.size(width = 40.dp, height = KueSettings.TITLE_ROW)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick(label) {
                        if (able) act()
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var going = false
                        val held =
                            if (!repeats) null
                            else
                                scope.launch {
                                    delay(350)
                                    going = true
                                    while (able) {
                                        act()
                                        delay(110)
                                    }
                                }
                        try {
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                // Slid off to scroll the list instead.
                                if (!going && c.isConsumed) break
                                if (going) c.consume()
                                if (!c.pressed) {
                                    if (!going && able) {
                                        c.consume()
                                        act()
                                    }
                                    break
                                }
                            }
                        } finally {
                            held?.cancel()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, if (can) K.Ink else K.Soft.copy(alpha = 0.3f), 2f)
        }
    }
}
