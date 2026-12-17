package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UICustomPropertyBindingTest {
    private val catalogId = "custom-property-binding-test"
    private val viewName = "BindingTestEditor"
    private val writable = mapOf("name" to "string", "count" to "number", "enabled" to "boolean", "labels" to "stringList", "payload" to "json")

    private fun adapter(): A2UIProtocolAdapter {
        A2UICustomViewRegistry.registerCatalog(catalogId, "Editor", viewName, writable)
        val registry = A2UICapabilityRegistry.bundled().apply { register(catalogId, components = setOf("Editor")) }
        return A2UIProtocolAdapter(registry).apply {
            strictV10 = true
            onProtocolError = { error("Unexpected protocol error: $it") }
        }
    }

    private fun path(value: String) = mapOf("@path" to value)
    private fun editor(id: String, properties: Map<String, Any?>) =
        mapOf<String, Any?>("id" to id, "component" to "Editor", "@catalogId" to catalogId) + properties
    private fun column(id: String, children: List<String>) = mapOf<String, Any?>("id" to id, "component" to "Column", "children" to children)
    private fun text(id: String, value: Any?) = mapOf<String, Any?>("id" to id, "component" to "Text", "text" to value)
    private fun create(adapter: A2UIProtocolAdapter, data: Map<String, Any?>, definitions: List<Map<String, Any?>>): List<A2UIMessage> =
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "s", "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "dataModel" to data, "components" to definitions,
        )))
    private fun components(adapter: A2UIProtocolAdapter, vararg definitions: Map<String, Any?>) =
        adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to definitions.toList())))
    private fun data(adapter: A2UIProtocolAdapter, path: String, value: Any?) =
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to path, "value" to value)))
    private fun customCreates(messages: List<A2UIMessage>) = messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == viewName }
    private fun updateProps(messages: List<A2UIMessage>, tag: Int): Map<String, Any?> =
        messages.filter { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == tag }.fold(emptyMap()) { props, message -> props + message.props.orEmpty() }
    private fun token(adapter: A2UIProtocolAdapter, tag: Int, property: String) = adapter.getCustomPropertyBindingTokens(tag).getValue(property)

    @Test fun sharedDslComponentBindsAndRejectsStaleWrites() {
        val catalog = "test.dsl"
        val registry = A2UICapabilityRegistry.bundled()
        val descriptor = A2UIComponentExtension(catalog, "Toggle", "TestToggle", emptyMap(),
            mapOf("selected" to "boolean")) { error("Projection must not create a view") }
        A2UIExtensionRegistry.register(descriptor)
        try {
            assertTrue(registry.supportsComponent(catalog, "Toggle"))
            assertFalse(registry.supportsComponent(catalog, "Card"))
            assertFalse(registry.supportsComponent(OFFICIAL_BASIC_CATALOG_ID, "Toggle"))
            assertNull(A2UICustomViewRegistry.lookupCatalog(catalog, "Toggle"))
            val adapter = A2UIProtocolAdapter(registry).apply { strictV10 = true }
            fun toggle(value: Any) = mapOf("id" to "toggle", "component" to "Toggle", "@catalogId" to catalog,
                "selected" to value, "options" to path("/options"))
            val messages = create(adapter, mapOf("favorite" to false, "options" to listOf("a")), listOf(
                column("root", listOf("toggle", "peer")), toggle(path("/favorite")),
                mapOf("id" to "peer", "component" to "CheckBox", "value" to path("/favorite"), "label" to "Peer")
            ))
            val shared = messages.single { it.viewName == descriptor.viewName &&
                it.type == A2UIMessageType.CREATE_COMPONENT }
            val peer = messages.single { it.viewName == "KRCheckBoxView" && it.type == A2UIMessageType.CREATE_COMPONENT }
            assertFalse(A2UICustomViewRegistry.usesNativeCustomView(catalog, "Toggle"))
            assertEquals(listOf("a"), shared.props?.get("options"))
            val first = token(adapter, shared.tag, "selected")
            assertNull(adapter.updateCustomPropertyValue(shared.tag, "selected", "true", first))
            val result = assertNotNull(adapter.updateCustomPropertyValue(shared.tag, "selected", true, first))
            assertEquals(true, updateProps(result.messages, peer.tag)["checked"])
            assertEquals(false, updateProps(adapter.updateDataModelValue("favorite", false), shared.tag)["selected"])
            components(adapter, toggle(path("/other")))
            assertNull(adapter.updateCustomPropertyValue(shared.tag, "selected", true, first))
            components(adapter, toggle(false))
            assertTrue(adapter.getCustomPropertyBindingTokens(shared.tag).isEmpty())
        } finally {
            A2UIExtensionRegistry.unregister(catalog, "Toggle")
        }
        assertFalse(registry.contains(catalog))
    }

    private val sharedCatalog = "custom-dsl-property-binding-test"
    private val sharedViewName = "SharedDslBindingTestEditor"

    private fun withSharedDslEditor(block: (A2UIProtocolAdapter) -> Unit) {
        val descriptor = A2UIComponentExtension(sharedCatalog, "Editor", sharedViewName,
            mapOf("label" to "Shared editor"), writable) { error("Projection must not create a DSL view") }
        assertTrue(A2UIExtensionRegistry.register(descriptor))
        try {
            val adapter = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply {
                strictV10 = true
                onProtocolError = { error("Unexpected DSL protocol error: $it") }
            }
            assertNull(A2UICustomViewRegistry.lookupCatalog(sharedCatalog, "Editor"))
            assertFalse(A2UICustomViewRegistry.isRegistered(sharedViewName))
            block(adapter)
        } finally {
            A2UIExtensionRegistry.unregister(sharedCatalog, "Editor")
        }
    }

    private fun sharedEditor(id: String, properties: Map<String, Any?>): Map<String, Any?> =
        mapOf<String, Any?>("id" to id, "component" to "Editor", "@catalogId" to sharedCatalog) + properties

    private fun sharedCreates(messages: List<A2UIMessage>): List<A2UIMessage> =
        messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == sharedViewName }

    @Test fun businessCheckBoxNameKeepsCustomJsonPropsForExplicitAndDefaultCatalogs() {
        val catalog = "business-checkbox-dsl-binding-test"
        val businessViewName = "BusinessCheckBoxDslBindingView"
        val descriptor = A2UIComponentExtension(catalog, "CheckBox", businessViewName, emptyMap(),
            mapOf("value" to "json")) { error("Projection must not invoke the business CheckBox creator") }
        assertTrue(A2UIExtensionRegistry.register(descriptor))
        try {
            val adapter = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply {
                strictV10 = true
                onProtocolError = { error("Unexpected business CheckBox protocol error: $it") }
            }
            val original = mapOf("color" to "raw-value", "nested" to listOf(mapOf("backgroundColor" to false), null))
            val businessChecked = mapOf("textColor" to "not-a-boolean")
            fun business(id: String): Map<String, Any?> = mapOf("id" to id, "component" to "CheckBox",
                "value" to path("/custom"), "checked" to businessChecked, "payload" to original)
            val initial = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
                "surfaceId" to "s", "catalogId" to catalog, "dataModel" to mapOf("custom" to original, "flag" to false),
                "components" to listOf(column("root", listOf("default", "explicit", "basic")) + ("@catalogId" to OFFICIAL_BASIC_CATALOG_ID),
                    business("default"), business("explicit") + ("@catalogId" to catalog),
                    mapOf("id" to "basic", "component" to "CheckBox", "@catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                        "value" to path("/flag"), "label" to "Basic CheckBox")))))
            val inputs = initial.filter { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == businessViewName }
            assertEquals(2, inputs.size)
            inputs.forEach {
                assertEquals(original, it.props?.get("value"))
                assertEquals(original, it.props?.get("payload"))
                assertEquals(businessChecked, it.props?.get("checked"))
                assertEquals(setOf("value"), adapter.getCustomPropertyBindingTokens(it.tag).keys)
            }
            val basic = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRCheckBoxView" }
            assertEquals(false, basic.props?.get("checked"))
            assertNull(A2UICustomViewRegistry.lookupCatalog(catalog, "CheckBox"))
            val replacement = listOf(mapOf("color" to false), mapOf("nested" to listOf(2.5, null)))
            val tag = inputs.first().tag
            val token = token(adapter, tag, "value")
            val changed = assertNotNull(adapter.updateCustomPropertyValue(tag, "value", replacement, token))
            assertEquals("/custom", changed.path)
            inputs.forEach { assertEquals(replacement, updateProps(changed.messages, it.tag)["value"]) }
            assertTrue(updateProps(changed.messages, basic.tag).isEmpty())
            val cleared = assertNotNull(adapter.updateCustomPropertyValue(tag, "value", null, token))
            inputs.forEach {
                assertTrue(updateProps(cleared.messages, it.tag).containsKey("value"))
                assertNull(updateProps(cleared.messages, it.tag)["value"])
            }
            val literal = mapOf("color" to "literal-business-value", "nested" to listOf(false, null))
            val literalUpdate = components(adapter, business("default") + ("value" to literal))
            assertEquals(literal, updateProps(literalUpdate, tag)["value"])
            assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
        } finally {
            A2UIExtensionRegistry.unregister(catalog, "CheckBox")
        }
    }

    @Test fun sharedDslAllWritableTypesAndNullRefreshTheWriterAndBothReaders() = withSharedDslEditor { adapter ->
        val originalJson = mapOf("color" to "raw-data", "nested" to listOf(mapOf("backgroundColor" to false), null, 2.5))
        val original = mapOf("name" to "first", "count" to 3, "enabled" to false, "labels" to listOf("a"), "payload" to originalJson)
        val props = writable.keys.associateWith { path("/form/$it") }
        val initial = create(adapter, mapOf("form" to original), listOf(
            column("root", listOf("first", "reader", "preview")), sharedEditor("first", props),
            sharedEditor("reader", props), text("preview", path("/form/name")),
        ))
        val inputs = sharedCreates(initial)
        assertEquals(2, inputs.size)
        val first = inputs[0]
        val preview = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" }
        inputs.forEach { input ->
            original.forEach { (property, value) -> assertEquals(value, input.props?.get(property)) }
            assertEquals("Shared editor", input.props?.get("label"))
            assertEquals(writable.keys, adapter.getCustomPropertyBindingTokens(input.tag).keys)
        }
        val tokens = adapter.getCustomPropertyBindingTokens(first.tag)
        assertEquals(tokens, first.props?.get("__a2uiBindingTokens"))
        val replacement = mapOf<String, Any?>("name" to "edited", "count" to 4.5, "enabled" to true,
            "labels" to listOf("b", "c"), "payload" to listOf(mapOf("textColor" to "still-data", "nested" to listOf(true, null))))
        replacement.forEach { (property, value) ->
            val changed = assertNotNull(adapter.updateCustomPropertyValue(first.tag, property, value, tokens.getValue(property)))
            assertEquals("/form/$property", changed.path)
            inputs.forEach { assertEquals(value, updateProps(changed.messages, it.tag)[property]) }
            assertFalse(changed.messages.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
            if (property == "name") assertEquals(value, updateProps(changed.messages, preview.tag)["text"])
            assertNull(adapter.updateCustomPropertyValue(first.tag, property, value, tokens.getValue(property)))
            assertEquals(tokens, adapter.getCustomPropertyBindingTokens(first.tag))
        }
        replacement.keys.forEach { property ->
            val cleared = assertNotNull(adapter.updateCustomPropertyValue(first.tag, property, null, tokens.getValue(property)))
            inputs.forEach {
                assertTrue(updateProps(cleared.messages, it.tag).containsKey(property))
                assertNull(updateProps(cleared.messages, it.tag)[property])
            }
            if (property == "name") assertEquals("", updateProps(cleared.messages, preview.tag)["text"])
            assertEquals(tokens, adapter.getCustomPropertyBindingTokens(first.tag))
        }
        val restored = data(adapter, "/form", original)
        inputs.forEach { input -> original.forEach { (property, value) -> assertEquals(value, updateProps(restored, input.tag)[property]) } }
    }

    @Test fun sharedDslRejectsWrongTypesAndStaleTokensAcrossRebindingAndSurfaceDeletion() = withSharedDslEditor { adapter ->
        val bound = writable.keys.associateWith { path("/$it") }
        val initial = create(adapter, mapOf("name" to "A", "other" to "B", "count" to 1), listOf(
            column("root", listOf("editor")), sharedEditor("editor", bound),
        ))
        val tag = sharedCreates(initial).single().tag
        val old = adapter.getCustomPropertyBindingTokens(tag)
        val before = adapter.getDataModelSnapshot()
        listOf("name" to 1, "count" to "1", "count" to Double.NaN, "count" to Double.POSITIVE_INFINITY,
            "enabled" to "true", "labels" to listOf(1), "payload" to mapOf(1 to "invalid")).forEach { (property, value) ->
            assertNull(adapter.updateCustomPropertyValue(tag, property, value, old.getValue(property)))
        }
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "invalid", "unknown-token"))
        assertNull(adapter.updateCustomPropertyValue(tag, "missing", "invalid", old.getValue("name")))
        assertEquals(before, adapter.getDataModelSnapshot())
        components(adapter, sharedEditor("editor", bound + ("name" to path("/other"))))
        val rebound = adapter.getCustomPropertyBindingTokens(tag)
        assertNotEquals(old["name"], rebound["name"])
        assertEquals(old["count"], rebound["count"])
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", old.getValue("name")))
        assertEquals("/other", assertNotNull(adapter.updateCustomPropertyValue(tag, "name", "fresh", rebound.getValue("name"))).path)
        val literal = components(adapter, sharedEditor("editor", mapOf("name" to "literal")))
        assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
        assertTrue(literal.any { it.tag == tag && it.props?.get("__a2uiBindingTokens") == emptyMap<String, String>() })
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", rebound.getValue("name")))
        components(adapter, sharedEditor("editor", mapOf("name" to path("/name"))))
        val live = token(adapter, tag, "name")
        assertNotEquals(old["name"], live)
        val deleted = adapter.convertMessage(mapOf("version" to "1.0", "deleteSurface" to mapOf("surfaceId" to "s")))
        assertTrue(deleted.any { it.type == A2UIMessageType.DESTROY_SURFACE })
        assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "late", live))
        val recreated = create(adapter, mapOf("name" to "new"), listOf(column("root", listOf("editor")),
            sharedEditor("editor", mapOf("name" to path("/name")))))
        val replacementTag = sharedCreates(recreated).single().tag
        assertNull(adapter.updateCustomPropertyValue(replacementTag, "name", "late", live))
        assertNotNull(adapter.updateCustomPropertyValue(replacementTag, "name", "current", token(adapter, replacementTag, "name")))
    }

    @Test fun sharedDslTemplateWritesStayInScopeAndSynchronizeOnlyTheLocalReader() = withSharedDslEditor { adapter ->
        fun scopedItem(name: String): Map<String, Any?> = mapOf("name" to name, "count" to 1, "enabled" to false,
            "labels" to listOf(name), "payload" to mapOf("color" to "raw-$name", "nested" to listOf(true, null)))
        val bound = writable.keys.associateWith { path(it) }
        val definitions = listOf(column("root", listOf("list")),
            mapOf("id" to "list", "component" to "List", "children" to mapOf("componentId" to "row", "path" to "/items")),
            mapOf("id" to "row", "component" to "Row", "children" to listOf("editor", "reader", "preview")),
            sharedEditor("editor", bound), sharedEditor("reader", bound), text("preview", path("name")))
        val initial = create(adapter, mapOf("items" to listOf(scopedItem("A"), scopedItem("B"))), definitions)
        val inputs = sharedCreates(initial)
        val local = inputs.filter { it.props?.get("name") == "A" }
        val other = inputs.filter { it.props?.get("name") == "B" }
        assertEquals(2, local.size)
        assertEquals(2, other.size)
        val first = local.first()
        val tokens = adapter.getCustomPropertyBindingTokens(first.tag)
        val replacements = mapOf<String, Any?>("name" to "edited", "count" to 2.5, "enabled" to true,
            "labels" to listOf("new"), "payload" to mapOf("backgroundColor" to false, "nested" to listOf(null, "raw")))
        replacements.forEach { (property, value) ->
            val changed = assertNotNull(adapter.updateCustomPropertyValue(first.tag, property, value, tokens.getValue(property)))
            assertEquals("/items/0/$property", changed.path)
            local.forEach { assertEquals(value, updateProps(changed.messages, it.tag)[property]) }
            other.forEach { assertTrue(updateProps(changed.messages, it.tag).isEmpty()) }
            assertFalse(changed.messages.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
            assertEquals(tokens, adapter.getCustomPropertyBindingTokens(first.tag))
        }
        val cleared = assertNotNull(adapter.updateCustomPropertyValue(first.tag, "payload", null, tokens.getValue("payload")))
        local.forEach {
            assertTrue(updateProps(cleared.messages, it.tag).containsKey("payload"))
            assertNull(updateProps(cleared.messages, it.tag)["payload"])
        }
        other.forEach { assertTrue(updateProps(cleared.messages, it.tag).isEmpty()) }
        val old = inputs.map { it.tag to token(adapter, it.tag, "name") }
        val reordered = data(adapter, "/items", listOf(scopedItem("B"), scopedItem("A")))
        assertEquals(4, sharedCreates(reordered).size)
        old.forEach { (tag, token) -> assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale row", token)) }
        val current = sharedCreates(reordered).first()
        val changed = assertNotNull(adapter.updateCustomPropertyValue(current.tag, "name", "new row", token(adapter, current.tag, "name")))
        assertEquals("/items/0/name", changed.path)
    }

    @Test fun multiplePropertiesKeepTypesAndSynchronizeAllReaders() {
        val adapter = adapter()
        val props = writable.keys.associateWith { path("/form/$it") }
        val initial = create(adapter, mapOf("form" to mapOf("name" to "first", "count" to 3, "enabled" to false, "labels" to listOf("a"), "payload" to mapOf("nested" to 1))), listOf(
            column("root", listOf("first", "second", "preview")), editor("first", props), editor("second", props), text("preview", path("/form/name")),
        ))
        val editors = customCreates(initial)
        val first = editors[0]
        val second = editors[1]
        val preview = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" }
        assertEquals(3, first.props?.get("count"))
        assertEquals(false, first.props?.get("enabled"))
        assertEquals(listOf("a"), first.props?.get("labels"))
        assertEquals(mapOf("nested" to 1), first.props?.get("payload"))
        val tokens = adapter.getCustomPropertyBindingTokens(first.tag)
        assertEquals(writable.keys, tokens.keys)
        assertEquals(tokens, first.props?.get("__a2uiBindingTokens"))
        val changed = assertNotNull(adapter.updateCustomPropertyValue(first.tag, "name", "next", tokens.getValue("name")))
        assertEquals("/form/name", changed.path)
        assertEquals("next", updateProps(changed.messages, first.tag)["name"])
        assertEquals("next", updateProps(changed.messages, second.tag)["name"])
        assertEquals("next", updateProps(changed.messages, preview.tag)["text"])
        assertEquals(tokens, adapter.getCustomPropertyBindingTokens(first.tag))
        assertNull(adapter.updateCustomPropertyValue(first.tag, "name", "next", tokens.getValue("name")))
        assertNull(adapter.updateCustomPropertyValue(first.tag, "count", 3.0, tokens.getValue("count")))
        assertNotNull(adapter.updateCustomPropertyValue(first.tag, "count", 4.5, tokens.getValue("count")))
        assertNotNull(adapter.updateCustomPropertyValue(first.tag, "enabled", true, tokens.getValue("enabled")))
        assertNotNull(adapter.updateCustomPropertyValue(first.tag, "labels", listOf("b", "c"), tokens.getValue("labels")))
        assertNotNull(adapter.updateCustomPropertyValue(first.tag, "payload", listOf(mapOf("ok" to true)), tokens.getValue("payload")))
    }

    @Test fun invalidTypesTokensAndUnregisteredPropertiesNeverWrite() {
        val adapter = adapter()
        val initial = create(adapter, emptyMap(), listOf(column("root", listOf("editor")), editor("editor", writable.keys.associateWith { path("/$it") })))
        val tag = customCreates(initial).single().tag
        val before = adapter.getDataModelSnapshot()
        for ((property, value) in listOf("name" to 1, "count" to "1", "count" to Double.NaN, "count" to Double.POSITIVE_INFINITY,
            "enabled" to "true", "labels" to listOf(1), "payload" to mapOf(1 to "invalid"))) {
            assertNull(adapter.updateCustomPropertyValue(tag, property, value, token(adapter, tag, property)))
        }
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "bad", "wrong-token"))
        assertNull(adapter.updateCustomPropertyValue(tag, "missing", "bad", token(adapter, tag, "name")))
        assertNull(adapter.updateCustomPropertyValue(999, "name", "bad", token(adapter, tag, "name")))
        assertEquals(before, adapter.getDataModelSnapshot())
        A2UICustomViewRegistry.registerCatalog(catalogId, "Editor", viewName, writable - "name")
        try {
            assertNull(adapter.updateCustomPropertyValue(tag, "name", "bad", token(adapter, tag, "name")))
            assertEquals(before, adapter.getDataModelSnapshot())
        } finally {
            A2UICustomViewRegistry.registerCatalog(catalogId, "Editor", viewName, writable)
        }
    }

    @Test fun literalAndFunctionPropertiesAreNotWritableButMissingPathsAre() {
        val adapter = adapter()
        val initial = create(adapter, emptyMap(), listOf(column("root", listOf("editor")), editor("editor", mapOf(
            "name" to "literal", "count" to mapOf("@call" to "formatString", "args" to mapOf("value" to "generated")), "enabled" to path("/missing"),
        ))))
        val tag = customCreates(initial).single().tag
        assertEquals(setOf("enabled"), adapter.getCustomPropertyBindingTokens(tag).keys)
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "changed", "unknown"))
        assertNull(adapter.updateCustomPropertyValue(tag, "count", 2, "unknown"))
        val changed = assertNotNull(adapter.updateCustomPropertyValue(tag, "enabled", true, token(adapter, tag, "enabled")))
        assertEquals("/missing", changed.path)
        assertTrue(adapter.getDataModelSnapshot().contains("\"missing\":true"))
        assertNotNull(adapter.updateCustomPropertyValue(tag, "enabled", null, token(adapter, tag, "enabled")))
        assertEquals("{}", adapter.getDataModelSnapshot())
    }

    @Test fun complexJsonColorFieldsStayDataAndNullClearsEveryReader() {
        val adapter = adapter()
        val original = mapOf("color" to "not-a-theme-color", "nested" to listOf(mapOf("backgroundColor" to false), mapOf("textColor" to 7)), "empty" to null)
        val replacement = mapOf("color" to mapOf("literal" to "#ffffff"), "nested" to listOf(true, null, 2.5), "textColor" to "still-data")
        val initial = create(adapter, mapOf("payload" to original), listOf(column("root", listOf("first", "peer")),
            editor("first", mapOf("payload" to path("/payload"), "literalPayload" to original)), editor("peer", mapOf("payload" to path("/payload")))))
        val inputs = customCreates(initial)
        assertEquals(original, inputs[0].props?.get("payload"))
        assertEquals(original, inputs[0].props?.get("literalPayload"))
        val tokens = adapter.getCustomPropertyBindingTokens(inputs[0].tag)
        val changed = assertNotNull(adapter.updateCustomPropertyValue(inputs[0].tag, "payload", replacement, tokens.getValue("payload")))
        inputs.forEach { assertEquals(replacement, updateProps(changed.messages, it.tag)["payload"]) }
        val deleted = assertNotNull(adapter.updateCustomPropertyValue(inputs[0].tag, "payload", null, tokens.getValue("payload")))
        inputs.forEach {
            assertTrue(updateProps(deleted.messages, it.tag).containsKey("payload"))
            assertNull(updateProps(deleted.messages, it.tag)["payload"])
        }
        assertEquals("{}", adapter.getDataModelSnapshot())
        assertEquals(tokens, adapter.getCustomPropertyBindingTokens(inputs[0].tag))
        val restored = data(adapter, "/payload", original)
        inputs.forEach { assertEquals(original, updateProps(restored, it.tag)["payload"]) }
    }

    @Test fun scopedComplexJsonAndNullKeepInputIdentity() {
        val adapter = adapter()
        val original = mapOf("color" to "raw-data", "nested" to listOf(mapOf("color" to 42), null))
        val replacement = listOf(mapOf("color" to false), mapOf("backgroundColor" to listOf("raw", null)))
        val initial = create(adapter, mapOf("items" to listOf(mapOf("name" to "first", "payload" to original), mapOf("name" to "peer", "payload" to original))), listOf(
            column("root", listOf("list")), mapOf("id" to "list", "component" to "List", "children" to mapOf("componentId" to "editor", "path" to "/items")),
            editor("editor", mapOf("name" to path("name"), "payload" to path("payload"))),
        ))
        val inputs = customCreates(initial)
        assertEquals(original, inputs[0].props?.get("payload"))
        val tokens = adapter.getCustomPropertyBindingTokens(inputs[0].tag)
        val changed = assertNotNull(adapter.updateCustomPropertyValue(inputs[0].tag, "payload", replacement, tokens.getValue("payload")))
        assertEquals("/items/0/payload", changed.path)
        assertEquals(replacement, updateProps(changed.messages, inputs[0].tag)["payload"])
        assertTrue(updateProps(changed.messages, inputs[1].tag).isEmpty())
        assertFalse(changed.messages.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
        val deleted = assertNotNull(adapter.updateCustomPropertyValue(inputs[0].tag, "payload", null, tokens.getValue("payload")))
        assertTrue(updateProps(deleted.messages, inputs[0].tag).containsKey("payload"))
        assertNull(updateProps(deleted.messages, inputs[0].tag)["payload"])
        assertFalse(deleted.messages.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
        assertEquals(tokens, adapter.getCustomPropertyBindingTokens(inputs[0].tag))
    }

    @Test fun choiceSelectionRefreshesCustomPropertiesAndChecks() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("selected" to emptyList<String>()), listOf(
            column("root", listOf("picker", "editor")),
            mapOf("id" to "picker", "component" to "ChoicePicker", "value" to path("/selected"), "variant" to "mutuallyExclusive",
                "options" to listOf(mapOf("label" to "Alpha", "value" to "a"))),
            editor("editor", mapOf("labels" to path("/selected"), "@checks" to listOf(mapOf("condition" to path("/selected"), "message" to "Select an option")))),
        ))
        val input = customCreates(initial).single()
        assertEquals("Select an option", input.props?.get("__checkError"))
        val tokens = adapter.getCustomPropertyBindingTokens(input.tag)
        val selected = adapter.updateChoicePickerSelection("picker", "a")
        assertEquals(listOf("a"), updateProps(selected, input.tag)["labels"])
        assertTrue(updateProps(selected, input.tag).containsKey("__checkError"))
        assertNull(updateProps(selected, input.tag)["__checkError"])
        assertEquals(tokens, adapter.getCustomPropertyBindingTokens(input.tag))
        val cleared = adapter.updateChoicePickerSelection("picker", "a")
        assertEquals(emptyList<String>(), updateProps(cleared, input.tag)["labels"])
        assertEquals("Select an option", updateProps(cleared, input.tag)["__checkError"])
    }

    @Test fun rebindingInvalidatesOnlyChangedPropertyToken() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("a" to "A", "b" to "B", "n" to 1), listOf(column("root", listOf("editor")), editor("editor", mapOf("name" to path("/a"), "count" to path("/n")))))
        val tag = customCreates(initial).single().tag
        val old = adapter.getCustomPropertyBindingTokens(tag)
        components(adapter, editor("editor", mapOf("name" to path("/b"), "count" to path("/n"))))
        val next = adapter.getCustomPropertyBindingTokens(tag)
        assertNotEquals(old["name"], next["name"])
        assertEquals(old["count"], next["count"])
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", old.getValue("name")))
        assertEquals("/b", assertNotNull(adapter.updateCustomPropertyValue(tag, "name", "fresh", next.getValue("name"))).path)
        components(adapter, editor("editor", mapOf("name" to "literal")))
        assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
        assertTrue(data(adapter, "/n", 9).none { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == tag })
    }

    private fun templateDefinitions(): List<Map<String, Any?>> = listOf(
        column("root", listOf("list")),
        mapOf("id" to "list", "component" to "List", "children" to mapOf("componentId" to "row", "path" to "/items")),
        mapOf("id" to "row", "component" to "Row", "children" to listOf("editor", "preview")),
        editor("editor", mapOf("name" to path("name"), "count" to path("amount"), "enabled" to path("valid"), "payload" to path("/global"),
            "index" to mapOf("@call" to "@index", "args" to mapOf("offset" to path("amount"))),
            "@checks" to listOf(mapOf("condition" to path("valid"), "message" to "invalid item")))),
        text("preview", path("name")),
    )
    private fun item(name: String, amount: Int = 2, valid: Boolean = false) = mapOf("name" to name, "amount" to amount, "valid" to valid)

    @Test fun localTemplateEditsKeepInputIdentityAndRefreshScopedFunctionsAndChecks() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("items" to listOf(item("A"), item("B")), "global" to mapOf("source" to "root"), "valid" to true), templateDefinitions())
        val first = customCreates(initial)[0]
        val second = customCreates(initial)[1]
        val tokens = adapter.getCustomPropertyBindingTokens(first.tag)
        assertEquals("invalid item", first.props?.get("__checkError"))
        assertEquals("2", first.props?.get("index"))
        val changed = assertNotNull(adapter.updateCustomPropertyValue(first.tag, "name", "edited", tokens.getValue("name")))
        assertEquals("/items/0/name", changed.path)
        assertFalse(changed.messages.any { it.type in setOf(A2UIMessageType.REMOVE_COMPONENT, A2UIMessageType.CREATE_COMPONENT) })
        assertEquals("edited", updateProps(changed.messages, first.tag)["name"])
        assertTrue(changed.messages.any { it.viewName == "KRRichTextView" && it.props?.get("text") == "edited" })
        assertTrue(updateProps(changed.messages, second.tag).isEmpty())
        assertEquals(tokens, adapter.getCustomPropertyBindingTokens(first.tag))
        val amount = assertNotNull(adapter.updateCustomPropertyValue(first.tag, "count", 4, tokens.getValue("count")))
        assertEquals("4", updateProps(amount.messages, first.tag)["index"])
        val valid = assertNotNull(adapter.updateCustomPropertyValue(first.tag, "enabled", true, tokens.getValue("enabled")))
        assertTrue(updateProps(valid.messages, first.tag).containsKey("__checkError"))
        assertNull(updateProps(valid.messages, first.tag)["__checkError"])
        assertTrue(adapter.evaluateChecksForComponent("editor__0_0").isValid)
        val absolute = assertNotNull(adapter.updateCustomPropertyValue(first.tag, "payload", mapOf("source" to "changed"), tokens.getValue("payload")))
        assertEquals("/global", absolute.path)
        assertFalse(absolute.messages.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertEquals(mapOf("source" to "changed"), updateProps(absolute.messages, second.tag)["payload"])
    }

    @Test fun templateReorderDeleteAndAgentReplacementInvalidateOldTokens() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("items" to listOf(item("A"), item("B")), "global" to "root"), templateDefinitions())
        val old = customCreates(initial).map { it.tag to token(adapter, it.tag, "name") }
        val reordered = data(adapter, "/items", listOf(item("B"), item("A")))
        assertEquals(listOf("B", "A"), customCreates(reordered).map { it.props?.get("name") })
        for ((tag, token) in old) {
            assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
            assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", token))
        }
        val current = customCreates(reordered)
        val removedTag = current[1].tag
        val removedToken = token(adapter, removedTag, "name")
        data(adapter, "/items", listOf(item("B")))
        assertTrue(adapter.getCustomPropertyBindingTokens(removedTag).isEmpty())
        assertNull(adapter.updateCustomPropertyValue(removedTag, "name", "stale", removedToken))
        val replacement = data(adapter, "/items/0/name", "agent")
        assertEquals("agent", customCreates(replacement).single().props?.get("name"))
        val deleted = data(adapter, "/items", null)
        assertTrue(deleted.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertTrue(customCreates(deleted).isEmpty())
    }

    @Test fun nestedTemplatePathsAreAbsoluteAndArrayStructureStillReconciles() {
        val adapter = adapter()
        val definitions = listOf(
            mapOf<String, Any?>("id" to "root", "component" to "Column", "children" to mapOf("componentId" to "group", "path" to "/groups")),
            mapOf("id" to "group", "component" to "Column", "children" to mapOf("componentId" to "row", "path" to "entries")),
            mapOf("id" to "row", "component" to "Row", "children" to listOf("editor", "preview")),
            editor("editor", mapOf("name" to path("name"), "payload" to path("/groups/0/entries"))), text("preview", path("name")),
        )
        val initial = create(adapter, mapOf("groups" to listOf(mapOf("entries" to listOf(mapOf("name" to "nested"))))), definitions)
        val input = customCreates(initial).single()
        val changed = assertNotNull(adapter.updateCustomPropertyValue(input.tag, "name", "edited", token(adapter, input.tag, "name")))
        assertEquals("/groups/0/entries/0/name", changed.path)
        assertFalse(changed.messages.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        val structural = assertNotNull(adapter.updateCustomPropertyValue(input.tag, "payload", emptyList<Any?>(), token(adapter, input.tag, "payload")))
        assertEquals("/groups/0/entries", structural.path)
        assertTrue(structural.messages.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertTrue(adapter.getCustomPropertyBindingTokens(input.tag).isEmpty())
    }

    @Test fun rootReplacementRefreshesRemovedFieldsWithoutFlatteningLiteralKeys() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("old" to "value", "a.b[0]" to "literal", "a" to mapOf("b" to listOf("nested"))), listOf(
            column("root", listOf("editor", "preview")), editor("editor", mapOf("name" to path("/old"))), text("preview", path("/old")),
        ))
        val input = customCreates(initial).single()
        val preview = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" }
        val replaced = data(adapter, "/", mapOf("a.b[0]" to "kept"))
        assertTrue(updateProps(replaced, input.tag).containsKey("name"))
        assertNull(updateProps(replaced, input.tag)["name"])
        assertEquals("", updateProps(replaced, preview.tag)["text"])
        assertEquals("{\"a.b[0]\":\"kept\"}", adapter.getDataModelSnapshot())
        components(adapter, editor("editor", mapOf("name" to path("/a.b[0]"))))
        val written = assertNotNull(adapter.updateCustomPropertyValue(input.tag, "name", "updated", token(adapter, input.tag, "name")))
        assertEquals("/a.b[0]", written.path)
        assertEquals("{\"a.b[0]\":\"updated\"}", adapter.getDataModelSnapshot())
    }

    @Test fun reparentRemovalAndResetReleaseOldInstanceLifetimes() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("value" to "first"), listOf(column("root", listOf("left", "right")), column("left", listOf("editor")), column("right", emptyList()), editor("editor", mapOf("name" to path("/value")))))
        val tag = customCreates(initial).single().tag
        val old = token(adapter, tag, "name")
        val moved = components(adapter, column("left", emptyList()), column("right", listOf("editor")))
        assertTrue(moved.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == tag })
        assertEquals(tag, customCreates(moved).single().tag)
        assertNotEquals(old, token(adapter, tag, "name"))
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", old))
        val current = token(adapter, tag, "name")
        components(adapter, column("right", emptyList()))
        assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
        assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", current))
        adapter.reset()
        assertTrue(adapter.getCustomPropertyBindingTokens(tag).isEmpty())
        val recreated = create(adapter, mapOf("value" to "new"), listOf(column("root", listOf("editor")), editor("editor", mapOf("name" to path("/value")))))
        val newTag = customCreates(recreated).single().tag
        assertNull(adapter.updateCustomPropertyValue(newTag, "name", "stale", old))
        assertNotNull(adapter.updateCustomPropertyValue(newTag, "name", "live", token(adapter, newTag, "name")))
    }

    @Test fun escapedPointerKeysKeepExactDependenciesAndWriteTargets() {
        val adapter = adapter()
        val initial = create(adapter, mapOf("a/b" to mapOf("~name" to "literal"), "a" to mapOf("b" to mapOf("~name" to "nested"))), listOf(
            column("root", listOf("editor", "peer")), editor("editor", mapOf("name" to path("/a~1b/~0name"))), editor("peer", mapOf("name" to path("/a/b/~0name"))),
        ))
        val editors = customCreates(initial)
        val changed = assertNotNull(adapter.updateCustomPropertyValue(editors[0].tag, "name", "updated", token(adapter, editors[0].tag, "name")))
        assertEquals("/a~1b/~0name", changed.path)
        assertEquals("updated", updateProps(changed.messages, editors[0].tag)["name"])
        assertTrue(updateProps(changed.messages, editors[1].tag).isEmpty())
        assertTrue(adapter.getDataModelSnapshot().contains("\"a/b\":{\"~name\":\"updated\"}"))
    }

    @Test fun reactiveReleaseAndResetRemoveAllSubscriptionKinds() {
        val reactive = A2UIReactiveEngine()
        reactive.registerPath("instance", "/items/0/name")
        reactive.registerFunction("instance", "/items/0/count")
        reactive.registerChecks("instance", listOf(mapOf("condition" to path("valid"), "message" to "invalid")), setOf("/items/0/valid"))
        assertEquals(setOf("instance"), reactive.impact(A2UIDataChange(setOf("/items/0"), A2UIUpdateOrigin.WIRE)).components)
        assertTrue(reactive.impact(A2UIDataChange(setOf("/items/1/name"), A2UIUpdateOrigin.WIRE)).components.isEmpty())
        reactive.release("instance")
        assertTrue(reactive.impact(A2UIDataChange(setOf("/"), A2UIUpdateOrigin.WIRE)).components.isEmpty())
        assertFalse(reactive.hasChecks("instance"))
        reactive.registerPath("other", "/value")
        reactive.registerFunction("other", "/value")
        reactive.reset()
        assertTrue(reactive.pathDependents("/value").isEmpty())
        assertTrue(reactive.functionDependents("/value").isEmpty())
    }
}
