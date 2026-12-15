import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


PROJECT = Path(__file__).resolve().parents[2]


class PublishScriptsTest(unittest.TestCase):
    def setUp(self):
        directory = PROJECT / "build" / "verification"
        directory.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(dir=directory)
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        (self.root / "publish").mkdir()
        for script in (PROJECT / "publish").glob("*.sh"):
            shutil.copy2(script, self.root / "publish" / script.name)
        binary = self.root / "bin"
        binary.mkdir()
        java = binary / "java"
        java.write_text("""#!/bin/sh
printf '%s\\n' "$*" >> "$TEST_JAVA_LOG"
case "${2:-}" in
    replace) exit "${TEST_REPLACE_EXIT:-0}" ;;
    restore) exit "${TEST_RESTORE_EXIT:-0}" ;;
esac
exit 0
""")
        java.chmod(0o755)
        gradle = self.root / "gradlew"
        gradle.write_text("""#!/bin/sh
printf '%s\\n' "$@" > "$TEST_GRADLE_LOG"
printf '%s\\n' "$KUIKLY_KOTLIN_VERSION" "$KUIKLY_MAVEN_CHANNEL" "$KUIKLY_USE_SOURCE" "$A2UI_USE_SOURCE" > "$TEST_ENV_LOG"
if [ "${TEST_GRADLE_SIGNAL:-0}" = 1 ]; then kill -TERM "$PPID"; fi
exit "${TEST_GRADLE_EXIT:-0}"
""")
        gradle.chmod(0o755)
        self.environment = dict(os.environ)
        self.environment.pop("KUIKLY_MAVEN_CHANNEL", None)
        self.environment.update(
            PATH=str(binary) + os.pathsep + os.environ.get("PATH", ""),
            TEST_JAVA_LOG=str(self.root / "java.log"),
            TEST_GRADLE_LOG=str(self.root / "gradle.log"),
            TEST_ENV_LOG=str(self.root / "environment.log"),
        )

    def run_script(self, script, *arguments, **environment):
        return subprocess.run(
            ["sh", str(self.root / "publish" / script), *arguments],
            cwd=self.root, env={**self.environment, **environment},
            capture_output=True, text=True, timeout=15,
        )

    def arguments(self):
        return (self.root / "gradle.log").read_text().splitlines()

    def assert_restored(self, variant):
        self.assertIn(
            f"publish/FileReplacer.java restore publish/compatible/{variant}.yaml",
            (self.root / "java.log").read_text(),
        )

    def test_open_default_stays_local_for_both_variants(self):
        for variant in ("2.1.21", "2.0_ohos"):
            with self.subTest(variant=variant):
                result = self.run_script(f"{variant}_publish.sh")
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertIn(":a2ui:publishToMavenLocal", self.arguments())
                self.assertIn(":a2ui-render-android:publishToMavenLocal", self.arguments())
                self.assertIn("-Pkuikly.maven.channel=open", self.arguments())
                self.assert_restored(variant)

    def test_internal_default_targets_configured_maven_repository(self):
        for variant in ("2.1.21", "2.0_ohos"):
            with self.subTest(variant=variant):
                result = self.run_script(f"{variant}_internal_publish.sh")
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertIn(":a2ui:publishAllPublicationsToMavenRepository", self.arguments())
                self.assertIn(":a2ui-render-android:publishAllPublicationsToMavenRepository", self.arguments())
                self.assertIn("-Pkuikly.maven.channel=internal", self.arguments())
                self.assert_restored(variant)

    def test_internal_local_validation_forwards_properties_and_options(self):
        result = self.run_script(
            "2.1.21_internal_publish.sh", "a2ui", "publishToMavenLocal",
            "-Pkuikly.artifactVersion=2.30.0-2.1.21", "--offline", "--no-daemon",
        )
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("-Pkuikly.artifactVersion=2.30.0-2.1.21", self.arguments())
        self.assertIn("--offline", self.arguments())
        self.assertNotIn(":a2ui-render-android:publishToMavenLocal", self.arguments())

    def test_all_module_failure_preserves_exit_status_and_restores(self):
        result = self.run_script("2.0_ohos_publish.sh", TEST_GRADLE_EXIT="23")
        self.assertEqual(23, result.returncode)
        self.assert_restored("2.0_ohos")

    def test_replace_failure_still_attempts_restore(self):
        result = self.run_script("2.1.21_publish.sh", TEST_REPLACE_EXIT="9")
        self.assertEqual(9, result.returncode)
        self.assertFalse((self.root / "gradle.log").exists())
        self.assert_restored("2.1.21")

    def test_restore_failure_is_not_reported_as_success(self):
        result = self.run_script("2.1.21_publish.sh", TEST_RESTORE_EXIT="8")
        self.assertEqual(1, result.returncode)

    def test_termination_restores_compatibility_files(self):
        result = self.run_script("2.0_ohos_publish.sh", TEST_GRADLE_SIGNAL="1")
        self.assertEqual(143, result.returncode)
        self.assert_restored("2.0_ohos")

    def test_forced_properties_follow_user_overrides(self):
        result = self.run_script(
            "2.1.21_internal_publish.sh", "all", "publishToMavenLocal",
            "-Pkuikly.maven.channel=open", "-Pkuikly.useSource=true", "-Pa2ui.useSource=false",
        )
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(
            ["-Pkuikly.maven.channel=internal", "-Pkuikly.useSource=false", "-Pa2ui.useSource=true"],
            self.arguments()[-3:],
        )

    def test_internal_generic_publish_is_rejected(self):
        result = self.run_script("2.1.21_internal_publish.sh", "all", "publish")
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.root / "gradle.log").exists())

    def test_unknown_module_is_rejected_before_replacement(self):
        result = self.run_script("2.1.21_publish.sh", "core")
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.root / "java.log").exists())

    def test_invalid_channel_is_rejected(self):
        result = self.run_script("2.1.21_publish.sh", KUIKLY_MAVEN_CHANNEL="interal")
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.root / "gradle.log").exists())

    def test_existing_wrapper_backup_is_not_overwritten(self):
        backup = self.root / "gradle" / "wrapper" / "gradle-wrapper.properties.bak"
        backup.parent.mkdir(parents=True)
        backup.write_text("original")
        result = self.run_script("2.0_ohos_publish.sh")
        self.assertNotEqual(0, result.returncode)
        self.assertEqual("original", backup.read_text())
        self.assertFalse((self.root / "java.log").exists())


if __name__ == "__main__":
    unittest.main()
