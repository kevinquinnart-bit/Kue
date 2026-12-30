<!-- v2026.12.30 -->
# KueDiary

Your own diary and journal, with no Google account. Part of the Kue apps; this branch is KueDiary only.

- Opens as a book: a leather cover with the person's name or initials stamped on it in gold, tied with a lace. A tap, or a
  swipe any way, unties it and the cover turns over onto the pages. The name is asked for once, on the front page. It, seven
  leathers, a dark or light theme (or the same as the phone) and a handwriting face are in Settings › Look and feel; the
  cover can be switched off.
- Diary: month view, the day picked, and what's coming up; add and change entries, all-day or timed, repeating, with reminders.
- Speak anywhere you can write. In the diary, "dentist on Tuesday at half two, remind me an hour before" fills in what, when
  and the reminder (Spoken.kt). The phone's own speech service listens, on the phone where it can; nothing is recorded.
- Journal: one ruled page a day that turns like a page, a question for when the page is empty, looking back, search, and a
  lock (fingerprint, face or PIN).
- Mindfulness: a breath, then one conversation, a question at a time: how you are, what's on your mind, what is weighing on
  you and a fairer way to put it, one small thing to do, what went right, and something just for you, put in the diary. It
  asks only what follows from what was said, and later asks whether a worry came true. It is self-help, not treatment, and
  helplines are always there (Care.kt).
- Daily, all off until chosen: a thought, a fact, on this day, famous birthdays, the saint, a prayer, star sign and Moon.
- Invites from Gmail, Outlook and iPhones: open or share the invite (its .ics) to KueDiary, then Add or Not now. Cancellations take the entry off.
- A calendar of its own on the phone holds a copy of the diary, so KuePhone's card, reminders and any calendar app show it.
- A copy kept on the phone each day (the last 14), and Save a backup / Restore from a backup as a normal calendar file.
- Diary and Daily panels for KuePhone's home screen.

Where Daily's words come from (app/src/main/assets/daily): saints from the Roman, English, Welsh, Scottish and Irish calendars
(the romcal package), with the empty days filled in by hand; scripture from the World English Bible, with "the Lord" for the
name of God and British spelling; on this day and birthdays from Wikipedia (CC BY-SA), fetched on the phone.

The leather (res/drawable-nodpi/leather.webp) was drawn for KueDiary. The handwriting is Kalam, under
the SIL Open Font License.

Coming next: sync between devices through your cloud drive, CalDAV (iCloud, Outlook), and picking invites up from your inbox by itself.

Every push to this branch tests, builds and publishes the app on the `kuediary` download.
