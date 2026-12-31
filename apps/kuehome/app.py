# v2026.12.31
import re

name = 'KueHome'
saved = ['Show', 'Light', 'Preset', 'Wake', 'Turned', 'Kept']
parts = ['bluetooth', 'microphone']
plist = {
    'NSBluetoothAlwaysUsageDescription': 'To find your lights and talk to them.',
    'NSLocalNetworkUsageDescription': 'To find your Wi-Fi lights and plugs and talk to them.',
    'NSBonjourServices': ['_wled._tcp', '_hue._tcp', '_shelly._tcp', '_http._tcp'],
    'NSMicrophoneUsageDescription': 'To hear the beat, so that your lights dance to the music. Nothing is kept.',
    # Lights and plugs answer at their own number on the home network, the plain way.
    'NSAppTransportSecurity': {'NSAllowsArbitraryLoads': True},
}
background = ['Host.leaving += { art.kquinn.kuehome.Soon.plan(kue.base.Phone.app) }']
edits = {
    # An iPhone looks a light's parts up afresh by itself.
    'Ble.kt': [
        ('runCatching { g.javaClass.getMethod("refresh").invoke(g) }', 'g.disconnect()'),
        ('Android code', 'code'),
        ("Android wouldn't start a connection", 'no connection could be started'),
    ],
    'Ui.kt': [
        ("Bluetooth lights are found through nearby devices, which Android asks you to allow first. Wi-Fi lights and plugs don't need it.",
         "Your iPhone asks you to allow Bluetooth first. Wi-Fi lights and plugs don't need it."),
        ('"Open phone settings to allow nearby devices"', '"Open Settings to allow Bluetooth"'),
        ('"Then tap Permissions › Nearby devices › Allow."', '"Then turn Bluetooth on for KueHome."'),
    ],
    # Apple lets few apps call to a whole network at once, so every address on it is asked in turn.
    'LanLink.kt': [
        ('val where = if (to != null) listOf(InetAddress.getByName(to)) else everyone()', 'val where = everyone()'),
        instead('everyone', '''    private fun everyone(): List<InetAddress> =
        NetworkInterface.getNetworkInterfaces()
            .toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { n -> n.interfaceAddresses.filter { it.broadcast != null && it.address.isSiteLocalAddress } }
            .flatMap { a ->
                val own = a.address.address
                (1..254).map { InetAddress.getByAddress(byteArrayOf(own[0], own[1], own[2], it.toByte())) }
            }
'''),
        ('    /** The address that reaches everything on each network the phone is on. */\n', '    /** Every address on the home network. */\n'),
    ],
    # An iPhone lets an app run only while it is open: the sunrise and the fading wait for it with the screen on, and
    # what has to go on by itself for hours is left out.
    'Moods.kt': [
        without('LightsTile'),
        *drop('android.service.quicksettings.Tile', 'android.service.quicksettings.TileService'),
        ('        away = k.away == true\n    }\n',
         '        away = k.away == true\n        stay()\n    }\n\n'
         '    /** The screen stays on for a sunrise that begins within twelve hours. */\n'
         '    fun stay() {\n'
         '        val now = System.currentTimeMillis()\n'
         '        val next = coming(wake, emptySet(), null, emptyList(), now, ZoneId.systemDefault()).minOfOrNull { it.at }\n'
         '        kue.base.Phone.keepAwake(this, next != null && next - now < DAY_MS / 2)\n'
         '    }\n'),
        ('        wake = w\n        put(c)\n', '        wake = w\n        put(c)\n        stay()\n'),
        ('        show(if (what == Moods.WAKE) "Sunrise" else "Fading to sleep")\n',
         '        show(if (what == Moods.WAKE) "Sunrise" else "Fading to sleep")\n        kue.base.Phone.keepAwake(this, true)\n'),
        ('    override fun onDestroy() {\n        job?.cancel()\n', '    override fun onDestroy() {\n        kue.base.Phone.keepAwake(this, false)\n        job?.cancel()\n'),
    ],
    'MoodPage.kt': [
        (cut('                KueSettings.GroupLabel("Follow the sun"', '                Photo(context, lamps)\n'), ''),
        ('        if (!w.on) return\n',
         '        Words("Your iPhone does this only with KueHome open. Leave it open overnight, on charge: the screen stays on.", 13, K.Soft)\n'
         '        if (!w.on) return\n'),
        ('Lights.told = "Off in $m minutes, slowly."', 'Lights.told = "Off in $m minutes, slowly. Leave KueHome open."'),
    ],
    'LightPage.kt': [
        ('Then it goes with All lights, presets and Somebody home. Otherwise only you switch it.', 'Then it goes with All lights and presets. Otherwise only you switch it.'),
    ],
    'Times.kt': [
        (re.compile(r'(    fun schedule\(context: Context\) \{\n)'), r'\1        Soon.plan(context)\n'),
    ],
    'MainActivity.kt': [
        ('        Times.schedule(applicationContext)\n', '        Times.schedule(applicationContext)\n        Soon.opened(this, intent)\n'),
        ('    override fun onStart() {\n', '    override fun onNewIntent(intent: android.content.Intent) {\n        super.onNewIntent(intent)\n        Soon.opened(this, intent)\n    }\n\n    override fun onStart() {\n        Moods.stay()\n'),
    ],
    'SettingsPage.kt': [
        ('"Notifications", null, "Update notice")', '"Notifications", null, "Notices")'),
        ('"Update notice: " + if', '"Notices: " + if'),
        ('KueSettings.Toggle("Update notice", "Says when a new KueHome is on."', 'KueSettings.Toggle("Notices", "At your lights\' times, with KueHome closed."'),
        (re.compile(r'KueSettings\.Fact\("Exact times".*?\n(?=                    \}\n                \}\n\n *// 3\.)', re.S),
         'KueSettings.Note(Soon.WORDS, look)\n'),
        ('"Exact times"', '"With KueHome closed"'),
        ('note = if (exact) "" else "Can run late",', 'note = "",'),
        ('                    val exact = Times.exact(context)\n', ''),
    ],
}
