import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { test } from 'node:test';

const root = fileURLToPath(new URL('../', import.meta.url));
const read = (name) => fs.readFileSync(path.join(root, name), 'utf8');
const code = (name) => read(name).replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
const forbiddenDependency = /a2ui-compose|KuiklyDep\.compose\s*\(|(?:api|implementation|compileOnly)\s*\(\s*["'][^"']*(?:compose|:demo)|(?:kotlin\s*\(\s*["']plugin\.compose|id\s*\(\s*["']org\.jetbrains\.compose)/;

function kotlinFiles(directory) {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const file = path.join(directory, entry.name);
    return entry.isDirectory() ? kotlinFiles(file) : entry.name.endsWith('.kt') ? [file] : [];
  });
}

test('A2UI 与 Android native renderer 的所有构建变体不强制依赖 Compose 或 demo', () => {
  for (const directory of ['a2ui', 'a2ui-render-android']) {
    const builds = fs.readdirSync(path.join(root, directory)).filter((file) => /^build.*\.gradle\.kts$/.test(file));
    assert.ok(builds.length > 0, directory);
    for (const file of builds) assert.doesNotMatch(code(`${directory}/${file}`), forbiddenDependency, `${directory}/${file}`);
  }
});

test('共享 A2UI 源码不暴露或导入 Compose 类型', () => {
  const files = kotlinFiles(path.join(root, 'a2ui/src'));
  assert.ok(files.length > 0);
  for (const file of files) {
    if (file.includes(`${path.sep}commonTest${path.sep}`) || file.includes(`${path.sep}androidUnitTest${path.sep}`)) continue;
    assert.doesNotMatch(fs.readFileSync(file, 'utf8'), /^\s*import\s+(?:androidx|org\.jetbrains|com\.tencent\.kuikly)\.compose\b|@Composable\b/gm, path.relative(root, file));
  }
});

test('native-only Android 接入不通过 Compose 业务 demo 传递依赖', () => {
  const build = code('androidAppForNativePage/build.gradle.kts');
  assert.doesNotMatch(build, forbiddenDependency);
  assert.match(build, /A2uiDep\.a2ui\(project\)/);
  assert.match(build, /A2uiDep\.a2uiRenderAndroid\(project\)/);
});

test('native 与 embedded DSL 保留原宿主入口', () => {
  const bridge = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/A2UIDSLBridge.kt');
  assert.match(bridge, /private val externalHost: A2UIHost\? = null/);
  assert.match(bridge, /if \(externalHost != null\)[\s\S]*?activeHost = externalHost/);
  assert.match(bridge, /PagerManager\.createPager\(instanceId,/);
  assert.match(bridge, /applier = A2UIApplier\(activeHost\)/);
  const manager = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/bridge/A2UIBridgeManager.kt');
  assert.match(manager, /A2UIDSLBridge\(instanceId, nativeBridge, catalogs = catalogs\)/);
});

test('DSL Surface 卸载先注销路由再释放自己的 bridge', () => {
  const surface = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/embed/A2UISurfaceDSLView.kt');
  const remove = surface.slice(surface.indexOf('override fun willRemoveFromParentView()'), surface.indexOf('// === Imperative API'));
  assert.ok(remove.includes('unregisterDslBridge(instanceId)'));
  assert.ok(remove.indexOf('unregisterDslBridge(instanceId)') < remove.indexOf('bridge.destroy()'));
  assert.doesNotMatch(remove, /PagerManager\.destroyPager/);
});

test('共享组件图与后端无关，旧 Projection 只接线不重复构图', () => {
  const directory = path.join(root, 'a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/runtime');
  const files = kotlinFiles(directory);
  assert.ok(files.length > 0);
  for (const file of files) {
    const text = fs.readFileSync(file, 'utf8');
    assert.doesNotMatch(text, /^\s*import\s+com\.tencent\.kuikly\.(?:core|compose)\b|^\s*import\s+com\.tencent\.kuikly\.a2ui\.(?:dsl|bridge|views)\b/gm, path.relative(root, file));
    const semanticDependencies = new Set(['A2UIActionDispatcher', 'A2UICommandKind', 'A2UIDataChange', 'A2UIEvaluationContext', 'A2UIJsonValue', 'A2UIProtocolDecoder', 'A2UIReactiveEngine', 'A2UIRpcAdapter', 'A2UISurfaceModel', 'A2UIUpdateOrigin', 'A2UIValueEngine']);
    for (const [, symbol] of text.matchAll(/^\s*import\s+com\.tencent\.kuikly\.a2ui\.adapter\.([^\s;]+)/gm)) {
      assert.ok(semanticDependencies.has(symbol), `Non-semantic adapter dependency: ${symbol}`);
    }
    assert.doesNotMatch(text, /\b(?:A2UIComponentProjection|A2UIProtocolAdapter|A2UIExtensionRegistry|A2UICustomViewRegistry|DeclarativeBaseView|ComposeScene|idToTag|parentTag)\b/, path.relative(root, file));
  }
  const graph = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/runtime/A2UIComponentGraph.kt');
  assert.match(graph, /resolveCatalog:\s*\(Map<String, Any\?>\)\s*->\s*String/);
  assert.match(graph, /hasImplementation:\s*\(catalogId: String, componentType: String\)\s*->\s*Boolean/);
  const projection = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProjectionStructure.kt');
  assert.match(projection, /A2UIComponentGraphBuilder\.build\(/);
  assert.doesNotMatch(projection, /fun\s+(?:attach|checkCycle)\s*\(/);
});

test('模板身份/Pointer 使用共享规则，能力门面不直接查询 DSL/native 注册表', () => {
  const templates = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProjectionTemplates.kt');
  for (const method of ['inputs', 'rootScope', 'itemScope', 'childScope', 'instanceId', 'originalId', 'canReuse', 'inlineBinding']) {
    assert.ok(templates.includes(`A2UITemplateSemantics.${method}(`), method);
  }
  const dataPath = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIDataPath.kt');
  assert.match(dataPath, /A2UIDataPointer\.resolve\(path, scopePath\)/);
  assert.doesNotMatch(dataPath, /fun\s+(?:decodeSegment|encodeSegment)\s*\(/);
  const capabilities = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/capability/A2UICapabilityRegistry.kt');
  assert.doesNotMatch(capabilities, /\b(?:A2UICustomViewRegistry|A2UIExtensionRegistry)\b/);
  assert.match(capabilities, /fun forRenderer\(components: Map<String, Set<String>>\)/);
  const projection = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIComponentProjection.kt');
  assert.match(projection, /catalogs\.hasComponentImplementation\(catalogId, componentType\)/);
});

test('Compose UI状态与资源按实例生命周期管理，不持有挂载对象', () => {
  const root = 'a2ui-compose/src/commonMain/kotlin/com/tencent/kuikly/a2ui/compose/';
  const controller = code(`${root}A2UIComposeController.kt`);
  assert.match(controller, /uiStates\.reconcile\(snapshot\)/);
  assert.match(controller, /resources\.reconcile\(snapshot\)/);
  assert.ok(controller.indexOf('closed = true') < controller.indexOf('runtime.close()'));
  assert.match(controller, /resources\.clear\(\)/);
  const ui = code(`${root}A2UIComposeUiState.kt`);
  assert.match(ui, /entries\.keys\.retainAll\(live\)/);
  assert.match(ui, /previous\.inputs != inputs/);
  assert.doesNotMatch(ui, /(?:mutableMapOf|mutableSetOf)<[^>]*(?:LazyListState|Painter|Context|View|Job)/);
  const scope = code(`${root}A2UIComposeSurface.kt`);
  assert.match(scope, /DisposableEffect\(controller, node\.handle, key, inputs\)/);
  assert.match(scope, /onDispose \{ lease\.cancel\(\) \}/);
  const resources = code(`${root}A2UIComposeResources.kt`);
  assert.match(resources, /dispatch\s*\{[\s\S]*task in tasks && owner in live/);
  assert.match(resources, /task\.lease\.invalidate\(\)/);
  assert.match(resources, /!clearing && !cancelling && owner in live/);
  const components = code(`${root}A2UIComposeStandardComponents.kt`);
  assert.match(components, /key\(scope\.node\.handle, props\["url"\]\)/);
  assert.match(components, /retainedState\(tabKey\)/);
  const layout = code(`${root}A2UIComposeLayout.kt`);
  assert.match(components, /"List" -> ComposeList\(scope\)/);
  assert.match(layout, /val absolute = scope\.node\.children\.indices\.filter \{ absoluteChild\(scope\.childProperties\(it\)\) \}/);
  assert.match(layout, /val flow = scope\.node\.children\.indices\.filter \{ it !in absolute \}/);
  assert.match(layout, /val flowIds = flow\.map \{ scope\.node\.children\[it\] \}/);
  assert.match(layout, /rememberScrollState\(verticalListKey, flowIds\)/);
  assert.match(layout, /rememberScrollState\(horizontalListKey, flowIds\)/);
  assert.match(layout, /key\(horizontal, lazy\)/);
  assert.match(scope, /DisposableEffect\(controller, node\.handle\)[\s\S]*mounts\.acquire\(node\.handle, owner\)[\s\S]*onDispose \{ controller\.mounts\.release\(node\.handle, owner\) \}/);
});

test('旧Adapter与语义后端共用依赖扫描和模板完整性', () => {
  const root = 'a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/';
  const projection = code(`${root}adapter/A2UIComponentProjection.kt`);
  const properties = code(`${root}runtime/A2UISemanticProperties.kt`);
  assert.match(projection, /values\.dependencies\(value\)/);
  assert.match(projection, /extractDataPaths\(value: Any\?\): Set<String> = values\.paths\(value\)/);
  assert.match(properties, /paths\(value: Any\?\): Set<String> = values\.paths\(value\)/);
  assert.match(code(`${root}adapter/A2UIValueEngine.kt`), /A2UIExpressionDependencies\.scan\(/);
  assert.doesNotMatch(projection, /fun (?:containsCall|absoluteCondition)\(/);
  for (const file of ['adapter/A2UIProjectionTemplates.kt', 'runtime/A2UISemanticTree.kt']) {
    assert.match(code(root + file), /A2UITemplateSemantics\.isComplete\(/);
  }
});

test('语义运行时真实组装共享能力，旧动作和 writer 委托同一算法', () => {
  const runtime = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/runtime/A2UISemanticRuntime.kt');
  const session = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/runtime/A2UIRuntimeSession.kt');
  const legacy = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIProtocolAdapter.kt');
  for (const component of ['A2UISurfaceModel', 'A2UIProtocolDecoder', 'A2UIValueEngine', 'A2UIReactiveEngine', 'A2UIRpcAdapter', 'A2UIInstanceLifecycle', 'A2UITemplateMaterializations']) {
    assert.ok(session.includes(`${component}(`), component);
    if (component === 'A2UIReactiveEngine') {
      assert.match(runtime, /private var reactive\s+get\(\) = session\.reactive\s+set\(value\) \{ session\.reactive = value \}/);
    } else {
      assert.ok(!runtime.includes(`${component}(`), `Duplicate runtime constructor: ${component}`);
    }
    assert.ok(!legacy.includes(`${component}(`), `Duplicate legacy constructor: ${component}`);
  }
  assert.match(runtime, /A2UIRuntimeSession\(catalogs, clock, dispatch\)/);
  assert.match(legacy, /A2UIRuntimeSession\(catalogs/);
  for (const component of ['A2UISemanticTree', 'A2UIPropertyWriterBindings']) {
    assert.ok(runtime.includes(`${component}(`) || runtime.includes(`${component}<`), component);
  }
  assert.match(runtime, /fun applyMessage\(message: Map<String, Any\?>\)/);
  assert.match(runtime, /A2UIComponentGraphBuilder\.build\(/);
  assert.match(runtime, /reactive\.impact\(it\)/);
  assert.match(session, /val epoch = generation/);
  assert.match(session, /epoch == generation && id == model\.surfaceId/);
  assert.match(session, /generation\+\+[\s\S]*rpc\.markSurfaceClosed\(active\)[\s\S]*rpcDispatcher\.cancelAll/);
  assert.match(runtime, /session\.endSurface\(null\)/);
  assert.match(legacy, /session\.endSurface\((?:deletedId|null)\)/);
  const controller = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UIInteractionController.kt');
  assert.match(controller, /A2UIActionDispatcher\(values\)\.prepare\(/);
  assert.doesNotMatch(controller, /formatActionTimestamp\(/);
  const bindings = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/adapter/A2UICustomPropertyBindings.kt');
  assert.match(bindings, /A2UIPropertyWriterBindings<Int>/);
  assert.doesNotMatch(bindings, /nextToken|private fun isJson/);
  const snapshot = read('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/runtime/A2UISemanticSnapshot.kt');
  assert.doesNotMatch(snapshot, /A2UIMessage|DeclarativeBaseView|Modifier|@Composable|parentTag|viewName/);
});

test('Compose 后端直渲染且仅正向依赖共享运行时，不创建 DSL/独立宿主', () => {
  const files = kotlinFiles(path.join(root, 'a2ui-compose/src/commonMain/kotlin'));
  assert.ok(files.length > 0);
  for (const file of files) {
    const source = fs.readFileSync(file, 'utf8');
    assert.doesNotMatch(source, /\b(?:A2UISurfaceDSLView|A2UIDSLBridge|MakeKuiklyComposeNode|DeclarativeBaseView|ComposeScene|PagerManager|measureContentHeight|A2UIApplier|setFrameToRenderView)\b/, path.relative(root, file));
    assert.doesNotMatch(source, /^\s*import\s+(?:androidx\.compose\.(?:ui|foundation|material)|com\.tencent\.kuikly\.a2ui\.(?:dsl|bridge|views))\b/gm, path.relative(root, file));
  }
  const controller = read('a2ui-compose/src/commonMain/kotlin/com/tencent/kuikly/a2ui/compose/A2UIComposeController.kt');
  assert.match(controller, /A2UISemanticRuntime\(registry\.capabilities\(\)/);
  assert.match(controller, /Snapshot\.withMutableSnapshot/);
  assert.match(controller, /mutableStateOf/);
  for (const file of ['build.2.1.21.gradle.kts', 'build.2.0.ohos.gradle.kts']) {
    const build = read(`a2ui-compose/${file}`);
    assert.match(build, /api\(A2uiDep\.a2ui\(project\)\)/);
    assert.match(build, /api\(KuiklyDep\.compose\(project\)\)/);
    assert.doesNotMatch(build, /a2ui-render|compose\.material|compose\.ui|compose\.foundation/);
  }
});

test('BothPages 三入口导航沿用 Kuikly 宿主并释放自己的资源', () => {
  const activity = code('androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/A2UIDemoActivity.kt');
  for (const name of ['KuiklyPageCardActivity', 'NativePageCardActivity', 'ComposePageCardActivity']) {
    assert.ok(activity.includes(`${name}::class.java`), name);
  }
  const manifest = read('androidAppForBothPages/src/main/AndroidManifest.xml');
  assert.match(manifest, /android:name="\.ComposePageCardActivity" android:exported="false"/);
  const host = code('androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/ComposePageCardActivity.kt');
  assert.match(host, /KuiklyBaseView\(this\)/);
  assert.doesNotMatch(host, /A2UIKuiklyBaseViewSupport|\.wrap\(/);
  const dslHost = code('androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/KuiklyPageCardActivity.kt');
  assert.match(dslHost, /ContextCodeHandler\(\)/);
  assert.match(dslHost, /contextCodeHandler\.openPage\(\s*container = container,\s*moduleName = "",[\s\S]*?\bpageName = [^\n]+,\s*pageData =/);
  for (const callback of ['onResume', 'onPause', 'onDetach', 'onBackPressed']) {
    assert.match(dslHost, new RegExp(`contextCodeHandler\\.${callback}\\(\\)`), callback);
  }
  assert.match(dslHost, /override fun onBackPressed\(\)\s*\{\s*if\s*\(!contextCodeHandler\.onBackPressed\(\)\)\s*super\.onBackPressed\(\)\s*\}/);
  assert.doesNotMatch(dslHost, /KuiklyBaseView|A2UIKuiklyBaseViewSupport|\.wrap\(/);
  assert.match(code('androidAppForBothPages/src/main/java/com/tencent/kuikly/a2ui/demo/A2UIDemoApplication.kt'),
    /A2UIAndroidNativeMethodHandler\.install\(this\)/);
  assert.match(host, /pageName = "A2UIComposeCoexistence"/);
  assert.match(host, /if \(!destroyed\)/);
  assert.match(host, /renderView\?\.onDetach\(\)/);
  assert.doesNotMatch(host, /MakeKuiklyComposeNode|A2UISurfaceDSLView|androidx\.compose/);
});

test('两份 DSL 业务 handler 保留原 delegate、SDK 生命周期与可取消布局等待', () => {
  const handlers = ['androidAppForKuiklyPage', 'androidAppForBothPages'].map((app) =>
    code(`${app}/src/main/java/com/tencent/kuikly/a2ui/demo/ContextCodeHandler.kt`));
  assert.equal(handlers[0].replace(/\s+/g, ' ').trim(), handlers[1].replace(/\s+/g, ' ').trim(),
    '两份 demo handler 必须保持相同语义');
  for (const handler of handlers) {
    assert.match(handler, /delegate: KuiklyRenderViewBaseDelegatorDelegate/);
    assert.match(handler, /KuiklyRenderViewBaseDelegator\(delegate\)/);
    assert.match(handler, /fun openPage\(container: ViewGroup, moduleName: String, pageName: String, pageData: Map<String, Any>\)/);
    assert.match(handler, /check\(!closed\)/);
    assert.match(handler, /check\(!opened\)/);
    assert.match(handler, /val data = pageData\.toMap\(\)/);
    assert.match(handler, /if \(!closed && !attached && container\.width > 0 && container\.height > 0\)\s*\{\s*cancelLayoutListener\(\)/);
    assert.match(handler, /kuiklyRenderViewDelegator\.onAttach\(\s*container, moduleName, pageName, data, Size\(container\.width, container\.height\)\s*\)/);
    assert.match(handler, /View\.OnLayoutChangeListener \{[^\n]*attachWhenMeasured\(\)/);
    assert.match(handler, /container\.addOnLayoutChangeListener\(layoutListener\)\s*attachWhenMeasured\(\)/);
    for (const callback of ['onResume', 'onPause']) {
      assert.ok(handler.includes(`if (!closed) kuiklyRenderViewDelegator.${callback}()`), callback);
    }
    assert.match(handler, /fun onBackPressed\(\): Boolean = !closed && attached && kuiklyRenderViewDelegator\.onBackPressed\(\)/);
    assert.match(handler, /fun onDetach\(\)\s*\{\s*if \(closed\) return\s*closed = true\s*cancelLayoutListener\(\)/);
    assert.match(handler, /if \(attached\) kuiklyRenderViewDelegator\.onDetach\(\)/);
    assert.match(handler, /renderView\?\.let \{ \(it\.parent as\? ViewGroup\)\?\.removeView\(it\) \}/);
    assert.match(handler, /renderView = null\s*containerView = null\s*attached = false/);
    assert.match(handler, /fun cancelLayoutListener\(\)\s*\{\s*layoutListener\?\.let \{ containerView\?\.removeOnLayoutChangeListener\(it\) \}\s*layoutListener = null/);
    assert.match(handler, /override fun registerExternalRenderView\(kuiklyRenderExport: (?:com\.tencent\.kuikly\.core\.render\.android\.)?IKuiklyRenderExport\)\s*\{\s*(?:com\.tencent\.kuikly\.a2ui\.render\.android\.)?A2UIRenderRegistration\.register\(kuiklyRenderExport\)/);
    assert.doesNotMatch(handler, /KuiklyBaseView|A2UIKuiklyBaseViewSupport|\.wrap\(|KuiklyRenderExtensionRegistry/);
  }
});

test('Applier 仅协调职责模块，属性阶段与状态所有权不退化', () => {
  const root = 'a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/dsl/';
  const facade = code(`${root}A2UIApplier.kt`);
  assert.ok(facade.split('\n').length <= 250);
  for (const name of ['A2UIViewRuntime', 'A2UIPropertyPipeline', 'A2UITextRenderer', 'A2UIControlRenderer', 'A2UIMediaRenderer', 'A2UIEventBindings', 'A2UIAppliedState', 'A2UILayoutEffects']) {
    assert.ok(facade.includes(`${name}(`), name);
  }
  assert.doesNotMatch(facade, /mutable(?:Map|Set|List)Of|\bwhen\s*\(view\)|\.attr\s*\{|\.event\s*\{|fun\s+(?:apply\w*Props|collectSubtree|restoreGap|addGap)\s*\(/);
  const pipeline = code(`${root}A2UIPropertyPipeline.kt`);
  const common = pipeline.indexOf('applyCommonProps(view, props)');
  const dispatch = pipeline.indexOf('when (view)', common);
  const layout = pipeline.indexOf('text.enqueueCorrections(view, props)', dispatch);
  const event = pipeline.indexOf('bindings.applyComposite(view, eventProps)', layout);
  assert.ok(common >= 0 && dispatch > common && layout > dispatch && event > layout);
  assert.doesNotMatch(pipeline, /mutable(?:Map|Set|List)Of/);
  const state = code(`${root}A2UIAppliedState.kt`);
  assert.match(state, /current\?\.get\(property\) == token/);
  assert.match(state, /host\.registry\.getView\(tag\) === view/);
  assert.match(state, /finally/);
  for (const name of ['A2UIViewRuntime', 'A2UIAppliedState', 'A2UILayoutEffects', 'A2UIEventBindings']) {
    assert.doesNotMatch(code(`${root}${name}.kt`), /:\s*A2UIApplier\b|\bA2UIApplier\s*\(/);
  }
});

test('iOS BothPages 第三入口复用现framework并保留旧默认页', () => {
  const list = code('iosAppForBothPages/Sources/A2UIDemoListViewController.swift');
  assert.match(list, /build: \{ KuiklyPageCardViewController\(\) \}/);
  assert.match(list, /build: \{ NativePageCardViewController\(\) \}/);
  assert.match(list, /pageName: "A2UIComposeCoexistence"/);
  const host = code('iosAppForBothPages/Sources/KuiklyPageCardViewController.swift');
  assert.match(host, /init\(pageName: String = "A2UISurfaceDemo"/);
  assert.doesNotMatch(host, /prepareForKuiklyPageHosting|isPageExist|KuiklyRenderExtensionRegistry/);
  assert.match(host, /A2UIIOSRuntime\.prepare\(frameworkName: "A2UIDemo"\)\s*\{\s*callback\("A2UIDemo", nil\)/);
  assert.match(host, /KuiklyRenderViewControllerBaseDelegator\([\s\S]*pageName: pageName/);
});

test('Chart 解析和控件算法保持共享，无后端类型泄漏', () => {
  const model = code('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/components/chart/A2UIChartModel.kt');
  assert.doesNotMatch(model, /import com\.tencent\.kuikly\.(?:compose|core|chart)/);
  const legacy = code('a2ui/src/commonMain/kotlin/com/tencent/kuikly/a2ui/extensions/chart/A2UIChartData.kt');
  for (const name of ['slices', 'series', 'radar']) assert.ok(legacy.includes(`A2UIChartModel.${name}(`), name);
  const controls = code('a2ui-compose/src/commonMain/kotlin/com/tencent/kuikly/a2ui/compose/A2UIComposeStandardComponents.kt');
  assert.ok(controls.includes('A2UIChoiceValues.selection('));
  assert.ok(controls.includes('A2UIDateTimeValues.pickerValue('));
});

test('Compose 组件与平台音频引擎不回退到 native View 或旧 DSL renderer', () => {
  for (const file of kotlinFiles(path.join(root, 'a2ui-compose/src'))) {
    if (file.includes(`${path.sep}commonTest${path.sep}`)) continue;
    const text = fs.readFileSync(file, 'utf8');
    assert.doesNotMatch(text, /^\s*import\s+(?:android\.(?:view|widget)|com\.tencent\.kuikly\.core\.view|com\.tencent\.kuikly\.a2ui\.(?:dsl|views|bridge))\b/gm, path.relative(root, file));
    assert.doesNotMatch(text, /\b(?:AndroidView|PlayerView|DeclarativeBaseView|A2UISurfaceDSLView|A2UIApplier)\b/, path.relative(root, file));
  }
});

test('iOS Native/DSL 示例在 AppDelegate 安装一次且不增加重复 Kotlin framework', () => {
  for (const app of ['iosAppForKuiklyPage', 'iosAppForBothPages']) {
    const delegate = code(`${app}/Sources/AppDelegate.swift`);
    assert.equal([...delegate.matchAll(/A2UIIOSRuntime\.install\(\)/g)].length, 1, app);
    assert.match(delegate, /A2UIIOSRuntime\.install\(\)\s+CustomComponentDemoViewController\.install\(\)\s+CustomFunctionDemoViewController\.install\(\)/);
    if (app === 'iosAppForBothPages') {
      assert.match(delegate, /A2UISurfaceView\.frameworkName = "A2UIDemo"\s+A2UIIOSRuntime\.install\(\)/);
    } else {
      assert.doesNotMatch(delegate, /A2UISurfaceView\.frameworkName/);
    }
    assert.doesNotMatch(delegate, /A2UIIOSRuntime\.install\([^)]*[^)\s][^)]*\)/);
    const pods = read(`${app}/Podfile`).replace(/^\s*#.*$/gm, '');
    assert.equal([...pods.matchAll(/^\s*pod\s+['"]a2ui_demo['"]/gm)].length, 1, app);
    assert.doesNotMatch(pods, /pod\s+['"](?:a2ui|A2UICore|A2UIRuntime)['"]/);
    for (const file of fs.readdirSync(path.join(root, app, 'Sources')).filter(file => file.endsWith('.swift') && file !== 'AppDelegate.swift')) {
      assert.doesNotMatch(read(`${app}/Sources/${file}`), /prepareForKuiklyPageHosting|A2UIIOSRuntime\.install/, `${app}/${file}`);
    }
  }
});

test('四个 iOS DSL VC 保留原 delegator、framework callback 与完整生命周期', () => {
  const hosts = [
    'iosAppForKuiklyPage/Sources/A2UISurfaceDSLDemoViewController.swift',
    'iosAppForKuiklyPage/Sources/A2UIComponentTestKuiklyPageViewController.swift',
    'iosAppForKuiklyPage/Sources/CustomIconKuiklyDemoViewController.swift',
    'iosAppForBothPages/Sources/KuiklyPageCardViewController.swift',
  ];
  for (const file of hosts) {
    const host = code(file);
    assert.match(host, /private var delegator: KuiklyRenderViewControllerBaseDelegator\?/);
    assert.match(host, /let d = KuiklyRenderViewControllerBaseDelegator\(\s*pageName: (?:Self\.)?pageName,\s*pageData:/);
    assert.match(host, /d\.delegate = self\s+delegator = d\s+d\.viewDidLoad\(with: container\)/);
    assert.match(host, /func fetchContextCode\(withPageName pageName: String,[\s\S]*?callback\((?:"A2UIDemo"|Self\.frameworkName), nil\)/);
    if (host.includes('Self.frameworkName')) assert.match(host, /private static let frameworkName = "A2UIDemo"/);
    for (const lifecycle of ['viewDidLayoutSubviews', 'viewWillAppear', 'viewDidAppear', 'viewWillDisappear', 'viewDidDisappear']) {
      assert.match(host, new RegExp(`override func ${lifecycle}\\([^)]*\\)\\s*\\{\\s*super\\.${lifecycle}\\([^)]*\\)\\s*delegator\\?\\.${lifecycle}\\(\\)`), `${file}: ${lifecycle}`);
    }
    assert.doesNotMatch(read(file), /prepareForKuiklyPageHosting|isPageExist|triggerRegisterPages|A2UIIOSRuntime\.install/);
  }
});

test('iOS hosting 测试保持真实 fixture/callback 并覆盖重复安装、catalog动态变化和Native先初始化', () => {
  const tests = code('iosAppForKuiklyPage/Tests/A2UICatalogHostingTests.swift');
  assert.match(tests, /override func setUp\(\)[\s\S]*?A2UIIOSRuntime\.install\(\)/);
  assert.doesNotMatch(tests, /prepareForKuiklyPageHosting|isPageExist|A2UISurfaceView\.frameworkName\s*=/);
  assert.equal([...tests.matchAll(/nativeSurface\.initSurface\([^\n]*frameworkName: "A2UIDemo"\)/g)].length, 2);
  assert.match(tests, /Bundle\.main\.url\(forResource: "1_my_view", withExtension: "json", subdirectory: "a2ui_custom_components\/02_my_view"\)/);
  assert.match(tests, /func onPageLoadComplete\([^)]*\)\s*\{\s*XCTAssertTrue\(isSucceed\)\s*XCTAssertNil\(error\)\s*pageLoaded = isSucceed/);
  assert.match(tests, /func testRepeatedInstallationPreservesCatalogRegistration\(\)[\s\S]*?registerBusinessView\(\)\s+A2UIIOSRuntime\.install\(\)\s+A2UIIOSRuntime\.install\(\)/);
  assert.match(tests, /func testCatalogRegistrationChangesApplyToSubsequentContexts\(\)[\s\S]*?unregisterCatalogRenderView[\s\S]*?XCTAssertEqual\(creationCount, registeredCreationCount\)[\s\S]*?registerBusinessView\(\)/);
  assert.match(tests, /func testBusinessPageOpensAfterNativeSurfaceInitializesKotlin\(\)[\s\S]*?nativeSurface\.initSurface\([\s\S]*?nativeSurface\.writeStream\([\s\S]*?nativeSurface\.finishStream\(\)[\s\S]*?try mount\(messages: messages\)/);
  const nativeFirst = tests.slice(tests.indexOf('func testNativeCoreInitializationDoesNotRequireBusinessPagePreheat()'), tests.indexOf('func testBusinessPageOpensAfterNativeSurfaceInitializesKotlin()'));
  assert.match(nativeFirst, /nativeSurface\.initSurface\([\s\S]*?A2UIRenderHelper\.perform\(onContextQueue:[\s\S]*?DispatchQueue\.main\.async\s*\{\s*coreReady\.fulfill\(\)[\s\S]*?wait\(for: \[coreReady\], timeout: 15\)[\s\S]*?try mount\(messages: fixtureMessages\(\)\)/);
  assert.match(nativeFirst, /defer\s*\{\s*nativeSurface\.destroy\(\)\s*closePage\(\)/);
  assert.match(nativeFirst, /waitUntil \{ self\.pageLoaded && self\.creationCount > 0 && self\.hasText/);
  assert.doesNotMatch(nativeFirst, /isPageExist|prepare|DispatchQueue\.main\.sync|\.writeStream|\.finishStream/);
  for (const name of ['testCatalogBridgeIsExportedWithRequiredSelectors', 'testRegisteredFixtureRendersBusinessViewAndReopens', 'testUnregisteredCatalogReportsVisibleErrorWithoutCreatingBusinessView', 'testUnknownSurfaceCatalogReportsVisibleErrorWithoutCrashing']) {
    assert.ok(tests.includes(`func ${name}(`), name);
  }
});

test('指南明确 iOS/OHOS 应用级安装、原链保持与新API发布边界', () => {
  for (const name of ['NATIVE_PAGE', 'KUIKLY_PAGE', 'BOTH_PAGES', 'COMPOSE_PAGE']) {
    const guide = read(`docs/A2UI_INTEGRATION_${name}.md`);
    if (name === 'COMPOSE_PAGE') {
      assert.match(guide, /纯 Compose[^\n]*(?:不依赖|不引入|不调用)/, name);
    } else {
      assert.match(guide, /A2UIIOSRuntime\.install\(\)/, name);
      assert.match(guide, /(?:无参数|不接受)/, name);
    }
    assert.match(guide, /(?:A2UIIOSRuntime\.)?prepare\(frameworkName:/, name);
    assert.match(guide, /fetchContextCode/, name);
    assert.doesNotMatch(guide, /KuiklyRenderExtensionRegistry/, name);
    const ios = guide.match(/## iOS (?:接入|平台)([\s\S]*?)(?=\n## |$)/)?.[1];
    assert.ok(ios, name);
    assert.doesNotMatch(ios, /prepareForKuiklyPageHosting/);
  }
  assert.doesNotMatch(read('docs/A2UI_INTEGRATION_BOTH_PAGES.md'), /prepareForKuiklyPageHosting/);
  for (const file of ['A2UI_KUIKLY_IMPLEMENTATION_DESIGN.md', 'A2UI_CUSTOM_COMPONENT_GUIDE.md']) {
    const guide = read(`docs/${file}`);
    assert.match(guide, /A2UIIOSRuntime\.install\(\)/);
    assert.match(guide, /A2UIIOSRuntime\.prepare/);
    assert.doesNotMatch(guide, /prepareForKuiklyPageHosting|iOS\/OHOS 的 prepare|A2UIKuiklyRenderViewSupport\.swift/);
  }
  assert.doesNotMatch(read('docs/A2UI_INTEGRATION_KUIKLY_PAGE.md'), /iOS\/OHOS 的 prepare/);
  const compose = read('docs/A2UI_COMPOSE_INTEGRATION.md');
  assert.match(compose, /纯 Compose[^\n]*不引入[^\n]*不调用[^\n]*A2UIIOSRuntime/);
  assert.match(compose, /prepare\(frameworkName:/);
  assert.match(compose, /(?:缺口|未闭环|未打通|未完成)/);
  for (const name of ['KUIKLY_PAGE', 'BOTH_PAGES']) {
    const ohos = read(`docs/A2UI_INTEGRATION_${name}.md`).split('## HarmonyOS (OHOS)')[1];
    assert.match(ohos, /A2UIOhosRuntime\.install\(\)/);
    assert.match(ohos, /(?:普通业务|业务).*?(?:NativeManager|manager)/);
    assert.match(ohos, /onControllerReadyCallback/);
    assert.doesNotMatch(ohos, /A2UIKuiklyRenderViewSupport|a2uiNativeManager/);
  }
});

test('iOS native entry 的既有 selector 契约保留', () => {
  const source = read('a2ui-render-ios/Sources/A2UISurfaceView.swift');
  assert.match(source, /@objc\(callNativeMethodId:arg0:arg1:arg2:arg3:arg4:arg5:\)/);
  assert.match(source, /@objc\(callKotlinMethodMethodId:arg0:arg1:arg2:\)/);
  assert.match(source, /@objc var hrCoreDelegate: A2UICoreEntryDelegateProtocol\?/);
});
