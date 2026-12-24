#!/usr/bin/env python3
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "androidAppForKuiklyPage/src/main/assets"
DIRECTORIES = ("a2ui_components", "a2ui_custom_components", "a2ui_custom_functions")


def asset_bytes(directory):
    return {asset.relative_to(directory).as_posix(): asset.read_bytes()
            for asset in directory.rglob("*") if asset.is_file()}


def check_synced_icons(source=SOURCE / "a2ui_icons", targets=None):
    originals = asset_bytes(source)
    if not originals:
        raise ValueError(f"Missing canonical icon assets: {source}")
    if targets is None:
        targets = [ROOT / f"androidAppFor{kind}/src/main/assets/a2ui_icons"
                   for kind in ("ComposePage", "NativePage")]
        targets += [ROOT / f"iosAppFor{kind}/Resources/a2ui_icons"
                    for kind in ("ComposePage", "KuiklyPage", "NativePage")]
        targets += [ROOT / f"ohosAppFor{kind}/entry/src/main/resources/resfile/a2ui_icons"
                    for kind in ("KuiklyPage", "NativePage")]
    for target in targets:
        if originals != asset_bytes(target):
            raise ValueError(f"Missing, extra or changed synchronized icons: {target}")
    return len(originals)


def check_formal_assets(source_only=False):
    originals = {asset.relative_to(SOURCE).as_posix(): asset.read_bytes()
                 for directory in DIRECTORIES for asset in (SOURCE / directory).rglob("*.json")}
    if len(originals) != 110:
        raise ValueError(f"Expected 110 formal source assets, found {len(originals)}")
    for relative, raw in originals.items():
        document = json.loads(raw)
        for index, message in enumerate(document["messages"]):
            if message.get("version") != "1.0":
                raise ValueError(f"Non-1.0 message: {relative}, {index}")
            if "createSurface" in message and not message["createSurface"].get("catalogId"):
                raise ValueError(f"Missing catalogId: {relative}")
        for key in ("name", "description"):
            if "0.9" in document.get(key, "") or "v0_9" in document.get(key, ""):
                raise ValueError(f"Legacy demo wording: {relative}, {key}")
    if not asset_bytes(SOURCE / "a2ui_icons"):
        raise ValueError(f"Missing canonical icon assets: {SOURCE / 'a2ui_icons'}")
    if source_only:
        print(f"{len(originals)} formal source assets: explicit 1.0, catalogId present, no legacy labels; canonical icons present")
        return
    targets = [ROOT / f"androidAppFor{kind}/src/main/assets" for kind in ("ComposePage", "NativePage")]
    targets += [ROOT / f"iosAppFor{kind}/Resources" for kind in ("ComposePage", "KuiklyPage", "NativePage")]
    targets += [ROOT / f"ohosAppFor{kind}/entry/src/main/resources/rawfile" for kind in ("KuiklyPage", "NativePage")]
    for target in targets:
        copies = {asset.relative_to(target).as_posix(): asset.read_bytes()
                  for directory in DIRECTORIES for asset in (target / directory).rglob("*.json")}
        if originals != copies:
            raise ValueError(f"Missing, extra or stale formal asset copy: {target}")
    for platform in ("android", "ios", "ohos"):
        base = ROOT / f"{platform}AppForBothPages"
        directory = base / ("src/main/assets" if platform == "android" else "Resources" if platform == "ios" else "entry/src/main/resources/rawfile")
        for folder in DIRECTORIES:
            for asset in (directory / folder).rglob("*.json"):
                relative = asset.relative_to(directory).as_posix()
                if relative not in originals or originals[relative] != asset.read_bytes():
                    raise ValueError(f"Stale BothPages asset: {asset}")
    icon_count = check_synced_icons()
    print(f"{len(originals)} formal assets: explicit 1.0, catalogId present, no legacy labels; all {len(targets)} consumer copies and {icon_count} icons byte-identical")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-only", action="store_true")
    check_formal_assets(source_only=parser.parse_args().source_only)
