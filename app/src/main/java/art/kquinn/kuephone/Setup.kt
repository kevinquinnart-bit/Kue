// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.surface
import kotlinx.coroutines.delay

/**
 * Setting up KuePhone: Hello, then one full page at a time, each with one thing to choose or allow, Continue to go on
 * and "Skip the rest" to finish early; Back goes a page back. It starts by itself the first time KuePhone is put on a
 * phone, and from Settings › KuePhone › Set up again at any time. Nothing in it is needed: every choice is also in
 * Settings.
 */
object Setup {
    var showing by mutableStateOf(false)
        private set

    private var step by mutableIntStateOf(0)

    private val STEPS = listOf("hello", "home", "look", "allow", "done")

    /** The Simple home screen needs only its home screen, its people and done. */
    private val SIMPLE_STEPS = listOf("hello", "home", "look", "people", "done")

    private fun steps(): List<String> = if (SimpleLayout.on) SIMPLE_STEPS else STEPS

    private val HELLOS = listOf("Hello", "Dia duit", "Bonjour", "Hola", "Ciao", "Hallo", "Olá", "Hej")

    private const val CLOUD = "M7 18h10.5a4 4 0 0 0 .4-8A6 6 0 0 0 6.3 11.2 3.4 3.4 0 0 0 7 18z"
    private const val HEART = "M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.4 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z"

    fun start() {
        step = 0
        Nav.settings = false
        Nav.sheet = null
        Nav.drawer = false
        showing = true
    }

    internal fun shut() {
        showing = false
        step = 0
    }

    private fun finish(context: Context) {
        context.getSharedPreferences("setup", Context.MODE_PRIVATE).edit().putBoolean("done", true).apply()
        showing = false
    }

    /**
     * Whether setup should start by itself: KuePhone newly put on this phone (not updated) and setup not finished yet.
     * A KuePhone that was already on the phone before setup existed never starts it by itself.
     */
    fun firstRun(context: Context): Boolean {
        val p = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
        if (p.getBoolean("done", false)) return false
        val info =
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return false
        val fresh = info.firstInstallTime == info.lastUpdateTime
        if (!fresh) p.edit().putBoolean("done", true).apply()
        return fresh
    }

    @Composable
    fun Show() =
        KueMotion.Rise(showing, {}, Modifier.fillMaxSize(), pulls = false) {
            val context = LocalContext.current
            BackHandler(enabled = showing && Nav.sheet == null) { if (step > 0) step-- }
            Box(
                Modifier.fillMaxSize()
                    .background(K.Page)
                    // Touches stay in setup, never reaching the home screen under it.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Column(Modifier.fillMaxSize().systemBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (step > 0) IconButton(KueSettings.Icons.BACK, "Back") { step-- }
                        else Spacer(Modifier.size(KueSettings.TITLE_ROW))
                        // A dot for each page, the one showing drawn out (174).
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                            if (step in 1 until steps().size - 1)
                                for (i in 1 until steps().size - 1) {
                                    val wide by
                                        animateDpAsState(
                                            if (i == step) 16.dp else 6.dp,
                                            tween(KueMotion.FOLD),
                                            label = "dot",
                                        )
                                    Box(
                                        Modifier.padding(horizontal = 4.dp)
                                            .size(wide, 6.dp)
                                            .clip(CircleShape)
                                            .background(if (i == step) K.Accent else K.Soft.copy(alpha = 0.5f))
                                    )
                                }
                        }
                        Spacer(Modifier.size(KueSettings.TITLE_ROW))
                    }
                    KueMotion.Side(step, steps().indices.toList(), Modifier.weight(1f)) { s ->
                        Page(steps()[s.coerceAtMost(steps().size - 1)], context)
                    }
                }
            }
        }

    /** One page: its picture, title and words, what to choose, then Continue. */
    @Composable
    private fun Page(id: String, context: Context) {
        val last = id == "done"
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (id == "hello") Arrangement.Center else Arrangement.Top,
            ) {
                if (id == "hello") Hello() else Body(id, context)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        when (id) {
                            "hello" -> "Get started"
                            "done" -> "Start using KuePhone"
                            else -> "Continue"
                        },
                        main = true,
                    ) {
                        if (last) finish(context) else step++
                    }
                }
                if (id != "hello" && !last) {
                    Text(
                        "Skip the rest",
                        color = K.Soft,
                        fontSize = 13.sp,
                        fontFamily = K.Poppins,
                        modifier =
                            Modifier.clip(CircleShape)
                                .clickable { step = steps().size - 1 }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                } else Spacer(Modifier.height(40.dp))
            }
        }
    }

    /** "Hello" in turn in other languages. */
    @Composable
    private fun Hello() {
        var i by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            if (!Phone.reduceMotion)
                while (true) {
                    delay(2200)
                    i = (i + 1) % HELLOS.size
                }
        }
        Crossfade(targetState = i, animationSpec = tween(KueMotion.BLEND), label = "hello") { n ->
            Text(
                HELLOS[n],
                color = K.Ink,
                fontSize = 56.sp,
                fontFamily = K.Poppins,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        Words("Welcome to KuePhone", 17, K.KueBlue, centre = true)
    }

    @Composable
    private fun Body(id: String, context: Context) {
        // Read again each time KuePhone comes back from Android's own pages and questions.
        val r = Nav.resumes
        fun has(p: String) = r >= 0 && context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        val look = K.look
        when (id) {
            "home" -> {
                Top(
                    KueSettings.Icons.HUB,
                    "Make KuePhone your home screen",
                    "Then the Home button always brings you here.",
                )
                Choose { Allow("KuePhone is my home screen", "", Nav.isHome) { Host.chooseHome() } }
            }
            "look" -> {
                Top(
                    KueSettings.Icons.LOOK,
                    "Choose your home screen",
                    if (SimpleLayout.on) "A clock, big photos to ring, and Phone, Voice and Messages."
                    else "You can change it any time in Settings.",
                )
                Choose {
                    KueSettings.Choices("Style", IPhoneLayout.STYLES, IPhoneLayout.style(), look) {
                        IPhoneLayout.chooseStyle(context, it)
                    }
                    // Simple sets its own big text and look.
                    if (!SimpleLayout.on) {
                        KueSettings.Choices("Theme", listOf("Dark", "Light", "Same as the phone"), Phone.theme, look) {
                            Phone.chooseTheme(it)
                            Host.applyWindow()
                        }
                        KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                    }
                }
            }
            "people",
            "allow" -> {
                val simple = id == "people"
                if (simple) Top(PhoneIcons.CONTACT, "Calls, voice and clock", "Switch each one on.")
                else Top(KueSettings.Icons.PRIVACY, "What KuePhone may use", "Switch on what you want.")
                val contacts = has(Manifest.permission.READ_CONTACTS)
                Choose {
                    Allow("Contacts", if (simple) "" else "People in search and quick dial", contacts) {
                        Host.askContacts()
                    }
                    Allow(
                        "Calls",
                        if (simple) "" else "Quick dial rings with one tap",
                        has(Manifest.permission.CALL_PHONE),
                    ) {
                        Host.ask(Manifest.permission.CALL_PHONE)
                    }
                    if (simple) {
                        Allow("Voice", "Say who to call", has(Manifest.permission.RECORD_AUDIO)) {
                            Host.ask(Manifest.permission.RECORD_AUDIO)
                        }
                        Allow(
                            "Big clock when charging",
                            "Choose KuePhone clock",
                            r >= 0 && Screensaver.chosen(context) == true,
                        ) {
                            Screensaver.phoneSettings(context)
                        }
                    }
                    if (simple && !BuildConfig.STORE)
                        Allow("Texts", "Read and answer them here", has(Manifest.permission.READ_SMS)) {
                            Host.ask(Manifest.permission.READ_SMS)
                        }
                    if (contacts)
                        KueSettings.Go("Quick dial people", "", look) { Nav.sheet = Sheet.DialEdit(Dial.mainId()) }
                    if (!simple) {
                        Allow("Calendar", "Your diary on the home screen", has(Manifest.permission.READ_CALENDAR)) {
                            Host.askCalendar()
                        }
                        Allow(
                            "Rough location",
                            "Weather where you are",
                            has(Manifest.permission.ACCESS_COARSE_LOCATION),
                        ) {
                            Host.ask(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        Allow(
                            "Notification dots",
                            "On Android's page, switch KuePhone on",
                            r >= 0 && Dots.allowed(context),
                        ) {
                            Dots.ask(context)
                        }
                        Allow(
                            "Update notices",
                            "",
                            Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS),
                        ) {
                            Host.askNotices()
                        }
                        val health by
                            produceState(false, r) {
                                value = runCatching { Health.allowed(context) }.getOrDefault(false)
                            }
                        Allow("Steps and health", "From Health Connect", health) { Host.askSteps() }
                    }
                }
            }
            "done" -> {
                Top(KueSettings.Icons.TICK, "You're all set", "A few things worth knowing:")
                for (tip in
                    if (SimpleLayout.on)
                        listOf(
                            "Tap a photo to ring that person.",
                            "Hold a photo to choose how they are called, or take them off.",
                            "Nothing on the home screen moves by accident: it is locked.",
                            "To change anything, swipe up, then Settings.",
                        )
                    else
                        listOf(
                            "Swipe up for all your apps.",
                            "Hold an empty space to add things or change rows and sizes.",
                            "Hold an app or folder to move it, or to change it.",
                            "Pinch in to see all your pages.",
                            "Run this again from Settings › KuePhone › Set up again.",
                        )) Words(
                    tip,
                    15,
                    K.Ink,
                    centre = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
        }
    }

    /** The page's picture in a Kue circle, its title and what it is for. */
    @Composable
    private fun Top(icon: String, title: String, words: String) {
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(K.KueBlue.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 32.dp, K.KueBlue, 1.8f)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            color = K.Ink,
            fontSize = 24.sp,
            fontFamily = K.Poppins,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 30.sp,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Words(words, 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
    }

    /** Something to allow, as a switch; tapping it asks Android. Once on, it stays on here. */
    @Composable
    private fun Allow(label: String, why: String, allowed: Boolean, onClick: () -> Unit) =
        KueSettings.Toggle(label, why, allowed, K.look) { if (!allowed) onClick() }

    /** The page's choices, one under another in one box. */
    @Composable
    private fun Choose(content: @Composable () -> Unit) =
        KueSettings.Rows(
            K.look,
            Modifier.fillMaxWidth().surface(K.look).padding(horizontal = 14.dp, vertical = 4.dp),
            content,
        )
}
