# PLAN — Discogs batch scanner (Plan C + Direction 1 "Record shelf")

Chosen 2026-12-08: **Plan C** (full library, offline-first, plus no-barcode photo recognition) and **Design direction 1, "Record shelf"**.
Brief: `CLAUDE.md`. Every write to Discogs goes to the `Scanner Test` folder until the user says otherwise.

## Decisions and assumptions

- Package / applicationId: `app.crate.scanner` (debug: `app.crate.scanner.debug`). App name "Crate".
- Toolchain: JDK 21 (Homebrew `openjdk@21`), Android SDK at `/opt/homebrew/share/android-commandlinetools`, Gradle wrapper 9.x.
  Use `scripts/env.sh` to set `JAVA_HOME` / `ANDROID_HOME` before running Gradle.
- compileSdk **37.2** (core-ktx 1.19 requires it), targetSdk **37**, minSdk 26.
- Versions: AGP 9.5.3, Kotlin 2.4.21 (Hilt 2.61 can't read 2.5 metadata yet), KSP 2.3.15, Compose BOM 2026.12.00, Hilt 2.61, Room 2.8.5, CameraX 1.7.0, ML Kit barcode 17.3.0 / text-recognition 16.0.1, Retrofit 3.0.0, OkHttp 5.5.1, kotlinx.serialization 1.13.0, Coil 3.7.0, WorkManager 2.12.0, DataStore 1.3.0, Tink 1.24.0.
- Test device: Pixel 9 over USB. Don't change the phone's system settings (dark mode included). Check light/dark inside the app.
- The user's Discogs collection was empty when Phase 2 was checked (All = 0). The Phase 4 "real data" preview needs some records first: scanned in Phase 6, or added by the user.
- User-Agent: `Discothece/0.2 (personal Android collection app)` (ASCII: headers can't carry ē). It doesn't include the user's details.
- Development auth: personal token in `local.properties` (`discogs.token=…`, git-ignored), passed in through `BuildConfig` in debug builds only.
- Folder rename param is not in the docs. We assume `name` (same as create) and check it against the live API.

## Discogs API — checked against live docs on 2026-12-08

Differences from the brief are marked **(diff)**.

- **(diff)** *Every* request must be authenticated, not just search. The limit is 60 req/min on a moving 60 s window, with headers `X-Discogs-Ratelimit`, `-Used`, `-Remaining`. On a 429, wait for the window to reset.
- A unique User-Agent is required. Without one you can get an empty response.
- Token header: `Authorization: Discogs token=<TOKEN>` (confirmed).
- OAuth 1.0a: `GET api.discogs.com/oauth/request_token` → `www.discogs.com/oauth/authorize?oauth_token=…` → `POST api.discogs.com/oauth/access_token`.
  **(diff/detail)** PLAINTEXT signature is recommended (`consumer_secret&token_secret`). Bodies are form-encoded. `oauth_callback` sent with the request token is the *only* callback used, so a custom app scheme works. Request tokens expire after 15 min. Access tokens don't expire. 401/400 errors come back as plain-text bodies.
- **(diff)** Images: signed URLs on `i.discogs.com`. Fetching them needs **no** auth. Never change the URL.
- Search: `barcode`, `q`, `type`, `title`, `release_title`, `artist`, `label`, `catno`, `format`, `country`, `year`, `track`… all confirmed. Only the first 10,000 results can be fetched.
- Folders: folder 0 "All" can't take additions. Folders 0 and 1 can't be renamed. Only empty folders can be deleted.
- Collection items by folder: `per_page` ≤ 100, `sort` ∈ label, artist, title, catno, format, rating, added, year. Items carry `instance_id`, `folder_id`, `rating`, `basic_information` (cover_image, thumb, formats, labels, artists, genres, styles, year), `notes[{field_id,value}]`, and `date_added`.
- Add returns 201 with `instance_id`. Move/rate: POST to the instance URL (body `folder_id`, `rating`) returns 204. DELETE on the same URL removes it.
- **(diff)** Custom fields can't be created through the API, only listed and edited. Dropdown values must match the field's options.
- Wantlist: PUT `/users/{u}/wants/{id}` (`notes`, `rating` 0–5) → 201; DELETE; GET is paginated `wants[]`.
- Release: `GET /releases/{id}` (optional `curr_abbr`). Collection value: `GET /users/{u}/collection/value`.

## Phases

Legend: [ ] todo, [x] done, [~] in progress.

### Phase 1: Setup + adb loop [x]
- [x] Toolchain check (JDK 21, SDK 36/37.2, build-tools, adb)
- [x] Repo, CLAUDE.md, PLAN.md, git
- [x] Discogs docs checked (above)
- [x] Gradle project: version catalog, Compose, Hilt, debug/release build types, `BuildConfig` token
- [x] Theme tokens (paper/charcoal, oxblood accent, Fraunces / Inter / IBM Plex Mono)
- [x] Placeholder home screen
- [x] `adb devices` shows the phone. App installs, launches, and a screenshot is checked
- **Accept:** `./gradlew :app:installDebug` installs the app on the phone; a screenshot shows the themed placeholder.

### Phase 2: Discogs client, rate limiter, token auth [x]
- [x] Retrofit/OkHttp/kotlinx.serialization client; one interceptor for auth + User-Agent (auth only sent to api.discogs.com)
- [x] Rate limiter (sliding 60 s window, 2 below the limit, corrected from headers, backoff 5/10/20/40 s or Retry-After on 429); 12 unit tests
- [x] Token auth: debug BuildConfig token, or paste one in Settings; encrypted storage (Tink AES-256-GCM, keyset wrapped by Keystore). *Saving from Settings not yet tried on the phone: it needs the user to paste a token.*
- [x] `/oauth/identity` → username shown in the app
- [x] Find or create the `Scanner Test` folder (created 2026-12-08 from the app, as the brief says)
- **Accept:** the app shows "Signed in as <user>" on the phone; limiter tests pass.

### Phase 3: Room mirror + full collection pull [x]
- [x] Entities: release, instance (one row per owned copy, keyed by instance_id), folder, custom field, note value, want, sync_meta. Schema exported to `app/schemas/`
- [x] Full pull of folder 0 (paged, 100/page, with progress) plus folders, fields and wants. Runs on first sign-in, after an account change, and from "Rebuild library from Discogs"; applied in one Room transaction, so a failed pull leaves the library untouched
- [x] Unit tests for the merge logic (7), mapping (5), and a 3-page fetch against a mock server (1)
- **Accept:** the whole collection is cached on the phone; the item count matches discogs.com.
- Checked 2026-12-08: 0 copies / 5 wants match Discogs; no re-pull after restart; Rebuild works. Paging past 100 has only been tested against the mock server, because the real collection is empty.

### Phase 4: Library UI (Record shelf) [x]
- [x] **Static preview screen** (shelf + release detail) with real data → screenshot → approved by the user. Built from the wantlist because the collection is empty (user's choice).
  - Spines: colour from the cover (Palette; neutral covers fall back to a muted swatch), height by format (12"/10"/7"/CD/cassette), width by disc count; Greek capitals drop accents; CJK spines set upright (tategaki)
  - Release page: cover with the record sliding out (off when animations are turned off), label · cat no · year · country in mono, tracklist, credits grouped by role, notes; `/releases/{id}` cached in Room for 30 days
  - In-app Appearance setting (Match phone / Light / Dark), with status bar icons following it
  - Room v2 (auto-migration): `release_detail`, `cover_color`. Covers via Coil with a separate no-auth client and a 256 MB disk cache
- [x] Shelf view: one shelf per folder (Uncategorized last) with flat brass labels; spines with cover colour and rotated type
- [x] Cover-grid toggle; search (artist, title, label, cat no; accent- and case-insensitive); sort (artist, title, label, year, date added; natural order); filter sheet (folder, format, decade) with counts; Collection / Wantlist tabs; pull-to-refresh; empty and no-match states
- [x] Release detail: "Your copy / Your N copies" per instance (folder, rating, date added, custom fields), "On your wantlist", tracklist, credits, notes
- [x] Debug-only `SEED_LOCAL` / `CLEAR_LOCAL` broadcasts add or remove local test copies of the wantlist releases (never written to Discogs), so shelves and multi-copy views can be checked while the real collection is empty. Not in release builds.
- Untested on device: paging past 100 records (covered by a mock-server test only); saving a token through Settings.
- **Accept:** browse/search/filter the whole collection on the phone; the user approves the look.

### Phase 5: Scanner + queue [x]
- [x] CameraX + ML Kit bundled model (EAN-13/8, UPC-A/E), continuous analysis at ~720p, torch, 1.6× zoom so the phone can sit far enough back to focus, tap to focus, screen kept on while scanning
- [x] Haptic tick + quiet beep (notification stream, so silent mode mutes it; Sound on/off on the scanner, saved). A held sleeve or repeat within 4 s is dropped; a code already in the crate gets a different buzz and an "already in the crate · +1 copy" line
- [x] Room-backed crate (`scan` table, schema v3, auto-migration), written before any feedback; "12 in the crate" counter; Crate screen with +1 copy / −1 / Remove, "Type a barcode", and "Empty the crate" (confirmed, local only)
- [x] Barcode normaliser + tests: digits only, UPC-A ≡ EAN-13 with a leading zero (one canonical GTIN-13 key), UPC-E expanded, EAN-8 vs UPC-E settled by the camera's format or the check digit, search variants for Phase 6
- [x] Debug-only `DEBUG_SCAN` (`--es barcodes "a,b,c"`) and `CLEAR_CRATE` broadcasts, through the same path as the camera. The app must be running (a force-stopped app doesn't get broadcasts)
- Library has a bottom bar: "Scan records" and "Crate · N"
- Checked on the phone: 8 injected codes → 5 added, 2 repeats (one a UPC-A of an EAN already in), 1 not a barcode; +1 copy; typed code; crate intact after force-stop
- **Not yet checked: the live camera.** The camera permission is the user's to grant; then scan a few real records.
- **Accept:** injected codes appear in the queue; the queue survives the app being killed.

### Phase 6: Review + batch add + duplicates [x]
- [x] Lookups run in a WorkManager job (network constraint, backoff) as soon as a code is scanned, one request at a time through the rate limiter, with progress ("Looking up 3 of 12…"). Barcode forms tried in turn: as read → GTIN-13 → without the UPC leading zero
- [x] **(finding)** Discogs' `barcode=` search is loose (a pen's EAN "found" records; OK Computer gave 67 hits). We keep only releases whose listed barcodes equal the scanned one in canonical form. Many CDs really do share one barcode across dozens of pressings (Nevermind: 100), so lookups fetch 100 per search
- [x] States: Ready (one match or chosen) / Choose a pressing (picker with cover, label, cat no, country, year, format; filter box; owned pressing first) / Not found → "Search Discogs" (artist, title, cat no) or Skip. Skipped can be undone
- [x] "You already own this · <folder>": an owned pressing is held out of "Add all" until "Add another copy"; Choose rows say "You own one of these pressings"
- [x] "Add N to Scanner Test": queued, sent by the same job (so it waits while offline and resumes after the app is killed). Each record keeps a baseline of the instance ids that existed before its first try, so a retry after a crash never adds twice. After adding, the copies are read back and mirrored into the library with their real instance ids
- [x] Writes go only to `Scanner Test` (created on Discogs if missing)
- Checked on the phone against the real account: 23 codes → 22 in the crate (1 repeat), 16 to choose, 2 not found, 4 single matches; chose 16 pressings (one via the filter), found 1 by manual search, skipped 3; added 19 records / 20 copies (Odelay ×2) and **force-stopped the app mid-add**. Discogs then showed exactly 20 copies in Scanner Test, 19 releases, no duplicates. Rescanning added records shows the "already own" flag
- Not checked on the device: the offline wait (it would mean turning the phone's network off, which is a system setting)
- Fixes found on the device: Choose rows now name the album; the "Clear added" button moved to the top bar; action buttons wrap; long artist names on spines end in "…" instead of losing words
- **Test data on Discogs (user's decision, 2026-12-08):** the 20 test copies stay in `Scanner Test` as material for Phase 7. Removing them later is a delete, so ask first.
- **Accept:** the end-to-end 20-barcode test from the brief. ✔

### Phase 7: Library editing + outbox sync
- [x] Move between folders, create/rename/delete folders, custom fields, rating, remove, wantlist
- [x] Outbox (pending marker in the UI) sent by WorkManager; pull → replay → reconcile; drop changes whose target is gone and tell the user
- [x] Background refresh, pull-to-refresh, "Rebuild library from Discogs"
- **Design:** the outbox holds the *state the user wants* per copy (`copy_edit`: target folder, rating, field values, remove) and per want (`want_edit`), not a list of steps. Edits to one copy fold into one row, so order can't go wrong and nothing is sent twice. Each row remembers the folder the copy is in on Discogs (`remoteFolderId`, used in every instance URL) and is updated after each confirmed request, so a send interrupted halfway resumes correctly. Edits apply to the local mirror at once. Rules live in `OutboxLogic` (pure, unit-tested).
- **Sending:** `OutboxSender` via WorkManager (`outbox`, needs a connection, exponential backoff from 30 s). 404 → the copy is gone: drop the change, add a notice, re-pull. 401/408/429/5xx/offline → retry later. Other 4xx (e.g. 422 for a value that isn't a dropdown option) → kept with the error; the record page offers "Try again" / "Undo my change".
- **Refresh:** a full pull (pull-to-refresh, Settings → Rebuild, first sign-in, a 12-hourly background job on Wi-Fi) reads Discogs, replaces the mirror, then replays still-pending rows on top with each copy's real folder from Discogs, dropping rows whose copy was removed on Discogs (with a notice in the library). A shared `SyncLock` keeps a pull from interleaving with a send or a crate add.
- **Test mode (brief 0.5):** Settings → "Only change “Scanner Test” folders", on by default. While on, edits, moves, removals, wantlist changes and folder create/rename/delete are limited to folders whose name starts with "Scanner Test" (wantlist: releases with a copy there). Turning it off asks for confirmation.
- **Simplification (noted for the user):** folder create/rename/delete go straight to Discogs and need a connection, rather than through the outbox (they need Discogs' answer: new folder ids, "folder not empty").
- **Finding:** Discogs keeps **one rating per release**, shared by all copies (rating one Odelay copy changed both). The record page shows one rating; it's sent through the first copy and mirrored to all copies locally.
- **Finding:** the plain `GET /users/{u}/wants` list lagged a just-added want for a few minutes while `GET /wants/{id}` and a sorted list were current. The wantlist pull now asks for `sort=added`.
- **Debug:** `adb shell am broadcast -a app.crate.scanner.debug.OFFLINE -p app.crate.scanner.debug --ez on true|false` makes Discogs calls fail like a lost connection (debug builds only), so offline behaviour can be tested without touching the phone's network settings.
- **Checked on the phone (2026-12-08), with the user's approval for each write:** rating, media/sleeve condition and notes sent and confirmed; offline edits (rating, sleeve, wantlist add) showed "waiting to sync", survived the app being killed, and synced on relaunch; created "Scanner Test B", moved a copy in, renamed the folder, moved the copy back while offline (sent from the right folder once online), deleted the empty folder; removed the second Odelay copy; added Odelay to the wantlist and removed it again. Discogs afterwards: `Scanner Test` 19 copies, no temp folder, wantlist back to its 5 releases. A non-test folder name was refused by test mode with no request sent.
- **Known limits:** a new edit made while the outbox is waiting out a retry backoff waits for that backoff (≤ a few minutes). Folder counts in Settings are adjusted locally for moves and corrected by the next pull.
- **Leftover test data:** OK Computer (Scanner Test) got rating 3 and media condition "Near Mint" from an API format probe; the remaining Odelay copy has rating 3 and sleeve "Generic". All inside `Scanner Test`.
- **Accept:** edits made offline sync once back online ✔ (on the phone, simulated offline + app kill); conflict cases covered by unit tests ✔ (`OutboxLogicTest`, 19 tests: merging, in-flight edits, moves back home, remove after move, replay after pull, gone copies, error classes). 75 unit tests pass.

### Phase 8: OAuth login
- [x] User registered the Discogs app "Crate Scanner" (callback `crate-scanner://oauth`). Key/secret go in `local.properties` (`discogs.consumerKey`, `discogs.consumerSecret`) → `BuildConfig`
- [x] Custom Tabs flow, `crate-scanner://oauth` callback, PLAINTEXT signing, tokens in encrypted storage
- **Flow (checked against the live docs 2026-12-08):** `GET /oauth/request_token` (signature `consumer_secret&`, `oauth_callback`) → Custom Tab on `https://www.discogs.com/oauth/authorize?oauth_token=…` → Discogs redirects to `crate-scanner://oauth?oauth_token=…&oauth_verifier=…` (or `?denied=…`) → `POST /oauth/access_token` (signature `consumer_secret&request_token_secret`, `oauth_verifier`) → `/oauth/identity` check → access token + secret saved with Tink/Keystore. Responses are form-encoded, not JSON.
- **Details:** `OAuth1` (pure, tested) builds headers with RFC 3986 encoding. Both `&` and `%26` in the signature were accepted in a live probe; we send the encoded form. Every request gets a fresh nonce and timestamp. The rate limiter now runs *before* the header interceptor, so a request held back or retried after a 429 is signed when it actually goes out. The pending request token is stored encrypted, so the flow survives the app being killed while the browser is open. A callback is only accepted if its token matches the pending one (no sign-in from a stray link). `MainActivity` is `singleTask` so the redirect closes the Custom Tab and returns to the same screen.
- **Settings:** "Sign in with Discogs" (with progress, Cancel, and plain error messages), "Sign out" (removes the sign-in from the phone; Discogs has no revoke endpoint, so the screen points to discogs.com → Settings → Applications). The personal token section stays as the developer fallback. Saved credentials win over the debug-build token.
- **Finding:** Discogs accepts `rating: 0` on the instance edit (204) but ignores it. Clearing a rating needs `DELETE /releases/{id}/rating/{username}`. The outbox now uses that.
- **Checked on the phone (2026-12-08):** the user signed in themselves in the browser; the app showed "signed in with Discogs · saved on this phone". After a force-stop it restored the sign-in and ran a full pull with OAuth-signed requests. Through OAuth, set the Odelay test copy's rating to 2, then cleared it; Discogs shows 0.
- **Accept:** the user signs in on the phone themselves ✔; the token fallback still works ✔ (unit-tested, and the token path is unchanged). 86 unit tests pass.

### Phase 9: Polish, design pass, tests ✔
- [x] Contrast: all text passes WCAG AA in light and dark. Control borders and empty rating marks failed the 3:1 rule for non-text, so they now use a new `ControlLine` colour (#857A6E: 3.7:1 on paper, 4.1:1 on charcoal). Plain dividers use `outlineVariant`.
- [x] Spine colours: `spineColors()` picks whichever ink (Ink or Bone) contrasts more with the cover colour, then darkens or lightens the spine in 5% steps until the ink reaches 4.5:1. Pale and mid-grey covers no longer give unreadable spines (3 unit tests).
- [x] Touch targets: rating marks are 48dp each, and each mark's label reads "Rate n of 5" or "Clear rating". `scripts/a11y.sh` lists clickable nodes under 48dp or without a name.
  - Spines stay 24dp wide on purpose. That meets the WCAG 2.2 minimum of 24px, the shelf is the design, and Covers view gives large targets.
- [x] In-column text buttons (Remove, Wantlist, Sign out, Rebuild, New folder, Back) now line up with the text column, still 48dp tall (`FlushButtonPadding`). A rule now separates "Your copy" from the wantlist.
- [x] Reduce motion: Compose follows the system animator scale, and the record-out-of-sleeve animation checks it.
- [x] Library states:
  - Discogs sign-in expired, or not signed in: a "Go to sign-in" empty state.
  - First pull: "Bringing in your collection".
  - Offline: "Offline · showing what's on this phone".
  - A Discogs error: "Discogs had a problem · …".
- [x] Compose UI tests for the scan queue: 11 tests in `CrateScreenTest`.
  - The crate screen is split into a stateless `CrateContent` driven by a `CrateActions` interface. The view model implements it; the tests use a fake.
  - They run on the JVM with Robolectric (4.18.1, phone-sized screen), so nothing is installed on or wiped from the phone (`connectedAndroidTest` would uninstall the app and lose the OAuth sign-in).
  - Covered: sections and status line, +1, duplicate held back until "Add another copy", the pressing picker (owned pressing first), no-match search/skip, "Add N" counts only ready items, add progress, offline, emptying the crate asks first, typed barcode.
- [x] Design review on the Pixel 9 in light and dark (switched through the in-app Appearance setting): Library (shelf and covers), Crate, Release, Settings, and offline. `scripts/shot.sh` waits for animations to finish before taking a screenshot.
- **Accept:** design review on the phone ✔; all 100 unit/UI tests pass ✔.

### Release prep (0.1.0)
- [x] Checked git history and files for secrets and personal info: none. Commit author rewritten to the GitHub noreply address.
- [x] Release signing: the keystore lives outside the repo (`~/.android/crate-scanner-release.jks`); paths come from git-ignored `local.properties`. R8 shrinking is on.
- [x] Bring your own Discogs app key:
  - Release builds carry no consumer key or secret, because an OAuth 1.0a consumer secret can't be hidden inside an APK.
  - Users register their own Discogs app and paste its key in Settings. The key is checked with a request token, then stored encrypted with Tink and the Keystore.
  - Removing the key also signs out of Discogs, since the tokens were issued to that key.
  - Debug builds keep the developer key from `local.properties`.

### Smoothness pass
- Measured with `scripts/jank.sh` and `dumpsys gfxinfo` on the Pixel 9 (120 Hz). Scrolling was already smooth everywhere (0–2% janky frames). The hitches were in screen changes.
- Navigation used the default 700 ms crossfade, which predictive back scrubbed as two half-transparent screens on top of each other. Screens now slide instead (320 ms, emphasized decelerate). Back (button or swipe) lifts the top screen off as a card, Material 3 Expressive style. It gets rounded corners and a shadow, shrinks linearly with the swipe (~0.9 at a typical swipe), keeps shrinking after release, and fades out only in the last quarter, while the library grows from 94%. The regular pop and the predictive pop transitions are identical, because NavHost switches from one to the other when you let go; if they differed, the card would snap.
- Most of the remaining hitch was debug-build overhead: the first frame of swipe-back took ~100 ms in debug and ~22 ms in an optimised build. New `benchmark` build type: release-optimised, but with the debug app ID and key, so it installs over the debug app with data and sign-in kept (`./gradlew :app:installBenchmark`). It has no debug broadcasts; reinstall debug for those.

### Phase 10: Photo capture + text recognition ✔
- [x] Photo mode: Scanner → "No barcode? Photograph the label". A label-sized ring to aim with, a shutter, and the torch. CameraX `ImageCapture` at maximum quality, turned upright.
- [x] ML Kit Text Recognition (bundled Latin model): on the phone, offline, nothing saved or uploaded. The photo is held only while the screen is open.
- [x] One pass, ~0.3–0.4 s on the Pixel 9.
  - The first version read each photo turned four ways. On the phone, the v2 model found text at 30°, 45° and 90° by itself, so the four-way read only cost 4× the time.
  - Lines are grouped by ML Kit's line angle. Sideways and upside-down lines are marked.
- [x] `LabelText` (pure, 7 tests): tidies whitespace, drops stray marks (fewer than 2 letters or digits) and repeats, and keeps the longer and surer of two overlapping reads. The main text comes first, in reading order.
- [x] Result screen: the photo, the lines found (monospace), "Take another", and Done.
- [x] Debug: `DEBUG_PHOTO --es file x.jpg` hands an image from the app's own `files/debug` folder to the open photo screen.
- **Results on 600 px Discogs images of records in the collection** (real photos are ~6× larger):

  | Image | Read |
  |---|---|
  | Ride Lonesome hype sticker | `00881061257776` |
  | Adele 21 spine | `XLLP 520`, also when turned 30°, 45° or 90° |
  | Capitol centre label | title, side, speed, all tracks with times, artist |
  | Mezzanine back | all 11 tracks |

  Script logos ("Capitol") and the tiny curved rim text on CD faces come out as little or nothing; Phase 11 should lean on catalogue numbers and printed text.
- **Accept:** text read from label and sleeve photos on the phone ✔. Real-record photos: waiting for the user's own shots.

### Phase 11: Query building + match ranking ✔
- [x] `LabelClues` (pure) pulls from the read lines:
  - barcodes: 12/13-digit runs with a valid check digit (sleeve backs print them in text);
  - catalogue numbers: "XLLP 520"-style or bare 5–14-digit runs. Times, speeds, side numbers and years are skipped. Discogs' `catno=` search ignores spaces and dashes (checked live).
  - free-text searches from the surest lines, leaving out small print, playing notes, times and track markers.
- [x] Discogs' `q=` needs every word to match, so one misread word empties it. Fallbacks: the fullest search, then pairs of the 3 surest lines, then the surest line. A lone short word ("MAA") is never searched.
  - ML Kit's per-word confidence was checked as a way to spot misreads: it doesn't (misread "RAN" scored 0.83).
- [x] `LabelMatcher` order:
  1. a barcode in the text goes through the existing exact barcode lookup, and settles it;
  2. otherwise catalogue numbers (≤3 searches), then text (first search with results).
  All through the shared rate limiter; ≤ ~8 requests a photo.
- [x] `LabelMatch.rank`: barcode +10; catalogue number +3, rising to +6 when the artist or title is also in the photo (numbers repeat across labels); artist/title words seen +2.5 each, with one-letter OCR slips allowed; label +1; found by several searches / Discogs' order only break ties.
  - Results of fallback searches are kept only if their artist/title or catalogue number shows in the photo.
- [x] Photo result screen: "N possible matches", most likely first, with cover, label · cat no · country · year, format, and why it matched ("Cat. no. CDP 7460012 matches · Artist and title in the photo"). The text read is listed below. Offline, signed-out and nothing-to-search cases are explained. Choosing a match comes in Phase 12.
- [x] 15 tests built from the phone's real reads, typos included.
- **Results on the phone (600 px Discogs images):**

  | Photo | Top match |
  |---|---|
  | Ride Lonesome centre label | Beck – Ride Lonesome (artist and title) |
  | Mezzanine back | Massive Attack – Mezzanine CD (barcode in the text) |
  | Dark Side CD face | Pink Floyd – DSOTM, CDP 7460012 (cat no + names) |
  | Dark Side spine | DSOTM (barcode 0777 7 46001 2 5) |
  | Adele 21 spine, sideways | Adele – 21, XLLP 520 (3 pressings) |
  | Adele 21 track list | wrong: The Cure – Lovesong. Every track line has a misread word at this size |
  | Odelay back (artwork text) | none, correctly ("No match found") |

- **Accept:** a photo's text finds and ranks the right release for labels, spines and sleeve backs ✔. Track-list-only photos need sharper (real camera) shots.

### Phase 12: Confirm flow in the review queue ✔
- [x] Photo result screen: tap a match to pick it (tap again to unpick).
  - **Add to crate**: the item goes in Ready. The tap is the confirmation.
  - **Choose later**: the item goes in as Choose, with all candidates.
  - **Search later** (nothing found, offline, signed out): the item goes in as NoMatch, for "Search Discogs" in the crate.
  - The camera comes back with a note ("The Dark Side Of The Moon is in the crate"), ready for the next record.
- [x] `ScanQueue.recordPhoto` saves the item and its ranked candidates to Room in one go, so nothing is lost if the app is killed.
  - Code `photo:…`, symbology `Photo`, source `Photo`.
  - Named by its catalogue number, else its surest words.
- [x] `photoState`: a photo item is Ready only when the user picked the match, even with a single candidate.
- [x] A photo item never goes through the barcode lookup. Undo after Skip (and the processor, as a safeguard) puts its photo candidates back instead of wiping them.
- [x] Crate wording for photo items:
  - "Best of N matches from a photo", "Photo · XLLP 520";
  - "Choose the record" / "Other matches";
  - the picker asks "Which record?".
  Duplicate detection, +1 copy, manual search and Add all work as for barcodes.
- [x] Tests: `photoState`, the crate name, and a Robolectric crate test for a photo item and its picker (124 in all).
- **Accept (on the phone):**
  1. Dark Side CD photo → picked CDP 7460012 → Add to crate → Ready.
  2. Adele spine photo → Choose later → "Choose the record" (3 matches, the owned one flagged).
  3. Skip → Undo kept the 3 candidates.
  4. Add 1 to Scanner Test → release 11929422 added to `Scanner Test` (checked via the API: 21 items) ✔

### Logo
- [x] Mark: the D of Discothēcē as a record halfway out of its sleeve, seen edge-on (oxblood sleeve = stem, record with three cut grooves = bowl, brass half label). Groove weight 1.35; shifted 2.5 units right in the icon so it looks centred.
- [x] Launcher icon: adaptive foreground/background with fixed icon colours (`values/icon_colors.xml`, not themed, so the icon doesn't go dark in dark mode) and a single-colour layer for Android 13 themed icons.
- [x] In the app (`ui/common/Mark.kt`, drawn in theme colours): sign-in screen and a name + version footer in Settings.
- [x] README mark (`art/mark-light.svg` / `mark-dark.svg`) and `art/icon-512.png` for the GitHub social preview.
- [x] Checked on the Pixel: splash and the Settings footer in light and dark. The sign-in screen uses the same mark (not shown while signed in); the themed icon follows the phone's own setting.
- Option pages for the directions considered are in `design/` (not committed).
