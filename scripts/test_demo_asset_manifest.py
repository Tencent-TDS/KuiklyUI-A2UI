import json
import tempfile
import unittest
from pathlib import Path

from generate_demo_asset_manifest import ROOT, VERSIONS, build_manifest, check_synced_assets, check_synced_themes


class DemoAssetManifestTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(dir=ROOT / "scripts")
        self.source = Path(self.temporary.name)
        for version in VERSIONS:
            (self.source / version).mkdir()

    def tearDown(self):
        self.temporary.cleanup()

    def write_asset(self, relative, versions):
        asset = self.source / relative
        asset.parent.mkdir(parents=True, exist_ok=True)
        asset.write_text(json.dumps({"messages": [{"version": v} if v is not None else {} for v in versions]}))

    def test_nested_directories_and_direct_files_are_enumerable(self):
        self.write_asset("v1_0/a2ui_components/text/1_text.json", ["1.0"])
        self.write_asset("v1_0/a2ui_v10_tests/1_inline.json", ["1.0", "1.0"])
        manifest = build_manifest(self.source)
        self.assertEqual(["a2ui_components", "a2ui_v10_tests"], manifest["directories"]["v1_0"])
        self.assertEqual(["text"], manifest["directories"]["v1_0/a2ui_components"])
        self.assertEqual(["1_text.json"], manifest["files"]["v1_0/a2ui_components/text"])
        self.assertEqual(["1_inline.json"], manifest["files"]["v1_0/a2ui_v10_tests"])

    def test_card_pages_are_separate_from_examples(self):
        self.write_asset("v1_0/a2ui_pages/agenda.json", ["1.0"])
        self.write_asset("v1_0/a2ui_pages/travel-plan.json", ["1.0"])
        self.write_asset("v1_0/a2ui_examples/coffee-order.json", ["1.0"])
        manifest = build_manifest(self.source)
        self.assertEqual(["a2ui_examples", "a2ui_pages"], manifest["directories"]["v1_0"])
        self.assertEqual(["agenda.json", "travel-plan.json"], manifest["files"]["v1_0/a2ui_pages"])
        self.assertEqual(["coffee-order.json"], manifest["files"]["v1_0/a2ui_examples"])
        self.assertNotIn("v1_0/a2ui_agenda", manifest["directories"])
        self.assertNotIn("v1_0/a2ui_agenda", manifest["files"])

    def test_theme_tokens_are_not_protocol_examples(self):
        self.write_asset("v1_0/a2ui_components/1_text.json", ["1.0"])
        theme = self.source / "v1_0/theme_config/tokens1.json"
        theme.parent.mkdir()
        theme.write_text(json.dumps({"colors": {"brand_primary": "#0052D9"}}))
        manifest = build_manifest(self.source)
        self.assertEqual(["a2ui_components"], manifest["directories"]["v1_0"])
        self.assertNotIn("v1_0/theme_config", manifest["directories"])
        self.assertNotIn("v1_0/theme_config", manifest["files"])

    def test_generated_default_theme_does_not_break_sync_check(self):
        canonical = self.source / "canonical_theme"
        canonical.mkdir()
        (canonical / "tokens1.json").write_text("{}")
        target = self.source / "synced"
        directory = target / "v1_0/theme_config"
        directory.mkdir(parents=True)
        (directory / "tokens1.json").write_bytes((canonical / "tokens1.json").read_bytes())
        (directory / "default.json").write_text("{}")
        check_synced_assets(self.source, [target])
        check_synced_themes(canonical, [directory])
        (directory / "tokens1.json").write_text("changed")
        check_synced_assets(self.source, [target])
        with self.assertRaisesRegex(ValueError, "synchronized themes"):
            check_synced_themes(canonical, [directory])

    def test_missing_and_extra_theme_copies_are_rejected(self):
        canonical = self.source / "canonical_theme"
        canonical.mkdir()
        (canonical / "tokens1.json").write_text("{}")
        target = self.source / "androidTest/v1_0/theme_config"
        with self.assertRaisesRegex(ValueError, "synchronized themes"):
            check_synced_themes(canonical, [target])
        target.mkdir(parents=True)
        (target / "tokens1.json").write_text("{}")
        check_synced_themes(canonical, [target])
        (target / "tokens2.json").write_text("{}")
        with self.assertRaisesRegex(ValueError, "synchronized themes"):
            check_synced_themes(canonical, [target])

    def test_missing_canonical_themes_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "canonical theme assets"):
            check_synced_themes(self.source / "missing", [])

    def test_non_theme_tokens_are_still_rejected(self):
        asset = self.source / "v1_0/not_a_theme.json"
        asset.write_text("{}")
        with self.assertRaisesRegex(ValueError, "Missing messages"):
            build_manifest(self.source)

    def test_missing_version_is_not_inherited(self):
        self.write_asset("v1_0/a2ui_v10_tests/1_bad.json", ["1.0", None])
        with self.assertRaisesRegex(ValueError, "Version mismatch or missing version"):
            build_manifest(self.source)

    def test_unsupported_versions_are_rejected(self):
        for version in ("0.9", "v0.9", "v0.9.1", "v1.0", "2.0", ""):
            with self.subTest(version=version):
                self.write_asset("v1_0/1_bad.json", ["1.0", version])
                with self.assertRaisesRegex(ValueError, "Version mismatch or missing version"):
                    build_manifest(self.source)
                (self.source / "v1_0/1_bad.json").unlink()

    def test_empty_message_stream_is_rejected(self):
        self.write_asset("v1_0/1_empty.json", [])
        with self.assertRaisesRegex(ValueError, "Missing messages"):
            build_manifest(self.source)

    def test_missing_changed_and_extra_synced_files_are_rejected(self):
        self.write_asset("v1_0/1_case.json", ["1.0"])
        target = self.source / "synced"
        with self.assertRaisesRegex(ValueError, "synchronized assets"):
            check_synced_assets(self.source, [target])
        copy = target / "v1_0/1_case.json"
        copy.parent.mkdir(parents=True)
        copy.write_bytes((self.source / "v1_0/1_case.json").read_bytes())
        check_synced_assets(self.source, [target])
        copy.write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "synchronized assets"):
            check_synced_assets(self.source, [target])
        copy.write_bytes((self.source / "v1_0/1_case.json").read_bytes())
        (copy.parent / "2_extra.json").write_bytes(b"{}")
        with self.assertRaisesRegex(ValueError, "synchronized assets"):
            check_synced_assets(self.source, [target])


if __name__ == "__main__":
    unittest.main()
