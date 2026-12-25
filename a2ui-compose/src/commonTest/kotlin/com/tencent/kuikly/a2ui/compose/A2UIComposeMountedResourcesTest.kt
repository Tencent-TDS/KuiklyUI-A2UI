package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import kotlin.test.*

class A2UIComposeMountedResourcesTest {
    private fun controller() = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
    private fun create(controller: A2UIComposeController) = assertNotNull(controller.applyMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
        "surfaceId" to "s", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
        "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to "mounted"))))))

    @Test fun unfinishedMountLeaseRemainsActiveUntilResetAndDisposalIsIdempotent() {
        val controller = controller()
        try {
            val handle = create(controller).nodes.getValue("root").handle
            var releases = 0
            val lease = controller.beginResource(handle, A2UIComposeResourceKey()) { releases++ }
            controller.runtime.updateDataModelValue("/counter", 1)
            assertEquals(0, releases)
            controller.reset()
            assertEquals(1, releases)
            lease.cancel(); lease.cancel()
            assertEquals(1, releases)
            assertFailsWith<IllegalStateException> { controller.beginResource(handle, A2UIComposeResourceKey()) {} }
        } finally { controller.close() }
    }

    @Test fun replacementRetiresMountImmediatelyAndOldDisposeCannotReleaseNewMount() {
        val controller = controller()
        try {
            val handle = create(controller).nodes.getValue("root").handle
            val key = A2UIComposeResourceKey()
            var releases = 0
            val first = controller.beginResource(handle, key) { releases++ }
            val second = controller.beginResource(handle, key) { releases += 10 }
            assertEquals(1, releases)
            first.cancel()
            assertEquals(1, releases)
            controller.applyMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s",
                "components" to listOf(mapOf("id" to "root", "component" to "Image", "url" to "https://example.com/icon.png")))))
            assertEquals(11, releases)
            val nextHandle = controller.runtime.snapshot()!!.nodes.getValue("root").handle
            assertNotSame(handle, nextHandle)
            controller.beginResource(nextHandle, key) { releases += 100 }
            second.cancel()
            assertEquals(11, releases)
            controller.close()
            assertEquals(111, releases)
        } finally { controller.close() }
    }

    @Test fun failedCandidateKeepsMountAndCloseContinuesAfterBackendReleaseFailure() {
        val controller = controller()
        val failures = mutableListOf<Throwable>()
        controller.onResourceError = failures::add
        try {
            val snapshot = create(controller)
            val handle = snapshot.nodes.getValue("root").handle
            var releases = 0
            controller.beginResource(handle, A2UIComposeResourceKey()) { releases++; error("engine release failed") }
            controller.beginResource(handle, A2UIComposeResourceKey()) { releases++ }
            for (styles in listOf(mapOf("unknownStyle" to 1), mapOf("flexBasis" to 1), mapOf("padding" to 8),
                mapOf("border" to mapOf("width" to 1, "style" to "solid")))) {
                assertSame(snapshot, controller.applyMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s",
                    "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to "bad", "styles" to styles))))))
                assertSame(handle, controller.runtime.snapshot()!!.nodes.getValue("root").handle)
                assertEquals(0, releases)
            }
            controller.close()
            assertEquals(2, releases)
            assertEquals(1, failures.size)
        } finally { controller.close() }
    }
}
