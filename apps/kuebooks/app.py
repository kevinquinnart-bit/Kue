# v2026.12.30
import re

name = 'KueBooks'
queries = ['kindle', 'audible']
background = ['''android.content.pm.PackageManager.known += mapOf(
            "com.amazon.kindle" to "kindle://",
            "com.audible.application" to "audible://",
        )''']
saved = ['Book', 'Place', 'Mark']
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
        (cut('                        KueSettings.Toggle(\n                            "Audiobooks from KueSounds"', '                        Button("Look again now"'), ''),
    ],
    'Pages.kt': [
        ("""                KueSettings.GroupLabel("Audiobooks", look, Modifier.padding(top = 14.dp))
                Words(Audiobooks.words(), 13, K.Soft)
""", ''),
        # Nor can another app hand it a name to add.
        ('"They open in their own apps. Quickest: share a book from there to KueBooks."', '"They open in their own apps."'),
    ],
    'TextPages.kt': [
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
