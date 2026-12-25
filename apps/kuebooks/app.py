# v2026.12.25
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
