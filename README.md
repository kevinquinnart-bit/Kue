<!-- v2026.12.31 -->
# KueVault

One safe home for your files, across the storage you own: Google Drive (any number of accounts), your home computer's shared folder, and later OneDrive and Dropbox. Each section (Photos, Music, Films, Documents, My things, Backups) lives in one place you choose; KueVault never splits a section across accounts to get round storage limits. It sees only the files it puts in each place's KueVault folder.

My things keeps a file for everything you own: its receipt or invoice, warranty, manual and photos. Receipts and labels are scanned and read on the phone (make, model, serial number, shop, date, price, warranty); a product barcode is looked up in Open Products Facts; Amazon's order history (from "Request your data") brings in past orders. Manuals can be asked questions, typed or spoken, and the answer (the manual's own words, with its page) read out. A warranty reminder comes 30 and 7 days before it ends.

KueVault Shrink (pc/shrink) is a Windows program that makes films smaller before they go in: the picture re-made in H.265, sound and subtitles copied, every copy checked (length, tracks, three parts played through) before it takes the film's place, and the old film sent to the Recycle Bin or a "Before Shrink" folder, never deleted. Download: https://github.com/kevinquinnart-bit/Kue/releases/download/kueshrink/KueVaultShrink.exe

The home-computer test runs against a real shared folder when one is given: KUEVAULT_SMB=host/share/user/password.

Every push to the `kuevault` branch builds the app and publishes it as `KueVault.apk` on the `kuevault` download:
https://github.com/kevinquinnart-bit/Kue/releases/download/kuevault/KueVault.apk

New on 31 December 2026:

- **Sealed**: files locked on the phone (AES-256, the key made from a password) before they go to any place, names and all. The key can be printed as two halves for two people: either alone opens nothing.
- **Another cloud**: any cloud with a WebDAV address (Nextcloud, ownCloud, Koofr, pCloud, a network drive's own) is a place too, away from home as well.
- **My things**: what it all cost, a list for an insurer, where each thing is kept, who it is lent to (with a reminder each month).
- **Boxes**: what is in each box in the loft, with a label to print and read back.
- **What runs out**: passports, licences, insurance, with the date read off a photo and notice three months, a month and a week before.
- **For someone you trust**: one paper that says where everything is, with no password on it.
- **Search everything › Twice**: files kept twice in the same place.
