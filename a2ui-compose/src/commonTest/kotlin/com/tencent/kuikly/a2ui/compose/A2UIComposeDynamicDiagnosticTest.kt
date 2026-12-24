package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import kotlin.test.*

class A2UIComposeDynamicDiagnosticTest {
    private fun message(key: String, text: String) = mapOf("version" to "1.0", key to mapOf("surfaceId" to "s",
        "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to text))))

    @Test fun dynamicPatternLimitHasNoArrayAllocationOrThrowAndRecovers() {
        for (dotted in listOf(true, false)) {
            val unsafe = patternBorderPlan(1000000f, 1000000f, 0.01f, 20f, dotted)
            assertNull(unsafe.contour)
            assertTrue(unsafe.diagnostic!!.contains("skipped"))
            val safe = patternBorderPlan(200f, 80f, 2f, 12f, dotted)
            assertNotNull(safe.contour)
            assertNull(safe.diagnostic)
            assertNull(patternBorderPlan(Float.NaN, 80f, 2f, 12f, dotted).contour)
            assertNull(patternBorderPlan(200f, 80f, Float.POSITIVE_INFINITY, 12f, dotted).contour)
            assertNull(patternBorderPlan(0f, 0f, 2f, 12f, dotted).diagnostic)
        }
    }

    @Test fun hostReportsAreDeduplicatedAndClearedByRecoveryAndPropertyChange() {
        val controller = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
        try {
            val node = controller.applyMessage(message("createSurface", "text"))!!.nodes.getValue("root")
            val changes = mutableListOf<List<String>>()
            controller.onRenderDiagnosticsChanged = { _, messages -> changes.add(messages) }
            repeat(3) { controller.reportRenderDiagnostic(node, "pattern", "skipped") }
            assertEquals(listOf(listOf("skipped")), changes)
            assertEquals(listOf("skipped"), controller.renderDiagnostics(node.handle))
            controller.reportRenderDiagnostic(node, "pattern", null)
            assertEquals(emptyList(), changes.last())
            controller.reportRenderDiagnostic(node, "pattern", "skipped")
            controller.applyMessage(message("updateComponents", "new text"))
            assertTrue(controller.renderDiagnostics(node.handle).isEmpty())
            controller.reportRenderDiagnostic(node, "pattern", "late")
            assertTrue(controller.renderDiagnostics(node.handle).isEmpty())
        } finally { controller.close() }
    }

    @Test fun queuedDrawReportIsDroppedAfterRetirementOrClose() {
        val queue = mutableListOf<() -> Unit>()
        val controller = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, queue::add)
        val node = controller.applyMessage(message("createSurface", "text"))!!.nodes.getValue("root")
        controller.reportRenderDiagnostic(node, "pattern", "late")
        controller.reset()
        queue.toList().forEach { it() }; queue.clear()
        assertTrue(controller.renderDiagnostics(node.handle).isEmpty())
        val latest = controller.applyMessage(message("createSurface", "again"))!!.nodes.getValue("root")
        controller.reportRenderDiagnostic(latest, "pattern", "late")
        controller.close()
        queue.toList().forEach { it() }
        assertTrue(controller.renderDiagnostics(latest.handle).isEmpty())
    }
}
