# v2027.01.01
name = 'KuePhone'
page = 0xFF0B1020
parts = ['health', 'calendar', 'place', 'speech', 'microphone', 'senses', 'photos', 'lock', 'people', 'phone']
skip = ['Apps', 'Contacts', 'Dots', 'Gone', 'IconLook', 'InCall', 'Messages', 'Screensaver', 'Sim', 'Spam', 'Texts',
        'Widgets', 'KueUpdate', 'Adb', 'CallEar', 'CallTape', 'Ear', 'TapePlayer']
queries = ['mobilenotes', 'x-apple-reminderkit', 'shareddocuments', 'shoebox', 'clock-alarm', 'weather',
           'videos', 'ibooks', 'whatsapp', 'fb-messenger', 'tg', 'sgnl', 'fb', 'instagram', 'twitter', 'tiktok',
           'snapchat', 'linkedin', 'youtube', 'spotify', 'nflx', 'aiv', 'waze', 'googlegmail', 'googlechrome',
           'googledrive', 'ms-outlook', 'msteams', 'zoomus', 'uber', 'com.amazon.mobile.shopping', 'ebay', 'paypal',
           'googlephotos']
plist = {
    'NSContactsUsageDescription': 'To find the people you ring and text. Nothing is copied or sent anywhere.',
    'NSMicrophoneUsageDescription': 'To hear who you want to ring.',
    'NSSpeechRecognitionUsageDescription': 'To turn what you say into words.',
    'NSLocationWhenInUseUsageDescription': 'For the weather where you are, and to tell your people where you are in an SOS.',
}
edits = {
    'Report.kt': [
        # An iPhone doesn't say which part of an app is asking.
        instead('by', '    fun by(): String = "-"'),
        without('OWN'),
    ],
    'Actions.kt': [
        without('pullDownQuickSettings', 'KueAccess'),
        instead('needsAccess', '    fun needsAccess(action: Int) = false'),
        instead('openAccessibility', '    fun openAccessibility(context: Context) {}'),
        instead('access', '    private fun access(global: Int, action: Int) = Ui.say("An iPhone keeps that to itself")'),
        ('    val NAMES =\n', '    /** The ones an iPhone keeps to itself. */\n    val PHONES = setOf(NOTIFICATIONS, QUICK_SETTINGS, LOCK, RECENTS, SCREENSHOT, POWER)\n\n    val NAMES =\n'),
        (re.compile(r'            NOTIFICATIONS ->\n.*?(?=            OPEN_APP ->)', re.S),
         '            NOTIFICATIONS, QUICK_SETTINGS, LOCK, RECENTS, SCREENSHOT, POWER -> access(a, a)\n'),
    ] + drop('android.accessibilityservice.AccessibilityService', 'android.view.accessibility.AccessibilityEvent'),
    'Feed.kt': [
        # An iPhone tells no app how long another was open, and lets none show another's widgets.
        ('listOf("widgets", "calendar", "todo", "notes", "frequent", "screentime", "recent", "countdowns", "battery")',
         'listOf("calendar", "todo", "notes", "frequent", "recent", "countdowns", "battery")'),
        ('            "widgets" to "Widgets",\n', ''),
        ('            "screentime" to "Screen time",\n', ''),
        ('                        "widgets" -> WidgetsCard()\n', ''),
        ('                        "screentime" -> ScreenTimeCard()\n', ''),
        without('WidgetsCard', 'ScreenTimeCard'),
    ],
    'Dialler.kt': [
        without('Recent', 'grouped', 'mayRead', 'recents', 'forget', 'looked', 'whenWas', 'Recents', 'Details', 'Choices', 'Taped',
                'phoneApps', 'DiallerActivity', 'voicemail', 'system', 'asking', 'become', 'ROLE', 'CallingApp'),
        instead('on', '    const val on = true'),
        instead('sync', '    fun sync(context: Context) {}'),
        instead('main', '    fun main(context: Context): Boolean = true'),
        instead('open', '    var showing by mutableStateOf(false)\n\n'
                '    fun open(context: Context, number: String = "", to: Int? = null) {\n'
                '        if (number.isNotEmpty()) typed = number.filter { it.isDigit() || it in "+*#," }\n'
                '        tab = to ?: if (number.isNotEmpty()) 1 else tab\n'
                '        seen++\n'
                '        showing = true\n'
                '    }\n\n'
                '    /** Over the home screen while it is open. */\n'
                '    @Composable\n'
                '    fun Show() =\n'
                '        KueMotion.Rise(showing, { showing = false }, Modifier.fillMaxSize()) {\n'
                '            BackHandler(enabled = showing) { showing = false }\n'
                '            Page { showing = false }\n'
                '        }'),
        instead('ring', '    /** Rings [number]. The iPhone asks first. */\n'
                '    fun ring(context: Context, number: String) {\n'
                '        if (number.isNotBlank()) Contacts.call(context, number.trim())\n'
                '    }'),
        instead('TABS', '    private val TABS = listOf("Contacts" to PhoneIcons.CONTACT, "Keypad" to PhoneIcons.APPS)'),
        instead('add', '    private fun add(context: Context, number: String) = kue.parts.PhoneBook.add(number)'),
        instead('Allow', '    private fun Allow(what: String, vararg p: String) {\n'
                '        Sheets.LinkRow(what, picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) }) { Host.askContacts() }\n'
                '    }'),
        instead('everyone', '    internal fun everyone(context: Context): List<Entry> =\n'
                '        kue.parts.PhoneBook.all().flatMap { p -> p.numbers.map { Entry(p.id, p.name, it, false) } }'),
        (re.compile(r'                            if \(tab < 2\) CallingApp\(\)\n'), ''),
        (re.compile(r'                                    0 -> Recents\(\)\n                                    1 -> People\(\)\n                                    2 -> Keypad\(\)\n                                    else ->.*?\n                                        \}\n', re.S),
         '                                    0 -> People()\n                                    else -> Keypad()\n'),
        ('BackHandler(enabled = tab == 2 &&', 'BackHandler(enabled = tab == 1 &&'),
        (re.compile(r'        val last by\n            produceState\("", seen\) \{.*?\n            \}\n(?=        val tone)', re.S), '        val last = ""\n'),
        ("                            '1' -> voicemail(context)\n", ''),
        ("                        '1' -> \"voicemail\"\n", ''),
    ] + drop('android.provider.CallLog', 'android.telecom.TelecomManager', 'android.app.role.RoleManager', 'androidx.activity.SystemBarStyle'),
    # An iPhone shows no app its calls, and sends no text by itself: when they last spoke, ringing back and texts for
    # later are left out. The time where a number is, and the breath before an app, are here.
    'Between.kt': [
        without('next', 'remember', 'done', 'keep', 'lines', 'lastSpoke', 'ago', 'Away', 'away', 'quiet', 'hush', 'awayWords', 'Later', 'all',
                'save', 'put', 'drop', 'intent', 'set', 'again', 'due', 'tell', 'times', 'read', 'whenIs', 'ms', 'tail', 'DAY', 'LaterReceiver'),
        ('runCatching { android.icu.util.TimeZone.getAvailableIDs(at).toList() }.getOrDefault(emptyList())', 'Countries.of(at)'),
    ],
    # An iPhone doesn't say which zones a country has.
    'Zones.kt': [
        ('runCatching { android.icu.util.TimeZone.getAvailableIDs(it).toList() }.getOrNull()', 'Countries.of(it)'),
        ('ZoneId.of(near(lat, lon, cities, within))', 'ZoneId.of(near(lat, lon, cities, within)!!)'),
    ],
    'BetweenUi.kt': [
        without('CLOCK', 'PIN', 'OnCall', 'Written', 'When', 'Top', 'InDetails', 'UnderText', 'usedToday'),
        (re.compile(r'        val used by produceState\(0L\) \{.*\n'), '        val used = 0L\n'),
    ],
    'Pins.kt': [
        without('PinActivity', 'remember'),
        (re.compile(r'        val um = context\.getSystemService\(UserManager::class\.java\)\n        val user = .*?(?=    \}\n\})', re.S), ''),
    ] + drop('android.content.pm.LauncherApps', 'android.content.pm.ShortcutInfo', 'android.os.UserManager',
             'android.appwidget.AppWidgetManager'),
    'MainActivity.kt': [
        ('class MainActivity : ComponentActivity() {', 'class MainActivity : androidx.fragment.app.FragmentActivity() {'),
        without('pendingWidget', 'pendingFor', 'askHome', 'bindWidget', 'pickContact', 'appsChanged', 'locked', 'onSaveInstanceState',
                'openHomeSettings', 'addWidget', 'configure', 'place', 'onActivityResult', 'tidyFolders'),
        instead('chooseHome', '    private fun chooseHome() {}'),
        instead('readWallpaperColour', '    private fun readWallpaperColour() {}'),
        instead('unlock', '''    private fun unlock(title: String, then: () -> Unit) {
        val by = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(by) != BiometricManager.BIOMETRIC_SUCCESS) {
            then()
            return
        }
        val heard =
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = then()
            }
        BiometricPrompt(this, mainExecutor, heard)
            .authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(by).build())
    }'''),
        ('        pendingWidget = savedInstanceState?.getInt("pendingWidget", -1) ?: -1\n        pendingFor = savedInstanceState?.getString("pendingFor")\n', ''),
        (re.compile(r'        enableEdgeToEdge\(\n.*?\n        \)\n', re.S), '        enableEdgeToEdge()\n'),
        ('        Host.addWidget = ::addWidget\n', '        Wall.init(this)\n'),
        (re.compile(r'        Host\.pickContact = \{ runCatching.*?\n'),
         '        Host.pickContact = {\n            kue.parts.PhoneBook.pick { id -> Store.update { it.copy(dial = (it.dial + id).distinct()) } }\n        }\n'),
        ('        Host.switchLauncher = ::openHomeSettings\n', ''),
        (re.compile(r'        runCatching \{\n            getSystemService\(LauncherApps::class\.java\)\.registerCallback\(.*?\n        \}\n'), ''),
        ('        runCatching { getSystemService(LauncherApps::class.java).unregisterCallback(appsChanged) }\n', ''),
        ('            tidyFolders()\n', ''),
        (re.compile(r'        // Once: a starter folder still called "Folder".*?(?=        // Once: every widget already on)', re.S), ''),
        ('import android.hardware.biometrics.BiometricManager\n', 'import androidx.biometric.BiometricManager\n'),
        ('import android.hardware.biometrics.BiometricPrompt\n', 'import androidx.biometric.BiometricPrompt\n'),
        ('if (!inFront || locked()) return', 'if (!inFront) return'),
        # Nothing is asked for that it never uses: it sends no notices here.
        without('askNotices', 'askNoticesOnce'),
        ('        askNoticesOnce()\n', ''),
        (re.compile(r'        // Settings › Notifications › Update notice:.*?\n(?=        Guard\.asker = )', re.S), ''),
        ('                        if (!locked()) {\n                            opening.unlocked()\n                            greet()\n                        }\n',
         '                        greet()\n'),
    ] + drop('android.content.pm.LauncherApps', 'android.os.UserManager', 'android.app.WallpaperManager', 'androidx.activity.SystemBarStyle',
             'android.telecom.TelecomManager', 'android.app.role.RoleManager', 'android.os.CancellationSignal'),
    'Root.kt': [
        without('askNotices'),
        instead('isDefaultHome', '/** It is always the home screen here: an iPhone keeps its own, and this one is opened from it. */\n'
                'fun isDefaultHome(context: Context): Boolean = true'),
        instead('pullDownNotifications', 'fun pullDownNotifications(context: Context) {}'),
        ('    val context = LocalContext.current\n    val px = with(LocalDensity.current) { size.roundToPx() }\n    val known = Apps.byKey[key]\n',
         '    if (Apps.drawn(key)) {\n        Apps.Picture(key, size, modifier)\n        return\n    }\n'
         '    val context = LocalContext.current\n    val px = with(LocalDensity.current) { size.roundToPx() }\n    val known = Apps.byKey[key]\n'),
        ('                Setup.Show()\n', '                Dialler.Show()\n                Setup.Show()\n'),
        ('                when (Phone.background) {\n', '                Wall.Behind()\n                when (Phone.background) {\n'),
    ],
    'SettingsPage.kt': [
        ('        var accessOn by rememberSaveable { mutableStateOf(KueAccess.enabled(context)) }\n', ''),
        ('            accessOn = KueAccess.enabled(context)\n', ''),
        ('PrivacyCentre(dotsAllowed, accessOn)', 'PrivacyCentre()'),
        ('PrivacyCentre(dotsAllowed: Boolean, accessOn: Boolean)', 'PrivacyCentre()'),
        gone('if (!Nav.isHome) Button("Make KuePhone your home screen"', 'KueSettings.Go("Phone settings"', 'KueSettings.Go("SIM card"',
             'KueSettings.Toggle("Turn with the phone"',
             'KueSettings.Toggle("Look up apps it can\'t place"', 'KueSettings.Go("Screensaver"',
             'DotsSetting(dotsAllowed)', 'row("Notification access"', 'row("Notifications", "When a new KuePhone is on"', 'row("Usage access"',
             'row("Accessibility"', 'row("Display over other apps"', 'row("Install updates"',
             'KueSettings.Toggle("Hide notification words", "Says there is one, not what it says", Phone.hideWords, look)',
             'Button("Switch to another home screen")'),
        (re.compile(r'                        if \(!accessOn\) \{\n.*?\} else KueSettings\.Fact\("Accessibility", "On", look\)\n', re.S), ''),
        (re.compile(r'                        KueSettings\.Go\("Choose a wallpaper", "", look\) \{\n.*?\n                        \}\n', re.S),
         '                        KueSettings.Go("Choose a picture", "", look) { Wall.choose(context) }\n'),
        # An iPhone's own wallpaper is the person's alone to change.
        ('"A famous painting or print each day, fetched on Wi-Fi."', '"A famous painting or print behind KuePhone\'s page each day, fetched on Wi-Fi."'),
        # Its notices on Android are calls, texts for later and a new one of it: an iPhone has none of them.
        (re.compile(r'                val allowed =\n.*?\n(?=                KueSettings\.Group\(\n                    KueSettings\.Icons\.NOTICES)', re.S), ''),
        (re.compile(r'                    "Update notice: " \+\n                        \(if \(allowed\) "on" else "off"\) \+\n.*?\n(?=                    open == "notices")', re.S),
         '                    "None sent",\n'),
        ('KueSettings.Toggle("Update notice", "", allowed, look) { Host.askNotices() }', 'KueSettings.Note("KuePhone sends no notices.", look)'),
        ('(if (Nav.isHome) "Your home screen" else "Not your home screen yet") +\n                        " · " +\n                        (Store.grid?.cols ?: Phone.columns) +', '(Store.grid?.cols ?: Phone.columns).toString() +'),
        (re.compile(r'            KueSettings\.Place\("(?:app|look|notices)", "[^"]*", (?:null|"[^"]*"), "(?:Make KuePhone your home screen|Screensaver|SIM card|Widgets|Lock the screen|Icon pack|Dot style|Notification dots|Update notice)"\),\n'), ''),
        ('KuePhone needs no sign-in. Your home screen stays on this phone.', 'KuePhone needs no sign-in. Your page stays on this phone.'),
        ('Hold an empty place on the home screen for widgets, wallpaper, pages and settings.', 'Hold an empty place for pages, rows and sizes, and settings.'),
        (', the daily picture (from two museums), app look-ups and updates. What you say to Voice goes to the phone\'s own speech service, which is Google\'s on most phones.',
         ' and the daily picture (from two museums). What you say to Voice goes to the iPhone\'s own speech service, which is Apple\'s.'),
        ('To need your fingerprint, hold the app and tap Lock.', 'To need your face, finger or passcode, hold the app and tap Lock.'),
    ],
    'Functions.kt': [
        # Nor does an iPhone let another app read messages out.
        ('Voice.KEY, Voice.READ, Sos.KEY', 'Voice.KEY, Sos.KEY'),
        (re.compile(r'            Voice\.READ to Kind\([^\n]*\n'), ''),
        # The buttons for what only the iPhone itself does.
        ('            "fn_feed" to Kind("Feed", KueSettings.Icons.VIEW_PICTURES),\n        )',
         '            "fn_feed" to Kind("Feed", KueSettings.Icons.VIEW_PICTURES),\n        )\n'
         '            .filterKeys {\n'
         '                it !in\n'
         '                    setOf("fn_notes", "fn_quick", "fn_recents", "fn_lock", "fn_shot", "fn_power", "fn_wifi", "fn_bluetooth", Sim.KEY)\n'
         '            }'),
    ],
    'Panels.kt': [
        ('CAMERA, SETTINGS, PLAYING, BATTERY)', 'CAMERA, SETTINGS, BATTERY)'),
    ],
    'Calls.kt': [
        # The other apps that ring leave nothing in an iPhone's contacts to ring by.
        instead('ways', '    fun ways(context: Context, person: Long? = null): List<Way> = emptyList()'),
        instead('ring', '    fun ring(context: Context, w: Way) {}'),
        instead('apps', '    fun apps(): List<AppEntry> = emptyList()'),
    ],
    'AppPanels.kt': [
        ('c.getString(c.getColumnIndexOrThrow("id"))', 'c.getString(c.getColumnIndexOrThrow("id")).orEmpty()'),
        ('c.getString(c.getColumnIndexOrThrow("name"))', 'c.getString(c.getColumnIndexOrThrow("name")).orEmpty()'),
    ],
    'PhoneSigns.kt': [
        (re.compile(r'        val bt = runCatching \{.*?\n(?=        return Signals)', re.S), '        val bt = false\n'),
        ('import android.bluetooth.BluetoothManager\n', ''),
    ],
    'PanelStyles.kt': [
        ('override fun onReceive(c: Context?, i: Intent?)', 'override fun onReceive(c: Context, i: Intent)'),
    ],
    'Setup.kt': [
        ('listOf("hello", "home", "look", "allow", "done")', 'listOf("hello", "look", "allow", "done")'),
        ('listOf("hello", "home", "look", "people", "done")', 'listOf("hello", "look", "people", "done")'),
        (re.compile(r'            "home" -> \{\n.*?\n            \}\n', re.S), ''),
        (re.compile(r'                    Allow\(\n                        "Calls",\n.*?\n                    \}\n', re.S), ''),
        (re.compile(r'                        Allow\(\n                            "Big clock when charging",\n.*?\n                        \}\n', re.S), ''),
        (re.compile(r'                        Allow\(\n                            "Notification dots",\n.*?\n                        \}\n', re.S), ''),
        (re.compile(r'                        Allow\(\n                            "Update notices",\n.*?\n                        \}\n', re.S), ''),
        ('"From Health Connect"', '"From Apple Health"'),
        ('Calls, voice and clock', 'Contacts and voice'),
    ],
    'Home.kt': [
        gone('OverviewAction(PhoneIcons.WIDGET, "Add widgets")', 'OverviewAction(PhoneIcons.WALLPAPER, "Change wallpaper")'),
    ],
    'PanelsSheet.kt': [
        gone('if (!allowed || !Phone.dots)'),
        ('Voice.KEY, Voice.READ, Sos.KEY', 'Voice.KEY, Sos.KEY'),
        ('        WIDGETS("Widgets"),\n', ''),
        ('listOf(Tab.APPS, Tab.WIDGETS)', 'listOf(Tab.APPS)'),
        ('                Tab.WIDGETS -> Sheets.WidgetList(null)\n', ''),
    ],
    'Voice.kt': [
        gone(re.compile(r'KueSettings\.Go\(\s*"Hold a button to talk"'), 'KueSettings.Choices("Read out new ones"', re.compile(r'if \(!dots\)\s*Sheets\.LinkRow\(')),
        ('            val dots = remember(Nav.resumes) { Dots.allowed(context) }\n', ''),
        ('"Message Mary", "Read my messages", "Help"', '"Message Mary", "Help"'),
        instead('swiped', '    private fun swiped(context: Context): Boolean = false'),
        instead('assistant', '    private fun assistant(context: Context) {}'),
    ],
    'VoiceTalk.kt': [
        ('            end("I can\'t see your messages yet. Allow notification access.")\n            unseen = true\n',
         '            done("An iPhone lets no other app read your messages. Siri can read them to you.")\n'),
    ],
    'Sheets.kt': [
        without('WidgetPicker', 'WidgetChoice', 'WidgetList'),
        ('                        Sheet.WidgetPicker -> WidgetPicker(null)\n                        is Sheet.ShutterPicker -> WidgetPicker(s.key)\n',
         '                        Sheet.WidgetPicker,\n                        is Sheet.ShutterPicker -> {}\n'),
        ('                                Dialler.Choices()\n', ''),
        gone('if (entry != null && !builtIn)'),
        ('                    KueSettings.Act(PhoneIcons.WIDGET, "Widgets") {\n                        Nav.sheet = Sheet.AddPanel(tab = PanelsSheet.Tab.WIDGETS)\n                    },\n', ''),
        gone('if (shortcuts.isEmpty() && entry != null && !Nav.isHome)', 'KueSettings.Toggle(\n                    "Show its notifications"',
             'KueSettings.Toggle(\n                    "Pop-up widget"'),
        ('                val shutter = layout.shutters[s.key]\n', ''),
        (re.compile(r'            if \(entry != null\)\n                quick \+=\n                    KueSettings\.Act\(KueSettings\.Icons\.INFO, "App info"\) \{.*?\n                    \}\n', re.S), ''),
        ('asks for your fingerprint or screen lock', 'asks for your face, finger or passcode'),
    ],
    'SheetsMore.kt': [
        ('            Actions.NAMES.forEachIndexed { a, words ->\n', '            Actions.NAMES.forEachIndexed { a, words ->\n                if (a in Actions.PHONES) return@forEachIndexed\n'),
        (re.compile(r'                        Actions\.needsAccess\(a\) && !KueAccess\.enabled\(context\) -> "Needs KuePhone on in Accessibility"\n'), ''),
        (re.compile(r'                        if \(Actions\.needsAccess\(a\) && !KueAccess\.enabled\(context\)\) \{\n.*?\n                        \}\n', re.S), ''),
    ],
}
