# v2026.12.25
name = 'KueTV'
page = 0xFF0B1020
parts = ['google', 'media', 'films', 'pictures', 'speech', 'microphone', 'photos']
application = 'KueApp'
skip = ['HomeGuard', 'Vpn', 'VpnPage', 'Torrents', 'TorrentPart', 'Dlna', 'AutoSubs', 'Vlc', 'Picture', 'PhoneLink', 'Relay', 'TvStart']
given = ['DRIVE_CLIENT_ID', 'DRIVE_CLIENT_SECRET']
saved = []
plist = {
    'NSMicrophoneUsageDescription': 'To search by voice.',
    'NSSpeechRecognitionUsageDescription': 'To turn what you say into a search.',
    'NSPhotoLibraryUsageDescription': 'To play the videos on this iPhone.',
    'NSLocalNetworkUsageDescription': 'To find KueTV on your TV and keep the two in step.',
    'UISupportedInterfaceOrientations': ['UIInterfaceOrientationPortrait', 'UIInterfaceOrientationLandscapeLeft',
                                         'UIInterfaceOrientationLandscapeRight'],
}
everywhere = [
    ('.nativeKeyEvent', '.asAndroid'),
    (re.compile(r'import androidx\.compose\.ui\.input\.key\.nativeKeyEvent\n'), ''),
    (re.compile(r'\n@(?:file:)?OptIn\(UnstableApi::class\)'), ''),
    (re.compile(r'\n *@OptIn\([^()]*UnstableApi::class[^()]*\)'), ''),
    (re.compile(r'import androidx\.(?:annotation\.OptIn|media3\.common\.util\.UnstableApi)\n'), ''),
]

edits = {
    # An iPhone has no aerial socket.
    'Aerial.kt': [
        without('ways', 'isSystem', 'notAerial'),
        instead('tuner', '    fun tuner(context: Context): Any? = null'),
        instead('describe', '    fun describe(context: Context): String = "an iPhone has no aerial"'),
        instead('available', '    fun available(context: Context): Boolean = false'),
        instead('name', '    fun name(context: Context): String? = null'),
        instead('open', '    fun open(context: Context): Boolean = false'),
        instead('openChannel', '    fun openChannel(context: Context, number: Int): Boolean = false'),
    ] + drop('android.media.tv.TvContract', 'android.media.tv.TvInputInfo', 'android.media.tv.TvInputManager'),
    'Device.kt': [
        instead('isTv', 'fun isTv(context: Context): Boolean = false'),
        instead('isFire', 'fun isFire(context: Context): Boolean = false'),
        instead('TvProbe', 'object TvProbe {\n    fun lines(context: Context): List<String> = emptyList()\n}'),
    ] + drop('android.app.UiModeManager', 'android.media.tv.TvContract', 'android.media.tv.TvInputInfo', 'android.media.tv.TvInputManager'),
    'Engine.kt': [
        without('KueDns', 'Drm.provider', 'Drm.manager', 'InHand.LOOK', 'InHand.extractors'),
        # An iPhone's screen keeps its own time.
        instead('FrameRate.match', '    fun match(context: Context, fps: Float) {}'),
        instead('FrameRate.release', '    fun release(context: Context) {}'),
        without('activityOf'),
        (re.compile(r'\n *\.setDrmSessionManagerProvider\(Drm\.provider\(http\)\)'), ''),
    ] + drop('androidx.media3.exoplayer.drm.DefaultDrmSessionManager', 'androidx.media3.exoplayer.drm.DrmSessionManager',
             'androidx.media3.exoplayer.drm.DrmSessionManagerProvider', 'androidx.media3.exoplayer.drm.FrameworkMediaDrm',
             'androidx.media3.exoplayer.drm.HttpMediaDrmCallback', 'androidx.media3.exoplayer.drm.LocalMediaDrmCallback',
             'androidx.media3.extractor.DefaultExtractorsFactory', 'androidx.media3.extractor.ts.TsExtractor',
             'androidx.media3.datasource.okhttp.OkHttpDataSource', 'okhttp3.Dns', 'okhttp3.dnsoverhttps.DnsOverHttps', 'java.net.InetAddress'),
    'KueApp.kt': [
        ('        super.onCreate()\n', '        super.onCreate()\n        PlayerEngine.ready(this)\n'),
        ('class KueApp : ICSOpenVPNApplication() {', 'class KueApp : Application() {'),
        ('import de.blinkt.openvpn.core.ICSOpenVPNApplication\n', ''),
        (re.compile(r'\n        // Posters and photos in memory:.*?\n        \}\n(?=    \})', re.S), '\n'),
        ('import coil3.memory.MemoryCache\n', ''),
        ('Application.getProcessName()', 'packageName'),
    ],
    'MainActivity.kt': [
        without('startActivityForResult', 'startIntentSenderForResult'),
    ],
    'MainScreen.kt': [
        gone(re.compile(r'FocusRow\(\s*"DNS server"'), re.compile(r'FocusRow\(\s*"Make missing subtitles"'),
             re.compile(r'FocusRow\(\s*"Picture to suit what\'s on"'), re.compile(r'FocusRow\(\s*"Make the TV open KueTV"'),
             'if (guide) {'),
        ('below = "VLC can\'t pause or record"', 'below = "Standard uses VLC only for what an iPhone can\'t play"'),
    ],
    'SettingsPlan.kt': [
        ('            Page(VPN, KueSettings.Icons.PRIVACY),\n', ''),
    ],
    'SettingsIndex.kt': [
        (re.compile(r'            Entry\("(?:This TV|VPN)", .*?\),\n'), ''),
        (re.compile(r'            Entry\("[^"]*", "[^"]*", "(?:DNS server|Picture to suit what\'s on|Match the TV to the movie|Make the TV open KueTV)"\),\n'), ''),
    ],
    'Neighbours.kt': [
        ('            if (over != null) runCatching { over.bindSocket(socket) }\n', ''),
    ],
    'People.kt': [
        ('                claims\n                    .getAsJsonArray("P18")', '                claims\n                    ?.getAsJsonArray("P18")'),
    ],
    'PhoneSetup.kt': [
        instead('besideVpn', '        internal fun besideVpn(): Network? = null'),
        instead('activeAddress', '        private fun activeAddress(): String? = null'),
        without('beside', 'has', 'addressOn'),
        ('!it.isLoopback && !it.name.startsWith("tun")', 'it.name.startsWith("en")'),
    ],
    'PhoneShare.kt': [
        ('resolver.openAssetFileDescriptor(item.uri, "r")?.use { it.length }', 'resolver.openFileDescriptor(item.uri, "r")?.use { it.statSize }'),
    ],
    'Player.kt': [
        (re.compile(r'\n *InHand\.extractors\(\),'), ''),
        (re.compile(r'\n *\.setDrmSessionManagerProvider\(Drm\.provider\(http\)\)'), ''),
        ('ExoPlayer.Builder(context, SyncedRenderers(context))', 'ExoPlayer.Builder(context)'),
        ('DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)', 'NothingHeld()'),
        ('import androidx.media3.exoplayer.upstream.DefaultAllocator\n', ''),
        (re.compile(r' else \{\s*@Suppress\("DEPRECATION"\)\s*window\.decorView\.systemUiVisibility =.*?\n                (?:    )?\}(?=\n)', re.S), ''),
    ],
    'PlayerChoices.kt': [
        without('SyncedRenderers'),
        ('        val where =\n            root.stackTrace.take(6).joinToString(" < ") {\n'
         '                it.className.substringAfterLast(\'.\') + "." + it.methodName + ":" + it.lineNumber\n            }\n',
         '        val where = root.stackTraceToString().lines().drop(1).take(6).joinToString(" < ") { it.trim() }\n'),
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
    ] + drop('androidx.media3.exoplayer.DefaultRenderersFactory', 'androidx.media3.exoplayer.ForwardingRenderer',
             'androidx.media3.exoplayer.Renderer', 'androidx.media3.exoplayer.audio.AudioCapabilities',
             'androidx.media3.exoplayer.audio.DefaultAudioSink',
             'androidx.media3.exoplayer.audio.ForwardingAudioSink', 'androidx.media3.exoplayer.text.TextOutput'),
    'PopUps.kt': [
        instead('TvInputsHere', 'internal object TvInputsHere {\n'
                '    fun list(context: Context): List<Pair<String, String>> = emptyList()\n\n'
                '    fun open(context: Context, id: String): Boolean = false\n}'),
    ] + drop('android.media.tv.TvContract', 'android.media.tv.TvInputManager'),
    'Provider.kt': [
        (re.compile(r'\n *\.dns\(KueDns\)'), ''),
    ],
    'Shift.kt': [
        ('    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") private val lock = Object()', '    private val lock = kue.base.Gate()'),
    ],
    'Storage.kt': [
        instead('apps', '    fun apps(context: Context): List<App> = emptyList()'),
    ] + drop('android.app.usage.StorageStatsManager'),
    'StreamingSearch.kt': [
        (re.compile(r'            for \(info in list\) \{\n                val a = info\.activityInfo.*?\n            \}\n', re.S), ''),
    ],
    'Theme.kt': [
        (re.compile(r'        // Drawn by the device itself from the same picture as the app\'s icon\..*?bitmap\.asImageBitmap\(\)\n            \}\n', re.S), ''),
        ('Image(bitmap = mark, contentDescription', 'Image(androidx.compose.ui.res.painterResource(R.drawable.kuetv_mark), contentDescription'),
    ],
    'Trending.kt': [
        without('DeviceApps', 'Launcher'),
        ('else s.getAsJsonObject("image").let { it.get("original") ?: it.get("medium") }.asString', 'else s.getAsJsonObject("image")!!.let { it.get("original") ?: it.get("medium") }!!.asString'),
    ],
    'TvApps.kt': [
        instead('onTv', '    fun onTv(context: Context): Map<String, String> = emptyMap()'),
        instead('iconOf', '    private fun iconOf(context: Context, pkg: String): Bitmap? = null'),
        ('pm.getLeanbackLaunchIntentForPackage(pkg) ?: ', ''),
    ],
}
