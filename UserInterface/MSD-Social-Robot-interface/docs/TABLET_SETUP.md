# Android tablet installation

This is a native Android app, built in Kotlin with Jetpack Compose. The submission version is 0.6.0-submission. The installed launcher name is **MSD Social Robot interface** and its application ID is `edu.rit.msd.campusassistant.demo`.

## Build and install

1. Install Android Studio, Java 17 or newer, Android SDK Platform 35 and Build Tools 35.0.0. Open this project and configure the SDK location locally.
2. Unlock the tablet, connect a data-capable USB cable, enable USB debugging and accept the computer authorization prompt.
3. Select the tablet in Android Studio and run the app, or build with `./gradlew :app:assembleDebug` and install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
4. Launch **MSD Social Robot interface**. Use landscape orientation for the reviewed layout.
5. On a fresh installation, open Admin and choose a 5–12 digit PIN. No default PIN is supplied. Keep credentials outside the repository.

An update signed with the same key preserves local app data. A different signing key requires a planned migration or reinstall; uninstalling deletes saved app data and pairing. The debug build is intended for project development and supervised demonstrations.

## Device acceptance checks

- Open all seven sections and test Directory search, the PDF map and My Visit.
- Disable Wi-Fi and verify saved campus information remains available. Check collection and coverage dates before presenting schedules.
- Try larger text, the keyboard, scrolling and TalkBack on the mounted tablet.
- Confirm Admin locks after closing and failed updates preserve saved data.
- Follow [robot connection](ROBOT_CONNECTION.md) to test pairing and campus-data downloads on the actual router.
- After implementing the AGX adapter, test typed replies, visitor reset and reconnection. Subtitles remain disabled until their integration is completed.
- Verify charging, brightness, mounting and startup after a reboot.

The tablet uses Wi-Fi for the bridge connection; this implementation does not carry network traffic over USB-C. The AGX handles voice input and speech. Android navigation, browsers and other apps remain accessible. Before unattended operation, implement dedicated-device/kiosk restrictions and disable USB debugging. The Admin PIN protects app settings, not the whole device.
