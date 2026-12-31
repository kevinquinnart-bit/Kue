<!-- v2026.12.31 -->
# KueHealth

The Kue family's health app for Android. Steps, sleep and heart rate from your watch's app
(or any app that shares with Android's Health Connect), read only. Today's steps against a goal, last night's sleep
with its stages, heart rate now and through the day, the week as bars, and which app each reading comes from.
No KueHealth server: readings never leave the phone.

Your care: GP, pharmacy and private cover contacts, the NHS number, and each country's official pages (Care.kt). Links
only; nothing is fetched.

How you feel: symptoms written down in two taps, in the doctor's summary, and What goes with what, which looks through
the last month for things that go together (Selves.kt; Welch's t, six days or more on each side, and never said as one
causing the other). Check yourself: pulse from a fingertip on the camera, standing from a chair in 30 seconds (counted by
the phone in a pocket, beside CDC STEADI's figures), one leg (beside Springer and others, 2007), and reactions. An
emergency card for the lock screen, slow breathing, and counting the days since giving something up.

Past readings: brings in the files Samsung (locked zips too), Fitbit, Apple Health, Garmin and Withings give out, and
plain .csv tables, all read on the phone. Bring.kt reads them, History.kt settles them, Past.kt keeps them.

Every push to the `kuehealth` branch builds the app and publishes it as `KueHealth.apk` on the `kuehealth` download:
https://github.com/kevinquinnart-bit/Kue/releases/download/kuehealth/KueHealth.apk
