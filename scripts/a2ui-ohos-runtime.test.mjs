import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../a2ui-render-ohos/src/main/ets/A2UIOhosRuntime.ets', import.meta.url), 'utf8');
const start = source.indexOf('export interface A2UIOhosRuntimeOptions');
assert.ok(start >= 0);
const javascript = stripTypeScriptTypes(source.slice(start).replace(/^export /gm, ''));

function fixture({ nativeLoaded = false, failRegistration = false, failSnapshot = false } = {}) {
  const events = [];
  const extensions = [];
  const views = new Map([['Card', () => ({ kind: 'card' })]]);
  const sdkViews = new Map();
  const sdkModules = new Map();
  const functions = new Map([[JSON.stringify(['catalog', 'greet']), '{"catalogId":"catalog"}']]);
  const icons = new Map([['Logo', 'asset://logo']]);
  const bindings = new Map([['card', '{"viewName":"Card"}']]);
  let nativeReady = false;
  const transport = {
    onNativeLoadReady: () => { events.push(['nativeReady']); nativeReady = true; },
    requireNativeReady: () => { if (!nativeReady) throw new Error('native not ready'); },
    registerA2UICustomFunctionInKmp: (...args) => events.push(['function', ...args]),
    registerA2UICustomViewInKmp: (...args) => {
      if (failSnapshot) throw new Error('snapshot failed');
      events.push(['view', ...args]);
    },
    registerCatalogViewInKmp: (...args) => events.push(['binding', ...args]),
    registerA2UIIconInKmp: (...args) => events.push(['icon', ...args])
  };
  const manager = {
    registerExtensionViewCreator: (name, creator) => { sdkViews.set(name, creator); events.push(['sdkView', name]); },
    unregisterExtensionViewCreator: name => { sdkViews.delete(name); events.push(['removeView', name]); },
    registerExtensionModuleCreator: (name, creator) => { sdkModules.set(name, creator); events.push(['sdkModule', name]); },
    unregisterExtensionModuleCreator: name => { sdkModules.delete(name); events.push(['removeModule', name]); }
  };
  const registry = {
    register: extension => {
      extensions.push(extension);
      if (failRegistration) throw new Error('register failed');
      if (nativeLoaded) extension.onNativeLoadReady();
    },
    unregister: extension => { extensions.splice(extensions.indexOf(extension), 1); }
  };
  const context = vm.createContext({
    KRNativeManager: { getInstance: () => manager },
    KuiklyRenderExtensionRegistry: registry,
    a2uiNativeTransport: transport,
    snapshotA2UICustomViewCreators: () => new Map(views),
    snapshotA2UICustomFunctionDescriptors: () => new Map(functions),
    snapshotA2UIIconRegistry: () => new Map(icons),
    snapshotA2UICatalogViewBindings: () => new Map(bindings),
    createA2UIBridgeModule: () => ({ kind: 'bridge' }),
    disposeA2UIInstanceCallbacks: instanceId => events.push(['destroy', instanceId]),
    console: { warn: message => events.push(['warn', message]) }
  });
  vm.runInContext(`${javascript}\nglobalThis.runtime = A2UIOhosRuntime;`, context);
  return { runtime: context.runtime, extensions, events, transport, views, sdkViews, sdkModules };
}

test('生产 Runtime install 一次明确注册 View/Module 工厂，不预热 KMP', () => {
  const { runtime, extensions, events, sdkViews, sdkModules } = fixture();
  runtime.install();
  runtime.install();
  assert.equal(extensions.length, 1);
  assert.deepEqual(events, [['sdkModule', 'A2UIBridgeModule'], ['sdkView', 'Card']]);
  assert.equal(sdkViews.get('Card')().kind, 'card');
  assert.equal(sdkModules.get('A2UIBridgeModule')().kind, 'bridge');
  assert.throws(() => extensions[0].onInstanceBeforeCreate({}), /native not ready/);
  assert.equal(extensions[0].viewFactory, undefined);
  assert.equal(extensions[0].moduleFactory, undefined);
});

test('业务加载后回放最终 KMP 快照，工厂变更通过注册入口同步', () => {
  const { runtime, extensions, events, views, transport, sdkViews } = fixture();
  runtime.install();
  views.delete('Card');
  transport.onRegistrationsChanged('Card');
  views.set('FinalCard', () => ({ kind: 'final' }));
  transport.onRegistrationsChanged();
  events.length = 0;
  const extension = extensions[0];
  extension.onNativeLoadReady();
  extension.onInstanceBeforeCreate({ instanceId: 'first' });
  assert.deepEqual(events.map(event => event[0]), ['nativeReady', 'function', 'view', 'binding', 'icon']);
  assert.deepEqual(events.find(event => event[0] === 'view'), ['view', 'FinalCard']);
  assert.deepEqual(events.find(event => event[0] === 'function'), ['function', 'greet', '{"catalogId":"catalog"}']);
  assert.equal(sdkViews.has('Card'), false);
  assert.equal(sdkViews.get('FinalCard')().kind, 'final');
});

test('Native 先加载后安装，销毁清实例但不注销全局工厂', () => {
  const { runtime, extensions, events, sdkViews, sdkModules } = fixture({ nativeLoaded: true });
  runtime.install();
  extensions[0].onInstanceBeforeCreate({ instanceId: 'first' });
  extensions[0].onInstanceDestroy('first');
  assert.deepEqual(events.at(-1), ['destroy', 'first']);
  assert.equal(sdkViews.has('Card'), true);
  assert.equal(sdkModules.has('A2UIBridgeModule'), true);
});

test('安装失败同时回滚生命周期和工厂，快照失败仍禁止创建', () => {
  const failedInstall = fixture({ failRegistration: true });
  assert.throws(() => failedInstall.runtime.install(), /register failed/);
  assert.equal(failedInstall.extensions.length, 0);
  assert.equal(failedInstall.transport.onRegistrationsChanged, undefined);
  assert.equal(failedInstall.sdkViews.size, 0);
  assert.equal(failedInstall.sdkModules.size, 0);
  const failedSnapshot = fixture({ failSnapshot: true });
  failedSnapshot.runtime.install();
  assert.throws(() => failedSnapshot.extensions[0].onNativeLoadReady(), /snapshot failed/);
  assert.throws(() => failedSnapshot.extensions[0].onInstanceBeforeCreate({}), /snapshot was not applied/);
});

test('应用 Action/RPC 透传 instanceId，注册变更直接保存当前工厂', () => {
  const { runtime, events, transport } = fixture();
  const actions = [];
  const envelopes = [];
  runtime.install({ onAction: (...args) => actions.push(args), onRpcEnvelope: (...args) => envelopes.push(args) });
  runtime.dispatchAction('first', 7, '{}');
  runtime.dispatchRpcEnvelope('second', '{"rpc":1}');
  transport.onRegistrationsChanged();
  assert.deepEqual(actions, [['first', 7, '{}']]);
  assert.deepEqual(envelopes, [['second', '{"rpc":1}']]);
  assert.deepEqual(events.at(-1), ['sdkView', 'Card']);
});

test('显式注销先移除目标工厂，Surface快照未更新也不会重新注册它', () => {
  const { runtime, transport, views, sdkViews } = fixture();
  views.set('Icon', () => ({ kind: 'icon' }));
  runtime.install();
  transport.onRegistrationsChanged('Card');
  assert.equal(sdkViews.has('Card'), false);
  assert.equal(sdkViews.has('Icon'), true);
});
