# Bringing the iPhone versions up to date

v2026.12.31

How the daily catch-up is done. Everything here is on the branch `ios`; the apps' own branches are only read, never
changed.

**Left from 31 December 2026** (take each out once it has been seen). The Macs were still going through these when the
sitting ended, so look at their pictures first: KueDiary's Tasks and a reminder tapped with the app closed; the
weather in KueDiary, KuePhone and KueTV, which comes from Norway now; KueTools' timer told by the iPhone; KuePhotos'
edit saved and a collage; KueVault's What runs out kept after opening again; KueBooks' One word at a time and Read
aloud; KueHome's light called Shelf, which it hadn't found; KuePhone's keypad (0081312 is Japan) and its settings,
where it says it sends no notices and no longer asks to. Nor have the reminders of KueGo, KueHealth and KueTV been
tried with the app closed: their `steps.json` don't go there yet.

1. **Look at the last run first.** `gh api "repos/kevinquinnart-bit/Kue/actions/runs?branch=ios&per_page=4"`: put right
   whatever a check of the last catch-up found wrong.
2. **Follow the apps.** `python3 port/follow.py` finds each app that has moved on, readies it, compiles it for the iPhone
   (about two minutes an app) and names the ones that fit in `apps/at.json`. If it says every app is up to date and step 1
   found nothing, stop: there is nothing to do.
3. **Fit the ones that don't.** What stands in the way is told, and kept in `fetched/APP.txt`; the app's newest code is in
   `fetched/APP`.
   - *A rule finds nothing*: the app's words have changed. Read that place in `fetched/APP` and mend the rule in
     `apps/APP/app.py`, or drop it if what it changed has gone.
   - *Unresolved reference* to something of Android's or Java's: write it for the iPhone in `base/src/iosMain/kotlin`,
     under the name Android gives it, doing what it does there. If only this app needs it, put it in `apps/APP/kotlin`
     (a file there takes the place of the app's own of the same name).
   - *Something no app may do on an iPhone*: leave it out whole, its buttons and words too, never a button that does
     nothing. Name it under "Left out" in `README.md`.
   - *A kind of thing kept was not named*: add the class to `saved` in `app.py`.
   Then `python3 port/follow.py APP` until it fits.
4. **Send it.** Put today's date in the `v` line of each file changed. In `run.json` name the apps that moved in `apps`
   and add one to `turn`: that has a Mac build them and go through their pages. If a new page matters, add it to
   `apps/APP/steps.json`. Commit as `Kue <kue@kue.invalid>`, fetch `refs/heads/ios` again, and push to `refs/heads/ios`.
5. **See that it works.** The check of the code takes about five minutes and must pass for all thirteen. The Macs take
   about forty minutes, five apps at a time. Pictures and `checks.txt` go to the branch `ios-report`: clone it, and
   `python3 port/sheet.py CLONE APP` puts an app's pictures side by side. Look at them; a pass alone doesn't show a page
   that is blank or wrong. Put right what is wrong and go round again. A Mac that is slow, or a radio list or Apple Health
   that didn't answer in time, is no fault of the app's: run that app once more before calling it one.

Worth knowing:

- Tags in this repository have the same names as the branches and hold old code: always say `refs/heads/NAME`. KueTV is
  on `main`.
- Other work goes on in the apps' branches at the same time. An app that moves while this is being done can wait for the
  next day.
- An app that can't be made to fit in a sitting stays at the version in `apps/at.json`, which still builds. Leave it there
  and say so.
- Code that compiles can still close the app as it opens, so the Mac's check counts for more than the compiler's.
- Read what is new in an app even when it compiles (`git diff` from its commit in `apps/at.json`): things kept as JSON,
  words that name Android or Google Play, and promises an iPhone can't keep ("every night", "nothing leaves the phone").
- Send the apps that fit while the rest are being fitted: the Macs are the longest wait, and a later push doesn't stop
  them. One `port/follow.py` at a time: two at once write over each other's `apps/at.json`.
- An iPhone wakes no app at a set time. Reminders are planned ahead, afresh each time: `kue.base.Notices.unplan("kind") {
  Notices.plan("kind|...", at, notice) }`, 60 at most. The iPhone's question comes with the first of them. `notices` in
  `app.py` is what an app's notices are for, where its own words name only new versions.
- In `plist` in `app.py`, `None` takes away a key a part adds. An iPhone takes no notice of `NSAllowsArbitraryLoads` where
  `NSAllowsLocalNetworking` is there too. What is `internal` in `base/` can't be reached from `parts/` and `apps/`.
- In `steps.json`: `{"notice": "words"}` closes the app, waits for the notice with those words and taps it; `{+4}` in
  what is typed is the time four minutes from now; `{"icon": "KueDiary|Add a task"}` holds the app's icon. The
  keyboard covers the foot of a page: swipe up before tapping there. A page under another still answers to its names
  (KuePhone's days are under its keypad): `{"touch": "0.5 0.75"}` touches a place instead.
- An app that sends nothing on an iPhone must not ask to: look at `first.png`, and at what asks in its `MainActivity`.
- KueHome's check talks to a pretend house of lights; what they were told is in `kuehome/lights.txt` on `ios-report`.
- Never say something was checked that wasn't. None of this has been on a real iPhone.
