# v2026.12.31
import re

name = 'KueDiary'
parts = ['calendar', 'lock', 'speech', 'reading', 'camera', 'place', 'people']
plist = {
    'NSMicrophoneUsageDescription': 'To write down what you say, when you tap the microphone.',
    'NSSpeechRecognitionUsageDescription': 'To turn what you say into words on the page.',
    'NSCalendarsUsageDescription': "To put your diary among your phone's calendars, and to bring in what is already in them.",
    'NSCalendarsFullAccessUsageDescription': "To put your diary among your phone's calendars, and to bring in what is already in them.",
    'NSCameraUsageDescription': 'To photograph a letter or a ticket and read the entry in it. The photo is not kept.',
    # A town typed in is looked up on Apple's map, and the one contact picked is all that is handed over: neither asks.
    'NSLocationWhenInUseUsageDescription': None,
    'NSContactsUsageDescription': None,
    'CFBundleDocumentTypes': [{'CFBundleTypeName': 'Calendar', 'LSHandlerRank': 'Alternate', 'LSItemContentTypes': ['com.apple.ical.ics']}],
    'LSSupportsOpeningDocumentsInPlace': True,
}
background = [
    'Host.leaving += { art.kquinn.kuediary.Notices.schedule() }',
    # Once KueDiary may tell of things itself, the copy among the iPhone's calendars tells of none.
    'kue.base.Notices.welcomed += { art.kquinn.kuediary.Notices.schedule(); art.kquinn.kuediary.Diary.mirrorNow() }',
]
edits = {
    # The iPhone shows the notices itself, with KueDiary open or closed, so all that are to come are handed to it.
    'Notices.kt': [
        without('exact', 'openExactSetting', 'alarm', 'show'),
        instead('schedule', '''    /**
     * Every notice to come handed to the iPhone, afresh each time the diary changes, as KueDiary opens and as it is
     * left. An iPhone keeps 64 at most, so it is the soonest 60.
     */
    fun schedule(now: Long = System.currentTimeMillis()) {
        if (!::app.isInitialized) return
        app.getSystemService(NotificationManager::class.java)?.let { channels(it) }
        // What was put off to a time gone by has been told.
        val left = later().filter { (it.substringBefore('|').toLongOrNull() ?: 0L) > now }.toSet()
        if (left != later()) prefs().edit().putStringSet("later", left).apply()
        val to = now + 45 * DAY
        val next = (plan(Diary.live, now, to, wants()) + putOff(now, to)).sortedBy { it.at }.take(60)
        kue.base.Notices.unplan("diary") {
            for (n in next)
                runCatching { kue.base.Notices.plan("diary|" + n.at + "|" + n.key, n.at, notice(n)) }
                    .onFailure { Report.note("notice couldn't be planned: " + it.message) }
        }
    }
'''),
        instead('started', '''    fun started() = schedule()
'''),
        ('    private fun act(what: String, key: String) =\n', '    private fun act(what: String, key: String, at: Long) =\n'),
        ('.putExtra("told", System.currentTimeMillis()),', '.putExtra("told", at),'),
        (re.compile(r'act\("(\w+)", n\.key\)'), r'act("\1", n.key, n.at)'),
        ('    private fun notice(n: Notice) {\n        val manager = app.getSystemService(NotificationManager::class.java) ?: return\n        channels(manager)\n',
         '    private fun notice(n: Notice): android.app.Notification {\n'),
        ('page(if (e == null) "day:" + LocalDate.now() else "edit:" + e.uid)',
         'page(if (e == null) "day:" + java.time.Instant.ofEpochMilli(n.at).atZone(ZoneId.systemDefault()).toLocalDate() else "edit:" + e.uid)'),
        ('        manager.notify(n.key.hashCode(), b.build())\n', '        return b.build()\n'),
        ('            "due" -> Notices.show()\n', ''),
        ('                else Notices.show()\n', '                else Notices.schedule()\n'),
        *drop('android.app.AlarmManager', 'android.os.Build', 'android.provider.Settings'),
    ],
    'WaysPage.kt': [
        (re.compile(r'        if \(!Notices\.exact\(context\)\) \{\n.*?\n        \}\n', re.S), ''),
    ],
    # An iPhone asks for notices once, so it is the first time there is something in the diary to remind of.
    'Ui.kt': [
        ('''        LaunchedEffect(Unit) {
            if (Reopen.mayAsk(noticeContext)) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
''', '''        val reminds = Diary.events.values.any { !it.deleted && (it.task || it.reminders.isNotEmpty()) }
        LaunchedEffect(reminds) {
            if (reminds && !Notices.allowed(noticeContext)) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
'''),
        ('                if (ok) Reopen.catchUp(noticeContext)\n', ''),
    ],
    'Edit.kt': [
        (re.compile(r'        val pick =\n            rememberLauncherForActivityResult\(ActivityResultContracts\.StartActivityForResult\(\)\) \{ got ->\n                val uri = got\.data.*?\n            \}\n', re.S),
         '''        val pick = {
            kue.parts.PhoneBook.pickEmail { name, address ->
                onChange(e.copy(guests = (e.guests + if (name.isEmpty() || name == address) address else "$name <$address>").distinct()))
            }
        }
'''),
        (re.compile(r'                    runCatching \{\n                        pick\.launch\(\n.*?There\'s no contacts app here" \}\n', re.S), '                    pick()\n'),
        *drop('android.provider.ContactsContract'),
    ],
    'SettingsPage.kt': [
        # An iPhone has no choice of calendar app to make.
        (re.compile(r'\n *// KueDiary as the phone.s calendar app\..*?(?=\n *KueSettings\.Section\(\n *"Phone calendar")', re.S), ''),
        ('            KueSettings.Place("app", "KueDiary", "Your calendar app", "Make KueDiary the calendar"),\n', ''),
        ('"KuePhone and other calendar apps can show your diary."', '"The Calendar app, its widgets and KuePhone can show your diary."'),
        ('KueSettings.Fact("Show the diary on the home screen", "On", look)', 'KueSettings.Fact("Show the diary in Calendar", "On", look)'),
        ('"Phone calendar", "Show the diary on the home screen"', '"Phone calendar", "Show the diary in Calendar"'),
        ('                                "Show the diary on the home screen",\n', '                                "Show the diary in Calendar",\n'),
        (re.compile(r'\n *KueSettings\.Note\(\n *"Seeing things twice in KuePhone\?.*?\n *look,\n *\)', re.S), ''),
        ("Android's own switch for all of them.", "The iPhone's own switch for all of them."),
        # The copy among the iPhone's calendars goes where they do.
        ('"Your diary and journal stay on this phone and go only where you save a backup. On this day',
         '"Your diary and journal stay on this phone and go only where you save a backup. Shared with other apps, the diary is in your phone\'s calendars too, and iCloud keeps those with your account if you use it. On this day'),
        ('                    "Your diary stays on this phone",\n',
         '                    if (Ways.share && calendarOk) "On this phone and in your calendars" else "Your diary stays on this phone",\n'),
    ],
    'Spoken.kt': [
        ('if (e <= start && b.half == null', 'if (e <= start!! && b.half == null'),
    ],
    'Pages.kt': [
        ("so your home screen shows it.", "so the Calendar app and its widgets show it."),
        ('Already have a diary in Google, Samsung, Outlook or iCloud?', 'Already have a diary in Google, Outlook or iCloud?'),
        (' +\n                                                ". In KuePhone, switch those calendars off so nothing shows twice."', ''),
    ],
    'Voice.kt': [
        ("Your phone's speech service needs the microphone: allow it in the phone's settings", "KueDiary needs the microphone and Speech Recognition: allow them in the iPhone's Settings"),
    ],
}
