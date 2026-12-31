# v2026.12.31
import re

name = 'KueVault'
saved = ['MailYear', 'Kept', 'Item', 'Paperwork', 'Thing', 'Box', 'Renewal']
parts = ['google', 'homeshare', 'mail', 'photos', 'reading', 'camera', 'speech', 'sqlite', 'lock']
plist = {
    'NSCameraUsageDescription': 'To scan receipts and take photos of your things.',
    'NSPhotoLibraryUsageDescription': 'To back up your photos and videos to your own drive when you ask, and to bring them back.',
    'CFBundleDocumentTypes': [
        {'CFBundleTypeName': 'Paper', 'LSHandlerRank': 'Alternate',
         'LSItemContentTypes': ['com.adobe.pdf', 'public.image', 'public.plain-text', 'public.html', 'public.email-message']},
    ],
    'LSSupportsOpeningDocumentsInPlace': True,
}


background = ['Host.leaving += { art.kquinn.kuevault.Reminders.start(kue.base.Phone.app) }']


def headed(text):
    """A page's way back is named: set after the brackets, it lands on what stands at the header's end and is done at once."""
    at = 0
    while True:
        m = re.compile(r'\bTitle\((.*)\) \{').search(text, at)
        if not m:
            return text
        end, deep = m.end(), 1
        while deep:
            deep += {'{': 1, '}': -1}.get(text[end], 0)
            end += 1
        text = text[:m.start()] + f'Title({m.group(1)}, onBack = {{' + text[m.end():end] + ')' + text[end:]
        at = m.end()


edits = {
    'Mail.kt': [
        ('c.getString(c.getColumnIndexOrThrow("path")),', 'c.getString(c.getColumnIndexOrThrow("path"))!!,'),
    ],
    # The iPhone asks once, and then every photo and video can be backed up.
    'PhoneMedia.kt': [
        ('if (Build.VERSION.SDK_INT >= 33 && BuildConfig.STORE) emptyArray()\n        else if', 'if'),
        ('get() = BuildConfig.STORE && Build.VERSION.SDK_INT >= 33', 'get() = false'),
        ("They're in Pictures and Movies, in KueVault folders.", "They're in Photos, in an album called KueVault."),
    ],
    # An iPhone looks at nothing by itself while KueVault is closed: what is to be told is planned ahead.
    'Reminders.kt': [
        without('Check'),
        instead('start', '''    fun start(context: Context) {
        val c = context.applicationContext
        if (Things.all.isEmpty()) Things.init(c)
        if (Keeps.renewals.isEmpty()) Keeps.init(c)
        if (!allowed(c)) return
        kue.base.Notices.keep(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        kue.base.Notices.unplan("due") { plan(c) }
    }

    /**
     * Notices at nine in the morning, with KueVault open or closed: planned afresh as it opens, as it is left and when
     * something is added. Each is told once.
     */
    private fun plan(c: Context) {
        val prefs = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        // What was planned for a time gone by has been told.
        val said =
            prefs.getStringSet("said", emptySet()).orEmpty() +
                prefs.getStringSet("planned", emptySet()).orEmpty().filter { it.substringBefore(' ').toLong() <= now }.map { it.substringAfter(' ') }
        fun nine(on: LocalDate) = on.atTime(java.time.LocalTime.of(9, 0)).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val first = Things.today().let { if (nine(it) > now) it else it.plusDays(1) }
        class One(val on: LocalDate, val mark: String, val title: String, val text: String)
        val all = ArrayList<One>()
        fun add(on: LocalDate, mark: String, title: String, text: String) {
            if (mark !in said) all += One(on, mark, title, text)
        }
        for (r in Keeps.renewals) for (m in listOf(90, 30, 7)) {
            val end = LocalDate.ofEpochDay(r.day)
            val on = maxOf(end.minusDays(m.toLong()), first)
            val left = ChronoUnit.DAYS.between(on, end).toInt()
            if (Keeps.mark(left) == m)
                add(on, r.id + ":" + m + ":" + r.day, r.name + " runs out " + Keeps.inWords(left), "On " + Keeps.date(r.day) + "." + (if (r.notes.isBlank()) "" else " " + r.notes))
        }
        for (t in Things.all.toList()) {
            val since = t.lentDay?.let { LocalDate.ofEpochDay(it) }
            if (since != null && t.lent.isNotBlank()) {
                val gone = ChronoUnit.MONTHS.between(since, first).toInt()
                for (m in maxOf(gone, 1)..gone + 6)
                    add(maxOf(since.plusMonths(m.toLong()), first), Keeps.lentMark(t, m), t.title + " is still lent out", "To " + t.lent + ", " + (if (m == 1) "a month" else "$m months") + " now. If it's back, say so on its page.")
            }
            val end = t.warrantyEnds ?: continue
            for (m in listOf(30, 7)) {
                val on = maxOf(end.minusDays(m.toLong()), first)
                val left = ChronoUnit.DAYS.between(on, end).toInt()
                if (left < 0 || (left > 7) != (m == 30)) continue
                val text = t.title + "'s warranty ends " + (if (left == 0) "today" else "in $left day" + (if (left == 1) "" else "s")) + ", on " + Keeps.date(end.toEpochDay()) + "."
                add(on, mark(t, left), "Warranty ending", "$text If anything is wrong with it, claim before then.")
            }
        }
        // An iPhone keeps 64 at most.
        val next = all.sortedBy { it.on }.take(60)
        for (n in next) {
            val notice = NotificationCompat.Builder(c, CHANNEL).setContentTitle(n.title).setContentText(n.text).build()
            kue.base.Notices.plan("due|" + n.mark, nine(n.on), notice)
        }
        prefs.edit().putStringSet("said", said).putStringSet("planned", next.map { nine(it.on).toString() + " " + it.mark }.toSet()).apply()
    }
'''),
        ("This phone has no voice to read with. It can be added in the phone's Settings, under Text-to-speech.",
         "This iPhone has no voice to read with. One can be added in Settings, under Accessibility, Read and Speak."),
    ],
    'ThingsUi.kt': [
        headed,
        ('else i.getParcelableExtra(Intent.EXTRA_STREAM)', 'else i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri'),
        ("This phone's scanner isn't available (it needs Google Play services). Take a photo instead.",
         "This iPhone's scanner isn't available. Take a photo instead."),
        ('For an email: in Gmail tap the three dots, Print, then Save as PDF, and pick that PDF here. Or share it straight to KueVault.',
         'For an email: in Mail tap the arrow, Print, then the share button, and choose KueVault. Or save it to Files and pick it here.'),
    ],
    'Ui.kt': [
        ("When you set up the new phone and restore from your Google account, then put KueVault on, it's all there.",
         "Set up the new iPhone from your iCloud backup and KueVault comes back with it all there."),
    ],
    # An iPhone carries on for a moment after the app is left, then stops until it is opened again.
    'MailUi.kt': [
        ('"As one mail file per year that Thunderbird and other mail programs open."',
         '"As one mail file per year that Thunderbird and other mail programs open. Keep KueVault open while mail comes out: left, it stops, and carries on from there next time."'),
    ],
}
