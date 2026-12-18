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
    fun templateRowsKeepTheListAndScopedBindings() {
        assertTrue(A2UICustomDSLDemo.registered)
        val initial = A2UICustomDSLDemo.initialMessages(0)
        val definitions = assertNotNull(SimpleJsonParser.parse(initial.last()))
        val update = definitions["updateComponents"] as Map<*, *>
        val components = (update["components"] as List<*>).map { it as Map<*, *> }
        val root = components.single { it["id"] == "root" }
        assertEquals("Card", root["component"])
        assertEquals("content", root["child"])
        val content = components.single { it["id"] == root["child"] }
        assertEquals("Column", content["component"])
        assertTrue((content["children"] as List<*>).containsAll(listOf("editor", "mirror", "rows")))
        val rows = components.single { it["id"] == "rows" }
        assertEquals("List", rows["component"])
        assertEquals("vertical", rows["direction"])
        assertEquals(mapOf("componentId" to "rowEditor", "path" to "/rows"), rows["children"])
        val adapter = A2UIProtocolAdapter()
        val creates = initial.flatMap { adapter.convertMessage(assertNotNull(SimpleJsonParser.parse(it))) }
            .filter { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertEquals(1, creates.count { it.viewName in setOf("KRScrollView", "KRListView") })
        val templateViews = creates.filter { it.viewName == A2UICustomDSLDemo.COMPONENT }
            .filter { it.props?.get("title") == "共享绝对路径标题 · 第 0 轮" }
        assertEquals(2, templateViews.size)
        assertEquals(setOf("第一行 · 0", "第二行 · 0"), templateViews.map { it.props?.get("name") }.toSet())
        templateViews.forEach {
            assertEquals(setOf("name", "count", "enabled", "labels", "payload"),
                adapter.getCustomPropertyBindingTokens(it.tag).keys)
        }
    }

    @Test
    fun multilineMessagesKeepAllControlVariantsValid() {
        assertTrue(A2UICustomDSLDemo.registered)
        val initial = A2UICustomDSLDemo.initialMessages(2)
        val updates = mutableListOf<String>()
        val adapter = A2UIProtocolAdapter()
        initial.forEach { adapter.convertMessage(assertNotNull(SimpleJsonParser.parse(it))) }
        for (alternate in listOf(false, true)) {
            for (literal in listOf(false, true)) {
                for (action in listOf(false, true)) {
                    val json = A2UICustomDSLDemo.editorMessage(alternate, literal, action)
                    assertTrue(json.contains('\n'))
                    val envelope = assertNotNull(SimpleJsonParser.parse(json))
                    val update = envelope["updateComponents"] as Map<*, *>
                    val component = (update["components"] as List<*>).single() as Map<*, *>
                    assertEquals(action, component.containsKey("action"))
                    val prefix = if (alternate) "/alternate" else "/form"
                    if (literal) {
                        assertEquals("只读字面量", component["name"])
                        assertEquals(false, component["enabled"])
                    } else {
                        assertEquals(mapOf("@path" to "$prefix/name"), component["name"])
                    }
                    if (action) {
                        val event = (component["action"] as Map<*, *>)["event"] as Map<*, *>
                        val context = event["context"] as Map<*, *>
                        assertEquals("submit_dsl", event["name"])
                        assertEquals(setOf("name", "count", "enabled", "labels", "payload"), context.keys)
                        context.forEach { (property, value) -> assertEquals(component[property], value) }
                    }
                    adapter.convertMessage(envelope)
                    updates.add(json)
                }
            }
        }
        val messages = initial + updates + A2UICustomDSLDemo.modelMessage(3) + A2UICustomDSLDemo.deleteMessage()
        messages.forEach {
            assertTrue(it.contains('\n'))
            assertNotNull(SimpleJsonParser.parse(it))
        }
        File("build/test-fixtures/custom-dsl-controls.json").apply {
            assertNotNull(parentFile).mkdirs()
            writeText(messages.joinToString(prefix = "[", postfix = "]"))
        }
    }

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
