package art.kquinn.kuephone

/**
 * Sorting every app into folders by kind (v3, 11 December 2026: the Play Store's own category for apps nothing else
 * places; UK mobile networks to Phone & Messages. v2: what the phone itself says each app does, many more
 * known apps, Kevin's own choices kept, and filing one app into its folder). First built 9 December 2026. Kevin: "I'd like all the apps I have installed sorted
 * into categories and then a folder added to screen like that". Folder names follow his Microsoft Launcher folders
 * where they match (News, AI, Google, Sport, Kue, Social Media, Shopping, Music & Video, Developer, Misc).
 *
 * How an app is placed, first match wins: the Kue apps; known apps and words in the app's own name or package;
 * whether the phone opens web pages with it (Browsers); the kind its maker declared to Android; any other Google app;
 * otherwise Misc. It is a starting sort: every folder can be changed afterwards.
 */
object Categories {
    /** What is known about one app, for sorting. [declared] is Android's category (-1 when the maker gave none). */
    data class Facts(
        val key: String, val label: String, val pkg: String, val declared: Int = -1, val game: Boolean = false, val browser: Boolean = false,
        /** What the phone says the app can do ([ROLE_DIAL] and the rest), read from Android by Apps. */
        val roles: Set<String> = emptySet(),
    )

    /** The phone and messaging folder (Kevin, 10 December 2026: "Combine all the phone apps into one"). */
    const val PHONE = "Phone & Messages"
    const val MISC = "Misc"

    /** Folders Kevin chose for apps himself, by package; they win over every rule here. Set by Phone. */
    var chosen: Map<String, String> = emptyMap()

    /** Each app's Play Store category ("SOCIAL"), "" when it isn't on the Play Store. Kept by [StoreLookup]. */
    var store: Map<String, String> = emptyMap()

    /**
     * The folder for a Play Store category, or null when it says too little (Lifestyle, Events, Parenting). Used only
     * for apps no name, package or Android category places, so nothing already placed moves.
     */
    fun storeFolder(category: String): String? = when {
        category.startsWith("GAME") -> "Games"
        else -> when (category) {
            "SOCIAL", "DATING" -> "Social Media"
            "NEWS_AND_MAGAZINES" -> "News"
            "SPORTS" -> "Sport"
            "MUSIC_AND_AUDIO", "VIDEO_PLAYERS", "ENTERTAINMENT", "COMICS" -> "Music & Video"
            "PHOTOGRAPHY", "ART_AND_DESIGN" -> "Photos & Camera"
            "SHOPPING", "BEAUTY" -> "Shopping"
            "FOOD_AND_DRINK" -> "Food & Drink"
            "TRAVEL_AND_LOCAL", "MAPS_AND_NAVIGATION", "AUTO_AND_VEHICLES" -> "Travel"
            "FINANCE" -> "Money & Crypto"
            "HEALTH_AND_FITNESS", "MEDICAL" -> "Health & Fitness"
            "HOUSE_AND_HOME" -> "Smart Home"
            "COMMUNICATION" -> PHONE
            "PRODUCTIVITY", "BUSINESS", "EDUCATION", "BOOKS_AND_REFERENCE" -> "Office"
            "TOOLS", "PERSONALIZATION", "WEATHER", "LIBRARIES_AND_DEMO" -> "Tools"
            else -> null
        }
    }

    // What an app can do, as Android reports it (Apps reads these). The order below is how much each one says.
    const val ROLE_MESSAGING = "messaging"
    const val ROLE_CONTACTS = "contacts"
    const val ROLE_DIAL = "dial"
    const val ROLE_SMS = "sms"
    const val ROLE_EMAIL = "email"
    const val ROLE_CALENDAR = "calendar"
    const val ROLE_FITNESS = "fitness"
    const val ROLE_MUSIC = "music"
    const val ROLE_GALLERY = "gallery"
    const val ROLE_MAPS = "maps"
    const val ROLE_CAMERA = "camera"
    const val ROLE_CALCULATOR = "calculator"
    const val ROLE_FILES = "files"
    const val ROLE_WEATHER = "weather"
    const val ROLE_MARKET = "market"
    const val ROLE_VIDEO = "video"
    const val ROLE_AUDIO = "audio"
    const val ROLE_IMAGE = "image"
    const val ROLE_PDF = "pdf"

    private val roleFolders = listOf(
        ROLE_MESSAGING to PHONE, ROLE_CONTACTS to PHONE, ROLE_DIAL to PHONE, ROLE_SMS to PHONE,
        ROLE_EMAIL to "Office", ROLE_CALENDAR to "Office", ROLE_FITNESS to "Health & Fitness", ROLE_MUSIC to "Music & Video",
        ROLE_GALLERY to "Photos & Camera", ROLE_MAPS to "Travel", ROLE_CAMERA to "Photos & Camera", ROLE_CALCULATOR to "Tools",
        ROLE_FILES to "Tools", ROLE_WEATHER to "Tools", ROLE_MARKET to "Developer", ROLE_VIDEO to "Music & Video",
        ROLE_AUDIO to "Music & Video", ROLE_IMAGE to "Photos & Camera", ROLE_PDF to "Office",
    )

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
            PHONE,
            listOf(
                ".dialer", "android.contacts", ".contacts", "messaging", ".mms", "com.whatsapp", "org.thoughtcrime.securesms", "org.telegram",
                "com.viber", "com.facebook.orca", "com.facebook.mlite", "com.skype", "com.textra", "callvault", "call.recorder", "truecaller",
                "threema", "com.imo.android", "jp.naver.line", "com.tencent.mm", "im.vector", "chat.simplex", "voicemail",
                // UK mobile networks (Kevin, 11 December 2026: put Smarty and giffgaff in the phone folder by hand).
                "giffgaff", "smarty", "uk.co.ee", "com.vodafone", "uk.co.o2", "o2.uk", "three.co.uk", "lebara", "lycamobile",
                "tescomobile", "voxi", "idmobile", "skymobile", "virginmobile",
            ),
            listOf(
                "phone", "contacts", "messages", "whatsapp", "signal", "telegram", "viber", "messenger", "dialer", "dialler", "call", "calls",
                "sms", "voicemail", "truecaller", "callvault", "giffgaff", "smarty", "vodafone", "o2", "ee", "lebara", "lyca", "voxi",
            ),
        ),
        Rule(
            "AI",
            listOf("com.anthropic", "com.openai", "android.apps.bard", "ai.perplexity", "com.microsoft.copilot", "ai.x.grok", "deepseek", "com.quora.poe", "com.google.android.apps.gemini", "mistral", "character.ai", "ai.character", "ai.inflection"),
            listOf("ai", "claude", "chatgpt", "gemini", "perplexity", "copilot", "grok", "deepseek", "gpt", "chatbot"),
        ),
        Rule(
            "Social Media",
            listOf("com.facebook.katana", "com.instagram", "com.twitter", "com.zhiliaoapp", "com.snapchat", "com.reddit", "com.linkedin", "com.pinterest", "org.joinmastodon", "xyz.blueskyweb", "com.discord", "com.tumblr", "com.bereal", "com.nextdoor", "com.quora.android"),
            listOf("facebook", "instagram", "threads", "tiktok", "snapchat", "reddit", "linkedin", "pinterest", "mastodon", "bluesky", "discord", "x", "quora", "nextdoor"),
        ),
        Rule(
            "News",
            listOf(
                "bbc.mobile.news", "bbc.news", "skynews", "sky.news", "rte.", ".guardian", "aljazeera", "android.apps.magazines", "com.ft.", "independent",
                "dailymail", "flipboard", "msn", "newsnow", "irishtimes", "thejournal", "thetimes", "telegraph", "economist", "reuters", "apnews",
                "nytimes", "com.cnn", "newsbreak", "standard.co", "inews", "gbnews",
            ),
            listOf("news", "guardian", "times", "telegraph", "mirror", "independent", "journal", "headlines", "economist", "reuters"),
        ),
        Rule(
            "Sport",
            listOf(
                "bbc.sport", "skysports", "sky.sports", "fantasypremierleague", "premierleague", "espn", "onefootball", "livescore", "fotmob", "sofascore",
                "fantasyfootballscout", "fplreview", "fantasy", "pointpoacher", "routeone", "com.fifa", "uefa", "com.dazn", "tntsports", "eurosport",
                "bet365", "betfair", "paddypower", "skybet", "williamhill", "ladbrokes", "betvictor", "com.nfl", "com.nba", "atptour",
            ),
            listOf("sport", "sports", "football", "fpl", "fantasy", "soccer", "scores", "premier", "league", "golf", "racing", "f1", "bet", "betting", "cricket", "rugby", "tennis", "boxing", "ufc", "gaa", "coral", "ladbrokes", "betfair"),
        ),
        Rule(
            "Kue",
            listOf("art.kquinn."),
        ),
        Rule(
            "Music & Video",
            listOf(
                "spotify", "google.android.youtube", "youtube", "netflix", "amazon.avod", "disney", "bbc.iplayer", "iplayer", "deezer", "shazam", "soundcloud",
                "tidal", "pocketcasts", "podcast", "stremio", "plex", "vlc", "mxtech", "itvx", "channel4", "my5", "rte.player", "tunein", "audible",
                "beatsbydre", "music", "tv.twitch", "amazon.mp3", "nowtv", "skygo", "britbox", "paramount", "uktv", "kodi", "xbmc", "smarttube",
                "newpipe", "jellyfin", "tivimate", "iptv", "radioplayer", "globalplayer", "bauer", "kodi",
            ),
            listOf("music", "radio", "video", "videos", "tv", "player", "podcasts", "podcast", "films", "movies", "iplayer", "stream", "spotify", "youtube", "netflix", "iptv", "kodi", "cinema", "songs", "karaoke", "fm", "twitch", "emby", "jellyfin", "plex"),
        ),
        Rule(
            "Photos & Camera",
            listOf("camera", "android.apps.photos", "gallery", "snapseed", "lightroom", "lrmobile", "photoshop", "picsart", "vsco", "canva", "shutterfly", "photo", "inshot", "remini", "faceapp", "pixlr", "facetune", "lemon.lv", "capcut"),
            listOf("camera", "photos", "gallery", "photo", "pictures", "selfie", "collage", "capcut"),
        ),
        Rule(
            "Shopping",
            listOf(
                "com.amazon.mShop", "amazon.mshop", "com.ebay", "temu", "dhgate", "shein", "vinted", "argos", "tesco", "sainsburys", "asda", "ikea",
                "aliexpress", "etsy", "johnlewis", "currys", "depop", "lidl", "aldi", "boots", "superdrug", "next.android", "wish", "zalando", "asos",
                "primark", "uniqlo", "jdsports", "screwfix", "toolstation", "wickes", "ocado", "iceland", "morrisons", "waitrose", "marksandspencer",
                "groupon", "wowcher", "quidco", "topcashback", "nectar", "clubcard", "very.co", "matalan", "tkmaxx", "decathlon", "halfords",
            ),
            listOf("shop", "shopping", "amazon", "ebay", "temu", "argos", "tesco", "store", "deals", "vouchers", "cashback", "rewards", "groceries", "supermarket", "outlet", "sainsbury", "asda", "lidl", "aldi"),
        ),
        Rule(
            "Food & Drink",
            listOf(
                "justeat", "deliveroo", "ubereats", "ubercab.eats", "caffenero", "costa", "starbucks", "mcdonalds", "greggs", "dominos", "toogoodtogo",
                "wetherspoon", "kfc", "nandos", "pizza", "subway", "burgerking", "wagamama", "papajohns", "gousto", "hellofresh", "leon.",
            ),
            listOf("food", "eats", "coffee", "cafe", "caffe", "nero", "costa", "restaurant", "recipes", "pizza", "deliveroo", "pret", "takeaway", "kitchen", "burger", "bakery", "pub", "drinks"),
        ),
        Rule(
            "Travel",
            listOf(
                "com.ubercab", "ee.mtakso", "freenow", "mytaxi", "tfl", "citymapper", "trainline", "nationalrail", "android.apps.maps", "waze", "ryanair",
                "aerlingus", "easyjet", "britishairways", "booking", "airbnb", "ringgo", "justpark", "paybyphone", "com.bp.", "com.shell.", "addisonlee",
                "com.gettaxi", "com.limebike", "santander.cycles", "zipcar", "skyscanner", "expedia", "trainpal", "nationalexpress", "megabus", "flixbus",
                "eurostar", "jet2", "wizzair", "com.tui", "lastminute", "trivago", "kayak", "com.hopper", "tripadvisor", "heathrow", "gatwick", "osmand", "sygic",
                "here.app", "theaa", "zapmap", "podpoint", "ionity", "ridedott", "com.tier", "voiapp", "gwr", "lner", "avanti",
            ),
            listOf("uber", "bolt", "taxi", "travel", "trains", "train", "bus", "maps", "parking", "airline", "flights", "fuel", "bp", "shell", "tfl", "cab", "rail", "railcard", "airport", "airways", "hotel", "hotels", "holiday", "holidays", "journey", "tube", "coach", "ferry", "satnav", "navigation", "car", "cars"),
        ),
        Rule(
            "Money & Crypto",
            listOf(
                "monzo", "starling", "revolut", "barclays", "hsbc", "lloyds", "natwest", "santander", "halifax", "nationwide", "aib.", "boi.", "bankofireland",
                "paypal", "com.transferwise", "io.metamask", "trustwallet", "wallet.crypto", "coinbase", "binance", "kraken", "phantom", "rabby", "uniswap",
                "ledger", "exodus", "zengo", "internetmoney", "pulsechain", "plsx", "com.chase", "amex", "klarna", "com.imaginecurve", "moneybox", "trading212",
                "freetrade", "firstdirect", "tsb", "metrobank", "virginmoney", "creditkarma", "clearscore", "experian", "equifax", "vanguard", "hargreaves",
                "etoro", "plus500", "kucoin", "bybit", "okx", "bitget", "com.gemini.android", "co.mona", "hmrc", "clearpay", "zopa", "chip.", "plum.",
            ),
            listOf("bank", "banking", "wallet", "pay", "crypto", "money", "metamask", "coinbase", "binance", "trading", "invest", "finance", "pulse", "credit", "loan", "savings", "tax", "pension", "stocks", "budget", "cash", "paypal", "hmrc"),
        ),
        Rule(
            "Health & Fitness",
            listOf(
                "nhs", "bupa", "myfitnesspal", "veryfit", "strava", "fitbit", "android.apps.fitness", "samsung.android.app.health", "garmin", "zepp",
                "com.calm.android", "headspace", "boots", "lloydspharmacy", "patientaccess", "livi", "babylon", "idv", "yoti", "huawei.health",
                "xiaomi.wearable", "amazfit", "fi.polar", "whoop", "ouraring", "sleepcycle", "pushdoctor", "flo.", "couchto5k", "health",
            ),
            listOf("nhs", "health", "fit", "fitness", "doctor", "pharmacy", "gp", "medical", "steps", "sleep", "workout", "veryfit", "run", "running", "walk", "walking", "yoga", "diet", "meditation", "wellbeing", "heart", "dentist", "hospital", "pedometer"),
        ),
        Rule(
            "Post & Parcels",
            listOf("royalmail", "postoffice", "evri", "hermes", "dhl", "dpd", "com.ups.", "fedex", "parcelforce", "yodel", "inpost", "parcel", "parcelsapp", "17track", "aftership"),
            listOf("post", "parcel", "parcels", "delivery", "royal", "evri", "dhl", "dpd", "ups", "fedex", "yodel", "tracking", "tracker"),
        ),
        Rule(
            "Smart Home",
            listOf(
                "tuya", "tplink", "tapo", "eufy", "oceanwing", "com.ringapp", "hivehome", "android.apps.chromecast", "philips.lighting", "hue", "smartthings",
                "amazon.dee", "alexa", "sonos", "smartlife", "meross", "govee", "switchbot", "kasa", "helium", "linxdot", "ezviz", "imou", "reolink",
                "immedia.blink", "wizconnected", "lifx", "yeelight", "mihome", "smarthome", "homeassistant", "ewelink", "coolkit", "broadlink", "ecovacs",
                "roborock", "dreame", "irobot", "dyson", "thinq", "vesync",
            ),
            listOf("home", "smart", "tuya", "tapo", "eufy", "ring", "hive", "hue", "alexa", "camera hub", "helium", "remote", "doorbell", "cctv", "lights", "plug", "vacuum", "robot", "thermostat"),
        ),
        Rule(
            "VPN & Security",
            listOf(
                "vpn", "windscribe", "nordvpn", "expressvpn", "surfshark", "proton", "vpnify", "virustotal", "malwarebytes", "bitwarden", "onepassword",
                "lastpass", "authenticator", "authy", "android.apps.authenticator", "keepass", "aegis", "avast", "bitdefender", "kaspersky", "norton",
                "dashlane", "android_apps.keeper", "enpass", "nordpass", "mullvad", "privateinternetaccess", "cyberghost", "tunnelbear", "hotspotshield", "adguard",
                "nextdns", "blokada", "rethinkdns", "netguard", "torproject",
            ),
            listOf("vpn", "security", "authenticator", "password", "passwords", "antivirus", "virus", "secure", "privacy", "adblock", "blocker", "firewall", "2fa"),
        ),
        Rule(
            "Office",
            listOf(
                "microsoft.office", "microsoft.teams", "outlook", "onenote", "notion", "todoist", "evernote", "dropbox", "onedrive", "zoom", "adobe", "pdf",
                "docusign", "trello", "slack", "android.keep", "android.apps.docs", "android.apps.tasks", "calendar", "wps", "libreoffice", "collabora",
                "asana", "clickup", "realtimeboard", ".mail", "email", "bluemail", "readdle.spark", "fastmail", "obsidian", "joplin", "ticktick", "anydo",
            ),
            listOf("office", "word", "excel", "powerpoint", "outlook", "teams", "notes", "notion", "docs", "sheets", "slides", "pdf", "scanner", "zoom", "slack", "calendar", "tasks", "keep", "mail", "email", "inbox", "planner", "reminders", "documents", "scan", "todo"),
        ),
        Rule(
            "Developer",
            listOf("github", "termux", "scrcpy", "shizuku", "adb", "devcheck", "logcat", "cpuid", "aida64", "apkmirror", "fdroid", "obtainium", "magisk", "cloudflare", "vercel", "codeassist", "acode", "jetbrains", "android.settings", "termius", "juicessh", "replit", "stackexchange", "postman", "aurora.store", "apkpure"),
            listOf("github", "developer", "dev", "terminal", "termux", "scrcpy", "shizuku", "adb", "code", "settings", "debug", "apk", "ssh", "git", "linux", "root"),
        ),
        Rule(
            "Tools",
            listOf(
                "calculator", "deskclock", "clock", "weather", "files", "fileexplorer", "cxinventor", "filemanager", "torch", "flashlight", "level", "toolbag",
                "brother", "hp.printer", "printer", "scanner", "tile", "life360", "translate", "qr", "barcode", "compass", "recorder", "systemmanager",
                "cleaner", "com.android.stk", "documentsui", "providers.downloads", "swiftkey", "launcher", "zedge", "kwgt", "klwp", "speedtest", "ookla",
                "accubattery", "magnifier", "deepl", "giffgaff", "vodafone", "lebara", "lycamobile", "voxi", "smarty", "android.wallpaper", "themes",
            ),
            listOf(
                "calculator", "clock", "weather", "files", "file", "torch", "level", "tools", "toolbag", "printer", "print", "tile", "life360", "translate",
                "qr", "compass", "recorder", "manager", "explorer", "alarm", "timer", "sim", "toolkit", "download", "downloads", "backup", "cleaner",
                "battery", "speedtest", "wifi", "bluetooth", "nfc", "keyboard", "launcher", "theme", "themes", "wallpaper", "wallpapers", "widget", "widgets",
                "magnifier", "ruler", "measure", "converter", "dictionary", "giffgaff", "vodafone", "lebara", "voxi", "smarty", "o2", "ee", "three",
            ),
        ),
        // Last, so it only takes what nothing above did: the Play Store and any other app named Google.
        Rule(
            "Google",
            listOf("com.android.vending"),
            listOf("google"),
        ),
    )

    /** Package words of five or more letters (no dots), for finding a known app by the name it shows. */
    private val brands: List<Pair<String, String>> = rules.flatMap { r ->
        r.pkgs.map { it.lowercase() }.filter { it.length >= 5 && it.all { c -> c.isLetter() } }.map { it to r.name }
    }

    /** The folder an app belongs in. */
    fun folderOf(app: Facts): String {
        val pkg = app.pkg.lowercase()
        val words = app.label.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
        if (pkg.startsWith("art.kquinn.")) return "Kue"
        chosen[app.pkg]?.let { return it }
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
        // What would have been Misc (Kevin, 10 December 2026: "Seems to have missed a lot"): a known name inside the name
        // shown ("SmartLife" holds "smartlife"), then what the phone itself says the app does.
        val squashed = app.label.lowercase().filter { it.isLetter() }
        brands.firstOrNull { (b, _) -> squashed.contains(b) }?.let { return it.second }
        // What its Play Store page says it is (Kevin, 11 December 2026: "check what the apps are for").
        store[app.pkg]?.let { storeFolder(it) }?.let { return it }
        roleFolders.firstOrNull { (role, _) -> role in app.roles }?.let { return it.second }
        return MISC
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
        val inDock = old.dock.flatMap { it.keysIn() }.toSet()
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

    // ---- Filing apps into folders on the home screen (Kevin, 10 December 2026) --------------------------------------

    /** The folder on the home screen or dock called [name] (any case), if there is one. */
    fun folderNamed(l: Layout, name: String): FolderItem? =
        (l.dock + l.home).filterIsInstance<FolderItem>().firstOrNull { it.name.trim().equals(name.trim(), true) }

    /**
     * Puts the app [key] in the folder called [kind] ("Upon installation of new app give the category and have the user
     * accept it"). With no such folder, a new one is made (id [folderId]) where the app was, or at the end (in the Kue
     * card's rows when [card]). The new folder takes new apps of its kind by itself, so it stays a folder with one app.
     */
    fun file(l: Layout, key: String, kind: String, folderId: String, card: Boolean): Layout {
        folderNamed(l, kind)?.let { f -> return if (key in f.apps) l else l.addToFolder(key, f.id) }
        val made = FolderItem(folderId, kind, listOf(key), smart = if (kind in ORDER) kind else "")
        val appId = AppItem(key).id
        if (l.where(appId) != null) {
            val r = l.replace(appId, made)
            return r.copy(
                spots = l.spots[appId]?.let { r.spots - appId + (folderId to it) } ?: r.spots,
                cardItems = r.cardItems.map { if (it == appId) folderId else it },
            )
        }
        val gone = l.takeOut(key)
        val with = gone.copy(home = gone.home + made)
        return if (card) with.intoCard(folderId) else with
    }

    /**
     * Moves each app in [moves] (its key and the folder it belongs in) to that folder: into the folder of that name when
     * there is one; two or more going to a kind with no folder get a new folder together; one alone sits on its own
     * (in the Kue card's rows when [card]), as the sort does.
     */
    fun refile(l: Layout, moves: List<Pair<String, String>>, card: Boolean, newId: () -> String): Layout {
        var out = l
        for ((kind, keys) in moves.groupBy({ it.second }, { it.first })) {
            val f = folderNamed(out, kind)
            out = when {
                f != null -> keys.fold(out) { acc, k -> acc.addToFolder(k, f.id) }
                keys.size >= 2 -> {
                    val gone = keys.fold(out) { acc, k -> acc.takeOut(k) }
                    val made = FolderItem(newId(), kind, keys)
                    gone.copy(home = gone.home + made).let { if (card) it.intoCard(made.id) else it }
                }
                else -> {
                    val gone = out.takeOut(keys[0])
                    val item = AppItem(keys[0])
                    if (card) gone.intoCard(item.id, item) else gone.addApp(keys[0])
                }
            }
        }
        return out
    }

    /** The names the phone folders have gone by on Kevin's screen. */
    private val phoneNames = setOf("phone & contacts", "phone & messages", "phone", "phone & messaging", "messages")

    /**
     * Every phone and messaging folder made one, called [PHONE] (Kevin, 10 December 2026: "Combine all the phone apps
     * into one"). The first found, the dock's before the home screen's, keeps its place and takes the others' apps.
     */
    fun mergePhone(l: Layout): Layout {
        val all = (l.dock + l.home).filterIsInstance<FolderItem>().filter { it.name.trim().lowercase() in phoneNames || it.smart == PHONE }
        val keep = all.firstOrNull() ?: return l
        val gone = all.drop(1).map { it.id }.toSet()
        val out = l.copy(
            home = l.home.filter { it.id !in gone }, dock = l.dock.filter { it.id !in gone },
            cardItems = l.cardItems - gone, spots = l.spots - gone,
        )
        return out.replace(keep.id, keep.copy(name = PHONE, apps = all.flatMap { it.apps }.distinct()))
    }
}
