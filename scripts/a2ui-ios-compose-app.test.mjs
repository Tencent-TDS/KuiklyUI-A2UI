import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';

const root = path.resolve(import.meta.dirname, '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const sources = fs.readdirSync(path.join(root, 'iosAppForComposePage/Sources')).filter(file => file.endsWith('.swift'));

test('Compose iOS app has a standalone target with unified pods and preserved resource folders', () => {
  const project = read('iosAppForComposePage/project.yml');
  const pods = read('iosAppForComposePage/Podfile');
  assert.match(project, /name: A2UIComposeApp/);
  assert.match(project, /com\.tencent\.kuikly\.a2ui\.demo\.composepage/);
  for (const dir of ['v1_0', 'a2ui_components', 'a2ui_custom_components', 'a2ui_custom_functions', 'a2ui_icons']) {
    assert.match(project, new RegExp(`Resources/${dir}\\n\\s+type: folder\\n\\s+buildPhase: resources`));
  }
  assert.match(pods, /require_relative '\.\.\/scripts\/lib\/kuikly_cocoapods'/);
  assert.match(pods, /pod 'a2ui_demo', :path => '\.\.\/demo'/);
  assert.doesNotMatch(pods, /OpenKuiklyA2UIIOSRender|A2UIRuntime|A2UIIOSRuntime|pod\s+['"](?:a2ui|A2UICore)['"]/);
  assert.equal([...pods.matchAll(/^\s*pod\s+['"]a2ui_demo['"]/gm)].length, 1);
});

test('Every iOS route resolves to a real ComposeContainer implementation, never the old Compose bridge', () => {
  const routes = read('iosAppForComposePage/Sources/ComposePageRoutes.swift');
  const pages = [...new Set([...routes.matchAll(/"(A2UICompose\w+)"/g)].map(match => match[1]))];
  assert.equal(pages.length, 15);
  const dir = 'demo/src/commonMain/kotlin/com/tencent/kuikly/a2ui/demo/pages';
  const contents = fs.readdirSync(path.join(root, dir)).filter(file => file.endsWith('.kt')).map(file => read(`${dir}/${file}`)).join('\n');
  for (const page of pages) {
    const match = contents.match(new RegExp(`@Page\\("${page}"\\)\\s*class\\s+\\w+\\s*:\\s*(\\w+)`));
    assert.ok(match, page);
    assert.ok(['A2UIComposeDemoPage', 'A2UIComposeReplicaPage'].includes(match[1]), `${page}: ${match[1]}`);
  }
  assert.match(contents, /abstract class A2UIComposeReplicaPage : ComposeContainer\(\)/);
  assert.match(contents, /abstract class A2UIComposeDemoPage[^\n]*: ComposeContainer\(\)/);
  assert.doesNotMatch(routes, /ComposeSampleWithA2UI/);
});

test('All iOS A2UI content hosts pass through the Compose whitelist and have no legacy renderer dependency', () => {
  for (const source of sources) {
    const code = read(`iosAppForComposePage/Sources/${source}`);
    assert.doesNotMatch(code, /OpenKuiklyA2UIIOSRender|A2UISurfaceView|A2UIKuiklyRenderViewSupport|A2UIIOSRuntime|KRImageView|Kuikly Page|KuiklyPage/);
    if (code.includes('KuiklyRenderViewControllerBaseDelegator(')) {
      assert.match(code, /ComposePageRoutes\.resolve/);
      assert.match(code, /A2UIComposeRenderViewSupport\.prepare/);
    }
  }
});

test('Compose examples have one menu entry and are removed from the old iOS app', () => {
  const list = read('iosAppForComposePage/Sources/A2UIDemoListViewController.swift');
  assert.equal([...list.matchAll(/build: \{ ComposeDemoListViewController\(\) \}/g)].length, 1);
  assert.doesNotMatch(read('iosAppForKuiklyPage/Sources/A2UIDemoListViewController.swift'), /ComposePageDemoViewController|纯 Compose renderer/);
  assert.doesNotMatch(read('iosAppForKuiklyPage/Sources/AppDelegate.swift'), /A2UI_COMPOSE_TEST_PAGE/);
  assert.doesNotMatch(read('iosAppForKuiklyPage/project.yml'), /A2UIComposeUITests/);
  assert.ok(!fs.existsSync(path.join(root, 'iosAppForKuiklyPage/Sources/ComposePageDemoViewController.swift')));
});

test('Copied function, component and case-list UIKit layouts preserve original dimensions', () => {
  for (const [legacy, compose] of [['A2UIComponentTestKuiklyPage', 'A2UIComponentTestComposePage'], ['CustomFunctionKuiklyDemo', 'CustomFunctionComposeDemo'], ['CustomComponentKuiklyDemo', 'CustomComponentComposeDemo'], ['CustomIconKuiklyDemo', 'CustomIconComposeDemo']]) {
    const before = read(`iosAppForKuiklyPage/Sources/${legacy}ViewController.swift`);
    const after = read(`iosAppForComposePage/Sources/${compose}ViewController.swift`);
    const layout = code => code.split('\n').filter(line => /constraint\(|constraint\(equalTo|UIFont|backgroundColor|rowHeight|cornerRadius|borderWidth|borderColor/.test(line)).map(line => line.trim());
    assert.deepEqual(layout(after), layout(before), compose);
  }
});

test('Resource synchronization and validators include the Compose iOS app', () => {
  const sync = read('sync_demo_assets.sh');
  assert.match(sync, /IOS_COMPOSE_DIR="\$SCRIPT_DIR\/iosAppForComposePage\/Resources"/);
  assert.match(sync, /sync_dirs "\$SRC_KUIKLYPAGE" "\$IOS_COMPOSE_DIR"/);
  assert.match(sync, /for app in ComposePage KuiklyPage NativePage BothPages Test; do/);
  assert.match(read('scripts/check_formal_demo_assets.py'), /"ComposePage", "KuiklyPage", "NativePage"/);
  assert.match(read('scripts/generate_demo_asset_manifest.py'), /"ComposePage", "KuiklyPage", "NativePage", "BothPages", "Test"/);
});
