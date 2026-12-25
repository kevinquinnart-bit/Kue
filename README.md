# The Kue apps on iPhone

v2026.12.25

The Kue apps' own code, built for the iPhone as well. Each app keeps one set of code: this branch takes it from the app's
own branch as it is built, so a change to the app reaches both phones.

- `base/`: what the apps call on that only Android has (its screens, settings, notices, files, clocks and web calls),
  written for the iPhone.
- `parts/`: more of the same for the few apps that need it (the map, the camera, the photos).
- `apps/`: for each app, its icon and the files an iPhone needs another way.
- `port/port.py`: readies one app's code. `python3 port/port.py kuecar ../KueCar` puts it in `made/kuecar`.
- `ios/`: the few lines of Swift every app opens with, and its checks on a simulated iPhone.
- `.github/workflows/check.yml` builds the code; `iphone.yml` builds the apps on a Mac and runs them.
