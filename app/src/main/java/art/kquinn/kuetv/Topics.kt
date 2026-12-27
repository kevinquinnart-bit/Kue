// v2026.12.27.2
package art.kquinn.kuetv

/**
 * Live TV's categories in a handful of topics, worked out from each category's name: the provider's "UK | Sport", "IE |
 * Sport" and a free list's "Sports" all go under Sport, and so on. Free channels go in with the rest, so there is one
 * Sport, one News, and so on, instead of a long list of near-repeats.
 */
object Topics {
    const val PREFIX = "topic:"

    class Topic(val key: String, val label: String, val words: List<String>)

    // In the order they are checked: "kids movies" is Kids, "sports news" is Sport. Each has its own drawn picture in
    // front (topicGlyph).
    private val checked =
        listOf(
            Topic(
                "kids",
                "Kids",
                listOf("kid", "child", "cartoon", "junior", "toon", "cbeebies", "cbbc", "nick", "disney", "family"),
            ),
            Topic(
                "sport",
                "Sport",
                listOf(
                    "sport",
                    "football",
                    "soccer",
                    "racing",
                    "golf",
                    "f1",
                    "formula",
                    "boxing",
                    "ufc",
                    "wwe",
                    "nfl",
                    "nba",
                    "nhl",
                    "mlb",
                    "cricket",
                    "rugby",
                    "tennis",
                    "darts",
                    "snooker",
                    "ppv",
                    "premier league",
                    "laliga",
                    "bein",
                    "dazn",
                    "tnt sport",
                    "espn",
                    "eurosport",
                    "fight",
                    "event",
                    "flosport",
                    "epl",
                    " cup",
                    "league",
                    " loi",
                    " gaa",
                    " efl",
                    "uefa",
                    "fifa",
                    "match",
                    "hurling",
                    "motogp",
                    "nascar",
                    "wrestling",
                    "horse",
                ),
            ),
            Topic("news", "News", listOf("news", "politic", "weather", "parliament", "business")),
            Topic(
                "docs",
                "Documentaries",
                listOf(
                    "doc",
                    "history",
                    "nature",
                    "science",
                    "discovery",
                    "geographic",
                    "nat geo",
                    "wildlife",
                    "travel",
                    "knowledge",
                    "learning",
                    "crime",
                    "investigation",
                    "educat",
                    "culture",
                    "outdoor",
                ),
            ),
            Topic("music", "Music", listOf("music", "radio", "hits", "concert", "mtv", "vevo")),
            Topic("films", "Movies", listOf("movie", "film", "cinema", "box office", "vod")),
            Topic(
                "ent",
                "Entertainment",
                listOf(
                    "entertain",
                    "general",
                    "drama",
                    "comedy",
                    "reality",
                    "lifestyle",
                    "variety",
                    "series",
                    "classic",
                    "food",
                    "home",
                    "religio",
                    "shopping",
                    "local",
                    "regional",
                    "freeview",
                    "saorview",
                    "uk",
                    "ireland",
                    "irish",
                    "bbc",
                    "itv",
                    "english",
                    "united kingdom",
                    "paramount",
                ),
            ),
        )
    private val other = Topic("other", "Everything else", emptyList())

    /** In the order they show in the categories column. */
    val shown: List<Topic> =
        listOf("sport", "news", "ent", "films", "kids", "docs", "music").map { k -> checked.first { it.key == k } } +
            other

    /** The topic a category's name belongs to. */
    fun of(name: String): String {
        val n = " " + name.lowercase() + " "
        return checked.firstOrNull { t -> t.words.any { n.contains(it) } }?.key ?: other.key
    }

    /** Each category's topic, by category id, from its name alone. */
    fun byCategory(categories: List<Category>): Map<String, String> = categories.associate {
        it.id to of(it.name.removePrefix("Free: "))
    }

    /**
     * Words in a channel's own name that say it shows sport: "FA Cup 01", "LOI 11 | (Events Only)", "Sky Sports Main
     * Event".
     */
    private val sportInName =
        Regex(
            """\b(sports?|football|soccer|cup|league|loi|gaa|efl|epl|uefa|fifa|match|matches|events?|ppv|racing|golf|f1|motogp|nascar|boxing|ufc|wwe|nfl|nba|nhl|mlb|cricket|rugby|tennis|darts|snooker|hurling|laliga|bundesliga|serie a|dazn|bein|espn|eurosport|tnt sports)\b""",
            RegexOption.IGNORE_CASE,
        )

    /**
     * Each category's topic, by category id. A category whose name says Entertainment or nothing much ("UK | Free To
     * Air", "IE | Channels") but whose channels are mostly sport by their own names ("FA Cup 01", "LOI 11 | (Events
     * Only)") goes under Sport.
     */
    fun byCategory(categories: List<Category>, channels: List<Channel>): Map<String, String> {
        val byName = byCategory(categories)
        // Read only where it could change anything: it is slow on a TV with tens of thousands of channels.
        val unsure = channels.filter { c -> byName[c.categoryId].let { it == "ent" || it == "other" } }
        val sporty = sharedOut(unsure) { sportInName.containsMatchIn(it.name) }
        val all = HashMap<String, Int>()
        val sport = HashMap<String, Int>()
        unsure.forEachIndexed { i, c ->
            all[c.categoryId] = (all[c.categoryId] ?: 0) + 1
            if (sporty[i]) sport[c.categoryId] = (sport[c.categoryId] ?: 0) + 1
        }
        return byName.mapValues { (id, topic) ->
            val of = all[id]
            if (of != null && (sport[id] ?: 0) * 2 >= of) "sport" else topic
        }
    }

    /** The topics that have channels in them, as categories for the column. */
    fun categories(categoryTopic: Map<String, String>, usedCategoryIds: Set<String>): List<Category> {
        val used = usedCategoryIds.mapNotNullTo(HashSet()) { categoryTopic[it] }
        return shown.filter { it.key in used }.map { Category(PREFIX + it.key, it.label) }
    }
}
