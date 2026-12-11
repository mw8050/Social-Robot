# MSD Social Robot interface

Project author: Zack Harji — RIT MSD Team 28173.

Android tablet interface for the RIT social robot. Written in Kotlin with Jetpack Compose; shared Kotlin models and a JVM backend handle campus-data collection and secure communication.

## Submission features
- Home screen and seven campus-information/assistant sections.
- Offline campus PDF and searchable directory; My Visit saves and reorders places for the current visitor.
- Published dining hours, shuttle timetables, events and academic dates saved on the tablet. Full menus and live bus tracking are not implemented.
- Campus Life links to official RIT resources (external links need internet).
- Larger text, visitor reset and presentation mode.
- PIN-protected Admin for file imports, robot pairing and campus-data downloads.
- Typed Assistant transport is retained; actual answers require the AGX adapter. The app does not run a language model.

Subtitles are deferred and hidden in the submission interface. Their rendering, session protocol and backend support remain in source for the next team. Real AGX model integration is not claimed complete.

## Code organization
- `app/`: Android UI, view model, local storage integration and protected pairing.
- `core/`: JSON models, validation, offline storage and conversation contracts.
- `backend/`: public-source collectors, HTTPS bridge and explicit test responder.
- `scripts/`: build, install, updater and release helpers.
- `deployment/`: Linux service/timer templates; installation is not automatic.
- `docs/`: architecture, API, setup and verification instructions.

Start with [API and scraping handoff](docs/API_AND_SCRAPING_HANDOFF.md), [build instructions](docs/BUILD_AND_PACKAGE.md), and [robot connection](docs/ROBOT_CONNECTION.md).

## Build and install
Use Java 17 or newer and the Android SDK; configure `local.properties` locally.

```sh
./gradlew :core:test :backend:test :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Existing app data is retained by an in-place update. On a fresh installation, configure a 5–12 digit Admin PIN. No default PIN is included in this repository. Class-submission setup instructions and credentials are distributed separately.

## Handoff priorities
Validate the physical tablet and router, deploy the backend, map the existing AGX conversation software to the adapter contract, and test visitor reset. Restore subtitles only after verifying real text output, disconnect handling and speech alignment. Recheck source formats when collection fails; never replace unknown hours with invented schedules.

## Public repository hygiene
Do not publish `.local/`, pairing files, certificates/private keys, machine configuration, submission credentials or generated build directories. Historical documentation describes earlier previews and may include features deferred in this submission; this README describes the current scope.

## Demo readiness and unfinished integration
This version was prepared for a supervised public demonstration. It is not a completed, unattended campus deployment. Robot subtitles were not completed and are hidden from the interface, although their code remains available. The tablet interface has not been successfully integrated and verified with the actual AGX conversation software. Tests using a simulated responder verify the communication mechanism only.

The next team should deploy the bridge on the AGX, connect the AGX model's typed-input and text/status outputs through an adapter, and verify pairing and communication on the real router and tablet. Then test visitor resets, reconnection, response timing and subtitle alignment with speech before enabling subtitles again. See the API handoff for details.

The tablet is not locked into this app. Users can still leave it and access the browser, other apps and Android settings. The Admin PIN protects app settings only; it does not secure the whole device. Before unattended public use, configure Android dedicated-device/kiosk management, restrict app switching and browser access, remove development tools and disable USB debugging, and review pairing credentials, network access and updates. Provide a controlled maintenance exit and verify that visitors cannot bypass these restrictions after a restart. Until then, supervise demonstrations and avoid putting personal accounts or sensitive data on the tablet.
