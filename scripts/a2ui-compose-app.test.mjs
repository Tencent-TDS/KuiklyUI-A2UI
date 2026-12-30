import assert from 'node:assert/strict';
import { readFileSync, existsSync, readdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import test from 'node:test';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const read = path => readFileSync(resolve(root, path), 'utf8');
test('current guides and release entry points include the independent Compose path', () => {
  const guide = 'docs/A2UI_INTEGRATION_COMPOSE_PAGE.md';
  for (const path of ['README.md', 'README-zh_CN.md', 'SETUP.md', 'SETUP-zh_CN.md',
    'INTRODUCING_A2UI.md', 'publish/README.md', 'docs/A2UI_INTEGRATION_NATIVE_PAGE.md',
    'docs/A2UI_INTEGRATION_KUIKLY_PAGE.md', 'docs/A2UI_INTEGRATION_BOTH_PAGES.md']) {
    const source = read(path);
    assert.ok(source.includes('A2UI_INTEGRATION_COMPOSE_PAGE.md'), `${path}: missing Compose guide`);
  }
  for (const path of ['README.md', 'README-zh_CN.md', 'SETUP.md', 'SETUP-zh_CN.md', 'README_Internal.md']) {
    const source = read(path);
    for (const entry of ['a2ui-compose', 'androidAppForComposePage', 'iosAppForComposePage']) {
      assert.ok(source.includes(entry), `${path}: missing ${entry}`);
    }
  }
  const source = read(guide);
  for (const entry of ['A2UIComposeController', 'A2UIComposeSurface', 'com.tencent.kuikly.compose.setContent',
    '.tableComponent()', '.chartComponent()', 'scope.writeProperty', 'controller.close()']) {
    assert.ok(source.includes(entry), `${guide}: missing ${entry}`);
  }
  for (const matrix of ['mainline', 'ohos']) {
    assert.ok(read('publish/README.md').includes(`--matrix ${matrix}`));
  }
  assert.match(read('publish/publish_common.sh'), /all\) set -- ":a2ui:\$PUBLISH_TASK" ":a2ui-compose:\$PUBLISH_TASK" ":a2ui-render-android:\$PUBLISH_TASK"/);
});

test('DSL integration guides preserve the business delegator independently of global factories', () => {
  for (const guide of ['A2UI_INTEGRATION_KUIKLY_PAGE', 'A2UI_INTEGRATION_BOTH_PAGES',
    'A2UI_INTEGRATION_COMPOSE_PAGE', 'A2UI_CUSTOM_COMPONENT_GUIDE', 'A2UI_KUIKLY_IMPLEMENTATION_DESIGN']) {
    const source = read(`docs/${guide}.md`);
    assert.match(source, /A2UIRenderRegistration\.register\(/, guide);
    assert.match(source, /(?:原|已有|现有)[^\n]*(?:注册|callback|delegate|通道)/, guide);
    assert.doesNotMatch(source, /KuiklyRenderExtensionRegistry/, guide);
  }
});

const app = 'androidAppForComposePage';
const old = 'androidAppForKuiklyPage';
const java = '/src/main/java/com/tencent/kuikly/a2ui/demo/';
const pages = 'demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/';

function kotlinFiles(path) {
  return readdirSync(resolve(root, path), { withFileTypes: true }).flatMap(entry =>
    entry.isDirectory() ? kotlinFiles(`${path}/${entry.name}`) : entry.name.endsWith('.kt') ? [`${path}/${entry.name}`] : []);
}

function styles(source) {
  const code = source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  return [...code.matchAll(/(?:setPadding\([^\n]+|setTextSize\([^\n]+|textSize\s*=\s*[^\n]+|cornerRadius\s*=\s*[^\n]+|elevation\s*=\s*[^\n]+|setBackgroundColor\([^\n]+|setTextColor\([^\n]+)/g)].map(match => match[0].trim());
}

test('parallel Android apps have separate identities and the shared source/artifact dependency selectors', () => {
  for (const settings of ['settings.gradle.kts', 'settings.2.1.21.gradle.kts']) {
    assert.match(read(settings), /include\(":androidAppForComposePage"\)/);
    assert.match(read(settings), /project\(":androidAppForComposePage"\)\.buildFileName = "build.gradle.kts"/);
  }
  const gradle = read(`${app}/build.gradle.kts`);
  assert.match(gradle, /applicationId = "com.tencent.kuikly.a2ui.demo.composepage"/);
  assert.match(gradle, /A2uiDep\.a2ui\(project\)/);
  assert.match(gradle, /A2uiDep\.a2uiCompose\(project\)/);
  assert.doesNotMatch(gradle, /a2uiRenderAndroid|exoplayer/);
  assert.match(read(`${old}/build.gradle.kts`), /a2uiRenderAndroid/);
});

test('old app no longer owns Compose routes or instrumentation while retaining DSL pages', () => {
  assert.ok(!existsSync(resolve(root, `${old}${java}ComposePageDemoActivity.kt`)));
  assert.ok(!existsSync(resolve(root, `${old}/src/androidTest/java/com/tencent/kuikly/a2ui/demo/A2UIComposeDeviceTest.kt`)));
  assert.doesNotMatch(read(`${old}${java}A2UIDemoActivity.kt`), /ComposePageDemoActivity|COMPOSE_PAGES/);
  assert.doesNotMatch(read(`${old}/src/main/AndroidManifest.xml`), /ComposePageDemoActivity/);
  for (const name of ['A2UISurfaceDSLDemoActivity', 'A2UIComponentTestActivity', 'CustomIconDemoActivity', 'A2UIRpcDemoActivity']) {
    const host = read(`${old}${java}${name}.kt`);
    assert.match(host, /ContextCodeHandler\(\)/, name);
    assert.match(host, /contextCodeHandler\.openPage\(\s*container = container,\s*moduleName = "",[\s\S]*?\bpageName = [^\n]+,\s*pageData =/, name);
    for (const callback of ['onResume', 'onPause', 'onDetach', 'onBackPressed']) {
      assert.match(host, new RegExp(`contextCodeHandler\\.${callback}\\(\\)`), `${name}: ${callback}`);
    }
    assert.match(host, /override fun onBackPressed\(\)\s*\{\s*if\s*\(!contextCodeHandler\.onBackPressed\(\)\)\s*super\.onBackPressed\(\)\s*\}/, name);
    assert.doesNotMatch(host, /KuiklyBaseView|A2UIKuiklyBaseViewSupport|\.wrap\(/, name);
  }
  assert.match(read(`${old}${java}A2UIDemoApplication.kt`), /A2UIAndroidNativeMethodHandler\.install\(this\)/);
});

test('legacy DSL handler injects the original delegate and waits for a cancellable positive size', () => {
  const handler = read(`${old}${java}ContextCodeHandler.kt`)
    .replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  assert.match(handler, /delegate: KuiklyRenderViewBaseDelegatorDelegate/);
  assert.match(handler, /KuiklyRenderViewBaseDelegator\(delegate\)/);
  assert.match(handler, /if \(!closed && !attached && container\.width > 0 && container\.height > 0\)/);
  assert.match(handler, /kuiklyRenderViewDelegator\.onAttach\(\s*container, moduleName, pageName, data, Size\(container\.width, container\.height\)\s*\)/);
  assert.match(handler, /container\.addOnLayoutChangeListener\(layoutListener\)/);
  assert.match(handler, /fun onDetach\(\)\s*\{\s*if \(closed\) return\s*closed = true\s*cancelLayoutListener\(\)/);
  assert.match(handler, /containerView\?\.removeOnLayoutChangeListener\(it\)/);
  assert.match(handler, /registerExternalRenderView\(kuiklyRenderExport: (?:com\.tencent\.kuikly\.core\.render\.android\.)?IKuiklyRenderExport\)\s*\{\s*(?:com\.tencent\.kuikly\.a2ui\.render\.android\.)?A2UIRenderRegistration\.register\(kuiklyRenderExport\)/);
  assert.doesNotMatch(handler, /KuiklyBaseView|A2UIKuiklyBaseViewSupport|\.wrap\(|KuiklyRenderExtensionRegistry/);
});

test('migrated Compose demos are collected behind exactly one home entry and one launcher', () => {
  const home = read(`${app}${java}A2UIDemoActivity.kt`);
  assert.equal((home.match(/ComposeExamplesActivity::class\.java/g) ?? []).length, 1);
  assert.doesNotMatch(home, /ComposePageDemoActivity::class|COMPOSE_PAGES/);
  const activity = read(`${app}${java}ComposePageDemoActivity.kt`);
  const routes = [...activity.matchAll(/"(A2UICompose[^"]+)" to /g)].map(match => match[1]);
  assert.equal(routes.length, 9);
  assert.equal(new Set(routes).size, 9);
  assert.ok(routes.includes('A2UIComposeWeatherDemo'));
  const manifest = read(`${app}/src/main/AndroidManifest.xml`);
  assert.equal((manifest.match(/android.intent.category.LAUNCHER/g) ?? []).length, 1);
  assert.match(manifest, /\.ComposeExamplesActivity/);
});

test('all original non-Compose Activity shells retain visual styling parameters and directory structure', () => {
  for (const name of ['A2UIDemoActivity', 'ComponentDemoActivity', 'CustomFunctionDemoActivity', 'CustomComponentDemoActivity',
    'CustomIconDemoActivity', 'A2UIComponentTestActivity', 'A2UIRpcDemoActivity', 'A2UISurfaceDSLDemoActivity']) {
    const baseline = read(`${old}${java}${name}.kt`);
    const copy = read(`${app}${java}${name}.kt`);
    const baselineUi = name === 'CustomComponentDemoActivity' ? baseline.slice(baseline.indexOf('private fun buildLayout'), baseline.indexOf('// ============================================================', baseline.indexOf('private fun buildLayout'))) : baseline;
    const copyUi = name === 'CustomComponentDemoActivity' ? copy.slice(copy.indexOf('private fun buildLayout')) : copy;
    assert.ok(styles(baselineUi).length > 4, `${name}: visual parameter baseline must not be empty`);
    assert.deepEqual(styles(copyUi), styles(baselineUi), `${name}: Activity styling drift`);
  }
});

test('new app cannot register native A2UI views or navigate to a legacy DSL pager', () => {
  for (const file of kotlinFiles(`${app}/src/main`)) {
    const code = read(file).replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
    assert.doesNotMatch(code, /com\.tencent\.kuikly\.a2ui\.render\.android|A2UIKuiklyBaseViewSupport|A2UIAndroidNativeMethodHandler|A2UIRenderExtension|KuiklyRenderExtensionRegistry|MakeKuiklyComposeNode|A2UISurfaceDSLView/, file);
  }
  const mappings = read(`${app}${java}ComposePageRoutes.kt`);
  for (const name of ['SurfaceDemo', 'CaseList', 'ChartDemo', 'TableDemo', 'RpcDemo', 'CustomDSL']) {
    assert.match(mappings, new RegExp(`"A2UI${name}" to "A2UICompose${name}"`));
    assert.match(read(pages + (name === 'CustomDSL' ? 'A2UIComposeCustomDSLPage.kt' : 'A2UIComposeReplicaPages.kt')), new RegExp(`@Page\\("A2UICompose${name}"\\)`));
  }
});

test('all attached pages are allowlisted Compose DSL implementations', () => {
  const routes = read(`${app}${java}ComposePageRoutes.kt`);
  assert.match(routes, /val replicas: Map<String, String> = mapOf\(/);
  assert.match(routes, /requireNotNull\(replicas\[page\] \?: page\.takeIf/);
  assert.match(routes, /it in replicas\.values \|\| it in ComposePageDemoActivity\.COMPOSE_PAGES/);
  const replicas = [...routes.matchAll(/"A2UI[^\"]+" to "(A2UICompose[^\"]+)"/g)].map(match => match[1]);
  const demos = [...read(`${app}${java}ComposePageDemoActivity.kt`).matchAll(/"(A2UICompose[^\"]+)" to /g)].map(match => match[1]);
  const allowed = [...replicas, ...demos].sort();
  assert.equal(allowed.length, 15);
  assert.equal(new Set(allowed).size, 15);
  const sources = ['A2UIComposeReplicaPages.kt', 'A2UIComposeCustomDSLPage.kt', 'A2UIComposeDemoPages.kt'].map(file => read(pages + file));
  const declarations = sources.flatMap(code => [...code.matchAll(/@Page\("([^\"]+)"\)\s+class\s+\w+\s*:\s*(\w+)/g)]);
  assert.deepEqual(declarations.map(match => match[1]).sort(), allowed);
  declarations.forEach(match => assert.ok(['A2UIComposeReplicaPage', 'A2UIComposeDemoPage'].includes(match[2]), match[1]));
  assert.match(read(pages + 'A2UIComposeReplicaSupport.kt'), /abstract class A2UIComposeReplicaPage\s*:\s*ComposeContainer\(\)/);
  assert.match(read(pages + 'A2UIComposeDemoPages.kt'), /abstract class A2UIComposeDemoPage[^\n]+:\s*ComposeContainer\(\)/);
  for (const file of kotlinFiles(`${app}/src/main`)) {
    const code = read(file).replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
    const attaches = [...code.matchAll(/pageName\s*=\s*([^\n]+)/g)];
    attaches.forEach(match => assert.ok(match[1].startsWith('ComposePageRoutes.resolve('), file));
    const constants = [...code.matchAll(/const val PAGE_NAME = "([^\"]+)"/g)];
    constants.forEach(match => assert.ok(allowed.includes(match[1]), `${file}: ${match[1]}`));
  }
  const home = read(`${app}${java}A2UIDemoActivity.kt`);
  const extras = [...home.matchAll(/putExtra\("a2uiPageName", "([^\"]+)"\)/g)].map(match => match[1]);
  assert.deepEqual(extras, ['A2UIComposeCustomDSL', 'A2UIComposeChartDemo', 'A2UIComposeTableDemo']);
  sources.forEach(code => assert.doesNotMatch(code, /MakeKuiklyComposeNode|A2UISurfaceDSLView|A2UIKuiklyBaseViewSupport|A2UIBridgeManager/));
});

test('Compose App labels never describe the old Kuikly Page host', () => {
  const obsolete = /Kuikly\s*Page|Kuikly\s*页面|Kuikly\s*DSL|\[DSL\]|KRImageView|attachKuiklyPage/i;
  for (const file of kotlinFiles(`${app}/src/main`)) assert.doesNotMatch(read(file), obsolete, file);
  assert.match(read(`${app}/src/main/AndroidManifest.xml`), /android:label="A2UI Compose Page"/);
  for (const name of ['A2UIDemoActivity', 'ComposePageDemoActivity', 'A2UIComponentTestActivity', 'CustomIconDemoActivity']) {
    assert.match(read(`${app}${java}${name}.kt`), /Compose Page/, name);
  }
});

test('replica bodies use direct Compose rendering with original payloads, not simplified fixtures', () => {
  for (const file of ['A2UIComposeReplicaPages.kt', 'A2UIComposeReplicaSupport.kt', 'A2UIComposeCustomDSLPage.kt', 'A2UIComposeReplicaComponents.kt']) {
    const code = read(pages + file);
    assert.doesNotMatch(code, /MakeKuiklyComposeNode|A2UISurfaceDSLView|A2UIComposeDemoFixtures/);
  }
  const support = read(pages + 'A2UIComposeReplicaSupport.kt');
  assert.match(support, /sampleCardEnvelopes\(index, cardKind\(index\)\)/);
  assert.match(support, /A2UIComposeSurface\(controller, modifier\)/);
  assert.match(support, /ownedControllers\.forEach\(A2UIComposeController::close\)/);
  assert.match(read(pages + 'A2UIComposeCustomDSLPage.kt'), /A2UICustomDSLDemo\.initialMessages/);
  assert.match(read(pages + 'A2UIChartDemoPager.kt'), /A2UIComposeReplicaPayloads\.chartInitial/);
  assert.match(read(pages + 'A2UITableDemoPager.kt'), /A2UIComposeReplicaPayloads\.tableInitial/);
});

test('new App assets are synchronized by the existing single source and validated byte-for-byte', () => {
  const sync = read('sync_demo_assets.sh');
  assert.match(sync, /SRC_KUIKLYPAGE="\$SCRIPT_DIR\/androidAppForKuiklyPage\/src\/main\/assets"/);
  assert.match(sync, /for app in ComposePage NativePage; do[\s\S]*?sync_dirs "\$SRC_KUIKLYPAGE" "\$SCRIPT_DIR\/androidAppFor\$app\/src\/main\/assets"/);
  assert.match(read('scripts/check_formal_demo_assets.py'), /ComposePage/);
  assert.match(read('scripts/generate_demo_asset_manifest.py'), /ComposePage/);
  assert.match(read('.gitignore'), /^androidAppForComposePage\/src\/main\/assets\/$/m);
  assert.match(read('build.2.1.21.gradle.kts'), /tasks\.matching \{ it\.name == "preBuild" \}\.configureEach/);
});

test('host callbacks and resource decoding keep explicit scope and cancellation contracts', () => {
  const application = read(`${app}${java}A2UIDemoApplication.kt`);
  assert.match(application, /A2UIComposeDemoPlatform\.attach\(this\)/);
  assert.match(application, /KuiklyRenderCoreContextScheduler\.scheduleTask[\s\S]*A2UIComposeDemoHost\.setDefaultTheme\(tokens\)/);
  assert.match(application, /KuiklyRenderCoreContextScheduler\.scheduleTask \{ A2UIComposeDemoHost\.setColorMode\(mode\) \}/);
  assert.doesNotMatch(application, /A2UIThemeResolver\(\)\.patch\(tokens\)/);
  const host = read(pages + 'A2UIComposeDemoHost.kt');
  assert.doesNotMatch(host.slice(host.indexOf('fun configure(controller:')), /setDefaultTheme|setColorMode/);
  assert.doesNotMatch(read(pages + 'A2UIComposeReplicaSupport.kt'), /controller\.runtime\.setTheme\(tokens\)/);
  assert.match(read(pages + 'A2UIComposeDemoHost.kt'), /controller\.runtime\.customFunctionInvoker = invokeFunction/);
  const platform = read('demo/src/androidMain/kotlin/com/tencent/kuikly/a2ui/demo/pages/A2UIComposeDemoPlatform.kt');
  assert.match(platform, /manageAudioFocus = true/);
  assert.match(platform, /assets\.open\(path\)/);
  assert.match(platform, /bitmap\.recycle\(\)/);
});
