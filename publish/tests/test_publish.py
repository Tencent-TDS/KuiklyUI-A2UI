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
                self.assertIn(":a2ui-compose:publishToMavenLocal", self.arguments())
                self.assertIn(":a2ui-render-android:publishToMavenLocal", self.arguments())
                self.assertIn("-Pkuikly.maven.channel=open", self.arguments())
                self.assert_restored(variant)

    def test_internal_default_targets_configured_maven_repository(self):
        for variant in ("2.1.21", "2.0_ohos"):
            with self.subTest(variant=variant):
                result = self.run_script(f"{variant}_internal_publish.sh")
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertIn(":a2ui:publishAllPublicationsToMavenRepository", self.arguments())
                self.assertIn(":a2ui-compose:publishAllPublicationsToMavenRepository", self.arguments())
                self.assertIn(":a2ui-render-android:publishAllPublicationsToMavenRepository", self.arguments())
                self.assertIn("-Pkuikly.maven.channel=internal", self.arguments())
                self.assert_restored(variant)

    def test_compose_can_be_published_independently_in_both_channels(self):
        for variant in ("2.1.21", "2.0_ohos"):
            for channel in ("open", "internal"):
                with self.subTest(variant=variant, channel=channel):
                    suffix = "_internal_publish.sh" if channel == "internal" else "_publish.sh"
                    result = self.run_script(variant + suffix, "a2ui-compose", "publishToMavenLocal")
                    self.assertEqual(0, result.returncode, result.stderr)
                    self.assertIn(":a2ui-compose:publishToMavenLocal", self.arguments())
                    self.assertNotIn(":a2ui:publishToMavenLocal", self.arguments())
                    self.assertNotIn(":a2ui-render-android:publishToMavenLocal", self.arguments())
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


class OhosRepositoryScriptsTest(unittest.TestCase):
    REPOSITORIES = (
        "https://mirrors.tencent.com/repository/maven/tencentvideo",
        "https://mirrors.tencent.com/repository/maven/tmm-snapshot",
    )
    VARIANTS = (
        ("add_ohos_dependency_repositories.sh", "allprojects"),
        ("add_ohos_plugin_repositories.sh", "pluginManagement"),
    )

    def setUp(self):
        directory = PROJECT / "build" / "verification"
        directory.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(dir=directory)
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)

    def run_script(self, script, fixture):
        return subprocess.run(
            ["sh", str(PROJECT / "publish" / script), str(fixture)],
            cwd=self.root, capture_output=True, text=True, timeout=15,
        )

    def fixture(self, block, repositories=""):
        fixture = self.root / "repositories with spaces.gradle.kts"
        fixture.write_text(
            'val unrelated = "leave { this } alone"\n'
            f"{block} {{\n"
            "    repositories {\n"
            "        // Ignore a brace } in this comment\n"
            '        maven { url = uri("https://example.test/{other") }\n'
            f"{repositories}"
            "        mavenCentral()\n"
            "    }\n"
            "}\n"
            "buildscript {\n"
            "    repositories { mavenLocal() }\n"
            "}\n"
        )
        return fixture

    def test_adds_only_toolchain_repositories_without_channel_branch(self):
        for script, block in self.VARIANTS:
            with self.subTest(script=script):
                fixture = self.fixture(block)
                result = self.run_script(script, fixture)
                self.assertEqual(0, result.returncode, result.stderr)
                content = fixture.read_text()
                for url in self.REPOSITORIES:
                    self.assertEqual(1, content.count(f'uri("{url}")'))
                    self.assertLess(content.index(url), content.index("buildscript {"))
                self.assertNotIn("MavenChannel", content)
                self.assertNotIn("/maven/kuikly", content)
                self.assertIn('val unrelated = "leave { this } alone"', content)
                self.assertTrue(content.endswith("buildscript {\n    repositories { mavenLocal() }\n}\n"))
                first_run = fixture.read_bytes()
                result = self.run_script(script, fixture)
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertEqual(first_run, fixture.read_bytes())
                self.assertEqual([fixture], list(self.root.iterdir()))

    def test_existing_repository_is_not_duplicated(self):
        for script, block in self.VARIANTS:
            for suffix in ("", "/"):
                with self.subTest(script=script, suffix=suffix):
                    existing = f'        maven {{ url = uri("{self.REPOSITORIES[0]}{suffix}") }}\n'
                    fixture = self.fixture(block, existing)
                    result = self.run_script(script, fixture)
                    self.assertEqual(0, result.returncode, result.stderr)
                    content = fixture.read_text()
                    self.assertEqual(1, content.count(self.REPOSITORIES[0]))
                    self.assertEqual(1, content.count(self.REPOSITORIES[1]))
                    self.assertIn(existing, content)

    def test_comments_and_other_blocks_do_not_count_as_repositories(self):
        for script, block in self.VARIANTS:
            with self.subTest(script=script):
                fixture = self.fixture(
                    block,
                    f'        // maven {{ url = uri("{self.REPOSITORIES[0]}") }}\n'
                    f'        mavenCentral() // maven {{ url = uri("{self.REPOSITORIES[1]}") }}\n',
                )
                with fixture.open("a") as output:
                    output.write(f'other {{ repositories {{ maven {{ url = uri("{self.REPOSITORIES[1]}") }} }} }}\n')
                result = self.run_script(script, fixture)
                self.assertEqual(0, result.returncode, result.stderr)
                content = fixture.read_text()
                selected = content.split("buildscript {", 1)[0]
                self.assertIn(f'        maven {{\n            url = uri("{self.REPOSITORIES[0]}")', selected)
                self.assertIn(f'        maven {{\n            url = uri("{self.REPOSITORIES[1]}")', selected)

    def test_missing_or_incomplete_block_preserves_original_and_cleans_temporary(self):
        for script, block in self.VARIANTS:
            for content in (
                "repositories { mavenCentral() }\n",
                f"{block} {{\n    repositories {{\n        mavenCentral()\n",
            ):
                with self.subTest(script=script, content=content):
                    fixture = self.root / "invalid.gradle.kts"
                    fixture.write_text(content)
                    result = self.run_script(script, fixture)
                    self.assertNotEqual(0, result.returncode)
                    self.assertIn("Cannot find a complete", result.stderr)
                    self.assertEqual(content, fixture.read_text())
                    self.assertEqual([fixture], list(self.root.iterdir()))

    def test_missing_file_fails_without_creating_files(self):
        for script, _ in self.VARIANTS:
            with self.subTest(script=script):
                result = self.run_script(script, self.root / "missing.gradle.kts")
                self.assertNotEqual(0, result.returncode)
                self.assertIn("File not found", result.stderr)
                self.assertEqual([], list(self.root.iterdir()))


if __name__ == "__main__":
    unittest.main()
