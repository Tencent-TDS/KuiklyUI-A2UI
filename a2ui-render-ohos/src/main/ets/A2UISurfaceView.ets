/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import {
  Kuikly,
  IKuiklyViewDelegate,
  KRNativeRenderController,
  KRRenderViewExportCreator,
  KRRenderModuleExportCreator,
  KRRecord,
  KuiklyRenderBaseModule,
  KRAny,
  KuiklyRenderCallback,
  KuiklyRenderBaseView,
  ViewsRegisterEntry
} from '@kuikly-open/render';
import { a2uiNativeManager } from './A2UINativeManager';
import { A2UIThemeStore } from './A2UIThemeStore';
import { promptAction, display, ComponentContent } from '@kit.ArkUI';
import { UIContext } from '@ohos.arkui.UIContext';
import { common, Want } from '@kit.AbilityKit';

/**
 * Global registry mapping instanceId → contentHeight callback.
 * This is needed because KRNativeInstance.moduleCreatorRegistry is global (static),
 * so all A2UISurfaceView instances share the same A2UIBridgeModule creator.
 * When multiple A2UISurfaceView instances exist, the Module uses its instanceId
 * (set via init()) to look up the correct callback for each instance.
 */
const a2uiHeightCallbackRegistry = new Map<string, (height: number) => void>();

/**
 * Global registry mapping instanceId → action callback.
 * Used to dispatch action events from A2UIBridgeModule to the correct A2UISurfaceView instance.
 */
const a2uiActionCallbackRegistry = new Map<string, (tag: number, action: string) => void>();

function actionSurfaceId(action: string): string | null {
  try {
    const envelope = JSON.parse(action) as Record<string, Object>;
    const payload = envelope['action'] as Record<string, Object>;
    if (!payload) return null;
    const surfaceId = payload['surfaceId'];
    return typeof surfaceId === 'string' ? surfaceId as string : null;
  } catch (_e) {
    return null;
  }
}

/**
 * Global registry mapping instanceId → picker callback.
 * Used to dispatch showDateTimePicker requests from A2UIBridgeModule to the correct
 * A2UISurfaceViewController instance, which then shows the native picker dialog.
 */
const a2uiPickerCallbackRegistry = new Map<string, (configJson: string) => void>();

/**
 * Global registry mapping instanceId → outbound RPC envelope callback.
 *
 * Populated by [A2UISurfaceViewController.setRpcEnvelopeOutboundHandler].
 * Native-page hosts use this to forward A2UI v1.0 outbound envelopes
 * (serialised `callAgentFunction` / error responses) onto their agent
 * transport (WebSocket / SSE / …). When no callback is registered for
 * an incoming envelope, it is logged and dropped; the KMP-side dispatcher
 * timeout machinery will eventually fail any pending onComplete with
 * `A2UIRpcError.Codes.TIMEOUT`.
 */
const a2uiRpcOutboundCallbackRegistry = new Map<string, (envelopeJson: string) => void>();

/**
 * Handler type for a custom A2UI function.
 *
 * - `args`  : Resolved argument object from the A2UI stream.
 * - returns : One of:
 *     - string   for return type "string"
 *     - boolean  for "boolean"
 *     - number   for "number"
 *     - array    for "array" (also accepted as a JSON string)
 *     - anything for "void"
 *
 * Threading:
 *   * SYNC handlers run on the Kuikly Context Thread. Keep the work brief.
 *   * ASYNC handlers (void only) run on the ArkTS main event loop and their
 *     return value is ignored.
 */
export type A2UICustomFunctionHandler = (args: Record<string, Object>) => Object | null;

/**
 * Global handler table. Registrations are process-wide and survive across
 * A2UISurfaceView instances. See [registerA2UICustomFunction] below.
 */
const a2uiCustomFunctionHandlers = new Map<string, A2UICustomFunctionHandler>();

/**
 * Global descriptor table. Keyed by function name → "returnType|invokeMode".
 * Used to replay registrations to the Kotlin core when a new surface boots up.
 */
const a2uiCustomFunctionDescriptors = new Map<string, string>();

function customFunctionKey(name: string, catalogId: string = ''): string {
  return JSON.stringify([catalogId, name]);
}

function customFunctionName(key: string): string {
  return (JSON.parse(key) as string[])[1];
}

// region Custom Render View Registration

/**
 * Global custom render view creator table.
 * Keyed by viewName → creator function.
 */
const a2uiCustomViewCreators = new Map<string, KRRenderViewExportCreator>();

@Builder
function buildUnavailableA2UIView(_view: KuiklyRenderBaseView) {
  Column() {}
}

class A2UIUnavailableRenderView extends KuiklyRenderBaseView {
  createArkUIView(): ComponentContent<KuiklyRenderBaseView> {
    return new ComponentContent<KuiklyRenderBaseView>(this.getUIContext() as UIContext,
      wrapBuilder<[KuiklyRenderBaseView]>(buildUnavailableA2UIView), this);
  }
}

function createRegisteredA2UIView(viewName: string): KuiklyRenderBaseView {
  const creator = a2uiCustomViewCreators.get(viewName);
  return creator ? creator() : new A2UIUnavailableRenderView();
}

/**
 * Size returned by an [A2UICustomViewMeasurer]. Width and height are
 * expressed in vp (OHOS Kuikly's native layout unit); return `0` on an
 * axis to tell the Flex engine to fall back to the parent-provided
 * constraint or the JSON-side `width` / `height` hard override.
 */
export interface A2UICustomViewSize {
  width: number;
  height: number;
}

/**
 * Optional intrinsic-size measurer attached to a custom render view at
 * registration time. The framework calls it synchronously on the Kuikly
 * Context Thread whenever the Flex engine needs an intrinsic size for the
 * registered component — exactly the role an `IKuiklyRenderShadowExport`
 * fills on Android or `+hrv_createShadow` fills on iOS.
 *
 * Returning `null` (or omitting the registration entirely) delegates to
 * A2UI's default fallback: `width = parent cross-axis constraint`,
 * `height = 0`. Authors may still supply `width` / `height` in JSON as a
 * hard override; those always win over the measurer result (see
 * `A2UICustomComponentView.measure` on the KMP side).
 *
 * Threading: the function runs inline on the Kuikly Context Thread, so
 * keep it synchronous and fast — do not `await`, do not block on IO. If
 * the final size depends on async work (e.g. a WebView's loaded content
 * height) wait for the async callback and then call
 * [notifyA2UICustomViewSizeChanged] with the new size; that path triggers
 * a cheap second layout only when the dimensions actually changed.
 *
 * Props note:
 *   The measurer intentionally does *not* receive the live view instance.
 *   The property values that influence intrinsic size are usually hoisted
 *   into the enclosing closure when the author passes a creator — e.g.
 *   `registerA2UICustomRenderView('A2UIWeb', () => { const view = new …;
 *   view.minHeight = 240; return view; }, (cw, ch) => ({ width: cw,
 *   height: 240 }))` — so there is no need to re-plumb the instance into
 *   every measurer call. Dynamic-size scenarios (content height arriving
 *   after an async load) go through [notifyA2UICustomViewSizeChanged]
 *   instead.
 *
 * @param constraintWidth   Cross-axis constraint from the parent (vp).
 * @param constraintHeight  Main-axis constraint from the parent (vp); `-1`
 *                          when unconstrained.
 */
export type A2UICustomViewMeasurer = (
  constraintWidth: number,
  constraintHeight: number
) => A2UICustomViewSize | null;

/**
 * Global measurer table — `viewName → measurer`. Entries are optional;
 * only the views whose authors want to control intrinsic size appear
 * here. The companion to [a2uiCustomViewCreators] above.
 */
const a2uiCustomViewMeasurers = new Map<string, A2UICustomViewMeasurer>();

/**
 * Register a custom render view **globally**. Once registered, the view is
 * available to every A2UISurfaceView instance in this process, both existing
 * and future ones.
 *
 * This API is aligned with the Kuikly DSL custom component registration flow.
 * The same KuiklyRenderBaseView implementation used in Kuikly DSL can be
 * reused here without modification.
 *
 * ### Optional [measurer]
 *
 * Supply [measurer] when the component's intrinsic size is something you
 * can compute from constants or constraints — e.g. a WebView whose
 * design height is always 240 vp. A2UI calls it synchronously on the
 * Kuikly Context Thread whenever the Flex engine needs an intrinsic
 * size, exactly where `IKuiklyRenderShadowExport` runs on Android and
 * `+hrv_createShadow` runs on iOS. See [A2UICustomViewMeasurer] for the
 * threading / return-value contract.
 *
 * If [measurer] is omitted, A2UI falls back to
 * `width = parent cross-axis constraint`, `height = 0`; authors can
 * still pin the size by writing `width` / `height` in the JSON
 * component spec, which always wins.
 *
 * ### Second-pass resize
 *
 * For async-sized components (e.g. a WebView whose content height is
 * only known after `onPageEnd`), register a best-guess size via
 * [measurer] and later call [notifyA2UICustomViewSizeChanged] from the
 * async callback. The second-pass path only triggers a layout when the
 * dimensions actually changed.
 *
 * @param viewName The view name as it appears in the A2UI protocol
 *                 (e.g. "KRMyCustomView"). Must match the viewName used in
 *                 createView commands.
 * @param creator  A factory function that creates the view instance.
 * @param measurer Optional intrinsic-size resolver — see
 *                 [A2UICustomViewMeasurer].
 */
export function registerA2UICustomRenderView(
  viewName: string,
  creator: KRRenderViewExportCreator,
  measurer?: A2UICustomViewMeasurer
): void {
  if (viewName.length === 0) {
    return;
  }
  a2uiCustomViewCreators.set(viewName, creator);
  ViewsRegisterEntry.registerViewCreator(viewName, (): KuiklyRenderBaseView => createRegisteredA2UIView(viewName));
  if (measurer) {
    a2uiCustomViewMeasurers.set(viewName, measurer);
  } else {
    a2uiCustomViewMeasurers.delete(viewName);
  }
  // Push into the KMP-side A2UICustomViewRegistry directly so Kuikly-page
  // hosts (whose business Pagers don't override onReceivePagerEvent) also
  // see the registration. Idempotent w.r.t. native-mode which registers
  // via `dispatchRegisterCustomView` below.
  a2uiNativeManager.registerA2UICustomViewInKmp(viewName);
  // Broadcast to already-live surfaces so their Kotlin cores learn about it
  // immediately (also handled by replay on future surfaces via ready-hook).
  for (const c of a2uiLiveControllers) {
    c.dispatchRegisterCustomView(viewName);
  }
}

/**
 * Unregister a previously registered custom render view.
 * Safe to call for names that were never registered.
 */
export function unregisterA2UICustomRenderView(viewName: string): void {
  if (viewName.length === 0) {
    return;
  }
  a2uiCustomViewCreators.delete(viewName);
  a2uiCustomViewMeasurers.delete(viewName);
  a2uiNativeManager.unregisterA2UICustomViewInKmp(viewName);
  for (const c of a2uiLiveControllers) {
    c.dispatchUnregisterCustomView(viewName);
  }
}

/**
 * Report that an already-rendered custom view's intrinsic size has
 * changed — typically from an async callback inside the view's own
 * implementation (e.g. a WebView's `onPageEnd` learning the content
 * height). Pass the live view instance you were given from your creator;
 * A2UI reads its `instanceId` and `viewTag` through the public getters
 * and forwards the new size to the KMP side.
 *
 * The downstream KMP-side `A2UICustomComponentView.handleNativeResize`
 * is a **no-op when neither dimension changed meaningfully** (0.5 vp
 * tolerance), so the caller can be noisy without triggering redundant
 * layout passes.
 *
 * Pass `0` on an axis to leave that axis unchanged — e.g. a WebView
 * usually only wants to update `height`, not `width`.
 *
 * Safe to call from any thread; the KMP side hops onto the correct
 * Kuikly Context Thread via `com_tencent_kuikly_ScheduleContextTask`
 * before touching the Flex tree.
 *
 * @param view   The custom view instance whose size changed. If the
 *               view has not been attached to the renderer yet
 *               (`getInstanceId()` returns an empty string) the call is
 *               a silent no-op.
 * @param width  New intrinsic width in vp, or `0` to keep the current
 *               width.
 * @param height New intrinsic height in vp, or `0` to keep the current
 *               height.
 */
export function notifyA2UICustomViewSizeChanged(
  view: KuiklyRenderBaseView,
  width: number,
  height: number
): void {
  const pagerId: string = view.getInstanceId();
  const nativeRef: number = view.getViewTag();
  if (pagerId.length === 0 || nativeRef <= 0) {
    return;
  }
  a2uiNativeManager.notifyCustomViewResizeInKmp(pagerId, nativeRef, width, height);
}

export const A2UI_BINDING_TOKENS_PROP: string = '__a2uiBindingTokens';

/** Read and cache the token received by setProp for the corresponding user interaction. */
export function getA2UICustomPropertyBindingToken(tokensJson: string, property: string): string | undefined {
  try {
    const tokens: Record<string, string> = JSON.parse(tokensJson) as Record<string, string>;
    const token: string = tokens[property];
    return typeof token === 'string' && token.length > 0 ? token : undefined;
  } catch (_) {
    return undefined;
  }
}

/** valueJson is one standard JSON value. Never call this from programmatic setProp. */
export function notifyA2UICustomPropertyChanged(
  view: KuiklyRenderBaseView,
  property: string,
  valueJson: string,
  token: string
): boolean {
  return a2uiNativeManager.notifyCustomPropertyChangedInKmp(
    view.getInstanceId(), view.getViewTag(), property, valueJson, token
  );
}

// endregion

/**
 * Currently-live controllers. Used to broadcast register/unregister calls
 * that arrive after some surfaces have already booted.
 */
const a2uiLiveControllers: A2UISurfaceViewController[] = [];

/**
 * Register a custom A2UI function **globally**. Once registered, every
 * A2UISurfaceView in this process — created before or after the call —
 * will be able to invoke it via the standard functionCall mechanism.
 *
 * Reserved names (built-in A2UI 1.0 functions) are ignored by the
 * Kotlin registry.
 *
 * @param name       Function name as it appears in the A2UI catalog.
 * @param returnType One of "string" | "boolean" | "number" | "array" | "void".
 * @param invokeMode One of "sync" | "async". Non-void functions are treated as SYNC.
 * @param handler    Callback that performs the work.
 */
export function registerA2UICustomFunction(
  name: string,
  returnType: string,
  invokeMode: string,
  handler: A2UICustomFunctionHandler
): void {
  if (name.length === 0) {
    return;
  }
  const spec = `${returnType}|${invokeMode}`;
  const key = customFunctionKey(name);
  a2uiCustomFunctionHandlers.set(key, handler);
  a2uiCustomFunctionDescriptors.set(key, spec);
  // Push descriptor into the KMP-side A2UICustomFunctionRegistry directly.
  // Native mode also registers via `dispatchRegisterCustomFunction` below
  // (through A2UIPager.onReceivePagerEvent); the KMP register call is
  // idempotent so double-write is safe.
  a2uiNativeManager.registerA2UICustomFunctionInKmp(name, spec);
  for (const c of a2uiLiveControllers) {
    c.dispatchRegisterCustomFunction(name, spec);
  }
}

export function registerA2UICatalogFunctionImplementation(
  catalogId: string,
  name: string,
  returnType: string,
  invokeMode: string = 'sync',
  handler: A2UICustomFunctionHandler,
  allowedCallers: string | null = null,
  requiresUserActivation: boolean = false
): void {
  registerA2UICatalogFunction(catalogId, name, returnType, invokeMode, handler,
    allowedCallers, requiresUserActivation);
}

interface A2UICatalogFunctionSpec {
  catalogId: string;
  name: string;
  returnType: string;
  invokeMode: string;
  allowedCallers?: string;
  requiresUserActivation: boolean;
  hasLocalImplementation: boolean;
}

export function registerA2UICatalogFunction(
  catalogId: string,
  name: string,
  returnType: string,
  invokeMode: string = 'sync',
  handler: A2UICustomFunctionHandler | null = null,
  allowedCallers: string | null = null,
  requiresUserActivation: boolean = false,
  hasLocalImplementation: boolean = false
): void {
  if (name.trim().length === 0 || catalogId.trim().length === 0) throw new Error('Catalog and function names must not be empty');
  if (!['string', 'boolean', 'number', 'array', 'object', 'validationResult', 'void'].includes(returnType)) throw new Error('Invalid function return type');
  if (invokeMode !== 'sync' && invokeMode !== 'async') throw new Error('Invalid function invoke mode');
  if (handler !== null && invokeMode !== 'sync') throw new Error('Catalog async local functions require a completion/error protocol; register sync instead');
  const descriptor: A2UICatalogFunctionSpec = {
    catalogId: catalogId, name: name, returnType: returnType, invokeMode: invokeMode,
    requiresUserActivation: requiresUserActivation, hasLocalImplementation: hasLocalImplementation || handler !== null
  };
  if (allowedCallers !== null) {
    if (!['rendererOnly', 'agentOnly', 'rendererOrAgent'].includes(allowedCallers)) throw new Error('Invalid caller policy');
    descriptor.allowedCallers = allowedCallers;
  }
  const key = customFunctionKey(name, catalogId);
  const spec = JSON.stringify(descriptor);
  if (handler !== null) a2uiCustomFunctionHandlers.set(key, handler);
  else a2uiCustomFunctionHandlers.delete(key);
  a2uiCustomFunctionDescriptors.set(key, spec);
  a2uiNativeManager.registerA2UICustomFunctionInKmp(name, spec);
  for (const controller of a2uiLiveControllers) {
    controller.dispatchRegisterCustomFunction(name, spec);
  }
}

/**
 * Reverse of [registerA2UICustomFunction]. Safe to call for unknown names.
 */
export function unregisterA2UICustomFunction(name: string): void {
  if (name.length === 0) {
    return;
  }
  a2uiCustomFunctionHandlers.delete(customFunctionKey(name));
  a2uiCustomFunctionDescriptors.delete(customFunctionKey(name));
  a2uiNativeManager.unregisterA2UICustomFunctionInKmp(name);
  for (const c of a2uiLiveControllers) {
    c.dispatchUnregisterCustomFunction(name);
  }
}

const a2uiCatalogViewBindings = new Map<string, string>();

function catalogNameHex(value: string): string {
  const encoded = encodeURIComponent(value);
  let result = '';
  for (let index = 0; index < encoded.length; index++) {
    if (encoded[index] === '%') {
      result += encoded.substring(index + 1, index + 3).toLowerCase();
      index += 2;
    } else {
      result += encoded.charCodeAt(index).toString(16).padStart(2, '0');
    }
  }
  return result;
}

export function catalogA2UIRenderViewName(catalogId: string, componentType: string): string {
  if (catalogId.length === 0 || componentType.length === 0) throw new Error('Catalog and component names must not be empty');
  return `A2UICatalog_${catalogNameHex(catalogId)}_${catalogNameHex(componentType)}`;
}

export function registerA2UICatalogRenderView(
  catalogId: string,
  componentType: string,
  creator: KRRenderViewExportCreator,
  measurer?: A2UICustomViewMeasurer,
  writableProperties: Record<string, string> = {}
): string {
  const viewName = catalogA2UIRenderViewName(catalogId, componentType);
  registerA2UICustomRenderView(viewName, creator, measurer);
  const binding = JSON.stringify({ catalogId: catalogId, componentType: componentType, viewName: viewName,
    writableProperties: writableProperties });
  a2uiCatalogViewBindings.set(customFunctionKey(componentType, catalogId), binding);
  a2uiNativeManager.registerCatalogViewInKmp(binding);
  for (const controller of a2uiLiveControllers) controller.dispatchCatalogEvent(A2UIEvent.REGISTER_CATALOG_VIEW, binding);
  return viewName;
}

export function unregisterA2UICatalogRenderView(catalogId: string, componentType: string): void {
  const key = customFunctionKey(componentType, catalogId);
  const binding = a2uiCatalogViewBindings.get(key);
  if (!binding) return;
  a2uiCatalogViewBindings.delete(key);
  unregisterA2UICustomRenderView(catalogA2UIRenderViewName(catalogId, componentType));
  a2uiNativeManager.unregisterCatalogViewInKmp(binding);
  for (const controller of a2uiLiveControllers) controller.dispatchCatalogEvent(A2UIEvent.UNREGISTER_CATALOG_VIEW, binding);
}

export function unregisterA2UICatalogFunctions(catalogId: string): void {
  const keys = Array.from(a2uiCustomFunctionDescriptors.keys());
  for (const key of keys) {
    const tuple = JSON.parse(key) as string[];
    if (tuple[0] === catalogId) unregisterA2UICatalogFunction(tuple[1], catalogId);
  }
}

// region Icon Registry

/**
 * Reserved icon name used to look up the fallback image when a runtime icon
 * name (typically arriving via data binding) is not registered. Business apps
 * should include this key when calling [registerA2UIIcons] so unregistered
 * names have a predictable rendering.
 *
 * Must stay in sync with `A2UIIconRegistry.FALLBACK_KEY` on the Kotlin side.
 */
export const A2UI_ICON_FALLBACK_KEY: string = '_fallback';

/**
 * Global icon URI table. Kept as a source of truth on the ArkTS side so that
 * newly-created A2UISurfaceView controllers can replay every previously
 * registered icon into their freshly-booted Kotlin core.
 */
const a2uiIconRegistry = new Map<string, string>();

/**
 * Register a batch of business-supplied Icon images **globally**. Once at
 * least one icon has been registered, EVERY A2UI Icon component (including
 * those whose `name` is data-bound at runtime) is rendered via KRImageView
 * instead of the built-in unicode/emoji glyph.
 *
 * URI value contract: any URI understood by the host's `IKRImageAdapter`
 * implementation, e.g. `assets://a2ui_icons/home.png` (rawfile), `file://…`,
 * `https://…`, or a base64 data URI.
 *
 * If an [A2UI_ICON_FALLBACK_KEY] entry is provided, unregistered icon names
 * fall back to it; otherwise the underlying Kotlin registry falls back to
 * the first registered image, then to an empty URI.
 *
 * Uses `Map<string, string>` (not a plain object literal) because ArkTS
 * strict mode forbids untyped object literals and computed property names,
 * which would make constructing a table like `{[FALLBACK_KEY]: ...}` illegal.
 */
export function registerA2UIIcons(icons: Map<string, string>): void {
  icons.forEach((uri: string, name: string) => {
    registerA2UIIcon(name, uri);
  });
}

/**
 * Register or overwrite a single custom Icon image **globally**.
 *
 * @param name Icon `name` as defined by the A2UI protocol (camelCase or
 *             snake_case), or [A2UI_ICON_FALLBACK_KEY].
 * @param uri  Image URI (e.g. `assets://a2ui_icons/home.png`).
 */
export function registerA2UIIcon(name: string, uri: string): void {
  if (name.length === 0 || uri.length === 0) {
    return;
  }
  a2uiIconRegistry.set(name, uri);
  a2uiNativeManager.registerA2UIIconInKmp(name, uri);
  for (const c of a2uiLiveControllers) {
    c.dispatchRegisterIcon(name, uri);
  }
}

/**
 * Reverse of [registerA2UIIcon]. Safe to call for names that were never
 * registered.
 */
export function unregisterA2UIIcon(name: string): void {
  if (name.length === 0) {
    return;
  }
  a2uiIconRegistry.delete(name);
  a2uiNativeManager.unregisterA2UIIconInKmp(name);
  for (const c of a2uiLiveControllers) {
    c.dispatchUnregisterIcon(name);
  }
}

// endregion

/**
 * Internal: invoke a registered custom function.
 *
 * Void ASYNC handlers are dispatched via setTimeout(0) so the caller sees
 * a synchronous null return; every other mode executes inline on the
 * calling thread and returns the raw value (or its JSON encoding for
 * arrays) to the Kotlin coercer.
 */
export type A2UICustomFunctionErrorHandler = (catalogId: string | null, name: string, message: string) => void;
let a2uiCustomFunctionErrorHandler: A2UICustomFunctionErrorHandler | null = null;

export function setA2UICustomFunctionErrorHandler(handler: A2UICustomFunctionErrorHandler | null): void {
  a2uiCustomFunctionErrorHandler = handler;
}

function customFunctionErrorResult(message: string): string {
  return JSON.stringify({ __a2uiFunctionError: message });
}

function customFunctionExplicitError(raw: Object | null): string | null {
  if (raw === null) return null;
  try {
    const object = (typeof raw === 'string' ? JSON.parse(raw as string) : raw) as Record<string, Object>;
    return typeof object.__a2uiFunctionError === 'string' ? object.__a2uiFunctionError as string : null;
  } catch (_e) {
    return null;
  }
}

function reportCustomFunctionAsyncError(catalogId: string | null, name: string, message: string): void {
  console.error(`[A2UI] custom function '${name}' failed: ${message}`);
  try { a2uiCustomFunctionErrorHandler?.(catalogId, name, message); } catch (error) {
    console.error(`[A2UI] custom function error listener threw: ${error}`);
  }
}

function invokeCustomFunctionLocally(name: string, argsJson: string, spec: string): Object | null {
  let key = customFunctionKey(name);
  let catalogId: string | null = null;
  let returnType = 'string';
  let invokeMode = 'sync';
  if (spec.trim().startsWith('{')) {
    try {
      const definition = JSON.parse(spec) as Record<string, Object>;
      if (definition.name !== undefined && (typeof definition.name !== 'string' || definition.name !== name)) return customFunctionErrorResult('Native function name mismatch');
      if (definition.catalogId !== undefined) {
        if (typeof definition.catalogId !== 'string' || (definition.catalogId as string).length === 0) return customFunctionErrorResult('Invalid native function catalogId');
        catalogId = definition.catalogId as string;
        key = customFunctionKey(name, catalogId);
      }
      returnType = typeof definition.returnType === 'string' ? (definition.returnType as string).toLowerCase() : 'string';
      invokeMode = typeof definition.invokeMode === 'string' ? (definition.invokeMode as string).toLowerCase() : 'sync';
    } catch (_e) {
      return customFunctionErrorResult('Invalid native function spec');
    }
  } else {
    const parts = spec.split('|');
    returnType = (parts[0] ?? 'string').toLowerCase();
    invokeMode = (parts[1] ?? 'sync').toLowerCase();
  }
  const handler = a2uiCustomFunctionHandlers.get(key);
  if (!handler) return customFunctionErrorResult(`No native implementation for '${name}'`);
  let args: Record<string, Object> = {};
  try {
    args = JSON.parse(argsJson) as Record<string, Object>;
  } catch (_e) {
    args = {};
  }
  if (returnType === 'void' && invokeMode === 'async') {
    setTimeout(() => {
      try {
        const error = customFunctionExplicitError(handler(args));
        if (error !== null) reportCustomFunctionAsyncError(catalogId, name, error);
      } catch (e) {
        reportCustomFunctionAsyncError(catalogId, name, `${e}`);
      }
    }, 0);
    return null;
  }

  try {
    const raw = handler(args);
    if (raw === null || raw === undefined) {
      return null;
    }
    if (typeof raw === 'object') {
      return JSON.stringify(raw);
    }
    return raw;
  } catch (e) {
    console.error(`[A2UI] custom function '${name}' threw: ${e}`);
    return customFunctionErrorResult(`${e}`);
  }
}

/**
 * Listener interface for A2UI surface events.
 * Allows the hosting page to receive action callbacks from A2UI protocol interactions.
 */
export interface A2UISurfaceViewListener {
  /** Called when a surface is created and ready */
  onSurfaceCreated?: (surfaceId: string) => void;
  /** Called when a surface is destroyed */
  onSurfaceDestroyed?: (surfaceId: string) => void;
  /** Called when the message stream is finished */
  onStreamFinished?: () => void;
  /** Called when an error occurs */
  onError?: (message: string) => void;
  /** Called when an action is dispatched from a user interaction */
  onAction?: (surfaceId: string, tag: number, action: string, params: string | null) => void;
  /** Called when the data model changes due to user interaction (two-way binding) */
  onDataModelChanged?: (dataModelJson: string, changedKey: string) => void;
  /** Called when a Markdown link inside a Text component is tapped */
  onOpenUrl?: (url: string) => void;
}

// region Snapshots exposed to A2UIKuiklyRenderViewSupport
//
// The Kuikly-page hosting bridge (see A2UIKuiklyRenderViewSupport.ets) needs
// to read back everything registered via the top-level `registerA2UI…` APIs
// so it can (a) contribute the correct custom-view creator map to the host
// Kuikly page's IKuiklyViewDelegate and (b) replay custom-function / custom-
// view / icon registrations into the KMP layer via a fresh
// `KRNativeRenderController` — the same replay `onRenderControllerReady`
// does for a native `A2UISurfaceView`. These helpers are intentionally kept
// out of the module's public Index.ets exports; they are `export`ed only
// because ArkTS forbids cross-file access to file-scope `const`s.

/**
 * Snapshot every currently-registered custom render view creator.
 * The bridge merges this into the host Kuikly page's
 * `getCustomRenderViewCreatorRegisterMap()` so that any A2UISurface embedded
 * inside a business Pager can resolve its custom viewNames.
 */
export function snapshotA2UICustomViewCreators(): Map<string, KRRenderViewExportCreator> {
  const creators = new Map<string, KRRenderViewExportCreator>();
  a2uiCustomViewCreators.forEach((_creator: KRRenderViewExportCreator, viewName: string) => {
    creators.set(viewName, (): KuiklyRenderBaseView => createRegisteredA2UIView(viewName));
  });
  return creators;
}

/**
 * Snapshot every currently-registered custom function descriptor
 * (`name → "returnType|invokeMode"`). The bridge replays these entries
 * into a fresh Kuikly-page render controller via
 * `REGISTER_CUSTOM_FUNCTION` events so the enclosed A2UISurfaceDSLView
 * sees exactly the same registrations as a legacy native surface.
 */
export function snapshotA2UICustomFunctionDescriptors(): Map<string, string> {
  const snapshot = new Map<string, string>();
  a2uiCustomFunctionDescriptors.forEach((spec: string, key: string) => {
    snapshot.set(key, spec);
  });
  return snapshot;
}

export function unregisterA2UICatalogFunction(name: string, catalogId: string): void {
  const key = customFunctionKey(name, catalogId);
  a2uiCustomFunctionHandlers.delete(key);
  a2uiCustomFunctionDescriptors.delete(key);
  const payload = JSON.stringify({ catalogId: catalogId, name: name });
  a2uiNativeManager.unregisterA2UICustomFunctionInKmp(payload);
  for (const controller of a2uiLiveControllers) {
    controller.dispatchUnregisterCustomFunction(payload);
  }
}

/**
 * Snapshot every currently-registered icon (`name → uri`). See
 * [snapshotA2UICustomFunctionDescriptors] for the replay contract.
 */
export function snapshotA2UIIconRegistry(): Map<string, string> {
  return new Map(a2uiIconRegistry);
}

/**
 * Local invocation entry for a registered custom function. Exported so the
 * Kuikly-page-side A2UIBridgeModule (bundled with the host page delegate by
 * A2UIKuiklyRenderViewSupport) can dispatch `invokeCustomFunction` calls
 * exactly like the native-mode module does.
 *
 * Signature and semantics are 1:1 with the file-scope `invokeCustomFunctionLocally`.
 */
export function invokeA2UICustomFunctionLocally(
  name: string,
  argsJson: string,
  spec: string
): Object | null {
  return invokeCustomFunctionLocally(name, argsJson, spec);
}

// region DateTime picker helpers (module-scope)
//
// These helpers are shared between two hosting paths:
//
//  1) Legacy Native-page (`A2UISurfaceView`): `A2UISurfaceViewController`
//     registers a per-instance callback into `a2uiPickerCallbackRegistry`,
//     which then calls into `A2UISurfaceView.showDateTimePicker` (the view
//     method retained for backward compatibility). That path bounces
//     through the controller for `notifyPickerResult`.
//
//  2) Kuikly-page embedded (`A2UISurfaceDSLView`): the outer host page's
//     `A2UIBridgeModule.call('showDateTimePicker')` uses these helpers
//     directly and pushes the picker result back through the KMP
//     top-level bridge (`a2uiNotifyPickerResult`), bypassing
//     `A2UISurfaceViewController` (which does not exist in this mode).
//
// Both paths converge here to keep the picker UX identical.

interface A2UIPickerConfig {
  tag: number;
  enableDate: boolean;
  enableTime: boolean;
  value: string;
  label: string;
  min: string;
  max: string;
  /**
   * Present ONLY when the picker request comes from a Kuikly-page hosted
   * A2UISurface (embedded mode). Callers use this to echo the picker
   * result back into the correct KMP DSL bridge via
   * `a2uiNativeManager.notifyPickerResultInKmp(...)`.
   */
  dslInstanceId: string;
}

/**
 * Parse the JSON payload delivered by KMP `A2UIDSLBridge.showDateTimePicker`.
 * Returns null on malformed input; callers should silently skip in that case.
 */
function parseA2UIPickerConfig(configJson: string): A2UIPickerConfig | null {
  try {
    const c = JSON.parse(configJson) as Record<string, Object>;
    return {
      tag: (c['tag'] as number) ?? 0,
      enableDate: (c['enableDate'] as boolean) ?? true,
      enableTime: (c['enableTime'] as boolean) ?? false,
      value: (c['value'] as string) ?? '',
      label: (c['label'] as string) ?? '',
      min: (c['min'] as string) ?? '',
      max: (c['max'] as string) ?? '',
      dslInstanceId: (c['dslInstanceId'] as string) ?? ''
    };
  } catch (_e) {
    return null;
  }
}

interface A2UIPickerValue {
  original: string;
  hasDate: boolean;
  hasTime: boolean;
  year: number;
  month: number;
  day: number;
  hour: number;
  minute: number;
  seconds: string;
  zone: string;
}

function a2uiPickerDaysInMonth(year: number, month: number): number {
  const days: number[] = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
  return month === 2 && year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0) ? 29 : days[month - 1];
}

function parseA2UIPickerValue(value: string): A2UIPickerValue | null {
  const parts: string[] = value.split('T');
  if (parts.length > 2 || value.length === 0) return null;
  const hasDate: boolean = parts.length === 2 || /^\d{4}-\d{2}-\d{2}$/.test(value);
  const hasTime: boolean = parts.length === 2 || !hasDate;
  const dateMatch: RegExpMatchArray | null = hasDate ? parts[0].match(/^(\d{4})-(\d{2})-(\d{2})$/) : null;
  const timeText: string = parts.length === 2 ? parts[1] : value;
  const timeMatch: RegExpMatchArray | null = hasTime ? timeText.match(/^(\d{2}):(\d{2})(:\d{2}(?:\.\d+)?)?(Z|[+-]\d{2}:\d{2})?$/) : null;
  if ((hasDate && (dateMatch === null || dateMatch[0] !== parts[0])) ||
      (hasTime && (timeMatch === null || timeMatch[0] !== timeText))) return null;
  const year: number = dateMatch === null ? 2025 : Number(dateMatch[1]);
  const month: number = dateMatch === null ? 1 : Number(dateMatch[2]);
  const day: number = dateMatch === null ? 1 : Number(dateMatch[3]);
  const hour: number = timeMatch === null ? 0 : Number(timeMatch[1]);
  const minute: number = timeMatch === null ? 0 : Number(timeMatch[2]);
  const seconds: string = timeMatch === null ? '' : timeMatch[3] ?? '';
  const zone: string = timeMatch === null ? '' : timeMatch[4] ?? '';
  if (year < 1 || month < 1 || month > 12 || day < 1 || day > a2uiPickerDaysInMonth(year, month) ||
      hour > 23 || minute > 59 || (seconds.length > 0 && Number(seconds.substring(1, 3)) > 59)) return null;
  if (zone.length > 1 && (Number(zone.substring(1, 3)) > 23 || Number(zone.substring(4, 6)) > 59)) return null;
  const parsed: A2UIPickerValue = { original: value, hasDate: hasDate, hasTime: hasTime,
    year: year, month: month, day: day, hour: hour, minute: minute, seconds: seconds, zone: zone };
  return parsed;
}

function initialA2UIPickerValue(config: A2UIPickerConfig): A2UIPickerValue {
  const parsed: A2UIPickerValue | null = parseA2UIPickerValue(config.value);
  if (parsed !== null && (!config.enableDate || parsed.hasDate) && (!config.enableTime || parsed.hasTime)) {
    if (parsed.hasDate !== config.enableDate || parsed.hasTime !== config.enableTime) parsed.original = '';
    parsed.hasDate = config.enableDate;
    parsed.hasTime = config.enableTime;
    return parsed;
  }
  const now: Date = new Date();
  const initial: A2UIPickerValue = { original: '', hasDate: config.enableDate, hasTime: config.enableTime,
    year: now.getFullYear(), month: now.getMonth() + 1, day: now.getDate(),
    hour: now.getHours(), minute: now.getMinutes(), seconds: ':00', zone: '' };
  return initial;
}

function formatA2UIPickerValue(
  initial: A2UIPickerValue, year: number, month: number, day: number, hour: number, minute: number
): string {
  if (initial.original.length > 0 && year === initial.year && month === initial.month && day === initial.day &&
      hour === initial.hour && minute === initial.minute) return initial.original;
  const datePart: string = `${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}`;
  const timePart: string = `${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}${initial.seconds}${initial.zone}`;
  return initial.hasDate ? (initial.hasTime ? `${datePart}T${timePart}` : datePart) : timePart;
}

function a2uiPickerOffsetSeconds(zone: string): number {
  if (zone.length <= 1) return 0;
  const seconds: number = Number(zone.substring(1, 3)) * 3600 + Number(zone.substring(4, 6)) * 60;
  return zone.charAt(0) === '-' ? -seconds : seconds;
}

function compareA2UIPickerValues(left: A2UIPickerValue, right: A2UIPickerValue, config: A2UIPickerConfig): number {
  let leftSeconds: number = 0;
  let rightSeconds: number = 0;
  if (config.enableDate) {
    const leftDate: Date = new Date(0);
    const rightDate: Date = new Date(0);
    leftDate.setUTCFullYear(left.year, left.month - 1, left.day);
    rightDate.setUTCFullYear(right.year, right.month - 1, right.day);
    leftSeconds = leftDate.getTime() / 1000;
    rightSeconds = rightDate.getTime() / 1000;
  }
  if (config.enableTime) {
    leftSeconds += left.hour * 3600 + left.minute * 60 + Number(left.seconds.substring(1, 3));
    rightSeconds += right.hour * 3600 + right.minute * 60 + Number(right.seconds.substring(1, 3));
    if (left.zone.length > 0 && right.zone.length > 0) {
      leftSeconds -= a2uiPickerOffsetSeconds(left.zone);
      rightSeconds -= a2uiPickerOffsetSeconds(right.zone);
    }
  }
  if (leftSeconds !== rightSeconds) return leftSeconds < rightSeconds ? -1 : 1;
  if (!config.enableTime) return 0;
  const leftFraction: string = left.seconds.split('.')[1] ?? '';
  const rightFraction: string = right.seconds.split('.')[1] ?? '';
  const precision: number = Math.max(leftFraction.length, rightFraction.length);
  const a: string = leftFraction.padEnd(precision, '0');
  const b: string = rightFraction.padEnd(precision, '0');
  return a === b ? 0 : a < b ? -1 : 1;
}

function a2uiPickerBound(value: string, config: A2UIPickerConfig): A2UIPickerValue | null {
  const parsed: A2UIPickerValue | null = parseA2UIPickerValue(value);
  return parsed !== null && (!config.enableDate || parsed.hasDate) && (!config.enableTime || parsed.hasTime) ? parsed : null;
}

function isA2UIPickerValueInRange(value: string, config: A2UIPickerConfig): boolean {
  const parsed: A2UIPickerValue | null = a2uiPickerBound(value, config);
  if (parsed === null) return false;
  const min: A2UIPickerValue | null = a2uiPickerBound(config.min, config);
  const max: A2UIPickerValue | null = a2uiPickerBound(config.max, config);
  return (min === null || compareA2UIPickerValues(parsed, min, config) >= 0) &&
    (max === null || compareA2UIPickerValues(parsed, max, config) <= 0);
}

/** Wrap ArkUI `DatePickerDialog.show` with the same defaults used by A2UI. */
function a2uiPickerLocalDate(year: number, month: number, day: number): Date {
  const date: Date = new Date(0);
  date.setFullYear(year, month - 1, day);
  date.setHours(0, 0, 0, 0);
  return date;
}

function showA2UIDatePicker(
  year: number, month: number, day: number, config: A2UIPickerConfig,
  onResult: (year: number, month: number, day: number) => void
): void {
  const min: A2UIPickerValue | null = config.enableTime ? null : a2uiPickerBound(config.min, config);
  const max: A2UIPickerValue | null = config.enableTime ? null : a2uiPickerBound(config.max, config);
  DatePickerDialog.show({
    start: min === null ? a2uiPickerLocalDate(1900, 1, 1) : a2uiPickerLocalDate(min.year, min.month, min.day),
    end: max === null ? a2uiPickerLocalDate(2100, 12, 31) : a2uiPickerLocalDate(max.year, max.month, max.day),
    selected: a2uiPickerLocalDate(year, month, day),
    lunar: false,
    onDateAccept: (value: Date) => {
      onResult(value.getFullYear(), value.getMonth() + 1, value.getDate());
    }
  });
}

/** Wrap ArkUI `TimePickerDialog.show` with the same defaults used by A2UI. */
function showA2UITimePicker(
  hour: number, minute: number,
  onResult: (hour: number, minute: number) => void
): void {
  TimePickerDialog.show({
    selected: new Date(2025, 0, 1, hour, minute, 0),
    useMilitaryTime: true,
    onAccept: (value: TimePickerResult) => {
      onResult(value.hour ?? hour, value.minute ?? minute);
    }
  });
}

/**
 * Show the appropriate DatePicker / TimePicker combination for the given
 * config and hand the ISO 8601 result to [onResult]. `enableDate=false &&
 * enableTime=false` is treated as a no-op.
 */
function showA2UIDateTimePickerFromConfig(
  config: A2UIPickerConfig,
  onResult: (tag: number, isoString: string) => void
): void {
  if (!config.enableDate && !config.enableTime) return;
  const min: A2UIPickerValue | null = a2uiPickerBound(config.min, config);
  const max: A2UIPickerValue | null = a2uiPickerBound(config.max, config);
  if (min !== null && max !== null && compareA2UIPickerValues(min, max, config) > 0) return;
  const initial: A2UIPickerValue = initialA2UIPickerValue(config);
  const accept: (year: number, month: number, day: number, hour: number, minute: number) => void =
    (year: number, month: number, day: number, hour: number, minute: number): void => {
      const value: string = formatA2UIPickerValue(initial, year, month, day, hour, minute);
      if (isA2UIPickerValueInRange(value, config)) onResult(config.tag, value);
    };
  if (config.enableDate && config.enableTime) {
    showA2UIDatePicker(initial.year, initial.month, initial.day, config, (year: number, month: number, day: number): void => {
      showA2UITimePicker(initial.hour, initial.minute, (hour: number, minute: number): void => {
        accept(year, month, day, hour, minute);
      });
    });
  } else if (config.enableDate) {
    showA2UIDatePicker(initial.year, initial.month, initial.day, config, (year: number, month: number, day: number): void => {
      accept(year, month, day, initial.hour, initial.minute);
    });
  } else if (config.enableTime) {
    showA2UITimePicker(initial.hour, initial.minute, (hour: number, minute: number): void => {
      accept(initial.year, initial.month, initial.day, hour, minute);
    });
  }
}

// endregion

/**
 * The A2UIBridgeModule class as a callable module creator. The bridge
 * installs one instance of this module per Kuikly-page delegate so the
 * KMP core can call back for `contentHeightChanged` / `actionCallback` /
 * `showDateTimePicker` / `invokeCustomFunction` / `executeFunctionCall`
 * / `openUrl` / `debugLog` exactly as it does in native mode.
 *
 * Note: `contentHeightChanged` and `showDateTimePicker` in Kuikly-page
 * mode are largely no-ops from the host page's perspective — the DSL
 * surface manages its own height via Flex layout, and the picker path is
 * only exercised by the native surface. They are wired up for parity so
 * KMP-side call sites don't need to distinguish between modes.
 */
export function createA2UIBridgeModule(): A2UIBridgeModule {
  return new A2UIBridgeModule();
}

/**
 * Register the given KRNativeRenderController's `instanceId` with the
 * global action-dispatch registry so `A2UIBridgeModule.actionCallback`
 * has a target. Used only in Kuikly-page mode (native mode routes actions
 * through `A2UISurfaceView.onReady`).
 */
export function registerA2UIActionCallback(
  instanceId: string,
  callback: (tag: number, action: string) => void
): void {
  if (instanceId.length > 0) {
    a2uiActionCallbackRegistry.set(instanceId, callback);
  }
}

/** Reverse of [registerA2UIActionCallback]. */
export function unregisterA2UIActionCallback(instanceId: string): void {
  if (instanceId.length > 0) {
    a2uiActionCallbackRegistry.delete(instanceId);
  }
}

// endregion

/**
 * A2UI Event names for communication with Kotlin layer via render.sendEvent().
 * These must match the constants in A2UICoreEntry.kt (ohosArm64Main).
 */
export class A2UITheme {
  static get onError(): (message: string) => void { return A2UIThemeStore.onError; }
  static set onError(callback: (message: string) => void) { A2UIThemeStore.onError = callback; }
  static setDefaultTheme(designTokensJson: string): void { A2UIThemeStore.setDefaultTheme(designTokensJson); }
  static setColorMode(mode: string): void { A2UIThemeStore.setColorMode(mode); }
}

class A2UIEvent {
  static readonly WRITE_STREAM: string = 'a2ui_writeStream';
  static readonly FINISH_STREAM: string = 'a2ui_finishStream';
  static readonly SET_SURFACE_SIZE: string = 'a2ui_setSurfaceSize';
  static readonly VIEW_CLICK: string = 'a2ui_viewClick';
  static readonly VIEW_EVENT: string = 'a2ui_viewEvent';
  static readonly PICKER_RESULT: string = 'a2ui_pickerResult';
  static readonly DESTROY: string = 'a2ui_destroy';
  /** Register a custom A2UI function's metadata. Data payload: "name\nspec". */
  static readonly REGISTER_CUSTOM_FUNCTION: string = 'a2ui_registerCustomFunction';
  /** Unregister a custom function. Data payload: "name". */
  static readonly UNREGISTER_CUSTOM_FUNCTION: string = 'a2ui_unregisterCustomFunction';
  /** Register a custom A2UI render view. Data payload: "viewName". */
  static readonly REGISTER_CUSTOM_VIEW: string = 'a2ui_registerCustomView';
  /** Unregister a custom render view. Data payload: "viewName". */
  static readonly UNREGISTER_CUSTOM_VIEW: string = 'a2ui_unregisterCustomView';
  /** Register a business-supplied custom Icon image. Data payload: "name\nuri". */
  static readonly REGISTER_ICON: string = 'a2ui_registerIcon';
  /** Unregister a custom Icon. Data payload: "name". */
  static readonly UNREGISTER_ICON: string = 'a2ui_unregisterIcon';
  static readonly REGISTER_CATALOG_VIEW: string = 'a2ui_registerCatalogView';
  static readonly UNREGISTER_CATALOG_VIEW: string = 'a2ui_unregisterCatalogView';
  static readonly SET_THEME: string = 'a2ui_setTheme';
  static readonly CLEAR_THEME: string = 'a2ui_clearTheme';
  static readonly SET_DEFAULT_THEME: string = 'a2ui_setDefaultTheme';
  static readonly SET_COLOR_MODE: string = 'a2ui_setColorMode';
}

/**
 * A2UISurfaceView - HarmonyOS A2UI Surface View Component.
 *
 * This is the main entry point for embedding A2UI rendered content in a HarmonyOS application.
 *
 * Architecture (aligned with Android/iOS):
 * - Uses Kuikly's KRNativeRender (Kuikly component) as the rendering engine
 * - Kotlin A2UI core logic (A2UIBridgeManager, A2UIDSLBridge, A2UIPager) runs via Kotlin/Native
 * - Communication: ArkTS → Kotlin via render.sendEvent(); Kotlin → ArkTS via NativeBridge
 *
 * Rendering flow:
 * 1. KRNativeRender initializes → C++ creates Kotlin A2UIOhosPager
 * 2. A2UIOhosPager.onCreatePager() → initializes A2UIBridgeManager
 * 3. ArkTS sends writeStream/finishStream via render.sendEvent()
 * 4. Kotlin parses JSON, builds DSL tree, calculates layout
 * 5. Kotlin sends render commands (CREATE_VIEW, SET_PROP, SET_FRAME) via NativeBridge
 * 6. C++ KRRenderLayerHandler creates ArkUI C-API nodes
 *
 * Usage:
 * ```ets
 * A2UISurfaceView({
 *   listener: myListener,
 *   onReady: (controller: A2UISurfaceViewController) => {
 *     controller.writeStream('{"version":"1.0","createSurface":{...}}');
 *     controller.writeStream('{"version":"1.0","updateComponents":{...}}');
 *     controller.finishStream();
 *   }
 * })
 * ```
 */
@Component
export struct A2UISurfaceView {
  @Prop configJson: string = '{}';
  /** Listener for surface events */
  listener?: A2UISurfaceViewListener;
  /** Callback when the surface view controller is ready */
  onReady?: (controller: A2UISurfaceViewController) => void;

  // Internal state
  private controller: A2UISurfaceViewController | null = null;
  private delegate: A2UIViewDelegate | null = null;
  @State private showKuikly: boolean = false;
  @State private contentHeight: number = 0;
  /** Last width reported to Kotlin via onAreaChange, to avoid redundant calls */
  private lastReportedWidth: number = 0;

  aboutToAppear(): void {
    // Create the controller and delegate
    this.controller = new A2UISurfaceViewController(this.listener);
    this.delegate = new A2UIViewDelegate(this.controller!);
    this.showKuikly = true;
  }

  aboutToDisappear(): void {
    // Unregister callbacks for this instance
    if (this.controller) {
      const instanceId = this.controller.getInstanceId();
      if (instanceId) {
        a2uiHeightCallbackRegistry.delete(instanceId);
        a2uiActionCallbackRegistry.delete(instanceId);
        a2uiPickerCallbackRegistry.delete(instanceId);
        a2uiRpcOutboundCallbackRegistry.delete(instanceId);
      }
    }
    this.controller?.destroy();
    this.controller = null;
    this.delegate = null;
  }

  build() {
    Column() {
      if (this.showKuikly && this.delegate) {
        Kuikly({
          pageName: 'a2ui',
          pageData: { a2uiConfig: this.configJson },
          nativeManager: a2uiNativeManager,
          delegate: this.delegate,
          onControllerReadyCallback: (renderController: KRNativeRenderController) => {
            if (this.controller) {
              this.controller.onRenderControllerReady(renderController);
              // Register height callback with the instanceId from the render controller
              const instanceId = renderController.instanceId;
              if (instanceId) {
                a2uiHeightCallbackRegistry.set(instanceId, (height: number): void => {
                  this.updateContentHeight(height);
                });
                // Register action callback
                a2uiActionCallbackRegistry.set(instanceId, (tag: number, action: string): void => {
                  if (this.listener?.onAction) {
                    const surfaceId = actionSurfaceId(action);
                    if (surfaceId !== null) {
                      this.listener.onAction(surfaceId, tag, action, null);
                    }
                  } else {
                    // Default behavior: show a toast with the action info
                    promptAction.showToast({ message: `Action: ${action}` });
                  }
                });
                // Register picker callback
                a2uiPickerCallbackRegistry.set(instanceId, (configJson: string): void => {
                  this.showDateTimePicker(configJson);
                });
              }
              // Notify caller that the controller is ready
              if (this.onReady) {
                this.onReady(this.controller);
              }
            }
          }
        })
          .width('100%')
          .height(this.contentHeight > 0 ? this.contentHeight : undefined)
      }
    }
    .width('100%')
    .height(this.contentHeight > 0 ? this.contentHeight : undefined)
    .clip(true)
    .onAreaChange((_: Area, newValue: Area) => {
      const width = newValue.width as number;
      // Only send setSurfaceSize when width actually changes.
      // Height changes (due to contentHeight updates) should NOT trigger
      // a new setSurfaceSize, as that would cause a layout loop.
      if (width > 0 && this.controller && width !== this.lastReportedWidth) {
        this.lastReportedWidth = width;
        this.controller.setSurfaceSize(width, 10000);
      }
    })
  }

  /**
   * Called by A2UIBridgeModule when content height changes.
   */
  updateContentHeight(height: number): void {
    if (height > 0 && height !== this.contentHeight) {
      this.contentHeight = height;
    }
  }

  /**
   * Show a native date/time picker dialog.
   * Parses the config JSON and shows the appropriate picker(s).
   *
   * @param configJson JSON config: {"tag":N,"enableDate":bool,"enableTime":bool,"value":"ISO8601","label":"..."}
   */
  private showDateTimePicker(configJson: string): void {
    try {
      const config: A2UIPickerConfig | null = parseA2UIPickerConfig(configJson);
      if (config === null) return;
      showA2UIDateTimePickerFromConfig(config, (tag: number, value: string): void => {
        this.controller?.notifyPickerResult(tag, value);
      });
    } catch (e) {
      console.error(`[A2UISurfaceView] Error showing date/time picker: ${e}`);
    }
  }
}

/**
 * A2UISurfaceViewController - Controls the A2UI rendering lifecycle.
 *
 * This class manages the communication between the ArkTS layer and the
 * Kotlin A2UI core logic via Kuikly's native rendering pipeline.
 *
 * It mirrors the role of:
 * - Android: A2UISurfaceView (the FrameLayout that hosts Kuikly render views)
 * - iOS: A2UISurfaceView (the UIView that hosts Kuikly render views)
 */
interface A2UIThemeCommand {
  event: string;
  payload: string;
}

export class A2UISurfaceViewController {
  /** Kuikly render controller (set when KRNativeRender is ready) */
  private renderController: KRNativeRenderController | null = null;
  /** Whether the render controller is ready */
  private isReady: boolean = false;
  /** Whether finishStream has been called */
  private streamFinished: boolean = false;
  /** Buffered stream chunks waiting for render controller to be ready */
  private pendingStreamChunks: string[] = [];
  /** Whether finishStream was called before controller was ready */
  private pendingFinishStream: boolean = false;
  /** Last known surface width in vp */
  private lastKnownWidth: number = 0;
  /** Last known surface height in number */
  private lastKnownHeight: number = 0;
  /** Listener for surface events */
  private listener?: A2UISurfaceViewListener;

  private pendingThemeCommands: A2UIThemeCommand[] = [];

  setTheme(designTokensJson: string): void {
    try {
      const object = JSON.parse(designTokensJson) as Record<string, Object>;
      if (object === null || typeof object !== 'object' || Array.isArray(object)) throw new Error('designTokensJson must be a JSON object string');
    } catch (error) {
      this.listener?.onError?.(`${error}`);
      return;
    }
    if (this.isReady) {
      this.sendEvent(A2UIEvent.SET_THEME, designTokensJson);
    } else {
      this.pendingThemeCommands.push({ event: A2UIEvent.SET_THEME, payload: designTokensJson });
    }
  }

  clearTheme(): void {
    if (this.isReady) {
      this.sendEvent(A2UIEvent.CLEAR_THEME, '');
    } else {
      this.pendingThemeCommands = [{ event: A2UIEvent.CLEAR_THEME, payload: '' }];
    }
  }

  setColorMode(mode: string): void { A2UITheme.setColorMode(mode); }

  reportThemeError(message: string): void { this.listener?.onError?.(message); }

  dispatchCatalogEvent(event: string, payload: string): void {
    if (this.isReady) this.sendEvent(event, payload);
  }

  constructor(listener?: A2UISurfaceViewListener) {
    this.listener = listener;
  }

  getPageName(): string {
    return 'a2ui';
  }

  /**
   * Get the instanceId of the underlying Kuikly render controller.
   * Returns empty string if controller is not ready yet.
   */
  getInstanceId(): string {
    return this.renderController?.instanceId ?? '';
  }

  /**
   * Install an outbound sink for A2UI v1.0 RPC envelopes.
   *
   * The Kotlin core emits `A2UINativeMethod.SEND_RPC_ENVELOPE`
   * (methodId=108) whenever a `callAgentFunction(…)` or an error
   * response needs to leave the device; on OHOS, that envelope lands
   * on the ArkTS `A2UIBridgeModule.rpcEnvelope` method (see
   * `A2UIOhosPager.callNativeImpl`'s pre-dispatch), which then delegates
   * to whatever sink was registered here for this surface's
   * `instanceId`. Pass `null` to clear a previously-installed sink.
   *
   * Called on the ArkTS main event loop. The envelope is already a
   * fully-formed wire JSON string — host apps typically just
   * `webSocket.send(envelopeJson)` here. Inbound replies (from the
   * agent) come back through the regular `writeStream(…)` API, which
   * the KMP core splits by `instanceId` internally.
   *
   * Safe to call before the underlying render controller is ready;
   * the sink is keyed by the controller's `instanceId`, and
   * re-registered automatically on controller recreation.
   */
  setRpcEnvelopeOutboundHandler(
    handler: ((envelopeJson: string) => void) | null
  ): void {
    this.rpcOutboundHandler = handler;
    const id = this.getInstanceId();
    if (id.length === 0) {
      // Controller not ready yet; the handler will be flushed into the
      // registry in `onRenderControllerReady` below.
      return;
    }
    if (handler !== null) {
      a2uiRpcOutboundCallbackRegistry.set(id, handler);
    } else {
      a2uiRpcOutboundCallbackRegistry.delete(id);
    }
  }

  /**
   * Deferred handler captured by [setRpcEnvelopeOutboundHandler] when the
   * underlying render controller is not yet ready. Flushed into the
   * module-scope registry inside `onRenderControllerReady`.
   */
  private rpcOutboundHandler: ((envelopeJson: string) => void) | null = null;

  /**
   * Install an inbound `callRendererFunction` handler for this surface.
   *
   * This is the OHOS parallel of Android's
   * `A2UIBridgeManager.setRendererFunctionJsonHandler(instanceId, cb)`
   * and iOS's `A2UIRpcBridge.setHandler(cb)`. The handler fires whenever
   * the Kotlin dispatcher receives a `callRendererFunction` envelope for
   * this surface, and the host is expected to ack with
   * [respondToRpc] / [failRpc] (both are instance methods on this
   * controller; see below).
   *
   * Pass `null` to clear a previously-installed handler. Safe to call
   * before the underlying render controller is ready; the handler is
   * cached locally and installed with the KMP side as soon as the
   * controller's `instanceId` becomes available in
   * [onRenderControllerReady]. On controller recreation the handler is
   * automatically re-installed.
   *
   * ### Request-JSON shape
   *
   * The `requestJson` parameter is a stringified JSON object with the
   * following shape (matches `A2UIBridgeManager.setRendererFunctionJsonHandler`):
   *
   * ```
   *   { "surfaceId":"...", "requestId":"...", "name":"...",
   *     "args":{...}, "timeoutMs":1234 }  // timeoutMs may be absent
   * ```
   *
   * Hosts MUST echo `surfaceId` + `requestId` back into [respondToRpc]
   * / [failRpc] so the Kotlin dispatcher can match the response to the
   * originating call.
   *
   * ### Return value
   *
   * Returns `true` if the handler was accepted (either flushed right
   * away to the NAPI shim, or buffered to flush on `onRenderControllerReady`).
   * Returns `false` if the running `libkuikly_entry.so` is too old to
   * expose the `a2uiSetRendererFunctionHandler` NAPI export — in that
   * case the handler is NOT buffered and the host should surface a
   * version-mismatch error.
   */
  setRendererFunctionHandler(
    handler: ((requestJson: string) => void) | null
  ): boolean {
    // Probe the NAPI export up-front so we can give the host a reliable
    // yes/no even when the controller is still booting. The probe is
    // routed through [a2uiNativeManager] so this file does not need
    // to import `libkuikly_entry.so` directly.
    if (!a2uiNativeManager.isRendererFunctionHandlerSupportedInKmp()) {
      return false;
    }
    this.rendererFunctionHandler = handler;
    const id = this.getInstanceId();
    if (id.length === 0) {
      // Controller not ready yet; the handler will be flushed into the
      // KMP side in `onRenderControllerReady` below.
      return true;
    }
    if (handler !== null) {
      a2uiNativeManager.setRendererFunctionHandlerInKmp(id, handler);
    } else {
      a2uiNativeManager.removeRendererFunctionHandlerInKmp(id);
    }
    return true;
  }

  /**
   * Deferred inbound-RPC handler captured by [setRendererFunctionHandler]
   * when the underlying render controller is not yet ready. Flushed into
   * the KMP registry inside `onRenderControllerReady` (and again on every
   * controller recreation).
   */
  private rendererFunctionHandler: ((requestJson: string) => void) | null = null;

  /**
   * Ack an inbound `callRendererFunction` with a success payload.
   * `surfaceId` / `requestId` should come from the `requestJson` passed
   * to the inbound handler installed via [setRendererFunctionHandler].
   *
   * Returns `true` on success; `false` if the controller is not ready or
   * the NAPI export is missing (old `libkuikly_entry.so`).
   */
  respondToRpc(surfaceId: string, requestId: string, resultJson: string): boolean {
    const id = this.getInstanceId();
    if (id.length === 0) {
      return false;
    }
    return a2uiNativeManager.respondToRpcInKmp(id, surfaceId, requestId, resultJson);
  }

  /**
   * Fail an inbound `callRendererFunction` with an error code + message.
   * Pass an empty string for `detailsJson` when no structured details
   * are available.
   *
   * Returns `true` on success; `false` if the controller is not ready or
   * the NAPI export is missing.
   */
  failRpc(
    surfaceId: string, requestId: string,
    code: string, message: string, detailsJson: string = ''
  ): boolean {
    const id = this.getInstanceId();
    if (id.length === 0) {
      return false;
    }
    return a2uiNativeManager.failRpcInKmp(id, surfaceId, requestId, code, message, detailsJson);
  }

  /**
   * Issue an outbound `callAgentFunction` on this surface and resolve
   * through `onComplete` when the agent replies (or times out). The
   * payload passed to `onComplete` is the KMP dispatcher's completion
   * JSON — either `{"ok":true, "result":{...}}` or
   * `{"ok":false, "error":{"code":"...", "message":"...", "details":{...}?}}`
   * — see `A2UIBridgeManager.invokeAgentFunctionJson` for the exact
   * shape.
   *
   * `surfaceId` is the A2UI surface id to route the call to (must match
   * the surface the host created via `createSurface`); passing an empty
   * string yields an agent-wire envelope with no `surfaceId` field,
   * which some agent implementations accept.
   *
   * Returns the minted requestId on success, or `null` if the controller
   * is not ready, no outbound sink has been registered yet (no transport),
   * or the NAPI export is missing.
   */
  invokeAgentFunction(
    surfaceId: string,
    name: string,
    argsJson: string,
    timeoutMs: number,
    onComplete: (responseJson: string) => void,
    catalogId: string | null = null
  ): string | null {
    const id = this.getInstanceId();
    if (id.length === 0) {
      return null;
    }
    return a2uiNativeManager.invokeAgentFunctionInKmp(
      id, surfaceId, name, argsJson, timeoutMs, onComplete, catalogId
    );
  }

  /**
   * Called when the Kuikly render controller is ready.
   * At this point, the Kotlin A2UIOhosPager has been created and initialized.
   */
  onRenderControllerReady(controller: KRNativeRenderController): void {
    this.renderController = controller;
    this.isReady = true;

    // Add ourselves to the live controllers list so future
    // registerA2UICustomFunction calls are forwarded here too.
    a2uiLiveControllers.push(this);

    // Always send surface size first if available
    if (this.lastKnownWidth > 0) {
      this.sendSurfaceSize();
    }

    a2uiCatalogViewBindings.forEach((binding: string) => {
      this.sendEvent(A2UIEvent.REGISTER_CATALOG_VIEW, binding);
    });
    a2uiCustomFunctionDescriptors.forEach((spec: string, key: string) => {
      this.sendEvent(A2UIEvent.REGISTER_CUSTOM_FUNCTION, `${customFunctionName(key)}\n${spec}`);
    });

    const initialThemeCommands = this.pendingThemeCommands;
    this.pendingThemeCommands = [];
    for (const command of initialThemeCommands) {
      this.sendEvent(command.event, command.payload);
    }

    // Flush pending operations
    if (this.pendingStreamChunks.length > 0 || this.pendingFinishStream) {
      // Send buffered stream chunks
      const chunks = [...this.pendingStreamChunks];
      this.pendingStreamChunks = [];
      for (const chunk of chunks) {
        this.sendEvent(A2UIEvent.WRITE_STREAM, chunk);
      }

      // Send finish if pending
      if (this.pendingFinishStream) {
        this.pendingFinishStream = false;
        this.sendEvent(A2UIEvent.FINISH_STREAM, '');
      }
    }

    // Replay every globally-registered custom render view name so this fresh
    // instance's Kotlin core also learns about them (mirrors the function
    // replay above). See A2UICustomViewRegistry for how these names are used
    // by A2UIApplier.createDSLView to route unknown viewNames.
    a2uiCustomViewCreators.forEach((_creator: KRRenderViewExportCreator, viewName: string) => {
      this.sendEvent(A2UIEvent.REGISTER_CUSTOM_VIEW, viewName);
    });

    // Replay every globally-registered custom Icon image so this fresh
    // instance's Kotlin core (A2UIIconRegistry) can route Icon components to
    // KRImageView with the correct URI. Payload format: "name\nuri".
    a2uiIconRegistry.forEach((uri: string, name: string) => {
      this.sendEvent(A2UIEvent.REGISTER_ICON, `${name}\n${uri}`);
    });

    // If the host called `setRpcEnvelopeOutboundHandler(…)` before the
    // controller was ready, flush the pending handler into the registry
    // now that we finally have a real `instanceId`.
    const resolvedId = this.getInstanceId();
    if (this.rpcOutboundHandler !== null && resolvedId.length > 0) {
      a2uiRpcOutboundCallbackRegistry.set(resolvedId, this.rpcOutboundHandler);
    }

    // Mirror the outbound-flush above for the inbound RPC handler:
    // if the host pre-registered via `setRendererFunctionHandler(…)`
    // before the controller came up, install it into the KMP side now.
    // This also handles controller recreation — the handler reference
    // is re-applied automatically.
    if (this.rendererFunctionHandler !== null && resolvedId.length > 0) {
      a2uiNativeManager.setRendererFunctionHandlerInKmp(
        resolvedId, this.rendererFunctionHandler
      );
    }

    // Notify listener
    if (this.listener?.onSurfaceCreated) {
      this.listener.onSurfaceCreated('a2ui');
    }
  }

  /**
   * Forward a global `registerA2UICustomFunction` into this surface's Kotlin core.
   * Called by the top-level [registerA2UICustomFunction] for every live
   * controller.
   */
  dispatchRegisterCustomFunction(name: string, spec: string): void {
    if (!this.isReady) {
      return;
    }
    this.sendEvent(A2UIEvent.REGISTER_CUSTOM_FUNCTION, `${name}\n${spec}`);
  }

  /** Companion to [dispatchRegisterCustomFunction]. */
  dispatchUnregisterCustomFunction(name: string): void {
    if (!this.isReady) {
      return;
    }
    this.sendEvent(A2UIEvent.UNREGISTER_CUSTOM_FUNCTION, name);
  }

  /**
   * Forward a global `registerA2UICustomRenderView` into this surface's
   * Kotlin core. Called by the top-level [registerA2UICustomRenderView] for
   * every live controller. The Kotlin side uses this to populate
   * A2UICustomViewRegistry so that A2UIApplier.createDSLView can route
   * unknown viewNames correctly (custom view vs. DivView fallback).
   */
  dispatchRegisterCustomView(viewName: string): void {
    if (!this.isReady) {
      return;
    }
    this.sendEvent(A2UIEvent.REGISTER_CUSTOM_VIEW, viewName);
  }

  /** Companion to [dispatchRegisterCustomView]. */
  dispatchUnregisterCustomView(viewName: string): void {
    if (!this.isReady) {
      return;
    }
    this.sendEvent(A2UIEvent.UNREGISTER_CUSTOM_VIEW, viewName);
  }

  /**
   * Forward a global `registerA2UIIcon` into this surface's Kotlin core so
   * that the Icon component mapper picks up the new URI. Called by the
   * top-level [registerA2UIIcon] for every live controller.
   */
  dispatchRegisterIcon(name: string, uri: string): void {
    if (!this.isReady) {
      return;
    }
    this.sendEvent(A2UIEvent.REGISTER_ICON, `${name}\n${uri}`);
  }

  /** Companion to [dispatchRegisterIcon]. */
  dispatchUnregisterIcon(name: string): void {
    if (!this.isReady) {
      return;
    }
    this.sendEvent(A2UIEvent.UNREGISTER_ICON, name);
  }

  /**
   * Feed one A2UI envelope message into the surface's message stream.
   *
   * Per A2UI protocol 1.0: server-to-client is a stream of JSON objects.
   * Surface-update envelopes contain one of: createSurface, updateComponents,
   * updateDataModel, or deleteSurface. RPC envelopes use callRendererFunction
   * or agentFunctionResponse.
   *
   * @param chunk A single A2UI envelope JSON object
   */
  writeStream(chunk: string): void {
    // Reject JSON array wrapper (not part of A2UI protocol)
    const trimmed = chunk.trimStart();
    if (trimmed.length > 0 && trimmed.charAt(0) === '[') {
      console.error('[A2UISurfaceView] writeStream: input starts with "[" — a JSON-array wrapper is NOT part of the A2UI protocol. Please unpack the array and feed each envelope individually.');
      return;
    }

    if (!this.isReady) {
      // Buffer until render controller is ready
      this.pendingStreamChunks.push(chunk);
      return;
    }

    // Send to Kotlin via render.sendEvent()
    this.sendEvent(A2UIEvent.WRITE_STREAM, chunk);
  }

  /**
   * Mark the message stream as finished.
   * This triggers final layout calculation and rendering.
   */
  finishStream(): void {
    this.streamFinished = true;

    if (!this.isReady) {
      this.pendingFinishStream = true;
      return;
    }

    this.sendEvent(A2UIEvent.FINISH_STREAM, '');

    if (this.listener?.onStreamFinished) {
      this.listener.onStreamFinished();
    }
  }

  /**
   * Set the surface size (called when the component's layout changes).
   */
  setSurfaceSize(width: number, height: number): void {
    if (width <= 0) return;
    const newHeight = height > 0 ? height : 10000;
    // Skip if size hasn't changed
    if (width === this.lastKnownWidth && newHeight === this.lastKnownHeight) return;
    this.lastKnownWidth = width;
    this.lastKnownHeight = newHeight;

    if (!this.isReady) return;
    this.sendSurfaceSize();

    // If there are pending streams waiting for size, flush them now
    if (this.pendingStreamChunks.length > 0 || this.pendingFinishStream) {
      const chunks = [...this.pendingStreamChunks];
      this.pendingStreamChunks = [];
      for (const chunk of chunks) {
        this.sendEvent(A2UIEvent.WRITE_STREAM, chunk);
      }
      if (this.pendingFinishStream) {
        this.pendingFinishStream = false;
        this.sendEvent(A2UIEvent.FINISH_STREAM, '');
      }
    }
  }

  /**
   * Notify a view click event (for action dispatch).
   */
  notifyViewClick(tag: number): void {
    if (!this.isReady) return;
    this.sendEvent(A2UIEvent.VIEW_CLICK, `${tag}`);
  }

  /**
   * Notify a view event (e.g. pan gesture, progress change).
   * @param tag The native ref of the view
   * @param eventName The event name
   * @param data Optional event data as JSON string
   */
  notifyViewEvent(tag: number, eventName: string, data?: string): void {
    if (!this.isReady) return;
    const payload = data ? `${tag}|${eventName}\n${data}` : `${tag}|${eventName}`;
    this.sendEvent(A2UIEvent.VIEW_EVENT, payload);
  }

  /**
   * Notify picker result.
   * @param tag The tag of the picker component
   * @param isoString The selected date/time in ISO format
   */
  notifyPickerResult(tag: number, isoString: string): void {
    if (!this.isReady) return;
    this.sendEvent(A2UIEvent.PICKER_RESULT, `${tag}|${isoString}`);
  }

  /**
   * Destroy the surface and clean up resources.
   */
  destroy(): void {
    if (this.isReady) {
      this.sendEvent(A2UIEvent.DESTROY, '');
    }
    // Clear the outbound RPC sink first so a late envelope from the
    // core's teardown path doesn't fire into a nil host.
    const id = this.getInstanceId();
    if (id.length > 0) {
      a2uiRpcOutboundCallbackRegistry.delete(id);
      // Mirror the outbound-clear above: detach the inbound handler
      // from the KMP side so the napi shim can release its reverse
      // threadsafe-function.
      if (this.rendererFunctionHandler !== null) {
        a2uiNativeManager.removeRendererFunctionHandlerInKmp(id);
      }
    }
    this.rpcOutboundHandler = null;
    this.rendererFunctionHandler = null;
    this.renderController = null;
    this.isReady = false;

    // Remove ourselves from the live controllers list.
    const idx = a2uiLiveControllers.indexOf(this);
    if (idx >= 0) {
      a2uiLiveControllers.splice(idx, 1);
    }

    if (this.listener?.onSurfaceDestroyed) {
      this.listener.onSurfaceDestroyed('a2ui');
    }
  }

  /**
   * Send an event to the Kotlin layer via render.sendEvent().
   */
  private sendEvent(event: string, data: string): void {
    if (!this.renderController) return;
    // Use KRNativeRenderController's sendEvent method
    const eventData: KRRecord = { 'data': data };
    this.renderController.sendEvent(event, eventData);
  }

  /**
   * Send the current surface size to Kotlin.
   * Format: "width,height,deviceWidth,deviceHeight"
   * deviceWidth/deviceHeight are the real screen dimensions in vp,
   * used by Modal to size its full-screen overlay correctly.
   */
  private sendSurfaceSize(): void {
    let sizeStr = `${this.lastKnownWidth},${this.lastKnownHeight}`;
    // Append real screen size so Modal overlay can cover the full screen
    // even when the A2UISurfaceView is narrower (e.g. inside a padded container).
    try {
      const defaultDisplay = display.getDefaultDisplaySync();
      const deviceWidthVp = px2vp(defaultDisplay.width);
      const deviceHeightVp = px2vp(defaultDisplay.height);
      sizeStr += `,${deviceWidthVp},${deviceHeightVp}`;
    } catch (e) {
      // Fallback: no device size appended; Kotlin will use surfaceWidth as fallback.
    }
    this.sendEvent(A2UIEvent.SET_SURFACE_SIZE, sizeStr);
  }

}

/**
 * A2UIViewDelegate - IKuiklyViewDelegate implementation for A2UI.
 *
 * This delegate is passed to the Kuikly component to configure the rendering.
 * It registers A2UI-specific custom views and modules.
 */
class A2UIViewDelegate extends IKuiklyViewDelegate {
  private controller: A2UISurfaceViewController;

  constructor(controller: A2UISurfaceViewController) {
    super();
    this.controller = controller;
  }

  getPageName(): string {
    return 'a2ui';
  }

  getCustomRenderViewCreatorRegisterMap(): Map<string, KRRenderViewExportCreator> {
    // Return all globally-registered custom render views.
    // Standard Kuikly views (KRView, KRImageView, KRRichTextView, etc.) are
    // registered by the C++ layer automatically; only custom views need to be
    // registered here via registerA2UICustomRenderView().
    return snapshotA2UICustomViewCreators();
  }

  getCustomRenderModuleCreatorRegisterMap(): Map<string, KRRenderModuleExportCreator> {
    const moduleMap = new Map<string, KRRenderModuleExportCreator>();
    moduleMap.set('A2UIBridgeModule', (): A2UIBridgeModule => {
      return new A2UIBridgeModule();
    });
    return moduleMap;
  }
}

/**
 * A2UIBridgeModule - Receives callbacks from Kotlin A2UI layer via callModuleMethod.
 *
 * This module handles:
 * - contentHeightChanged: Updates the surface view height when content layout changes
 * - actionCallback: Dispatches action events to the listener
 * - dataModelChanged: Notifies data model changes
 * - openUrl: Handles URL opening
 */
class A2UIBridgeModule extends KuiklyRenderBaseModule {
  private themeSubscriptions: Set<string> = new Set<string>();

  constructor() {
    super();
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method === 'subscribeGlobalTheme' && callback) {
      const key = `${this.instanceId}:${params as string}`;
      this.themeSubscriptions.add(key);
      A2UIThemeStore.subscribe(key, callback);
    } else if (method === 'unsubscribeGlobalTheme') {
      const key = `${this.instanceId}:${params as string}`;
      A2UIThemeStore.unsubscribe(key);
      this.themeSubscriptions.delete(key);
    } else if (method === 'themeError') {
      const message = params as string;
      for (const controller of a2uiLiveControllers) {
        if (controller.getInstanceId() === this.instanceId) controller.reportThemeError(message);
      }
    } else if (method === 'contentHeightChanged') {
      const height = params as number;
      if (height > 0) {
        // Use the instanceId (set by KRNativeInstance.getOrCreateModule → init())
        // to look up the correct height callback for this specific A2UISurfaceView instance.
        const heightCallback = a2uiHeightCallbackRegistry.get(this.instanceId);
        if (heightCallback) {
          heightCallback(height);
        }
      }
    } else if (method === 'executeFunctionCall') {
      // Format: "functionName\nargsJson"
      const paramsStr = params as string;
      const separatorIndex = paramsStr.indexOf('\n');
      if (separatorIndex >= 0) {
        const functionName = paramsStr.substring(0, separatorIndex);
        const argsJson = paramsStr.substring(separatorIndex + 1);
        this.handleFunctionCall(functionName, argsJson);
      }
    } else if (method === 'actionCallback') {
      // Format: "tag\nactionJson"
      const paramsStr = params as string;
      const separatorIndex = paramsStr.indexOf('\n');
      if (separatorIndex >= 0) {
        const tagStr = paramsStr.substring(0, separatorIndex);
        const actionJson = paramsStr.substring(separatorIndex + 1);
        const tag = parseInt(tagStr);
        const actionCallback = a2uiActionCallbackRegistry.get(this.instanceId);
        if (actionCallback) {
          actionCallback(tag, actionJson);
        }
      }
    } else if (method === 'showDateTimePicker') {
      // Params is the configJson string. Two hosting modes exist and we
      // route by *actual ArkTS state* rather than by any KMP-side hint:
      //   • Native-page  — A2UISurfaceView is mounted, so it has already
      //                    populated `a2uiPickerCallbackRegistry` under
      //                    its own `instanceId` (see the `onControllerReadyCallback`
      //                    block). Legacy `A2UISurfaceViewController.
      //                    notifyPickerResult(...)` path stays in charge
      //                    and dispatches through `sendEvent(a2ui_pickerResult)`.
      //   • Kuikly-page  — no A2UISurfaceView, no controller, so nothing
      //     (embedded)    ever registered a callback into the registry.
      //                    Fall through to the NAPI path which pushes
      //                    the result straight into KMP by `dslInstanceId`.
      //
      // Historical note: this used to key off `configJson.dslInstanceId.length
      // > 0`, but KMP now *always* bakes `dslInstanceId` into the config
      // (native side ignores it via this exact branch). See
      // `A2UIDSLBridge.showDateTimePicker`.
      const configJson = params as string;
      const pickerCallback = a2uiPickerCallbackRegistry.get(this.instanceId);
      if (pickerCallback) {
        pickerCallback(configJson);
      } else {
        const config = parseA2UIPickerConfig(configJson);
        if (config !== null && config.dslInstanceId.length > 0) {
          showA2UIDateTimePickerFromConfig(config, (tag: number, isoString: string): void => {
            a2uiNativeManager.notifyPickerResultInKmp(config.dslInstanceId, tag, isoString);
          });
        }
      }
    } else if (method === 'invokeCustomFunction') {
      // Custom user function callback. Called synchronously from Kotlin via
      // BridgeManager.callModuleMethod(..., syncCall = 1).
      // Payload format: "name\nspec\nargsJson"
      const paramsStr = params as string;
      const firstNewline = paramsStr.indexOf('\n');
      const secondNewline = firstNewline >= 0 ? paramsStr.indexOf('\n', firstNewline + 1) : -1;
      if (firstNewline >= 0 && secondNewline >= 0) {
        const name = paramsStr.substring(0, firstNewline);
        const spec = paramsStr.substring(firstNewline + 1, secondNewline);
        const argsJson = paramsStr.substring(secondNewline + 1);
        return invokeCustomFunctionLocally(name, argsJson, spec);
      }
      return null;
    } else if (method === 'calculateCustomViewSize') {
      // Custom-view intrinsic size resolver. Called synchronously from
      // KMP (A2UICustomComponentView.measure → A2UIBridgeManager
      // .calculateCustomViewSize) with syncCall=1 so the measurer runs
      // inline on the Kuikly Context Thread and the return value lands
      // back in Flex measurement without a thread hop.
      //
      // Payload format: "viewName\nnativeRef\ncw\nch" — plain strings so
      // we can split without a JSON dependency. The return value is
      // either `"width|height"` (used verbatim by the KMP measurer) or
      // an empty string, which signals "no measurer registered → fall
      // back to parent-cross-axis / 0".
      //
      // Note: the measurer does *not* receive the live view instance.
      // Measurers that need to reference view state should hoist it into
      // the enclosing closure at registration time; dynamic-size scenarios
      // belong on the second-pass `notifyA2UICustomViewSizeChanged` path.
      const paramsStr = params as string;
      const parts = paramsStr.split('\n');
      if (parts.length < 4) {
        return '';
      }
      const viewName = parts[0];
      const cw = parseFloat(parts[2]);
      const ch = parseFloat(parts[3]);
      const measurer = a2uiCustomViewMeasurers.get(viewName);
      if (!measurer) {
        return '';
      }
      try {
        const size = measurer(cw, ch);
        if (!size) {
          return '';
        }
        const w = typeof size.width === 'number' ? size.width : 0;
        const h = typeof size.height === 'number' ? size.height : 0;
        return `${w}|${h}`;
      } catch (e) {
        console.error(`[A2UIBridgeModule] custom view measurer '${viewName}' threw: ${e}`);
        return '';
      }
    } else if (method === 'rpcEnvelope') {
      // v1.0 outbound RPC envelope from the Kotlin core. On OHOS the
      // envelope arrives via `A2UIOhosPager.callNativeImpl`'s
      // pre-dispatch (methodId=108 → A2UIBridgeModule.rpcEnvelope,
      // syncCall=0), carrying a complete wire JSON string. Hand it to
      // whichever outbound sink the native-page host registered for
      // this instance; drop + log when no sink is wired. Inbound
      // replies (from the agent) come back through the standard
      // `writeStream(…)` path and are routed inside the KMP core.
      const envelopeJson = params as string;
      const rpcSink = a2uiRpcOutboundCallbackRegistry.get(this.instanceId);
      if (rpcSink) {
        try {
          rpcSink(envelopeJson);
        } catch (e) {
          console.error(`[A2UIBridgeModule] rpcEnvelope outbound handler threw: ${e}`);
        }
      } else {
        console.warn(
          `[A2UIBridgeModule] Dropping outbound RPC envelope for instanceId='${this.instanceId}': ` +
            `no rpcEnvelopeOutboundHandler is installed. Call ` +
            `A2UISurfaceViewController.setRpcEnvelopeOutboundHandler(…) to wire the agent transport.`
        );
      }
    } else if (method === 'debugLog') {
      // Debug log from Kotlin layer (println doesn't output to hilog on OHOS)
      const msg = params as string;
      console.log(msg);
    }
    return null;
  }

  /**
   * Execute a client-side function call per A2UI protocol.
   * Handles standard functions like openUrl.
   *
   * This native helper handles `openUrl`; hosts that want alerts or
   * other custom behavior should handle the emitted action in their
   * `onAction` listener.
   */
  private handleFunctionCall(functionName: string, argsJson: string): void {
    try {
      const args = JSON.parse(argsJson) as Record<string, Object>;
      switch (functionName) {
        case 'openUrl': {
          const url = (args['url'] as string) ?? '';
          if (url.length > 0) {
            this.openUrl(url);
          }
          break;
        }
        default: {
          // Unknown function: show a toast as fallback
          promptAction.showToast({ message: `FunctionCall: ${functionName}(${argsJson})` });
          break;
        }
      }
    } catch (e) {
      console.error(`[A2UIBridgeModule] Failed to execute functionCall '${functionName}': ${e}`);
    }
  }

  /**
   * Open a URL using the system browser or handler.
   */
  private openUrl(url: string): void {
    try {
      const context = getContext() as common.UIAbilityContext;
      const want: Want = {
        action: 'ohos.want.action.viewData',
        uri: url
      };
      context.startAbility(want);
    } catch (e) {
      console.error(`[A2UIBridgeModule] Failed to open URL: ${url}, error: ${e}`);
    }
  }

  syncMode(): boolean {
    return false;
  }

  onDestroy(): void {
    this.themeSubscriptions.forEach((key: string): void => { A2UIThemeStore.unsubscribe(key); });
    this.themeSubscriptions.clear();
  }
}