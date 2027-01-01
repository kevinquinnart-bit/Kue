<!-- v2026.12.31 -->
# KueTV

An IPTV app for Android TV and Android phones (one app, it lays itself out for each), written from scratch. No code from any other IPTV player.

- `app/src/main/java/art/kquinn/kuetv/Provider.kt`: signing in to the provider and loading channels and films
- `PhoneSetup.kt`: typing the provider details on a phone instead of with the remote
- `MainActivity.kt`: opening the app, and what is over everything else; `MainScreen.kt`: the bar at the top and the part showing under it
- `HomePage.kt`, `GuidePage.kt`, `ProgrammePages.kt`, `SearchPage.kt`, `RecordingsPage.kt`, `AppsPage.kt`, `CategoriesPage.kt`, `YourThingsPage.kt`: each part
- `Finder.kt`: searching the lists by name, whatever way it is typed, a slip of the finger included
- `TitlePages.kt`, `PeopleSheets.kt`, `Posters.kt`: films, series and who is in them
- `AccountPages.kt`, `VpnPage.kt`, `AddOnPages.kt`, `HelpPages.kt`: sign-ins, the VPN, add-ons, updates and the report
- `Theme.kt`: colours, letters and signs; `Parts.kt`: the rows, boxes and buttons every page is made of; `PopUps.kt`: the menus
- `KueMotion.kt`: how things move, and for how long
- `Opening.kt`: the logo putting itself together as KueTV opens; its pictures are made by `art/opening/make_opening.py`
- `Exit.kt`: out of KueTV to the TV's own home screen
- `TvHome.kt`: KueTV as the TV's own home screen, and keeping that place; `HomeGuard.kt`: the Home button, and opening KueTV when the TV comes on; `TvStart.kt`: switching that on; `TvDebugging.kt`: the TV's own debugging, which both go through
- `Share.kt`: sharing a recording, programme or film: the phone's share list, or a code to scan on a TV
- `Player.kt`: the player; `Engine.kt`: what it opens a stream with
- `Subtitles.kt`: a stream's own subtitles, or others when it sends none; `AutoSubs.kt`: made on the device from the sound; `RecorderWords.kt`: made by the cloud recorder
- `Together.kt`: choosing a film between everybody in the room, and the way back to where someone nodded off
- `Towns.kt`: where the TV is, one town for each home it is used in; `Weather.kt`, `Norway.kt`: its weather
- `Device.kt`: telling a TV from a phone
- `Updates.kt`: checking for a newer KueTV each time it opens, and putting it on; `Prepared.kt`: on a TV, while it is off, with KueTV's code made ready to run
- `OneScreen.kt`: opening KueTV, always the one screen of it
- `TvApps.kt`: the free UK and Irish TV apps (opens them, or the app store)
- `Remote.kt`, `RemotePage.kt`: the phone as the TV's remote, and something found on the phone played on the TV
- `Sync.kt`, `Sealed.kt`: the TV and the phone keeping in step, in words only they can read
- `Safe.kt`: the sign-ins kept on the device, and everything with one in it, locked with a key from the device's own key store
- `PhoneLink.kt`, `Relay.kt`: the TV's Irish players fetching through the phone's connection
- `app/src/test`: tests against a pretend provider
- `cloud-recorder/recorder.py`: the cloud recorder, a small server's program that records while the TV is off, writes down what is said in each recording, and gives one a link of its own when it is shared, a secure one (https) with a certificate from Let's Encrypt when port 443 is let in to it; `pack-words.sh` packs what it does that with
- `.github/scripts/quick-model.py`: makes the words model for the TV quicker to get ready

Every push to the `main` branch builds the app and publishes it as `KueTV.apk` on the `kuetv` release. Each build is also put on the old `kuetv2` release as `KueTV2.apk`, so apps up to 0.1.156 still find it.

## The subtitles are made with

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) by the k2-fsa project (Apache License 2.0) and [ONNX Runtime](https://github.com/microsoft/onnxruntime) by Microsoft (MIT)
- On the device: [Kroko ASR](https://huggingface.co/Banafo/Kroko-ASR) by Banafo (CC BY-SA)
- On the cloud recorder: [Parakeet TDT 0.6B V2](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2) or [Parakeet TDT-CTC 110M](https://huggingface.co/nvidia/parakeet-tdt_ctc-110m) by NVIDIA (CC BY 4.0)

Weather: based on data from MET Norway (api.met.no), CC BY 4.0, by the terms at api.met.no/doc/TermsOfService (accepted 31
December 2026).

Towns (`app/src/main/assets/towns.txt`): from GeoNames (geonames.org), CC BY 4.0, by way of the npm packages cities.json
1.1.67 and all-the-cities 3.1.0: every place of 1,000 people or more in the UK and Ireland, 15,000 elsewhere.

What's new on the services, series, their scores and pictures: TVmaze (tvmaze.com), CC BY-SA 4.0, which allows any use with
that credit. Films, people, review scores and links to titles on the streaming services: Wikidata (CC0). The country a
connection comes out in: country.is (free for commercial use; it says it keeps no logs).

Photos of people: Wikimedia Commons, each under its own licence. The photographer and licence are shown with every photo, or
under Photo credits on a film's or series' page, with the photo's own page a tap away on a phone.
