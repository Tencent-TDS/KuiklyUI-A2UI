import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { test } from 'node:test';

const root = fileURLToPath(new URL('../', import.meta.url));
const read = (name) => fs.readFileSync(path.join(root, name), 'utf8');
const code = (name) => read(name).replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
const apps = ['KuiklyPage', 'BothPages', 'NativePage'];
const appPath = (app, name) => `ohosAppFor${app}/entry/src/main/${name}`;
const pages = [
  ['KuiklyPage', 'KuiklyPageCardDemoPage', /pageName: this\.pageName/],
  ['KuiklyPage', 'A2UIComponentTestPage', /pageName: 'A2UICaseList'/],
  ['KuiklyPage', 'KuiklyPageCustomIconDemoPage', /pageName: 'A2UICaseList'/],
  ['KuiklyPage', 'KuiklyPageComposeDemoPage', /pageName: 'ComposeSampleWithA2UI'/],
  ['BothPages', 'KuiklyPageCardDemoPage', /pageName: 'A2UISurfaceDemo'/],
];
const guides = [
  'A2UI_INTEGRATION_NATIVE_PAGE.md', 'A2UI_INTEGRATION_KUIKLY_PAGE.md',
  'A2UI_INTEGRATION_BOTH_PAGES.md', 'A2UI_INTEGRATION_COMPOSE_PAGE.md',
  'A2UI_CUSTOM_COMPONENT_GUIDE.md', 'A2UI_KUIKLY_IMPLEMENTATION_DESIGN.md',
  'A2UI_COMPOSE_INTEGRATION.md',
];

function sources(directory) {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const file = path.join(directory, entry.name);
    return entry.isDirectory() ? sources(file) : entry.name.endsWith('.ets') ? [file] : [];
  });
}

test('三个 OHOS 应用仅在 Ability adapters 后安装一次 runtime', () => {
  for (const app of apps) {
    const ability = code(appPath(app, 'ets/entryability/A2UIDemoAbility.ets'));
    assert.match(ability, /import \{ A2UIOhosRuntime \} from '@kuikly-a2ui-open\/render'/);
    assert.match(ability, /onCreate\(want: Want, launchParam: AbilityConstant\.LaunchParam\): void/);
    assert.equal([...ability.matchAll(/A2UIOhosRuntime\.install\(\)/g)].length, 1, app);
    assert.ok(ability.indexOf('krAudioViewAdapter =') < ability.indexOf('A2UIOhosRuntime.install()'), app);
    if (app === 'NativePage') {
      assert.ok(ability.indexOf('A2UIOhosRuntime.install()') < ability.indexOf('installCustomComponentDemo();'));
      assert.ok(ability.indexOf('A2UIOhosRuntime.install()') < ability.indexOf('installCustomFunctionDemo();'));
    }
    const calls = sources(path.join(root, appPath(app, 'ets')))
      .flatMap((file) => [...fs.readFileSync(file, 'utf8').matchAll(/A2UIOhosRuntime\.install\(/g)]);
    assert.equal(calls.length, 1, app);
  }
});

test('业务 manager 只保留标准 loadNative，不猜 SDK static setter', () => {
  for (const app of apps) {
    const ability = code(appPath(app, 'ets/entryability/A2UIDemoAbility.ets'));
    assert.match(ability, /class DemoNativeManager extends KuiklyNativeManager\s*\{\s*protected loadNative\(\): number\s*\{\s*const result: number = Napi\.initKuikly\(\);\s*A2UIOhosRuntime\.onNativeLoadReady\(\);\s*return result;\s*\}\s*\}/);
    assert.match(ability, /export const demoNativeManager = new DemoNativeManager\(\)/);
    assert.doesNotMatch(ability, /KuiklyNativeManager\.nativeManager|internalDoLoad\(|a2uiNativeManager|RootA2UI|\.wrap\(/);
    if (app !== 'NativePage') {
      assert.match(ability, /class DemoDelegate extends IKuiklyViewDelegate/);
      assert.match(ability, /getCustomRenderViewCreatorRegisterMap\(\): Map<string, KRRenderViewExportCreator>/);
      assert.match(ability, /getCustomRenderModuleCreatorRegisterMap\(\): Map<string, KRRenderModuleExportCreator>/);
      assert.match(ability, /return A2UIOhosRuntime\.registerViews\(new Map<string, KRRenderViewExportCreator>\(\)\)/);
      assert.match(ability, /return A2UIOhosRuntime\.registerModules\(new Map<string, KRRenderModuleExportCreator>\(\)\)/);
      assert.doesNotMatch(ability, /A2UIBridgeModule|A2UISurfaceView|KuiklyRenderExtensionRegistry/);
    }
  }
});

test('DSL/旧 Compose 页面保持业务参数、标准 callback、返回键与 cleanup', () => {
  for (const [app, name, pageName] of pages) {
    const source = code(appPath(app, `ets/pages/${name}.ets`));
    assert.match(source, pageName, name);
    assert.match(source, /Kuikly\(\{[\s\S]*?pageData:/, name);
    assert.match(source, /delegate: this\.delegate/);
    assert.match(source, /private delegate = new DemoDelegate\(\)/);
    assert.match(source, /nativeManager: demoNativeManager/);
    assert.match(source, /onControllerReadyCallback: \(controller: KRNativeRenderController\): void =>\s*\{\s*this\.controller = controller;\s*\}/);
    assert.match(source, /onBackPress\(\): boolean \| void\s*\{[\s\S]*?this\.controller\?\.onBackPress\(\)/);
    assert.match(source, /aboutToDisappear\(\): void\s*\{\s*this\.controller = null;/);
    assert.doesNotMatch(source, /A2UIKuiklyRenderViewSupport|a2uiNativeManager|\.wrap\(|onControllerReadyReplay|bindPage|replay/);
  }
  const icon = code(appPath('KuiklyPage', 'ets/pages/KuiklyPageCustomIconDemoPage.ets'));
  assert.match(icon, /registerA2UIIcons\(icons\)/);
  assert.match(icon, /unregisterA2UIIcon\(name\)/);
  assert.match(icon, /unregisterA2UIIcon\(A2UI_ICON_FALLBACK_KEY\)/);
});

test('三个应用所有 ArkTS 主源码无专属 manager、wrap 或手写 bridge', () => {
  for (const app of apps) {
    for (const file of sources(path.join(root, appPath(app, 'ets')))) {
      assert.doesNotMatch(fs.readFileSync(file, 'utf8'), /A2UIKuiklyRenderViewSupport|a2uiNativeManager|RootA2UI|onControllerReadyReplay/, file);
    }
  }
});

test('应用 C++ 只导出通用 initKuikly，删除所有 A2UI NAPI/TSFN 桥接', () => {
  for (const app of apps) {
    const source = code(appPath(app, 'cpp/napi_init.cpp'));
    assert.match(source, /#include "thirdparty\/biz_entry\/libshared_api\.h"/);
    assert.match(source, /libshared_symbols\(\)/);
    assert.match(source, /api->kotlin\.root\.initKuikly\(\)/);
    const exports = [...source.matchAll(/\{"([^"]+)", nullptr,/g)].map((match) => match[1]);
    assert.deepEqual(exports, ['initKuikly'], app);
    assert.match(source, /\.nm_modname = "kuikly_entry"/);
    assert.match(source, /napi_module_register\(&entry_module\)/);
    assert.doesNotMatch(source, /a2ui[A-Z]|A2UI|napi_threadsafe|threadsafe_function|Tsfn|TSFN|RootA2UI/);
  }
});

test('七指南明确原 map 注册、显式准备和协议缺口', () => {
  for (const file of guides) {
    const guide = read(`docs/${file}`);
    assert.match(guide, /OHOS/, file);
    assert.match(guide, /install\(\)/, file);
    assert.match(guide, /loadNative/, file);
    assert.match(guide, /(?:NativeManager|业务 manager|原业务 manager)/, file);
    assert.match(guide, /onNativeLoadReady\(\)/, file);
    assert.match(guide, /registerViews/, file);
    assert.match(guide, /registerModules/, file);
    assert.match(guide, /(?:原|已有|现有)[^\n]*(?:工厂|注册|通道|map)/, file);
    assert.match(guide, /(?:缺口|未闭环|未打通|未完成)/, file);
    assert.doesNotMatch(guide, /KuiklyRenderExtensionRegistry/, file);
    assert.match(guide, /(?:Native\/KSP|native API \/ KSP|core-ksp)/, file);
    assert.match(guide, /libshared\.so/, file);
    assert.match(guide, /libA2UI\.so/, file);
    assert.doesNotMatch(guide, /A2UIKuiklyRenderViewSupport|a2uiNativeManager|A2UINativeManager/);
  }
});

test('纯 Compose 与旧 Compose 嵌入 DSL 明确隔离', () => {
  for (const file of ['A2UI_INTEGRATION_COMPOSE_PAGE.md', 'A2UI_COMPOSE_INTEGRATION.md']) {
    const guide = read(`docs/${file}`);
    assert.match(guide, /(?:OHOS )?纯 Compose[^\n]*(?:不调用|不引入|不依赖)/);
    assert.match(guide, /A2UIOhosRuntime\.install/);
    assert.match(guide, /ComposeSampleWithA2UI[\s\S]*?(?:不是|不等于).*纯 Compose/);
  }
  for (const app of ['NativePage', 'BothPages']) {
    const source = code(appPath(app, 'ets/pages/NativeCardDemoPage.ets'));
    assert.match(source, /A2UISurface/);
    assert.doesNotMatch(source, /Kuikly\(\{|ComposeSampleWithA2UI|DemoDelegate/);
  }
});
