# v2026.12.31
import re

name = 'KueMoney'
parts = ['lock']
saved = ['Price', 'Payment', 'Income', 'Allowance', 'Txn', 'Score', 'Debt', 'PricePoint', 'Watch', 'Waiting', 'BookChoices',
         'SharedLine', 'FixedRow', 'JointDoc', 'Line', 'AheadBook', 'Pot', 'Own', 'Iou']
# An iPhone lets no app read another's notices.
skip = ['NoticeListener']
background = ['Host.leaving += { art.kquinn.kuemoney.Reminders.schedule(kue.base.Phone.app) }']
frameworks = ['PDFKit']
plist = {
    # A statement can be opened here from Files or a bank's own app.
    'CFBundleDocumentTypes': [
        {'CFBundleTypeName': 'Bank statement', 'LSHandlerRank': 'Alternate',
         'LSItemContentTypes': ['com.adobe.pdf', 'public.comma-separated-values-text', 'public.plain-text',
                                'art.kquinn.ofx', 'art.kquinn.qif']},
    ],
    'UTImportedTypeDeclarations': [
        {'UTTypeIdentifier': 'art.kquinn.ofx', 'UTTypeDescription': 'Bank statement (OFX)', 'UTTypeConformsTo': ['public.data'],
         'UTTypeTagSpecification': {'public.filename-extension': ['ofx', 'qfx'], 'public.mime-type': ['application/x-ofx']}},
        {'UTTypeIdentifier': 'art.kquinn.qif', 'UTTypeDescription': 'Bank statement (QIF)', 'UTTypeConformsTo': ['public.data'],
         'UTTypeTagSpecification': {'public.filename-extension': ['qif'], 'public.mime-type': ['application/qif']}},
    ],
    'LSSupportsOpeningDocumentsInPlace': True,
}
edits = {
    'MainActivity.kt': [
        # A statement comes from the Files app by itself, with no word of whose it is.
        instead('files', '    private fun files(intent: Intent): List<Uri> =\n'
                '        if (intent.action == Intent.ACTION_VIEW) listOfNotNull(intent.data).filter { it.scheme == "file" } else emptyList()'),
        (re.compile(r'            val from = referrer[^\n]*\n'), ''),
        (re.compile(r'Ui\.whose = from[^\n]*'), 'Ui.whose = ""'),
    ] + drop('androidx.core.content.IntentCompat'),
    # Which banks' apps are on the phone is not for another app to know there either.
    'Banks.kt': [
        instead('icon', '    fun icon(context: Context, app: String): Drawable? = null'),
        instead('onPhone', '    fun onPhone(context: Context, app: String): Boolean = false'),
        instead('apps', '    fun apps(context: Context): List<Pair<String, String>> = emptyList()'),
        (re.compile(r'                runCatching \{ TimeZone\.getRegion[^\n]*\n'), ''),
    ] + drop('android.icu.util.TimeZone'),
    'BanksPage.kt': [
        instead('ReadThem', 'internal fun ReadThem(names: List<String>) {}'),
        instead('Hidden', 'internal fun Hidden(app: String? = null) {}'),
        instead('AppsPage', 'object AppsPage {\n    @Composable fun Show(onBack: () -> Unit) {}\n}'),
        instead('Reading', '    private fun Reading(name: String, app: String) {}'),
        (cut('                KueSettings.GroupLabel("On this phone"', '                Spacer(Modifier.height(10.dp))'), ''),
        ('var others by rememberSaveable { mutableStateOf(false) }', 'var others by rememberSaveable { mutableStateOf(true) }'),
        ('"Other banks in " + place(Books.area)', '"Banks in " + place(Books.area)'),
        ('"Not on this phone. A statement from any of them can still be brought in."', '"A statement from any of them can be brought in."'),
        (cut('                    Button("Check Android lets its notifications through"', '                }\n                val file = steps'), ''),
        without('Known'),
        ('"It is read each time you open KueMoney, and when Starling notifies you of a payment."', '"It is read each time you open KueMoney."'),
        ('Banks.icon(context, a)?.toBitmap(144, 144)?.asImageBitmap()', 'null as ImageBitmap?'),
    ] + drop('androidx.core.graphics.drawable.toBitmap'),
    'ImportPage.kt': [
        (re.compile(r'Charsets\.UTF_8\.newDecoder\(\).*?\.toString\(\)', re.S), 'bytes.decodeToString(throwOnInvalidSequence = true)'),
    ] + drop('java.nio.ByteBuffer', 'java.nio.charset.CodingErrorAction'),
    'SpendingPage.kt': [
        ('"None found on this phone yet"', '"Whose statements can be brought in"'),
    ],
    'SettingsPage.kt': [
        ('"Hide in recent apps and screenshots"', '"Hide in the app switcher"'),
        ('"KueMoney\'s pages show blank in Recent apps, and screenshots of it are blocked."', '"KueMoney\'s pages are covered over when you swipe up to see your open apps."'),
        (cut('                        val reading = NoticeListener.allowed(context)', '                        Button("Your banks"'), ''),
        (cut('                        val ignored = Books.choices.ignoreApps', '                        KueSettings.Fact("Movements kept"'), ''),
        ('            KueSettings.Place("app", "KueMoney", "Spending", "Read bank app notifications"),\n', ''),
        (" Bank apps' notifications are read only if you allow it, on this phone, and nothing is kept of any that isn't about money.", ''),
        ('only to check for a newer KueMoney, to fetch the pages', 'only to fetch the pages'),
    ],
    'PriceWatch.kt': [
        ('"Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"',
         '"Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1"'),
    ],
}
