// v2026.12.31
package art.kquinn.kuediary

/**
 * What an entry is about, told from its words, with a drawing for each: a tooth for the dentist, a cake for a birthday.
 * Drawn for Kue on a 24 by 24 grid. Pure Kotlin, tested on a computer.
 */
object Pictures {
    /** One subject: its name, the words that mean it, and its drawing. */
    class Subject(val id: String, words: String, val art: String) {
        val words: List<String> = words.split(' ').map { it.replace('_', ' ') }
    }

    /** The first whose words are in the title wins, so the more particular come first. */
    val ALL =
        listOf(
            Subject(
                "birthday",
                "birthday bday",
                "M4 20h16v-7H4zM4 16c1.3 1.3 2.7 1.3 4 0 1.3 1.3 2.7 1.3 4 0 1.3 1.3 2.7 1.3 4 0 1.3 1.3 2.7 1.3 4 0M8 13v-3M12 13v-3M16 13v-3M8 7.5v-.6M12 7.5v-.6M16 7.5v-.6",
            ),
            Subject(
                "dentist",
                "dentist dental hygienist orthodontist tooth",
                "M12 5.5C10.5 4 5.5 3.2 5.5 8.5c0 3 1.3 4 1.7 6.5.4 2.4.6 5 1.9 5 1.6 0 1-5 2.9-5s1.3 5 2.9 5c1.3 0 1.5-2.6 1.9-5 .4-2.5 1.7-3.5 1.7-6.5C18.5 3.2 13.5 4 12 5.5z",
            ),
            Subject(
                "haircut",
                "haircut hairdresser barber barbers hair salon trim",
                "M7 9a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM7 20a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM9 8l11 9M9 16l11-9",
            ),
            Subject(
                "optician",
                "optician opticians optometrist eye_test eyes glasses specsavers",
                "M3 13a3.5 3.5 0 1 0 7 0 3.5 3.5 0 0 0-7 0zM14 13a3.5 3.5 0 1 0 7 0 3.5 3.5 0 0 0-7 0zM10 12.5c1-1 3-1 4 0M3.5 11.5L5.5 7M20.5 11.5L18.5 7",
            ),
            Subject(
                "vet",
                "vet vets groomer kennels cattery dog cat puppy",
                "M12 12c-3 0-5 2.8-5 5 0 1.8 1.5 2.5 2.8 2.5.9 0 1.4-.4 2.2-.4s1.3.4 2.2.4c1.3 0 2.8-.7 2.8-2.5 0-2.2-2-5-5-5zM6 12a1.5 2 0 1 0 0-.01M18 12a1.5 2 0 1 0 0-.01M9.5 7a1.5 2 0 1 0 0-.01M14.5 7a1.5 2 0 1 0 0-.01",
            ),
            Subject(
                "doctor",
                "doctor doctors gp hospital clinic surgery nurse physio blood_test scan checkup check-up vaccine vaccination jab consultant podiatrist chiropodist medical",
                "M6 4H5v5a4.5 4.5 0 0 0 9 0V4h-1M9.5 13.5V16a4.5 4.5 0 0 0 9 0v-2.5M18.5 13.5a2 2 0 1 0 0-4 2 2 0 0 0 0 4z",
            ),
            Subject(
                "flight",
                "flight fly flying airport plane ryanair easyjet aer_lingus",
                "M21 4c-1.2-1.2-3-.8-4 .2L13.5 7.7 5 5.5 3.5 7l7 3.7L7 14.2l-2.8-.4L3 15l3.7 2.3L9 21l1.2-1.2-.4-2.8 3.5-3.5 3.7 7 1.5-1.5-2.2-8.5L20 7c1-1 2.2-1.8 1-3z",
            ),
            Subject(
                "holiday",
                "holiday vacation beach hotel airbnb caravan cruise camping",
                "M12 5v15M4 13a8 8 0 0 1 16 0zM12 5V3.5M9 13c0-4 1.5-7 3-8 1.5 1 3 4 3 8M9 20h6",
            ),
            Subject(
                "train",
                "train rail tube bus coach tram ferry",
                "M7 4h10a2 2 0 0 1 2 2v8a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6a2 2 0 0 1 2-2zM5 11h14M12 4v7M8.5 14h.01M15.5 14h.01M8 17l-2 3M16 17l2 3",
            ),
            Subject(
                "car",
                "car mot garage nct tyres driving_lesson driving_test",
                "M4 16v-3.5l2-5.5h12l2 5.5V16zM4 12.5h16M7.5 14.3h.01M16.5 14.3h.01M5.5 16v2.5M18.5 16v2.5",
            ),
            Subject(
                "boiler",
                "boiler plumber electrician gas heating builder joiner repair repairs engineer service",
                "M17.8 3.7L13.7 7.8l2.5 2.5 4.1-4.1a5 5 0 0 1-6.8 6.7l-7.4 7.3a1.7 1.7 0 0 1-2.3-2.3l7.3-7.4a5 5 0 0 1 6.7-6.8z",
            ),
            Subject(
                "bins",
                "bin bins recycling rubbish",
                "M5 7h14M10 7V4.5h4V7M7 7l1 13h8l1-13M10.5 11v5.5M13.5 11v5.5",
            ),
            Subject(
                "football",
                "football match soccer rugby gaa hurling training kickabout",
                "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 8l3.8 2.8-1.5 4.4H9.7l-1.5-4.4zM12 8V3.2M15.8 10.8l4.6-1.5M14.3 15.2l2.8 4M9.7 15.2l-2.8 4M8.2 10.8L3.6 9.3",
            ),
            Subject(
                "golf",
                "golf",
                "M9 20V4l9 3.5L9 11M6 20h8M17 18.5a1.2 1.2 0 1 0 0-.01",
            ),
            Subject(
                "tennis",
                "tennis badminton padel squash",
                "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM5.5 6c3 3.5 3 8.5 0 12M18.5 6c-3 3.5-3 8.5 0 12",
            ),
            Subject(
                "swim",
                "swim swimming pool",
                "M3 17c1.5 1.3 3 1.3 4.5 0s3-1.3 4.5 0 3 1.3 4.5 0 3-1.3 4.5 0M3 20.5c1.5 1.3 3 1.3 4.5 0s3-1.3 4.5 0 3 1.3 4.5 0 3-1.3 4.5 0M6 14l5-3.5L8.5 7l5-2M17 11a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM11 10.5l3.5 3.5",
            ),
            Subject(
                "gym",
                "gym workout pilates yoga exercise class weights personal_trainer spin",
                "M4 9v6M7 7v10M17 7v10M20 9v6M7 12h10",
            ),
            Subject(
                "run",
                "run running parkrun walk walking hike marathon",
                "M14.5 5.5a1.7 1.7 0 1 0 0-3.4 1.7 1.7 0 0 0 0 3.4zM7 10l4-2.5 3 1.5-2.5 5 3.5 2.5V21M14 9l1.5 2.5H19M11 14.5L9.5 18H5.5",
            ),
            Subject(
                "wedding",
                "wedding engagement anniversary",
                "M9 20a5.5 5.5 0 1 0 0-11 5.5 5.5 0 0 0 0 11zM15 20a5.5 5.5 0 1 0-2-10.6M7 9L5.5 5.5h7L11 9",
            ),
            Subject(
                "church",
                "church mass christening baptism communion confirmation funeral service_of",
                "M12 3v6M9.8 5h4.4M12 9l5 4v7H7v-7zM17 14l3.5 2v4M7 14l-3.5 2v4M3 20h18M10.5 20v-3.5a1.5 1.5 0 0 1 3 0V20",
            ),
            Subject(
                "party",
                "party celebration drinks pub night_out christmas_do",
                "M5 4h6l-.6 6a2.4 2.4 0 0 1-4.8 0zM8 12.5V19M5.5 19h5M13.5 6.5l5.9 1.2-1.8 5.7a2.4 2.4 0 0 1-4.7-1zM14.6 14.7L13.3 21M10.9 20.5l4.9 1",
            ),
            Subject(
                "coffee",
                "coffee tea cafe brunch breakfast",
                "M5 9h11v6a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4zM16 10.5h1.5a2.5 2.5 0 0 1 0 5H16M8 6c0-1 1-1 1-2M12 6c0-1 1-1 1-2M4 21.5h13",
            ),
            Subject(
                "meal",
                "dinner lunch restaurant meal supper takeaway food bbq barbecue table_for table_at",
                "M7 3v7M4.5 3v4.5a2.5 2.5 0 0 0 5 0V3M7 10v11M16.5 21v-7H14V8c0-3 1.2-5 2.5-5z",
            ),
            Subject(
                "cinema",
                "cinema film movie",
                "M4 9h16v11H4zM4 9l1-4 15.5-1.5L20 7.5zM8.5 4.7L7 9M13 4.2L11.5 9M17.5 3.8L16 9M10.5 12v5l4-2.5z",
            ),
            Subject(
                "theatre",
                "theatre show play panto pantomime musical ballet opera",
                "M4 5c3 1.2 6 1.2 9 0v6c0 3-2 5-4.5 6C6 16 4 14 4 11zM7 9h.01M10.5 9h.01M6.8 12c1 1 2.5 1 3.5 0M15.5 8c1.7.3 3 .2 4.5-.5v6c0 3-2 5-4.5 6-1-.4-2-1-2.7-1.7M17.5 12h.01",
            ),
            Subject(
                "concert",
                "concert gig band festival music choir guitar piano singing",
                "M9 18V5.5l10-2.5v13M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z",
            ),
            Subject(
                "school",
                "school college university exam lesson course tutor graduation parents_evening parents_night homework nursery creche",
                "M12 5l10 4.5L12 14 2 9.5zM6 11.5V16c1.5 1.7 3.7 2.5 6 2.5s4.5-.8 6-2.5v-4.5M21 10v5",
            ),
            Subject(
                "call",
                "call phone ring zoom teams video_call facetime skype",
                "M6 4h3.5l1.5 4.5-2 1.5a11 11 0 0 0 5 5l1.5-2 4.5 1.5V18a2 2 0 0 1-2 2A14.5 14.5 0 0 1 4 6a2 2 0 0 1 2-2z",
            ),
            Subject(
                "delivery",
                "delivery parcel deliver collection courier dpd",
                "M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8M8 6l8 4",
            ),
            Subject(
                "shopping",
                "shopping shop shops supermarket tesco groceries click_and_collect",
                "M5 8h14l-1 12H6zM9 8V7a3 3 0 0 1 6 0v1M9 11.5v.01M15 11.5v.01",
            ),
            Subject(
                "money",
                "bank mortgage pay payday rent bill tax accountant pension invoice insurance",
                "M3 9l9-5 9 5zM5 9v8M9.5 9v8M14.5 9v8M19 9v8M3 20h18M4 17h16",
            ),
            Subject(
                "home",
                "house viewing move moving estate_agent cleaner clean decorating",
                "M4 11l8-7 8 7M6 9.5V20h12V9.5M10 20v-5h4v5",
            ),
            Subject(
                "garden",
                "garden gardening gardener allotment lawn",
                "M12 21v-9M12 12c0-4-2.5-6-7-6 0 4 2.5 6 7 6zM12 14c0-3 2-5 6.5-5 0 3-2 5-6.5 5zM7 21h10",
            ),
            Subject(
                "baby",
                "baby midwife scan_date babysitting babysitter",
                "M10 3h4M10.5 3v3M13.5 3v3M8 9a3 3 0 0 1 3-3h2a3 3 0 0 1 3 3v10a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2zM8 12h3M8 15.5h3",
            ),
            Subject(
                "work",
                "meeting interview work shift appraisal conference presentation standup review client office",
                "M4 8h16v11H4zM9 8V6a1.5 1.5 0 0 1 1.5-1.5h3A1.5 1.5 0 0 1 15 6v2M4 12.5c5 2 11 2 16 0M12 12.5v2.5",
            ),
        )

    private val byWord: List<Pair<Regex, Subject>> by lazy {
        ALL.flatMap { s -> s.words.map { Regex("(?<![\\p{L}\\d])" + Regex.escape(it) + "(?![\\p{L}\\d])") to s } }
    }
    private val kept = HashMap<String, Subject?>()

    /** What [title] is about, or null when it can't be told. */
    fun of(title: String): Subject? {
        if (title.isBlank()) return null
        val t = title.lowercase()
        return synchronized(kept) {
            if (kept.size > 2_000) kept.clear()
            kept.getOrPut(t) { byWord.firstOrNull { (w, _) -> w.containsMatchIn(t) }?.second }
        }
    }

    fun named(id: String): Subject? = ALL.firstOrNull { it.id == id }
}
