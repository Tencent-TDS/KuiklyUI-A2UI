package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIPropertyResetTest {
    @Test
    fun snapshotDeletionAndLocalPatchHaveDifferentSemantics() {
        val previous = mapOf("width" to 58, "flex" to 2, "text" to "old", "binding" to "/value")
        val patch = A2UIPropertyPatch.fromSnapshot(previous, mapOf("text" to "new"))
        assertEquals(setOf("width", "flex", "binding"), A2UIPropertyPatch.resetKeys(patch))
        assertEquals(mapOf("text" to "new"), A2UIPropertyPatch.merge(previous, patch))
        assertEquals(previous + ("color" to "red"), A2UIPropertyPatch.merge(previous, mapOf("color" to "red")))
        assertEquals(mapOf("binding" to null), A2UIPropertyPatch.merge(emptyMap(), mapOf("binding" to null)))
        val applied = A2UIPropertyPatch.application(A2UIPropertyPatch.merge(previous, patch), patch)
        assertTrue(applied.containsKey("width"))
        assertEquals(null, applied["width"])
    }

    @Test
    fun materializationDoesNotResurrectResetProperties() {
        val state = A2UIMaterializationState()
        val create = A2UIMessage(A2UIMessageType.CREATE_COMPONENT, "s", 1, "KRView", 0,
            props = mapOf("width" to 58, "flex" to 2))
        state.commit(A2UIProjectionBatch(listOf(create)))
        val reset = A2UIPropertyPatch.fromSnapshot(create.props.orEmpty(), mapOf("flex" to 0))
        state.commit(A2UIProjectionBatch(listOf(create.copy(type = A2UIMessageType.UPDATE_COMPONENT, props = reset))))
        state.commit(A2UIProjectionBatch(listOf(create.copy(type = A2UIMessageType.UPDATE_COMPONENT, props = mapOf("color" to "red")))))
        assertEquals(mapOf("flex" to 0, "color" to "red"), state.snapshot().single().props)
    }

    @Test
    fun completeDefinitionUpdatesClearStylesAndWeightButKeepUnlistedIds() {
        val adapter = A2UIProtocolAdapter().apply { strictV10 = true; onProtocolError = { error(it) } }
        fun cell(styles: Map<String, Any?>? = null, weight: Int? = null): Map<String, Any?> = buildMap {
            put("id", "cell"); put("component", "Column"); put("children", listOf("text"))
            if (styles != null) put("styles", styles)
            if (weight != null) put("weight", weight)
        }
        val initial = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "s", "catalogId" to "kuikly_a2ui_catalog_v1_0.json", "components" to listOf(
                mapOf("id" to "root", "component" to "Row", "children" to listOf("cell")),
                cell(mapOf("width" to 58, "marginLeft" to 3), 2),
                mapOf("id" to "text", "component" to "Text", "text" to "09:30"),
            ))))
        val tag = initial.single { it.props?.get("width") == 58 }.tag
        for (definition in listOf(cell(mapOf("width" to 58), 0), cell(emptyMap()), cell())) {
            val messages = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
                "surfaceId" to "s", "components" to listOf(definition))))
            val updated = messages.single { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == tag }
            if (definition["weight"] == 0) {
                assertEquals(0, updated.props?.get("flex"))
                assertTrue("marginLeft" in A2UIPropertyPatch.resetKeys(updated.props.orEmpty()))
            } else if (definition["styles"] != null) {
                assertTrue("width" in A2UIPropertyPatch.resetKeys(updated.props.orEmpty()))
                assertTrue("flex" in A2UIPropertyPatch.resetKeys(updated.props.orEmpty()))
            }
            assertFalse(messages.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
            assertFalse(A2UIPropertyPatch.FULL_SNAPSHOT in updated.props.orEmpty())
        }
    }
}
