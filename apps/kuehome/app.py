# v2026.12.25
import re

name = 'KueHome'
saved = ['Show', 'Light', 'Preset']
parts = ['bluetooth']
plist = {'NSBluetoothAlwaysUsageDescription': 'To find your lights and talk to them.'}
background = ['Host.leaving += { art.kquinn.kuehome.Soon.plan(kue.base.Phone.app) }']
edits = {
    # An iPhone looks a light's parts up afresh by itself.
    'Ble.kt': [
        ('runCatching { g.javaClass.getMethod("refresh").invoke(g) }', 'g.disconnect()'),
        ('Android code', 'code'),
        ("Android wouldn't start a connection", 'no connection could be started'),
    ],
    'Ui.kt': [
        ('Android asks you to allow nearby devices first.', 'Your iPhone asks you to allow that first.'),
        ('"Open phone settings to allow nearby devices"', '"Open Settings to allow Bluetooth"'),
        ('"Then tap Permissions › Nearby devices › Allow."', '"Then turn Bluetooth on for KueHome."'),
    ],
    'Times.kt': [
        (re.compile(r'(    fun schedule\(context: Context\) \{\n)'), r'\1        Soon.plan(context)\n'),
    ],
    'MainActivity.kt': [
        ('        Times.schedule(applicationContext)\n', '        Times.schedule(applicationContext)\n        Soon.opened(this, intent)\n'),
        ('    override fun onStart() {\n', '    override fun onNewIntent(intent: android.content.Intent) {\n        super.onNewIntent(intent)\n        Soon.opened(this, intent)\n    }\n\n    override fun onStart() {\n'),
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
