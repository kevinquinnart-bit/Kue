<!-- v2026.12.24 -->
# KueHealth

The Kue family's health app for Android. Steps, sleep and heart rate from your watch's app
(or any app that shares with Android's Health Connect), read only. Today's steps against a goal, last night's sleep
with its stages, heart rate now and through the day, the week as bars, and which app each reading comes from.
No KueHealth server: readings never leave the phone.

Your care: GP, pharmacy and private cover contacts, the NHS number, and each country's official pages (Care.kt). Links
only; nothing is fetched.

Past readings: brings in the files Samsung (locked zips too), Fitbit, Apple Health, Garmin and Withings give out, and
plain .csv tables, all read on the phone. Bring.kt reads them, History.kt settles them, Past.kt keeps them.

Every push to the `kuehealth` branch builds the app and publishes it as `KueHealth.apk` on the `kuehealth` download:
https://github.com/kevinquinnart-bit/Kue/releases/download/kuehealth/KueHealth.apk
