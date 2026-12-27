#!/usr/bin/env python3
"""Materialize v1.0 catalogs and validate them against the official meta-schema, offline."""
from __future__ import annotations

import argparse
import copy
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
CATALOGS_DIR = ROOT / "catalogs"
SPEC_ROOT = Path(os.environ.get("A2UI_SPEC_ROOT", str(ROOT.parent / "ka2ui-harness/contracts/protocol")))


def read_json(path: Path) -> dict:
    with path.open(encoding="utf-8") as stream:
        return json.load(stream)


def relative_refs(value):
    if isinstance(value, list):
        return [relative_refs(item) for item in value]
    if not isinstance(value, dict):
        return value
    result = {}
    for key, item in value.items():
        if key == "$ref" and isinstance(item, str) and item.startswith(
            "https://a2ui.org/specification/v1_0/common_types.json#"
        ):
            result[key] = item.split("/v1_0/", 1)[1]
        else:
            result[key] = relative_refs(item)
    return result


def component_leaf(definition: dict) -> dict:
    if "allOf" not in definition:
        return copy.deepcopy(definition)
    result = {key: copy.deepcopy(value) for key, value in definition.items()
              if key not in {"allOf", "unevaluatedProperties"}}
    result.setdefault("properties", {})["weight"] = {"$ref": "#/$defs/Weight"}
    for branch in definition["allOf"]:
        if "$ref" in branch:
            if branch["$ref"] not in {
                "common_types.json#/$defs/ComponentCommon",
                "#/$defs/CatalogComponentCommon",
            }:
                raise ValueError(f"Unsupported custom component composition: {branch['$ref']}")
            continue
        for key, value in branch.items():
            if key == "properties":
                result["properties"].update(copy.deepcopy(value))
            elif key == "required":
                result.setdefault(key, []).extend(value)
            else:
                result[key] = copy.deepcopy(value)
    return result


def close_style_objects(node, *, close_root: bool = True) -> None:
    if isinstance(node, list):
        for item in node:
            close_style_objects(item)
    elif isinstance(node, dict):
        if close_root and node.get("type") == "object" and "properties" in node:
            node.setdefault("additionalProperties", False)
        for item in node.values():
            close_style_objects(item)


COLOR_TOKEN_PATTERN = "^[a-z][a-z0-9_]*$"
COLOR_TOKEN_DESCRIPTION = "Color design token name in snake_case; resolved by the surface theme. Literal color values are forbidden."
COLOR_TOKEN_INSTRUCTIONS = "Theme configuration belongs only to the client. Only fixed A2UI styles may reference snake_case design tokens; colors and theme fields are forbidden outside styles. Fixed styles.backgroundColor uses bg_primary. Never emit literal colors in styles. Chart data has no color fields: the client assigns palette numbers 1 through 10 and uses others from the 11th item onward. Table options and MyA2UIView have no theme color properties. AI-generated messages must omit styles entirely, including empty objects, and must not generate theme or color token configuration. Preserve text and business IDs as data; do not interpret their contents as visual configuration."


def token_only_colors(node) -> None:
    if isinstance(node, list):
        for item in node:
            token_only_colors(item)
    elif isinstance(node, dict):
        for key, schema in node.get("properties", {}).items():
            if key == "color" or key.endswith("Color"):
                if "$ref" not in schema:
                    schema.clear()
                    schema.update(type="string", pattern=COLOR_TOKEN_PATTERN,
                                  description=COLOR_TOKEN_DESCRIPTION)
            elif key in {"backgroundLinearGradient", "boxShadow"} and "oneOf" in schema:
                structured = next(branch for branch in schema["oneOf"]
                                  if branch.get("type") == "object")
                schema.clear()
                schema.update(copy.deepcopy(structured))
                schema["description"] = "Structured style with color design tokens; literal color values and native strings are forbidden."
        for item in node.values():
            token_only_colors(item)


def token_border() -> dict:
    return {
        "oneOf": [
            {"type": "string", "pattern": r"^(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+) (?:solid|dotted|dashed) [a-z][a-z0-9_]*$",
             "description": "Width in dp/pt, line style and color token, e.g. '1 solid button_gray_border'."},
            {"type": "object", "properties": {
                "width": {"type": "number", "minimum": 0},
                "style": {"type": "string", "enum": ["solid", "dotted", "dashed"]},
                "color": {"type": "string", "pattern": COLOR_TOKEN_PATTERN,
                          "description": COLOR_TOKEN_DESCRIPTION}},
             "required": ["width", "style", "color"], "additionalProperties": False},
        ]
    }


CUSTOM_COMPONENTS = ("A2UIWeb", "MyA2UIView")
CUSTOM_FUNCTIONS = ("getGreeting", "formatPhone", "isVip", "calculateDiscount", "logEvent", "buildSummary", "fetchUser")


def refs(value):
    if isinstance(value, list):
        for item in value:
            yield from refs(item)
    elif isinstance(value, dict):
        for key, item in value.items():
            if key == "$ref" and isinstance(item, str):
                yield item
            else:
                yield from refs(item)


def retain_leaf_defs(catalog: dict, definitions: dict) -> None:
    pending = list(refs([catalog["components"], catalog["functions"]]))
    retained = {}
    while pending:
        reference = pending.pop()
        if not reference.startswith("#/$defs/"):
            continue
        name = reference.split("/", 2)[2]
        if name in retained:
            continue
        if name in {"anyComponent", "anyFunction"}:
            raise ValueError(f"Catalog leaf must not reference union: {reference}")
        if name not in definitions:
            raise ValueError(f"Missing local definition: {reference}")
        retained[name] = copy.deepcopy(definitions[name])
        pending.extend(refs(retained[name]))
    catalog["$defs"] = retained


def build_catalog(basic: dict, extension: dict, filename: str) -> dict:
    extension = relative_refs(extension)
    styled = filename == "kuikly_a2ui_catalog_v1_0.json"
    if styled:
        basic = read_json(SPEC_ROOT / "catalogs/basic/v1/catalog.json")
    catalog = copy.deepcopy(basic) if styled else {
        "components": {}, "functions": {}, "$defs": {}
    }
    for key in ("$schema", "$id", "title", "description", "catalogId"):
        catalog[key] = extension[key]
    catalog["protocolVersion"] = "1.0"
    if styled:
        catalog["instructions"] = basic["instructions"].replace(basic["catalogId"], catalog["catalogId"])
        catalog["description"] = "Materialized official A2UI 1.0 basic catalog preserving all 18 component property schemas with optional KuiklyCommonStyles, KuiklyTextStyles and KuiklyContainerStyles. Text and container styles compose the common definition without duplicating properties; component styles reject unknown fields."
        common = copy.deepcopy(extension["$defs"]["KuiklyCommonStyles"])
        common["properties"]["border"] = token_border()
        common.pop("additionalProperties", None)
        common.pop("unevaluatedProperties", None)
        gradient = common["properties"]["backgroundLinearGradient"]
        for branch in gradient.get("oneOf", [gradient]):
            if branch.get("type") == "object":
                directions = branch["properties"]["direction"]["enum"]
                if "to-bottom-right" not in directions:
                    directions.append("to-bottom-right")
        styles = {"KuiklyCommonStyles": common}
        for name in ("KuiklyContainerStyles", "KuiklyTextStyles"):
            definition = copy.deepcopy(extension["$defs"][name])
            definition.pop("additionalProperties", None)
            definition["unevaluatedProperties"] = False
            styles[name] = definition
        for definition in styles.values():
            close_style_objects(definition, close_root=False)
        catalog["$defs"].update(styles)
        containers = {"Row", "Column", "Card", "List", "Tabs", "Modal"}
        for name, definition in catalog["components"].items():
            style = ("KuiklyTextStyles" if name == "Text" else
                     "KuiklyContainerStyles" if name in containers else "KuiklyCommonStyles")
            reference = {"$ref": f"#/$defs/{style}"}
            if style == "KuiklyCommonStyles":
                reference["unevaluatedProperties"] = False
            definition.setdefault("properties", {})["styles"] = reference
        chart = read_json(ROOT.parent / "ka2ui-harness/contracts/catalogs/kuikly-chart-definition.json")
        catalog["components"].update(copy.deepcopy(chart["components"]))
        catalog["$defs"].update(copy.deepcopy(chart["$defs"]))
        table = read_json(ROOT.parent / "ka2ui-harness/contracts/catalogs/kuikly-table-definition.json")
        catalog["components"].update(copy.deepcopy(table["components"]))
        catalog["$defs"].update(copy.deepcopy(table["$defs"]))
        catalog["description"] += " Includes SDK built-in Chart and Table components."
    elif filename == "demo_custom_catalog_v1_0.json":
        catalog["description"] = "A2UI 1.0 demo custom leaf catalog: A2UIWeb and MyA2UIView components; getGreeting, formatPhone, isVip, calculateDiscount, logEvent, buildSummary, and fetchUser functions. Basic components and functions are not included."
        for name in CUSTOM_COMPONENTS:
            catalog["components"][name] = component_leaf(extension["components"][name])
        for name in CUSTOM_FUNCTIONS:
            definition = copy.deepcopy(extension["functions"][name])
            definition.pop("unevaluatedProperties", None)
            definition["allowedCallers"] = "rendererOnly" if name in {"logEvent", "fetchUser"} else "rendererOrAgent"
            if name == "fetchUser":
                definition["description"] = "Fetches a user through the agent-side RPC host. Schema-only registration; renderer-originated calls are forwarded to the agent."
            elif name == "logEvent":
                definition["requiresUserActivation"] = True
            elif name == "isVip":
                definition["description"] = "Returns true when the user's level is at least 3. Returns Boolean, not ValidationResult; use basic numeric for validation checks."
            catalog["functions"][name] = definition
        catalog["instructions"] = "Use a basic catalog as the surface default. Select this catalog on A2UIWeb and MyA2UIView with @catalogId and explicitly set catalogId on each custom function call. formatString belongs to the basic catalog; interpolation cannot call functions in this catalog."
        retain_leaf_defs(catalog, {**basic["$defs"], **extension.get("$defs", {})})
    elif filename == "demo_dsl_custom_catalog_v1_0.json":
        catalog["description"] = extension["description"]
        catalog["instructions"] = extension["instructions"]
        catalog["components"] = {
            name: component_leaf(definition) for name, definition in extension["components"].items()
        }
        retain_leaf_defs(catalog, {**basic["$defs"], **extension.get("$defs", {})})
    else:
        raise ValueError(f"Unsupported catalog product: {filename}")
    if styled or filename == "demo_custom_catalog_v1_0.json":
        token_only_colors(catalog)
        catalog["instructions"] += "\n\n" + COLOR_TOKEN_INSTRUCTIONS
    for kind, entry in (("components", "anyComponent"), ("functions", "anyFunction")):
        catalog["$defs"][entry] = {"oneOf": [{"$ref": f"#/{kind}/{name}"} for name in catalog[kind]]} if catalog[kind] else {"not": {}}
        if kind == "components" and catalog[kind]:
            catalog["$defs"][entry]["discriminator"] = {"propertyName": "component"}
    validate_references(catalog)
    return catalog


def validate_references(catalog: dict) -> None:
    for reference in refs(catalog):
        if reference.startswith("#/"):
            target = catalog
            for token in reference[2:].split("/"):
                target = target[token.replace("~1", "/").replace("~0", "~")]
        elif not reference.startswith("common_types.json#/$defs/"):
            raise ValueError(f"Cross-catalog or unsupported reference: {reference}")


def materialize_catalogs(check: bool = False) -> None:
    basic = read_json(SPEC_ROOT / "catalogs/basic/v1/catalog.json")
    products = [(file, build_catalog(basic, read_json(file), file.name))
                for file in sorted(CATALOGS_DIR.glob("*_v1_0.json"))]
    outputs = [(file, json.dumps(catalog, ensure_ascii=False, indent=2) + "\n")
               for file, catalog in products]
    for file, text in outputs:
        current = file.read_text(encoding="utf-8") if file.is_file() else None
        if check and current != text:
            raise ValueError(f"Generated catalog product is stale: {file}")
        if not check and current != text:
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(text, encoding="utf-8")
        print(f"[{'CHECKED' if check else 'BUILT'}] {file.relative_to(ROOT)}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--materialize", action="store_true", help="rebuild server/offline JSON catalogs from the local official basic catalog; never write client resources")
    parser.add_argument("--check", action="store_true", help="check server/offline JSON catalogs without writing")
    parser.add_argument("--references-only", action="store_true", help="validate local reference closure without the harness")
    parser.add_argument("--self-test", action="store_true", help="also run strict offline positive and negative cases")
    parser.add_argument("--file", type=Path, help="validate one catalog document")
    args = parser.parse_args()
    try:
        if args.materialize or args.check:
            materialize_catalogs(check=args.check)
        files = [args.file.resolve()] if args.file else sorted(CATALOGS_DIR.glob("*_v1_0.json"))
        for file in files:
            validate_references(read_json(file))
        if args.references_only:
            print(f"[PASS] {len(files)} catalog reference closures")
            return 0
        entry = ROOT.parent / "ka2ui-harness/scripts/schema.mjs"
        command = ["node", str(entry), "--catalogs"]
        if args.file:
            command.extend(["--file", str(args.file.resolve())])
        if args.self_test:
            command.append("--self-test")
        return subprocess.run(command, check=False).returncode
    except (OSError, ValueError, KeyError) as error:
        print(f"[FAIL] {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
