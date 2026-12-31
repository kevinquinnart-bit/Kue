# v2026.12.31
import re

name = 'KuePhotos'
saved = ['PlaceKind', 'Place', 'Kept', 'Hidden']
parts = ['pictures', 'photos', 'place', 'google', 'film', 'homeshare', 'reading', 'sqlite', 'lock', 'eye']
plist = {
    'KueGoogleScopes': 'https://www.googleapis.com/auth/drive.file',
    'NSLocalNetworkUsageDescription': "To keep your archive on your home computer.",
    'NSPhotoLibraryUsageDescription': 'To show your photos and videos, keep an archive of them, and find copies.',
    'NSCameraUsageDescription': 'To take an old photo again. Only the photo you take is kept.',
    'NSFaceIDUsageDescription': 'To open your locked photos.',
}
edits = {
    # The photos are looked into while KuePhotos is open: an iPhone gives no app the night to do it in. What the phone
    # has of each will do, so nothing is fetched from iCloud for it, and where it was taken comes from the phone's list.
    'Seen.kt': [
        without('atNight', 'SeenJob'),
        # The iPhone says the wide and the narrow of everything: "outdoor", "liquid" and "water" as well as "waterfall".
        ('.take(8).joinToString(" ") { it.text.lowercase() }', '.take(30).joinToString(" ") { it.text.lowercase() }'),
        *drop('android.app.job.JobInfo', 'android.app.job.JobParameters', 'android.app.job.JobScheduler', 'android.app.job.JobService',
              'android.graphics.ImageDecoder', 'android.provider.MediaStore'),
        ('        if (on) atNight()\n', ''),
        ('        if (to) {\n            atNight()\n            begin()\n', '        if (to) {\n            begin()\n'),
        ('            app.getSystemService(JobScheduler::class.java)?.cancel(71)\n', ''),
        ('        val at = Media.inside(app, s)\n        val place = if (at.lat != null && at.lon != null && !(at.lat == 0.0 && at.lon == 0.0)) named(at.lat, at.lon) else ""\n',
         '        val at = kue.parts.PhotoShelf.place(s.uri)\n        val place = if (at != null && !(at.first == 0.0 && at.second == 0.0)) named(at.first, at.second) else ""\n'),
        ('return Sight(things, words, at.lat, at.lon, place)', 'return Sight(things, words, at?.first, at?.second, place)'),
        instead('small', '''    fun small(context: Context, uri: Uri, most: Int): Bitmap? = runCatching { kue.parts.PhotoShelf.fit(uri, most, far = most > 720) }.getOrNull()
'''),
        # What the iPhone says of nearly every photo.
        ('setOf("room", "fun",', 'setOf("people", "adult", "clothing", "structure", "material", "textile", "outdoor", "processed", "conveyance", "consumer", "electronics", "interior", "machine", "land", "liquid", "raw", "printed", "page", "room", "fun",'),
    ],
    'KeepPages.kt': [
        # Kept out of the iPhone's own backup, as the page says.
        ('File(app.filesDir, "locked")', 'File(app.noBackupFilesDir, "locked")'),
        ('Set a PIN, pattern or fingerprint for the phone first: the locked place opens with it.', 'Set a passcode on the iPhone first: the locked place opens with it.'),
        ('Opens with your fingerprint, face or PIN.', 'Opens with your face, finger or passcode.'),
        ('They are not backed up, and deleting KuePhotos deletes them.',
         'They are not backed up, and deleting KuePhotos deletes them. The ones they were copied from wait for 30 days in Photos, under Recently Deleted: clear that too.'),
        ("Your camera's own settings have a switch for it, usually called location tags.",
         "The camera's switch for it is in Settings, under Privacy and Security, Location Services."),
        ("The word reader isn't on this phone yet. It comes from Google Play by itself: try again in a minute.", "The words couldn't be read. Try again."),
    ],
    # The iPhone keeps what is deleted for a month, a photo that was locked away among it, so that is said.
    'Grid.kt': [
        ('after = got.size.toString() + " locked away"',
         'after = got.size.toString() + " locked away. Now clear Recently Deleted in Photos: they wait there for 30 days."'),
    ],
    'Viewer.kt': [
        ('"Edit in another app"', '"Mark it up"'),
    ],
    # An iPhone puts one photo in as many albums as you like, so its albums are read as they are.
    'Media.kt': [
        (re.compile(r'shots\n *\.groupBy \{ it\.albumId \}.*?(?=\n {16}\})', re.S), 'PhoneAlbums.all(shots)'),
        ('fun inAlbum(id: String): List<Shot> = all.filter { it.albumId == id }',
         'fun inAlbum(id: String): List<Shot> = PhoneAlbums.inside(id, all)'),
    ],
    'KuePanels.kt': [
        (re.compile(r'(private fun count\(context: Context, from: Long, to: Long\): Int =) runCatching \{.*?\n    \}\n *\.getOrDefault\(0\)', re.S),
         r'\1 Media.all.count { it.taken in from until to }'),
        ('import android.provider.MediaStore\n', ''),
    ],
    'SettingsPage.kt': [
        ('The looking is done on this phone. Off, what it found is forgotten.', 'The looking is done on this phone, while KuePhotos is open. Only the names of places come from Apple Maps. Off, what it found is forgotten.'),
        ('            KueSettings.Place("notices", "Notifications", null, "Update notice"),\n', ''),
        ('"Update notice: " + if (allowed) "on" else "off"', '"None sent"'),
        (re.compile(r'                    KueSettings\.Toggle\("Update notice", "Says when a new KuePhotos is on\.".*?\n                    \}\n', re.S),
         '                    KueSettings.Note("KuePhotos sends no notices.", look)\n'),
    ],
    'Ui.kt': [gone('if (\n                    answers.isNotEmpty() &&')],
    'Pages.kt': [
        ('"Opens with your fingerprint"', '"Opens with your face or passcode"'),
        ('"Deleted photos stay here for 30 days, then go for good."',
         '"Your iPhone keeps deleted photos for 30 days in its own Photos app: Collections, then Recently Deleted."'),
        ('Words("The bin is empty.", 15, K.Soft, centre = true)',
         'Button("Open Photos", icon = KueSettings.Icons.OPEN) { kue.base.Phone.open("photos-redirect://") }'),
    ],
}
