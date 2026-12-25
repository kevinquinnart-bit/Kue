# v2026.12.25
import re

name = 'KuePhotos'
saved = ['PlaceKind', 'Place', 'Kept']
parts = ['pictures', 'photos', 'place', 'google', 'film', 'homeshare']
plist = {
    'KueGoogleScopes': 'https://www.googleapis.com/auth/drive.file',
    'NSLocalNetworkUsageDescription': "To keep your archive on your home computer.",
    'NSPhotoLibraryUsageDescription': 'To show your photos and videos, keep an archive of them, and find copies.',
}
edits = {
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
        ('            KueSettings.Place("notices", "Notifications", null, "Update notice"),\n', ''),
        ('"Update notice: " + if (allowed) "on" else "off"', '"None sent"'),
        (re.compile(r'                    KueSettings\.Toggle\("Update notice", "Says when a new KuePhotos is on\.".*?\n                    \}\n', re.S),
         '                    KueSettings.Note("KuePhotos sends no notices.", look)\n'),
    ],
    'Ui.kt': [gone('if (\n                    answers.isNotEmpty() &&')],
    'Pages.kt': [
        ('"Deleted photos stay here for 30 days, then go for good."',
         '"Your iPhone keeps deleted photos for 30 days in its own Photos app: Collections, then Recently Deleted."'),
        ('Words("The bin is empty.", 15, K.Soft, centre = true)',
         'Button("Open Photos", icon = KueSettings.Icons.OPEN) { kue.base.Phone.open("photos-redirect://") }'),
    ],
}
