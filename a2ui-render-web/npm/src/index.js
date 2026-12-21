import { RpcSession, rpcFunctions } from './rpc.js';
export { RpcError } from './rpc.js';

const loads = new Map();
const containers = new WeakSet();
let activeRuntimeUrl;
let nextHostSession = 0;

function loadRuntime(url, options) {
  const key = url.href;
  if (loads.has(key)) return loads.get(key);
  if (globalThis.KuiklyA2UIRuntime || (activeRuntimeUrl && activeRuntimeUrl !== key)) {
    throw new Error('A Kuikly A2UI runtime is already loaded or loading from a different SDK or URL');
  }
  activeRuntimeUrl = key;
  const promise = new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = key;
    if (options.nonce) script.nonce = options.nonce;
    if (options.integrity) {
      script.integrity = options.integrity;
      script.crossOrigin = 'anonymous';
    }
    script.onload = () => {
      const runtime = globalThis.KuiklyA2UIRuntime?.com?.tencent?.kuikly?.a2ui?.web;
      if (typeof runtime?.mountA2UI !== 'function') {
        loads.delete(key);
        activeRuntimeUrl = undefined;
        reject(new Error('Invalid Kuikly A2UI runtime exports'));
      } else resolve(runtime);
      script.remove();
    };
    script.onerror = () => {
      loads.delete(key);
      activeRuntimeUrl = undefined;
      script.remove();
      reject(new Error(`Failed to load Kuikly A2UI runtime: ${key}`));
    };
    document.head.append(script);
  });
  loads.set(key, promise);
  return promise;
}

function dimensions(container, width, height) {
  const w = Math.round(width ?? container.clientWidth);
  const h = Math.round(height ?? container.clientHeight);
  if (!Number.isSafeInteger(w) || !Number.isSafeInteger(h) || w <= 0 || h <= 0 || w > 2147483647 || h > 2147483647) {
    throw new Error('A2UI container width and height must be positive finite dimensions');
  }
  return [w, h];
}

export async function mount(container, options = {}) {
  if (typeof window === 'undefined' || typeof document === 'undefined') throw new Error('Kuikly A2UI requires a browser');
  if (!(container instanceof HTMLElement) || !container.isConnected) throw new Error('Pass a connected HTMLElement container');
  if (containers.has(container)) throw new Error('This container already hosts an A2UI surface');
  const [width, height] = dimensions(container, options.width, options.height);
  const runtimeUrl = new URL(options.runtimeUrl ?? new URL('./runtime/kuikly-a2ui-web.js', import.meta.url), document.baseURI);
  if (!['http:', 'https:'].includes(runtimeUrl.protocol)) throw new Error('Runtime URL must use HTTP or HTTPS');
  const functions = rpcFunctions(options.rpcFunctions);
  containers.add(container);
  let destroyed = false;
  let observer;
  let surface;
  const hostSession = nextHostSession++;
  let nextPicker = 0;
  const pickers = new Map();
  const ambiguousPickerTags = new Set();
  const root = document.createElement('div');
  root.className = 'kuikly-a2ui-root';
  root.style.cssText = 'position:relative;isolation:isolate;overflow:hidden;';
  const report = (error) => {
    if (options.onError) options.onError(error instanceof Error ? error : new Error(String(error)));
    else console.error('[Kuikly A2UI]', error);
  };
  const rpc = new RpcSession(() => surface, functions, options.onRpcEnvelope, report);
  const emit = (event, payload) => {
    const generation = rpc.generation;
    queueMicrotask(() => {
      if (destroyed || ((event === 'rpcEnvelope' || event === 'rendererFunctionCall') && generation !== rpc.generation)) return;
      try {
        switch (event) {
          case 'ready': options.onReady?.(); break;
          case 'error': report(payload); break;
          case 'action': options.onAction?.(JSON.parse(payload)); break;
          case 'openUrl': options.onOpenUrl?.(payload); break;
          case 'dataModelChanged': options.onDataModelChanged?.(JSON.parse(payload)); break;
          case 'contentHeightChanged': options.onContentHeightChanged?.(Number(payload)); break;
          case 'rpcEnvelope': rpc.emit(JSON.parse(payload)); break;
          case 'rendererFunctionCall': void rpc.execute(JSON.parse(payload)).catch(report); break;
          default: options.onEvent?.(event, payload);
        }
      } catch (error) { report(error); }
    });
  };
  const cancelPickerRequest = (picker) => {
    if (pickers.get(picker.tag) !== picker) return false;
    pickers.delete(picker.tag);
    ambiguousPickerTags.add(picker.tag);
    return true;
  };
  const invalidatePickers = () => {
    for (const picker of [...pickers.values()]) cancelPickerRequest(picker);
  };
  const request = (method, payload) => {
    if (destroyed) return null;
    let picker;
    if (method === 'showDateTimePicker') {
      const data = JSON.parse(payload);
      if (!data || !Number.isInteger(data.tag)) throw new Error('Invalid picker host request');
      const previous = pickers.get(data.tag);
      if (previous) cancelPickerRequest(previous, 'superseded');
      picker = Object.freeze({ ...data, token: `picker:${hostSession}:${nextPicker++}` });
      pickers.set(picker.tag, picker);
      payload = JSON.stringify(picker);
    }
    if (!options.onHostRequest) {
      if (picker) cancelPickerRequest(picker);
      emit('error', `Unsupported host request: ${method}`);
      return null;
    }
    try {
      const result = options.onHostRequest(method, payload);
      if (result != null && typeof result !== 'string') throw new Error('onHostRequest must return a string or null synchronously');
      return result ?? null;
    } catch (error) {
      if (picker) cancelPickerRequest(picker, 'error');
      throw error;
    }
  };
  try {
    const runtime = await loadRuntime(runtimeUrl, options);
    if (!container.isConnected) throw new Error('Container disconnected while runtime was loading');
    container.append(root);
    surface = runtime.mountA2UI(root, width, height, emit, request, JSON.stringify(functions.map((fn) => ({ name: fn.name, catalogId: fn.catalogId, returnType: fn.returnType, allowedCallers: fn.allowedCallers, hasLocalImplementation: Boolean(fn.handler) }))));
    if (options.autoResize !== false && typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(() => {
        if (destroyed) return;
        const w = container.clientWidth;
        const h = container.clientHeight;
        if (w > 0 && h > 0) surface.resize(w, h);
      });
      observer.observe(container);
    }
  } catch (error) {
    destroyed = true;
    invalidatePickers('destroy');
    observer?.disconnect();
    surface?.destroy();
    root.remove();
    containers.delete(container);
    throw error;
  }
  const check = () => { if (destroyed) throw new Error('A2UI surface has been destroyed'); };
  return {
    writeStream(chunk) { check(); if (typeof chunk !== 'string') throw new TypeError('chunk must be a string'); surface.writeStream(chunk); },
    finishStream() { check(); surface.finishStream(); },
    applyMessages(messages) {
      check();
      if (!Array.isArray(messages)) throw new TypeError('messages must be an array');
      for (const message of messages) {
        const json = JSON.stringify(message);
        if (!json || message == null || typeof message !== 'object' || Array.isArray(message)) throw new TypeError('Each A2UI message must be an object');
        surface.writeStream(json + '\n');
      }
    },
    callAgentFunction(surfaceId, callFunction, callOptions) { check(); return rpc.callAgentFunction(surfaceId, callFunction, callOptions); },
    handleRpc(message) { check(); return rpc.handleRpc(message); },
    cancelSurfaceCalls(surfaceId) { check(); rpc.cancelSurfaceCalls(surfaceId); },
    reset() { check(); invalidatePickers('reset'); rpc.reset(); surface.reset(); },
    setTheme(tokens) { check(); surface.setTheme(typeof tokens === 'string' ? tokens : JSON.stringify(tokens)); },
    clearTheme() { check(); surface.clearTheme(); },
    setColorMode(mode) { check(); if (!['light', 'dark'].includes(mode)) throw new Error('Color mode must be light or dark'); surface.setColorMode(mode); },
    resize(w, h) { check(); const size = dimensions(container, w, h); surface.resize(...size); },
    pause() { check(); surface.pause(); },
    resume() { check(); surface.resume(); },
    pickerResult(tag, value, token) {
      if (!Number.isInteger(tag) || tag < -2147483648 || tag > 2147483647 || typeof value !== 'string' || (token !== undefined && typeof token !== 'string')) throw new TypeError('Invalid picker result');
      if (destroyed) return false;
      const picker = pickers.get(tag);
      if (!picker || (token !== undefined ? token !== picker.token : ambiguousPickerTags.has(tag))) return false;
      pickers.delete(tag);
      ambiguousPickerTags.add(tag);
      surface.pickerResult(tag, value);
      return true;
    },
    cancelPicker(tag, token) {
      if (!Number.isInteger(tag) || (token !== undefined && typeof token !== 'string')) throw new TypeError('Invalid picker cancellation');
      if (destroyed) return false;
      const picker = pickers.get(tag);
      if (!picker || (token !== undefined ? token !== picker.token : ambiguousPickerTags.has(tag))) return false;
      return cancelPickerRequest(picker, 'cancel');
    },
    destroy() {
      if (destroyed) return;
      destroyed = true;
      invalidatePickers('destroy');
      rpc.reset(true);
      observer?.disconnect();
      try { surface.destroy(); } finally { root.remove(); containers.delete(container); }
    },
  };
}
