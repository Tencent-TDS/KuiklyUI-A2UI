export type Json = null | boolean | number | string | Json[] | { [key: string]: Json };
export interface ActionEvent { surfaceId: string; tag: number; action: Json }
export interface DataModelEvent { snapshot: Json; changedKey: string }
export interface MountOptions {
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
  onRpcEnvelope?: (envelope: Json) => void;
  onEvent?: (event: string, payload: string) => void;
  onHostRequest?: (method: string, payload: string) => string | null | undefined;
}
export interface A2UISurface {
  writeStream(chunk: string): void;
  finishStream(): void;
  applyMessages(messages: ReadonlyArray<{ [key: string]: Json }>): void;
  reset(): void;
  setTheme(tokens: string | { [key: string]: Json }): void;
  clearTheme(): void;
  setColorMode(mode: 'light' | 'dark'): void;
  resize(width: number, height: number): void;
  pause(): void;
  resume(): void;
  pickerResult(tag: number, value: string): void;
  destroy(): void;
}
export function mount(container: HTMLElement, options?: MountOptions): Promise<A2UISurface>;
