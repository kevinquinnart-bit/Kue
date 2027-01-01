# v2027.01.01
import re

name = 'KueSounds'
parts = ['google', 'media', 'sounds', 'convert', 'tags', 'speech', 'microphone', 'homeshare', 'dropbox', 'spotify', 'airplay',
         'pictures', 'senses']
saved = ['Saved', 'Mark', 'Book', 'Account', 'Where', 'Clip', 'List', 'LibraryData', 'Named', 'Found', 'Station', 'Seen',
         'Stored', 'Show', 'Episode', 'Result', 'Entry', 'Track', 'Folder', 'AlbumFacts', 'BetterHome', 'Part', 'Rule', 'Bit']
skip = ['KueSoundsApp', 'KueWidget', 'KueWidgets', 'CastServer', 'BookShelfProvider', 'AudibleUi', 'AudiblePlayer', 'AudibleSleep']
plist = {
    # Radio stations that still send their sound the old, open way.
    'NSAppTransportSecurity': {'NSAllowsArbitraryLoads': True},
    'NSMicrophoneUsageDescription': 'To name the song playing around you, and to hear what you ask for.',
    'NSAppleMusicUsageDescription': 'To play music that is on this iPhone.',
    'CFBundleURLTypes': [
        {'CFBundleURLName': 'art.kquinn.kuesounds', 'CFBundleURLSchemes': ['kuesounds']},
    ],
    'CFBundleDocumentTypes': [
        {'CFBundleTypeName': 'Book', 'LSHandlerRank': 'Alternate',
         'LSItemContentTypes': ['org.idpf.epub-container', 'com.apple.m4a-audio', 'public.mp3', 'com.adobe.pdf']},
    ],
    'LSSupportsOpeningDocumentsInPlace': True,
    # What is recorded from the radio shows in the Files app.
    'UIFileSharingEnabled': True,
}



edits = {
    'AiSort.kt': [
        ('        e.get("message").asString', '        e!!.get("message").asString'),
    ],
    'Alarm.kt': [
        ('        am.cancel(fireIntent(c))\n', '        am.cancel(fireIntent(c))\n        WakeNotice.plan(c)\n'),
        ('        if (canRing(c)) runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(c)), pi) }\n',
         '        if (canRing(c)) runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(c)), pi) }\n'
         '        WakeNotice.snoozed(c, at)\n'),
        ('        Playing.connect(this)\n        setContent {',
         '        Playing.connect(this)\n'
         '        if (intent.getBooleanExtra("wake", false) && !Playing.isPlaying) Alarm.ring(this)\n        setContent {'),
        ('        if (s.days != 0) schedule(app) else prefs(app).edit().putBoolean("on", false).apply()\n',
         '        if (s.days != 0) schedule(app)\n'
         '        else {\n'
         '            prefs(app).edit().putBoolean("on", false).apply()\n'
         '            WakeNotice.rang(app)\n'
         '        }\n'),
    ],
    'AlarmUi.kt': [
        ("With Android Auto, KueSounds' music, playlists and books are on the car's own screen too.",
         "The car's own buttons play, pause and skip, and its screen shows what is playing."),
    ],
    'Backup.kt': [
        ('.removeSuffix(".xml")', '.removeSuffix(".txt")'),
        (cut('        val launch = context.packageManager', '    }\n\n    private fun find('), '        kue.base.Fresh.start("KueSounds")\n'),
    ],
    'Books.kt': [
        ('val s = gson.fromJson(file().readText(), Saved::class.java)', 'val s = gson.fromJson(file().readText(), Saved::class.java)!!'),
        (cut('                        app.contentResolver\n                            .openFileDescriptor(Uri.parse(src), "r")', '                    else ->\n                        RandomAccessFile('),
         '                        RandomAccessFile(File(Uri.parse(src).path.orEmpty()), "r").use { f ->\n'
         '                            val read = { at: Long, n: Int ->\n'
         '                                val a = ByteArray(n)\n'
         '                                f.seek(at)\n'
         '                                val got = f.read(a)\n'
         '                                if (got <= 0) null else a.copyOf(got)\n'
         '                            }\n'
         '                            m4bChapters(read, f.length())\n'
         '                        }\n'),
    ],
    'FrontUi.kt': [
        # Nor does it know what was begun in Audible.
        (cut('        Audible.started().firstOrNull()?.let { b ->\n', '        val last = remember('), ''),
    ],
    'InfoUi.kt': [
        # Audible's own player isn't worked from here.
        (cut('/** An Audible book over its cover', '/** An album over its cover'), ''),
    ],
    'BookUi.kt': [
        (' · get it on Google Play', ' · get it on the App Store'),
        ("Audible plays its own books, worked from here. Kindle books open in Kindle.",
         "Audible and Kindle books are locked to Amazon's own apps, so they open there."),
    ],
    'Fixer.kt': [
        (cut('    private fun rebuildMp4(from: File, to: File): Boolean = runCatching {', '    /** One try at one song.'),
         '    private fun rebuildMp4(from: File, to: File): Boolean = kue.parts.sounds.Fresh.copy(from, to)\n\n'),
        ('import android.media.MediaCodec\nimport android.media.MediaExtractor\nimport android.media.MediaFormat\n'
         'import android.media.MediaMuxer\n', ''),
    ],
    # An iPhone doesn't let one app hear another, so only the microphone listens.
    'Listen.kt': [
        (re.compile(r'\n/\*\*\n \* Hears what the phone is playing.*', re.S), '\n'),
        (re.compile(r'import android\.media\.(AudioPlaybackCaptureConfiguration|projection\.\w+)\n'), ''),
    ],
    # The App Store brings new versions.
    'HomeUi.kt': [
        (cut('    val offer = Updates.offer\n', '    val status = Scanner.status'), ''),
    ],
    # An iPhone's ringtone is the person's to choose.
    'Lyrics.kt': [
        (re.compile(r'\n/\*\*\n \* Set as ringtone: .*', re.S), '\n'),
        ('import android.provider.MediaStore\n', ''),
    ],
    'MainActivity.kt': [
        (cut('        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {',
             '        if (intent?.action == "art.kquinn.kuesounds.VOICE") {'), ''),
        ('import android.provider.MediaStore\n', ''),
    ],
    'NameSongUi.kt': [
        (cut('        val shareSound =', '        val start = '), ''),
        ('            else runCatching { shareSound.launch(CaptureService.question(context)) }\n', ''),
        (cut('                    item {\n                        Way(\n                            KueSettings.Icons.PHONE,',
             '                }\n                if (refused)'), ''),
        ("KueSounds needs the microphone for this. Allow it in the phone's Settings › Apps › KueSounds › Permissions.",
         'KueSounds needs the microphone for this. Allow it in Settings › Apps › KueSounds.'),
    ],
    'PopUpsUi.kt': [
        ('        "ring" -> RingtoneBox(t, onClose)\n', ''),
        ('                    SheetLine("Set as ringtone", n++, since, icon = KueSettings.Icons.RING) { doing = "ring" }\n', ''),
        (cut('/** Set as ringtone: asked first', '/**\n * Which file a delete is about'), ''),
    ],
    'Online.kt': [
        (re.compile(r'if \(Build\.VERSION\.SDK_INT >= 29\) \{\s*val values =.*?\} else \{', re.S), 'run {'),
        ('app.getExternalFilesDir(Environment.DIRECTORY_MUSIC)', 'app.getExternalFilesDir(null)'),
        ('"KueSounds\' music folder"', '"Files › KueSounds › KueSounds Recordings"'),
        ('import android.provider.MediaStore\n', ''),
    ],
    # An iPhone app can open things in Spotify, not steer it.
    'OnlineUi.kt': [
        ('KueSounds plays your Spotify through the Spotify app on this phone.',
         'Find a song, an album or a playlist, and it opens in the Spotify app.'),
        (cut('                item {\n                    Ui.Button("Connect to Spotify"',
             '                // Anyone, connected or not'), ''),
        ('"Find in Spotify, no connecting"', '"Find in Spotify"'),
        (cut('            // The Client ID is set in Settings', '            item { Spacer(Modifier.height(20.dp)) }\n        }\n    }\n\n    /** The song Spotify is playing'), ''),
    ],
    'Phones.kt': [
        ('Array<out AudioDeviceInfo>?) = look(am)', 'Array<out AudioDeviceInfo>) = look(am)'),
    ],
    'PlaybackService.kt': [
        ('import androidx.media3.cast.CastPlayer\nimport androidx.media3.cast.RemoteCastPlayer\n', ''),
        (cut('        val both: Player = runCatching {', '        session =\n'), '        val both: Player = player\n'),
    ],
    'PlayerUi.kt': [
        ('"Cast to a speaker or TV"', '"AirPlay to a speaker or TV"'),
        ('Words("Cast", 12', 'Words("AirPlay", 12'),
        (cut('                        line("Set as ringtone"', '                        val kept = sheetSong.id in Offline.saved'), ''),
    ],
    'PodcastsUi.kt': [
        ('"Cast to a speaker or TV"', '"AirPlay to a speaker or TV"'),
    ],
    'SettingsUi.kt': [
        ('"Cast to a TV or speaker"', '"AirPlay to a TV or speaker"'),
        (cut('                    var spotifyId by remember', '                    var aiKey by remember'), ''),
        ('"Progress in the pull-down"', '"Notices"'),
        without('UpdateSwitch'),
        ("KueSounds checks GitHub for new versions, and fetches the list of headphones from there when you open it.",
         "The list of headphones is fetched from GitHub when you open it."),
    ],
    'SoundMatch.kt': [
        ('import android.media.MediaCodec\nimport android.media.MediaExtractor\nimport android.media.MediaFormat\n', ''),
        ('import java.nio.ByteOrder\n', ''),
        (cut('        val ex = MediaExtractor()\n', '    /** [seconds] of [t] from [fromSec] in, handed to'),
         '        val local = Offline.fileFor(t) ?: Fixer.openCopy?.takeIf { it.first == t.id }?.second?.takeIf { it.exists() }\n'
         '        val far =\n'
         '            if (local != null) null\n'
         '            else Scanner.DriveSource(t.id, t.size, Google.tokenBlocking() ?: throw Drive.SignedOut())\n'
         '        val p = kue.parts.sounds.Piece.of(local, far, fromSec, seconds)\n'
         '        return Pcm(p.samples, p.length, p.rate, p.channels)\n'
         '    }\n\n'),
    ],
    'Ui.kt': [
        ('            KueSettings.Place("account", "Accounts and sources", "Spotify", "Spotify Client ID"),\n', ''),
        ('"Cast to a TV or speaker"', '"AirPlay to a TV or speaker"'),
        ('"Progress in the pull-down"', '"Notices"'),
    ],
}
