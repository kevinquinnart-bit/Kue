# v2026.12.31
import re

name = 'KueBooks'
queries = ['kindle', 'audible']
background = ['''android.content.pm.PackageManager.known += mapOf(
            "com.amazon.kindle" to "kindle://",
            "com.audible.application" to "audible://",
        )''']
saved = ['Book', 'Place', 'Mark', 'Spot', 'Light', 'Looks', 'Kept', 'Learnt', 'Library']
# Its box for Android's home screen: not made for the iPhone's yet.
skip = ['BookWidget']
frameworks = ['PDFKit', 'Vision', 'MediaPlayer']
# Comics packed as RAR, 7z or tar are opened by the iPhone's own library for such files.
libraries = ['archive']
swift = ['openUnpack']
files = ['swift/Unpack.swift']
everywhere = [('.append(c, from, n)', '.append(c.concatToString(from, from + n))')]
parts = ['google']
plist = {
    'KueGoogleScopes': 'https://www.googleapis.com/auth/drive.readonly',
    'CFBundleDocumentTypes': [
        {'CFBundleTypeName': 'Book', 'LSHandlerRank': 'Alternate', 'LSItemContentTypes': [
            'org.idpf.epub-container', 'com.adobe.pdf', 'public.plain-text', 'public.html', 'org.openxmlformats.wordprocessingml.document',
            'art.kquinn.mobi', 'art.kquinn.fb2']},
        {'CFBundleTypeName': 'Comic', 'LSHandlerRank': 'Alternate', 'LSItemContentTypes': ['art.kquinn.cbz', 'art.kquinn.cbr']},
    ],
    'UTImportedTypeDeclarations': [
        {'UTTypeIdentifier': 'art.kquinn.cbz', 'UTTypeDescription': 'Comic', 'UTTypeConformsTo': ['public.zip-archive'],
         'UTTypeTagSpecification': {'public.filename-extension': ['cbz'], 'public.mime-type': ['application/vnd.comicbook+zip']}},
        {'UTTypeIdentifier': 'art.kquinn.cbr', 'UTTypeDescription': 'Comic', 'UTTypeConformsTo': ['public.data'],
         'UTTypeTagSpecification': {'public.filename-extension': ['cbr', 'cb7', 'cbt'], 'public.mime-type': ['application/vnd.comicbook-rar']}},
        {'UTTypeIdentifier': 'art.kquinn.mobi', 'UTTypeDescription': 'Kindle book', 'UTTypeConformsTo': ['public.data'],
         'UTTypeTagSpecification': {'public.filename-extension': ['mobi', 'azw3', 'azw', 'prc'], 'public.mime-type': ['application/x-mobipocket-ebook']}},
        {'UTTypeIdentifier': 'art.kquinn.fb2', 'UTTypeDescription': 'FB2 book', 'UTTypeConformsTo': ['public.data'],
         'UTTypeTagSpecification': {'public.filename-extension': ['fb2', 'fbz'], 'public.mime-type': ['application/x-fictionbook+xml']}},
    ],
    'LSSupportsOpeningDocumentsInPlace': True,
    'UIBackgroundModes': ['audio'],
    # Book servers in the house speak plain http, and KueBooks uses that for nothing else (Opds.allowed).
    'NSAppTransportSecurity': {'NSAllowsArbitraryLoads': True},
    'NSLocalNetworkUsageDescription': 'To reach a library of your own at home, when you add one.',
}
edits = {
    # One iPhone app can't ask another what it has, so KueSounds' audiobooks aren't on this shelf.
    'Audiobooks.kt': [
        ('var on by mutableStateOf(true)', 'var on by mutableStateOf(false)'),
        ('on = prefs().getBoolean("on", true)', 'on = false'),
        ('pm.resolveContentProvider(SHARED, 0)?.packageName == SOUNDS', 'false'),
        ('resolver.acquireUnstableContentProviderClient(SHARED)', 'null as java.io.Closeable?'),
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
    'MainActivity.kt': [('        BookWidget.refresh(applicationContext)\n', '')],
    'Meanings.kt': [('(Android reading app)', '(iPhone reading app)')],
    'OtherBooks.kt': [('links[a.getValue("Id")]', 'links[a.getValue("Id").orEmpty()]')],
    'Packed.kt': [
        instead('unpack', '''    private fun unpack(file: File, dir: File): List<String> {
        val taken =
            (Swift.ask("unpack", file.path, dir.path, "jpg,jpeg,png,webp") as? List<*>).orEmpty().map {
                it.toString().substringBeforeLast('\\t') to it.toString().substringAfterLast('\\t')
            }
        return taken.sortedBy { Rules.natural(it.first) }.map { it.second }
    }'''),
        ('import me.zhanghai.android.libarchive.Archive\nimport me.zhanghai.android.libarchive.ArchiveEntry\n', 'import kue.base.Swift\n'),
        ('import android.os.ParcelFileDescriptor\n', ''),
        ('    private const val BLOCK = 65_536L\n', ''),
    ],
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

        var deaf = false
            set(on) {
                field = on
                native.userInteractionEnabled = !on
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
