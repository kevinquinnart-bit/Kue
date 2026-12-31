<!-- v2026.12.31 -->
# KueDiary

Your own diary and journal, with no Google account. Part of the Kue apps; this branch is KueDiary only.

- Opens as a book: a leather cover with the person's name or initials stamped on it in gold, tied with a lace. A tap, or a
  swipe any way, unties it and the cover turns over onto the pages. The name is asked for once, on the front page. It, seven
  leathers, a dark or light theme (or the same as the phone) and a handwriting face are in Settings › Look and feel; the
  cover can be switched off.
- Diary: a month, a week, three days, a day, a list, a year and your tasks (Views.kt). Entries timed or all day, in several
  diaries with their own colours, repeating any way (weekdays, every second Tuesday, until a day), one time or the rest
  changed on its own, with as many reminders as you like, people, a video call, a file or ticket, a time zone of its own.
- Everything Google Calendar's settings have: start of the week, time zones, another calendar's dates, week numbers,
  declined invites, finished tasks, short entries' size, pictures, how invites are added, video calls, theme, notices by
  kind and by diary, quick words, and sharing with other apps.
- Its own reminders, at the minute, with buttons: In 10 minutes, Done, Join, Directions, On my way (Notices.kt).
- Tasks: with a day, a time, or neither; late ones stay in sight; "fit it in" offers the next free gap long enough.
- What other calendars don't do:
  - Says what's due again. It notices what comes round without being set to repeat, a haircut every five weeks or lunch
    with a friend, and says when it's time (Rhythms.kt).
  - Gets you out on time. Get ready, then Time to go; On my way teaches it how long you take once told, and the next one
    comes that much sooner (Away.kt).
  - The page is lit as the sky is: dawn, daylight and dusk down the hours for where you are, and rain on the hours it's due.
  - The time until the next thing is a ribbon you can see getting shorter; countdowns are in sleeps and weekends.
  - A photographed letter, a pasted message or one shared from another app becomes an entry, read on the phone (Gleaned.kt).
  - "When I'm free" sends free times and nothing else. An entry shown as a code goes into any phone that points its camera.
  - Sealed notes: a letter to yourself that can't be read until its day.
  - Last time you did the same thing, and Same again. A full day says so and offers a clearer one. What to take with you.
- Bank holidays for 12 countries worked out in the app; the weather if you choose a town (MET Norway, CC BY 4.0).
- Today and the month on the home screen, and Add, Speak and Task when the icon is held.
- Speak anywhere you can write. In the diary, "dentist on Tuesday at half two, remind me an hour before" fills in what, when
  and the reminder (Spoken.kt). The phone's own speech service listens, on the phone where it can; nothing is recorded.
- Journal: one ruled page a day that turns like a page, a question for when the page is empty, looking back, search, and a
  lock (fingerprint, face or PIN).
- Mindfulness: a breath, then one conversation, a question at a time: how you are, what's on your mind, what is weighing on
  you and a fairer way to put it, one small thing to do, what went right, and something just for you, put in the diary. It
  asks only what follows from what was said, and later asks whether a worry came true. It is self-help, not treatment, and
  helplines are always there (Care.kt).
- Daily, all off until chosen: a thought, a fact, on this day, famous birthdays, the saint, a prayer, star sign and Moon.
- Invites from Gmail, Outlook and iPhones: open or share the invite (its .ics) to KueDiary, then going, maybe or no. Cancellations take the entry off.
- A calendar of its own on the phone holds a copy of the diary, so KuePhone's card and any calendar app show it.
- A copy kept on the phone each day (the last 14), and Save a backup / Restore from a backup as a normal calendar file.
- Diary and Daily panels for KuePhone's home screen.

Where Daily's words come from (app/src/main/assets/daily): saints from the Roman, English, Welsh, Scottish and Irish calendars
(the romcal package), with the empty days filled in by hand; scripture from the World English Bible, with "the Lord" for the
name of God and British spelling; on this day and birthdays from Wikipedia (CC BY-SA), fetched on the phone.

The leather (res/drawable-nodpi/leather.webp) was drawn for KueDiary. The handwriting is Kalam, under
the SIL Open Font License.

Time-zone cities (assets/zones.txt) are from the tz database, which is in the public domain. The weather is
MET Norway's, free for apps that are sold too, by the terms at api.met.no/doc/TermsOfService (accepted 31 December 2026).

Coming next: sync between devices through your cloud drive, CalDAV (iCloud, Outlook), and picking invites up from your inbox by itself.

Every push to this branch tests, builds and publishes the app on the `kuediary` download.
