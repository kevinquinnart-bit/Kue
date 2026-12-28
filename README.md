<!-- v2026.12.28 -->
# KueTV

An IPTV app for Android TV and Android phones (one app, it lays itself out for each), written from scratch. No code from any other IPTV player.

- `app/src/main/java/art/kquinn/kuetv/Provider.kt`: signing in to the provider and loading channels and films
- `PhoneSetup.kt`: typing the provider details on a phone instead of with the remote
- `MainActivity.kt`: opening the app, and what is over everything else; `MainScreen.kt`: the bar at the top and the part showing under it
- `HomePage.kt`, `GuidePage.kt`, `ProgrammePages.kt`, `SearchPage.kt`, `RecordingsPage.kt`, `AppsPage.kt`, `CategoriesPage.kt`, `YourThingsPage.kt`: each part
- `TitlePages.kt`, `PeopleSheets.kt`, `Posters.kt`: films, series and who is in them
- `AccountPages.kt`, `VpnPage.kt`, `AddOnPages.kt`, `HelpPages.kt`: sign-ins, the VPN, add-ons, updates and the report
- `Theme.kt`: colours, letters and signs; `Parts.kt`: the rows, boxes and buttons every page is made of; `PopUps.kt`: the menus
- `KueMotion.kt`: how things move, and for how long
- `Opening.kt`: the logo putting itself together as KueTV opens; its pictures are made by `art/opening/make_opening.py`
- `Exit.kt`: out of KueTV to the TV's own home screen
- `Player.kt`: the player
- `Device.kt`: telling a TV from a phone
- `Updates.kt`: checking for a newer KueTV each time it opens, and putting it on; `Prepared.kt`: on a TV, while it is off, with KueTV's code made ready to run
- `OneScreen.kt`: opening KueTV, always the one screen of it
- `TvApps.kt`: the free UK and Irish TV apps (opens them, or the app store)
- `PhoneLink.kt`, `Relay.kt`: the TV's Irish players fetching through the phone's connection
- `app/src/test`: tests against a pretend provider

Every push to the `main` branch builds the app and publishes it as `KueTV.apk` on the `kuetv` release. Each build is also put on the old `kuetv2` release as `KueTV2.apk`, so apps up to 0.1.156 still find it.
