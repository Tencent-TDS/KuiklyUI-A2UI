#!/usr/bin/env python3
import argparse
import copy
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "androidAppForTest/src/main/assets/v0_9"
TARGET = ROOT / "androidAppForKuiklyPage/src/main/assets"
BASIC = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
STYLE_CATALOG = "kuikly_a2ui_catalog_v1_0.json"
CUSTOM_COMPONENT_CATALOG = "custom_components_catalog_v1_0.json"
CUSTOM_FUNCTION_CATALOG = "custom_functions_catalog_v1_0.json"
CUSTOM_COMPONENTS = {"A2UIWeb", "MyA2UIView"}
BASIC_COMPONENTS = {"Text", "Image", "Icon", "Video", "AudioPlayer", "Row", "Column", "List", "Card", "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput"}
CUSTOM_FUNCTIONS = {"getGreeting", "formatPhone", "isVip", "calculateDiscount", "logEvent", "buildSummary", "fetchUser"}
CATALOGS = {
    "https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json": BASIC,
    "custom_components_catalog.json": "custom_components_catalog_v1_0.json",
    "custom_functions_catalog.json": "custom_functions_catalog_v1_0.json",
    "kuikly_a2ui_catalog.json": STYLE_CATALOG,
}
DYNAMIC_FIELDS = {"text", "label", "value", "placeholder", "url", "posterUrl", "name", "description", "min", "max", "filterable", "enableDate", "enableTime", "weight"}
CHILD_FIELDS = {"child", "trigger", "content"}
COLOR_TOKEN = re.compile(r"^[a-z][a-z0-9_]*$")


def validate_color_tokens(value, path="messages", in_styles=False):
    if isinstance(value, list):
        for index, item in enumerate(value):
            validate_color_tokens(item, f"{path}[{index}]", in_styles)
    elif isinstance(value, dict):
        for key, item in value.items():
            location = f"{path}.{key}"
            visual = key == "color" or key.lower().endswith("color")
            if visual:
                if not in_styles:
                    raise ValueError(f"Visual color is only allowed inside styles: {location}")
                if isinstance(item, str) and not COLOR_TOKEN.fullmatch(item):
                    raise ValueError(f"Color token requires explicit migration: {location}={item!r}")
                if not isinstance(item, (str, dict)):
                    raise ValueError(f"Color token must be a string or binding: {location}")
                if key == "backgroundColor" and item != "basic_bg_primary":
                    raise ValueError(f"Fixed demo backgroundColor must equal basic_bg_primary: {location}")
            if in_styles and isinstance(item, str) and (item == "basic_bg_secondary" or item.startswith("basic_container_")):
                raise ValueError(f"Removed theme token requires explicit migration: {location}")
            if not in_styles and key in {"backgroundLinearGradient", "boxShadow", "textShadow", "border"}:
                raise ValueError(f"Visual style is only allowed inside styles: {location}")
            if key in {"backgroundLinearGradient", "boxShadow", "textShadow"} and not isinstance(item, dict):
                raise ValueError(f"Structured token style requires explicit migration: {location}")
            if key == "border" and isinstance(item, str):
                parts = item.split()
                if len(parts) != 3 or not COLOR_TOKEN.fullmatch(parts[2]) or parts[2] == "basic_bg_secondary" or parts[2].startswith("basic_container_"):
                    raise ValueError(f"Border token requires explicit migration: {location}")
            validate_color_tokens(item, location, in_styles or key == "styles")


def migrate_fixed_visuals(value, generated=False):
    """Change visual leaves only; generated snapshots cannot carry styles."""
    result = copy.deepcopy(value)
    chart_paths = {}

    def collect(node, surface_id=None):
        if isinstance(node, list):
            for item in node:
                collect(item, surface_id)
        elif isinstance(node, dict):
            surface_id = node.get("surfaceId", surface_id)
            if node.get("component") == "Chart":
                binding = node.get("chartData")
                if isinstance(binding, dict):
                    path = binding.get("@path", binding.get("path"))
                    if isinstance(path, str):
                        chart_paths.setdefault(surface_id, set()).add(path)
            for item in node.values():
                collect(item, surface_id)

    def chart_data(node):
        if isinstance(node, dict):
            node.pop("color", None)
            for item in node.values():
                chart_data(item)
        elif isinstance(node, list):
            for item in node:
                chart_data(item)

    def models(model, base="", surface_id=None):
        for path in chart_paths.get(surface_id, set()):
            if base not in {"", "/"}:
                if path == base:
                    chart_data(model)
                    continue
                if not path.startswith(base.rstrip("/") + "/"):
                    continue
                path = path[len(base.rstrip("/")):]
            node = model
            for part in path.strip("/").split("/"):
                part = part.replace("~1", "/").replace("~0", "~")
                if isinstance(node, dict):
                    node = node.get(part)
                elif isinstance(node, list) and part.isdigit() and int(part) < len(node):
                    node = node[int(part)]
                else:
                    node = None
                    break
            chart_data(node)

    replacements = {"basic_bg_secondary": "basic_bg_primary", "basic_container_primary": "basic_bg_primary",
                    "basic_container_secondary": "basic_function_blue", "basic_container_tertiary": "brand_primary",
                    "basic_container_quaternary": "basic_function_green"}

    def styles(node):
        if isinstance(node, dict):
            for key, item in node.items():
                if key == "backgroundColor":
                    node[key] = "basic_bg_primary"
                elif isinstance(item, str) and item in replacements:
                    node[key] = replacements[item]
                else:
                    styles(item)
        elif isinstance(node, list):
            for item in node:
                styles(item)

    def visit(node, surface_id=None):
        if isinstance(node, list):
            for item in node:
                visit(item, surface_id)
        elif isinstance(node, dict):
            surface_id = node.get("surfaceId", surface_id)
            if node.get("component") in {"MyA2UIView", "MyView"} and "textColor" in node:
                color = node.pop("textColor")
                if not generated:
                    node.setdefault("styles", {}).setdefault("color", color)
            if node.get("component") == "Table" and isinstance(node.get("options"), dict):
                node["options"].pop("headerBackgroundColor", None)
                node["options"].pop("stripeColor", None)
            if node.get("component") == "Chart":
                chart_data(node.get("chartData"))
            if "styles" in node:
                if generated:
                    node.pop("styles")
                else:
                    styles(node["styles"])
            if "dataModel" in node:
                models(node["dataModel"], surface_id=surface_id)
            if "updateDataModel" in node:
                body = node["updateDataModel"]
                models(body.get("value"), body.get("path", ""), body.get("surfaceId", surface_id))
            if "createSurface" in node:
                surface = node["createSurface"]
                if isinstance(surface.get("theme"), dict):
                    surface["theme"].pop("primaryColor", None)
                    if not surface["theme"]:
                        surface.pop("theme")
            for item in node.values():
                visit(item, surface_id)

    collect(result)
    visit(result)
    return result


def migrate_demo_descriptions(document):
    result = copy.deepcopy(document)
    if not isinstance(result, dict):
        return result
    if any(message.get("createSurface", {}).get("surfaceId") == "cc-my-1" for message in result.get("messages", [])):
        if isinstance(result.get("description"), str):
            result["description"] = result["description"].replace("textColor", "styles.color")
        for message in result["messages"]:
            for component in message.get("updateComponents", {}).get("components", []):
                if component.get("id") == "desc" and isinstance(component.get("text"), str):
                    component["text"] = component["text"].replace("textColor", "styles.color")
    return result


def migrate_theme_document(document, relative):
    result = migrate_fixed_visuals(document)
    group = Path(relative).parts[0]
    descriptions = {
        "01_primary_color_basic": "客户端主题设置品牌角色；Slider / CheckBox 使用品牌色，Button / Tabs / ChoicePicker 保持独立组件角色。A2UI JSON 不设置主题颜色。",
        "02_agent_identity": "theme 仅携带 iconUrl / agentDisplayName 身份归因；Data Model 镜像供人工核对。视觉主题由客户端设置。",
        "03_theme_all_fields": "theme 保留身份归因与非视觉扩展字段，品牌角色通过客户端主题接口设置，不使用 wire primaryColor。",
        "04_invalid_color_fallback": "客户端主题接口校验非法颜色配置，拒绝后保持原主题；此展示 JSON 不发送非法颜色。非法输入由客户端主题单元测试覆盖。",
        "05_default_no_theme": "A2UI JSON 不带主题颜色，客户端默认主题提供品牌与独立组件角色。",
        "06_extreme_colors": "客户端主题接口设置品牌角色用于深浅色可读性对比；Button 保持独立组件角色。",
        "07_button_variant_isolation": "客户端修改品牌角色不染色 Button variant；primary / default / borderless 保持各自背景和标题角色。",
        "08_agent_identity_edge": "theme 仅保留身份归因边界数据，超长名称与 data URI 图标照常展示；视觉主题由客户端设置。",
    }
    description = descriptions[group]
    if group == "04_invalid_color_fallback" and Path(relative).name == "7_uppercase_hex_accepted.json":
        description = "正向对照：宿主客户端 setTheme 使用现有功能红色色值覆盖品牌角色，配置应被接受；Button 保持独立组件角色，JSON 不设置主题色。"
    if group == "06_extreme_colors":
        shade = "按钮主背景的深色值" if Path(relative).name == "1_black_primary.json" else "basic_bg_primary 的浅色值"
        description = f"仅在宿主调用客户端 setTheme 时，以{shade}设置品牌角色并观察 Slider 对比；Button 保持独立组件角色。无宿主主题调用的协议回放使用默认品牌色。"
    name = result.get("name", "主题行为").replace("primaryColor", "品牌角色")
    result["name"] = name if name.startswith("客户端主题 · ") else "客户端主题 · " + name
    result["description"] = description
    for message in result["messages"]:
        model = message.get("updateDataModel", {}).get("value", {})
        if isinstance(model, dict) and isinstance(model.get("mirror"), dict):
            model["mirror"].pop("primaryColor", None)
        for component in message.get("updateComponents", {}).get("components", []):
            text = component.get("text")
            if isinstance(text, dict) and isinstance(text.get("args", {}).get("value"), str):
                text["args"]["value"] = text["args"]["value"].replace("主题色: ${/mirror/primaryColor}\n", "主题色: 由客户端设置\n")
            if component.get("id") == "hint" and isinstance(component.get("text"), str):
                component["text"] = description
            elif group == "03_theme_all_fields" and component.get("id") == "btn_lbl":
                component["text"] = "Primary Button（独立组件角色；宿主客户端 setTheme 仅设置橙色品牌角色，不修改此按钮背景）"
            elif isinstance(component.get("text"), str) and "primaryColor" in component["text"]:
                component["text"] = component["text"].replace("theme.primaryColor", "客户端品牌角色").replace("primaryColor", "客户端品牌角色")
            if component.get("component") == "Slider" and group == "06_extreme_colors":
                shade = "深色" if Path(relative).name == "1_black_primary.json" else "浅色"
                component["label"] = f"Slider 进度：宿主客户端 setTheme 设置的{shade}品牌角色"
            elif component.get("component") == "Slider" and isinstance(component.get("label"), str) and ("应为" in component["label"] or "primaryColor" in component["label"]):
                component["label"] = "Slider 进度使用客户端品牌角色"
    return result


def sync_visual_policy(check=False):
    sources = [*sorted(SOURCE.parent.rglob("*.json")), *sorted(TARGET.rglob("*.json"))]
    snapshots = [file for name in ("latest-a2ui.json", "pie-snapshot.json", "snapshot.json")
                 if (file := ROOT.parent / name).is_file()]
    changed = 0
    for source in [*sources, *snapshots]:
        text = source.read_text(encoding="utf-8")
        document = json.loads(text)
        theme_root = SOURCE / "a2ui_theme_tests"
        if source.is_relative_to(theme_root):
            output = migrate_theme_document(document, source.relative_to(theme_root))
        else:
            output = migrate_fixed_visuals(migrate_demo_descriptions(document), generated=source in snapshots)
        validate_color_tokens(output, str(source))
        if output != document:
            if check:
                raise ValueError(f"Demo client-theme policy is stale: {source}")
            source.write_text(json.dumps(output, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            changed += 1
    print(f"{len(sources)} fixed assets and {len(snapshots)} generated snapshots checked; {changed} visual-only updates")


def migrate_dynamic(value):
    if isinstance(value, list):
        return [migrate_dynamic(item) for item in value]
    if not isinstance(value, dict):
        return value
    if set(value) == {"path"}:
        return {"@path": value["path"]}
    if "call" in value or "@call" in value:
        if set(value) - {"call", "@call", "args", "returnType", "catalogId"}:
            raise ValueError(f"Unsupported function fields: {value}")
        result = {"@call": value.get("@call", value.get("call"))}
        if "args" in value:
            result["args"] = migrate_dynamic(value["args"])
        if "catalogId" in value:
            result["catalogId"] = CATALOGS.get(value["catalogId"], value["catalogId"])
        if result["@call"] in CUSTOM_FUNCTIONS:
            result["catalogId"] = CUSTOM_FUNCTION_CATALOG
        return result
    return {key: migrate_dynamic(item) for key, item in value.items()}


def markdown_heading(value, level):
    prefix = "#" * level + " "
    if isinstance(value, str):
        return prefix + value
    if isinstance(value, dict) and set(value) == {"@path"}:
        return {"@call": "formatString", "args": {"value": prefix + "${" + value["@path"] + "}"}}
    if isinstance(value, dict) and value.get("@call") in CUSTOM_FUNCTIONS:
        return migrate_dynamic(value)
    if isinstance(value, dict) and value.get("@call") == "formatString" and isinstance(value.get("args", {}).get("value"), str):
        result = copy.deepcopy(value)
        result["args"]["value"] = prefix + result["args"]["value"]
        return result
    if isinstance(value, dict) and "@call" in value and "catalogId" not in value:
        def expression(argument):
            if isinstance(argument, dict) and set(argument) == {"@path"}:
                return "${" + argument["@path"] + "}"
            if isinstance(argument, str) and not any(character in argument for character in "'\\\\{}"):
                return "'" + argument + "'"
            if isinstance(argument, (int, float)) and not isinstance(argument, bool):
                return json.dumps(argument)
            raise ValueError(f"Heading interpolation needs manual review: {argument}")
        arguments = ", ".join(f"{key}:{expression(argument)}" for key, argument in value.get("args", {}).items())
        return {"@call": "formatString", "args": {"value": prefix + "${" + value["@call"] + "(" + arguments + ")}"}}
    raise ValueError(f"Heading requires manual review: {value}")


def migrate_messages(messages):
    output = copy.deepcopy(messages)
    if not output:
        raise ValueError("Empty message stream")
    mappings = {}
    components_by_surface = {}
    for message in output:
        if message.get("version") not in {"v0.9", "v0.9.1", "1.0", "v1.0"}:
            raise ValueError("Missing or unsupported explicit protocol version")
        body = message.get("updateComponents", message.get("createSurface", {}))
        if "components" not in body:
            continue
        surface = body["surfaceId"]
        mapping = mappings.setdefault(surface, {})
        for component in body["components"]:
            original = component["id"]
            converted = original.replace("-", "_")
            if not converted.isidentifier():
                raise ValueError(f"Invalid component identifier: {original}")
            if original not in mapping and converted in mapping.values():
                raise ValueError(f"Component identifier collision: {original}")
            mapping[original] = converted
            components_by_surface.setdefault(surface, []).append(component)
    initialized_models = {}
    added_bindings = {}
    for message in output:
        message["version"] = "1.0"
        if "createSurface" in message:
            surface = message["createSurface"]
            if "theme" in surface:
                raise ValueError("Theme demo requires explicit redesign")
            old_catalog = surface.get("catalogId", BASIC)
            surface["catalogId"] = CATALOGS.get(old_catalog, old_catalog)
            if surface["catalogId"] in {CUSTOM_COMPONENT_CATALOG, CUSTOM_FUNCTION_CATALOG}:
                surface["catalogId"] = BASIC
            if surface["catalogId"] == BASIC and any(
                "styles" in c and c.get("component") in BASIC_COMPONENTS and "@catalogId" not in c
                for c in components_by_surface.get(surface["surfaceId"], [])
            ):
                surface["catalogId"] = STYLE_CATALOG
            if "dataModel" in surface:
                initialized_models[surface["surfaceId"]] = surface["dataModel"]
        if "updateDataModel" in message:
            body = message["updateDataModel"]
            if body.get("path") in {None, "/"} and isinstance(body.get("value"), dict):
                initialized_models[body["surfaceId"]] = body["value"]
        body = message.get("updateComponents", message.get("createSurface", {}))
        if "components" not in body:
            continue
        surface_id = body["surfaceId"]
        mapping = mappings[surface_id]
        for component in body["components"]:
            component["id"] = mapping[component["id"]]
            for field in CHILD_FIELDS & component.keys():
                if not isinstance(component[field], str):
                    raise ValueError("Nested component objects must be flattened explicitly")
                component[field] = mapping.get(component[field], component[field].replace("-", "_"))
            if "children" in component:
                children = component["children"]
                if isinstance(children, list):
                    if not all(isinstance(child, str) for child in children):
                        raise ValueError("Nested children must be flattened explicitly")
                    component["children"] = [mapping.get(child, child.replace("-", "_")) for child in children]
                elif isinstance(children, dict) and set(children) == {"componentId", "path"}:
                    children["componentId"] = mapping.get(children["componentId"], children["componentId"].replace("-", "_"))
                else:
                    raise ValueError(f"Unsupported child list: {children}")
            for field in DYNAMIC_FIELDS & component.keys():
                component[field] = migrate_dynamic(component[field])
            if "@catalogId" in component:
                component["@catalogId"] = CATALOGS.get(component["@catalogId"], component["@catalogId"])
            if component["component"] in CUSTOM_COMPONENTS:
                component["@catalogId"] = CUSTOM_COMPONENT_CATALOG
            if "tabs" in component:
                for tab in component["tabs"]:
                    tab["child"] = mapping.get(tab["child"], tab["child"].replace("-", "_"))
                    tab["title"] = migrate_dynamic(tab["title"])
            if "options" in component:
                for option in component["options"]:
                    option["label"] = migrate_dynamic(option["label"])
            if "action" in component:
                action = component["action"]
                if "functionCall" in action:
                    action["functionCall"] = migrate_dynamic(action["functionCall"])
                if "event" in action:
                    event = action["event"]
                    if "context" in event:
                        event["context"] = {key: migrate_dynamic(value) for key, value in event["context"].items()}
                    if "userMessage" in event:
                        event["userMessage"] = migrate_dynamic(event["userMessage"])
            if "checks" in component:
                component["@checks"] = component.pop("checks")
            if "@checks" in component:
                for check in component["@checks"]:
                    check["condition"] = migrate_dynamic(check["condition"])
            if "styles" in component:
                component["styles"] = {key: migrate_dynamic(value) for key, value in component["styles"].items()}
            if component["component"] == "Text" and component.get("variant") in {"h1", "h2", "h3", "h4", "h5"}:
                level = int(component.pop("variant")[1])
                component["text"] = markdown_heading(component["text"], level)
            if "validationRegexp" in component:
                pattern = component.pop("validationRegexp")
                value = component["value"]
                if not isinstance(value, dict) or "@path" not in value:
                    key = f"{component['id']}_validation_value"
                    added_bindings.setdefault(surface_id, {})[key] = value
                    component["value"] = value = {"@path": f"/{key}"}
                component.setdefault("@checks", []).append({"condition": {"@call": "regex", "args": {"value": value, "pattern": pattern}}, "message": "Please enter a value matching the required pattern"})
    for surface_id, values in added_bindings.items():
        if surface_id in initialized_models:
            model = initialized_models[surface_id]
            for key, value in values.items():
                if key in model:
                    raise ValueError(f"Model binding collision: {key}")
                model[key] = value
        else:
            create = next(m["createSurface"] for m in output if m.get("createSurface", {}).get("surfaceId") == surface_id)
            create["dataModel"] = values
    validate_color_tokens(output)
    return output


def migrate_document(document):
    result = migrate_demo_descriptions(document)
    result["messages"] = migrate_messages(result["messages"])
    for key in ("name", "description"):
        if key in result:
            result[key] = re.sub(r"v?0[._]9(?:\.1)?\+?", "1.0", result[key])
    if "validationRegexp" in document.get("name", ""):
        result["name"] = "TextField - email and regex validation via @checks"
        result["description"] = "Both editable values use model bindings. The email function and regex function validate input through A2UI 1.0 @checks."
        for message in result["messages"]:
            for component in message.get("updateComponents", {}).get("components", []):
                if component["component"] == "TextField":
                    component["label"] = "Email (email via @checks)" if component["id"] == "tf_checks" else "Email (regex via @checks)"
    reviewed_templates = {
        "test-col-template": {"li": {"@path": "text"}},
        "test-row-template": {"tag": {"@path": "label"}},
        "test-list-template": {"nm": {"@call": "formatString", "args": {"value": "##### ${name}"}}, "sub": {"@path": "role"}},
    }
    for message in result["messages"]:
        update = message.get("updateComponents", {})
        reviewed = reviewed_templates.get(update.get("surfaceId"), {})
        for component in update.get("components", []):
            if component["id"] in reviewed:
                component["text"] = copy.deepcopy(reviewed[component["id"]])
            if update.get("surfaceId") == "test-list-template" and component["id"] == "avatar":
                component["url"] = {"@path": "avatar"}
            if update.get("surfaceId") == "cf-num-1" and component["id"] == "price":
                component["text"] = {"@call": "calculateDiscount", "args": {"price": {"@path": "/originalPrice"}, "rate": {"@path": "/discountRate"}}, "catalogId": CUSTOM_FUNCTION_CATALOG}
    if any(message.get("createSurface", {}).get("surfaceId") == "cf-bool-1" for message in result["messages"]):
        result["name"] = "自定义函数返回 Boolean 与标准 ValidationResult 校验"
        result["description"] = "isVip 返回 Boolean 并响应 userLevel 更新；按钮使用官方 numeric ValidationResult 校验同一 VIP 阈值，不将 Boolean 函数冒充 CheckFunctionCall。"
        for message in result["messages"]:
            for component in message.get("updateComponents", {}).get("components", []):
                if component["id"] == "vip_btn":
                    component["@checks"] = [{"condition": {"@call": "numeric", "args": {"value": {"@path": "/userLevel"}, "min": 3}}, "message": "仅 VIP 用户（level >= 3）可进入"}]
                elif component["id"] == "title":
                    component["text"] = "isVip(level) → Boolean；numeric → ValidationResult"
                elif component["id"] == "info":
                    component["text"] = {"@call": "isVip", "catalogId": CUSTOM_FUNCTION_CATALOG, "args": {"level": {"@path": "/userLevel"}}}
    return result


def sync_catalog_examples(check: bool = False) -> None:
    targets = (
        ROOT / "androidAppForNativePage/src/main/assets",
        ROOT / "iosAppForNativePage/Resources", ROOT / "iosAppForKuiklyPage/Resources",
        ROOT / "ohosAppForNativePage/entry/src/main/resources/rawfile",
        ROOT / "ohosAppForKuiklyPage/entry/src/main/resources/rawfile",
    )
    files = [file for directory in ("a2ui_custom_components", "a2ui_custom_functions")
             for file in sorted((TARGET / directory).rglob("*.json"))]
    products = [(source, target / source.relative_to(TARGET)) for target in targets for source in files]
    test_source = ROOT / "androidAppForTest/src/main/assets/v1_0/a2ui_v10_tests"
    for target in (ROOT / "iosAppForTest/Resources/v1_0/a2ui_v10_tests", ROOT / "ohosAppForTest/entry/src/main/resources/rawfile/v1_0/a2ui_v10_tests"):
        for name in ("03_pr6_rpc_bidirectional.json", "04_pr8_multi_catalog.json"):
            products.append((test_source / name, target / name))
    for source, target in products:
        text = source.read_text(encoding="utf-8")
        current = target.read_text(encoding="utf-8") if target.is_file() else None
        if check and current != text:
            raise ValueError(f"Catalog demo copy is stale: {target}")
        if not check and current != text:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text, encoding="utf-8")
    print(f"{len(products)} catalog demo copies {'checked' if check else 'synchronized'} without deleting unrelated assets")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--sync", action="store_true", help="copy only custom catalog demos and the two reviewed 1.0 test demos, without deletes")
    parser.add_argument("--client-theme-policy", action="store_true", help="migrate fixed visual leaves and remove styles from generated snapshots")
    args = parser.parse_args()
    if args.client_theme_policy:
        sync_visual_policy(check=args.check)
        return
    total = 0
    for directory in ("a2ui_components", "a2ui_custom_components", "a2ui_custom_functions"):
        for source in sorted((SOURCE / directory).rglob("*.json")):
            target = TARGET / source.relative_to(SOURCE)
            text = json.dumps(migrate_document(json.loads(source.read_text(encoding="utf-8"))), ensure_ascii=False, indent=2) + "\n"
            if args.check:
                if not target.is_file() or target.read_text(encoding="utf-8") != text:
                    raise SystemExit(f"Formal asset migration is stale: {target}")
            else:
                target.write_text(text, encoding="utf-8")
            total += 1
    print(f"{total} formal demo assets migrated to explicit 1.0")
    if args.sync:
        sync_catalog_examples(check=args.check)


if __name__ == "__main__":
    main()
