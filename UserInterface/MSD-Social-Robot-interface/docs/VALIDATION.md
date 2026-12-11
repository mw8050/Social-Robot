# Validation record

## Submission 0.6

The submission build was installed and launched on the Lenovo TB373FU. Subtitle navigation is disabled; its source remains for future integration. Build and installation checks do not establish full-system readiness. A complete final-version Android regression run and real AGX conversation testing remain outstanding.

The entries below record earlier development builds. Their test counts apply to those builds, not automatically to the final submission. Historical screenshots and raw collection recordings are not included in this source package.

## Historical results

Updated to 0.2.0-demo on September 30, 2026 (America/New_York).

## Automated checks

- Android debug APK builds successfully.
- Android instrumentation test APK builds successfully.
- Shared Kotlin core: 9 tests passed, 0 failures.
- Local demo API: 2 tests passed, 0 failures.
- Android 14 tablet emulator: 8 UI tests passed, 0 failures.
- Android lint: 0 errors. Remaining warnings concern deliberately pinned library versions, optional Kotlin convenience APIs, and legacy backup configuration; conversation data is in memory and application backup is disabled.
- APK signature verification passed (v2 signature).
- Offline campus-map PDF verified present in the APK.
- ARM64 support verified in the APK; it also includes standard AndroidX native libraries for other Android ABIs.

The Android UI suite covers six-section entry points, Directory search and Map navigation, Dining details, Assistant reply and session reset, shuttle-route selection, and Campus Life with the app's larger-text setting. Core tests separately verify simulated-trip progression/cancellation/disconnection, input bounds, query routing and catalog serialization. API tests exercise success, invalid JSON, oversized input, content type, method errors and absent robot-control endpoints.

The September 30 suite adds visit-plan duplicate/unknown-stop rejection, bounded reordering and next-stop completion logic; Android flows cover creating/reordering/checking/resetting a visit and filtering a dining menu before opening its map entry. Total: 19 tests, 0 failures. The app was built and tested in a visible Android emulator for computer presentation.

## Review artifacts

Screen captures in `docs/screenshots/` come from a 2560 × 1600 Android 14 tablet emulator, not a browser mockup. Android's first-run full-screen help is dismissed for the captures; a real tablet may display that hint once.

Final review caught and fixed a Directory layout issue when the on-screen keyboard was open. Search now has an explicit completion action, layouts leave room for results while typing, and section changes dismiss the keyboard. The complete test suite passed again after this change; the captured Directory-to-Map flow shows the bundled map and selected building.

## Still requires the Lenovo

Physical touch usability, actual display density and mounting angle, real microphone/speaker performance, installed speech-service support, battery/charging behavior, device-specific full-screen behavior, and USB installation on the intended Lenovo have not been tested.

The reviewed emulator orientation is landscape. Portrait and device-specific font/display scaling still need hands-on checks.

The demo does not validate live campus information, a live AI provider, autonomous movement or a production Jetson API. It deliberately uses local fixtures and simulated robot state.

## October 27, 2026 — Stage 1 campus-data updater

- Shared core: 9 tests passed. Backend: 23 tests passed (21 updater regressions and 2 existing API tests).
- Android debug APK assembled successfully with the additional shared schema; no new tablet UI or device installation is claimed.
- Live public-source collection: 119 map places, 19 dining locations, 266 location/day hours records, 15 shuttle routes, 1 date-unconfirmed shuttle notice, 242 dated event occurrences, 62 academic-calendar entries. All 19 dining map IDs resolve into the place dataset.
- Menu dataset contains 19 explicit unavailability records, not meal items.
- Per-section validation, missing-source retention, incomplete-refresh freshness, duplicate rejection, selective refresh, atomic replacement/backup, timestamp and date handling, overnight schedules, original dining exception status, and replay checksum verification are covered.
- Full offline replay uses 265 saved public-source responses. The full replay recording is not included in this package; selected parser fixtures are included under backend/src/test/resources/updater.
- The SDK tooling reported a version-description warning during the successful build. Physical Lenovo/Jetson runtime and network integration remain for later stages.

## October 27, 2026 — 0.3 offline preview

- 15 core tests, 25 backend tests and 10 Android emulator UI tests passed: 50 total, 0 failures in the final suites.
- Core checks include cold load, saved-data restart, corrupt/older/empty destructive imports, backup/seed recovery, input size limits, and freshness. Backend adds due-refresh selection and CLI validation.
- Android UI suite ran on the Android14 tablet emulator with Wi-Fi and mobile data disabled. It covered seven sections, Calendar, real dining/shuttle data, directory/PDF, PIN setup/relocking, real JSON file import, invalid-file preservation, My Visit/reset, disconnected assistant/subtitles, larger text and Activity recreation.
- Lint passed with 0 errors; warnings remain for pinned dependencies, preference-write style, Android convenience APIs and legacy backup metadata.
- Source collection output and replay match. CLI --due on the fresh saved package performed no collection and did not change its data timestamps. Linux timer templates are prepared but uninstalled.
- Reviewed screenshots are in docs/screenshots/offline-preview/. The final dining layout puts hours before long expandable location descriptions.
- No physical Lenovo installation, Jetson runtime, wireless sync or real AGX conversation/subtitle test is claimed.

## October 27, 2026 — 0.4 connected preview

- 16 core tests and 38 backend tests passed with zero failures. They include HTTPS certificate/token/server identity checks, wrong-role rejection, malformed/oversized requests, failed collection retaining prior data, idempotent question delivery, visitor isolation, ordered events, expired sessions, response timeout and bounded robot output.
- The full Android14 tablet suite passed all 11 tests with no skips: ten app flows plus the opt-in connected integration flow. The connected flow pairs over the emulator's virtual Wi-Fi using HTTPS, downloads a saved package, verifies encrypted credential persistence, rejects a wrong replacement token, and removes pairing without losing campus data.
- The same integration flow sends a typed question to the explicit test adapter, displays the reply and subtitle, disables Wi-Fi, confirms stale captions disappear and a failed sync preserves data, restores Wi-Fi, resets the visitor and downloads again successfully. These are test-adapter results, not real AGX model results.
- Lint: zero errors, 14 warnings (pinned dependencies, preference-write/API style and legacy backup metadata). APK signature verification passed using APK Signature Scheme v2. Backup is disabled and Android12+ cloud/device-transfer exclusions are explicit.
- Android verification exposed a TLS socket-disposal operation on the main thread; TLS lifecycle now uses the I/O dispatcher. The integration test passed after the correction. The test server runs an isolated copy of the runtime so rebuilds cannot replace active JARs.
- Screenshots in docs/screenshots/connected-preview include the labeled test conversation, large subtitles and Admin pairing/sync. Existing offline screenshots are retained separately.
- No physical Lenovo installation, actual AGX inference/subtitle adapter, Jetson service startup, real router or USB charging acceptance is claimed. Linux service/timer files remain uninstalled templates. Full dining menus are still unavailable pending access/terms review.

To repeat the opt-in Android integration test, run the bridge and test adapter from a separate copied runtime; use a temporary private pairing file pointing to the emulator-reachable HTTPS address. Push that test-only file to `/data/local/tmp/rit-test-pairing.json` on the emulator and run `:app:connectedDebugAndroidTest` with both `android.testInstrumentationRunnerArguments.wirelessIntegration=true` and `android.testInstrumentationRunnerArguments.conversationIntegration=true`. Without opt-in, the connected test is skipped and the offline UI checks run normally. Never commit, log or archive the temporary pairing file. Restore emulator Wi-Fi and delete the temporary file afterward.

Final targeted connected-flow and lint checks passed after the cancellation/error-recovery refinements. The test now also cancels an in-progress tablet request and verifies saved campus data remains unchanged. Test bridge/simulator processes were stopped, temporary pairing material was removed from the emulator, networking restored and the emulator shut down. Final screenshots are saved under connected-preview/.
