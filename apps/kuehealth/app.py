# v2026.12.25
import re

name = 'KueHealth'
parts = ['health', 'bluetooth', 'calendar', 'lockedzip']
saved = ['Entry', 'Appointment', 'TestResult', 'Medicine', 'Kept', 'Period', 'DayNote', 'Women', 'Carer', 'PastDay', 'PastNight',
         'PastFrom', 'Spot']
skip = ['StepsProvider']
plist = {
    'NSBluetoothAlwaysUsageDescription': 'To read your watch.',
    'NSCalendarsUsageDescription': 'To put an appointment in your calendar when you ask.',
    'NSCalendarsFullAccessUsageDescription': 'To put an appointment in your calendar when you ask.',
}
background = ['Host.leaving += { art.kquinn.kuehealth.Nudges.schedule(kue.base.Phone.app) }']
everywhere = [
    ("Health Connect isn't on this phone", "Apple Health isn't on this phone"),
    ("from your watch's app through Android's Health Connect", "from your watch and your other apps, through Apple Health"),
    ("Health Connect is Android's own store for health readings. Your watch's app shares into it, or KueHealth does if it reads your watch itself.",
     "Apple Health is the iPhone's own store for health readings. Your Apple Watch and your other health apps share into it, or KueHealth does if it reads your watch itself."),
    ("This phone can't count steps just now. Google Play services may need updating.", "This phone can't count steps just now."),
    ('Health Connect', 'Apple Health'),
]
edits = {
    'Past.kt': [
        ('inside += c.getString(0) to name', 'inside += c.getString(0)!! to name'),
        ('DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))', 'DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)!!)'),
    ],
    'Health.kt': [
        (re.compile(r'(    fun openSettings\(context: Context\) \{\n).*?\n    \}\n', re.S), r'\1        if (!kue.base.Phone.open("x-apple-health://")) told = "Couldn\'t open Apple Health."\n    }\n'),
    ],
}
