<picture>
  <source media="(prefers-color-scheme: dark)" srcset="art/mark-dark.svg">
  <img src="art/mark-light.svg" alt="" width="56">
</picture>

# Discothēcē

*Discothēcē* is built like *bibliothēcē*, a library of books, so it means "a library of records" (in modern Greek, *δισκοθήκη* still means a record collection). The mark is its D: a record halfway out of its sleeve, seen from the side.


A personal Android app for cataloguing vinyl, CDs and cassettes into your Discogs collection.

- **Batch barcode scanning.** Scan record after record into a crate, then review the batch: choose the right pressing, search for records Discogs couldn't match, see what you already own, and add everything in one go.
- **Records without a barcode.** Photograph the centre label, the spine or the back of the sleeve. The text is read on the phone (ML Kit, offline; the photo is never saved or uploaded), then the app searches Discogs by barcode, catalogue number and names, and lists the likely matches with the reason for each. You pick the right one, or add it to the crate to choose later.
- **Your Discogs collection on the phone.** Browse it as a shelf of spines or a grid of covers. Search, sort and filter it, and open a release for its tracklist and your copy's details.
- **Edit your collection.** Move copies between folders, set the rating, edit conditions and notes, remove copies, manage folders and your wantlist. Edits made offline wait on the phone and go out when you're back online.
- **Safe by default.** Test mode is on until you switch it off in Settings. While it's on, new records go into a `Scanner Test` folder, and edits are limited to folders whose name starts with "Scanner Test".

Discogs is the source of truth. Nothing is sent anywhere except the Discogs API; label photos stay on the phone.

**On a Mac too.** [Discothēcē for Mac](https://github.com/petroskon18/discothece-mac) is the sister app: it records your vinyl side by side from the same Discogs collection and turns each record into a lossless album and an iPod audiobook with a chapter per song. Catalogue on the phone, digitize on the Mac.

## Install

Download `discothece-<version>.apk` (`crate-scanner-<version>.apk` up to 0.2.0) from [Releases](../../releases) and open it on your phone. Android will ask you to allow installs from your browser or file manager. The app needs Android 8.0 or later on an ARM phone (nearly all are; emulators and x86 Chromebooks are left out to keep the download small).

## Connect your Discogs account

The app ships **without** a Discogs app key. An OAuth consumer secret can't be kept secret inside an APK, so you register your own Discogs application and use its key:

1. On discogs.com, go to **Settings → Developers → Create an application**. Use any name, and set the callback URL to `crate-scanner://oauth`.
2. In the app, open **Settings → Your Discogs app key**, paste the **Consumer Key** and **Consumer Secret**, and tap **Save app key**. The key is checked with Discogs, then stored encrypted on the phone with Android Keystore.
3. Tap **Sign in with Discogs**. You type your password on discogs.com in the browser, never in the app.

Instead of steps 1–3 you can paste a personal access token (**Settings → Developers → Generate token** on discogs.com) under **Personal access token**.

## Build

Needs JDK 21 and the Android SDK.

```bash
./gradlew :app:assembleDebug
```

Optional entries in `local.properties`, which git ignores:

```properties
discogs.token=...            # personal token, used by debug builds only
discogs.consumerKey=...      # your Discogs app key, used by debug builds only
discogs.consumerSecret=...
release.storeFile=/path/to/release.jks
release.passwordFile=/path/to/release.password
```

`PLAN.md` has the build plan and the notes from each phase.
