package com.tencent.kuikly.a2ui.bridge

import kotlinx.browser.window

internal actual val isModuleBasedPlatform: Boolean = true

internal actual fun isA2UIBridgeModuleAvailable(): Boolean = true

internal actual fun nativeA2UICustomViewName(viewName: String): String = viewName

private val themeTasks = mutableMapOf<String, MutableMap<() -> Unit, Int>>()

internal actual fun scheduleA2UIThemeTask(pagerId: String, task: () -> Unit) {
    val tasks = themeTasks.getOrPut(pagerId) { mutableMapOf() }
    if (tasks.containsKey(task)) return
    tasks[task] = window.setTimeout({
        tasks.remove(task)
        if (tasks.isEmpty()) themeTasks.remove(pagerId)
        task()
    }, 0)
}

internal actual fun cancelA2UIThemeTask(pagerId: String, task: () -> Unit) {
    val tasks = themeTasks[pagerId] ?: return
    tasks.remove(task)?.let(window::clearTimeout)
    if (tasks.isEmpty()) themeTasks.remove(pagerId)
}

internal actual fun subscribeA2UIPlatformTheme(
    pagerId: String,
    subscriptionId: String,
    onError: (String) -> Unit,
): (() -> Unit)? = null
