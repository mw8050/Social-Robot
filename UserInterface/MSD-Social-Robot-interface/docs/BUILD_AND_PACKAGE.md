# Build and package a preview

The source project contains a Gradle wrapper. Use Java 17 or newer, Android SDK Platform 35 and Build Tools 35.0.0. Android Studio can install the SDK and create machine-specific `local.properties`; keep that file out of distributions. Build and test from the project directory:

```sh
./gradlew :core:test :backend:test :app:assembleDebug :app:lintDebug :backend:installDist
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`. The robot distribution is `backend/build/install/backend/`. The portable launchers use `JAVA_HOME` when set and otherwise use `java` on the path. Do not replace a running robot server's JARs: stop it first or use a separate copied distribution.

Android UI tests additionally need a device or emulator. Run `./gradlew :app:connectedDebugAndroidTest`; follow [VALIDATION.md](VALIDATION.md) for the opt-in HTTPS/conversation checks. A normal UI run skips that connected integration test. Record the actual results and remaining limitations in the validation record. Review screenshots before distributing them.

## Create a new package

`scripts/package-release.py` uses Python 3.9+ and the standard library. It packages existing build outputs; it does not build, sign, run tests, collect data, start a server, install software or modify older releases.

Set the application version in `app/build.gradle.kts`, build, and use that exact `versionName`. Choose a new output folder outside the source project:

```sh
python3 scripts/package-release.py create \
  --version 0.6.0-submission \
  --output ../deliverables/submission-0.6-repack
```

The command refuses an existing output directory. If packaging is interrupted after preflight, it leaves the partial new directory for inspection; use a new name for a subsequent attempt. There is no cleanup or overwrite option.

Optional arguments select a different `--apk` (with adjacent Gradle `output-metadata.json`), `--runtime` (`installDist` directory), or `--screenshots` (reviewed PNG directory). The default screenshot directory is `docs/screenshots/connected-preview`. `--validation-summary` copies a manually prepared JSON record only if its `version` matches the application version. Test results are never inferred from the presence of build outputs.

The package contains:

- APK, complete source ZIP and portable robot runtime ZIP.
- The bundled `campus-data.json`, checked byte-for-byte against the APK asset.
- Documentation under `docs/`, deployment templates and the selected screenshots.
- `START_HERE.md`, a packaging manifest and `SHA256SUMS.txt` covering every other delivered file.

The runtime ZIP extracts to `rit-campus-updater/`, matching the deployment templates. Its three launchers run the campus updater, HTTPS bridge and explicitly labeled test adapter. Source archives preserve executable bits for shell launchers and `gradlew`; if the extraction tool does not preserve them, run `chmod +x gradlew scripts/*.sh` in the extracted source or `chmod +x *.sh` in the runtime folder.

## Inclusion rules and checks

The source packager explicitly includes the Gradle project files and the `app/src`, `core/src`, `backend/src`, `gradle`, `scripts`, `docs` and `deployment` trees. Root `data/`, `.local/`, build outputs, IDE caches and machine-specific `local.properties` are excluded. **Directories named `data` inside source trees remain included**: the Android data adapters are required for a build. Bundled campus assets, updater fixtures and the Gradle wrapper are checked individually.

Known generated identity/pairing names and key-file extensions are rejected if found in an included tree. Symlinks are rejected. Runtime packaging takes only the built `lib/*.jar` files and reviewed source launchers/docs/templates. Keep credentials exclusively in private identity folders; this is a path-based safeguard, not a general secret scanner. Review documentation, screenshots and any manually supplied summary for private values before release.

Preflight checks require matching source/APK version metadata, matching bundled campus assets and the bridge/updater/test-adapter runtime entry points. They do not prove that all code was freshly compiled or that an APK signature is trusted. Rebuild after source changes and perform the normal APK signature and application tests described in the validation record. Archive timestamps and ordering are stable for identical inputs; compiler outputs and evidence changes can still change checksums.

## Verify a received package

Use the helper from a trusted working copy or extract it from the source ZIP, then pass the delivered folder:

```sh
python3 scripts/package-release.py verify ../deliverables/submission-0.6-repack
```

This read-only check verifies the complete file inventory, every SHA256 digest, ZIP integrity, required source files, runtime launchers/JARs and matching campus snapshots. Missing, changed and unexpected files fail verification. Checksums detect accidental damage; they do not authenticate the sender.

Packaging regression checks need no Android SDK, Java, network or emulator:

```sh
python3 -m unittest discover -s scripts/tests -p 'test_package_release.py'
```
