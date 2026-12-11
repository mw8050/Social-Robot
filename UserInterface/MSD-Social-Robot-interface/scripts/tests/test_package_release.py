"""Exercise packaging/privacy checks with synthetic builds; no SDK or network."""

import argparse
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile


SCRIPT = Path(__file__).resolve().parents[1] / "package-release.py"
SPEC = importlib.util.spec_from_file_location("package_release", SCRIPT)
packager = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(packager)


class PackageReleaseTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.base = Path(self.temp.name)
        self.repo = self.base / "source"
        for name in packager.SOURCE_TREES:
            (self.repo / name).mkdir(parents=True, exist_ok=True)
        for name in packager.REQUIRED_SOURCE:
            self.write(name, "fixture\n")
        self.write("app/build.gradle.kts", 'versionName = "1.2.3-preview"\n')
        self.write("app/src/main/assets/campus-data.json", '{"fixture":true}\n')
        self.write("docs/screenshots/connected-preview/01-home.png", "synthetic image")
        self.write(".local/server.json", "PRIVATE_SENTINEL")
        self.write("data/generated/recording.txt", "EXCLUDED_RECORDING")
        self.write("local.properties", "EXCLUDED_LOCAL_SDK")
        self.write("app/build/cache.bin", "EXCLUDED_CACHE")
        for name in packager.LAUNCHERS:
            self.write("scripts/" + name, "#!/bin/sh\n")
            (self.repo / "scripts" / name).chmod(0o755)
        (self.repo / "gradlew").chmod(0o755)
        self.apk = self.repo / "app/build/outputs/apk/debug/app-debug.apk"
        self.apk.parent.mkdir(parents=True)
        self.build_apk()
        self.apk.with_name("output-metadata.json").write_text(json.dumps({"elements": [{
            "versionName": "1.2.3-preview", "versionCode": 123, "outputFile": self.apk.name,
        }]}))
        self.lib = self.repo / "backend/build/install/backend/lib"
        self.lib.mkdir(parents=True)
        with zipfile.ZipFile(self.lib / "backend.jar", "w") as jar:
            for name in ("bridge/BridgeMainKt", "bridge/TestAdapterMainKt", "updater/UpdateMainKt"):
                jar.writestr("edu/rit/campus/backend/" + name + ".class", b"fixture")
        with zipfile.ZipFile(self.lib / "core.jar", "w") as jar:
            jar.writestr("fixture.class", b"fixture")
        self.args = argparse.Namespace(version="1.2.3-preview", output=self.base / "release",
                                       apk=None, runtime=None, screenshots=None, validation_summary=None)

    def write(self, name, text):
        path = self.repo / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)

    def build_apk(self):
        with zipfile.ZipFile(self.apk, "w") as apk:
            for name in ("campus-data.json", "campus-map.pdf"):
                apk.writestr("assets/" + name, (self.repo / "app/src/main/assets" / name).read_bytes())

    def create(self):
        with patch.object(packager, "REPO", self.repo), contextlib.redirect_stdout(io.StringIO()):
            packager.create_package(self.args)

    def test_complete_round_trip_keeps_adapters_and_excludes_local_material(self):
        self.create()
        with contextlib.redirect_stdout(io.StringIO()):
            packager.verify_package(self.args.output)
        manifest = json.loads((self.args.output / "package-manifest.json").read_text())
        with zipfile.ZipFile(self.args.output / manifest["sourceArchive"]) as source:
            names = source.namelist()
            self.assertIn("campus-robot-android/app/src/main/kotlin/edu/rit/campus/app/data/PairingStore.kt", names)
            self.assertIn("campus-robot-android/backend/src/test/resources/updater/hours-api.json", names)
            self.assertFalse(any("/.local/" in name or "/app/build/" in name or "/local.properties" in name for name in names))
            self.assertFalse(any(name.startswith("campus-robot-android/data/") for name in names))
            self.assertTrue(source.getinfo("campus-robot-android/gradlew").external_attr >> 16 & 0o111)
            self.assertFalse(any(b"PRIVATE_SENTINEL" in source.read(name) for name in names))

    def test_existing_output_is_never_overwritten(self):
        self.args.output.mkdir()
        sentinel = self.args.output / "keep.txt"
        sentinel.write_text("original")
        with self.assertRaisesRegex(ValueError, "already exists"):
            self.create()
        self.assertEqual(sentinel.read_text(), "original")

    def test_private_file_in_included_tree_is_rejected_before_output(self):
        self.write("docs/server.json", "PRIVATE_SENTINEL")
        with self.assertRaisesRegex(ValueError, "Private configuration"):
            self.create()
        self.assertFalse(self.args.output.exists())

    def test_source_symlink_is_rejected(self):
        (self.repo / "docs/linked").symlink_to(self.repo / ".local", target_is_directory=True)
        with self.assertRaisesRegex(ValueError, "Symlinks"):
            self.create()

    def test_missing_required_adapter_is_rejected(self):
        (self.repo / "app/src/main/kotlin/edu/rit/campus/app/data/PairingStore.kt").unlink()
        with self.assertRaisesRegex(ValueError, "Required source file"):
            self.create()

    def test_wrong_version_is_rejected(self):
        self.args.version = "1.2.4-preview"
        with self.assertRaisesRegex(ValueError, "versionName"):
            self.create()
        self.assertFalse(self.args.output.exists())

    def test_stale_apk_asset_is_rejected(self):
        self.write("app/src/main/assets/campus-data.json", '{"changed":true}\n')
        with self.assertRaisesRegex(ValueError, "differs from the source"):
            self.create()

    def test_tampered_file_fails_verification(self):
        self.create()
        (self.args.output / "campus-data.json").write_text("tampered")
        with self.assertRaisesRegex(ValueError, "Checksum mismatch"):
            packager.verify_package(self.args.output)

    def test_missing_or_extra_file_fails_inventory(self):
        self.create()
        extra = self.args.output / "docs/SHA256SUMS.txt"
        extra.write_text("unexpected")
        with self.assertRaisesRegex(ValueError, "inventory"):
            packager.verify_package(self.args.output)
        extra.unlink()
        (self.args.output / "campus-data.json").unlink()
        with self.assertRaisesRegex(ValueError, "inventory"):
            packager.verify_package(self.args.output)

    def test_checksum_path_traversal_is_rejected(self):
        self.create()
        (self.args.output / "SHA256SUMS.txt").write_text("0" * 64 + "  ../outside\n")
        with self.assertRaisesRegex(ValueError, "Unsafe package path"):
            packager.verify_package(self.args.output)


if __name__ == "__main__":
    unittest.main()
