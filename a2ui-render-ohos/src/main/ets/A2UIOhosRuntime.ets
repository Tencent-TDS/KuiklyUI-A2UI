/*
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI.
 */

import {
  IKuiklyRenderExtension,
  KuiklyRenderExtensionRegistry,
  KRNativeRenderController,
  KRNativeManager,
  KRRenderViewExportCreator
} from '@kuikly-open/render';
import {
  snapshotA2UICustomViewCreators,
  snapshotA2UICustomFunctionDescriptors,
  snapshotA2UIIconRegistry,
  snapshotA2UICatalogViewBindings,
  createA2UIBridgeModule,
  disposeA2UIInstanceCallbacks
} from './A2UISurfaceView';
import { a2uiNativeTransport } from './A2UINativeTransport';

export interface A2UIOhosRuntimeOptions {
  onAction?: (instanceId: string, tag: number, actionJson: string) => void;
  onRpcEnvelope?: (instanceId: string, envelopeJson: string) => void;
}

/** Application-wide factories and registrations; never loads the business KMP library. */
export class A2UIOhosRuntime {
  private static installed: boolean = false;
  private static registrationsReady: boolean = false;
  private static options: A2UIOhosRuntimeOptions = {};

  private constructor() {}

  static install(options?: A2UIOhosRuntimeOptions): void {
    if (A2UIOhosRuntime.installed) return;
    A2UIOhosRuntime.options = options ?? {};
    A2UIOhosRuntime.installed = true;
    const extension = new A2UIRenderExtension();
    a2uiNativeTransport.onRegistrationsChanged = (removedViewName?: string): void =>
      A2UIOhosRuntime.registrationsChanged(removedViewName);
    try {
      KRNativeManager.getInstance().registerExtensionModuleCreator('A2UIBridgeModule', () => createA2UIBridgeModule());
      A2UIOhosRuntime.registrationsChanged();
      KuiklyRenderExtensionRegistry.register(extension);
    } catch (error) {
      KuiklyRenderExtensionRegistry.unregister(extension);
      A2UIOhosRuntime.installed = false;
      A2UIOhosRuntime.registrationsReady = false;
      a2uiNativeTransport.onRegistrationsChanged = undefined;
      const manager = KRNativeManager.getInstance();
      snapshotA2UICustomViewCreators().forEach((_creator: KRRenderViewExportCreator, name: string): void => {
        manager.unregisterExtensionViewCreator(name);
      });
      manager.unregisterExtensionModuleCreator('A2UIBridgeModule');
      throw new Error(`${error}`);
    }
  }

  static registrationsChanged(removedViewName?: string): void {
    if (!A2UIOhosRuntime.installed) return;
    const manager = KRNativeManager.getInstance();
    if (removedViewName !== undefined) manager.unregisterExtensionViewCreator(removedViewName);
    snapshotA2UICustomViewCreators().forEach((creator: KRRenderViewExportCreator, name: string): void => {
      if (name !== removedViewName) manager.registerExtensionViewCreator(name, creator);
    });
  }

  static onNativeLoadReady(): void {
    A2UIOhosRuntime.registrationsReady = false;
    a2uiNativeTransport.onNativeLoadReady();
    snapshotA2UICustomFunctionDescriptors().forEach((spec: string, key: string): void => {
      const name = (JSON.parse(key) as string[])[1];
      a2uiNativeTransport.registerA2UICustomFunctionInKmp(name, spec);
    });
    snapshotA2UICustomViewCreators().forEach((_creator: KRRenderViewExportCreator, name: string): void => {
      a2uiNativeTransport.registerA2UICustomViewInKmp(name);
    });
    snapshotA2UICatalogViewBindings().forEach((binding: string): void => {
      a2uiNativeTransport.registerCatalogViewInKmp(binding);
    });
    snapshotA2UIIconRegistry().forEach((uri: string, name: string): void => {
      a2uiNativeTransport.registerA2UIIconInKmp(name, uri);
    });
    A2UIOhosRuntime.registrationsReady = true;
  }

  static requireRegistrationsReady(): void {
    a2uiNativeTransport.requireNativeReady();
    if (!A2UIOhosRuntime.registrationsReady) throw new Error('[A2UI] Native registration snapshot was not applied successfully');
  }

  static dispatchAction(instanceId: string, tag: number, actionJson: string): void {
    if (A2UIOhosRuntime.options.onAction) {
      A2UIOhosRuntime.options.onAction(instanceId, tag, actionJson);
    } else {
      console.warn(`[A2UI] Unhandled action: instanceId=${instanceId} tag=${tag} action=${actionJson}`);
    }
  }

  static dispatchRpcEnvelope(instanceId: string, envelopeJson: string): void {
    if (A2UIOhosRuntime.options.onRpcEnvelope) {
      A2UIOhosRuntime.options.onRpcEnvelope(instanceId, envelopeJson);
    } else {
      console.warn(`[A2UI] Unhandled RPC envelope: instanceId=${instanceId} envelope=${envelopeJson}`);
    }
  }
}

class A2UIRenderExtension implements IKuiklyRenderExtension {
  readonly extensionId: string = 'com.tencent.kuikly.a2ui';

  onNativeLoadReady(): void {
    A2UIOhosRuntime.onNativeLoadReady();
  }

  onInstanceBeforeCreate(_controller: KRNativeRenderController): void {
    A2UIOhosRuntime.requireRegistrationsReady();
  }

  onInstanceDestroy(instanceId: string): void {
    disposeA2UIInstanceCallbacks(instanceId);
  }
}
