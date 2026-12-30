/* Copyright (C) 2025 Tencent. Licensed under the License of KuiklyUI. */
import render from 'libkuikly.so';

interface NativeArguments {
  name?: string;
  spec?: string;
  viewName?: string;
  uri?: string;
  bindingJson?: string;
  dslInstanceId?: string;
  tag?: number;
  isoString?: string;
  pagerId?: string;
  nativeRef?: number;
  width?: number;
  height?: number;
  property?: string;
  valueJson?: string;
  token?: string;
  instanceId?: string;
  surfaceId?: string;
  requestId?: string;
  resultJson?: string;
  code?: string;
  message?: string;
  detailsJson?: string;
  argsJson?: string;
  timeoutMs?: number;
  catalogId?: string;
}

interface NativeCapabilities {
  methods: string[];
  asyncMethods: string[];
}

interface AgentFunctionFrame {
  type: string;
  requestId?: string;
  responseJson?: string;
}

/** SDK native extension transport; never loads a KMP library. */
export class A2UINativeTransport {
  static readonly EXTENSION_ID: string = 'com.tencent.kuikly.a2ui';
  onRegistrationsChanged: ((removedViewName?: string) => void) | undefined;
  private nativeReady: boolean = false;
  private rendererHandlerTokens: Map<string, number> = new Map<string, number>();

  onNativeLoadReady(): void {
    this.nativeReady = false;
    if (typeof render.hasNativeExtension !== 'function' ||
      typeof render.invokeNativeExtension !== 'function' ||
      typeof render.invokeNativeExtensionAsync !== 'function' ||
      typeof render.removeNativeExtensionCallback !== 'function' ||
      typeof render.notifyNativeExtensionInstanceDestroy !== 'function') {
      throw new Error('[A2UI] libkuikly.so lacks native extension APIs; update the Kuikly SDK');
    }
    if (!render.hasNativeExtension(A2UINativeTransport.EXTENSION_ID)) {
      throw new Error('[A2UI] Business KMP library did not register com.tencent.kuikly.a2ui');
    }
    const response: string | null = render.invokeNativeExtension(A2UINativeTransport.EXTENSION_ID, 'capabilities', '{}');
    if (response === null) throw new Error('[A2UI] Native extension capabilities are unavailable');
    const capabilities = JSON.parse(response) as NativeCapabilities;
    const methods: string[] = [
      'a2uiRegisterCustomFunction', 'a2uiUnregisterCustomFunction',
      'a2uiRegisterCustomView', 'a2uiUnregisterCustomView',
      'a2uiRegisterIcon', 'a2uiUnregisterIcon',
      'a2uiRegisterCatalogView', 'a2uiUnregisterCatalogView',
      'a2uiNotifyPickerResult', 'a2uiNotifyCustomViewResize', 'a2uiNotifyCustomPropertyChanged',
      'a2uiRespondToRpc', 'a2uiFailRpc', 'a2uiRemoveRendererFunctionHandler'
    ];
    const asyncMethods: string[] = [
      'a2uiSetRendererFunctionHandler', 'a2uiInvokeAgentFunction', 'a2uiInvokeAgentFunctionWithCatalog'
    ];
    if (!Array.isArray(capabilities.methods) || !Array.isArray(capabilities.asyncMethods) ||
      methods.concat(asyncMethods).some((method: string): boolean => !capabilities.methods.includes(method)) ||
      asyncMethods.some((method: string): boolean => !capabilities.asyncMethods.includes(method))) {
      throw new Error('[A2UI] Native extension lacks required registration/RPC methods; update the business KMP library');
    }
    this.nativeReady = true;
  }

  requireNativeReady(): void {
    if (!this.nativeReady) throw new Error('[A2UI] Install A2UIOhosRuntime before creating Kuikly instances and load business KMP normally');
  }

  private invoke(method: string, args: NativeArguments): boolean {
    this.requireNativeReady();
    const response: string | null = render.invokeNativeExtension(A2UINativeTransport.EXTENSION_ID, method, JSON.stringify(args));
    if (response === null) throw new Error(`[A2UI] Native extension method '${method}' returned no result`);
    const result = JSON.parse(response) as boolean;
    if (typeof result !== 'boolean') throw new Error(`[A2UI] Native extension method '${method}' returned an invalid result`);
    return result;
  }

  /** Surface registration tables retain the final snapshot until native-ready. */
  private mutate(method: string, args: NativeArguments, removedViewName?: string): boolean {
    const result = this.nativeReady ? this.invoke(method, args) : true;
    if (!result) throw new Error(`[A2UI] Native extension rejected registration '${method}'`);
    this.onRegistrationsChanged?.(removedViewName);
    return result;
  }

  registerA2UICustomFunctionInKmp(name: string, spec: string): void {
    this.mutate('a2uiRegisterCustomFunction', { name: name, spec: spec });
  }
  unregisterA2UICustomFunctionInKmp(name: string): void {
    this.mutate('a2uiUnregisterCustomFunction', { name: name });
  }
  registerA2UICustomViewInKmp(viewName: string): void {
    this.mutate('a2uiRegisterCustomView', { viewName: viewName });
  }
  unregisterA2UICustomViewInKmp(viewName: string): void {
    this.mutate('a2uiUnregisterCustomView', { viewName: viewName }, viewName);
  }
  registerA2UIIconInKmp(name: string, uri: string): void {
    this.mutate('a2uiRegisterIcon', { name: name, uri: uri });
  }
  unregisterA2UIIconInKmp(name: string): void {
    this.mutate('a2uiUnregisterIcon', { name: name });
  }
  registerCatalogViewInKmp(bindingJson: string): boolean {
    return this.mutate('a2uiRegisterCatalogView', { bindingJson: bindingJson });
  }
  unregisterCatalogViewInKmp(bindingJson: string): boolean {
    return this.mutate('a2uiUnregisterCatalogView', { bindingJson: bindingJson });
  }
  notifyPickerResultInKmp(dslInstanceId: string, tag: number, isoString: string): void {
    this.invoke('a2uiNotifyPickerResult', { dslInstanceId: dslInstanceId, tag: tag, isoString: isoString });
  }
  notifyCustomViewResizeInKmp(pagerId: string, nativeRef: number, width: number, height: number): void {
    this.invoke('a2uiNotifyCustomViewResize', { pagerId: pagerId, nativeRef: nativeRef, width: width, height: height });
  }
  notifyCustomPropertyChangedInKmp(
    pagerId: string, nativeRef: number, property: string, valueJson: string, token: string
  ): boolean {
    if (pagerId.length === 0 || nativeRef <= 0 || nativeRef > 2147483647 ||
      !Number.isInteger(nativeRef) || property.length === 0 || token.length === 0) return false;
    try { JSON.parse(valueJson); } catch (_) { return false; }
    return this.invoke('a2uiNotifyCustomPropertyChanged', {
      pagerId: pagerId, nativeRef: nativeRef, property: property, valueJson: valueJson, token: token
    });
  }
  isRendererFunctionHandlerSupportedInKmp(): boolean {
    return this.nativeReady;
  }
  setRendererFunctionHandlerInKmp(instanceId: string, onCall: (requestJson: string) => void): boolean {
    this.requireNativeReady();
    this.removeRendererFunctionHandlerInKmp(instanceId);
    const token: number = render.invokeNativeExtensionAsync(instanceId, A2UINativeTransport.EXTENSION_ID,
      'a2uiSetRendererFunctionHandler', JSON.stringify({ instanceId: instanceId }), onCall);
    if (token === 0) return false;
    this.rendererHandlerTokens.set(instanceId, token);
    return true;
  }
  removeRendererFunctionHandlerInKmp(instanceId: string): boolean {
    const token = this.rendererHandlerTokens.get(instanceId);
    if (token !== undefined) {
      this.rendererHandlerTokens.delete(instanceId);
      render.removeNativeExtensionCallback(token);
    }
    return this.nativeReady ? this.invoke('a2uiRemoveRendererFunctionHandler', { instanceId: instanceId }) : false;
  }
  respondToRpcInKmp(instanceId: string, surfaceId: string, requestId: string, resultJson: string): boolean {
    return this.invoke('a2uiRespondToRpc', {
      instanceId: instanceId, surfaceId: surfaceId, requestId: requestId, resultJson: resultJson
    });
  }
  failRpcInKmp(instanceId: string, surfaceId: string, requestId: string,
    code: string, message: string, detailsJson: string): boolean {
    return this.invoke('a2uiFailRpc', {
      instanceId: instanceId, surfaceId: surfaceId, requestId: requestId,
      code: code, message: message, detailsJson: detailsJson
    });
  }
  invokeAgentFunctionInKmp(instanceId: string, surfaceId: string, name: string,
    argsJson: string, timeoutMs: number, onComplete: (responseJson: string) => void,
    catalogId: string | null = null, onAccepted?: (requestId: string) => void): boolean {
    this.requireNativeReady();
    const args: NativeArguments = {
      instanceId: instanceId, surfaceId: surfaceId, name: name, argsJson: argsJson, timeoutMs: timeoutMs
    };
    if (catalogId !== null) args.catalogId = catalogId;
    let token: number = 0;
    let finished: boolean = false;
    let callbackErrorMessage: string = '';
    token = render.invokeNativeExtensionAsync(instanceId, A2UINativeTransport.EXTENSION_ID,
      catalogId === null ? 'a2uiInvokeAgentFunction' : 'a2uiInvokeAgentFunctionWithCatalog',
      JSON.stringify(args), (resultJson: string): void => {
        if (finished) return;
        let frame: AgentFunctionFrame;
        try {
          frame = JSON.parse(resultJson) as AgentFunctionFrame;
          if (!frame || Array.isArray(frame) ||
            !((frame.type === 'accepted' && typeof frame.requestId === 'string') ||
              (frame.type === 'result' && typeof frame.responseJson === 'string'))) {
            throw new Error('[A2UI] Invalid native agent function response frame');
          }
        } catch (_) {
          finished = true;
          callbackErrorMessage = '[A2UI] Invalid native agent function response frame';
          if (token > 0) {
            render.removeNativeExtensionCallback(token);
            throw new Error(callbackErrorMessage);
          }
          return;
        }
        if (frame.type === 'accepted') {
          onAccepted?.(frame.requestId as string);
        } else {
          finished = true;
          if (token > 0) render.removeNativeExtensionCallback(token);
          onComplete(frame.responseJson as string);
        }
      });
    if (finished && token > 0) render.removeNativeExtensionCallback(token);
    if (callbackErrorMessage.length > 0) throw new Error(callbackErrorMessage);
    return token > 0;
  }
}

export const a2uiNativeTransport = new A2UINativeTransport();
