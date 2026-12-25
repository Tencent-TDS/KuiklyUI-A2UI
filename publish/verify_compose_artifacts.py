import argparse
import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET


GROUPS = {
    "open": ("com.tencent.kuikly-a2ui-open", "com.tencent.kuikly-open"),
    "internal": ("com.tencent.kuikly-a2ui", "com.tencent.kuikly"),
}
NS = {"m": "http://maven.apache.org/POM/4.0.0"}
TARGETS = {"iosarm64": "ios_arm64", "iosx64": "ios_x64", "iossimulatorarm64": "ios_simulator_arm64", "ohosarm64": "ohos_arm64"}
MATRICES = {
    "mainline": {"a2ui-compose", "a2ui-compose-android", "a2ui-compose-iosarm64", "a2ui-compose-iosx64", "a2ui-compose-iossimulatorarm64"},
    "ohos": {"a2ui-compose", "a2ui-compose-ohosarm64"},
}
MODULES = set().union(*MATRICES.values())


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify_repository(repository, channel, version, kuikly_version, modules):
    group, kuikly_group = GROUPS[channel]
    other_group, other_kuikly = GROUPS["internal" if channel == "open" else "open"]
    require(modules and "a2ui-compose" in modules, "The root publication must be included")
    require(len(modules) == len(set(modules)), "Duplicate publication selection")
    require(set(modules) <= MODULES, "Unsupported Compose publication selection")
    if set(modules) & {"a2ui-compose-android", "a2ui-compose-iosarm64", "a2ui-compose-iosx64", "a2ui-compose-iossimulatorarm64"}:
        require("a2ui-compose-ohosarm64" not in modules, "Cannot mix mainline and OHOS publications")
    for expected in (version, kuikly_version):
        require(expected and "${" not in expected and "unspecified" not in expected, "Expected versions must be concrete")
        require("/" not in expected and "\\" not in expected and ".." not in expected, "Invalid version path")

    def coordinate(dependency, source):
        dep_group, name, dep_version = dependency
        require(dep_group and name and dep_version, f"{source}: incomplete dependency coordinate")
        require("${" not in dep_version and dep_version != "unspecified", f"{source}: unresolved dependency version")
        require(dep_group not in (other_group, other_kuikly), f"{source}: cross-channel dependency {dep_group}:{name}")
        require(name != "demo" and not name.startswith("a2ui-render-"), f"{source}: renderer must not depend on {name}")
        if dep_group == group:
            require(name == "a2ui" or name.startswith("a2ui-"), f"{source}: unexpected A2UI dependency {name}")
            require(dep_version == version, f"{source}: A2UI version mismatch for {name}")
        if dep_group == kuikly_group:
            require(dep_version == kuikly_version, f"{source}: Kuikly version mismatch for {name}")
        if name == "a2ui" or name.startswith("a2ui-"):
            require(dep_group == group, f"{source}: incorrect A2UI group")
        if name == "compose" or name.startswith("compose-"):
            require(dep_group == kuikly_group, f"{source}: incorrect Compose group")

    def required_dependencies(dependencies, source, module):
        suffix = module[len("a2ui-compose"):]
        for dependency in dependencies:
            coordinate(dependency, source)
        require(any(g == group and m in ("a2ui", "a2ui" + suffix) for g, m, _ in dependencies), f"{source}: missing A2UI API dependency")
        require(any(g == kuikly_group and m in ("compose", "compose" + suffix) for g, m, _ in dependencies), f"{source}: missing Compose API dependency")

    reports = []
    for module in modules:
        require(module == "a2ui-compose" or module.startswith("a2ui-compose-"), f"Invalid module {module}")
        require("/" not in module and "\\" not in module and ".." not in module, "Invalid module path")
        directory = Path(repository) / group.replace(".", "/") / module / version
        pom_path = directory / f"{module}-{version}.pom"
        metadata_path = directory / f"{module}-{version}.module"
        require(pom_path.is_file() and metadata_path.is_file(), f"{module}: missing POM or Gradle metadata")
        pom = ET.parse(pom_path).getroot()
        identity = tuple(pom.findtext("m:" + key, namespaces=NS) for key in ("groupId", "artifactId", "version"))
        require(identity == (group, module, version), f"{module}: POM publication identity mismatch")
        dependencies = [tuple(dep.findtext("m:" + key, namespaces=NS) for key in ("groupId", "artifactId", "version")) for dep in pom.findall("m:dependencies/m:dependency", NS)]
        required_dependencies(dependencies, str(pom_path), module)
        for dependency in pom.findall("m:dependencyManagement/m:dependencies/m:dependency", NS):
            coordinate(tuple(dependency.findtext("m:" + key, namespaces=NS) for key in ("groupId", "artifactId", "version")), str(pom_path))
        metadata = json.loads(metadata_path.read_text())
        require(metadata.get("formatVersion") == "1.1", f"{module}: unsupported Gradle metadata format")
        component = metadata.get("component", {})
        require(component.get("group") == group and component.get("version") == version, f"{module}: metadata publication identity mismatch")
        owner = "a2ui-compose" if component.get("url") else module
        require(component.get("module") == owner, f"{module}: metadata publication owner mismatch")
        if component.get("url"):
            target = (directory / component["url"]).resolve()
            root = Path(repository).resolve() / group.replace(".", "/") / "a2ui-compose" / version
            require(target == root / f"a2ui-compose-{version}.module" and target.is_file(), f"{module}: invalid metadata owner link")
        variants = metadata.get("variants", [])
        require(variants, f"{module}: no published variants")
        library_variants = 0
        for variant in variants:
            source = f"{module}:{variant.get('name')}"
            redirect = variant.get("available-at")
            if redirect:
                require(redirect.get("group") == group and redirect.get("version") == version, f"{source}: cross-channel or wrong-version redirect")
                target_module = redirect.get("module", "")
                require(target_module in MODULES - {"a2ui-compose"}, f"{source}: invalid platform redirect")
                url = redirect.get("url", "")
                target = Path(repository).resolve() / group.replace(".", "/") / target_module / version / f"{target_module}-{version}.module"
                require(url and (directory / url).resolve() == target, f"{source}: invalid platform redirect link")
            deps = []
            for dependency in variant.get("dependencies", []):
                selector = dependency.get("version", {})
                dep_version = selector.get("strictly") or selector.get("requires")
                if selector.get("strictly") and selector.get("requires"):
                    require(selector["strictly"] == selector["requires"], f"{source}: conflicting dependency versions")
                deps.append((dependency.get("group"), dependency.get("module"), dep_version))
            for dependency in deps:
                coordinate(dependency, source)
            for dependency in variant.get("dependencyConstraints", []):
                selector = dependency.get("version", {})
                coordinate((dependency.get("group"), dependency.get("module"), selector.get("strictly") or selector.get("requires")), source)
            attributes = variant.get("attributes", {})
            if not redirect and attributes.get("org.gradle.category") == "library":
                usage = attributes.get("org.gradle.usage")
                if usage != "kotlin-multiplatformresources" and not (module != "a2ui-compose" and usage == "kotlin-metadata"):
                    library_variants += 1
                required_dependencies(deps, source, module)
                if module.endswith("-android"):
                    require(attributes.get("org.jetbrains.kotlin.platform.type") == "androidJvm", f"{source}: wrong Android platform")
                target = TARGETS.get(module.removeprefix("a2ui-compose-"))
                if target:
                    require(attributes.get("org.jetbrains.kotlin.platform.type") == "native" and attributes.get("org.jetbrains.kotlin.native.target") == target, f"{source}: wrong native platform")
                if module == "a2ui-compose":
                    require(attributes.get("org.jetbrains.kotlin.platform.type") == "common", f"{source}: wrong metadata platform")
                extension = ".zip" if usage == "kotlin-multiplatformresources" else ".jar" if usage == "kotlin-metadata" else ".aar" if module.endswith("-android") else ".klib" if target else ".jar"
                files = variant.get("files", [])
                require(files, f"{source}: missing library artifact")
                require(all(file.get("url", "").endswith(extension) for file in files), f"{source}: wrong library artifact type; expected {extension}")
            for file in variant.get("files", []):
                url = file.get("url", "")
                require(url and "/" not in url and "\\" not in url and ".." not in url, f"{source}: invalid artifact URL")
                artifact = directory / url
                require(artifact.is_file(), f"{source}: missing published file {url}")
                require(artifact.stat().st_size == file.get("size"), f"{source}: published file size mismatch")
                for algorithm in ("sha256", "sha512", "sha1", "md5"):
                    if algorithm in file:
                        digest = hashlib.new(algorithm, artifact.read_bytes()).hexdigest()
                        require(digest == file[algorithm], f"{source}: {algorithm} mismatch for {url}")
        require(library_variants, f"{module}: missing local library variant")
        reports.append(module)
    return reports


def main():
    parser = argparse.ArgumentParser(description="Verify actual Compose POM and Gradle metadata in a local Maven repository")
    parser.add_argument("--repository", type=Path, required=True)
    parser.add_argument("--channel", choices=GROUPS, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--kuikly-version", required=True)
    parser.add_argument("--modules", nargs="+", required=True)
    parser.add_argument("--matrix", choices=MATRICES, help="Require the complete mainline or OHOS publication matrix")
    args = parser.parse_args()
    try:
        if args.matrix:
            require(set(args.modules) == MATRICES[args.matrix], f"Incomplete {args.matrix} publication matrix")
        reports = verify_repository(args.repository, args.channel, args.version, args.kuikly_version, args.modules)
    except (ValueError, OSError, ET.ParseError) as error:
        parser.exit(1, f"Artifact verification failed: {error}\n")
    print(f"Verified {len(reports)} Compose publications: {', '.join(reports)}")


if __name__ == "__main__":
    main()
