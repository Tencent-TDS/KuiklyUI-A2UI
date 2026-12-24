package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import kotlin.test.*

class A2UIComposeLatestInteractionTest {
    private fun controller() = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
    private fun envelope(key: String, components: List<Map<String, Any?>>) = mapOf("version" to "1.0", key to mapOf(
        "surfaceId" to "s", "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "components" to components))
    private fun column(id: String, children: List<String>, properties: Map<String, Any?> = emptyMap()) =
        mapOf("id" to id, "component" to "Column", "children" to children) + properties
    private fun text(properties: Map<String, Any?> = emptyMap()) = mapOf("id" to "text", "component" to "Text", "text" to "link") + properties

    @Test fun retainedCallbackChecksLatestDisabledVisibilityAndTouchProperties() {
        val controller = controller()
        try {
            val old = controller.applyMessage(envelope("createSurface", listOf(column("root", listOf("text")), text())))!!.nodes.getValue("text")
            assertTrue(controller.interactionEnabled(old, true))
            val invalidDraft = old.copy(validation = com.tencent.kuikly.a2ui.runtime.A2UISemanticValidation(false))
            assertFalse(controller.interactionEnabled(invalidDraft, false))
            assertTrue(controller.interactionEnabled(invalidDraft, true))
            for (properties in listOf(mapOf("disabled" to true), mapOf("enabled" to false), mapOf("touchEnable" to false), mapOf("styles" to mapOf("visibility" to false)))) {
                val latest = controller.applyMessage(envelope("updateComponents", listOf(text(properties))))!!.nodes.getValue("text")
                assertSame(old.handle, latest.handle)
                assertFalse(controller.interactionEnabled(old, true), properties.toString())
                controller.applyMessage(envelope("updateComponents", listOf(text())))
                assertTrue(controller.interactionEnabled(old, true))
            }
        } finally { controller.close() }
    }

    @Test fun retainedCallbackUsesNewParentChainAfterReparenting() {
        val controller = controller()
        try {
            val initial = controller.applyMessage(envelope("createSurface", listOf(column("root", listOf("a", "b")),
                column("a", listOf("text")), column("b", emptyList(), mapOf("styles" to mapOf("visibility" to false))), text())))!!
            val old = initial.nodes.getValue("text")
            val moved = listOf(column("a", emptyList()), column("b", listOf("text"), mapOf("styles" to mapOf("visibility" to false))))
            controller.applyMessage(envelope("updateComponents", moved))
            val latest = controller.runtime.snapshot()!!.nodes.getValue("text")
            assertNotSame(old.handle, latest.handle)
            assertFalse(controller.interactionEnabled(old, true))
            val staleParent = latest.copy(parentId = "a")
            assertFalse(controller.interactionEnabled(staleParent, true))
            controller.applyMessage(envelope("updateComponents", listOf(column("b", listOf("text")))))
            assertTrue(controller.interactionEnabled(latest, true))
            controller.applyMessage(envelope("updateComponents", listOf(column("b", listOf("text"), mapOf("disabled" to true)))))
            assertFalse(controller.interactionEnabled(latest, true))
        } finally { controller.close() }
    }

    @Test fun resetReplacementAndCloseRejectOldCallbacks() {
        val controller = controller()
        val old = controller.applyMessage(envelope("createSurface", listOf(column("root", listOf("text")), text())))!!.nodes.getValue("text")
        controller.reset()
        assertFalse(controller.interactionEnabled(old, true))
        val latest = controller.applyMessage(envelope("createSurface", listOf(column("root", listOf("text")), text())))!!.nodes.getValue("text")
        assertFalse(controller.interactionEnabled(old, true))
        assertTrue(controller.interactionEnabled(latest, true))
        controller.close()
        assertFalse(controller.interactionEnabled(latest, true))
    }
}
