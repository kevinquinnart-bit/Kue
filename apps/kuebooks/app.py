# v2026.12.25
import re

name = 'KueBooks'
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
    'ReaderUi.kt': [
        # A page's script can't call into the app's own things by name here: it is given a door with one word.
        (re.compile(r'object \{\s*@JavascriptInterface\s*fun at\(v: Float\) \{(.*?)\n {36}\}\s*\},\s*"KueBook",', re.S),
         r'android.webkit.PageDoor("at") { given ->\n                                    val v = given.firstOrNull()?.toFloatOrNull() ?: 0f\1\n                                },\n                                "KueBook",'),
        ('\nimport android.webkit.JavascriptInterface', ''),
    ],
}
