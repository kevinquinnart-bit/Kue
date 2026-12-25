# v2026.12.25
import re

name = 'KueSounds'
parts = ['google', 'media', 'sounds', 'convert', 'tags', 'speech', 'homeshare', 'dropbox', 'spotify', 'airplay']
saved = ['Saved', 'Mark', 'Book', 'Account', 'Where', 'Clip', 'List', 'LibraryData', 'Named', 'Found', 'Station', 'Seen',
         'Stored', 'Show', 'Episode', 'Result', 'Entry', 'Track', 'Folder', 'AlbumFacts', 'BetterHome', 'Part', 'Rule']
skip = ['KueSoundsApp', 'KueWidget', 'KueWidgets', 'CastServer']
plist = {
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
}


def cut(start, end):
    """Everything from START up to END, which stays."""
    return re.compile(re.escape(start) + '.*?(?=' + re.escape(end) + ')', re.S)


edits = {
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
    'BookUi.kt': [
        (' · get it on Google Play', ' · get it on the App Store'),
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
    'NameSongUi.kt': [
        (cut('        val shareSound =', '        val start = '), ''),
        ('            else runCatching { shareSound.launch(CaptureService.question(context)) }\n', ''),
        (cut('                    item {\n                        Way(\n                            KueSettings.Icons.PHONE,',
             '                }\n                if (refused)'), ''),
        ("KueSounds needs the microphone for this. Allow it in the phone's Settings › Apps › KueSounds › Permissions.",
         'KueSounds needs the microphone for this. Allow it in Settings › Apps › KueSounds.'),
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
    'PlaybackService.kt': [
        ('import androidx.media3.cast.CastPlayer\nimport androidx.media3.cast.RemoteCastPlayer\n', ''),
        (cut('        val both: Player = runCatching {', '        session =\n'), '        val both: Player = player\n'),
    ],
    'PlayerUi.kt': [
        ('"Cast to a speaker or TV"', '"AirPlay to a speaker or TV"'),
        ('Words("Cast", 12', 'Words("AirPlay", 12'),
    ],
    'PodcastsUi.kt': [
        ('"Cast to a speaker or TV"', '"AirPlay to a speaker or TV"'),
    ],
    'SettingsUi.kt': [
        ('"Cast to a TV or speaker"', '"AirPlay to a TV or speaker"'),
        (cut('                    var spotifyId by remember', '                    var aiKey by remember'), ''),
        ('"Progress in the pull-down"', '"Notices"'),
    ],
    'SoundMatch.kt': [
        ('import android.media.MediaCodec\nimport android.media.MediaExtractor\nimport android.media.MediaFormat\n', ''),
        ('import java.nio.ByteOrder\n', ''),
        (cut('        val ex = MediaExtractor()\n', '    /** Asks AcoustID, at most'),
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
