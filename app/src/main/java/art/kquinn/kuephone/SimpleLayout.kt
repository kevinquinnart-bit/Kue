// v2027.1.1.1
package art.kquinn.kuephone

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * The Simple home screen. One tap from Settings or setup gives:
 * - one page on the plain Kue dark blue: the clock, the battery and Settings along the top, then Quick dial down to the
 *   dock, in about three rows (the phone's favourite contacts until people are chosen; a tap rings them);
 * - the dock: Phone, Voice and Messages, large, with their names;
 * - Voice speaking slowly and listening as the phone is opened, and the big clock ready for the phone's screen saver;
 * - large text, no search bar or page dots, and the layout locked so nothing moves by accident. It is the "Simple"
 *   profile. Switching back to KuePhone brings back the look there was before ([IPhoneLayout.keepLook]). One already
 *   made is left as it is; Settings has "Start Simple afresh".
 */
object SimpleLayout {
    const val NAME = "Simple"
    private const val VERSION = 3
    /** From this one on it is left as the person has it. */
    private const val KEPT = 2

    val on: Boolean
        get() = Phone.activeProfile == NAME

    private fun prefs(context: Context) = context.getSharedPreferences("simple", Context.MODE_PRIVATE)

    /** Whether the Simple profile on this phone is missing or an older one. */
    fun outdated(context: Context): Boolean =
        Phone.profiles.none { it.name == NAME } || prefs(context).getInt("v", 0) < KEPT

    /** The Simple home screen's own quick dial, or 0. */
    fun dialId(): Int =
        if (!on) 0 else Store.layout.panelWidgets.entries.firstOrNull { it.value == Panels.DIAL }?.key ?: 0

    /** Switches the Simple home screen on, making it (again) when this phone hasn't the latest one. */
    fun use(context: Context) {
        Profiles.start()
        IPhoneLayout.keepLook(context)
        val fresh = outdated(context)
        val made = if (fresh) build(context) else null
        if (made != null) {
            if (on) Store.swap(made)
            else
                Phone.chooseProfiles(
                    Phone.profiles.filter { it.name != NAME } + Profiles.Profile(NAME, made.toJson()),
                    Phone.activeProfile,
                    Phone.profileWhy,
                )
            prefs(context).edit().putInt("v", VERSION).apply()
        }
        applyLook()
        Profiles.switchTo(NAME, "")
        if (fresh) {
            Voice.simple(context)
            fillPage()
        }
        fillPhotos(context)
        clearVoice(context)
        Ui.say("Simple home screen on")
    }

    /** A phone left on the first Simple home screen gets this one when KuePhone is updated. */
    fun upgrade(context: Context) {
        if (!on || !Apps.loaded) return
        if (prefs(context).getInt("v", 0) < KEPT) use(context)
        else {
            fillPhotos(context)
            clearVoice(context)
        }
    }

    /** Once, for a Simple home screen made before it had one: a bigger microphone on the dock's Voice button. */
    private fun clearVoice(context: Context) {
        if (prefs(context).getBoolean("mic", false)) return
        prefs(context).edit().putBoolean("mic", true).apply()
        Store.update { it.bigVoice() }
    }

    /** The dock's Voice button with a microphone as big as there is room for, unless it was given a size by hand. */
    internal fun Layout.bigVoice(): Layout {
        val id = widgets.firstOrNull { it.page == Layout.DOCK_PAGE && panelWidgets[it.widgetId] == Voice.KEY }?.widgetId
        if (id == null || styleFor(id).size != 100) return this
        return withStyle(id) { it.copy(size = MIC) }
    }

    /** Once, for a Simple home screen made before they could: its photos as big as they have room for. */
    private fun fillPhotos(context: Context) {
        if (prefs(context).getBoolean("filled", false)) return
        prefs(context).edit().putBoolean("filled", true).apply()
        Store.update { l ->
            val dials = l.panelWidgets.filterValues { it == Panels.DIAL }.keys
            l.copy(dialPhoto = l.dialPhoto + dials.associateWith { Dial.FILL })
        }
    }

    /** The Simple home screen as it comes, with the same people; Undo has it back as it was. */
    fun again(context: Context) {
        if (!on) {
            use(context)
            return
        }
        val was = Store.layout
        val made = build(context)
        Store.swap(made)
        applyLook()
        Voice.simple(context)
        fillPage()
        KueCard.offerUndo("Simple, as it comes", was)
    }

    private fun build(context: Context): Layout {
        // Anyone already chosen for quick dial comes too.
        val old =
            if (on) Store.layout else Phone.profiles.firstOrNull { it.name == NAME }?.let { Layout.fromJson(it.layout) }
        val people =
            (old?.dial.orEmpty() + old?.dials?.values?.flatten().orEmpty()).ifEmpty { Store.layout.dial }.distinct()

        var l =
            Layout(
                home = emptyList(),
                dock = emptyList(),
                pageCount = 1,
                gridded = false,
                panels = emptyList(),
                covers = Store.layout.covers,
            )
        for (k in TOP) l = l.addPanelWidget(k, 0)
        l = l.addPanelWidget(Panels.DIAL, 0)
        val dial = l.panelWidgets.keys.min()
        for (k in DOCK) l = l.addPanelWidget(k, Layout.DOCK_PAGE).let { it.intoDock(it.panelWidgets.keys.min()) }
        l =
            l.copy(
                widgets =
                    l.widgets.map {
                        if (it.page == Layout.DOCK_PAGE) it.copy(widthPct = 33, heightDp = DOCK_DP) else it
                    }
            )
        // Room for the dial between the top and the dock, to start with; [fillPage] then takes it to the page's foot.
        val screen = context.resources.configuration.screenHeightDp
        l =
            l.copy(
                widgets =
                    l.widgets.map {
                        if (it.widgetId == dial) it.copy(heightDp = (screen - TOP_DP - 280).coerceIn(260, 900)) else it
                    }
            )
        return l.withDial(dial, people)
            .copy(
                dialAcross = mapOf(dial to across(people.size.takeIf { it > 0 } ?: Contacts.starred(context, 20).size)),
                dialPhoto = mapOf(dial to Dial.FILL),
            )
            .inPlace()
            .bigVoice()
    }

    /** How many across, for about three rows of photos as big as will go. */
    fun across(people: Int): Int = ((people + 2) / 3).coerceIn(2, 5)

    /** The clock across half the top, the battery and Settings a quarter each, quick dial under them. */
    private fun Layout.inPlace(cols: Int = COLS): Layout =
        copy(
            widgets =
                widgets
                    .map { w ->
                        val at = TOP.indexOf(panelWidgets[w.widgetId])
                        when {
                            w.page != 0 -> w
                            at >= 0 ->
                                w.onRows()
                                    .copy(
                                        heightDp = TOP_DP,
                                        widthPct = if (at == 0) 50 else 25,
                                        row = 0,
                                        col = if (at == 0) 0 else cols * (at + 1) / 4,
                                    )
                            else -> w.copy(row = -1, col = -1)
                        }
                    }
                    .sortedBy { w -> TOP.indexOf(panelWidgets[w.widgetId]).let { if (it < 0) TOP.size else it } }
        )

    private val TOP = listOf(Panels.TIME, Panels.BATTERY, Panels.SETTINGS)
    private val DOCK = listOf("fn_phone", Voice.KEY, "fn_messages")
    private const val COLS = 4
    private const val TOP_DP = 116
    private const val DOCK_DP = 64
    /** How big the Voice button's microphone is, out of a hundred for an icon's usual size. */
    private const val MIC = 160

    /** Quick dial taken down to the foot of its page once the page has been laid out. */
    private fun fillPage(tries: Int = 0) {
        Handler(Looper.getMainLooper())
            .postDelayed(
                {
                    val id = dialId()
                    val g = Store.grid
                    // Once the page has its own columns, each to its place in them.
                    if (g != null && g.cols == COLS) Store.update { l -> l.inPlace(g.cols) }
                    val waits = id == 0 || g == null || g.cols != COLS && tries < 4 || !Dial.toFoot(id)
                    if (waits && tries < 8) fillPage(tries + 1)
                },
                400,
            )
    }

    private fun applyLook() {
        Phone.chooseColumns(COLS)
        Phone.chooseRows(7)
        Phone.chooseDockColumns(4)
        Phone.chooseDockRows(1)
        Phone.chooseDockStyle(0)
        Phone.chooseDockNames(true)
        Phone.chooseBoxGap(4)
        Phone.pullSides(0f)
        Phone.keepSides()
        Phone.chooseLabels(true)
        Phone.choosePageDots(false)
        Phone.chooseOnePage(null)
        Phone.chooseHomeSearchBar(false)
        Phone.chooseBackground(2)
        Phone.chooseIconStep(4)
        Phone.sizeDockIcons(100)
        Phone.chooseLayoutLocked(true)
        KueSettings.chooseTextStep(3)
    }
}
