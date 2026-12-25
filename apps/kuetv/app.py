# v2026.12.25
import re

name = 'KueTV'
page = 0xFF0B1020
parts = ['google', 'media', 'films', 'pictures', 'speech', 'microphone', 'photos']
application = 'KueApp'
skip = ['HomeGuard', 'Vpn', 'VpnPage', 'Torrents', 'TorrentPart', 'Dlna', 'AutoSubs', 'Vlc', 'Picture']
saved = []
background = ['art.kquinn.kuetv.PlayerEngine.ready(kue.base.Phone.app)']
plist = {
    'NSMicrophoneUsageDescription': 'To search by voice.',
    'NSSpeechRecognitionUsageDescription': 'To turn what you say into a search.',
    'NSPhotoLibraryUsageDescription': 'To play the videos on this iPhone.',
    'UISupportedInterfaceOrientations': ['UIInterfaceOrientationPortrait', 'UIInterfaceOrientationLandscapeLeft',
                                         'UIInterfaceOrientationLandscapeRight'],
}
everywhere = [
    ('.nativeKeyEvent', '.asAndroid'),
    (re.compile(r'import androidx\.compose\.ui\.input\.key\.nativeKeyEvent\n'), ''),
    (re.compile(r'\n@(?:file:)?OptIn\(UnstableApi::class\)'), ''),
    (re.compile(r'\n *@OptIn\(UnstableApi::class\)'), ''),
    (re.compile(r'import androidx\.(?:annotation\.OptIn|media3\.common\.util\.UnstableApi)\n'), ''),
]


def cut(start, end):
    """Everything from START up to END, which stays."""
    return re.compile(re.escape(start) + '.*?(?=' + re.escape(end) + ')', re.S)


def drop(*names):
    """The lines that ask for these by their whole names."""
    return [(re.compile(r'import ' + re.escape(n) + r'\n'), '') for n in names]


edits = {
    # An iPhone has no aerial socket.
    'Aerial.kt': [
        (cut('    /** The TV\'s built-in tuner, or null when this device has none', '    private val plusOne = '),
         '    fun describe(context: Context): String = "an iPhone has no aerial"\n\n'
         '    fun available(context: Context): Boolean = false\n\n'
         '    fun name(context: Context): String? = null\n\n'
         '    fun open(context: Context): Boolean = false\n\n'),
        (cut('        val uri = Uri.parse("content://android.media.tv/displayNumber/$number")', '    }\n\n    /** "On Freely" on a Freely TV'),
         '        return false\n'),
    ] + drop('android.media.tv.TvContract', 'android.media.tv.TvInputInfo', 'android.media.tv.TvInputManager'),
    'Device.kt': [
        (cut('fun isTv(context: Context): Boolean {', '/**\n * Looks at what the TV itself can show'), 'fun isTv(context: Context): Boolean = false\n\n'),
        (cut('        val out = ArrayList<String>()\n        val manager = runCatching {', '    }\n}\n\n/** A Fire TV'), '        return emptyList()\n'),
        ('context.packageManager.hasSystemFeature("amazon.hardware.fire_tv")\n', 'false\n'),
    ] + drop('android.app.UiModeManager', 'android.media.tv.TvContract', 'android.media.tv.TvInputInfo', 'android.media.tv.TvInputManager'),
    'Engine.kt': [
        (re.compile(r'// DNS\n\n/\*\*.*?(?=// DRM\n)', re.S), ''),
        (re.compile(r'    /\*\* For the player: unlocks each channel with its own key.*?(?=\n\}\n\n// Stalker)', re.S), ''),
        (re.compile(r'    /\*\* Looked through at a time for the clock: .*?TS_PACKET_SIZE\n\n', re.S), ''),
        (re.compile(r'\n    /\*\* Opens what is played so that a place in it is found\. \*/\n    fun extractors\(\)[^\n]*\n'), ''),
        (re.compile(r'\n *\.setDrmSessionManagerProvider\(Drm\.provider\(http\)\)'), ''),
    ] + drop('androidx.media3.exoplayer.drm.DefaultDrmSessionManager', 'androidx.media3.exoplayer.drm.DrmSessionManager',
             'androidx.media3.exoplayer.drm.DrmSessionManagerProvider', 'androidx.media3.exoplayer.drm.FrameworkMediaDrm',
             'androidx.media3.exoplayer.drm.HttpMediaDrmCallback', 'androidx.media3.exoplayer.drm.LocalMediaDrmCallback',
             'androidx.media3.extractor.DefaultExtractorsFactory', 'androidx.media3.extractor.ts.TsExtractor',
             'androidx.media3.datasource.okhttp.OkHttpDataSource', 'okhttp3.Dns', 'okhttp3.dnsoverhttps.DnsOverHttps', 'java.net.InetAddress'),
    'KueApp.kt': [
        ('class KueApp : ICSOpenVPNApplication() {', 'class KueApp : Application() {'),
        ('import de.blinkt.openvpn.core.ICSOpenVPNApplication\n', ''),
        (re.compile(r'\n        // Posters and photos in memory:.*?\n        \}\n(?=    \})', re.S), '\n'),
        ('import coil3.memory.MemoryCache\n', ''),
    ],
    'Player.kt': [
        (re.compile(r'\n *InHand\.extractors\(\),'), ''),
        (re.compile(r'\n *\.setDrmSessionManagerProvider\(Drm\.provider\(http\)\)'), ''),
        ('ExoPlayer.Builder(context, SyncedRenderers(context))', 'ExoPlayer.Builder(context)'),
        ('DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)', 'NothingHeld()'),
        ('import androidx.media3.exoplayer.upstream.DefaultAllocator\n', ''),
    ],
    'PlayerChoices.kt': [
        ('    /** Puts the chosen look on a player\'s subtitles. */',
         '    /** The chosen look, in the words VLC is started with. */\n'
         '    fun vlcOptions(context: Context): List<String> {\n'
         '        val band = background(context) == 0\n'
         '        return listOf(\n'
         '            "--freetype-rel-fontsize=" + (18 / sizeScale[size(context)]).toInt(),\n'
         '            "--freetype-color=" + (colourValues[colour(context)] and 0xFFFFFF),\n'
         '            "--freetype-background-opacity=" + if (band) 204 else 0,\n'
         '            "--freetype-outline-thickness=" + if (band) 0 else 4,\n'
         '            "--sub-margin=" + (heightUp[height(context)] * 1080).toInt(),\n'
         '        )\n'
         '    }\n\n'
         '    /** Puts the chosen look on a player\'s subtitles. */'),
        (cut('/** The player\'s parts, with its sound moved by', '/** One of the sounds a stream carries:'), ''),
    ] + drop('androidx.media3.exoplayer.DefaultRenderersFactory', 'androidx.media3.exoplayer.ForwardingRenderer',
             'androidx.media3.exoplayer.Renderer', 'androidx.media3.exoplayer.audio.AudioCapabilities',
             'androidx.media3.exoplayer.audio.AudioSink', 'androidx.media3.exoplayer.audio.DefaultAudioSink',
             'androidx.media3.exoplayer.audio.ForwardingAudioSink', 'androidx.media3.exoplayer.text.TextOutput'),
    'PopUps.kt': [
        (cut('        val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager\n', '    }\n        .getOrDefault(emptyList())'), '        emptyList<Pair<String, String>>()\n'),
        (cut('        HomeGuard.pauseFor(10_000)\n        val ok = runCatching {\n            context.startActivity(\n                Intent(\n                        Intent.ACTION_VIEW,\n                        TvContract', '    }\n}\n'), '        return false\n'),
    ] + drop('android.media.tv.TvContract', 'android.media.tv.TvInputManager'),
    'Storage.kt': [
        (cut('        val stats = if (Build.VERSION.SDK_INT >= 26)', '    /** Opens the TV\'s own page for an app'), '        return emptyList()\n    }\n\n'),
    ] + drop('android.app.usage.StorageStatsManager'),
}
