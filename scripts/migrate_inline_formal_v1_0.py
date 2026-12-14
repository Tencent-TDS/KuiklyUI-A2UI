#!/usr/bin/env python3
import argparse
import ast
import copy
import json
import re
from pathlib import Path

from migrate_formal_demo_v1_0 import migrate_fixed_visuals, migrate_messages, validate_color_tokens

ROOT = Path(__file__).resolve().parents[1]
FILES = (
    "androidAppForNativePage/src/main/java/com/tencent/kuikly/a2ui/demo/NativeCardDemoActivity.kt",
    "androidAppForNativePage/src/main/java/com/tencent/kuikly/a2ui/demo/CustomIconDemoActivity.kt",
    "androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/NativePageCardActivity.kt",
    "iosAppForNativePage/Sources/NativeCardDemoViewController.swift",
    "iosAppForBothPages/Sources/NativePageCardViewController.swift",
    "iosShared/Sources/CustomIconDemoViewController.swift",
    "ohosAppForNativePage/entry/src/main/ets/pages/NativeCardDemoPage.ets",
    "ohosAppForNativePage/entry/src/main/ets/pages/CustomIconDemoPage.ets",
    "ohosAppForBothPages/entry/src/main/ets/pages/NativeCardDemoPage.ets",
    "demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UISurfaceDemoSample.kt",
)
COMPOSE = "demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/ComposeSampleWithA2UIPager.kt"
TRIPLE = re.compile(r'"""(.*?)"""', re.S)
CONSTANT = re.compile(r"const\s+(\w*(?:JSON|MESSAGES))(?::\s*string)?\s*=\s*(.*?);", re.S)
LITERAL = re.compile(r"'(?:\\.|[^\\'])*'")


def extract(relative, source):
    path = Path(relative)
    records = []
    messages = []
    if path.suffix == ".ets":
        for match in CONSTANT.finditer(source):
            value = "".join(ast.literal_eval(item.group(0)) for item in LITERAL.finditer(match.group(2)))
            document = json.loads(value)
            stream = document if isinstance(document, list) else [document]
            records.append((match.start(2), match.end(2), len(messages), len(stream), isinstance(document, list), "", ""))
            messages.extend(stream)
    else:
        for match in TRIPLE.finditer(source):
            literal = match.group(1)
            if '"version"' not in literal:
                continue
            literal = literal.replace("${'$'}", "$")
            if relative == COMPOSE:
                literal = literal.replace("${surfaceId}", "compose_weather_surface").replace("$surfaceId", "compose_weather_surface")
            if path.suffix == ".swift" and '"version": "1.0"' in literal:
                literal = literal.replace("\\\\", "\\")
            document = json.loads(literal)
            if not isinstance(document, dict):
                raise ValueError(f"Expected one envelope per multiline literal: {relative}")
            first_indent = re.search(r"\n([ \t]*)\{", match.group(1))
            last_indent = re.search(r"\n([ \t]*)$", match.group(1))
            records.append((match.start(1), match.end(1), len(messages), 1, False,
                            first_indent.group(1) if first_indent else "", last_indent.group(1) if last_indent else ""))
            messages.append(document)
    return records, messages


def inspect_messages(relative, messages):
    if not messages or any(message.get("version") != "1.0" for message in messages):
        raise ValueError(f"Missing or non-1.0 inline envelopes: {relative}")
    for message in messages:
        if "createSurface" in message and not message["createSurface"].get("catalogId"):
            raise ValueError(f"Missing inline catalogId: {relative}")
    validate_color_tokens(messages, relative)


def encode_messages(relative, source, records, output):
    path = Path(relative)
    if sum(record[3] for record in records) != len(output):
        raise ValueError(f"Inline envelope count changed: {relative}")
    patches = []
    for start, end, index, count, is_array, indent, closing_indent in records:
        document = output[index:index + count] if is_array else output[index]
        if path.suffix == ".ets":
            encoded = json.dumps(document, ensure_ascii=False, separators=(",", ":")).replace("\\", "\\\\").replace("'", "\\'")
            replacement = "'" + encoded + "'"
        else:
            encoded = json.dumps(document, ensure_ascii=False, indent=2)
            if path.suffix == ".swift":
                encoded = encoded.replace("\\", "\\\\")
            else:
                encoded = encoded.replace("$", "${'$'}")
            replacement = "\n" + "\n".join(indent + line for line in encoded.splitlines()) + "\n" + closing_indent
        patches.append((start, end, replacement))
    updated = source
    for start, end, replacement in reversed(patches):
        updated = updated[:start] + replacement + updated[end:]
    if source.count("%SEQ%") != updated.count("%SEQ%"):
        raise ValueError(f"Lost card sequence placeholders: {relative}")
    _, decoded = extract(relative, updated)
    if decoded != output:
        raise ValueError(f"Language literal encoding changed the generated JSON: {relative}")
    inspect_messages(relative, decoded)
    return updated


def write_messages(relative, source, records, output):
    path = ROOT / relative
    updated = encode_messages(relative, source, records, output)
    if path.read_text(encoding="utf-8") != source:
        raise ValueError(f"Concurrent source edit: {relative}")
    if updated != source:
        path.write_text(updated, encoding="utf-8")
    return len(output)


def migrate_file(relative):
    source = (ROOT / relative).read_text(encoding="utf-8")
    records, messages = extract(relative, source)
    if all(message.get("version") == "1.0" for message in messages):
        inspect_messages(relative, messages)
        return len(messages)
    if any(message.get("version") not in {"v0.9", "v0.9.1"} for message in messages):
        raise ValueError(f"Mixed-version source literals: {relative}")
    return write_messages(relative, source, records, migrate_messages(messages))


def merge_template_colors(reference, current):
    if isinstance(reference, dict) and isinstance(current, dict):
        result = copy.deepcopy(current)
        for key, value in reference.items():
            if key == "color" or key.lower().endswith("color"):
                result[key] = copy.deepcopy(value)
            elif key in current:
                result[key] = merge_template_colors(value, current[key])
        return result
    if isinstance(reference, list) and isinstance(current, list):
        if len(reference) != len(current):
            raise ValueError("Canonical card template structure requires explicit review")
        return [merge_template_colors(value, item) for value, item in zip(reference, current)]
    return copy.deepcopy(current)


def sync_card_templates(check=False):
    groups = ((FILES[9], (FILES[0], FILES[3], FILES[6]), 40),
              (FILES[2], (FILES[4], FILES[8]), 2))
    for canonical, targets, count in groups:
        source = (ROOT / canonical).read_text(encoding="utf-8")
        _, reference = extract(canonical, source)
        inspect_messages(canonical, reference)
        if len(reference) != count:
            raise ValueError(f"Unexpected canonical card envelope count: {canonical}")
        for relative in targets:
            source = (ROOT / relative).read_text(encoding="utf-8")
            records, messages = extract(relative, source)
            output = merge_template_colors(reference, messages)
            inspect_messages(relative, output)
            if messages == output:
                continue
            if check:
                raise ValueError(f"Canonical card templates are stale: {relative}")
            write_messages(relative, source, records, output)
    print("20 NativePage and one BothPages canonical token-only cards synchronized across Android/iOS/OHOS")


def streams():
    result = []
    total = 0
    for relative in (*FILES, COMPOSE):
        _, messages = extract(relative, (ROOT / relative).read_text(encoding="utf-8"))
        inspect_messages(relative, messages)
        result.append({"file": relative, "messages": messages})
        total += len(messages)
    if total != 180:
        raise ValueError(f"Expected 180 inline envelopes, found {total}")
    rpc_files = (
        "androidAppForNativePage/src/main/java/com/tencent/kuikly/a2ui/demo/NativeRpcDemoActivity.kt",
        "demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UIRpcDemoPager.kt",
        "iosShared/Sources/A2UIRpcDemoViewController.swift",
        "ohosAppForNativePage/entry/src/main/ets/pages/A2UIRpcDemoPage.ets",
    )
    for relative in rpc_files:
        source = (ROOT / relative).read_text(encoding="utf-8")
        if relative.endswith(".ets"):
            match = re.search(r"initialCreateSurfaceEnvelope:\s*string\s*=\s*\((.*?)\);", source, re.S)
            literal = "".join(ast.literal_eval(item.group(0)) for item in LITERAL.finditer(match.group(1)))
        else:
            literal = next(match.group(1) for match in TRIPLE.finditer(source) if '"version"' in match.group(1))
        decoder = json.JSONDecoder()
        messages = []
        while literal.strip():
            literal = literal.lstrip()
            envelope, end = decoder.raw_decode(literal)
            messages.append(envelope)
            literal = literal[end:]
        inspect_messages(relative, messages)
        if len(messages) != 2:
            raise ValueError(f"Expected two initial RPC envelopes: {relative}")
        result.append({"file": relative, "messages": messages})
    return result


def sync_inline_visual_policy(check=False):
    total = 0
    for relative in (*FILES, COMPOSE):
        source = (ROOT / relative).read_text(encoding="utf-8")
        records, messages = extract(relative, source)
        output = migrate_fixed_visuals(messages)
        inspect_messages(relative, output)
        if output != messages:
            if check:
                raise ValueError(f"Inline client-theme policy is stale: {relative}")
            write_messages(relative, source, records, output)
        total += len(output)
    print(f"{total} inline envelopes checked against the fixed client-theme policy")


def client_theme_configs():
    colors = json.loads((ROOT / "theme/tokens.json").read_text(encoding="utf-8"))["colors"]
    roles = {"theme-pc-1": "basic_function_red", "theme-pc-2": "brand_primary",
             "theme-all-1": "basic_function_orange", "theme-inv-7": "basic_function_red",
             "theme-ext-1": "components_button_primary", "theme-ext-2": "basic_bg_primary",
             "theme-vari-1": "basic_function_red"}
    result = {surface: {"colors": {"brand_primary": copy.deepcopy(colors[token])}} for surface, token in roles.items()}
    for index, token in enumerate(("invalid-color", "1brand_primary", "colors.brand_primary", "BRAND_PRIMARY", "brand primary"), 1):
        result[f"theme-inv-{index}"] = {"colors": {token: copy.deepcopy(colors["brand_primary"])}}
    result["theme-inv-6"] = {"colors": {"brand_primary": {"light": "", "dark": ""}}}
    return result


def sync_native_theme_samples(check=False):
    document = json.dumps(client_theme_configs(), ensure_ascii=False, separators=(",", ":"))
    clients = (
        "androidAppForTest/src/main/java/com/tencent/kuikly/a2ui/demo/A2UIComponentTestActivity.kt",
        "iosShared/Sources/A2UIComponentTestViewController.swift",
        "ohosAppForTest/entry/src/main/ets/pages/ComponentTestPage.ets",
    )
    for relative in clients:
        path = ROOT / relative
        source = path.read_text(encoding="utf-8")
        if path.suffix == ".ets":
            pattern = r"(private clientThemeConfigsJson: string = )'(?:\\.|[^'\\])*'"
            literal = "'" + document.replace("\\", "\\\\").replace("'", "\\'") + "'"
        else:
            pattern = r'(private (?:val|let) clientThemeConfigsJson = )"(?:\\.|[^"\\])*"'
            literal = json.dumps(document, ensure_ascii=False)
        updated, count = re.subn(pattern, lambda match: match.group(1) + literal, source)
        if count != 1:
            raise ValueError(f"Expected one native theme configuration marker: {relative}")
        if check and updated != source:
            raise ValueError(f"Native client theme configurations are stale: {relative}")
        if not check and updated != source:
            path.write_text(updated, encoding="utf-8")
    replacements = {
        "旧 primaryColor 仅覆盖 brand_primary，Slider / CheckBox 使用品牌色；Button / Tabs / ChoicePicker 保持独立组件 token": "客户端 setTheme 仅覆盖品牌角色；Slider / CheckBox 跟随品牌，Button / Tabs / ChoicePicker 保持独立组件角色",
        "theme.iconUrl (URI) 与 agentDisplayName (String) 用于向用户展示 agent 身份": "身份信息由 Data Model 镜像展示，视觉主题由客户端实例 API 设置",
        "同时携带 primaryColor / iconUrl / agentDisplayName，并附加规范未定义的自定义键（additionalProperties=true 允许扩展）": "身份与非视觉扩展保留在 JSON；品牌主题由客户端 setTheme 设置",
        "连字符 / 数字开头 / 点号 / 大写 / 空格 / 空串均应被拒绝，basic_function_red 作为已知 token 正向对照": "本地主题配置测试连字符 / 数字开头 / 点号 / 大写 / 空格 / 空串拒绝；第七项为已知色值正向对照，JSON 全部有效",
        "theme 属可选。未携带时，按钮继承 components_button_primary，Slider 继承 brand_primary": "不调用客户端覆盖接口，Button 与 Slider 分别使用默认组件与品牌角色",
        "A2UI v0.9 协议 createSurface.theme 主题字段能力": "客户端主题实例接口：配置、拒绝行为与角色隔离（JSON 不设置主题色）",
        "三字段全填 + 自定义扩展": "客户端品牌主题 + 身份与非视觉扩展",
        "primaryColor 非法 token 应被拒绝": "客户端非法主题配置应被拒绝",
        "createSurface 不带 theme": "客户端默认主题（无实例覆盖）",
    }
    menus = (
        "androidAppForTest/src/main/java/com/tencent/kuikly/a2ui/demo/ThemeDemoActivity.kt",
        "iosAppForTest/Sources/ThemeDemoViewController.swift",
        "ohosAppForTest/entry/src/main/ets/pages/ThemeDemoPage.ets",
    )
    for relative in menus:
        path = ROOT / relative
        source = path.read_text(encoding="utf-8")
        updated = source
        for old, new in replacements.items():
            updated = updated.replace(old, new)
        updated = updated.replace("primaryColor", "客户端品牌角色").replace("createSurface.theme", "client setTheme")
        if path.suffix == ".ets":
            updated = updated.replace("entry.name, 'a2ui_theme_tests', '主题'", "entry.name, 'v0_9/a2ui_theme_tests', '主题'")
        if check and updated != source:
            raise ValueError(f"Native theme menu is stale: {relative}")
        if not check and updated != source:
            path.write_text(updated, encoding="utf-8")
    print("Three client theme configurations generated from canonical tokens; three native theme menus synchronized")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--streams-json", action="store_true")
    parser.add_argument("--client-theme-policy", action="store_true")
    args = parser.parse_args()
    if args.client_theme_policy:
        sync_native_theme_samples(check=args.check)
        sync_inline_visual_policy(check=args.check)
        return
    if args.streams_json:
        print(json.dumps(streams(), ensure_ascii=False))
        return
    sync_native_theme_samples(check=args.check)
    sync_card_templates(check=args.check)
    if not args.check:
        total = sum(migrate_file(relative) for relative in FILES)
        if total != 178:
            raise ValueError(f"Expected 178 migrated envelopes, found {total}")
    streams()
    print("180 explicit 1.0 inline envelopes in 11 formal demo files; language decoding verified")


if __name__ == "__main__":
    main()
