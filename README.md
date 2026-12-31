<!-- v2026.12.31 -->
# KueCar

The Kue family's car app for Android. Keeps every car: its number plate, make and model,
the full MOT history from DVSA (passes, fails, advisories, mileage at each test, a warning if the mileage ever went
down, open safety recalls), and the dates that matter: MOT, tax, insurance and service. A reminder comes a month
before, two weeks before, the day before and on the day. Services and fill-ups can be logged, with miles per gallon
and what each car costs a year. Cheapest fuel near you, or near any town or postcode, from the government's Fuel Finder:
the whole UK list comes down and is searched on the phone, a station's price starts a fill-up, and directions open in
KueGo. Where I parked keeps the car's place (asked for when the phone leaves the car's Bluetooth, if chosen), points an
arrow back to it and says when to set off to beat the ticket. Before the next MOT lists what the last tester warned of,
how many MOTs running have said so, and whether a service since put it right. Work miles are added up at HMRC's rate
(55p from April 2026, or your own) and sent as a spreadsheet; What it costs gives every kind of cost and pence a mile;
the glovebox keeps breakdown and insurance numbers, tyre pressures and photos of the papers; What's that light? says
whether to stop; After a crash gives the steps, takes the details and sends them in one go; and a car's whole history
can be sent to a buyer. No KueCar server: the cars are kept on the phone, and only a number plate goes to DVSA.

DVSA's MOT history service is free. Keys are asked for at
https://documentation.history.mot.api.gov.uk/mot-history-api/register and pasted into Settings › Account.
Without them, a car can still be added by its plate and its dates set by hand.

Fuel prices need no keys: they come from Fuel Finder's open file, made twice a day. With free Fuel Finder keys
(https://www.gov.uk/guidance/access-the-latest-fuel-prices-and-forecourt-data-via-api-or-email) pasted into Settings ›
Account they are live. It answers UK connections. Contains public sector information licensed under the Open Government
Licence v3.0.

Every push to the `kuecar` branch builds the app and publishes it as `KueCar.apk` on the `kuecar` download:
https://github.com/kevinquinnart-bit/Kue/releases/download/kuecar/KueCar.apk
