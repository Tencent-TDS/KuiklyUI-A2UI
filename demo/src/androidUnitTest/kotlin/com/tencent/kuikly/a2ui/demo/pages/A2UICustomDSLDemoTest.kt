package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class A2UICustomDSLDemoTest {
    @Test
    fun initialMessagesBindAllTypesAndKeepTemplateWritesScoped() {
        assertTrue(A2UICustomDSLDemo.registered)
        val initial = A2UICustomDSLDemo.initialMessages(1)
        File("build/test-fixtures/custom-dsl-messages.json").apply {
            assertNotNull(parentFile).mkdirs()
            writeText(initial.joinToString(prefix = "[", postfix = "]"))
        }
        val adapter = A2UIProtocolAdapter()
        val messages = initial.flatMap { adapter.convertMessage(assertNotNull(SimpleJsonParser.parse(it))) }
        val views = messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == A2UICustomDSLDemo.COMPONENT }
        assertEquals(4, views.size)
        val editor = views.single { it.props?.get("title") == "五类型 DSL 编辑器" }
        val mirror = views.single { it.props?.get("mode") == "mirror" }
        val properties = setOf("name", "count", "enabled", "labels", "payload")
        assertEquals(properties, adapter.getCustomPropertyBindingTokens(editor.tag).keys)
        assertEquals("Hello DSL · 1", editor.props?.get("name"))
        assertEquals(listOf("Kotlin"), mirror.props?.get("labels"))
        val changes = mapOf<String, Any?>("name" to "Updated", "count" to 8, "enabled" to false,
            "labels" to listOf("A2UI"), "payload" to listOf(mapOf("nested" to true), null))
        for ((property, value) in changes) {
            val token = adapter.getCustomPropertyBindingTokens(editor.tag).getValue(property)
            val result = assertNotNull(adapter.updateCustomPropertyValue(editor.tag, property, value, token))
            for (tag in listOf(editor.tag, mirror.tag)) {
                val update = result.messages.filter { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == tag }
                    .fold(emptyMap<String, Any?>()) { props, message -> props + message.props.orEmpty() }
                assertEquals(value, update[property])
            }
        }
        val row = views.single { it.props?.get("name") == "第一行 · 1" }
        val rowToken = adapter.getCustomPropertyBindingTokens(row.tag).getValue("name")
        assertNotNull(adapter.updateCustomPropertyValue(row.tag, "name", "Scoped", rowToken))
        val model = JSONObject(adapter.getDataModelSnapshot())
        assertEquals("Updated", assertNotNull(model.optJSONObject("form")).optString("name"))
        val rows = assertNotNull(model.optJSONArray("rows"))
        assertEquals("Scoped", assertNotNull(rows.optJSONObject(0)).optString("name"))
        assertEquals("第二行 · 1", assertNotNull(rows.optJSONObject(1)).optString("name"))
        val deleted = adapter.convertMessage(mapOf("version" to "1.0", "deleteSurface" to mapOf("surfaceId" to A2UICustomDSLDemo.SURFACE_ID)))
        assertTrue(deleted.isNotEmpty())
        assertEquals(null, adapter.updateCustomPropertyValue(editor.tag, "name", "Late", adapter.getCustomPropertyBindingTokens(editor.tag)["name"] ?: "stale"))
    }
}
