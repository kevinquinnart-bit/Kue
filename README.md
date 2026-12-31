<!-- v2026.12.31 -->
# KueSounds

A music player for Android phones (and, later, Android TV). It plays the music kept in a Google Drive, straight from the Drive. A sister app to KueTV, in the same colours and font.

- `Google.kt`: signing in to the music's Google account with the phone's own Google sign-in (read only)
- `Drive.kt`: listing the music, folders and covers in the Drive
- `Scanner.kt`: finding the music, then reading each song's details from the file
- `Library.kt`: albums, artists, songs, folders and search, kept on the phone
- `PlaybackService.kt`: the player, which carries on with the screen off
- `Playing.kt`: the screens' side of the player
- `Ui.kt`: the frame round every page and the parts they are made of
- `HomeUi.kt`, `ListsUi.kt`, `AlbumUi.kt`, `SearchUi.kt`, `MoreUi.kt`, `PlayerUi.kt`, `SoundUi.kt`, `SettingsUi.kt`, `WelcomeUi.kt`: the pages
- `PopUpsUi.kt`: the menus and questions; `FixFilesUi.kt`, `SortUi.kt`: putting the music files right
- `KueMotion.kt`, `Motion.kt`: how things move, and for how long
- `Beat.kt`, `InStep.kt`: the beat of each song, learnt as it plays, and music fitted to someone's own steps
- `Quiz.kt`, `Practise.kt`, `FunUi.kt`: name that tune from their own songs; a part of a song slower, in another key, again and again; the songs of their years
- `Phones.kt`: headphones' own faults evened out from published measurements (AutoEq), kept for each pair
- `Listens.kt`: what is played, kept at ListenBrainz when a key is put in
- `Updates.kt`: checking for a newer KueSounds each time it opens
- `app/src/test`: checks against pretend Drive listings

Every push to the `kuesounds` branch builds the app and publishes it as `KueSounds.apk` on the `kuesounds` download. That download is never marked "latest", so KueTV's Downloader code is not affected.

Google's sign-in knows the app by its package name `art.kquinn.kuesounds` and its signing key (SHA-1 `17:05:AF:FC:99:35:B9:25:31:9E:4C:10:54:85:A8:99:C9:69:29:2B`), entered once as an Android client in the Google Cloud project.
