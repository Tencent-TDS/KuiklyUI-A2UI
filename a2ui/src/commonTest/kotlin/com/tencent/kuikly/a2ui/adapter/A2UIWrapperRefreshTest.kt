package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIWrapperRefreshTest {
    @Test fun checkboxDefinitionUpdatesReplaceLabelSpecAndCoordinateOuterStructure() {
        val adapter = A2UIProtocolAdapter().apply { strictV10 = true; onProtocolError = { error(it.toString()) } }
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "c", "catalogId" to OFFICIAL_BASIC_CATALOG_ID)))
        adapter.updateDataModelValue("/old", "old"); adapter.updateDataModelValue("/new", "new")
        fun definition(label: Any?) = mapOf("id" to "root", "component" to "CheckBox", "value" to true, "label" to label,
            "styles" to mapOf("margin" to 9, "flex" to 1))
        fun update(label: Any?) = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "c", "components" to listOf(definition(label)))))
        val created = update(mapOf("@path" to "/old"))
        val input = created.single { it.viewName == "KRCheckBoxView" }
        val label = created.single { it.viewName == "KRRichTextView" }
        for ((spec, expected) in listOf(mapOf("@path" to "/new") to "new", "literal" to "literal")) {
            val changed = update(spec)
            assertFalse(changed.any { it.type == A2UIMessageType.REMOVE_COMPONENT || it.type == A2UIMessageType.CREATE_COMPONENT })
            assertEquals(expected, changed.single { it.tag == label.tag }.props!!["text"])
            assertFalse(changed.single { it.tag == input.tag }.props!!.containsKey("margin"))
            assertFalse(changed.single { it.tag == input.tag }.props!!.containsKey("flex"))
        }
        assertFalse(adapter.updateDataModelValue("/old", "stale").any { it.tag == label.tag && it.props?.get("text") == "stale" })
        val removed = update(null)
        assertTrue(removed.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == input.parentTag })
        assertFalse(removed.any { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" })
        val added = update("added")
        assertEquals("added", added.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" }.props!!["text"])
    }

    @Test fun checkboxBoundLabelArrivesWithoutRebuildingAndKeepsOuterLayoutAndInnerGap() {
        val adapter = A2UIProtocolAdapter().apply {
            strictV10 = true
            onProtocolError = { error("Unexpected protocol error: $it") }
        }
        val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "check", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
            "components" to listOf(mapOf("id" to "root", "component" to "CheckBox", "label" to mapOf("@path" to "/label"),
                "value" to mapOf("@path" to "/checked"), "styles" to mapOf("margin" to 12, "flex" to 1))),
        )))
        val input = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRCheckBoxView" }
        val wrapper = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == input.parentTag }
        val label = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" }
        assertEquals("", label.props!!["text"])
        assertEquals(12f, (wrapper.props!!["margin"] as Number).toFloat())
        assertEquals(1, wrapper.props!!["flex"])
        assertFalse(input.props!!.containsKey("margin")); assertFalse(input.props!!.containsKey("flex"))
        val updates = adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "check", "path" to "/", "value" to mapOf("label" to "Ready", "checked" to true),
        )))
        assertFalse(updates.any { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertEquals("Ready", updates.single { it.tag == label.tag }.props!!["text"])
        assertEquals(true, updates.single { it.tag == input.tag }.props!!["checked"])
        for (messages in listOf(updates, adapter.refreshTheme())) {
            val inner = messages.single { it.tag == input.tag }.props!!
            assertFalse(inner.containsKey("margin")); assertFalse(inner.containsKey("flex"))
            assertEquals(adapter.theme.shape("check_box_label_gap"), inner["marginRight"])
            assertEquals(12f, (messages.single { it.tag == wrapper.tag }.props!!["margin"] as Number).toFloat())
        }
        val themedLabel = adapter.refreshTheme().single { it.tag == label.tag }.props!!
        assertEquals(label.props!!["fontSize"], themedLabel["fontSize"])
        adapter.reset()
        assertTrue(adapter.refreshTheme().isEmpty())
    }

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
