package art.kquinn.kuesounds

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * How KueSounds plays and looks, chosen in Settings (Kevin, 25 November 2026: everything CloudPlayer's settings do, as
 * the least KueSounds should have). Kept on this phone.
 */
object PlayPrefs {
    private lateinit var app: Context
    private fun prefs() = app.getSharedPreferences("play", Context.MODE_PRIVATE)

    /** Goes up by one on every change, so screens and the player see it. */
    var changes by mutableIntStateOf(0)
        private set

    /** What the player does on a change (audio focus, the leveller): set by [PlaybackService]. */
    var onChange: (() -> Unit)? = null

    /**
     * The person's own Discogs key (a personal access token, free from discogs.com › Settings › Developers). Discogs
     * answered 401, "sign in first", to KueSounds with none (Kevin's report, 2 December 2026).
     */
    var discogsToken: String
        get() = if (::app.isInitialized) prefs().getString("discogsToken", "").orEmpty() else ""
        set(v) { prefs().edit().putString("discogsToken", v.trim()).apply(); Covers.discogsNeedsKey = false }

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
        FineVolume.gain = FineVolume.gainFor(fineVolume)
    }

    private fun flag(key: String, default: Boolean): Boolean = if (::app.isInitialized) prefs().getBoolean(key, default) else default
    private fun number(key: String, default: Int): Int = if (::app.isInitialized) prefs().getInt(key, default) else default

    private fun set(key: String, value: Any) {
        if (!::app.isInitialized) return
        prefs().edit().apply {
            when (value) {
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is String -> putString(key, value)
            }
        }.apply()
        changes++
        onChange?.invoke()
    }

    // ---- Playing ----

    /** Songs from the Drive play over mobile data. Off: on mobile data only songs saved on the phone play. */
    var mobileData: Boolean
        get() = flag("mobileData", true)
        set(v) = set("mobileData", v)

    /** Long songs (mixes, live sets, audiobooks) carry on where they were left. */
    var keepPlace: Boolean
        get() = flag("keepPlace", true)
        set(v) = set("keepPlace", v)

    /** How long a song must be for its place to be kept, in minutes. */
    var keepPlaceMinutes: Int
        get() = number("keepPlaceMinutes", 10)
        set(v) = set("keepPlaceMinutes", v)

    /** Shuffle stays on (or off) from one time to the next. */
    /** Karaoke: the song's words move up over its cover as it plays (Kevin, 26 November 2026). */
    var lyricsOnCover: Boolean
        get() = flag("lyricsOnCover", false)
        set(v) = set("lyricsOnCover", v)

    /** Start listening has been tapped on the welcome screen: from then on KueSounds opens on Home, signed in or not. */
    var welcomed: Boolean
        get() = flag("welcomed", false)
        set(v) = set("welcomed", v)

    /**
     * Fix files by itself (Kevin, 29 November 2026: "disable auto fix in settings"): on, what KueSounds finds is written
     * into the files after each look for new music, and the AI's sure answers straight away. Off, nothing is written
     * until he chooses it (Check by hand, the AI's answers).
     */
    var autoFix: Boolean
        // Off until turned on (Kevin, 1 December 2026: "default off").
        get() = flag("autoFix", false)
        set(v) = set("autoFix", v)

    /**
     * Use mobile data for fixing files, matching by sound and looking for singles (Kevin, 1 December 2026: "make the
     * data use toggle on able"). Off: those wait for Wi-Fi, as fixing a song moves the whole of it down and back up.
     */
    var fixOnMobile: Boolean
        get() = flag("fixOnMobile", false)
        set(v) = set("fixOnMobile", v)

    /** Wi-Fi, or mobile data when Use mobile data is on: the heavy fixing work may go ahead. */
    fun mayUseData(context: android.content.Context): Boolean = fixOnMobile || Net.unmetered(context)

    var rememberShuffle: Boolean
        get() = flag("rememberShuffle", false)
        set(v) = set("rememberShuffle", v)

    /** Whether shuffle was on when last changed, for [rememberShuffle]. */
    var lastShuffle: Boolean
        get() = flag("lastShuffle", false)
        set(v) { if (::app.isInitialized) prefs().edit().putBoolean("lastShuffle", v).apply() }

    /** Pause or go quieter when another app plays sound or a call comes. Off: KueSounds keeps playing. */
    var audioFocus: Boolean
        get() = flag("audioFocus", true)
        set(v) = set("audioFocus", v)

    /** Starts playing when headphones are plugged in. */
    var headsetPlay: Boolean
        get() = flag("headsetPlay", false)
        set(v) = set("headsetPlay", v)

    /** Starts playing when Bluetooth headphones, a speaker or the car connect. */
    var bluetoothPlay: Boolean
        get() = flag("bluetoothPlay", false)
        set(v) = set("bluetoothPlay", v)

    /** Evens out loudness from song to song (and within a quiet start), so the volume needn't be touched. */
    var evenLoudness: Boolean
        get() = flag("evenLoudness", false)
        set(v) = set("evenLoudness", v)

    /** How much of the songs played lately is kept to play again with no downloading, in megabytes. */
    var cacheMb: Int
        get() = number("cacheMb", 500)
        set(v) = set("cacheMb", v)

    /** Seconds a podcast or book goes back when played again after a pause of half a minute or more (0: none). */
    var rewindSec: Int
        get() = number("rewindSec", 10)
        set(v) = set("rewindSec", v)

    /**
     * Crossfade (the spec's feature list, 8 December 2026): seconds over which one song fades out as the next fades in
     * (0: off, songs play one into the next with no gap).
     */
    var crossfadeSec: Int
        get() = number("crossfadeSec", 0)
        set(v) = set("crossfadeSec", v)

    /**
     * 3D sound (the spec's "surround, binaural and 3D sound", 8 December 2026): on phones that have spatial audio, the
     * sound is placed around the head in headphones. On unless turned off; the phone's own setting must be on too.
     */
    var spatial: Boolean
        get() = flag("spatial", true)
        set(v) = set("spatial", v)

    /**
     * Volume inside KueSounds, 5 to 100 (Kevin, 9 December 2026: "level 1 is too loud and 0 is silent"). Below 100 the
     * sound is turned down before it reaches the phone, so it can go quieter than the phone's lowest step.
     */
    var fineVolume: Int
        get() = number("fineVolume", 100).coerceIn(FineVolume.LEAST, 100)
        set(v) {
            val n = v.coerceIn(FineVolume.LEAST, 100)
            FineVolume.gain = FineVolume.gainFor(n)
            set("fineVolume", n)
        }

    /** Crossfade between two songs of the same album too (off: an album plays straight through, as made). */
    var crossfadeAlbum: Boolean
        get() = flag("crossfadeAlbum", false)
        set(v) = set("crossfadeAlbum", v)

    /** How long the sleep timer takes to fade the sound away at its end, in seconds. */
    var sleepFadeSec: Int
        get() = number("sleepFadeSec", 30)
        set(v) = set("sleepFadeSec", v)

    /** Your own sleep timer length in minutes, added to the timer's steps (0: none). */
    var ownSleepMin: Int
        get() = number("ownSleepMin", 0)
        set(v) = set("ownSleepMin", v)

    /**
     * How songs saved to the phone are kept (Kevin, 26 November 2026: "ultra minimal storage"): 0 the file as it is,
     * 1 small (96 kbps, about a third of a usual MP3), 2 smallest (48 kbps, about a sixth; fine on headphones on the move).
     */
    var saveSize: Int
        get() = number("saveSize", 0)
        set(v) = set("saveSize", v)

    /**
     * Light downloads (Kevin, 30 November 2026: "an option to download light without album artwork if user wants,
     * otherwise default to full file download"): off, so downloads are the whole file as it is.
     */
    var lightSaves: Boolean
        get() = flag("lightSaves", false)
        set(v) = set("lightSaves", v)

    /** The most room saved songs may take, in megabytes; 0 for no limit. */
    var saveLimitMb: Int
        get() = number("saveLimitMb", 0)
        set(v) = set("saveLimitMb", v)

    // ---- Look ----

    /** A black background in place of the dark blue (saves battery on phones with OLED screens). */
    var black: Boolean
        get() = flag("black", false)
        set(v) = set("black", v)

    /** Lock to portrait: KueSounds stays upright when the phone is turned (Kevin's name for it, 5 December 2026). */
    /** Text on screen can be held to select and copy (Kevin, 6 December 2026: on in every Kue app until it is finished). */
    /** Now Playing's ⋮ as a sheet from the bottom instead of a drop-down on the right (Kevin comparing both, 7 December 2026). */
    var playerMenuSheet: Boolean
        get() = flag("playerMenuSheet", false)
        set(v) = set("playerMenuSheet", v)

    var textGrab: Boolean
        get() = flag("textGrab", true)
        set(v) = set("textGrab", v)

    var portraitLock: Boolean
        get() = flag("portraitLock", false)
        set(v) = set("portraitLock", v)

    /**
     * The glass look (Kevin, 5 December 2026: "Add in glass effect"), as KueTV has it: 0 off, 1 soft, 2 strong.
     * See-through boxes on a soft glow of the yellow from the top left of the page.
     */
    var glass: Int
        get() = number("glass", 0).coerceIn(0, 2)
        set(v) = set("glass", v.coerceIn(0, 2))

    /** Large covers across the screen: 0 lets the screen's width decide. */
    var coverColumns: Int
        get() = number("coverColumns", 0)
        set(v) = set("coverColumns", v)

    /** The part of the music KueSounds opens on. */
    var startPart: String
        get() = if (::app.isInitialized) prefs().getString("startPart", null) ?: musicOrder().first().name else Tab.PLAYLISTS.name
        set(v) = set("startPart", v)

    /** The order of Music's parts: his own when he has moved them, else [musicViews]; parts added later go on the end. */
    fun musicOrder(): List<Tab> {
        val saved = if (::app.isInitialized) prefs().getString("musicOrder", "").orEmpty() else ""
        val got = saved.split(',').mapNotNull { n -> Tab.entries.firstOrNull { it.name == n } }.filter { it in musicViews }.distinct()
        return got + musicViews.filter { it !in got }
    }

    fun setMusicOrder(order: List<Tab>) = set("musicOrder", order.joinToString(",") { it.name })

    /** The parts of the music left off the row (Kevin's choice). */
    var hiddenParts: Set<String>
        get() = if (::app.isInitialized) prefs().getStringSet("hiddenParts", emptySet()).orEmpty() else emptySet()
        set(v) {
            if (!::app.isInitialized) return
            prefs().edit().putStringSet("hiddenParts", v).apply()
            changes++
        }

    // ---- Where long songs got to ----

    fun place(id: String): Long = if (::app.isInitialized) app.getSharedPreferences("places", Context.MODE_PRIVATE).getLong(id, 0L) else 0L

    fun keepPlaceOf(id: String, ms: Long) {
        if (!::app.isInitialized) return
        app.getSharedPreferences("places", Context.MODE_PRIVATE).edit().apply { if (ms > 0) putLong(id, ms) else remove(id) }.apply()
    }
}

/** The phone's own battery rules for KueSounds (Kevin, 26 November 2026: finding music must carry on in the background). */
object KueApp {
    /** Whether the phone lets KueSounds keep working with the screen off, rather than putting it to sleep. */
    fun mayRunLocked(context: Context): Boolean =
        context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Asks the phone, with its own question, to let KueSounds keep working in the background. */
    fun askToRunLocked(context: Context) {
        val ask = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + context.packageName))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(ask) }.onFailure {
            runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** Asked once, the first time a long job starts, so it isn't stopped when the phone is locked. */
    fun askOnce(context: Context) {
        val prefs = context.getSharedPreferences("play", Context.MODE_PRIVATE)
        if (mayRunLocked(context) || prefs.getBoolean("askedBattery", false)) return
        prefs.edit().putBoolean("askedBattery", true).apply()
        askToRunLocked(context)
    }
}
