package art.kquinn.kuephone

/**
 * Sorting every app into folders by kind (v1, 9 December 2026). Kevin: "I'd like all the apps I have installed sorted
 * into categories and then a folder added to screen like that". Folder names follow his Microsoft Launcher folders
 * where they match (News, AI, Google, Sport, Kue, Social Media, Shopping, Music & Video, Developer, Misc).
 *
 * How an app is placed, first match wins: the Kue apps; known apps and words in the app's own name or package;
 * whether the phone opens web pages with it (Browsers); the kind its maker declared to Android; any other Google app;
 * otherwise Misc. It is a starting sort: every folder can be changed afterwards.
 */
object Categories {
    /** What is known about one app, for sorting. [declared] is Android's category (-1 when the maker gave none). */
    data class Facts(val key: String, val label: String, val pkg: String, val declared: Int = -1, val game: Boolean = false, val browser: Boolean = false)

    /** A folder: its name, words found in package names, and whole words found in app names. */
    private class Rule(val name: String, val pkgs: List<String>, val words: List<String> = emptyList())

    // Android's own categories (ApplicationInfo.CATEGORY_*), kept as numbers so this runs in tests.
    private const val GAME = 0
    private const val AUDIO = 1
    private const val VIDEO = 2
    private const val IMAGE = 3
    private const val SOCIAL = 4
    private const val NEWS = 5
    private const val MAPS = 6
    private const val PRODUCTIVITY = 7
    private const val ACCESSIBILITY = 8

    /** The order folders are laid out on the home screen. */
    val ORDER = listOf(
        "Kue", "Phone & Messages", "Social Media", "News", "Sport", "AI", "Google", "Music & Video", "Photos & Camera",
        "Shopping", "Food & Drink", "Travel", "Money & Crypto", "Health & Fitness", "Post & Parcels", "Smart Home",
        "VPN & Security", "Browsers", "Office", "Developer", "Games", "Tools", "Misc",
    )

    private val rules = listOf(
        Rule(
            "Phone & Messages",
            listOf(".dialer", "android.contacts", ".contacts", "messaging", ".mms", "com.whatsapp", "org.thoughtcrime.securesms", "org.telegram", "com.viber", "com.facebook.orca", "com.skype", "com.textra", "callvault", "call.recorder"),
            listOf("phone", "contacts", "messages", "whatsapp", "signal", "telegram", "viber", "messenger", "dialer", "call vault"),
        ),
        Rule(
            "AI",
            listOf("com.anthropic", "com.openai", "android.apps.bard", "ai.perplexity", "com.microsoft.copilot", "ai.x.grok", "deepseek", "com.quora.poe", "com.google.android.apps.gemini", "mistral", "character.ai"),
            listOf("ai", "claude", "chatgpt", "gemini", "perplexity", "copilot", "grok", "deepseek", "gpt"),
        ),
        Rule(
            "Social Media",
            listOf("com.facebook.katana", "com.instagram", "com.twitter", "com.zhiliaoapp", "com.snapchat", "com.reddit", "com.linkedin", "com.pinterest", "org.joinmastodon", "xyz.blueskyweb", "com.discord", "com.tumblr", "com.bereal", "com.nextdoor"),
            listOf("facebook", "instagram", "threads", "tiktok", "snapchat", "reddit", "linkedin", "pinterest", "mastodon", "bluesky", "discord", "x"),
        ),
        Rule(
            "News",
            listOf("bbc.mobile.news", "bbc.news", "skynews", "sky.news", "rte.", ".guardian", "aljazeera", "android.apps.magazines", "com.ft.", "independent", "dailymail", "flipboard", "msn", "newsnow", "irishtimes", "thejournal"),
            listOf("news", "guardian", "times", "telegraph", "mirror", "independent", "journal", "headlines"),
        ),
        Rule(
            "Sport",
            listOf("bbc.sport", "skysports", "sky.sports", "fantasypremierleague", "premierleague", "espn", "onefootball", "livescore", "fotmob", "sofascore", "fantasyfootballscout", "fplreview", "fantasy", "pointpoacher", "routeone"),
            listOf("sport", "sports", "football", "fpl", "fantasy", "soccer", "scores", "premier", "league", "golf", "racing", "f1"),
        ),
        Rule(
            "Kue",
            listOf("art.kquinn."),
        ),
        Rule(
            "Music & Video",
            listOf("spotify", "google.android.youtube", "youtube", "netflix", "amazon.avod", "disney", "bbc.iplayer", "iplayer", "deezer", "shazam", "soundcloud", "tidal", "pocketcasts", "podcast", "stremio", "plex", "vlc", "mxtech", "itvx", "channel4", "my5", "rte.player", "tunein", "audible", "beatsbydre", "music"),
            listOf("music", "radio", "video", "tv", "player", "podcasts", "podcast", "films", "movies", "iplayer", "stream", "spotify", "youtube", "netflix"),
        ),
        Rule(
            "Photos & Camera",
            listOf("camera", "android.apps.photos", "gallery", "snapseed", "lightroom", "picsart", "vsco", "canva", "shutterfly", "photo"),
            listOf("camera", "photos", "gallery", "photo", "pictures"),
        ),
        Rule(
            "Shopping",
            listOf("com.amazon.mShop", "amazon.mshop", "com.ebay", "temu", "dhgate", "shein", "vinted", "argos", "tesco", "sainsburys", "asda", "ikea", "aliexpress", "etsy", "johnlewis", "currys", "depop", "lidl", "aldi", "boots", "superdrug", "next.android", "wish"),
            listOf("shop", "shopping", "amazon", "ebay", "temu", "argos", "tesco", "store", "deals", "vouchers"),
        ),
        Rule(
            "Food & Drink",
            listOf("justeat", "deliveroo", "ubereats", "caffenero", "costa", "starbucks", "mcdonalds", "greggs", "dominos", "toogoodtogo", "wetherspoon", "kfc", "nandos", "pizza", "subway"),
            listOf("food", "eats", "coffee", "cafe", "caffe", "nero", "costa", "restaurant", "recipes", "pizza", "deliveroo"),
        ),
        Rule(
            "Travel",
            listOf("com.ubercab", "ee.mtakso", "freenow", "mytaxi", "tfl", "citymapper", "trainline", "nationalrail", "android.apps.maps", "waze", "ryanair", "aerlingus", "easyjet", "britishairways", "booking", "airbnb", "ringgo", "justpark", "paybyphone", "com.bp.", "com.shell.", "addisonlee", "com.gettaxi", "com.limebike", "santander.cycles", "zipcar", "skyscanner", "expedia"),
            listOf("uber", "bolt", "taxi", "travel", "trains", "train", "bus", "maps", "parking", "airline", "flights", "fuel", "bp", "shell", "tfl", "cab"),
        ),
        Rule(
            "Money & Crypto",
            listOf("monzo", "starling", "revolut", "barclays", "hsbc", "lloyds", "natwest", "santander", "halifax", "nationwide", "aib.", "boi.", "bankofireland", "paypal", "com.transferwise", "io.metamask", "trustwallet", "wallet.crypto", "coinbase", "binance", "kraken", "phantom", "rabby", "uniswap", "ledger", "exodus", "zengo", "internetmoney", "pulsechain", "plsx", "com.chase", "amex", "klarna", "com.imaginecurve", "moneybox", "trading212", "freetrade"),
            listOf("bank", "banking", "wallet", "pay", "crypto", "money", "metamask", "coinbase", "binance", "trading", "invest", "finance", "pulse"),
        ),
        Rule(
            "Health & Fitness",
            listOf("nhs", "bupa", "myfitnesspal", "veryfit", "strava", "fitbit", "android.apps.fitness", "samsung.android.app.health", "garmin", "zepp", "com.calm.android", "headspace", "boots", "lloydspharmacy", "patientaccess", "livi", "babylon", "idv", "yoti"),
            listOf("nhs", "health", "fit", "fitness", "doctor", "pharmacy", "gp", "medical", "steps", "sleep", "workout", "veryfit"),
        ),
        Rule(
            "Post & Parcels",
            listOf("royalmail", "postoffice", "evri", "hermes", "dhl", "dpd", "com.ups.", "fedex", "parcelforce", "yodel", "inpost", "parcel"),
            listOf("post", "parcel", "parcels", "delivery", "royal", "evri", "dhl", "dpd", "ups", "fedex", "yodel", "tracking"),
        ),
        Rule(
            "Smart Home",
            listOf("tuya", "tplink", "tapo", "eufy", "oceanwing", "com.ringapp", "hivehome", "android.apps.chromecast", "philips.lighting", "hue", "smartthings", "amazon.dee", "alexa", "sonos", "smartlife", "meross", "govee", "switchbot", "kasa", "helium", "linxdot"),
            listOf("home", "smart", "tuya", "tapo", "eufy", "ring", "hive", "hue", "alexa", "camera hub", "helium"),
        ),
        Rule(
            "VPN & Security",
            listOf("vpn", "windscribe", "nordvpn", "expressvpn", "surfshark", "proton", "vpnify", "virustotal", "malwarebytes", "bitwarden", "onepassword", "lastpass", "authenticator", "authy", "android.apps.authenticator", "keepass", "aegis", "avast", "bitdefender", "kaspersky", "norton"),
            listOf("vpn", "security", "authenticator", "password", "passwords", "antivirus", "virus", "secure"),
        ),
        Rule(
            "Office",
            listOf("microsoft.office", "microsoft.teams", "outlook", "onenote", "notion", "todoist", "evernote", "dropbox", "onedrive", "zoom", "adobe", "pdf", "docusign", "trello", "slack", "android.keep", "android.apps.docs", "android.apps.tasks", "calendar"),
            listOf("office", "word", "excel", "powerpoint", "outlook", "teams", "notes", "notion", "docs", "sheets", "slides", "pdf", "scanner", "zoom", "slack", "calendar", "tasks", "keep"),
        ),
        Rule(
            "Developer",
            listOf("github", "termux", "scrcpy", "shizuku", "adb", "devcheck", "logcat", "cpuid", "aida64", "apkmirror", "fdroid", "obtainium", "magisk", "cloudflare", "vercel", "codeassist", "acode", "jetbrains", "android.settings"),
            listOf("github", "developer", "dev", "terminal", "termux", "scrcpy", "shizuku", "adb", "code", "settings", "debug", "apk"),
        ),
        Rule(
            "Tools",
            listOf("calculator", "deskclock", "clock", "weather", "files", "fileexplorer", "cxinventor", "filemanager", "torch", "flashlight", "level", "toolbag", "brother", "hp.printer", "printer", "scanner", "tile", "life360", "translate", "qr", "barcode", "compass", "recorder", "systemmanager", "cleaner"),
            listOf("calculator", "clock", "weather", "files", "file", "torch", "level", "tools", "toolbag", "printer", "print", "tile", "life360", "translate", "qr", "compass", "recorder", "manager", "explorer", "alarm", "timer"),
        ),
    )

    /** The folder an app belongs in. */
    fun folderOf(app: Facts): String {
        val pkg = app.pkg.lowercase()
        val words = app.label.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
        if (pkg.startsWith("art.kquinn.")) return "Kue"
        if (app.game || app.declared == GAME) return "Games"
        // Known apps by package first (most certain), then by the words of their name.
        rules.firstOrNull { r -> r.pkgs.any { pkg.contains(it.lowercase()) } }?.let { return it.name }
        rules.firstOrNull { r -> r.words.any { it in words } }?.let { return it.name }
        if (app.browser) return "Browsers"
        when (app.declared) {
            AUDIO, VIDEO -> return "Music & Video"
            IMAGE -> return "Photos & Camera"
            SOCIAL -> return "Social Media"
            NEWS -> return "News"
            MAPS -> return "Travel"
            PRODUCTIVITY -> return "Office"
            ACCESSIBILITY -> return "Tools"
        }
        if (pkg.startsWith("com.google.")) return "Google"
        return "Misc"
    }

    /** Every app sorted into folders, in [ORDER], each folder's apps A to Z. Empty folders are left out. */
    fun sort(apps: List<Facts>): List<Pair<String, List<Facts>>> {
        val groups = apps.groupBy { folderOf(it) }
        return ORDER.mapNotNull { name ->
            groups[name]?.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })?.let { name to it }
        }
    }

    /**
     * The home screen made from [apps] sorted into folders: a folder for every kind with two or more apps, a lone app
     * on its own. Apps already in the dock ([keep]) stay there and aren't repeated. Widgets, the dock and pop-up widgets
     * are kept as they were.
     */
    fun layoutFrom(old: Layout, apps: List<Facts>, shortcuts: List<String> = emptyList(), newId: () -> String): Layout {
        val inDock = old.dock.flatMap { if (it is FolderItem) it.apps else listOf((it as AppItem).key) }.toSet()
        val home = sort(apps.filter { it.key !in inDock }).map { (name, list) ->
            if (list.size == 1) AppItem(list[0].key) else FolderItem(newId(), name, list.map { it.key })
        }.toMutableList()
        // Web pages and shortcuts that were put on the home screen are kept, together, at the end.
        val shorts = shortcuts.filter { it !in inDock }.distinct()
        when (shorts.size) {
            0 -> {}
            1 -> home += AppItem(shorts[0])
            else -> home += FolderItem(newId(), "Shortcuts", shorts)
        }
        return old.copy(home = home)
    }
}
