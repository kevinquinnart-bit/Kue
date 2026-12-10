package art.kquinn.kuephone

/**
 * A picture for each kind of folder (v2, 10 December 2026). Kevin: folders with "a front cover of the sector group
 * icon", "shaped like the icon". Line drawings on a 24 by 24 grid, drawn in the folder's colour with the app icons'
 * shape (FolderIcon, look 3). The folder's name picks the picture, so a renamed folder keeps a fitting one where it can.
 */
object GroupIcons {
    const val PHONE = "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z"
    const val SOCIAL = "M8 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM2 20c0-3.3 2.7-6 6-6s6 2.7 6 6M16 11a3 3 0 1 0 0-6M18 14c2.2.6 4 2.9 4 6"
    const val NEWS = "M4 5h13v14H6a2 2 0 0 1-2-2zM17 9h3v8a2 2 0 0 1-2 2M7 8h7M7 12h7M7 16h4"
    const val SPORT = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7.5l3.8 2.8-1.5 4.5H9.7l-1.5-4.5zM12 3v4.5M20.5 9.5l-4.7.8M17 19l-2.7-4.2M7 19l2.7-4.2M3.5 9.5l4.7.8"
    const val AI = "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z"
    const val GOOGLE = "M20 12h-8M20 12a8 8 0 1 1-2.3-5.7"
    const val MUSIC = "M9 18V5l10-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM19 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z"
    const val CAMERA = "M3 8h4l2-3h6l2 3h4v11H3zM12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"
    const val SHOPPING = "M5 8h14l-1 12H6zM9 8V6a3 3 0 0 1 6 0v2"
    const val FOOD = "M5 8h12v5a6 6 0 0 1-12 0zM17 10h1.5a2.5 2.5 0 0 1 0 5H16M8 2.5v3M11 2.5v3M14 2.5v3"
    const val TRAVEL = "M5 16h14v-4l-2-5H7l-2 5zM5 12h14M7 19.5v-3.5M17 19.5v-3.5M8 14h.01M16 14h.01"
    const val MONEY = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15 8.5a3 3 0 0 0-5 2V16M8 13h5M8 16h8"
    const val HEALTH = "M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11zM4.5 12h4l1.5-2.5 2 5 1.5-2.5h6"
    const val POST = "M3 8l9-5 9 5v8l-9 5-9-5zM3 8l9 5 9-5M12 13v8M7.5 5.5l9 5"
    const val SMART_HOME = "M4 11l8-7 8 7M6 9.5V20h12V9.5M9.5 14.5a3.5 3.5 0 0 1 5 0M11 17h2"
    const val SECURITY = "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6zM8.5 12l2.5 2.5 4.5-5"
    const val BROWSER = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.5 2.6 3.7 5.6 3.7 9s-1.2 6.4-3.7 9c-2.5-2.6-3.7-5.6-3.7-9S9.5 5.6 12 3z"
    const val OFFICE = "M3 8h18v11H3zM9 8V5h6v3M3 13h18"
    const val DEVELOPER = "M8 7l-5 5 5 5M16 7l5 5-5 5M14 4l-4 16"
    const val GAMES = "M7 8h10a4 4 0 0 1 4 4v3a3 3 0 0 1-5.4 1.8L14 15h-4l-1.6 1.8A3 3 0 0 1 3 15v-3a4 4 0 0 1 4-4zM7 11v3M5.5 12.5h3M15.5 12h.01M17.5 14h.01"
    const val TOOLS = "M14.5 5.5a4 4 0 0 0-5 5L4 16l4 4 5.5-5.5a4 4 0 0 0 5-5l-2.5 2.5-2.5-.5-.5-2.5z"
    const val KUE = "M6 4v16M18 4l-9 8 9 8"
    const val MISC = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"

    /**
     * The picture for a folder whose name says what it holds, or null when the name says nothing (a folder just called
     * "Folder"): that folder shows its apps instead, so what is in it can be seen (Kevin, 10 December 2026: "can't find
     * phone dialer or contacts", which were in the dock's folder called "Folder", then showing four squares).
     */
    fun forNameOrNull(name: String): String? = forName(name).takeIf { it != MISC || "misc" in name.lowercase() }

    /** The picture for a folder called [name]. */
    fun forName(name: String): String {
        val n = name.lowercase()
        fun has(vararg w: String) = w.any { it in n }
        return when {
            n.trim() == "ai" || n.startsWith("ai ") || has("artificial") -> AI
            has("kue") -> KUE
            has("phone", "message", "call", "chat") -> PHONE
            has("social") -> SOCIAL
            has("news") -> NEWS
            has("sport", "football", "fpl") -> SPORT
            has("google") -> GOOGLE
            has("music", "video", "tv", "film") -> MUSIC
            has("photo", "camera", "picture") -> CAMERA
            has("shop") -> SHOPPING
            has("food", "drink", "eat") -> FOOD
            has("travel", "transport", "car", "taxi") -> TRAVEL
            has("money", "crypto", "bank", "finance") -> MONEY
            has("health", "fitness") -> HEALTH
            has("post", "parcel", "delivery") -> POST
            has("smart", "home") -> SMART_HOME
            has("vpn", "security", "privacy") -> SECURITY
            has("browser", "web") -> BROWSER
            has("office", "work", "docs") -> OFFICE
            has("develop", "code") -> DEVELOPER
            has("game") -> GAMES
            has("tool", "utilit") -> TOOLS
            else -> MISC
        }
    }
}
