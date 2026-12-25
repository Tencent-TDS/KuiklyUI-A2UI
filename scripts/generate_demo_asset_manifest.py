#!/usr/bin/env python3
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "androidAppForTest/src/main/assets"
OUTPUT = ROOT / "ohosAppForTest/entry/src/main/resources/rawfile/a2ui_manifest.json"
VERSIONS = {"v1_0": {"1.0"}}


FORMAL_SOURCE = ROOT / "androidAppForKuiklyPage/src/main/assets"
FORMAL_DIRECTORIES = ("a2ui_components", "a2ui_custom_components", "a2ui_custom_functions")
FORMAL_OUTPUTS = [ROOT / f"ohosAppFor{host}/entry/src/main/resources/rawfile/a2ui_manifest.json"
                  for host in ("KuiklyPage", "NativePage")]


def build_manifest(source=SOURCE, versions=None):
    directories = {}
    files = {}
    for version, allowed in (VERSIONS if versions is None else versions).items():
        base = source / version
        if not base.is_dir():
            raise ValueError(f"Missing version directory: {base}")
        for directory in sorted([base, *(p for p in base.rglob("*") if p.is_dir())]):
            if "theme_config" in directory.relative_to(base).parts:
                continue
            key = directory.relative_to(source).as_posix()
            directories[key] = sorted(p.name for p in directory.iterdir() if p.is_dir() and p.name != "theme_config")
            files[key] = sorted(p.name for p in directory.glob("*.json") if p.is_file())
            for name in files[key]:
                asset = directory / name
                document = json.loads(asset.read_text(encoding="utf-8"))
                messages = document if isinstance(document, list) else document.get("messages")
                if not isinstance(messages, list) or not messages:
                    raise ValueError(f"Missing messages: {asset}")
                for index, message in enumerate(messages):
                    if not isinstance(message, dict) or message.get("version") not in allowed:
                        raise ValueError(f"Version mismatch or missing version: {asset}, message {index}")
    return {"directories": directories, "files": files}


def check_synced_assets(source=SOURCE, targets=None):
    targets = targets if targets is not None else [ROOT / "iosAppForTest/Resources", OUTPUT.parent]
    for version in VERSIONS:
        originals = {asset.relative_to(source).as_posix(): asset.read_bytes()
                     for asset in (source / version).rglob("*.json")
                     if "theme_config" not in asset.relative_to(source).parts}
        for target in targets:
            copies = {asset.relative_to(target).as_posix(): asset.read_bytes()
                      for asset in (target / version).rglob("*.json")
                      if "theme_config" not in asset.relative_to(target).parts}
            if originals != copies:
                raise ValueError(f"Missing, extra or changed synchronized assets: {target / version}")


def check_synced_themes(source=FORMAL_SOURCE / "v1_0/theme_config", targets=None):
    if targets is None:
        targets = [ROOT / f"androidAppFor{app}/src/main/assets/v1_0/theme_config"
                   for app in ("ComposePage", "NativePage", "BothPages", "Agent", "Test")]
        targets += [ROOT / f"iosAppFor{app}/Resources/v1_0/theme_config"
                    for app in ("ComposePage", "KuiklyPage", "NativePage", "BothPages", "Test")]
        targets += [ROOT / f"ohosAppFor{app}/entry/src/main/resources/rawfile/v1_0/theme_config"
                    for app in ("KuiklyPage", "NativePage", "BothPages", "Test")]
    originals = {asset.name: asset.read_bytes() for asset in source.glob("*.json")}
    if not originals:
        raise ValueError(f"Missing canonical theme assets: {source}")
    for target in targets:
        copies = {asset.name: asset.read_bytes() for asset in target.glob("*.json")
                  if asset.name != "default.json"}
        if originals != copies:
            raise ValueError(f"Missing, extra or changed synchronized themes: {target}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--check-sync", action="store_true")
    args = parser.parse_args()
    products = [(OUTPUT, build_manifest())]
    formal = build_manifest(FORMAL_SOURCE, {directory: {"1.0"} for directory in FORMAL_DIRECTORIES})
    products.extend((output, formal) for output in FORMAL_OUTPUTS)
    for output, manifest in products:
        text = json.dumps(manifest, ensure_ascii=False, indent=2) + "\n"
        if args.check or args.check_sync:
            if not output.is_file() or output.read_text(encoding="utf-8") != text:
                raise SystemExit(f"Demo asset manifest is stale: {output}; run scripts/generate_demo_asset_manifest.py")
        else:
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_text(text, encoding="utf-8")
    if args.check_sync:
        check_synced_assets()
        check_synced_themes()
        print("Versioned Android/iOS/OHOS JSON assets and canonical theme copies are byte-identical")
    print("Versioned demo asset manifest is up to date")


if __name__ == "__main__":
    main()
