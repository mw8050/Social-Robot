# Architecture — 0.4 connected preview

The Android app, shared library, source collectors and bridge use Kotlin. Jetpack Compose provides the tablet interface. The AGX's existing model software can keep its own language; a small adapter translates its inputs and text/status output into the documented HTTPS protocol.

```text
Public RIT pages / website data
                |
       Kotlin source collectors <- daily/weekly timer or Admin refresh
                |
       validated campus-data.json (atomic publication)
                |
       HTTPS bridge on the AGX ---- AGX adapter ---- existing model / mic / speech
                |                    |
       paired local Wi-Fi       typed requests, captions and statuses
                |
       Android tablet
       |- encrypted robot pairing + PIN-protected Admin
       |- durable campus package + previous usable copy + bundled seed
       |- Compose screens / My Visit
       |- typed Assistant / large Subtitles
```

## Android

MainActivity opens OfflineCampusApp and OfflineCampusViewModel. The ViewModel exposes immutable StateFlow state and owns loading, imports, synchronization, visitor reset and conversation jobs. The campus package is read from app-private storage; if unavailable/corrupt, a previous usable copy or bundled snapshot is shown with an appropriate notice. Imports and downloads use the same validation and atomic replacement path. They cannot silently erase saved static sections or replace their successful retrieval dates with older data.

AdminAccess stores a salted PIN hash and throttles failed guesses. There is no default PIN. Admin is a settings lock, not Android device security. PairingStore encrypts the robot credential and certificate using AES-GCM and an Android Keystore key; application backup is disabled. Pairing verification must succeed before the existing connection is replaced.

The app keeps visitor text and My Visit in memory. Activity recreation retains the ViewModel; a new app process begins a fresh visitor session. Manual reset clears visitor state immediately. Inactivity uses monotonic time: five minutes for visitors, two minutes for Admin. Presentation mode disables only the visitor timeout. Campus downloads already authorized by Admin may continue after the panel closes.

Conversation polling runs only while the app is foregrounded and Assistant/Subtitles is visible. The tablet keeps an unpredictable session UUID and checks it before applying replies. Ordered snapshot revisions prevent an older in-flight poll from replacing a newer response. Reset cancels local jobs and sends bounded cleanup; an unavailable network never delays the local reset. A new visitor cannot see a late reply from the previous session.

## Shared core

The core module holds serializable data models, source/package validation, offline storage rules, freshness calculations, directory conversion, visit logic and the connection contract. RobotConnection uses HTTPS, exact certificate trust/pinning, standard hostname verification, bounded JSON reads, cancellation and timeouts. Redirects and cleartext fallback are disabled. TLS creation/disposal occurs off Android's UI thread; the Android integration test found and verified this requirement.

Campus packages are limited to 20 MB. Conversation responses are bounded and validated separately, with 500-character questions, 4,000-character robot text and 20 turns per visitor. Content is displayed as plain text; neither source data nor robot replies execute code.

## Collection and bridge

The updater preserves source URLs, retrieval/coverage dates, status and warnings. It records public responses for reproducible parser tests. A failed or incomplete section retains the previous whole dataset and its original freshness. The map/directory and academic dates normally refresh weekly; dining schedules, shuttle pages and events daily. Source-specific timing and known gaps are described in CAMPUS_DATA_UPDATER.md.

CampusBridgeServer provides campus-data transfer, asynchronous collection progress and visitor/adapter endpoints. The collector and scheduled updater share a file lock and atomic package publication. A manual HTTP request starts a background job; the request does not hold a connection open through the full crawl. Repeated taps reuse the active/recent job.

ConversationBroker handles one visitor and one AGX adapter per robot. A distinct adapter token separates it from tablet permissions. Text is memory-only; the server expires abandoned sessions, bounds turns, correlates replies, rejects old/out-of-order events and marks unanswered questions after a timeout. An adapter heartbeat distinguishes connected, disconnected and explicit test mode. The broker cannot control the unknown model's internal memory or cancel its generation; the real adapter must implement those actions when the session changes.

The bridge binds loopback unless the operator deliberately enables a LAN address. Identity setup creates a unique certificate, private key and random credentials. Generated identities live outside source/distribution archives. No public hosting, analytics, general browser embedding, robot movement endpoint or tablet microphone collection is included.

## Map and UI

The attributed RIT campus PDF is bundled and rendered locally. Directory records use published names, numbers and map details. Published geographic points are not assumed to be entrances or mapped onto arbitrary PDF pixels. My Visit is a reorderable checklist, not navigation. Dining, shuttle and Calendar screens explain missing/expired coverage and offer approved RIT HTTPS source links when internet is available.

## Historical source retained

CampusApp/CampusViewModel, the v1 service interfaces, DemoCatalog fixtures, speech helpers and Server.kt remain as historical reference for the 0.2 demo and its tests. They are not the current MainActivity flow. The current app uses only the useful static resource links from DemoCatalog; it does not present the old sample menus, scripted assistant or movement simulation. The v1 API guide is marked historical.

## Acceptance still pending

The tested emulator path does not establish Lenovo touch/font/mount/charging behavior, Jetson startup, router configuration or actual model/subtitle timing. The real AGX adapter, full menu access and operator deployment remain in NEXT_STEPS.md.
