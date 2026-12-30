import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../a2ui-render-ohos/src/main/ets/A2UIOhosRuntime.ets', import.meta.url), 'utf8');
const start = source.indexOf('export interface A2UIOhosRuntimeOptions');
assert.ok(start >= 0);
const javascript = stripTypeScriptTypes(source.slice(start).replace(/^export /gm, ''));

function fixture({ failSnapshot = false, failNative = false } = {}) {
  const events = [];
  const views = new Map([['Card', () => ({ kind: 'card' })]]);
  const functions = new Map([[JSON.stringify(['catalog', 'greet']), '{"catalogId":"catalog"}']]);
  const icons = new Map([['Logo', 'asset://logo']]);
  const bindings = new Map([['card', '{"viewName":"Card"}']]);
  let nativeReady = false;
  const transport = {
    onNativeLoadReady: () => {
      if (failNative) throw new Error('native unavailable');
      events.push(['nativeReady']);
      nativeReady = true;
    },
    requireNativeReady: () => { if (!nativeReady) throw new Error('native not ready'); },
    registerA2UICustomFunctionInKmp: (...args) => events.push(['function', ...args]),
    registerA2UICustomViewInKmp: (...args) => {
      if (failSnapshot) throw new Error('snapshot failed');
      events.push(['view', ...args]);
    },
    registerCatalogViewInKmp: (...args) => events.push(['binding', ...args]),
    registerA2UIIconInKmp: (...args) => events.push(['icon', ...args])
  };
  const context = vm.createContext({
    a2uiNativeTransport: transport,
    snapshotA2UICustomViewCreators: () => new Map(views),
    snapshotA2UICustomFunctionDescriptors: () => new Map(functions),
    snapshotA2UIIconRegistry: () => new Map(icons),
    snapshotA2UICatalogViewBindings: () => new Map(bindings),
    createA2UIBridgeModule: () => ({ kind: 'bridge' }),
    console: { warn: message => events.push(['warn', message]) }
  });
  vm.runInContext(`${javascript}\nglobalThis.runtime = A2UIOhosRuntime;`, context);
  return { runtime: context.runtime, events, transport, views };
}

test('install 幂等且不登记全局工厂、不预热 KMP', () => {
  const { runtime, events } = fixture();
  runtime.install();
  runtime.install();
  assert.deepEqual(events, []);
  assert.throws(() => runtime.requireRegistrationsReady(), /native not ready/);
  assert.doesNotMatch(source, /KuiklyRenderExtensionRegistry|registerExtension(?:View|Module)Creator|KRNativeManager/);
});

test('薄封装填充原 delegate map，保留业务工厂且各容器独立', () => {
  const { runtime, events } = fixture();
  const business = () => ({ kind: 'business' });
  const first = new Map([['Business', business]]);
  const second = new Map();
  assert.equal(runtime.registerViews(first), first);
  runtime.registerViews(second);
  assert.equal(first.get('Business'), business);
  assert.equal(first.get('Card')().kind, 'card');
  first.delete('Card');
  assert.equal(second.get('Card')().kind, 'card');
  const modules = new Map([['BusinessModule', business]]);
  assert.equal(runtime.registerModules(modules), modules);
  assert.equal(modules.get('BusinessModule'), business);
  assert.notEqual(modules.get('A2UIBridgeModule')(), modules.get('A2UIBridgeModule')());
  assert.equal(modules.get('A2UIBridgeModule')().kind, 'bridge');
  assert.deepEqual(events, []);
});

test('原加载回调显式同步最终协议快照，工厂登记不等于协议准备', () => {
  const { runtime, events, views } = fixture();
  runtime.install();
  runtime.registerViews(new Map());
  runtime.registerModules(new Map());
  assert.throws(() => runtime.requireRegistrationsReady(), /native not ready/);
  views.delete('Card');
  views.set('FinalCard', () => ({ kind: 'final' }));
  runtime.onNativeLoadReady();
  runtime.requireRegistrationsReady();
  assert.deepEqual(events, [
    ['nativeReady'],
    ['function', 'greet', '{"catalogId":"catalog"}'],
    ['view', 'FinalCard'],
    ['binding', '{"viewName":"Card"}'],
    ['icon', 'Logo', 'asset://logo']
  ]);
  runtime.onNativeLoadReady();
  assert.equal(events.length, 5);
});

test('Native 加载准备不依赖 install，后安装不重复回放', () => {
  const { runtime, events } = fixture();
  runtime.onNativeLoadReady();
  runtime.install();
  runtime.onNativeLoadReady();
  runtime.requireRegistrationsReady();
  assert.equal(events.filter(event => event[0] === 'nativeReady').length, 1);
});

test('Native 或快照失败不标记成功，修复 transport 后可重试', () => {
  const nativeFailure = fixture({ failNative: true });
  assert.throws(() => nativeFailure.runtime.onNativeLoadReady(), /native unavailable/);
  assert.throws(() => nativeFailure.runtime.requireRegistrationsReady(), /native not ready/);
  const { runtime, transport } = fixture({ failSnapshot: true });
  assert.throws(() => runtime.onNativeLoadReady(), /snapshot failed/);
  assert.throws(() => runtime.requireRegistrationsReady(), /snapshot was not applied/);
  transport.registerA2UICustomViewInKmp = () => {};
  runtime.onNativeLoadReady();
  runtime.requireRegistrationsReady();
});

test('Action/RPC 透传 instanceId，重复 install 保持原处理器', () => {
  const { runtime, events } = fixture();
  const actions = [];
  const envelopes = [];
  runtime.install({ onAction: (...args) => actions.push(args), onRpcEnvelope: (...args) => envelopes.push(args) });
  runtime.install({ onAction: () => assert.fail('handler replaced') });
  runtime.dispatchAction('first', 7, '{}');
  runtime.dispatchRpcEnvelope('second', '{"rpc":1}');
  assert.deepEqual(actions, [['first', 7, '{}']]);
  assert.deepEqual(envelopes, [['second', '{"rpc":1}']]);
  assert.deepEqual(events, []);
});

test('未配置处理器时给出包含实例的告警', () => {
  const { runtime, events } = fixture();
  runtime.dispatchAction('first', 7, '{}');
  runtime.dispatchRpcEnvelope('second', '{}');
  assert.match(events[0][1], /instanceId=first tag=7/);
  assert.match(events[1][1], /instanceId=second/);
});
