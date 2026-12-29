package com.tencent.kuikly.a2ui.bridge

import kotlin.experimental.ExperimentalNativeApi
import kotlin.concurrent.AtomicInt
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString

internal actual val isModuleBasedPlatform: Boolean = true

internal actual fun nativeA2UICustomViewName(viewName: String): String = viewName

// OHOS resolves A2UIBridgeModule through its ArkTS module registry map
// returned by A2UIKuiklyRenderViewSupport.getCustomRenderModuleCreatorRegisterMap.
// Missing registrations surface as a Kotlin exception the Module dispatcher
// already catches, so no pre-check is needed here.
internal actual fun isA2UIBridgeModuleAvailable(): Boolean = true

@OptIn(ExperimentalForeignApi::class)
internal actual fun scheduleA2UIThemeTask(pagerId: String, task: () -> Unit) {
    ThemeTaskRelay.enqueue(pagerId, task)
    ohos.com_tencent_kuikly_ScheduleContextTask(pagerId, staticCFunction { bytes: CPointer<ByteVar>? ->
        val id = bytes?.toKString() ?: return@staticCFunction
        ThemeTaskRelay.drain(id)
    })
}

internal actual fun cancelA2UIThemeTask(pagerId: String, task: () -> Unit) {
    ThemeTaskRelay.cancel(pagerId, task)
}

internal actual fun subscribeA2UIPlatformTheme(pagerId: String, subscriptionId: String, onError: (String) -> Unit): (() -> Unit)? {
    val pager = com.tencent.kuikly.core.manager.PagerManager.getPager(pagerId)
    val module = object : com.tencent.kuikly.core.module.Module() {
        override fun moduleName(): String = "A2UIBridgeModule"
    }.apply {
        this.pagerId = pagerId
        pageData = pager.pageData
    }
    var active = true
    var lastVersion = -1L
    val result = module.toNative(
        keepCallbackAlive = true, methodName = "subscribeGlobalTheme", param = subscriptionId,
        callback = { snapshot ->
            if (active && snapshot != null) {
                val version = snapshot.optString("version").toLongOrNull() ?: -1L
                if (version > lastVersion) {
                    try {
                        val json = snapshot.optString("designTokensJson")
                        if (json.isNotEmpty()) com.tencent.kuikly.a2ui.theme.A2UITheme.setDefaultTheme(json)
                        com.tencent.kuikly.a2ui.theme.A2UITheme.setColorMode(snapshot.optString("mode"))
                        lastVersion = version
                    } catch (error: Exception) {
                        onError(error.message ?: "Invalid platform theme")
                    }
                }
            }
        },
    )
    return {
        active = false
        module.toNative(methodName = "unsubscribeGlobalTheme", param = subscriptionId)
        result.callbackRef?.let(module::removeCallback)
    }
}

@OptIn(ExperimentalNativeApi::class)
private object ThemeTaskRelay {
    private val lock = AtomicInt(0)
    private val tasks = mutableMapOf<String, MutableList<() -> Unit>>()

    private fun <T> locked(action: () -> T): T {
        while (!lock.compareAndSet(0, 1)) {}
        return try {
            action()
        } finally {
            lock.value = 0
        }
    }

    fun enqueue(pagerId: String, task: () -> Unit) = locked {
        val pending = tasks.getOrPut(pagerId) { mutableListOf() }
        if (pending.none { it === task }) pending.add(task)
    }

    fun cancel(pagerId: String, task: () -> Unit) = locked {
        tasks[pagerId]?.removeAll { it === task }
        if (tasks[pagerId]?.isEmpty() == true) tasks.remove(pagerId)
        Unit
    }

    fun drain(pagerId: String) {
        val pending = locked { tasks.remove(pagerId)?.toList() ?: emptyList() }
        pending.forEach { it() }
    }
}
