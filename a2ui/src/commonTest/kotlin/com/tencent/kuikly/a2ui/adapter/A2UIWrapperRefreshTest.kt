package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIWrapperRefreshTest {
    @Test fun wrappedInputMarginAndFlexStayOnWrapperAcrossModelAndThemeUpdates() {
        val adapter = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply { strictV10 = true }
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        val create = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "A", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
            "components" to listOf(mapOf("id" to "root", "component" to "TextField", "label" to "Name",
                "text" to mapOf("@path" to "/name"), "styles" to mapOf("margin" to 12, "flex" to 1))),
            "dataModel" to mapOf("name" to "before"),
        )))
        assertTrue(errors.isEmpty(), errors.toString())
        val input = create.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRTextFieldView" }
        val wrapper = create.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == input.parentTag }
        assertEquals(12f, (wrapper.props!!["margin"] as Number).toFloat())
        assertFalse(input.props!!.containsKey("margin"))
        val model = adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "A", "path" to "/name", "value" to "after",
        )))
        val theme = adapter.refreshTheme()
        for (messages in listOf(model, theme)) {
            val update = messages.single { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == input.tag }
            assertFalse(update.props!!.containsKey("margin"))
            assertFalse(update.props!!.containsKey("flex"))
            val outer = messages.single { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == wrapper.tag }
            assertEquals(12f, (outer.props!!["margin"] as Number).toFloat())
        }
        assertTrue(errors.isEmpty(), errors.toString())
    }
}
