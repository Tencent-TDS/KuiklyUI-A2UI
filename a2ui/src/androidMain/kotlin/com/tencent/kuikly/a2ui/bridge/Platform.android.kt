package com.tencent.kuikly.a2ui.bridge

internal actual val isModuleBasedPlatform: Boolean = true

internal actual fun nativeA2UICustomViewName(viewName: String): String = viewName

internal actual fun isA2UIBridgeModuleAvailable(): Boolean = true

internal actual fun scheduleA2UIThemeTask(pagerId: String, task: () -> Unit) {
    task()
}

internal actual fun cancelA2UIThemeTask(pagerId: String, task: () -> Unit) {}

internal actual fun subscribeA2UIPlatformTheme(pagerId: String, subscriptionId: String, onError: (String) -> Unit): (() -> Unit)? = null
