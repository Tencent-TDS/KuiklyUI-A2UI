package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.core.manager.BridgeManager

/** Synchronous scope only; callers must already be on their host Context Thread. */
@Suppress("DEPRECATION")
internal inline fun <T> withA2UIPageContext(pageId: String, block: () -> T): T {
    val previous = BridgeManager.currentPageId
    try {
        BridgeManager.currentPageId = pageId
        return block()
    } finally {
        BridgeManager.currentPageId = previous
    }
}

internal fun <A> pageCallback(pageId: String, callback: ((A) -> Unit)?): ((A) -> Unit)? =
    callback?.let { action -> { a -> withA2UIPageContext(pageId) { action(a) } } }

internal fun <A, B> pageCallback(pageId: String, callback: ((A, B) -> Unit)?): ((A, B) -> Unit)? =
    callback?.let { action -> { a, b -> withA2UIPageContext(pageId) { action(a, b) } } }

internal fun <A, B, C> pageCallback(pageId: String, callback: ((A, B, C) -> Unit)?): ((A, B, C) -> Unit)? =
    callback?.let { action -> { a, b, c -> withA2UIPageContext(pageId) { action(a, b, c) } } }

internal fun <A, B, C, D> pageCallback(pageId: String, callback: ((A, B, C, D) -> Unit)?): ((A, B, C, D) -> Unit)? =
    callback?.let { action -> { a, b, c, d -> withA2UIPageContext(pageId) { action(a, b, c, d) } } }

internal fun <A, B, C, D, E, F, G> pageCallback(pageId: String, callback: ((A, B, C, D, E, F, G) -> Unit)?): ((A, B, C, D, E, F, G) -> Unit)? =
    callback?.let { action -> { a, b, c, d, e, f, g -> withA2UIPageContext(pageId) { action(a, b, c, d, e, f, g) } } }
