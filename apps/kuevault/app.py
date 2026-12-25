# v2026.12.25
import re

name = 'KueVault'
saved = ['MailYear', 'Kept', 'Item', 'Paperwork', 'Thing']
parts = ['google', 'homeshare', 'mail', 'photos', 'reading', 'camera', 'speech', 'sqlite']
plist = {
    'NSCameraUsageDescription': 'To scan receipts and take photos of your things.',
    'NSPhotoLibraryUsageDescription': 'To back up your photos and videos to your own drive when you ask, and to bring them back.',
    'CFBundleDocumentTypes': [
        {'CFBundleTypeName': 'Paper', 'LSHandlerRank': 'Alternate',
         'LSItemContentTypes': ['com.adobe.pdf', 'public.image', 'public.plain-text', 'public.html', 'public.email-message']},
    ],
    'LSSupportsOpeningDocumentsInPlace': True,
}
edits = {
    'Mail.kt': [
        ('c.getString(c.getColumnIndexOrThrow("path")),', 'c.getString(c.getColumnIndexOrThrow("path"))!!,'),
    ],
    # The iPhone asks once, and then every photo and video can be backed up.
    'PhoneMedia.kt': [
        ('if (Build.VERSION.SDK_INT >= 33 && BuildConfig.STORE) emptyArray()\n        else if', 'if'),
        ('get() = BuildConfig.STORE && Build.VERSION.SDK_INT >= 33', 'get() = false'),
        ("They're in Pictures and Movies, in KueVault folders.", "They're in Photos, in an album called KueVault."),
    ],
    'Reminders.kt': [
        ("This phone has no voice to read with. It can be added in the phone's Settings, under Text-to-speech.",
         "This iPhone has no voice to read with. One can be added in Settings, under Accessibility, Read and Speak."),
    ],
    'ThingsUi.kt': [
        ('Title("My things") { go(Screen.Hub) }', 'Title("My things") { android.util.Log.i("KuePage", "back from title " + Throwable().stackTraceToString().take(4000)); go(Screen.Hub) }'),
        ('else i.getParcelableExtra(Intent.EXTRA_STREAM)', 'else i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri'),
        ("This phone's scanner isn't available (it needs Google Play services). Take a photo instead.",
         "This iPhone's scanner isn't available. Take a photo instead."),
        ('For an email: in Gmail tap the three dots, Print, then Save as PDF, and pick that PDF here. Or share it straight to KueVault.',
         'For an email: in Mail tap the arrow, Print, then the share button, and choose KueVault. Or save it to Files and pick it here.'),
    ],
    'Ui.kt': [
        ('        LaunchedEffect(Incoming.count) {',
         '        androidx.compose.runtime.SideEffect { android.util.Log.i("KuePage", "drawn $screen") }\n'
         '        LaunchedEffect(Incoming.count) {'),
        ('        BackHandler(enabled = screen != Screen.Hub) {\n', '        BackHandler(enabled = screen != Screen.Hub) {\n            android.util.Log.i("KuePage", "back handler " + Throwable().stackTraceToString().take(2500))\n'),
        ("When you set up the new phone and restore from your Google account, then put KueVault on, it's all there.",
         "Set up the new iPhone from your iCloud backup and KueVault comes back with it all there."),
    ],
    # An iPhone carries on for a moment after the app is left, then stops until it is opened again.
    'MailUi.kt': [
        ('"As one mail file per year that Thunderbird and other mail programs open."',
         '"As one mail file per year that Thunderbird and other mail programs open. Keep KueVault open while mail comes out: left, it stops, and carries on from there next time."'),
    ],
}
