export type Json = null | boolean | number | string | Json[] | { [key: string]: Json };
export interface ActionEvent { surfaceId: string; tag: number; action: Json }
export interface DataModelEvent { snapshot: Json; changedKey: string }
export interface RpcCallFunction { '@call': string; catalogId: string; args?: { [key: string]: Json } }
export interface RpcCallOptions { functionCallId?: string; timeoutMs?: number; signal?: AbortSignal }
export interface RpcFunction {
  name: string;
  catalogId: string;
  returnType?: 'string' | 'boolean' | 'number' | 'array' | 'object' | 'any' | 'void';
  allowedCallers?: 'rendererOnly' | 'agentOnly' | 'rendererOrAgent';
  handler?: (args: { [key: string]: Json }, request: { surfaceId: string; functionCallId: string; catalogId: string }) => Json | void | Promise<Json | void>;
}
export class RpcError extends Error { readonly code: string; constructor(code: string, message?: string) }
export interface PickerRequest {
  readonly tag: number;
  readonly token: string;
  readonly enableDate: boolean;
  readonly enableTime: boolean;
  readonly value: string;
  readonly label: string;
  readonly min?: string;
  readonly max?: string;
  readonly colorMode?: string;
  readonly dslInstanceId?: string;
}
export interface MountOptions {
  rpcFunctions?: readonly RpcFunction[];
  width?: number;
  height?: number;
  autoResize?: boolean;
  runtimeUrl?: string | URL;
  nonce?: string;
  integrity?: string;
  onReady?: () => void;
  onError?: (error: Error) => void;
  onAction?: (event: ActionEvent) => void;
  onOpenUrl?: (url: string) => void;
  onDataModelChanged?: (event: DataModelEvent) => void;
  onContentHeightChanged?: (height: number) => void;
  onRpcEnvelope?: (envelope: Json) => void | Promise<void>;
  onEvent?: (event: string, payload: string) => void;
  onHostRequest?: (method: string, payload: string) => string | null | undefined;
}
export interface A2UISurface {
  writeStream(chunk: string): void;
  finishStream(): void;
  applyMessages(messages: ReadonlyArray<{ [key: string]: Json }>): void;
  callAgentFunction<T = Json>(surfaceId: string, callFunction: RpcCallFunction, options?: RpcCallOptions): Promise<T>;
  handleRpc(message: { [key: string]: Json }): Promise<void>;
  cancelSurfaceCalls(surfaceId: string): void;
  reset(): void;
  setTheme(tokens: string | { [key: string]: Json }): void;
  clearTheme(): void;
  setColorMode(mode: 'light' | 'dark'): void;
  resize(width: number, height: number): void;
  pause(): void;
  resume(): void;
  /** Returns false for stale/cancelled requests. Pass the request token after reset or supersession. */
  pickerResult(tag: number, value: string, token?: string): boolean;
  cancelPicker(tag: number, token?: string): boolean;
  destroy(): void;
}
export function mount(container: HTMLElement, options?: MountOptions): Promise<A2UISurface>;
