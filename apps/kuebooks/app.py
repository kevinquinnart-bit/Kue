# v2026.12.30
import re

name = 'KueBooks'
queries = ['kindle', 'audible']
background = ['''android.content.pm.PackageManager.known += mapOf(
            "com.amazon.kindle" to "kindle://",
            "com.audible.application" to "audible://",
        )''']
saved = ['Book', 'Place', 'Mark', 'Spot', 'Light', 'Looks']
frameworks = ['PDFKit', 'Vision', 'MediaPlayer']
parts = ['google']
plist = {
    'KueGoogleScopes': 'https://www.googleapis.com/auth/drive.readonly',
    'CFBundleDocumentTypes': [
        {'CFBundleTypeName': 'Book', 'LSHandlerRank': 'Alternate', 'LSItemContentTypes': ['org.idpf.epub-container', 'com.adobe.pdf', 'public.plain-text']},
        {'CFBundleTypeName': 'Comic', 'LSHandlerRank': 'Alternate', 'LSItemContentTypes': ['art.kquinn.cbz']},
    ],
    'UTImportedTypeDeclarations': [
        {'UTTypeIdentifier': 'art.kquinn.cbz', 'UTTypeDescription': 'Comic', 'UTTypeConformsTo': ['public.zip-archive'],
         'UTTypeTagSpecification': {'public.filename-extension': ['cbz'], 'public.mime-type': ['application/vnd.comicbook+zip']}},
    ],
    'LSSupportsOpeningDocumentsInPlace': True,
    'UIBackgroundModes': ['audio'],
}
edits = {
    # One iPhone app can't ask another what it has, so KueSounds' audiobooks aren't on this shelf.
    'Audiobooks.kt': [
        ('var on by mutableStateOf(true)', 'var on by mutableStateOf(false)'),
        ('on = prefs().getBoolean("on", true)', 'on = false'),
        ('pm.resolveContentProvider(SHARED, 0)?.packageName == SOUNDS', 'false'),
    ],
    'SettingsPage.kt': [
        ('            KueSettings.Place("app", "KueBooks", "Where books come from", "Audiobooks from KueSounds"),\n', ''),
        ('            KueSettings.Place("app", "KueBooks", "Reading", "Volume buttons turn the page"),\n', ''),
        (cut('                        KueSettings.Toggle(\n                            "Audiobooks from KueSounds"', '                        Button("Look again now"'), ''),
    ],
    'Pages.kt': [
        ("""                KueSettings.GroupLabel("Audiobooks", look, Modifier.padding(top = 14.dp))
                Words(Audiobooks.words(), 13, K.Soft)
""", ''),
        # Nor can another app hand it a name to add.
        ('"They open in their own apps. Quickest: share a book from there to KueBooks."', '"They open in their own apps."'),
    ],
    'Voice.kt': [
        # An iPhone's voices have names of their own.
        ('class Found(val id: String, ', 'class Found(val id: String, val called: String, '),
        ('''val name = if (order.size > 1 && n > 0) place(l) + " " + n else place(l)''', 'val name = v.called + ", " + place(l)'),
        ('                        val n = order.filter { !it.endsWith("-language") }.indexOf(base(v.id)) + 1\n', ''),
        ('Speech.Found(it.name, ', 'Speech.Found(it.name, it.called, '),
        # The voice is the app's own here, so headphones' buttons come to it by themselves.
        instead('claimButtons', '    private fun claimButtons() {}'),
        ('import android.media.AudioFormat\n', ''),
        ('import android.media.AudioTrack\n', ''),
    ],
    'Meanings.kt': [('(Android reading app)', '(iPhone reading app)')],
    'PageWords.kt': [
        ('of(page: PdfRenderer.Page): PageWords? = if (Build.VERSION.SDK_INT >= 35) told(page) else null', 'of(page: PdfRenderer.Page): PageWords? = pageWords(page)'),
        (re.compile(r'        @RequiresApi\(35\)\n.*?(?=        /\*\* The words seen in the)', re.S), ''),
        instead('seen', '        suspend fun seen(picture: Bitmap): PageWords = pictureWords(picture)'),
        *[(f'import {i}\n', '') for i in (
            'android.graphics.pdf.models.selection.PageSelection', 'android.graphics.pdf.models.selection.SelectionBoundary',
            'android.os.Build', 'androidx.annotation.RequiresApi', 'com.google.mlkit.vision.common.InputImage',
            'com.google.mlkit.vision.text.TextRecognition', 'com.google.mlkit.vision.text.latin.TextRecognizerOptions',
            'kotlinx.coroutines.tasks.await')],
    ],
    'ReaderParts.kt': [
        # An app can't open the page of an iPhone's Settings that has the voices.
        (re.compile(r'            Button\("Get more voices".*?\n            \}\n', re.S),
         '            KueSettings.Note("For more voices: Settings, Accessibility, Spoken Content, Voices.", K.look)\n'),
        # An iPhone keeps its volume buttons to itself.
        ('        KueSettings.Toggle("Volume buttons turn the page", "", l.volume, look) { to(l.copy(volume = it)) }\n', ''),
        ('/** In Google Translate when it is on the phone, else on its web page. */', "/** On Google Translate's web page. */"),
        (re.compile(r'        val here =\n            Intent\(Intent\.ACTION_PROCESS_TEXT\).*?isSuccess\) return\n', re.S), ''),
    ],
    'TextPages.kt': [
        instead('Quiet', '''    private class Quiet(context: Context) : WebView(context) {
        init {
            quiet = true
        }
    }'''),
        *[(f'import android.view.{i}\n', '') for i in ('ActionMode', 'Menu', 'MenuItem')],
        # The first web page an iPhone app opens starts a program of its own, which can take a while.
        ('const val LONGEST = 10_000L', 'const val LONGEST = 40_000L'),
        ("""        view.isVerticalScrollBarEnabled = layout == Layout.SCROLLED
""", """        view.isVerticalScrollBarEnabled = layout == Layout.SCROLLED
        view.scrolls = layout == Layout.SCROLLED
        view.shares = layout != Layout.SCROLLED
"""),
        ("        val (w, h) = sized()\n        drawn()\n", "        sized()\n        drawn()\n"),
        (re.compile(r'return runCatching \{ Bitmap\.createBitmap\(w, h.*?\.getOrNull\(\)', re.S), 'return view.picture()'),
        ('import android.graphics.Canvas\n', ''),
    ],
}
