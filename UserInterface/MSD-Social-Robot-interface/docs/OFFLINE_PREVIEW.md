> Historical design notes for version 0.3. Installation paths, feature availability and hardware status below describe that earlier build. Use README.md, TABLET_SETUP.md and API_AND_SCRAPING_HANDOFF.md for the current submission. Earlier APKs and screenshots are not included in this package.

# Offline tablet preview — 0.3.0

This build connects the tablet to the collected campus-data package. It works without internet after installation or import. It is a development preview for the RIT social robot, not an official RIT service.

## What changed

- Seven home sections: Map, Dining, Shuttles, Directory, Campus Life, Calendar, and Ask the Assistant. Wide tablets show four tiles across, with a wider Assistant tile in the second row.
- The directory uses 119 published building/dining records. My Visit remains a session-only checklist.
- Dining shows 19 locations, dated published hours, adjusted-hours labels and visiting chefs. Full menus are explicitly unavailable. Hours outside saved coverage remain unknown.
- Shuttles show 15 published weekday/weekend/break routes. Choose a boarding stop to see scheduled times. There are no live arrival estimates or automatic holiday assumptions.
- Calendar includes public events and academic dates, with search, audience filtering, source links and saved-coverage dates.
- The saved PDF map still works offline. New geographic points are not painted onto that PDF without verified alignment. Search supplies building names/numbers and an optional official online-map link.
- A small gear opens Admin. First use sets a 6–12 digit PIN; there is no default PIN. Admin supports file import, data status and presentation mode. It locks after two minutes without interaction, even in presentation mode.
- Ask the Assistant accepts a draft, but sending is disabled until the AGX adapter is connected. Subtitles has a separate, clearly disconnected screen. No fake robot answers or public movement previews are shown.

## Install and try it

Use `deliverables/offline-preview-0.3/RIT-Campus-Assistant-0.3-offline-preview.apk`. It updates the same Android application ID as the earlier demo, using this workspace's existing debug signing key. Keep the original 0.2 demo APK separately. This preview has not been installed on the physical Lenovo yet.

1. Install the APK with the existing tablet setup procedure.
2. Open Admin and set a PIN before handing the tablet to visitors. Keep the PIN with the project team.
3. Explore the seven sections with Wi-Fi off. Open Calendar, search Dining, select a weekend shuttle and save a place to My Visit.
4. To update data, copy a newer `campus-data.json` from the updater onto the tablet. Open Admin, unlock it, choose **Import campus update**, and select that file.
5. Check the confirmation and per-section collection/coverage dates. A corrupt, incompatible, older or destructive package is rejected without replacing the saved data.
6. Restart the app and confirm the imported data remains. Visitor reset clears the visit list and draft question, not campus data.

The included data was collected October 27, 2026. Dining coverage is October 25–November 7; event collection covers occurrences overlapping October 27–November 26. A future demonstration needs a refresh. Publication dates, collection times, and schedule dates are different things.

## Code organization

`MainActivity` now opens `OfflineCampusApp` and `OfflineCampusViewModel`. `PublishedScreens` contains Dining, Shuttles and Calendar. Existing theme, directory, map and visit components are reused. `AdminAccess` stores a salted PBKDF2 PIN hash and rate-limits repeated failures. This is an app settings lock, not Android kiosk management or network authentication.

Shared models, validation, bounded import, refresh deadlines and durable storage live in `core/Offline*.kt`. Both the updater and Android use the same validation rules. The active JSON file is replaced atomically; a previous usable copy is preserved. Loading tries the current copy, then the backup, then the bundled snapshot, with a visible recovery notice when needed.

The older `CampusApp`, `CampusViewModel`, sample models/services and v1 demo HTTP endpoints remain as legacy development fixtures. They are not the Android entry point. Do not connect new screens to their sample hours, menus, scripted responses or simulated movement.

## Verified so far

Core/backend unit tests cover offline persistence, corrupt/older/destructive imports, backup recovery, date/overnight parsing, source changes and refresh selection. Android emulator tests cover the new public screens, real file import, bad-file preservation, PIN protection, visitor reset and larger text, with Wi-Fi/mobile data disabled. Screenshots are in `docs/screenshots/offline-preview/`. Exact final counts are in VALIDATION.md.

## Still unfinished

Wireless package download and the admin Sync button still need authenticated local transport. The updater's `--due` mode and Linux timer templates are ready for deployment, but no timer has been installed on a Jetson. File import is the currently working tablet update path.

The AGX typed-chat and subtitle/status adapters need the robot application's real message format. The tablet does not perform inference or use its microphone in this build. Full menu collection needs provider terms review or an approved Dining export. Physical tablet usability, router connectivity, USB-C charging, portrait layout and larger operating-system text settings need hardware testing.
