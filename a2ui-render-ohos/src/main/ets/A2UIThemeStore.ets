import { KuiklyRenderCallback } from '@kuikly-open/render';

interface ThemeSnapshot {
  version: number;
  mode: string;
  designTokensJson?: string;
}

export class A2UIThemeStore {
  static onError: (message: string) => void = (message: string): void => { console.error(`[A2UITheme] ${message}`); };
  private static mode: string = 'light';
  private static designTokensJson: string | undefined = undefined;
  private static version: number = 0;
  private static subscribers: Map<string, KuiklyRenderCallback> = new Map<string, KuiklyRenderCallback>();

  static setDefaultTheme(designTokensJson: string): void {
    try {
      const parsed = JSON.parse(designTokensJson) as Record<string, Object>;
      if (!parsed || Array.isArray(parsed) || typeof parsed !== 'object' ||
        !parsed['colors'] || !parsed['typography'] || !parsed['shape']) {
        throw new Error('Default theme requires colors, typography and shape objects');
      }
      if (A2UIThemeStore.designTokensJson === designTokensJson) return;
      A2UIThemeStore.designTokensJson = designTokensJson;
      A2UIThemeStore.version++;
      A2UIThemeStore.publish();
    } catch (error) {
      A2UIThemeStore.onError(`Invalid designTokensJson: ${error}`);
    }
  }

  static setColorMode(mode: string): void {
    if (mode !== 'light' && mode !== 'dark') {
      A2UIThemeStore.onError("Color mode must be 'light' or 'dark'");
      return;
    }
    if (A2UIThemeStore.mode === mode) return;
    A2UIThemeStore.mode = mode;
    A2UIThemeStore.version++;
    A2UIThemeStore.publish();
  }

  static subscribe(key: string, callback: KuiklyRenderCallback): void {
    A2UIThemeStore.subscribers.set(key, callback);
    A2UIThemeStore.notify(callback);
  }

  static unsubscribe(key: string): void { A2UIThemeStore.subscribers.delete(key); }

  static unsubscribeInstance(instanceId: string): void {
    const prefix = `${instanceId}:`;
    const keys = Array.from(A2UIThemeStore.subscribers.keys());
    for (const key of keys) {
      if (key.startsWith(prefix)) A2UIThemeStore.subscribers.delete(key);
    }
  }

  private static publish(): void {
    A2UIThemeStore.subscribers.forEach((callback: KuiklyRenderCallback): void => {
      A2UIThemeStore.notify(callback);
    });
  }

  private static notify(callback: KuiklyRenderCallback): void {
    const snapshot: ThemeSnapshot = { version: A2UIThemeStore.version, mode: A2UIThemeStore.mode };
    if (A2UIThemeStore.designTokensJson !== undefined) snapshot.designTokensJson = A2UIThemeStore.designTokensJson;
    try { callback(JSON.stringify(snapshot)); }
    catch (error) { A2UIThemeStore.onError(`Theme subscription failed: ${error}`); }
  }
}
