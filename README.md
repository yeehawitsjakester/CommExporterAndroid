# CommExport

A dead-simple, fully offline Android app to export your own **SMS/MMS messages** and
**call logs** to files on your device. No network, no analytics, and only the
permissions strictly required to read the data you ask it to export.

## What it does

- **SMS/MMS export** — one conversation or all of them.
  - Per-message metadata: direction, type (inbox/sent/draft/outbox/failed/queued),
    the other party's address, from/to numbers, timestamp + date-sent, read/seen,
    subscription id, service center, status, protocol, and MMS subject.
  - Whether the thread is **archived**.
  - **MMS media attachments** are copied out alongside the export.
- **Call-log export** — all calls, optionally within a date range.
  - Number, normalized number, via-number, contact name, type
    (incoming/outgoing/missed/rejected/blocked/voicemail/answered-externally),
    timestamp, duration, SIM/subscription, country ISO, geocoded location, call
    features (video/HD/wifi/RTT), number presentation, and a best-effort outcome hint.
- **Contact resolution** — numbers are resolved to contact names (when contacts
  access is granted), and matched contacts can be exported as **vCard (`.vcf`)**
  files. The raw number is **always kept** in every output, name or no name.
- **Date range** — optional start/stop filter for both messages and calls.
- **Formats** — CSV, JSON, XML, and HTML (any combination at once).
  - HTML for a conversation renders as a readable chat with inline images.
  - HTML for calls renders as a sortable-looking table.
- **Progress** — a progress bar tracks long exports (per-conversation for SMS).
- **Theme** — light (blue/white) or dark (OLED true-black), follow-system, or
  **Material You dynamic color** (Android 12+, driven by your wallpaper).

## Storage layout

Exports are written under a folder you pick once (via the system folder picker —
no storage permission needed), in a `cea/` subtree:

```
<your chosen folder>/
└── cea/
    ├── sms/
    │   └── +12223334444/
    │       ├── export.csv | export.json | export.xml | export.html
    │       ├── contact.vcf        (matched contact, if any)
    │       └── media/             (MMS attachments)
    └── calls/
        ├── calls.csv | calls.json | calls.xml | calls.html
        └── contacts.vcf           (matched contacts, if any)
```

The conversation folder is named after the raw number, so the number is
preserved on disk as well as inside every file.

## Permissions

| Permission | Why | Required? |
|---|---|---|
| `READ_SMS` | Read SMS + MMS from the system store | Yes, for messages |
| `READ_CALL_LOG` | Read the call log | Yes, for calls |
| `READ_PHONE_STATE` | Map subscription id → carrier/SIM label | Optional (degrades to raw sub id) |
| `READ_PHONE_NUMBERS` | Read a SIM's own number when available | Optional |
| `READ_CONTACTS` | Resolve numbers → names and export vCards | Optional (numbers kept regardless) |

There is **no `INTERNET` permission** — the app cannot reach the network. Backup is
disabled so exported paths and settings are not swept into cloud backups.

### Known limitation: call "hangup reason"

Android's public `CallLog` API does **not** expose a true telephony disconnect cause
(i.e. "normal" vs. "dropped"). The `outcome_hint` field is therefore derived from the
call type and duration (missed / rejected / blocked / voicemail / connected Ns / not
connected). A genuine disconnect-cause value is not available without privileged or
OEM-specific access the app deliberately does not request.

## Tech stack

- Kotlin + Jetpack Compose + Material 3
- Android Gradle Plugin 9.2.1 (built-in Kotlin, KGP 2.4.10), Gradle 9.8.2
- `compileSdk`/`targetSdk` 37, `minSdk` 26
- Storage Access Framework (`DocumentFile`) — zero storage permissions

## Building

```bash
./gradlew :app:assembleDebug      # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug            # install on a connected device/emulator
```

`local.properties` (git-ignored) points at the SDK via `sdk.dir`.

## Project structure

```
app/src/main/java/com/yeehawitsjake/commexport/
├── MainActivity.kt            permissions + SAF folder picker, hosts Compose
├── MainViewModel.kt           UI state, export orchestration
├── model/Models.kt            data classes + enums
├── data/
│   ├── Prefs.kt               local settings (folder, theme, dynamic color, toggles)
│   ├── SimRepository.kt       subscription id -> SIM info
│   ├── ContactsRepository.kt  number -> contact name + vCard (cached)
│   ├── SmsRepository.kt       threads, SMS+MMS messages, MMS parts
│   └── CallLogRepository.kt   call log reader
├── export/
│   ├── Formatters.kt          CSV / JSON / XML / HTML writers
│   └── ExportManager.kt       writes files + media via DocumentFile
└── ui/
    ├── CommExportApp.kt        screens (SMS, Calls, Settings)
    └── theme/Theme.kt          blue/white + OLED-black schemes
```
