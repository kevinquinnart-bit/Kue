# v2026.12.25
import re

name = 'KueMoney'
parts = ['lock']
saved = ['Price', 'Payment', 'Income', 'Allowance', 'Txn', 'Score', 'Debt', 'PricePoint', 'Watch', 'Waiting', 'BookChoices',
         'SharedLine', 'FixedRow', 'JointDoc', 'Line']
# An iPhone lets no app read another's notices.
skip = ['NoticeListener']
background = ['Host.leaving += { art.kquinn.kuemoney.Reminders.schedule(kue.base.Phone.app) }']
edits = {
    'SpendingPage.kt': [
        ("Two ways, both without a bank login: a download (CSV) from your bank's website or app, or KueMoney reading your bank apps' notifications as they come. Either way it stays on this phone.",
         "No bank login needed: a download (CSV) from your bank's website or app, or add things by hand. Either way it stays on this phone."),
    ],
    'SettingsPage.kt': [
        ('"Hide in recent apps and screenshots"', '"Hide in the app switcher"'),
        ('"KueMoney\'s pages show blank in Recent apps, and screenshots of it are blocked."', '"KueMoney\'s pages are covered over when you swipe up to see your open apps."'),
        (re.compile(r'\n *val reading = NoticeListener\.allowed\(context\).*?(?=\n *KueSettings\.Fact\("Movements kept")', re.S), ''),
    ],
    'SpendingPage.kt': [
        (re.compile(r'\n *if \(!NoticeListener\.allowed\(context\)\) \{.*?(?=\n *Button\("Add one by hand")', re.S), ''),
        (re.compile(r'Charsets\.UTF_8\.newDecoder\(\).*?\.toString\(\)', re.S), 'bytes.decodeToString(throwOnInvalidSequence = true)'),
        ('import java.nio.ByteBuffer\n', ''),
        ('import java.nio.charset.CodingErrorAction\n', ''),
    ],
    'PriceWatch.kt': [
        ('"Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"',
         '"Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1"'),
    ],
}
