// v2026.12.25
package art.kquinn.kuephone

/**
 * Sorting every app into folders by kind (News, AI, Google, Sport, Kue, Social Media, Shopping, Music & Video and the
 * rest). How an app is placed, first match wins: the Kue apps; known apps and words in the app's own name or package;
 * whether the phone opens web pages with it (Browsers); the kind its maker declared to Android; any other Google app;
 * otherwise Misc. It is a starting sort: every folder can be changed afterwards.
 */
object Categories {
    /** More AI apps the Ask AI button can open, beside [Search.AI]. */
    val AI_APPS = setOf("ai.x.grok", "com.deepseek.chat", "com.poe.android", "ai.mistral.chat", "com.quora.poe")

    /** What is known about one app, for sorting. [declared] is Android's category (-1 when the maker gave none). */
    data class Facts(
        val key: String,
        val label: String,
        val pkg: String,
        val declared: Int = -1,
        val game: Boolean = false,
        val browser: Boolean = false,
        /** What the phone says the app can do ([ROLE_DIAL] and the rest), read from Android by Apps. */
        val roles: Set<String> = emptySet(),
    )

    /** The phone and messaging folder. */
    const val PHONE = "Phone & Messages"
    const val MISC = "Misc"

    /** Folders; they win over every rule here. Set by Phone. */
    var chosen: Map<String, String> = emptyMap()

    /** Each app's Play Store category ("SOCIAL"), "" when it isn't on the Play Store. Kept by [StoreLookup]. */
    var store: Map<String, String> = emptyMap()

    /**
     * The folder for a Play Store category, or null when it says too little (Lifestyle, Events, Parenting). Used only
     * for apps no name, package or Android category places, so nothing already placed moves.
     */
    fun storeFolder(category: String): String? =
        when {
            category.startsWith("GAME") -> "Games"
            else ->
                when (category) {
                    "SOCIAL",
                    "DATING" -> "Social Media"
                    "NEWS_AND_MAGAZINES" -> "News"
                    "SPORTS" -> "Sport"
                    "MUSIC_AND_AUDIO",
                    "VIDEO_PLAYERS",
                    "ENTERTAINMENT",
                    "COMICS" -> "Music & Video"
                    "PHOTOGRAPHY",
                    "ART_AND_DESIGN" -> "Photos & Camera"
                    "SHOPPING",
                    "BEAUTY" -> "Shopping"
                    "FOOD_AND_DRINK" -> "Food & Drink"
                    "TRAVEL_AND_LOCAL",
                    "MAPS_AND_NAVIGATION",
                    "AUTO_AND_VEHICLES" -> "Travel"
                    "FINANCE" -> "Money & Crypto"
                    "HEALTH_AND_FITNESS",
                    "MEDICAL" -> "Health & Fitness"
                    "HOUSE_AND_HOME" -> "Smart Home"
                    "COMMUNICATION" -> PHONE
                    "PRODUCTIVITY",
                    "BUSINESS",
                    "EDUCATION",
                    "BOOKS_AND_REFERENCE" -> "Office"
                    "TOOLS",
                    "PERSONALIZATION",
                    "WEATHER",
                    "LIBRARIES_AND_DEMO" -> "Tools"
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

    private val roleFolders =
        listOf(
            ROLE_MESSAGING to PHONE,
            ROLE_CONTACTS to PHONE,
            ROLE_DIAL to PHONE,
            ROLE_SMS to PHONE,
            ROLE_EMAIL to "Office",
            ROLE_CALENDAR to "Office",
            ROLE_FITNESS to "Health & Fitness",
            ROLE_MUSIC to "Music & Video",
            ROLE_GALLERY to "Photos & Camera",
            ROLE_MAPS to "Travel",
            ROLE_CAMERA to "Photos & Camera",
            ROLE_CALCULATOR to "Tools",
            ROLE_FILES to "Tools",
            ROLE_WEATHER to "Tools",
            ROLE_MARKET to "Developer",
            ROLE_VIDEO to "Music & Video",
            ROLE_AUDIO to "Music & Video",
            ROLE_IMAGE to "Photos & Camera",
            ROLE_PDF to "Office",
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
    val ORDER =
        listOf(
            "Kue",
            "Phone & Messages",
            "Social Media",
            "News",
            "Sport",
            "AI",
            "Google",
            "Music & Video",
            "Photos & Camera",
            "Shopping",
            "Food & Drink",
            "Travel",
            "Money & Crypto",
            "Health & Fitness",
            "Post & Parcels",
            "Smart Home",
            "VPN & Security",
            "Browsers",
            "Office",
            "Developer",
            "Games",
            "Tools",
            "Misc",
        )

    private val rules =
        listOf(
            Rule(
                PHONE,
                listOf(
                    ".dialer",
                    "android.contacts",
                    ".contacts",
                    "messaging",
                    ".mms",
                    "com.whatsapp",
                    "org.thoughtcrime.securesms",
                    "org.telegram",
                    "com.viber",
                    "com.facebook.orca",
                    "com.facebook.mlite",
                    "com.skype",
                    "com.textra",
                    "callvault",
                    "call.recorder",
                    "truecaller",
                    "threema",
                    "com.imo.android",
                    "jp.naver.line",
                    "com.tencent.mm",
                    "im.vector",
                    "chat.simplex",
                    "voicemail",
                    // UK mobile networks.
                    "giffgaff",
                    "smarty",
                    "uk.co.ee",
                    "com.vodafone",
                    "uk.co.o2",
                    "o2.uk",
                    "three.co.uk",
                    "lebara",
                    "lycamobile",
                    "tescomobile",
                    "voxi",
                    "idmobile",
                    "skymobile",
                    "virginmobile",
                ),
                listOf(
                    "phone",
                    "contacts",
                    "messages",
                    "whatsapp",
                    "signal",
                    "telegram",
                    "viber",
                    "messenger",
                    "dialer",
                    "dialler",
                    "call",
                    "calls",
                    "sms",
                    "voicemail",
                    "truecaller",
                    "callvault",
                    "giffgaff",
                    "smarty",
                    "vodafone",
                    "o2",
                    "ee",
                    "lebara",
                    "lyca",
                    "voxi",
                ),
            ),
            Rule(
                "AI",
                listOf(
                    "com.anthropic",
                    "com.openai",
                    "android.apps.bard",
                    "ai.perplexity",
                    "com.microsoft.copilot",
                    "ai.x.grok",
                    "deepseek",
                    "com.quora.poe",
                    "com.google.android.apps.gemini",
                    "mistral",
                    "character.ai",
                    "ai.character",
                    "ai.inflection",
                ),
                listOf(
                    "ai",
                    "claude",
                    "chatgpt",
                    "gemini",
                    "perplexity",
                    "copilot",
                    "grok",
                    "deepseek",
                    "gpt",
                    "chatbot",
                ),
            ),
            Rule(
                "Social Media",
                listOf(
                    "com.facebook.katana",
                    "com.instagram",
                    "com.twitter",
                    "com.zhiliaoapp",
                    "com.snapchat",
                    "com.reddit",
                    "com.linkedin",
                    "com.pinterest",
                    "org.joinmastodon",
                    "xyz.blueskyweb",
                    "com.discord",
                    "com.tumblr",
                    "com.bereal",
                    "com.nextdoor",
                    "com.quora.android",
                ),
                listOf(
                    "facebook",
                    "instagram",
                    "threads",
                    "tiktok",
                    "snapchat",
                    "reddit",
                    "linkedin",
                    "pinterest",
                    "mastodon",
                    "bluesky",
                    "discord",
                    "x",
                    "quora",
                    "nextdoor",
                ),
            ),
            Rule(
                "News",
                listOf(
                    "bbc.mobile.news",
                    "bbc.news",
                    "skynews",
                    "sky.news",
                    "rte.",
                    ".guardian",
                    "aljazeera",
                    "android.apps.magazines",
                    "com.ft.",
                    "independent",
                    "dailymail",
                    "flipboard",
                    "msn",
                    "newsnow",
                    "irishtimes",
                    "thejournal",
                    "thetimes",
                    "telegraph",
                    "economist",
                    "reuters",
                    "apnews",
                    "nytimes",
                    "com.cnn",
                    "newsbreak",
                    "standard.co",
                    "inews",
                    "gbnews",
                ),
                listOf(
                    "news",
                    "guardian",
                    "times",
                    "telegraph",
                    "mirror",
                    "independent",
                    "journal",
                    "headlines",
                    "economist",
                    "reuters",
                ),
            ),
            Rule(
                "Sport",
                listOf(
                    "bbc.sport",
                    "skysports",
                    "sky.sports",
                    "fantasypremierleague",
                    "premierleague",
                    "espn",
                    "onefootball",
                    "livescore",
                    "fotmob",
                    "sofascore",
                    "fantasyfootballscout",
                    "fplreview",
                    "fantasy",
                    "pointpoacher",
                    "routeone",
                    "com.fifa",
                    "uefa",
                    "com.dazn",
                    "tntsports",
                    "eurosport",
                    "bet365",
                    "betfair",
                    "paddypower",
                    "skybet",
                    "williamhill",
                    "ladbrokes",
                    "betvictor",
                    "com.nfl",
                    "com.nba",
                    "atptour",
                ),
                listOf(
                    "sport",
                    "sports",
                    "football",
                    "fpl",
                    "fantasy",
                    "soccer",
                    "scores",
                    "premier",
                    "league",
                    "golf",
                    "racing",
                    "f1",
                    "bet",
                    "betting",
                    "cricket",
                    "rugby",
                    "tennis",
                    "boxing",
                    "ufc",
                    "gaa",
                    "coral",
                    "ladbrokes",
                    "betfair",
                ),
            ),
            Rule(
                "Kue",
                listOf("art.kquinn."),
            ),
            Rule(
                "Music & Video",
                listOf(
                    "spotify",
                    "google.android.youtube",
                    "youtube",
                    "netflix",
                    "amazon.avod",
                    "disney",
                    "bbc.iplayer",
                    "iplayer",
                    "deezer",
                    "shazam",
                    "soundcloud",
                    "tidal",
                    "pocketcasts",
                    "podcast",
                    "stremio",
                    "plex",
                    "vlc",
                    "mxtech",
                    "itvx",
                    "channel4",
                    "my5",
                    "rte.player",
                    "tunein",
                    "audible",
                    "beatsbydre",
                    "music",
                    "tv.twitch",
                    "amazon.mp3",
                    "nowtv",
                    "skygo",
                    "britbox",
                    "paramount",
                    "uktv",
                    "kodi",
                    "xbmc",
                    "smarttube",
                    "newpipe",
                    "jellyfin",
                    "tivimate",
                    "iptv",
                    "radioplayer",
                    "globalplayer",
                    "bauer",
                    "kodi",
                ),
                listOf(
                    "music",
                    "radio",
                    "video",
                    "videos",
                    "tv",
                    "player",
                    "podcasts",
                    "podcast",
                    "films",
                    "movies",
                    "iplayer",
                    "stream",
                    "spotify",
                    "youtube",
                    "netflix",
                    "iptv",
                    "kodi",
                    "cinema",
                    "songs",
                    "karaoke",
                    "fm",
                    "twitch",
                    "emby",
                    "jellyfin",
                    "plex",
                ),
            ),
            Rule(
                "Photos & Camera",
                listOf(
                    "camera",
                    "android.apps.photos",
                    "gallery",
                    "snapseed",
                    "lightroom",
                    "lrmobile",
                    "photoshop",
                    "picsart",
                    "vsco",
                    "canva",
                    "shutterfly",
                    "photo",
                    "inshot",
                    "remini",
                    "faceapp",
                    "pixlr",
                    "facetune",
                    "lemon.lv",
                    "capcut",
                ),
                listOf("camera", "photos", "gallery", "photo", "pictures", "selfie", "collage", "capcut"),
            ),
            Rule(
                "Shopping",
                listOf(
                    "com.amazon.mShop",
                    "amazon.mshop",
                    "com.ebay",
                    "temu",
                    "dhgate",
                    "shein",
                    "vinted",
                    "argos",
                    "tesco",
                    "sainsburys",
                    "asda",
                    "ikea",
                    "aliexpress",
                    "etsy",
                    "johnlewis",
                    "currys",
                    "depop",
                    "lidl",
                    "aldi",
                    "boots",
                    "superdrug",
                    "next.android",
                    "wish",
                    "zalando",
                    "asos",
                    "primark",
                    "uniqlo",
                    "jdsports",
                    "screwfix",
                    "toolstation",
                    "wickes",
                    "ocado",
                    "iceland",
                    "morrisons",
                    "waitrose",
                    "marksandspencer",
                    "groupon",
                    "wowcher",
                    "quidco",
                    "topcashback",
                    "nectar",
                    "clubcard",
                    "very.co",
                    "matalan",
                    "tkmaxx",
                    "decathlon",
                    "halfords",
                ),
                listOf(
                    "shop",
                    "shopping",
                    "amazon",
                    "ebay",
                    "temu",
                    "argos",
                    "tesco",
                    "store",
                    "deals",
                    "vouchers",
                    "cashback",
                    "rewards",
                    "groceries",
                    "supermarket",
                    "outlet",
                    "sainsbury",
                    "asda",
                    "lidl",
                    "aldi",
                ),
            ),
            Rule(
                "Food & Drink",
                listOf(
                    "justeat",
                    "deliveroo",
                    "ubereats",
                    "ubercab.eats",
                    "caffenero",
                    "costa",
                    "starbucks",
                    "mcdonalds",
                    "greggs",
                    "dominos",
                    "toogoodtogo",
                    "wetherspoon",
                    "kfc",
                    "nandos",
                    "pizza",
                    "subway",
                    "burgerking",
                    "wagamama",
                    "papajohns",
                    "gousto",
                    "hellofresh",
                    "leon.",
                ),
                listOf(
                    "food",
                    "eats",
                    "coffee",
                    "cafe",
                    "caffe",
                    "nero",
                    "costa",
                    "restaurant",
                    "recipes",
                    "pizza",
                    "deliveroo",
                    "pret",
                    "takeaway",
                    "kitchen",
                    "burger",
                    "bakery",
                    "pub",
                    "drinks",
                ),
            ),
            Rule(
                "Travel",
                listOf(
                    "com.ubercab",
                    "ee.mtakso",
                    "freenow",
                    "mytaxi",
                    "tfl",
                    "citymapper",
                    "trainline",
                    "nationalrail",
                    "android.apps.maps",
                    "waze",
                    "ryanair",
                    "aerlingus",
                    "easyjet",
                    "britishairways",
                    "booking",
                    "airbnb",
                    "ringgo",
                    "justpark",
                    "paybyphone",
                    "com.bp.",
                    "com.shell.",
                    "addisonlee",
                    "com.gettaxi",
                    "com.limebike",
                    "santander.cycles",
                    "zipcar",
                    "skyscanner",
                    "expedia",
                    "trainpal",
                    "nationalexpress",
                    "megabus",
                    "flixbus",
                    "eurostar",
                    "jet2",
                    "wizzair",
                    "com.tui",
                    "lastminute",
                    "trivago",
                    "kayak",
                    "com.hopper",
                    "tripadvisor",
                    "heathrow",
                    "gatwick",
                    "osmand",
                    "sygic",
                    "here.app",
                    "theaa",
                    "zapmap",
                    "podpoint",
                    "ionity",
                    "ridedott",
                    "com.tier",
                    "voiapp",
                    "gwr",
                    "lner",
                    "avanti",
                ),
                listOf(
                    "uber",
                    "bolt",
                    "taxi",
                    "travel",
                    "trains",
                    "train",
                    "bus",
                    "maps",
                    "parking",
                    "airline",
                    "flights",
                    "fuel",
                    "bp",
                    "shell",
                    "tfl",
                    "cab",
                    "rail",
                    "railcard",
                    "airport",
                    "airways",
                    "hotel",
                    "hotels",
                    "holiday",
                    "holidays",
                    "journey",
                    "tube",
                    "coach",
                    "ferry",
                    "satnav",
                    "navigation",
                    "car",
                    "cars",
                ),
            ),
            Rule(
                "Money & Crypto",
                listOf(
                    "monzo",
                    "starling",
                    "revolut",
                    "barclays",
                    "hsbc",
                    "lloyds",
                    "natwest",
                    "santander",
                    "halifax",
                    "nationwide",
                    "aib.",
                    "boi.",
                    "bankofireland",
                    "paypal",
                    "com.transferwise",
                    "io.metamask",
                    "trustwallet",
                    "wallet.crypto",
                    "coinbase",
                    "binance",
                    "kraken",
                    "phantom",
                    "rabby",
                    "uniswap",
                    "ledger",
                    "exodus",
                    "zengo",
                    "internetmoney",
                    "pulsechain",
                    "plsx",
                    "com.chase",
                    "amex",
                    "klarna",
                    "com.imaginecurve",
                    "moneybox",
                    "trading212",
                    "freetrade",
                    "firstdirect",
                    "tsb",
                    "metrobank",
                    "virginmoney",
                    "creditkarma",
                    "clearscore",
                    "experian",
                    "equifax",
                    "vanguard",
                    "hargreaves",
                    "etoro",
                    "plus500",
                    "kucoin",
                    "bybit",
                    "okx",
                    "bitget",
                    "com.gemini.android",
                    "co.mona",
                    "hmrc",
                    "clearpay",
                    "zopa",
                    "chip.",
                    "plum.",
                ),
                listOf(
                    "bank",
                    "banking",
                    "wallet",
                    "pay",
                    "crypto",
                    "money",
                    "metamask",
                    "coinbase",
                    "binance",
                    "trading",
                    "invest",
                    "finance",
                    "pulse",
                    "credit",
                    "loan",
                    "savings",
                    "tax",
                    "pension",
                    "stocks",
                    "budget",
                    "cash",
                    "paypal",
                    "hmrc",
                ),
            ),
            Rule(
                "Health & Fitness",
                listOf(
                    "nhs",
                    "bupa",
                    "myfitnesspal",
                    "veryfit",
                    "strava",
                    "fitbit",
                    "android.apps.fitness",
                    "samsung.android.app.health",
                    "garmin",
                    "zepp",
                    "com.calm.android",
                    "headspace",
                    "boots",
                    "lloydspharmacy",
                    "patientaccess",
                    "livi",
                    "babylon",
                    "idv",
                    "yoti",
                    "huawei.health",
                    "xiaomi.wearable",
                    "amazfit",
                    "fi.polar",
                    "whoop",
                    "ouraring",
                    "sleepcycle",
                    "pushdoctor",
                    "flo.",
                    "couchto5k",
                    "health",
                ),
                listOf(
                    "nhs",
                    "health",
                    "fit",
                    "fitness",
                    "doctor",
                    "pharmacy",
                    "gp",
                    "medical",
                    "steps",
                    "sleep",
                    "workout",
                    "veryfit",
                    "run",
                    "running",
                    "walk",
                    "walking",
                    "yoga",
                    "diet",
                    "meditation",
                    "wellbeing",
                    "heart",
                    "dentist",
                    "hospital",
                    "pedometer",
                ),
            ),
            Rule(
                "Post & Parcels",
                listOf(
                    "royalmail",
                    "postoffice",
                    "evri",
                    "hermes",
                    "dhl",
                    "dpd",
                    "com.ups.",
                    "fedex",
                    "parcelforce",
                    "yodel",
                    "inpost",
                    "parcel",
                    "parcelsapp",
                    "17track",
                    "aftership",
                ),
                listOf(
                    "post",
                    "parcel",
                    "parcels",
                    "delivery",
                    "royal",
                    "evri",
                    "dhl",
                    "dpd",
                    "ups",
                    "fedex",
                    "yodel",
                    "tracking",
                    "tracker",
                ),
            ),
            Rule(
                "Smart Home",
                listOf(
                    "tuya",
                    "tplink",
                    "tapo",
                    "eufy",
                    "oceanwing",
                    "com.ringapp",
                    "hivehome",
                    "android.apps.chromecast",
                    "philips.lighting",
                    "hue",
                    "smartthings",
                    "amazon.dee",
                    "alexa",
                    "sonos",
                    "smartlife",
                    "meross",
                    "govee",
                    "switchbot",
                    "kasa",
                    "helium",
                    "linxdot",
                    "ezviz",
                    "imou",
                    "reolink",
                    "immedia.blink",
                    "wizconnected",
                    "lifx",
                    "yeelight",
                    "mihome",
                    "smarthome",
                    "homeassistant",
                    "ewelink",
                    "coolkit",
                    "broadlink",
                    "ecovacs",
                    "roborock",
                    "dreame",
                    "irobot",
                    "dyson",
                    "thinq",
                    "vesync",
                ),
                listOf(
                    "home",
                    "smart",
                    "tuya",
                    "tapo",
                    "eufy",
                    "ring",
                    "hive",
                    "hue",
                    "alexa",
                    "camera hub",
                    "helium",
                    "remote",
                    "doorbell",
                    "cctv",
                    "lights",
                    "plug",
                    "vacuum",
                    "robot",
                    "thermostat",
                ),
            ),
            Rule(
                "VPN & Security",
                listOf(
                    "vpn",
                    "windscribe",
                    "nordvpn",
                    "expressvpn",
                    "surfshark",
                    "proton",
                    "vpnify",
                    "virustotal",
                    "malwarebytes",
                    "bitwarden",
                    "onepassword",
                    "lastpass",
                    "authenticator",
                    "authy",
                    "android.apps.authenticator",
                    "keepass",
                    "aegis",
                    "avast",
                    "bitdefender",
                    "kaspersky",
                    "norton",
                    "dashlane",
                    "android_apps.keeper",
                    "enpass",
                    "nordpass",
                    "mullvad",
                    "privateinternetaccess",
                    "cyberghost",
                    "tunnelbear",
                    "hotspotshield",
                    "adguard",
                    "nextdns",
                    "blokada",
                    "rethinkdns",
                    "netguard",
                    "torproject",
                ),
                listOf(
                    "vpn",
                    "security",
                    "authenticator",
                    "password",
                    "passwords",
                    "antivirus",
                    "virus",
                    "secure",
                    "privacy",
                    "adblock",
                    "blocker",
                    "firewall",
                    "2fa",
                ),
            ),
            Rule(
                "Office",
                listOf(
                    "microsoft.office",
                    "microsoft.teams",
                    "outlook",
                    "onenote",
                    "notion",
                    "todoist",
                    "evernote",
                    "dropbox",
                    "onedrive",
                    "zoom",
                    "adobe",
                    "pdf",
                    "docusign",
                    "trello",
                    "slack",
                    "android.keep",
                    "android.apps.docs",
                    "android.apps.tasks",
                    "calendar",
                    "wps",
                    "libreoffice",
                    "collabora",
                    "asana",
                    "clickup",
                    "realtimeboard",
                    ".mail",
                    "email",
                    "bluemail",
                    "readdle.spark",
                    "fastmail",
                    "obsidian",
                    "joplin",
                    "ticktick",
                    "anydo",
                ),
                listOf(
                    "office",
                    "word",
                    "excel",
                    "powerpoint",
                    "outlook",
                    "teams",
                    "notes",
                    "notion",
                    "docs",
                    "sheets",
                    "slides",
                    "pdf",
                    "scanner",
                    "zoom",
                    "slack",
                    "calendar",
                    "tasks",
                    "keep",
                    "mail",
                    "email",
                    "inbox",
                    "planner",
                    "reminders",
                    "documents",
                    "scan",
                    "todo",
                ),
            ),
            Rule(
                "Developer",
                listOf(
                    "github",
                    "termux",
                    "scrcpy",
                    "shizuku",
                    "adb",
                    "devcheck",
                    "logcat",
                    "cpuid",
                    "aida64",
                    "apkmirror",
                    "fdroid",
                    "obtainium",
                    "magisk",
                    "cloudflare",
                    "vercel",
                    "codeassist",
                    "acode",
                    "jetbrains",
                    "android.settings",
                    "termius",
                    "juicessh",
                    "replit",
                    "stackexchange",
                    "postman",
                    "aurora.store",
                    "apkpure",
                ),
                listOf(
                    "github",
                    "developer",
                    "dev",
                    "terminal",
                    "termux",
                    "scrcpy",
                    "shizuku",
                    "adb",
                    "code",
                    "settings",
                    "debug",
                    "apk",
                    "ssh",
                    "git",
                    "linux",
                    "root",
                ),
            ),
            Rule(
                "Tools",
                listOf(
                    "calculator",
                    "deskclock",
                    "clock",
                    "weather",
                    "files",
                    "fileexplorer",
                    "cxinventor",
                    "filemanager",
                    "torch",
                    "flashlight",
                    "level",
                    "toolbag",
                    "brother",
                    "hp.printer",
                    "printer",
                    "scanner",
                    "tile",
                    "life360",
                    "translate",
                    "qr",
                    "barcode",
                    "compass",
                    "recorder",
                    "systemmanager",
                    "cleaner",
                    "com.android.stk",
                    "documentsui",
                    "providers.downloads",
                    "swiftkey",
                    "launcher",
                    "zedge",
                    "kwgt",
                    "klwp",
                    "speedtest",
                    "ookla",
                    "accubattery",
                    "magnifier",
                    "deepl",
                    "giffgaff",
                    "vodafone",
                    "lebara",
                    "lycamobile",
                    "voxi",
                    "smarty",
                    "android.wallpaper",
                    "themes",
                ),
                listOf(
                    "calculator",
                    "clock",
                    "weather",
                    "files",
                    "file",
                    "torch",
                    "level",
                    "tools",
                    "toolbag",
                    "printer",
                    "print",
                    "tile",
                    "life360",
                    "translate",
                    "qr",
                    "compass",
                    "recorder",
                    "manager",
                    "explorer",
                    "alarm",
                    "timer",
                    "sim",
                    "toolkit",
                    "download",
                    "downloads",
                    "backup",
                    "cleaner",
                    "battery",
                    "speedtest",
                    "wifi",
                    "bluetooth",
                    "nfc",
                    "keyboard",
                    "launcher",
                    "theme",
                    "themes",
                    "wallpaper",
                    "wallpapers",
                    "widget",
                    "widgets",
                    "magnifier",
                    "ruler",
                    "measure",
                    "converter",
                    "dictionary",
                    "giffgaff",
                    "vodafone",
                    "lebara",
                    "voxi",
                    "smarty",
                    "o2",
                    "ee",
                    "three",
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
        chosen[app.pkg]?.let {
            return it
        }
        if (app.game || app.declared == GAME) return "Games"
        // Known apps by package first (most certain), then by the words of their name.
        rules
            .firstOrNull { r -> r.pkgs.any { pkg.contains(it.lowercase()) } }
            ?.let {
                return it.name
            }
        rules
            .firstOrNull { r -> r.words.any { it in words } }
            ?.let {
                return it.name
            }
        if (app.browser) return "Browsers"
        when (app.declared) {
            AUDIO,
            VIDEO -> return "Music & Video"
            IMAGE -> return "Photos & Camera"
            SOCIAL -> return "Social Media"
            NEWS -> return "News"
            MAPS -> return "Travel"
            PRODUCTIVITY -> return "Office"
            ACCESSIBILITY -> return "Tools"
        }
        if (pkg.startsWith("com.google.")) return "Google"
        // What would have been Misc: a known name inside the name shown ("SmartLife" holds "smartlife"), then what the
        // phone itself says the app does.
        val squashed = app.label.lowercase().filter { it.isLetter() }
        brands
            .firstOrNull { (b, _) -> squashed.contains(b) }
            ?.let {
                return it.second
            }
        // What its Play Store page says it is.
        store[app.pkg]
            ?.let { storeFolder(it) }
            ?.let {
                return it
            }
        roleFolders
            .firstOrNull { (role, _) -> role in app.roles }
            ?.let {
                return it.second
            }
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
     * The home screen made from [apps] sorted into folders, every app in one, an app on its own included. The dock
     * stays as it is: a folder there keeps its apps and takes the rest of its kind; an app there is in its folder as
     * well. Widgets and pop-up widgets are kept as they were.
     */
    fun layoutFrom(old: Layout, apps: List<Facts>, shortcuts: List<String> = emptyList(), newId: () -> String): Layout {
        val filed = old.dock.filterIsInstance<FolderItem>().flatMap { it.apps }.toSet()
        val inDock = old.dock.flatMap { it.keysIn() }.toSet()
        var dock = old.dock
        val home = ArrayList<Item>()
        for ((name, list) in sort(apps.filter { it.key !in filed })) {
            val there = dock.firstOrNull { it is FolderItem && it.name.trim().equals(name, true) } as? FolderItem
            if (there == null) home += FolderItem(newId(), name, list.map { it.key })
            else
                dock = dock.map {
                    if (it.id == there.id) there.copy(apps = there.apps + list.map { a -> a.key }) else it
                }
        }
        // Buttons in a folder stay in the one of that name, or keep theirs.
        for (f in old.home.filterIsInstance<FolderItem>()) {
            val buttons = f.apps.filter { isButton(it) }
            if (buttons.isEmpty()) continue
            val same = { i: Item -> i is FolderItem && i.name.trim().equals(f.name.trim(), true) }
            val at = home.indexOfFirst(same)
            if (at >= 0) home[at] = (home[at] as FolderItem).let { it.copy(apps = it.apps + buttons) }
            else home += f.copy(apps = buttons)
        }
        // Web pages and shortcuts that were put on the home screen are kept, together, at the end.
        val shorts = shortcuts.filter { it !in inDock }.distinct()
        when (shorts.size) {
            0 -> {}
            1 -> home += AppItem(shorts[0])
            else -> home += FolderItem(newId(), "Shortcuts", shorts)
        }
        return old.copy(home = home, dock = dock)
    }

    // Filing apps into folders on the home screen

    /** The folder on the home screen or dock called [name] (any case), if there is one. */
    fun folderNamed(l: Layout, name: String): FolderItem? =
        (l.dock + l.home).filterIsInstance<FolderItem>().firstOrNull { it.name.trim().equals(name.trim(), true) }

    /**
     * Puts each app in [moves] (its key and the folder it belongs in) in that folder: the folder of that name when
     * there is one, else a new one (in the Kue card's rows when [card]), one app or many. Out of any other folder; an
     * app's own icon on the home screen or dock stays, so it is in its folder as well. A new folder takes the look of
     * the others, and their colour when they all share one.
     */
    fun refile(l: Layout, moves: List<Pair<String, String>>, card: Boolean, newId: () -> String): Layout {
        var out = l
        val others = (l.home + l.dock).filterIsInstance<FolderItem>()
        val look = others.groupingBy { it.look }.eachCount().maxByOrNull { it.value }?.key ?: 0
        val colour = others.map { it.colour }.distinct().singleOrNull() ?: 0L
        for ((kind, keys) in moves.groupBy({ it.second }, { it.first })) {
            val f = folderNamed(out, kind)
            out =
                if (f != null) keys.fold(out) { acc, k -> acc.addToFolder(k, f.id) }
                else {
                    val rest = keys.fold(out) { acc, k -> acc.unfiled(k) }
                    val made =
                        FolderItem(
                            newId(),
                            kind,
                            keys.distinct(),
                            colour = colour,
                            look = look,
                            smart = if (kind in ORDER) kind else "",
                        )
                    rest.copy(home = rest.home + made).let { if (card) it.intoCard(made.id) else it }.tidyFolders()
                }
        }
        return out
    }

    /** The apps of [facts] in no folder on [l], each with the folder it belongs in. */
    fun unfiled(l: Layout, facts: List<Facts>): List<Pair<String, String>> {
        val filed = (l.home + l.dock).filterIsInstance<FolderItem>().flatMap { it.apps }.toSet()
        return facts.filter { it.key !in filed }.map { it.key to folderOf(it) }
    }

    /** Names a folder of phone and messaging apps may have. */
    private val phoneNames = setOf("phone & contacts", "phone & messages", "phone", "phone & messaging", "messages")

    /**
     * Every phone and messaging folder made one, called [PHONE]. The first found, the dock's before the home screen's,
     * keeps its place and takes the others' apps.
     */
    fun mergePhone(l: Layout): Layout {
        val all =
            (l.dock + l.home).filterIsInstance<FolderItem>().filter {
                it.name.trim().lowercase() in phoneNames || it.smart == PHONE
            }
        val keep = all.firstOrNull() ?: return l
        val gone = all.drop(1).map { it.id }.toSet()
        val out =
            l.copy(
                home = l.home.filter { it.id !in gone },
                dock = l.dock.filter { it.id !in gone },
                cardItems = l.cardItems - gone,
                spots = l.spots - gone,
            )
        return out.replace(keep.id, keep.copy(name = PHONE, apps = all.flatMap { it.apps }.distinct()))
    }
}
