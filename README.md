# The Kue apps on iPhone

v2026.12.30

The Kue apps' own code, built for the iPhone as well. Each app keeps one set of code: this branch takes it from the app's
own branch as it is built. `apps/at.json` says which version of each, so that an app that has moved on still builds here;
a newer one is named there once it has been tried.

- `base/`: what the apps call on that only Android has (its screens, settings, notices, files, clocks and web calls),
  written for the iPhone.
- `parts/`: more of the same for the few apps that need it (the map, the camera, the photos).
- `apps/`: for each app, its icon and the files an iPhone needs another way.
- `port/port.py`: readies one app's code. `python3 port/port.py kuecar ../KueCar` puts it in `made/kuecar`.
- `ios/`: the few lines of Swift every app opens with, and its checks on a simulated iPhone.
- `port/follow.py`: brings the iPhone versions up to the apps' newest code; `CATCHUP.md` says how that is done.
- `port/patterns.py`: tries each of an app's text patterns, as an iPhone's Kotlin reads some otherwise than Android.
- `.github/workflows/check.yml` builds the code; `iphone.yml` builds the apps on a Mac and runs them.
- `tests/`: a channel list, a book of our own (ebook, PDF, FB2) and a comic, for those checks.

Left out on an iPhone, as Apple lets no app do it: reading other apps' notices and messages, recording calls, other apps'
widgets, working Audible or Spotify from KueSounds, KueSounds' audiobooks on KueBooks' shelf, turning
KueBooks' pages with the volume buttons, and KueTV's tools for a TV.
New versions come by the App Store, so the apps have no updater there.
