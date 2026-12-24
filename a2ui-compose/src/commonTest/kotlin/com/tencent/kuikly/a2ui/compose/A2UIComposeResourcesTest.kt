package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class A2UIComposeResourcesTest {
    private fun controller(dispatch: (() -> Unit) -> Unit = { it() }) =
        A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, dispatch)
    private fun create(controller: A2UIComposeController): A2UISemanticNodeHandle = controller.applyMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
        "surfaceId" to "same", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
        "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to "initial")))))!!.nodes.getValue("root").handle

    @Test fun completionIsDispatchedAndAcceptedExactlyOnce() {
        val queue = mutableListOf<() -> Unit>(); val controller = controller { queue.add(it) }
        try {
            val handle = create(controller); var results = 0; var cancelled = 0
            val lease = controller.beginResource(handle, A2UIComposeResourceKey()) { cancelled++ }
            lease.complete { results++ }; lease.complete { results++ }
            assertEquals(0, results)
            queue.toList().forEach { it() }; queue.clear()
            assertEquals(1, results)
            lease.complete { results++ }; lease.cancel()
            assertEquals(0, queue.size)
            assertEquals(0, cancelled)
            assertEquals(0, controller.resources.size)
        } finally { controller.close() }
    }

    @Test fun requestReplacementCancelsOldTaskAndDropsAlreadyQueuedResult() {
        val queue = mutableListOf<() -> Unit>(); val controller = controller { queue.add(it) }
        try {
            val handle = create(controller); val key = A2UIComposeResourceKey(); var cancelled = 0; var result = ""
            val old = controller.beginResource(handle, key) { cancelled++ }
            old.complete { result = "stale" }
            val next = controller.beginResource(handle, key) { cancelled++ }
            next.complete { result = "next" }
            queue.toList().forEach { it() }
            assertEquals("next", result)
            assertEquals(1, cancelled)
            assertEquals(0, controller.resources.size)
        } finally { controller.close() }
    }

    @Test fun unmountCancellationIsIdempotentAndLateResultDoesNotDispatch() {
        val queue = mutableListOf<() -> Unit>(); val controller = controller { queue.add(it) }
        try {
            val handle = create(controller); var cancelled = 0
            val lease = controller.beginResource(handle, A2UIComposeResourceKey()) { cancelled++ }
            lease.cancel(); lease.cancel(); lease.complete { error("late callback") }
            assertEquals(1, cancelled)
            assertEquals(0, queue.size)
            assertEquals(0, controller.resources.size)
        } finally { controller.close() }
    }

    @Test fun deleteRecreateRejectsQueuedOldGenerationAndKeepsNewRequest() {
        val queue = mutableListOf<() -> Unit>(); val controller = controller { queue.add(it) }
        try {
            val old = create(controller); var cancelled = 0; var results = 0
            val lease = controller.beginResource(old, A2UIComposeResourceKey()) { cancelled++ }
            lease.complete { results++ }
            controller.applyMessage(mapOf("version" to "1.0", "deleteSurface" to mapOf("surfaceId" to "same")))
            val fresh = create(controller)
            assertFailsWith<IllegalStateException> { controller.beginResource(old, A2UIComposeResourceKey()) {} }
            controller.beginResource(fresh, A2UIComposeResourceKey()) {}.complete { results += 10 }
            queue.toList().forEach { it() }
            assertEquals(10, results)
            assertEquals(1, cancelled)
        } finally { controller.close() }
    }

    @Test fun resetAndCloseReleaseTasksRejectReentryAndClearCallbacks() {
        val controller = controller()
        try {
            val handle = create(controller); var cancelled = 0
            controller.beginResource(handle, A2UIComposeResourceKey()) {
                cancelled++
                assertFailsWith<IllegalStateException> { controller.beginResource(handle, A2UIComposeResourceKey()) {} }
            }
            controller.reset()
            assertEquals(1, cancelled)
            val next = create(controller)
            controller.beginResource(next, A2UIComposeResourceKey()) {
                cancelled++
                assertFailsWith<IllegalStateException> { controller.beginResource(next, A2UIComposeResourceKey()) {} }
            }
            controller.onResourceError = {}
            controller.close(); controller.close()
            assertEquals(2, cancelled)
            assertEquals(0, controller.resources.size)
            assertNull(controller.onResourceError)
        } finally { controller.close() }
    }

    @Test fun throwingCancellationAndErrorReporterCannotStopOtherCleanup() {
        val controller = controller()
        try {
            val handle = create(controller); var cancelled = 0; val errors = mutableListOf<Throwable>()
            controller.onResourceError = { errors.add(it); error("report failed") }
            controller.beginResource(handle, A2UIComposeResourceKey()) { error("cancel failed") }
            controller.beginResource(handle, A2UIComposeResourceKey()) { cancelled++ }
            controller.reset()
            assertEquals(1, errors.size)
            assertEquals("cancel failed", errors.single().message)
            assertEquals(1, cancelled)
            assertEquals(0, controller.resources.size)
            assertNull(controller.rootId.value)
        } finally { controller.close() }
    }

    @Test fun failedWireCommandAndFinishStreamDoNotCancelLiveTask() {
        val controller = controller()
        try {
            val handle = create(controller); var cancelled = 0; var results = 0
            val errors = mutableListOf<Map<String, Any?>>()
            controller.runtime.onProtocolError = { errors.add(it) }
            val lease = controller.beginResource(handle, A2UIComposeResourceKey()) { cancelled++ }
            controller.applyMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "same", "path" to "/bad~2", "value" to "bad")))
            assertEquals(1, errors.size)
            controller.finishStream()
            assertEquals(0, cancelled)
            lease.complete { results++ }
            assertEquals(1, results)
        } finally { controller.close() }
    }

    @Test fun sameWireIdInDifferentControllerHasIndependentResources() {
        val first = controller(); val second = controller()
        try {
            val a = create(first); val b = create(second); val key = A2UIComposeResourceKey(); var results = 0
            val lease = second.beginResource(b, key) {}
            assertFailsWith<IllegalStateException> { second.beginResource(a, key) {} }
            first.beginResource(a, key) {}
            first.close()
            lease.complete { results++ }
            assertEquals(1, results)
        } finally { first.close(); second.close() }
    }
}
