package com.tencent.kuikly.a2ui.bridge

import kotlinx.cinterop.ExperimentalForeignApi
import platform.objc.objc_lookUpClass

/**
 * iOS now participates in the standard Kuikly Module channel just like
 * Android and OHOS: the render pod ships an ObjC `A2UIBridgeModule` class
 * that `KuiklyRenderLayerHandler` picks up via `NSClassFromString`, so
 * `BridgeManager.callModuleMethod("A2UIBridgeModule", …)` reaches it
 * without any per-page registration.
 *
 * The crash risk documented on `isModuleBasedPlatform` (iOS raises an
 * ObjC `NSException` through `NSAssert` when the class is missing) is
 * mitigated at three layers:
 *   1. Pod packaging retains ObjC module implementations with `-ObjC`.
 *   2. `A2UIIOSRuntime.install()` retains the ObjC module class; Kuikly
 *      resolves it through its original Class/Module protocol.
 *   3. [isA2UIBridgeModuleAvailable] runs a `objc_lookUpClass` pre-check
 *      so if the class really is missing we degrade to a no-op instead
 *      of trapping on NSAssert.
 */
internal actual val isModuleBasedPlatform: Boolean = true

@OptIn(ExperimentalForeignApi::class)
internal actual fun nativeA2UICustomViewName(viewName: String): String =
    if (objc_lookUpClass(viewName) != null) viewName else "A2UICustomRenderView"

@OptIn(ExperimentalForeignApi::class)
internal actual fun isA2UIBridgeModuleAvailable(): Boolean {
    // objc_lookUpClass returns NULL (not NSException) when the class is
    // not linked into the process — this is the safe pre-check Kuikly's
    // own NSAssert path cannot do on our behalf.
    return objc_lookUpClass("A2UIBridgeModule") != null
}

internal actual fun scheduleA2UIThemeTask(pagerId: String, task: () -> Unit) {
    task()
}

internal actual fun cancelA2UIThemeTask(pagerId: String, task: () -> Unit) {}

internal actual fun subscribeA2UIPlatformTheme(pagerId: String, subscriptionId: String, onError: (String) -> Unit): (() -> Unit)? = null
