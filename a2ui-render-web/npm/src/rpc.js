export class RpcError extends Error {
  constructor(code, message) { super(message ?? code); this.name = 'RpcError'; this.code = code; }
}

export function rpcFunctions(functions = []) {
  if (!Array.isArray(functions) || functions.length > 256) throw new TypeError('rpcFunctions must be an array of at most 256 declarations');
  const keys = new Set();
  return functions.map((fn) => {
    if (!fn || typeof fn !== 'object' || Array.isArray(fn)) throw new TypeError('Invalid RPC function declaration');
    const key = JSON.stringify([fn.catalogId, fn.name]);
    if (typeof fn.catalogId !== 'string' || !fn.catalogId || typeof fn.name !== 'string' || !fn.name || keys.has(key)) throw new TypeError('RPC functions require unique catalogId/name');
    keys.add(key);
    if (fn.handler != null && typeof fn.handler !== 'function') throw new TypeError('RPC handler must be a function');
    const returnType = fn.returnType ?? 'any';
    const allowedCallers = fn.allowedCallers ?? 'rendererOrAgent';
    if (!['string', 'boolean', 'number', 'array', 'object', 'any', 'void'].includes(returnType) || !['rendererOnly', 'agentOnly', 'rendererOrAgent'].includes(allowedCallers)) throw new TypeError('Invalid RPC function declaration');
    return { ...fn, returnType, allowedCallers, key };
  });
}

export class RpcSession {
  constructor(getSurface, functions, outbound, report) {
    this.getSurface = getSurface;
    this.functions = functions;
    this.outbound = outbound;
    this.report = report;
    this.pending = new Map();
    this.coreIds = new Map();
    this.incoming = new Map();
    this.finished = new Map();
    this.generation = 0;
    this.closed = false;
  }

  emit(message) {
    const generation = this.generation;
    if (message.callAgentFunction) {
      const coreId = message.callAgentFunction.functionCallId;
      const id = this.coreIds.get(coreId);
      if (!id) return;
      message = { ...message, callAgentFunction: { ...message.callAgentFunction, functionCallId: id } };
    }
    const response = message.rendererFunctionResponse;
    try {
      const result = this.outbound?.(message);
      Promise.resolve(result).catch((error) => { if (!this.closed && this.generation === generation) this.report(error); });
    } catch (error) { this.report(error); }
    if (response) {
      const entry = this.incoming.get(response.functionCallId);
      if (entry) {
        this.incoming.delete(response.functionCallId);
        clearTimeout(entry.timer);
        this.remember(response.functionCallId, entry.signature);
        entry.resolve();
      }
    }
  }

  remember(id, signature) {
    this.finished.set(id, signature);
    if (this.finished.size > 512) this.finished.delete(this.finished.keys().next().value);
  }

  callAgentFunction(surfaceId, fn, options = {}) {
    if (this.closed) return Promise.reject(new RpcError('SURFACE_CLOSED'));
    const declaration = this.functions.find((item) => item.catalogId === fn?.catalogId && item.name === fn?.['@call']);
    if (!declaration || declaration.allowedCallers === 'agentOnly') return Promise.reject(new RpcError('INVALID_FUNCTION_CALL', 'Unregistered agent function or disallowed caller'));
    if (!this.outbound) return Promise.reject(new RpcError('TRANSPORT_UNAVAILABLE', 'onRpcEnvelope is required for agent calls'));
    const id = options.functionCallId ?? crypto.randomUUID();
    const timeout = options.timeoutMs ?? 30000;
    if (typeof surfaceId !== 'string' || !surfaceId || typeof id !== 'string' || !id || this.pending.has(id) || this.incoming.has(id) || this.finished.has(id) || !Number.isInteger(timeout) || timeout < 1 || timeout > 30000) return Promise.reject(new RpcError('INVALID_FUNCTION_CALL', 'Invalid surface, callId or timeout'));
    if (this.pending.size >= 256) return Promise.reject(new RpcError('RESOURCE_EXHAUSTED'));
    if (options.signal?.aborted) return Promise.reject(new RpcError('CANCELLED'));
    const args = fn.args ?? {};
    if (!args || typeof args !== 'object' || Array.isArray(args)) return Promise.reject(new RpcError('INVALID_FUNCTION_CALL', 'args must be an object'));
    return new Promise((resolve, reject) => {
      const entry = { surfaceId, resolve, reject, generation: this.generation };
      this.pending.set(id, entry);
      const settle = (error, value) => {
        if (this.pending.get(id) !== entry) return;
        this.pending.delete(id);
        this.coreIds.delete(entry.coreId);
        options.signal?.removeEventListener('abort', entry.abort);
        this.remember(id, 'agent');
        error ? reject(error) : resolve(value);
      };
      entry.abort = () => {
        const coreId = entry.coreId;
        settle(new RpcError('CANCELLED'));
        if (coreId) this.getSurface().writeStream(JSON.stringify({ version: '1.0', agentFunctionResponse: { functionCallId: coreId, error: { code: 'CANCELLED', message: 'Call cancelled by host' } } }) + '\n');
      };
      entry.cancel = (code) => {
        const coreId = entry.coreId;
        settle(new RpcError(code));
        if (coreId && !this.closed) this.getSurface().writeStream(JSON.stringify({ version: '1.0', agentFunctionResponse: { functionCallId: coreId, error: { code, message: 'Call closed by host' } } }) + '\n');
      };
      options.signal?.addEventListener('abort', entry.abort, { once: true });
      try {
        entry.coreId = this.getSurface().invokeAgentFunction(surfaceId, fn['@call'], JSON.stringify(args), timeout, fn.catalogId, (payload) => queueMicrotask(() => {
          if (entry.generation !== this.generation || this.closed) return;
          try {
            const response = JSON.parse(payload);
            settle(response.error ? new RpcError(response.error.code, response.error.message) : null, response.result);
          } catch (error) { settle(error); }
        }));
        if (!entry.coreId) settle(new RpcError('SURFACE_NOT_READY'));
        else this.coreIds.set(entry.coreId, id);
      } catch (error) { settle(error); }
    });
  }

  handleRpc(input) {
    if (this.closed) throw new RpcError('SURFACE_CLOSED');
    const message = JSON.parse(JSON.stringify(input));
    if (message.version !== '1.0' || Object.keys(message).length !== 2) throw new RpcError('INVALID_REQUEST');
    if (message.agentFunctionResponse) {
      const response = message.agentFunctionResponse;
      const entry = this.pending.get(response.functionCallId);
      if (!entry) return Promise.resolve();
      response.functionCallId = entry.coreId;
      this.getSurface().writeStream(JSON.stringify(message) + '\n');
      return Promise.resolve();
    }
    const request = message.callRendererFunction;
    if (!request || typeof request.functionCallId !== 'string' || !request.functionCallId || !request.callFunction) throw new RpcError('INVALID_REQUEST');
    const id = request.functionCallId;
    if (this.pending.has(id)) throw new RpcError('DUPLICATE_REQUEST', 'Call ID is already used by an agent call');
    const signature = JSON.stringify(message);
    const existing = this.incoming.get(id);
    if (existing) {
      if (existing.signature !== signature) throw new RpcError('DUPLICATE_REQUEST', 'Conflicting request with same callId');
      return existing.promise;
    }
    if (this.finished.has(id)) {
      if (this.finished.get(id) !== signature) throw new RpcError('DUPLICATE_REQUEST');
      return Promise.resolve();
    }
    if (this.incoming.size >= 256) throw new RpcError('RESOURCE_EXHAUSTED');
    let resolve, reject;
    const promise = new Promise((done, fail) => { resolve = done; reject = fail; });
    const entry = { signature, promise, resolve, reject, surfaceId: request.surfaceId, generation: this.generation };
    this.incoming.set(id, entry);
    entry.timer = setTimeout(() => {
      if (this.incoming.get(id) !== entry) return;
      this.incoming.delete(id);
      this.remember(id, signature);
      reject(new RpcError('TIMEOUT', 'Renderer call did not produce a response'));
    }, 31000);
    try { this.getSurface().writeStream(JSON.stringify(message) + '\n'); } catch (error) { clearTimeout(entry.timer); this.incoming.delete(id); reject(error); }
    return promise;
  }

  async execute(request) {
    const entry = this.incoming.get(request.requestId);
    if (!entry || this.closed || entry.generation !== this.generation) return;
    entry.surfaceId = request.surfaceId;
    const declaration = this.functions.find((item) => item.catalogId === request.catalogId && item.name === request.name);
    let value, error;
    let failed = false;
    try {
      if (!declaration?.handler) throw new RpcError('UNKNOWN_FUNCTION', 'No renderer implementation');
      value = await declaration.handler(request.args, { surfaceId: request.surfaceId, functionCallId: request.requestId, catalogId: request.catalogId });
      JSON.stringify(value ?? null);
    } catch (cause) { failed = true; error = cause; }
    if (this.closed || this.incoming.get(request.requestId) !== entry || entry.generation !== this.generation) return;
    try {
      if (failed) this.getSurface().failRendererFunction(request.surfaceId, request.requestId, typeof error?.code === 'string' ? error.code : 'INTERNAL_ERROR', error instanceof Error ? error.message : String(error));
      else this.getSurface().respondRendererFunction(request.surfaceId, request.requestId, JSON.stringify(value ?? null));
    } catch (cause) { this.report(cause); }
  }

  cancelSurfaceCalls(surfaceId, code = 'CANCELLED') {
    for (const entry of [...this.pending.values()]) if (surfaceId == null || entry.surfaceId === surfaceId) entry.cancel(code);
    for (const [id, entry] of this.incoming) {
      if (surfaceId != null && entry.surfaceId !== surfaceId) continue;
      this.incoming.delete(id);
      clearTimeout(entry.timer);
      this.remember(id, entry.signature);
      entry.reject(new RpcError(code));
      if (!this.closed) this.getSurface().failRendererFunction(entry.surfaceId, id, code, 'Call closed by host');
    }
  }

  reset(closed = false) {
    this.closed = closed;
    this.cancelSurfaceCalls(null, closed ? 'SURFACE_CLOSED' : 'CANCELLED');
    this.generation++;
  }
}
