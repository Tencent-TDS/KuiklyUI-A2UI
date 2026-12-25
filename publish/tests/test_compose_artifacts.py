import importlib.util
import json
from pathlib import Path
import tempfile
import unittest


PROJECT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location("compose_artifacts", PROJECT / "publish" / "verify_compose_artifacts.py")
VERIFIER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFIER)


class ComposeArtifactsTest(unittest.TestCase):
    def setUp(self):
        directory = PROJECT / "build" / "verification"
        directory.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(dir=directory)
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.version = "1.0.0-2.1.21"
        self.kuikly = "2.30.0-2.1.21"

    def publish(self, channel="open", module="a2ui-compose", mutate=None):
        group, kuikly = VERIFIER.GROUPS[channel]
        directory = self.root / group.replace(".", "/") / module / self.version
        directory.mkdir(parents=True, exist_ok=True)
        suffix = module.removeprefix("a2ui-compose-")
        extension = "aar" if suffix == "android" else "klib" if suffix in VERIFIER.TARGETS else "jar"
        artifact = directory / f"{module}-{self.version}.{extension}"
        artifact.write_text("artifact")
        deps = [(group, "a2ui", self.version), (kuikly, "compose", self.kuikly)]
        pom = f'<project xmlns="http://maven.apache.org/POM/4.0.0"><groupId>{group}</groupId><artifactId>{module}</artifactId><version>{self.version}</version><dependencies>'
        pom += "".join(f"<dependency><groupId>{g}</groupId><artifactId>{m}</artifactId><version>{v}</version></dependency>" for g, m, v in deps)
        pom += "</dependencies></project>"
        attributes = {"org.gradle.category": "library", "org.jetbrains.kotlin.platform.type": "androidJvm" if suffix == "android" else "native" if suffix in VERIFIER.TARGETS else "common"}
        if suffix in VERIFIER.TARGETS:
            attributes["org.jetbrains.kotlin.native.target"] = VERIFIER.TARGETS[suffix]
        metadata = {
            "formatVersion": "1.1", "component": {"group": group, "module": module, "version": self.version},
            "variants": [{"name": "api", "attributes": attributes,
                "dependencies": [{"group": g, "module": m, "version": {"requires": v}} for g, m, v in deps],
                "files": [{"url": artifact.name, "size": artifact.stat().st_size}]}],
        }
        if mutate:
            pom, metadata = mutate(pom, metadata)
        (directory / f"{module}-{self.version}.pom").write_text(pom)
        (directory / f"{module}-{self.version}.module").write_text(json.dumps(metadata))
        return directory

    def verify(self, channel="open", modules=None):
        return VERIFIER.verify_repository(self.root, channel, self.version, self.kuikly, modules or ["a2ui-compose"])

    def test_actual_coordinates_in_both_channels(self):
        for channel in VERIFIER.GROUPS:
            with self.subTest(channel=channel):
                self.publish(channel)
                self.publish(channel, "a2ui-compose-android")
                self.assertEqual(["a2ui-compose", "a2ui-compose-android"], self.verify(channel, ["a2ui-compose", "a2ui-compose-android"]))

    def test_pom_rejects_cross_channel_version_and_missing_dependencies(self):
        mutations = [
            lambda p, m: (p.replace("com.tencent.kuikly-open", "com.tencent.kuikly"), m),
            lambda p, m: (p.replace(self.kuikly, "2.29.0-2.1.21"), m),
            lambda p, m: (p.replace(f"<version>{self.kuikly}</version>", "<version>${version}</version>"), m),
            lambda p, m: (p.replace("<artifactId>compose</artifactId>", "<artifactId>missing</artifactId>"), m),
            lambda p, m: (p.replace("<artifactId>a2ui-compose</artifactId>", "<artifactId>wrong</artifactId>"), m),
        ]
        for mutation in mutations:
            with self.subTest(mutation=mutation):
                self.publish(mutate=mutation)
                with self.assertRaises(ValueError): self.verify()

    def test_metadata_rejects_wrong_group_version_and_omitted_dependency(self):
        def mutate(field, value):
            def apply(pom, metadata):
                metadata["variants"][0]["dependencies"][0][field] = value
                return pom, metadata
            return apply
        for field, value in [("group", "com.tencent.kuikly-a2ui"), ("version", {"requires": "wrong"}), ("version", {})]:
            with self.subTest(field=field, value=value):
                self.publish(mutate=mutate(field, value))
                with self.assertRaises(ValueError): self.verify()

    def test_metadata_redirect_must_keep_channel_and_version(self):
        def mutation(pom, metadata):
            metadata["variants"].append({"name": "platform", "available-at": {"group": "com.tencent.kuikly-a2ui", "module": "a2ui-compose-iosarm64", "version": self.version}})
            return pom, metadata
        self.publish(mutate=mutation)
        with self.assertRaises(ValueError): self.verify()

    def test_platform_owner_link_is_checked_not_assumed(self):
        self.publish()
        def mutation(pom, metadata):
            metadata["component"]["module"] = "a2ui-compose"
            metadata["component"]["url"] = f"../../a2ui-compose/{self.version}/a2ui-compose-{self.version}.module"
            return pom, metadata
        directory = self.publish(module="a2ui-compose-android", mutate=mutation)
        self.verify(modules=["a2ui-compose", "a2ui-compose-android"])
        path = directory / f"a2ui-compose-android-{self.version}.module"
        metadata = json.loads(path.read_text())
        metadata["component"]["url"] = "../../other.module"
        path.write_text(json.dumps(metadata))
        with self.assertRaises(ValueError): self.verify(modules=["a2ui-compose", "a2ui-compose-android"])

    def test_files_size_and_android_platform_are_strict(self):
        for field in ("size", "platform", "url"):
            with self.subTest(field=field):
                self.publish()
                def mutation(pom, metadata):
                    variant = metadata["variants"][0]
                    if field == "size": variant["files"][0]["size"] = 999
                    if field == "platform": variant["attributes"]["org.jetbrains.kotlin.platform.type"] = "native"
                    if field == "url": variant["files"][0]["url"] = "../../outside.jar"
                    return pom, metadata
                self.publish(module="a2ui-compose-android", mutate=mutation)
                with self.assertRaises(ValueError): self.verify(modules=["a2ui-compose", "a2ui-compose-android"])

    def test_matching_size_with_bad_hash_is_rejected(self):
        def mutation(pom, metadata):
            metadata["variants"][0]["files"][0]["sha256"] = "invalid"
            return pom, metadata
        self.publish(mutate=mutation)
        with self.assertRaises(ValueError): self.verify()

    def test_self_dependency_does_not_replace_a2ui_api(self):
        def mutation(pom, metadata):
            return pom.replace("<artifactId>a2ui</artifactId>", "<artifactId>a2ui-compose</artifactId>"), metadata
        self.publish(mutate=mutation)
        with self.assertRaises(ValueError): self.verify()

    def test_native_resources_and_metadata_do_not_replace_api_klib(self):
        self.publish()
        module = "a2ui-compose-iossimulatorarm64"
        directory = self.publish(module=module)
        metadata_path = directory / f"{module}-{self.version}.module"
        metadata = json.loads(metadata_path.read_text())
        api = metadata["variants"][0]
        api["attributes"]["org.gradle.usage"] = "kotlin-api"
        for usage, extension in (("kotlin-multiplatformresources", ".zip"), ("kotlin-metadata", ".jar")):
            artifact = directory / f"{usage}{extension}"
            artifact.write_text("artifact")
            variant = json.loads(json.dumps(api))
            variant["name"] = usage
            variant["attributes"]["org.gradle.usage"] = usage
            variant["files"] = [{"url": artifact.name, "size": artifact.stat().st_size}]
            metadata["variants"].append(variant)
        metadata_path.write_text(json.dumps(metadata))
        modules = ["a2ui-compose", module]
        self.assertEqual(modules, self.verify(modules=modules))
        metadata["variants"].pop(0)
        metadata_path.write_text(json.dumps(metadata))
        with self.assertRaisesRegex(ValueError, "missing local library variant"):
            self.verify(modules=modules)

    def test_every_supported_native_target_in_both_channels(self):
        for channel in VERIFIER.GROUPS:
            for suffix in VERIFIER.TARGETS:
                with self.subTest(channel=channel, target=suffix):
                    self.publish(channel)
                    self.publish(channel, f"a2ui-compose-{suffix}")
                    modules = ["a2ui-compose", f"a2ui-compose-{suffix}"]
                    self.assertEqual(modules, self.verify(channel, modules))
                    def invalid_target(pom, metadata):
                        metadata["variants"][0]["attributes"]["org.jetbrains.kotlin.native.target"] = "invalid"
                        return pom, metadata
                    self.publish(channel, f"a2ui-compose-{suffix}", invalid_target)
                    with self.assertRaises(ValueError): self.verify(channel, modules)

    def test_missing_or_wrong_library_type_is_rejected(self):
        for module in VERIFIER.MODULES:
            for failure in ("empty", "extension"):
                with self.subTest(module=module, failure=failure):
                    self.publish()
                    def mutation(pom, metadata):
                        variant = metadata["variants"][0]
                        if failure == "empty":
                            variant.pop("files")
                        else:
                            entry = variant["files"][0]
                            entry["url"] = "wrong.txt"
                            group = VERIFIER.GROUPS["open"][0]
                            directory = self.root / group.replace(".", "/") / module / self.version
                            (directory / "wrong.txt").write_text("artifact")
                        return pom, metadata
                    self.publish(module=module, mutate=mutation)
                    with self.assertRaises(ValueError): self.verify(modules=list(dict.fromkeys(["a2ui-compose", module])))

    def test_complete_matrix_cli_rejects_partial_publications(self):
        import subprocess
        import sys
        for matrix, modules in VERIFIER.MATRICES.items():
            with self.subTest(matrix=matrix):
                for module in modules: self.publish(module=module)
                args = [sys.executable, str(Path(__file__).resolve().parents[1] / "verify_compose_artifacts.py"),
                    "--repository", str(self.root), "--channel", "open", "--version", self.version,
                    "--kuikly-version", self.kuikly, "--matrix", matrix, "--modules"]
                result = subprocess.run(args + sorted(modules), capture_output=True, text=True)
                self.assertEqual(0, result.returncode, result.stderr)
                partial = subprocess.run(args + ["a2ui-compose"], capture_output=True, text=True)
                self.assertNotEqual(0, partial.returncode)
                self.assertIn("Incomplete", partial.stderr)

    def test_missing_metadata_root_or_unknown_module_fail_closed(self):
        self.publish()
        for modules in (["a2ui-compose-iosarm64"], ["a2ui-compose", "unknown"], ["a2ui-compose", "a2ui-compose-js"],
                        ["a2ui-compose", "a2ui-compose-android", "a2ui-compose-ohosarm64"], ["a2ui-compose", "a2ui-compose-iosarm64"]):
            with self.subTest(modules=modules):
                with self.assertRaises(ValueError): self.verify(modules=modules)


if __name__ == "__main__":
    unittest.main()
