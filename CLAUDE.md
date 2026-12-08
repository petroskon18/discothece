# Project brief: Discogs batch scanner and library app for Android

> **How to use this file.** Put it in an empty project folder on your laptop as `CLAUDE.md` (or `BRIEF.md`) and open Claude Code there. Claude Code reads it, asks you to pick a plan and a design direction, and then builds the app phase by phase. It tests the app on your phone over USB debugging.

---

## 0. Instructions to the AI coding agent

You are building a personal Android app for the user. Read this whole file before you do anything.

1. **Ask before you build.** Show the user the three build plans (section 3) and the three design directions (section 4) as a short summary, and ask which of each they want. Do not write code until they answer. If they say "you choose", use **Plan B + Direction 1**.
2. Write the chosen plan out as `PLAN.md` in the repo: phases, tasks and acceptance criteria. Keep it updated as you work, ticking off tasks.
3. Work one phase at a time. At the end of each phase, build it, install it on the phone over USB (section 6), check it on the real device with screenshots, and show the user what changed before you start the next phase.
4. Use git. Commit at the end of each working step with a clear message. Never commit secrets.
5. **Protect the user's real Discogs collection.** Until the user says otherwise, every write to Discogs goes into a dedicated collection folder called `Scanner Test` (create it via the API if it doesn't exist). Ask before the first write to any other folder, and ask before any delete.
6. Check the Discogs API details in section 5 against the live docs at https://www.discogs.com/developers before you rely on them. The docs win if they differ.
7. When something is ambiguous, pick the simplest option that fits this brief, note it in `PLAN.md`, and mention it to the user.

---

## 1. What the app does

A personal Android app for cataloguing vinyl records, CDs and cassettes into the user's **Discogs** collection. Discogs is the source of truth: the app's library is a mirror of the user's Discogs collection that they can browse and edit.

### Core features

- **Batch barcode scanning.** Open the scanner and scan record after record without tapping anything between them. Each barcode goes into a queue with a short haptic tick and a sound. Repeated scans of the same barcode within a few seconds are ignored. Scanning an item twice on purpose (when you own two copies) must still be possible: offer a "+1 copy" action on the queued item.
- **Review queue.** After scanning, the user reviews the batch:
  - barcodes with exactly one Discogs match are marked ready;
  - barcodes with several matches (different pressings) show a picker with cover, label, catalogue number, country, year and format, so the user can choose the right one;
  - barcodes with no match get a manual search (artist/title/catalogue number) or can be skipped;
  - the queue flags items already in the collection ("you already own this").
  - "Add all ready" adds the confirmed releases to the chosen collection folder in one go, with progress and per-item status.
- **Offline-tolerant queue.** Scans are saved locally the moment they happen (Room). If there is no connection, lookups and adds wait and run later. Nothing is lost when the app is closed.
- **Library = Discogs collection.** Browse, search, sort and filter the whole collection (artist, title, label, year, format, folder, date added). Open a release to see tracklist, credits, notes and custom fields.
- **Manage the library.** Everything you can do with your collection on Discogs, from the app: move items between folders, create/rename/delete folders, edit custom fields (media and sleeve condition, notes), set the rating, remove an item, add to or remove from the wantlist.
- **Sync.** A full pull of the collection on first login, then incremental refresh (pull-to-refresh plus a background refresh with WorkManager). Local edits go through an outbox and are sent to Discogs; Discogs stays the source of truth (see 5.4).
- **Manual search and add**, for records without barcodes (older vinyl).

### Optional, later

- Cover or label recognition for records without barcodes (photo → text recognition of catalogue number/label → Discogs search). Only if the user chooses a plan that includes it.
- Collection value (min/median/max) from Discogs.
- CSV export of the local library.
- "In the shop" mode: scan a record and see whether you already own it or have it on your wantlist, without adding it.

### Non-goals

- No marketplace selling or buying.
- No social features.
- No AI chat or assistant inside the app.

---

## 2. Technical foundation (all plans)

- **Language/UI:** Kotlin, Jetpack Compose, Material 3 as a base but heavily customised (see section 4). Single-activity, Compose Navigation.
- **Min SDK** 26, target the latest stable SDK.
- **Architecture:** MVVM with a repository layer, Kotlin coroutines + Flow, Hilt for DI.
- **Networking:** Retrofit + OkHttp + kotlinx.serialization. A single OkHttp interceptor adds the auth header and a proper `User-Agent` (Discogs requires one, e.g. `DiscogsBatchScanner/0.1 +https://github.com/<user>`).
- **Rate limiting:** a client-side limiter that respects Discogs' limits and the `X-Discogs-Ratelimit*` response headers, with backoff on HTTP 429. Batch lookups go through this, never in parallel bursts.
- **Local storage:** Room for the collection mirror, the scan queue and the outbox. DataStore for settings.
- **Secrets:** tokens stored encrypted with Android Keystore (e.g. via Tink). During development a personal access token can sit in `local.properties` (git-ignored) and be injected through `BuildConfig` in debug builds only.
- **Scanning:** CameraX + ML Kit Barcode Scanning (bundled model, works offline). Formats: EAN-13, EAN-8, UPC-A, UPC-E. Continuous analysis, torch toggle, autofocus suited to close range.
- **Images:** Coil, with caching for covers.
- **Background work:** WorkManager for sync and for sending the outbox.
- **Tests:** unit tests for the sync/merge logic, the barcode normaliser (UPC-A ↔ EAN-13 with leading zero, stripping spaces/dashes) and the rate limiter; a few Compose UI tests for the scan queue.

---

## 3. Build plans (the user picks one)

### Plan A — "Lean scanner" (fastest)

Get a working scanner on the phone quickly, then decide what to add.

- Auth with a **personal access token** only (pasted in settings).
- Batch scan → review queue → add to a folder.
- Library is a simple read-only list of the collection (cached, pull-to-refresh), with search.
- No editing of folders/fields, no wantlist, no background sync.
- Good for: trying the idea on a real stack of records this week.
- Phases: 1) project setup + adb loop, 2) Discogs client + token login, 3) scanner + queue, 4) review + batch add, 5) read-only library.

### Plan B — "Full library, offline-first" (recommended)

The complete app from section 1.

- Login with **Discogs OAuth 1.0a** (browser sign-in via Custom Tabs, app redirect scheme); personal token kept as a developer fallback.
- Batch scan, review queue, batch add, duplicate detection.
- Full local mirror of the collection with folders, custom fields, ratings, wantlist.
- Two-way sync through an outbox, background refresh, conflict handling.
- Phases: 1) setup + adb loop, 2) Discogs client, rate limiter, token auth, 3) Room mirror + full collection pull, 4) library UI (browse/search/filter/detail), 5) scanner + queue, 6) review + batch add + duplicates, 7) library editing + outbox sync, 8) OAuth login, 9) polish, design pass, tests.

### Plan C — "Full library + no-barcode recognition"

Plan B, plus a way to catalogue records without barcodes.

- Adds a **photo mode**: photograph the centre label or the back of the sleeve, run on-device text recognition (ML Kit Text Recognition), extract the catalogue number, label and matrix/runout text where readable, and search Discogs with them. The user always confirms the match.
- No external AI service; everything is on-device plus the Discogs API.
- More work and less reliable than barcodes; treat it as a final phase.
- Phases: Plan B phases 1–9, then 10) photo capture + text recognition, 11) query building + match ranking, 12) confirm flow inside the review queue.

---

## 4. Design directions (the user picks one)

### Ground rules for every direction

The app must **not** look like an AI app. That means:

- no purple/blue gradients, glowing edges, sparkle ✨ icons, "magic" wording or chat bubbles;
- no generic default Material look (stock purple, stock rounded cards everywhere);
- no emoji in the interface.

It should feel like a **well-kept record shelf or a small music library**: calm, warm, tactile, with the record covers as the colour. The vinyl theme is **subtle**: a hint, not a costume. No skeuomorphic wood textures or fake leather.

Shared choices:

- Warm off-white "paper" background in light mode; deep warm charcoal in dark mode (not pure black).
- One restrained accent colour (e.g. oxblood, deep green or mustard) used sparingly.
- A serif for headings (e.g. a literary serif like Fraunces, Libre Caslon or Source Serif) and a clean sans for data (e.g. Inter or IBM Plex Sans). Catalogue numbers in a monospace (e.g. IBM Plex Mono).
- Covers are the hero: real cover art, square, with a slight shadow, no heavy rounding.
- Motion is quiet: short, physical transitions (a record sliding out of a sleeve when opening a release detail, for instance). Respect "reduce motion".
- Accessible contrast (WCAG AA), large touch targets, works in dark mode.

### Direction 1 — "Record shelf"

- The library shows records as **spines** on a shelf (thin vertical strips with artist/title in rotated type and a colour sampled from the cover), with a toggle to a cover grid.
- Tapping a spine pulls the record out into the detail view.
- Folders appear as shelf sections with small brass-plate style labels (flat, not textured).
- Scanner screen: a simple frame with a counter like "12 in the crate".

### Direction 2 — "Crate digging"

- Cover-first: a dense grid of covers like flipping through a crate; swipe through covers one by one in a "flip" mode.
- Letter dividers (A, B, C…) like the plastic dividers in a record shop, used as a fast scroller.
- Review queue looks like a stack of records to sort: keep / choose pressing / skip.

### Direction 3 — "Card catalogue"

- Inspired by library index cards: each release in lists is a clean card with typewriter-style catalogue details (monospace for label · cat no · year · country).
- Folders look like drawer labels.
- The most text-forward and quiet of the three; good for big collections and quick scanning of details.

Before building the full UI, make **one static preview screen of the chosen direction** (library list + release detail) with real data from the user's collection, screenshot it from the phone, and let the user approve or adjust.

---

## 5. Discogs API notes

Base URL `https://api.discogs.com`. Verify each item against the official docs first.

### 5.1 Auth

- **Personal access token:** header `Authorization: Discogs token=<TOKEN>`. Created at Discogs → Settings → Developers. Fine for development and for Plan A.
- **OAuth 1.0a:** request token → user authorises in the browser → access token. Needs a registered Discogs app (consumer key/secret). Use for Plans B/C.
- `GET /oauth/identity` returns the username for the logged-in user.

### 5.2 Endpoints used

- Barcode lookup: `GET /database/search?barcode=<code>&type=release` (requires auth). Also try normalised variants (with/without leading zero, UPC ↔ EAN) when there are no results.
- Text search: `GET /database/search?q=…&type=release` plus `artist`, `release_title`, `catno`, `label`, `format` filters.
- Release details: `GET /releases/{release_id}`.
- Folders: `GET /users/{username}/collection/folders`, `POST` same to create; `POST /users/{username}/collection/folders/{folder_id}` to rename; `DELETE` to delete (only empty folders). Folder `0` = "All" (read-only), folder `1` = "Uncategorized".
- Collection items: `GET /users/{username}/collection/folders/{folder_id}/releases` (paginated; `per_page` up to 100, `sort`, `sort_order`).
- Which instances of a release the user owns: `GET /users/{username}/collection/releases/{release_id}`.
- Add: `POST /users/{username}/collection/folders/{folder_id}/releases/{release_id}` → returns `instance_id`.
- Move/rate an instance: `POST /users/{username}/collection/folders/{folder_id}/releases/{release_id}/instances/{instance_id}` with `folder_id` and/or `rating`.
- Remove an instance: `DELETE` the same instance URL.
- Custom fields: `GET /users/{username}/collection/fields`; edit with `POST …/instances/{instance_id}/fields/{field_id}?value=…`.
- Wantlist: `GET /users/{username}/wants`; `PUT` / `DELETE /users/{username}/wants/{release_id}`.
- Collection value: `GET /users/{username}/collection/value`.

### 5.3 Limits

- Authenticated requests are rate limited per minute (check the current number in the docs and the `X-Discogs-Ratelimit`, `-Used`, `-Remaining` headers). The limiter must keep batch operations under it and show progress ("Looking up 37 of 120…").
- Respect image URL rules from the docs (cover images may require auth/User-Agent).

### 5.4 Sync rules

- Discogs is the source of truth. Local changes are written to an outbox and marked "pending" in the UI until the API confirms them.
- On refresh: pull, then replay any still-pending outbox items, then reconcile. If the item a pending change refers to was removed on Discogs, drop the change and tell the user.
- Identify owned copies by `instance_id`, not just `release_id` (the user may own two copies).
- Full re-pull is available from settings ("Rebuild library from Discogs").

---

## 6. Testing on the phone over USB debugging

The user connects their Android phone to the laptop with USB debugging enabled. Use `adb` to install, drive and inspect the app.

### 6.1 Setup check (first thing in Phase 1)

- Make sure `adb` is installed (Android SDK platform-tools). If not, tell the user how to install it for their OS.
- `adb devices` must list the phone as `device`. If it shows `unauthorized`, ask the user to accept the RSA prompt on the phone.
- Optionally offer wireless debugging (`adb pair` / `adb connect`) so the cable isn't needed later.

### 6.2 The build–install–look loop

```bash
./gradlew :app:installDebug
adb shell am start -n <applicationId>/.MainActivity
adb exec-out screencap -p > /tmp/screen.png        # then open the PNG to look at it
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml /tmp/ui.xml   # find element bounds
adb shell input tap <x> <y>
adb shell input swipe <x1> <y1> <x2> <y2> 300
adb shell input text "search%sterm"                # %s = space
adb shell input keyevent KEYCODE_BACK
adb logcat -c && adb logcat -v time '*:S' DiscogsScanner:V AndroidRuntime:E
```

- After every install, take a screenshot and actually look at it before reporting that something works.
- Use `uiautomator dump` to find tap targets instead of guessing coordinates.
- Record short screen videos for the user when useful: `adb shell screenrecord /sdcard/demo.mp4` (stop with Ctrl-C, then `adb pull`).

### 6.3 Testing the scanner without pointing the camera

The agent can't hold a record up to the camera. So:

- Add a **debug-only** way to inject barcodes, e.g. a broadcast receiver or a deep link that is compiled only into debug builds:
  `adb shell am broadcast -a <applicationId>.DEBUG_SCAN --es barcodes "5099902987729,0077774600125"`
- Use that to test the queue, review, matching and batch-add flows end to end.
- For the real camera, ask the user to scan a handful of real records and then check the queue via screenshots and logs.

### 6.4 Rules for controlling the phone

- Only touch this app. Don't open, change or uninstall other apps, don't change system settings, don't read the user's files or other apps' data.
- Don't type the user's Discogs password anywhere; the user signs in themselves when OAuth is ready.
- Uninstall/reinstall only this app's debug build. Ask before clearing app data if it holds unsent outbox items.
- Writes to Discogs go to the `Scanner Test` folder until the user says otherwise (see 0.5).

---

## 7. Definition of done (per phase)

A phase is done when:

1. it builds without warnings that matter, and unit tests pass;
2. it is installed on the phone and checked with screenshots (and logs where relevant);
3. `PLAN.md` is updated;
4. the work is committed;
5. the user has seen a short summary with a screenshot or two.

For the whole app, the key end-to-end check is: scan (or inject) 20 barcodes including one duplicate, one with several pressings and one with no match → review → add → the 18-ish confirmed items appear in the Discogs `Scanner Test` folder on discogs.com and in the app library, with no lost scans if the app is killed midway.
