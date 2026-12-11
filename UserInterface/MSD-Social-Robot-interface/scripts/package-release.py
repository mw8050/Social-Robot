#!/usr/bin/env python3
"""Package an already-built preview, or verify its complete checksum inventory."""

import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import sys
import zipfile


REPO = Path(__file__).resolve().parents[1]
SOURCE_ROOT = "campus-robot-android"
RUNTIME_ROOT = "rit-campus-updater"
SOURCE_TREES = ("app/src", "core/src", "backend/src", "gradle", "scripts", "docs", "deployment")
SOURCE_FILES = (
    ".gitignore", "README.md", "build.gradle.kts", "settings.gradle.kts",
    "gradle.properties", "gradlew", "gradlew.bat", "app/build.gradle.kts",
    "core/build.gradle.kts", "backend/build.gradle.kts",
)
REQUIRED_SOURCE = SOURCE_FILES + (
    "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties",
    "app/src/main/AndroidManifest.xml", "app/src/main/assets/campus-data.json",
    "app/src/main/assets/campus-map.pdf",
    "app/src/main/kotlin/edu/rit/campus/app/data/AdminAccess.kt",
    "app/src/main/kotlin/edu/rit/campus/app/data/HttpServices.kt",
    "app/src/main/kotlin/edu/rit/campus/app/data/PairingStore.kt",
    "core/src/main/kotlin/edu/rit/campus/core/OfflineData.kt",
    "backend/src/test/resources/updater/hours-api.json",
    "backend/src/main/kotlin/edu/rit/campus/backend/bridge/BridgeMain.kt",
    "backend/src/main/kotlin/edu/rit/campus/backend/updater/UpdateMain.kt",
    "docs/ROBOT_CONNECTION.md", "docs/CAMPUS_DATA_UPDATER.md",
    "docs/API_AND_SCRAPING_HANDOFF.md", "docs/VALIDATION.md",
    "docs/BUILD_AND_PACKAGE.md", "scripts/package-release.py",
)
LAUNCHERS = ("run-campus-updater.sh", "run-robot-bridge.sh", "run-test-adapter.sh")
SKIP_NAMES = {"build", ".gradle", ".kotlin", ".git", ".idea", "__pycache__", ".DS_Store"}
PRIVATE_NAMES = {
    ".local", "local.properties", "server.json", "tablet-connection.json",
    "rit-test-pairing.json", "keystore-password.txt", "setup.log", "credentials.json",
}
PRIVATE_SUFFIXES = {".p12", ".pfx", ".pem", ".key", ".jks", ".keystore"}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def safe_name(name):
    path = PurePosixPath(name)
    require(bool(name) and not path.is_absolute() and ".." not in path.parts
            and "\\" not in name and "\n" not in name and "\r" not in name,
            "Unsafe package path")
    for part in path.parts:
        low = part.lower()
        require(low not in PRIVATE_NAMES and not low.startswith(".env")
                and Path(low).suffix not in PRIVATE_SUFFIXES,
                "Private configuration or key material is not allowed in package inputs")


def regular_file(path):
    require(path.is_file() and not path.is_symlink(), f"Missing regular file: {path}")


def tree_files(directory):
    require(directory.is_dir() and not directory.is_symlink(), f"Missing regular directory: {directory}")
    result = []
    for item in sorted(directory.iterdir()):
        if item.name in SKIP_NAMES or item.suffix in {".pyc", ".iml"}:
            continue
        require(not item.is_symlink(), "Symlinks are not allowed in package inputs")
        safe_name(item.name)
        if item.is_dir():
            result.extend(tree_files(item))
        else:
            regular_file(item)
            result.append(item)
    return result


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def write_zip(destination, entries):
    # Fixed timestamps and sorted entries make archives stable for identical inputs.
    with zipfile.ZipFile(destination, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, source in sorted(entries.items()):
            safe_name(name)
            regular_file(source)
            info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.external_attr = (stat.S_IFREG | stat.S_IMODE(source.stat().st_mode)) << 16
            info.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(info, source.read_bytes())


def check_archive(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), "Duplicate archive entries")
        for item in archive.infolist():
            safe_name(item.filename)
            require(not stat.S_ISLNK(item.external_attr >> 16), "Archive contains a symlink")
        require(archive.testzip() is None, f"Damaged archive: {path.name}")
        return set(names)


def source_inputs(repo):
    for name in SOURCE_TREES + SOURCE_FILES:
        path = repo
        for part in PurePosixPath(name).parts:
            path = path / part
            require(not path.is_symlink(), "Symlinks are not allowed in source paths")
    files = {name: repo / name for name in SOURCE_FILES}
    for root in SOURCE_TREES:
        for path in tree_files(repo / root):
            files[path.relative_to(repo).as_posix()] = path
    for name in REQUIRED_SOURCE:
        require(name in files, f"Required source file is missing: {name}")
    for name, path in files.items():
        safe_name(name)
        regular_file(path)
    return files


def check_apk(apk, version, repo):
    regular_file(apk)
    metadata_path = apk.with_name("output-metadata.json")
    regular_file(metadata_path)
    metadata = json.loads(metadata_path.read_text())
    entries = [entry for entry in metadata.get("elements", []) if entry.get("outputFile") == apk.name]
    require(len(entries) == 1 and entries[0].get("versionName") == version,
            "APK output-metadata.json must identify this APK and match the requested version; rebuild first")
    with zipfile.ZipFile(apk) as archive:
        require(archive.testzip() is None, "APK ZIP integrity check failed")
        for asset in ("campus-data.json", "campus-map.pdf"):
            require(archive.read("assets/" + asset) == (repo / "app/src/main/assets" / asset).read_bytes(),
                    f"APK {asset} differs from the source asset; rebuild first")
    return entries[0]["versionCode"]


def create_package(args):
    repo = REPO
    version = args.version
    require(re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", version) is not None, "Invalid version label")
    build = (repo / "app/build.gradle.kts").read_text()
    versions = re.findall(r'versionName\s*=\s*"([^\"]+)"', build)
    require(versions == [version], "Requested version must match app/build.gradle.kts versionName")
    output = args.output.absolute()
    require(not output.exists() and not output.is_symlink(), "Output already exists; choose a new release folder")
    require(repo.resolve() not in output.resolve().parents and output.resolve() != repo.resolve(),
            "Choose an output folder outside the source project")
    sources = source_inputs(repo)
    apk = args.apk or repo / "app/build/outputs/apk/debug/app-debug.apk"
    version_code = check_apk(apk, version, repo)
    runtime = args.runtime or repo / "backend/build/install/backend"
    jars = tree_files(runtime / "lib")
    require(jars and all(path.suffix == ".jar" and path.parent == runtime / "lib" for path in jars),
            "Runtime lib/ must contain only JAR files")
    for required in ("backend.jar", "core.jar"):
        require(any(path.name == required for path in jars), f"Runtime is missing {required}; run :backend:installDist")
    with zipfile.ZipFile(runtime / "lib/backend.jar") as archive:
        for name in ("bridge/BridgeMainKt", "bridge/TestAdapterMainKt", "updater/UpdateMainKt"):
            require("edu/rit/campus/backend/" + name + ".class" in archive.namelist(),
                    "Runtime is missing an entry point; run :backend:installDist")
    screenshot_dir = args.screenshots or repo / "docs/screenshots/connected-preview"
    screenshots = tree_files(screenshot_dir)
    require(screenshots and all(path.suffix.lower() == ".png" for path in screenshots),
            "Screenshots directory must contain reviewed PNG images only")
    if args.validation_summary:
        regular_file(args.validation_summary)
        summary = json.loads(args.validation_summary.read_text())
        require(summary.get("version") == version, "Validation summary version must match the package version")

    source_name = f"RIT-Campus-Assistant-{version}-source.zip"
    runtime_name = f"RIT-Robot-Bridge-{version}-runtime.zip"
    apk_name = f"RIT-Campus-Assistant-{version}.apk"
    runtime_entries = {f"{RUNTIME_ROOT}/lib/{path.name}": path for path in jars}
    for name in LAUNCHERS:
        runtime_entries[f"{RUNTIME_ROOT}/{name}"] = repo / "scripts" / name
    for name, path in sources.items():
        if name.startswith("deployment/") or (name.startswith("docs/") and path.suffix == ".md"):
            runtime_entries[f"{RUNTIME_ROOT}/{name}"] = path

    # All preflight checks complete before creating the new folder. Never remove
    # or overwrite another release. A failure leaves its partial output for inspection.
    output.mkdir(parents=True, exist_ok=False)
    write_zip(output / source_name, {f"{SOURCE_ROOT}/{name}": path for name, path in sources.items()})
    write_zip(output / runtime_name, runtime_entries)
    shutil.copyfile(apk, output / apk_name)
    shutil.copyfile(repo / "app/src/main/assets/campus-data.json", output / "campus-data.json")
    for name, path in sources.items():
        if name.startswith("deployment/") or (name.startswith("docs/") and path.suffix == ".md"):
            destination = output / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(path, destination)
    for path in screenshots:
        destination = output / "screenshots" / path.relative_to(screenshot_dir)
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, destination)
    if args.validation_summary:
        shutil.copyfile(args.validation_summary, output / "validation-summary.json")
    manifest = {
        "version": version, "versionCode": version_code, "apk": apk_name,
        "sourceArchive": source_name, "runtimeArchive": runtime_name,
        "sourceFileCount": len(sources), "runtimeJarCount": len(jars),
        "screenshotCount": len(screenshots),
        "checks": ["APK metadata matches requested source version", "APK campus assets match source assets",
                   "Required source adapters, fixtures, assets and wrapper included",
                   "Known private configuration paths and keys excluded", "Archive integrity and complete SHA256 inventory"],
        "scope": "Packaging checks only. Consult docs/VALIDATION.md for recorded application tests and hardware limits.",
    }
    (output / "package-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    (output / "START_HERE.md").write_text(
        f"# RIT Campus Assistant {version}\n\n"
        f"Install `{apk_name}` or extract `{source_name}` to open the source in Android Studio. "
        "The APK contains the same campus snapshot supplied as campus-data.json.\n\n"
        f"Extract `{runtime_name}` for the Java 17+ robot bridge, updater and explicit test adapter. "
        "Start with [robot connection](docs/ROBOT_CONNECTION.md) and "
        "[build and packaging](docs/BUILD_AND_PACKAGE.md). "
        "Generate the robot identity privately on the destination computer.\n\n"
        "Read [validation](docs/VALIDATION.md) and [API and scraping handoff](docs/API_AND_SCRAPING_HANDOFF.md) "
        "for the recorded tests and remaining hardware/AGX work. Packaging does not run application tests. "
        "Screenshots are supplied for review; their selection is the maintainer's responsibility.\n\n"
        "SHA256SUMS.txt covers every file except itself. The source archive includes the verifier.\n"
    )
    entries = sorted(path for path in output.rglob("*") if path.is_file())
    (output / "SHA256SUMS.txt").write_text("".join(f"{sha256(path)}  {path.relative_to(output).as_posix()}\n" for path in entries))
    verify_package(output)
    print(f"Created {output}")


def verify_package(output):
    regular_file(output / "SHA256SUMS.txt")
    expected = {}
    for line in (output / "SHA256SUMS.txt").read_text().splitlines():
        require(re.fullmatch(r"[0-9a-f]{64}  .+", line) is not None, "Malformed SHA256 inventory")
        digest, name = line.split("  ", 1)
        safe_name(name)
        require(name not in expected and name != "SHA256SUMS.txt", "Duplicate or self-referencing checksum")
        expected[name] = digest
    # Use rglob rather than the source collector: even unexpected caches must fail.
    actual = set()
    for path in output.rglob("*"):
        require(not path.is_symlink(), "Package contains a symlink")
        if path.is_file() and path != output / "SHA256SUMS.txt":
            name = path.relative_to(output).as_posix()
            safe_name(name)
            actual.add(name)
    require(actual == set(expected), "Checksum inventory does not match package files")
    for name, digest in expected.items():
        require(sha256(output / name) == digest, f"Checksum mismatch: {name}")
    manifest = json.loads((output / "package-manifest.json").read_text())
    for key in ("apk", "sourceArchive", "runtimeArchive"):
        safe_name(manifest[key])
        require(manifest[key] in expected, f"Missing manifest artifact: {key}")
    source_names = check_archive(output / manifest["sourceArchive"])
    require(all(f"{SOURCE_ROOT}/{name}" in source_names for name in REQUIRED_SOURCE), "Source archive is incomplete")
    for name in source_names:
        parts = PurePosixPath(name).parts
        require(parts[0] == SOURCE_ROOT and len(parts) > 1 and parts[1] != "data"
                and not set(parts).intersection(SKIP_NAMES), "Source archive includes excluded paths")
    runtime_names = check_archive(output / manifest["runtimeArchive"])
    require(all(f"{RUNTIME_ROOT}/{name}" in runtime_names for name in LAUNCHERS), "Runtime launchers are missing")
    require(all(f"{RUNTIME_ROOT}/lib/{name}" in runtime_names for name in ("backend.jar", "core.jar")), "Runtime JARs are missing")
    with zipfile.ZipFile(output / manifest["apk"]) as apk, zipfile.ZipFile(output / manifest["sourceArchive"]) as source:
        require(apk.testzip() is None, "APK ZIP integrity check failed")
        snapshot = (output / "campus-data.json").read_bytes()
        require(apk.read("assets/campus-data.json") == snapshot
                == source.read(f"{SOURCE_ROOT}/app/src/main/assets/campus-data.json"),
                "APK, source and standalone campus snapshots differ")
    print(f"Verified {len(expected)} files, source completeness, runtime launchers and matching campus snapshots.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    create = commands.add_parser("create", help="Package existing build artifacts into a new directory")
    create.add_argument("--version", required=True, help="Must match Android versionName")
    create.add_argument("--output", required=True, type=Path, help="New directory outside the source project")
    create.add_argument("--apk", type=Path, help="APK with adjacent output-metadata.json")
    create.add_argument("--runtime", type=Path, help="Built installDist directory containing lib/")
    create.add_argument("--screenshots", type=Path, help="Reviewed PNG directory; defaults to connected-preview")
    create.add_argument("--validation-summary", type=Path, help="Optional JSON record with matching version; never inferred")
    verify = commands.add_parser("verify", help="Check an existing package without changing it")
    verify.add_argument("output", type=Path)
    args = parser.parse_args()
    try:
        if args.command == "create":
            create_package(args)
        else:
            verify_package(args.output)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        print(f"Packaging failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
