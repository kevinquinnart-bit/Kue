# v2026.12.30
import re

name = 'KueDiary'
parts = ['calendar', 'lock', 'speech']
plist = {
    'NSMicrophoneUsageDescription': 'To write down what you say, when you tap the microphone.',
    'NSSpeechRecognitionUsageDescription': 'To turn what you say into words on the page.',
    'NSCalendarsUsageDescription': "To put your diary among your phone's calendars, and to bring in what is already in them.",
    'NSCalendarsFullAccessUsageDescription': "To put your diary among your phone's calendars, and to bring in what is already in them.",
    'CFBundleDocumentTypes': [{'CFBundleTypeName': 'Calendar', 'LSHandlerRank': 'Alternate', 'LSItemContentTypes': ['com.apple.ical.ics']}],
    'LSSupportsOpeningDocumentsInPlace': True,
}
edits = {
    'SettingsPage.kt': [
        # An iPhone has no choice of calendar app to make.
        (re.compile(r'\n *// KueDiary as the phone.s calendar app\..*?(?=\n *KueSettings\.Section\(\n *"Phone calendar")', re.S), ''),
        ('"Lets KuePhone, reminders and other calendar apps show your diary."', '"Your diary shows in the Calendar app, its widgets and reminders."'),
        ('KueSettings.Fact("Show the diary on the home screen", "On", look)', 'KueSettings.Fact("Show the diary in Calendar", "On", look)'),
        ('"Show the diary on the home screen"', '"Show the diary in Calendar"'),
        (re.compile(r'\n *KueSettings\.Note\(\n *"Seeing things twice in KuePhone\?.*?\n *look,\n *\)', re.S), ''),
    ],
    'Spoken.kt': [
        ('if (e <= start && b.half == null', 'if (e <= start!! && b.half == null'),
    ],
    'Pages.kt': [
        ("so your home screen and reminders show it.", "so the Calendar app, its widgets and reminders show it."),
        (' +\n                                                ". In KuePhone, switch those calendars off so nothing shows twice."', ''),
    ],
}
