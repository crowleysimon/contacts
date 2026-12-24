<div align="center">

# Contacts

**System address book with T9 search and numbered D-pad navigation for compact Android phones.**

[![CI](https://github.com/crowleysimon/contacts/actions/workflows/ci.yml/badge.svg)](https://github.com/crowleysimon/contacts/actions/workflows/ci.yml)
![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white)
![Kotlin · Jetpack Compose](https://img.shields.io/badge/Kotlin_%C2%B7_Jetpack_Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

</div>

<p align="center"><img src="docs/screenshots/list-light.png" width="240" alt="Contacts list showing starred favourites, initials avatars, and 1 to 9 keycap shortcuts in light theme" />&nbsp;&nbsp;<img src="docs/screenshots/detail-dark.png" width="240" alt="Contact detail screen showing mobile number, email, and device account in dark theme" /></p>

Looking up a number on a keypad phone ought to work the way old feature phones made effortless: press `#`, tap a few digits for a name or phone number, and hit `Call` to dial. Contacts reads and writes Android's system address book directly through `ContactsContract`, keeping favourites pinned at the top, numbering the first nine rows, and keeping every view 100% usable with the keypad while touch works naturally too.

## Highlights

- **Contact list** — favourites pinned first, `1`–`9` row shortcuts, and contact photos (falling back to initials avatars).
- **T9 search** — search by name and phone number (including secondary numbers). The search field requests a numeric keypad and intercepts literal digits before a T9 IME can rewrite them.
- **Detail view** — displays phone numbers, emails, postal addresses, notes, groups, and accounts.
- **Platform handoffs** — dials via `ACTION_DIAL` (never requests `CALL_PHONE`), messages via `ACTION_SENDTO`, and opens emails and addresses in the system app.
- **Create & edit** — create local contacts; edit a primary phone/email or note while retaining its exact raw-contact/data-row identity, and toggle favourites. Unchanged name components are retained. Read-only values fail visibly rather than being redirected to another account.
- **Linked contacts** — deletion confirmation names the writable accounts affected and read-only accounts preserved. Deletes target only those explicit writable raw-contact IDs; no aggregate-wide delete is used.
- **State resilience** — permission, loading, empty, and retryable error states preserve the last good snapshot. Detail resolves the saved contact lookup key, and drafts/search restore across process recreation. Restored snapshots are display-only: existing-contact writes and aggregate rebinding stay disabled until a fresh lookup resolves; a blocked attempt reports `resolving`, never success, and creation remains available.
- **Provider access** — Home/Search share one observation; details use targeted queries with cooperative cancellation and change coalescing. Writes belong to the ViewModel and validate provider postconditions.

**Process-death and write limits:** ViewModel-owned mutations survive configuration/activity recreation, not process death. A saved pending create is reconciled against its local raw-contact `SOURCE_ID` before retry. Providers may discard that marker or a process can die before it is saved, so exactly-once creation is not guaranteed. Provider batch/atomicity and account read-only behavior can differ by OEM.

### Deliberate v1 limits

- The editor edits the primary phone and primary email only (secondary numbers and postal addresses are shown in detail view).
- No vCard import/export, group editing, duplicate merge, or People API.
- No Room cache: Android's `ContactsContract` provider is the single source of truth.

## Keypad controls

| Context | Keys |
|---|---|
| List | Up/Down move; OK open; Call new contact; `*` actions; `#` search; `1`–`9` open row |
| Search | Field owns digit typing; Down/OK moves to results; Back hides IME → field → close |
| Detail | Up/Down move; OK open/dial/mail; Call dial; `*` actions; Back up |
| Actions | Up/Down move; OK/Call choose; Back up |
| Edit | Up/Down move; OK edit/IME; Call save; Back discard with confirmation |

## Privacy & permissions

- **No accounts, no analytics, no tracking, and no crash SDKs.**
- **No `INTERNET` permission.** `app/src/main/AndroidManifest.xml` declares only `READ_CONTACTS` and `WRITE_CONTACTS`, with `android:allowBackup="false"` and `android:usesCleartextTraffic="false"`.
- **Direct system address book access.** Contacts are read and written directly against the device's `ContactsContract` provider (any account sync configured on the phone is handled by Android's sync adapter, not this app). Contact photos are loaded locally from `content://` URIs.

## Building from source

Requires JDK 21 and Android SDK (`minSdk` 34, `compileSdk` 37.1, `targetSdk` 37).

Clone [`crowleysimon/family-ui`](https://github.com/crowleysimon/family-ui) next to this repository (`../family-ui`), or pass `-PfamilyUiDir=/path/to/family-ui` / set `FAMILY_UI_DIR`:

```sh
git clone https://github.com/crowleysimon/family-ui.git
git clone https://github.com/crowleysimon/contacts.git
cd contacts
```

Create a gitignored `local.properties` with `sdk.dir=/path/to/Android/Sdk` if `ANDROID_HOME` is not set. To enable release APK signing, copy `keystore.properties.example` to `keystore.properties` (gitignored) and point it at your keystore; without `keystore.properties`, `:app:assembleRelease` builds an unsigned APK.

Run Android Lint and Robolectric unit tests as **separate** Gradle invocations (co-running K2 FIR lint analysis with test sources can intermittently crash):

```sh
./gradlew :app:lintDebug --console=plain
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :app:assembleDebug --console=plain
```

### Project layout

```text
app/src/main/java/com/crowleysimon/contacts/
├── ContactsApplication.kt  Hilt application entry point
├── MainActivity.kt         Single activity, edge-to-edge setup, key/digit dispatch
├── data/                   Contact models, T9 search/sort, phone labels, ContactsContract repository
├── di/                     Hilt bindings
└── ui/                     ContactsRoot, Navigator/AppController, components, theme, and screen composables
```

## Part of the keypad suite

Built for compact Android keypad phones (such as the Doov R77 Pro and Qin F25) — touch still works when you want it, but every screen is designed to be 100% usable with the physical keypad alone. All twelve apps share [`family-ui`](https://github.com/crowleysimon/family-ui):

- [Browser](https://github.com/crowleysimon/browser) — WebView browser with host ad-blocking & reader mode
- [Clock](https://github.com/crowleysimon/clock) — Alarms, timers, and stopwatch
- [Contacts](https://github.com/crowleysimon/contacts) — System address book with T9 search
- [Files](https://github.com/crowleysimon/files) — Local file manager and document picker
- [Gallery](https://github.com/crowleysimon/gallery) — Local photo and video gallery
- [Games](https://github.com/crowleysimon/games) — Offline keypad games shelf (Sudoku, 2048)
- [Launcher](https://github.com/crowleysimon/launcher) — 9-slot home screen launcher
- [Notes](https://github.com/crowleysimon/notes) — Voice-first local notes and checklists
- [Panel](https://github.com/crowleysimon/panel) — Notification & quick-settings panel
- [Podcasts](https://github.com/crowleysimon/podcasts) — Offline-capable podcast player
- [RSS](https://github.com/crowleysimon/rss) — Local RSS/Atom feed reader
- [Weather](https://github.com/crowleysimon/weather) — Local-first forecasts and radar

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) for the full text.

- [CONTRIBUTING.md](CONTRIBUTING.md)
- [SECURITY.md](SECURITY.md)
- [THIRD_PARTY.md](THIRD_PARTY.md)
