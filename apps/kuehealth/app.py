# v2026.12.31
import re

name = 'KueHealth'
parts = ['health', 'bluetooth', 'calendar', 'lockedzip', 'senses', 'eye']
saved = ['Entry', 'Appointment', 'TestResult', 'Medicine', 'Kept', 'Period', 'DayNote', 'Women', 'Carer', 'PastDay', 'PastNight',
         'PastFrom', 'Spot', 'Card', 'Check', 'Quit', 'Symptom']
skip = ['StepsProvider']
plist = {
    'NSCameraUsageDescription': 'To see your pulse in a fingertip held over the camera. No picture is kept.',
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
    # No app may keep a notice on an iPhone's lock screen: Apple's own Medical ID does that.
    'MainActivity.kt': [
        ('        Emergency.show(this)\n', ''),
    ],
    'RecordPage.kt': [
        ('if (k.card.shown) "On your lock screen" else "What someone helping you should know"', '"What someone helping you should know"'),
    ],
    'SelvesPages.kt': [
        without('Emergency'),
        ('            Emergency.show(context)\n', ''),
        (re.compile(r' *KueSettings\.Toggle\("Show it on the lock screen".*\n'),
         '            Words("On a locked iPhone it is Medical ID that shows. Put the same there: in the Health app tap your picture, then Medical ID.", 13, K.Soft)\n'),
    ],
    'Past.kt': [
        ('inside += c.getString(0) to name', 'inside += c.getString(0)!! to name'),
        ('DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))', 'DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)!!)'),
    ],
    'Health.kt': [
        (re.compile(r'(    fun openSettings\(context: Context\) \{\n).*?\n    \}\n', re.S), r'\1        if (!kue.base.Phone.open("x-apple-health://")) told = "Couldn\'t open Apple Health."\n    }\n'),
    ],
}
