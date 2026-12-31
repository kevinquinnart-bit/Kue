# v2026.12.31
import re

name = 'KueTools'
parts = ['senses', 'microphone', 'reading', 'place', 'eye', 'people', 'calendar']
saved = ['Kept', 'Countdown', 'Watch']
plist = {
    'NSCameraUsageDescription': 'For the torch, the magnifier and reading codes. No picture is kept.',
    'NSLocationWhenInUseUsageDescription': 'For the compass and your speed. It stays on this iPhone.',
    'NSMicrophoneUsageDescription': 'To hear how loud it is, which note is played and which alarm chirps. Nothing is recorded or kept.',
    'NSContactsUsageDescription': 'To add a contact from a code when you ask.',
    'NSCalendarsUsageDescription': 'To put something from a code in your calendar when you ask.',
    'NSCalendarsFullAccessUsageDescription': 'To put something from a code in your calendar when you ask.',
}
# The tuner plays a note while it listens.
notices = 'When a timer is up.'
background = ['android.media.AudioRecord.sounds = true']
edits = {
    # An iPhone gives no app how light it is, nor how strong the Wi-Fi is.
    'Tools.kt': [
        (re.compile(r' *Tool\("(?:light|wifi)",.*\n'), ''),
    ],
    'Ui.kt': [
        (re.compile(r' *"(?:light|wifi)" -> \w+\.Show\(home\)\n'), ''),
    ],
    'SensePages.kt': [
        without('LightPage', 'WifiPage'),
        ('out += "Android" to Build.VERSION.RELEASE + ", security of " + Build.VERSION.SECURITY_PATCH', 'out += "iOS" to Build.VERSION.RELEASE'),
        # What an iPhone says of its battery is how full it is.
        ('.toString() + "%, " + b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10 + "°C"', '.toString() + "%"'),
        (cut('            out +=\n                "Battery says it is" to', '        }\n        runCatching {\n            val s = StatFs('), ''),
        (cut('        runCatching {\n            val cm = context.getSystemService(CameraManager::class.java)', '        val sm = context.getSystemService(SensorManager::class.java)'), ''),
        (', "Barometer" to Sensor.TYPE_PRESSURE, "Light" to Sensor.TYPE_LIGHT, "Near the ear" to Sensor.TYPE_PROXIMITY)', ')'),
        ("Buying it? Ask for *#06# on the dialler and check the number on a stolen-phone checker, and make sure the seller has signed out of their Google account.",
         "How worn the battery is: Settings, Battery, Battery Health. Buying it? Dial *#06# and check the number on a stolen-phone checker, and make sure the seller has turned off Find My and signed out of iCloud."),
    ],
    # An iPhone rings them itself, planned ahead, with KueTools open or closed.
    'Timers.kt': [
        ('        watch = k?.watch ?: Watch()\n    }\n', '        watch = k?.watch ?: Watch()\n        Ring.ready()\n    }\n'),
        without('exact', 'openExact'),
        ('    /** One alarm is kept with Android, for the soonest. */\n', '    /** Each that is going is planned with the iPhone, for the moment it is up. */\n'),
        instead('schedule', '''    fun schedule() {
        kue.base.Notices.keep(NotificationChannel("timers", "Timers", NotificationManager.IMPORTANCE_HIGH))
        kue.base.Notices.unplan("timer|") {
            for (t in all) if (t.going) kue.base.Notices.plan("timer|" + t.id, t.ends, notice(t))
        }
    }
'''),
        ('    /** Those that have ended since the last look ring. */\n', ''),
        instead('ring', '''    fun ring(now: Long = System.currentTimeMillis()) {}
'''),
        instead('notice', '''    private fun notice(t: Countdown): Notification {
        fun act(what: String) =
            PendingIntent.getBroadcast(
                app,
                (what + t.id).hashCode(),
                Intent(app, TimerReceiver::class.java).setAction(what).putExtra("id", t.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat.Builder(app, "timers")
            .setContentTitle(t.name.ifEmpty { "Timer" } + " is up")
            .setContentText(Clock.say(t.whole) + " gone.")
            .setContentIntent(page())
            .addAction(0, "Stop", act("stop"))
            .addAction(0, "1 more minute", act("more"))
            .build()
    }
'''),
    ],
    'EveryPages.kt': [
        ("                // With KueTools open it rings to the second, whatever Android's alarm is allowed.\n                if (Timers.all.any { it.going && it.ends <= now }) Timers.ring(now)\n", ''),
        (cut('            if (!Timers.exact(context)) {', '        }\n    }\n}\n\nobject StopwatchPage'),
         '            Words("With KueTools closed, a notice rings for half a minute. An iPhone on silent only buzzes.", 13, K.Soft)\n'),
        ("The scanner isn't ready yet. Try again in a minute, with the internet on.", 'KueTools needs the camera for that. Allow it in Settings, under Apps, KueTools.'),
        # No app opens an iPhone's Wi-Fi page.
        (cut('                    Button("Copy the password and open Wi-Fi", main = true) {', '                }\n            is Scanned.What.Contact ->'),
         '                    if (w.password.isNotEmpty()) Button("Copy the password", main = true) { copy(context, w.password) }\n'
         '                    Words("Then choose it in Settings, under Wi-Fi.", 13, K.Soft)\n'),
        (re.compile(r'                        go\(\n                            context,\n                            Intent\(ContactsContract\.Intents\.Insert\.ACTION\).*?\n                        \)\n', re.S),
         '                        FromCode.contact(w.name, line("TEL"), line("EMAIL"))\n'),
        (cut('                        val t = if ("BEGIN:VCALENDAR" in w.text)', '                    }\n                }\n            is Scanned.What.Words'),
         '                        FromCode.event(context, w.text, w.name)\n'),
        ('import android.provider.ContactsContract\nimport android.provider.Settings\n', ''),
    ],
}
