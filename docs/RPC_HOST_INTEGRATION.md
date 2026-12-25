
# A2UI v1.0 Bidirectional RPC — Host Integration Guide (PR-6b)

Status: **DRAFT — PR-6b**
Audience: integrators of
`a2ui-render-android`, `OpenKuiklyA2UIIOSRender`, `a2ui-render-ohos`
Scope: wire-protocol & bridge APIs only — business-level function
registration is still per-app and out of scope.

## Compose Page routing

Pure Kuikly Compose uses `a2ui-compose`; see the [Compose Page integration guide](A2UI_INTEGRATION_COMPOSE_PAGE.md). Configure `runtime.emitWireMessage`, `runtime.onRpcRequest` / `onRpcCancel` and `runtime.invokeLocalFunction` on the owning `A2UIComposeController`, route replies to that instance, and schedule `runtime.expireRpcRequests()` when no input arrives. Async completion must return to the owning Kuikly Context. The `WRITE_STREAM`, methodId 108 and BridgeManager channels below describe the historical DSL/native bridge, not the Compose API. Shared wire identity, authorization and lifecycle rules still apply.

---

## 1. What changed in PR-6a / PR-6b

| PR | What landed |
|---|---|
| PR-6a | Kotlin core: `A2UIRpcDispatcher`, inbound parsing of 4 wire keys, outbound serialisation hooks, `BridgeManager` public API (typed). |
| PR-6b | New `methodId = 108` (`SEND_RPC_ENVELOPE`) on the Kotlin→native channel; JSON-flavored `BridgeManager` APIs for Java/ObjC/ArkTS hosts; iOS `A2UIRpcBridge` facade; Android `A2UIRpcBridge` facade; OHOS pre-dispatch inside `A2UIOhosPager`. |

KuiklyUI-A2UI supports A2UI 1.0 only. Every wire envelope must carry `"version": "1.0"`; other versions and mixed-version streams are not supported. Native bridge parameter names are not wire-protocol aliases.

---

## 2. Wire protocol (recap)

Four new top-level envelope keys on the v1.0 stream
(see `evolution_guide.md §Bidirectional function calls`):

* `callRendererFunction` — agent → renderer
* `rendererFunctionResponse` — renderer → agent (reply to the above)
* `callAgentFunction` — renderer → agent
* `agentFunctionResponse` — agent → renderer (reply to the above)

Common envelope shape:

```json
{
  "version": "1.0",
  "callRendererFunction": {
    "surfaceId": "surface-1",
    "functionCallId": "req-abcdef",
    "callFunction": {
      "@call": "openPage",
      "catalogId": "example.com:renderer_functions",
      "args": { "route": "/profile" }
    }
  }
}
```

`functionCallId` and `callFunction` are required; this direction also requires
`callFunction.catalogId`. `surfaceId` is optional: without it, evaluation uses
an empty surface-independent root context. The example business catalog and
function must be explicitly registered by the host. `timeoutMs` belongs to
host/native execution policy, not the A2UI wire envelope.

Response shape (exactly one of `value` / `error`):

```json
{
  "version": "1.0",
  "rendererFunctionResponse": {
    "functionCallId": "req-abcdef",
    "value": { "status": "ok" }
  }
}
```

Failure uses `"error": {"code":"UNKNOWN_FUNCTION","message":"No matching implementation"}`
instead of `value`. Both response types require only the matching
`functionCallId` plus exactly one result branch. They do not accept `surfaceId`,
`requestId`, `result`, `details`, or timeout fields.

Built-in error codes (see `A2UIRpcError.Codes`):

`UNKNOWN_FUNCTION`, `INVALID_ARGS`, `USER_CANCELLED`, `TIMEOUT`,
`INTERNAL_ERROR`, `WIRE_FORMAT_ERROR`, `SURFACE_CLOSED`.
Hosts MAY introduce extra codes using the `x-` prefix.

---

## 3. Inbound path (agent → renderer)

The agent's wire frames enter the renderer through the normal
`WRITE_STREAM` channel — **no new methodId is needed on this direction**.
The Kotlin core parses the envelope, drops it into
`A2UIRpcDispatcher.pending`, and calls the host-registered handler.

### 3.1 Android (Java / Kotlin)

Register the business function with the current platform's precise
`(catalogId, name)` implementation API before writing the stream. The host
handler receives evaluated arguments; routing and authorization remain host
responsibilities. Do not decode an A2UI wire call as a flat
`requestId/name/args` object. Its function expression is under `callFunction`,
and the response must copy `functionCallId` as shown in §2. Consult the
[current custom function guide](A2UI_CUSTOM_FUNCTION_GUIDE.md) for the native
registration boundary; bridge facade signatures are platform-specific.

### 3.2 iOS (Swift)

Use the current iOS precise function implementation registration API and
follow the same identity and authorization rules as Android. Native return
value decoding metadata belongs to registration, not the wire function call.
Forward only the standard `rendererFunctionResponse` envelope to the agent:
`functionCallId` plus exactly one `value` / `error`. Do not introduce response
`surfaceId`, `requestId`, `result`, or `details` through Swift bridge arguments.

### 3.3 HarmonyOS (ArkTS)

Register `A2UIBridgeModule` with a method the Kotlin core expects:

```ts
// A2UIBridgeModule.ets
rpcEnvelope(envelopeJson: string): string | null {
    // outbound (Kotlin → native); see §4
}
```

Inbound (agent → renderer) arrives through the stream `WRITE_STREAM` path
as a standard A2UI 1.0 envelope; ArkTS does not see it directly. To expose it to the
ArkTS layer, wrap `BridgeManager.setRendererFunctionJsonHandler` in a
small NAPI shim and forward the JSON string up.

---

## 4. Outbound path (Kotlin → native)

The Kotlin core emits outbound RPC envelopes through
**methodId `108` (`SEND_RPC_ENVELOPE`)**:

```
SEND_RPC_ENVELOPE(instanceId, envelopeJson, null, null, null, null)
```

* `instanceId` — the surface's instanceId.
* `envelopeJson` — a complete JSON object carrying either
  `rendererFunctionResponse` or `callAgentFunction`
  (with `"version": "1.0"` at the top level).

### 4.1 Android — intercept in `A2UISurfaceView.callNative(...)`

```kotlin
override fun callNative(methodId: Int, arg0: Any?, arg1: Any?, /* ... */): Any? {
    if (methodId == A2UINativeMethod.SEND_RPC_ENVELOPE) {
        val envelopeJson = arg1 as String
        agentTransport.send(envelopeJson)   // WebSocket / SSE / ...
        return null
    }
    // fall through to the existing switch
}
```

### 4.2 iOS — intercept in `A2UISurfaceView.callNative(...)`

```swift
@objc(callNativeMethodId:arg0:arg1:arg2:arg3:arg4:arg5:)
func callNative(methodId: Int32, arg0: Any?, arg1: Any?, /* ... */) -> Any? {
    if methodId == 108 /* SEND_RPC_ENVELOPE */ {
        if let envelope = arg1 as? String {
            agentTransport.send(envelope)
        }
        return nil
    }
    // fall through to the existing switch
}
```

### 4.3 HarmonyOS — already wired

`A2UIOhosPager.callNativeImpl` in this repo pre-dispatches
`SEND_RPC_ENVELOPE` to `A2UIBridgeModule.rpcEnvelope(envelopeJson)`.
Your ArkTS `A2UIBridgeModule` just needs the method:

```ts
public rpcEnvelope(envelopeJson: string): string | null {
    this.agentTransport.send(envelopeJson)
    return null
}
```

---

## 5. Kuikly-embedded mode (fallback path)

When there is no per-surface `NativeBridge` (i.e. A2UI is hosted inside
a Kuikly page), the core dispatches outbound traffic through the
standard Module channel:

```
A2UIBridgeModule.rpcEnvelope(envelopeJson)     // syncCall = 0
```

Three platforms implement this module today for other A2UI methods
(`showDateTimePicker`, `executeFunctionCall`, `invokeCustomFunction`);
`rpcEnvelope` follows the same pattern and must be added by each host.

---

## 6. Renderer-initiated RPCs (renderer → agent)

Register the remote function and its routing policy explicitly; membership in
a capability name set alone does not enable agent execution. The standard
outbound wire shape is:

```json
{"version":"1.0","callAgentFunction":{"surfaceId":"surface-1","functionCallId":"agent-1","callFunction":{"@call":"fetchUser","catalogId":"example.com:agent_functions","args":{"id":42}}}}
```

`surfaceId`, `functionCallId`, and `callFunction` are required. The agent replies
through the normal stream channel:

```json
{"version":"1.0","agentFunctionResponse":{"functionCallId":"agent-1","value":{"name":"Alice"}}}
```

On failure, replace `value` with `error: {code, message}`. The callback and timeout
configuration are native execution concerns, not additional wire properties.
Correlation and completion must be cleaned up on reply, timeout, or surface close.

---

## 7. Lifecycle & threading

* All APIs are expected to be called on the **Kuikly context thread**
  (same thread as `A2UICoreEntry.callKotlinMethod`). Hosts on other
  threads must hop first.
* Completion for a given wire `functionCallId` is **idempotent-ish**:
  late / duplicate calls after the dispatcher has already removed the
  pending (e.g. due to timeout) are dropped with a warn log.
* Surface destruction (`A2UIBridgeManager.destroyInstance`) calls
  `A2UIRpcDispatcher.cancelAll(null)`, which fires any pending
  renderer-initiated `onComplete` with `SURFACE_CLOSED`.

---

## 8. Checklist for a host SDK upgrade

- [ ] Recognize `methodId = 108` in `A2UISurfaceView.callNative(...)`.
- [ ] (Optional, embedded mode) Add `rpcEnvelope(envelopeJson)` to
      `A2UIBridgeModule`.
- [ ] Register at least one agent transport binding
      (`A2UIRpcBridge.setHandler` or the Java/ObjC facade).
- [ ] Forward the raw envelope string to your agent channel
      (WebSocket / HTTP / SSE) without additional transformation.
- [ ] Deliver agent-side replies back into the renderer by appending
      them as regular stream chunks via `WRITE_STREAM`.

