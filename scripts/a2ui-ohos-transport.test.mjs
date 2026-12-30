import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../a2ui-render-ohos/src/main/ets/A2UINativeTransport.ets', import.meta.url), 'utf8');
const javascript = stripTypeScriptTypes(source.replace(/^import render from 'libkuikly\.so';\s*$/m, '').replace(/^export /gm, ''));
const methods = [
  'a2uiRegisterCustomFunction', 'a2uiUnregisterCustomFunction',
  'a2uiRegisterCustomView', 'a2uiUnregisterCustomView',
  'a2uiRegisterIcon', 'a2uiUnregisterIcon',
  'a2uiRegisterCatalogView', 'a2uiUnregisterCatalogView',
  'a2uiNotifyPickerResult', 'a2uiNotifyCustomViewResize', 'a2uiNotifyCustomPropertyChanged',
  'a2uiRespondToRpc', 'a2uiFailRpc', 'a2uiRemoveRendererFunctionHandler'
];
const asyncMethods = ['a2uiSetRendererFunctionHandler', 'a2uiInvokeAgentFunction', 'a2uiInvokeAgentFunctionWithCatalog'];

function fixture(overrides = {}) {
  const calls = [];
  const callbacks = new Map();
  const removed = [];
  let nextToken = 1;
  const render = {
    hasNativeExtension: () => true,
    invokeNativeExtension: (extensionId, method, args) => {
      calls.push({ extensionId, method, args: JSON.parse(args) });
      return JSON.stringify(method === 'capabilities' ? { methods: [...methods, ...asyncMethods], asyncMethods } : true);
    },
    invokeNativeExtensionAsync: (instanceId, extensionId, method, args, callback) => {
      const token = nextToken++;
      callbacks.set(token, callback);
      calls.push({ instanceId, extensionId, method, args: JSON.parse(args), token });
      return token;
    },
    removeNativeExtensionCallback: token => { removed.push(token); callbacks.delete(token); },
    notifyNativeExtensionInstanceDestroy: () => {},
    ...overrides
  };
  const context = vm.createContext({ render });
  vm.runInContext(`${javascript}\nglobalThis.transport = a2uiNativeTransport;`, context);
  return { transport: context.transport, render, calls, callbacks, removed };
}

function ready(overrides) {
  const value = fixture(overrides);
  value.transport.onNativeLoadReady();
  value.calls.length = 0;
  return value;
}

test('生产 transport 在 load-ready 前缓存注册但拒绝实例操作', () => {
  const { transport, calls } = fixture();
  const changes = [];
  transport.onRegistrationsChanged = removedViewName => { changes.push(removedViewName); };
  transport.registerA2UICustomViewInKmp('Card');
  transport.registerA2UIIconInKmp('Logo', 'asset://logo');
  transport.unregisterA2UICustomViewInKmp('Card');
  assert.equal(calls.length, 0);
  assert.deepEqual(changes, [undefined, undefined, 'Card']);
  assert.throws(() => transport.requireNativeReady(), /load business KMP normally/);
  transport.onNativeLoadReady();
  transport.registerA2UICustomViewInKmp('Card');
  assert.equal(calls.at(-1).method, 'a2uiRegisterCustomView');
});

test('Native 拒绝注销时不通知 Runtime 删除 SDK 工厂', () => {
  const { transport, render } = ready();
  const changes = [];
  transport.onRegistrationsChanged = name => changes.push(name);
  render.invokeNativeExtension = () => 'false';
  assert.throws(() => transport.unregisterA2UICustomViewInKmp('Card'), /rejected registration/);
  assert.deepEqual(changes, []);
});

test('缺 SDK API、provider 或必要能力时明确失败', () => {
  assert.throws(() => fixture({ invokeNativeExtensionAsync: undefined }).transport.onNativeLoadReady(), /update the Kuikly SDK/);
  assert.throws(() => fixture({ hasNativeExtension: () => false }).transport.onNativeLoadReady(), /did not register/);
  assert.throws(() => fixture({ invokeNativeExtension: () => JSON.stringify({ methods: [], asyncMethods }) }).transport.onNativeLoadReady(), /lacks required/);
});

test('持久 renderer callback 按实例替换且只释放所属 token', () => {
  const { transport, callbacks, removed, calls } = ready();
  assert.equal(transport.setRendererFunctionHandlerInKmp('first', () => {}), true);
  assert.equal(transport.setRendererFunctionHandlerInKmp('second', () => {}), true);
  assert.equal(transport.setRendererFunctionHandlerInKmp('first', () => {}), true);
  assert.deepEqual(removed, [1]);
  assert.equal(callbacks.has(2), true);
  assert.equal(callbacks.has(3), true);
  transport.removeRendererFunctionHandlerInKmp('first');
  assert.deepEqual(removed, [1, 3]);
  assert.equal(callbacks.has(2), true);
  assert.equal(calls.at(-1).args.instanceId, 'first');
});

test('Agent accepted/result 帧完成一次并释放 token，显式 catalog 保持路由', () => {
  const { transport, callbacks, removed, calls } = ready();
  const accepted = [];
  const completed = [];
  assert.equal(transport.invokeAgentFunctionInKmp('first', 'surface', 'fetch', '{}', 5000,
    result => completed.push(result), 'catalog', requestId => accepted.push(requestId)), true);
  const callback = callbacks.get(1);
  callback(JSON.stringify({ type: 'accepted', requestId: 'req' }));
  assert.deepEqual(accepted, ['req']);
  assert.deepEqual(completed, []);
  callback(JSON.stringify({ type: 'result', responseJson: '{"result":1}' }));
  callback(JSON.stringify({ type: 'result', responseJson: '{"result":2}' }));
  assert.deepEqual(completed, ['{"result":1}']);
  assert.deepEqual(removed, [1]);
  assert.equal(calls[0].method, 'a2uiInvokeAgentFunctionWithCatalog');
  assert.equal(calls[0].args.catalogId, 'catalog');
});

test('同步完成 Agent 调用也在 token 返回后释放', () => {
  const removed = [];
  const { transport } = ready({
    invokeNativeExtensionAsync: (_instanceId, _extensionId, _method, _args, callback) => {
      callback(JSON.stringify({ type: 'result', responseJson: '{}' }));
      return 7;
    },
    removeNativeExtensionCallback: token => removed.push(token)
  });
  let count = 0;
  assert.equal(transport.invokeAgentFunctionInKmp('first', 'surface', 'fetch', '{}', 5000, () => { count++; }), true);
  assert.equal(count, 1);
  assert.deepEqual(removed, [7]);
});

test('Agent 非法回调帧释放 token 并禁止随后再次完成', () => {
  for (const frame of ['invalid-json', '{}', '{"type":"result"}']) {
    const { transport, callbacks, removed } = ready();
    let count = 0;
    transport.invokeAgentFunctionInKmp('first', 'surface', 'fetch', '{}', 5000, () => { count++; });
    const callback = callbacks.get(1);
    assert.throws(() => callback(frame));
    assert.deepEqual(removed, [1], frame);
    callback('{"type":"result","responseJson":"{}"}');
    assert.equal(count, 0, frame);
  }
});

test('属性通道校验实例与 JSON，非法输入不进入 Native', () => {
  const { transport, calls } = ready();
  for (const args of [
    ['', 1, 'value', '{}', 'token'], ['first', 0, 'value', '{}', 'token'],
    ['first', 1.5, 'value', '{}', 'token'], ['first', 2147483648, 'value', '{}', 'token'],
    ['first', 1, '', '{}', 'token'], ['first', 1, 'value', 'invalid', 'token'],
    ['first', 1, 'value', '{}', '']
  ]) assert.equal(transport.notifyCustomPropertyChangedInKmp(...args), false);
  assert.equal(calls.length, 0);
  assert.equal(transport.notifyCustomPropertyChangedInKmp('first', 1, 'value', '{}', 'token'), true);
  assert.equal(calls.at(-1).method, 'a2uiNotifyCustomPropertyChanged');
});
