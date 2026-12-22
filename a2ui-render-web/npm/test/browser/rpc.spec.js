import { test, expect } from '@playwright/test';

async function setup(page) {
  await page.goto('/demo/smoke.html');
  await expect(page.locator('#first')).toContainText('Kuikly First');
  await page.evaluate(async () => {
    const { mount } = await import('/dist/index.js');
    window.rpcWires = [];
    window.rpcErrors = [];
    window.rpcExecutions = 0;
    window.respondAgent = true;
    const host = document.createElement('div');
    host.id = 'rpc-host';
    host.style.cssText = 'width:400px;height:300px';
    document.body.append(host);
    const catalogId = 'https://ka2ui.dev/catalogs/rpc-v1.json';
    window.rpcFunction = { '@call': 'getGreeting', catalogId, args: { name: 'Agent' } };
    window.rpcSurface = await mount(host, {
      rpcFunctions: [{ name: 'getGreeting', catalogId, returnType: 'string', handler: async ({ name }) => { window.rpcExecutions++; return `Hello, ${name}!`; } }],
      onError: (error) => window.rpcErrors.push(error.message),
      onRpcEnvelope: async (wire) => {
        window.rpcWires.push(wire);
        if (wire.callAgentFunction && window.respondAgent) await window.rpcSurface.handleRpc({ version: '1.0', agentFunctionResponse: { functionCallId: wire.callAgentFunction.functionCallId, value: 'Hello, Agent!' } });
      },
    });
    window.rpcSurface.applyMessages(window.makeMessages('rpc', 'RPC Card'));
  });
  await expect(page.locator('#rpc-host')).toContainText('RPC Card');
}

test('agent promises keep wire IDs and renderer responses execute once with separate Catalog', async ({ page }) => {
  await setup(page);
  const result = await page.evaluate(async () => {
    const value = await window.rpcSurface.callAgentFunction('rpc', window.rpcFunction, { functionCallId: 'agent-id', timeoutMs: 500 });
    const request = { version: '1.0', callRendererFunction: { surfaceId: 'rpc', functionCallId: 'renderer-id', callFunction: { ...window.rpcFunction, args: { name: 'Renderer' } } } };
    await Promise.all([window.rpcSurface.handleRpc(request), window.rpcSurface.handleRpc(request)]);
    await window.rpcSurface.handleRpc(request);
    return { value, wires: window.rpcWires, executions: window.rpcExecutions, errors: window.rpcErrors };
  });
  expect(result.value).toBe('Hello, Agent!');
  expect(result.executions).toBe(1);
  expect(result.wires[0].callAgentFunction.functionCallId).toBe('agent-id');
  expect(result.wires.at(-1).rendererFunctionResponse).toEqual({ functionCallId: 'renderer-id', value: 'Hello, Renderer!' });
  expect(result.errors).toEqual([]);
  await expect(page.locator('#rpc-host')).toContainText('RPC Card');
});

test('timeout, abort, reset, rebind and destroy settle pending calls', async ({ page }) => {
  await setup(page);
  const result = await page.evaluate(async () => {
    window.respondAgent = false;
    const codes = [];
    const caught = (promise) => promise.catch((error) => { codes.push(error.code); });
    await caught(window.rpcSurface.callAgentFunction('rpc', window.rpcFunction, { timeoutMs: 20 }));
    const controller = new AbortController();
    const aborted = caught(window.rpcSurface.callAgentFunction('rpc', window.rpcFunction, { signal: controller.signal }));
    controller.abort();
    await aborted;
    const reset = caught(window.rpcSurface.callAgentFunction('rpc', window.rpcFunction));
    window.rpcSurface.reset();
    await reset;
    window.rpcSurface.applyMessages(window.makeMessages('rpc', 'RPC Reset'));
    return codes;
  });
  expect(result).toEqual(['TIMEOUT', 'CANCELLED', 'CANCELLED']);
  await expect(page.locator('#rpc-host')).toContainText('RPC Reset');
  const after = await page.evaluate(async () => {
    await window.rpcSurface.handleRpc({ version: '1.0', callRendererFunction: { surfaceId: 'rpc', functionCallId: 'after-reset', callFunction: window.rpcFunction } });
    const pending = window.rpcSurface.callAgentFunction('rpc', window.rpcFunction).catch((error) => error.code);
    window.rpcSurface.destroy();
    return { code: await pending, executions: window.rpcExecutions };
  });
  expect(after).toEqual({ code: 'SURFACE_CLOSED', executions: 1 });
});

test('unknown function and wrong Surface never run the handler', async ({ page }) => {
  await setup(page);
  const result = await page.evaluate(async () => {
    await window.rpcSurface.handleRpc({ version: '1.0', callRendererFunction: { surfaceId: 'rpc', functionCallId: 'unknown', callFunction: { ...window.rpcFunction, '@call': 'missing' } } });
    await window.rpcSurface.handleRpc({ version: '1.0', callRendererFunction: { surfaceId: 'another', functionCallId: 'wrong-surface', callFunction: window.rpcFunction } });
    return { executions: window.rpcExecutions, wires: window.rpcWires };
  });
  expect(result.executions).toBe(0);
  expect(result.wires).toHaveLength(2);
  expect(result.wires.every((message) => message.rendererFunctionResponse.error)).toBe(true);
});

test('conflicting IDs and late async renderer result cannot cross reset generations', async ({ page }) => {
  await setup(page);
  const result = await page.evaluate(async () => {
    const { mount } = await import('/dist/index.js');
    const host = document.createElement('div');
    host.style.cssText = 'width:400px;height:300px';
    document.body.append(host);
    const wires = [];
    let release, started;
    const handlerStarted = new Promise((resolve) => { started = resolve; });
    const surface = await mount(host, {
      rpcFunctions: [{ name: 'slow', catalogId: window.rpcFunction.catalogId, returnType: 'string', handler: () => { started(); return new Promise((resolve) => { release = resolve; }); } }],
      onRpcEnvelope: (message) => { wires.push(message); },
    });
    surface.applyMessages(window.makeMessages('slow-surface', 'Slow Card'));
    await new Promise((resolve) => setTimeout(resolve, 20));
    const request = { version: '1.0', callRendererFunction: { surfaceId: 'slow-surface', functionCallId: 'slow-call', callFunction: { '@call': 'slow', catalogId: window.rpcFunction.catalogId } } };
    const incoming = surface.handleRpc(request).catch((error) => error.code);
    await handlerStarted;
    let duplicate;
    try { await surface.handleRpc({ ...request, callRendererFunction: { ...request.callRendererFunction, callFunction: { ...request.callRendererFunction.callFunction, args: { changed: true } } } }); } catch (error) { duplicate = error.code; }
    surface.reset();
    const cancelled = await incoming;
    release('Too late');
    await new Promise((resolve) => setTimeout(resolve, 20));
    surface.destroy();
    return { duplicate, cancelled, wires };
  });
  expect(result.duplicate).toBe('DUPLICATE_REQUEST');
  expect(result.cancelled).toBe('CANCELLED');
  expect(result.wires.some((message) => message.rendererFunctionResponse?.value === 'Too late')).toBe(false);
});
