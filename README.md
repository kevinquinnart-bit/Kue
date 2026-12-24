<!-- v2026.12.24 -->
# KueDiary

Your own diary and journal, with no Google account. Part of the Kue apps; this branch is KueDiary only.

- Month view, the day picked, and what's coming up; add and change entries, all-day or timed, repeating, with reminders.
- Invites from Gmail, Outlook and iPhones: open or share the invite (its .ics) to KueDiary, then Add or Not now. Cancellations take the entry off.
- A calendar of its own on the phone holds a copy of the diary, so KuePhone's card, reminders and any calendar app show it.
- A copy kept on the phone each day (the last 14), and Save a backup / Restore from a backup as a normal calendar file.
- Diary and Daily panels for KuePhone's home screen.
- Journal: a mood, three good things, a question to write about, looking back, search, and a lock (fingerprint, face or PIN).
- Worries: one worked through in ten short steps (what happened, how likely it feels, the evidence, how it could go, a fairer
  thought, what can be done), rated before and after, then how it turned out. It is a self-help record, not treatment.
- Creative habits, after The Artist's Way: morning pages with a word count, a weekly artist date, a weekly check-in.
- Daily: a thought, a fact, on this day, famous birthdays, the saint, a prayer, star sign and Moon. Each can be switched off.

Where Daily's words come from (app/src/main/assets/daily): saints from the Roman, English, Welsh, Scottish and Irish calendars
(the romcal package), with the empty days filled in by hand; scripture from the World English Bible, with "the Lord" for the
name of God and British spelling; on this day and birthdays from Wikipedia (CC BY-SA), fetched on the phone.

Coming next: sync between devices through your cloud drive, CalDAV (iCloud, Outlook), and picking invites up from your inbox by itself.

Every push to this branch tests, builds and publishes the app on the `kuediary` download.
