# KueCar

The Kue family's car app for Android (v0.1, 13 December 2026). Keeps every car: its number plate, make and model,
the full MOT history from DVSA (passes, fails, advisories, mileage at each test, a warning if the mileage ever went
down, open safety recalls), and the dates that matter: MOT, tax, insurance and service. A reminder comes a month
before, two weeks before, the day before and on the day. Services and fill-ups can be logged, with miles per gallon
and what each car costs a year. No KueCar server: the cars are kept on the phone, and only a number plate goes to DVSA.

DVSA's MOT history service is free. Keys are asked for at
https://documentation.history.mot.api.gov.uk/mot-history-api/register and pasted into Settings › Account.
Without them, a car can still be added by its plate and its dates set by hand.

Every push to the `kuecar` branch builds the app and publishes it as `KueCar.apk` on the `kuecar` download:
https://github.com/kevinquinnart-bit/Kue/releases/download/kuecar/KueCar.apk
