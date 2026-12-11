> Historical design notes for version 0.4. Installation paths, feature availability and hardware status below describe that earlier build. Use README.md, TABLET_SETUP.md and API_AND_SCRAPING_HANDOFF.md for the current submission. Earlier APKs and screenshots are not included in this package.

# Connected preview 0.4

This build keeps the seven-section offline app and adds a working tablet-to-robot connection. It is saved separately from the earlier 0.2 demo and 0.3 offline preview.

## What you can demonstrate

- Browse the campus PDF, 119-place directory, saved Dining/Shuttle information and Calendar with Wi-Fi off.
- Save places to My Visit, reorder/check them and reset for another visitor.
- Use the small Admin gear to set a PIN, pair a robot, download its saved campus package or request a public-source refresh. File import remains available.
- Type a question in Ask the Assistant and read a response from a connected adapter. The included test adapter displays TEST MODE; it verifies the path without claiming to run the AGX model.
- Switch to Subtitles for large robot text and statuses. Disconnecting hides old captions; reconnecting and visitor reset are handled.

The robot can collect information daily/weekly with the supplied Linux timer. The tablet currently downloads updates when Admin requests them. Keeping the campus screens offline does not prevent the tablet from using the robot's local Wi-Fi for conversations.

## Install and run

Use `RIT-Campus-Assistant-0.4-connected-preview.apk` from `deliverables/connected-preview-0.4/` beside this project. TABLET_SETUP.md covers installation. ROBOT_CONNECTION.md covers the private pairing file, router/AGX setup, test adapter and protocol for the actual model software.

The bundled campus data was collected October 27, 2026. Dining schedule coverage is October 25–November 7; events cover the next 30 days from collection. Those dates do not become fresh just because the app was installed. Check the source dates and refresh through Admin as needed.

## Boundaries to explain in a presentation

The real AGX application has not been connected yet. Full menus remain unavailable; published hours and visiting-chef information are included. Shuttle times are saved schedules, not tracked vehicles or inferred next arrivals. Map details and My Visit are not walking/robot navigation. USB-C charging, real router behavior and the Lenovo display still need hardware checks.

The included screenshots show an Android tablet emulator. Connected-screen examples use a scripted test adapter and visibly say TEST MODE. Test results and remaining checks are recorded in VALIDATION.md. The build is a debug-signed development preview for the project team, not a store release.
