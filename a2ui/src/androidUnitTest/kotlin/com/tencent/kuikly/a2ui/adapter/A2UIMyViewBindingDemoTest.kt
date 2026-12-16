package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIMyViewBindingDemoTest {
    private val catalogId = "custom_components_catalog_v1_0.json"
    private val nativeName = "MyA2UIView"
    private val writable = mapOf("text" to "string", "count" to "number", "enabled" to "boolean", "labels" to "stringList", "payload" to "json")
    private val assets: File get() = listOf(File("androidAppForKuiklyPage/src/main/assets"), File("../androidAppForKuiklyPage/src/main/assets"))
        .first { it.isDirectory }.resolve("a2ui_custom_components/02_my_view")

    private data class Demo(val adapter: A2UIProtocolAdapter, val messages: List<A2UIMessage>) {
        fun nativeViews() = messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "MyA2UIView" }
        @Suppress("UNCHECKED_CAST")
        fun model() = A2UIPropertyJson.parse(adapter.getDataModelSnapshot()) as Map<String, Any?>
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> withDemo(file: String, block: (Demo) -> T): T {
        val registry = A2UICapabilityRegistry.bundled().apply { register(catalogId, components = setOf("MyA2UIView")) }
        A2UICustomViewRegistry.registerCatalog(catalogId, "MyA2UIView", nativeName, writable)
        try {
            val adapter = A2UIProtocolAdapter(registry).apply {
                strictV10 = true
                onProtocolError = { error("$file: $it") }
            }
            val document = A2UIPropertyJson.parse(assets.resolve(file).readText()) as Map<String, Any?>
            val messages = (document["messages"] as List<Map<String, Any?>>).flatMap(adapter::convertMessage)
            return block(Demo(adapter, messages))
        } finally {
            A2UICustomViewRegistry.unregisterCatalog(catalogId, "MyA2UIView")
        }
    }

    private fun props(messages: List<A2UIMessage>, tag: Int) = messages.filter {
        it.tag == tag && it.type == A2UIMessageType.UPDATE_COMPONENT
    }.fold(emptyMap<String, Any?>()) { result, message -> result + message.props.orEmpty() }

    private fun write(demo: Demo, tag: Int, property: String, value: Any?): A2UICustomPropertyUpdate =
        assertNotNull(demo.adapter.updateCustomPropertyValue(tag, property, value,
            demo.adapter.getCustomPropertyBindingTokens(tag).getValue(property)))

    @Test fun fiveTypedNativeInputsRefreshMirrorAndOriginatingPreview() = withDemo("2_typed_binding.json") { demo ->
        val editor = demo.nativeViews().single { it.props?.get("mode") == "editor" }
        val mirror = demo.nativeViews().single { it.props?.get("mode") == "mirror" }
        val tokens = demo.adapter.getCustomPropertyBindingTokens(editor.tag)
        assertEquals(writable.keys, tokens.keys)
        assertTrue(editor.props?.get("title").toString().contains("Hello, native binding!"))
        val values = linkedMapOf<String, Any?>("text" to "Edited natively", "count" to 9.25, "enabled" to false,
            "labels" to listOf("Native"), "payload" to mapOf("nested" to listOf(1L, false, mapOf("color" to "data, not theme"))))
        for ((property, value) in values) {
            val update = write(demo, editor.tag, property, value)
            assertEquals("/form/$property", update.path)
            assertEquals(value, props(update.messages, mirror.tag)[property])
            assertFalse(update.messages.any { it.type == A2UIMessageType.REMOVE_COMPONENT || it.type == A2UIMessageType.CREATE_COMPONENT })
            if (property == "text") {
                assertEquals(value, props(update.messages, editor.tag)["textPreview"])
                assertTrue(props(update.messages, editor.tag)["title"].toString().contains(value.toString()))
            }
        }
        assertEquals(tokens, demo.adapter.getCustomPropertyBindingTokens(editor.tag))
        assertEquals<Any?>(values, demo.model()["form"])
    }

    @Test fun modelUpdatesDriveNativeInputsWithoutChangingBindings() = withDemo("2_typed_binding.json") { demo ->
        val editor = demo.nativeViews().single { it.props?.get("mode") == "editor" }
        val tokens = demo.adapter.getCustomPropertyBindingTokens(editor.tag)
        val messages = demo.adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "cc-my-typed", "path" to "/form/text", "value" to "Updated by the model")))
        assertEquals("Updated by the model", props(messages, editor.tag)["text"])
        assertEquals("Updated by the model", props(messages, editor.tag)["textPreview"])
        assertEquals(tokens, demo.adapter.getCustomPropertyBindingTokens(editor.tag))
        val peer = demo.adapter.updateDataModelValue("/form/enabled", false)
        assertEquals(false, props(peer, editor.tag)["enabled"])
    }

    @Test fun jsonScalarsNullDeletionEmptyListsAndWrongTypesRemainDistinct() = withDemo("2_typed_binding.json") { demo ->
        val editor = demo.nativeViews().single { it.props?.get("mode") == "editor" }
        val mirror = demo.nativeViews().single { it.props?.get("mode") == "mirror" }
        for (value in listOf<Any?>("JSON string", 2.5, false, listOf("a", 2L), mapOf("nested" to null))) {
            assertEquals(value, props(write(demo, editor.tag, "payload", value).messages, mirror.tag)["payload"])
        }
        val deleted = write(demo, editor.tag, "payload", null)
        assertTrue(props(deleted.messages, mirror.tag).containsKey("payload"))
        assertNull(props(deleted.messages, mirror.tag)["payload"])
        assertFalse((demo.model()["form"] as Map<*, *>).containsKey("payload"))
        assertEquals(emptyList<String>(), props(write(demo, editor.tag, "labels", emptyList<String>()).messages, mirror.tag)["labels"])
        val tokens = demo.adapter.getCustomPropertyBindingTokens(editor.tag)
        assertNull(demo.adapter.updateCustomPropertyValue(editor.tag, "count", "2.5", tokens.getValue("count")))
        assertNull(demo.adapter.updateCustomPropertyValue(editor.tag, "count", Double.NaN, tokens.getValue("count")))
        assertNull(demo.adapter.updateCustomPropertyValue(editor.tag, "enabled", "false", tokens.getValue("enabled")))
        assertNull(demo.adapter.updateCustomPropertyValue(editor.tag, "textPreview", "not writable", tokens.getValue("text")))
        assertNull(demo.adapter.updateCustomPropertyValue(editor.tag, "text", "late", "expired"))
    }

    @Test fun templateWritesStayScopedAndSharedTitleUsesAbsolutePath() = withDemo("3_scoped_binding.json") { demo ->
        val editors = demo.nativeViews()
        assertEquals(2, editors.size)
        val first = editors.single { (it.props?.get("count") as? Number)?.toDouble() == 1.0 }
        val second = editors.single { it.props?.get("count") == 2.5 }
        val changed = write(demo, first.tag, "text", "Only row one")
        assertEquals("/rows/0/text", changed.path)
        assertEquals("Only row one", props(changed.messages, first.tag)["textPreview"])
        assertFalse(props(changed.messages, second.tag).containsKey("text"))
        assertEquals("第二行 · 不受第一行影响", ((demo.model()["rows"] as List<*>)[1] as Map<*, *>)["text"])
        val shared = demo.adapter.updateDataModelValue("/sharedTitle", "Shared title changed")
        editors.forEach { assertEquals("Shared title changed", props(shared, it.tag)["title"]) }
        val disabledButton = demo.adapter.getActionTags().single { demo.adapter.getDispatchActionForTag(it) == null }
        write(demo, second.tag, "enabled", true)
        val action = assertNotNull(demo.adapter.getDispatchActionForTag(disabledButton))
        assertTrue(action.contains("submit_native_row"))
        assertTrue(action.contains("第二行 · 不受第一行影响"))
        write(demo, second.tag, "enabled", false)
        assertNull(demo.adapter.getDispatchActionForTag(disabledButton))
    }
}
