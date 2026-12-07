package com.tencent.kuikly.a2ui.extensions.table

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UITableProjectionTest {
    private val columns = listOf(mapOf("key" to "name", "title" to "Name", "width" to 160))
    private val rows = listOf(mapOf("id" to "a", "name" to "A"), mapOf("id" to "b", "name" to "B"))
    private fun create(adapter: A2UIProtocolAdapter, catalog: String = KUIKLY_BASIC_CATALOG_ID) {
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "s", "catalogId" to catalog)))
    }
    private fun flatten(messages: List<A2UIMessage>): List<A2UIMessage> = messages.flatMap {
        if (it.type == A2UIMessageType.BATCH_UPDATE) flatten(it.messages.orEmpty()) else listOf(it)
    }
    private fun data(adapter: A2UIProtocolAdapter, path: String, value: Any?) = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to path, "value" to value))))
    private fun components(adapter: A2UIProtocolAdapter, definitions: List<Map<String, Any?>>) = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to definitions))))
    private fun table(extra: Map<String, Any?> = emptyMap()): Map<String, Any?> = mapOf("id" to "root", "component" to "Table", "columns" to columns, "rows" to rows) + extra
    private fun snapshot(adapter: A2UIProtocolAdapter) = assertNotNull(SimpleJsonParser.parse(adapter.getDataModelSnapshot()))

    @Test fun bundledCatalogIsolationAndExplicitStyles() {
        val catalogs = A2UICapabilityRegistry.bundled()
        assertTrue(catalogs.supportsComponent(KUIKLY_BASIC_CATALOG_ID, "Table"))
        assertFalse(catalogs.supportsComponent(OFFICIAL_BASIC_CATALOG_ID, "Table"))
        val adapter = A2UIProtocolAdapter()
        create(adapter, OFFICIAL_BASIC_CATALOG_ID)
        val created = components(adapter, listOf(table(mapOf("@catalogId" to KUIKLY_BASIC_CATALOG_ID, "styles" to mapOf("height" to 240, "width" to 280))))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertEquals(A2UITableExtension.VIEW_NAME, created.viewName)
        assertEquals(240, created.props?.get("height"))
        assertEquals(280, created.props?.get("width"))
    }

    @Test fun fullArrayBindingsTrackNestedUpdatesAndClearWithoutRecreation() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/columns", columns)
        data(adapter, "/rows", rows)
        val created = components(adapter, listOf(table(mapOf("columns" to mapOf("@path" to "/columns"), "rows" to mapOf("@path" to "/rows"))))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertEquals(320f, created.props?.get("height"))
        assertEquals(rows, created.props?.get("rows"))
        val update = data(adapter, "/rows/0/name", "Updated")
        assertTrue(update.none { it.type == A2UIMessageType.CREATE_COMPONENT })
        val refreshed = update.first { it.type == A2UIMessageType.UPDATE_COMPONENT }
        assertEquals("Updated", ((refreshed.props?.get("rows") as List<*>)[0] as Map<*, *>)["name"])
        assertTrue(A2UITableData.rows(data(adapter, "/rows", null).first { it.type == A2UIMessageType.UPDATE_COMPONENT }.props?.get("rows"), A2UITableData.columns(columns), "id", "—").isEmpty())
    }

    @Test fun selectionWritesWithoutActionAndOnlyToDeclaredBinding() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/selected", emptyList<String>())
        val created = components(adapter, listOf(table(mapOf("selectedRowKeys" to mapOf("@path" to "/selected"), "options" to mapOf("selectionMode" to "multiple"))))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        val binding = assertNotNull(adapter.extensionBindingForTag(created.tag))
        val update = assertNotNull(adapter.updateExtensionBinding(created.tag, binding, mapOf("selectedRowKeys" to listOf("a"), "rows" to emptyList<Any?>())))
        assertEquals(listOf("selected"), update.changedPaths)
        assertEquals(listOf("a"), snapshot(adapter)["selected"])
        assertNull(snapshot(adapter)["rows"])
        assertNull(adapter.getExtensionDispatchAction(created.tag, binding.namespace, mapOf("rowKey" to "a")))
        assertTrue(adapter.extensionBindingForTag(created.tag) === binding)
        assertNotNull(adapter.updateExtensionBinding(created.tag, binding, mapOf("selectedRowKeys" to listOf("b"))))
        assertEquals(listOf("b"), snapshot(adapter)["selected"])
    }

    @Test fun eventReadsWrittenModelAndDetailsStayInTableNamespace() {
        val adapter = A2UIProtocolAdapter()
        adapter.actionClock = { 0L }
        create(adapter)
        data(adapter, "/selected", emptyList<String>())
        val action = mapOf("event" to mapOf("name" to "selected", "context" to mapOf("selection" to mapOf("@path" to "/selected"), "table" to mapOf("rowKey" to "stale"), "business" to "kept")))
        val created = components(adapter, listOf(table(mapOf("selectedRowKeys" to mapOf("@path" to "/selected"), "action" to action)))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        val binding = assertNotNull(adapter.extensionBindingForTag(created.tag))
        assertNotNull(adapter.updateExtensionBinding(created.tag, binding, mapOf("selectedRowKeys" to listOf("a"))))
        val details = mapOf("rowKey" to "a", "selectedRowKeys" to listOf("a"), "surfaceId" to "not-envelope")
        val json = assertNotNull(SimpleJsonParser.parse(assertNotNull(adapter.getExtensionDispatchAction(created.tag, binding.namespace, details))))
        val event = json["action"] as Map<*, *>
        assertEquals("s", event["surfaceId"])
        assertEquals("root", event["sourceComponentId"])
        assertNotNull(event["timestamp"])
        val context = event["context"] as Map<*, *>
        assertEquals(listOf("a"), context["selection"])
        assertEquals("kept", context["business"])
        assertEquals(details, context["table"])
    }

    @Test fun templateSelectionUsesItemScopeAndOriginalActionIdentity() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/items", listOf(mapOf("rows" to rows, "selected" to emptyList<String>())))
        val definitions = listOf(mapOf("id" to "root", "component" to "Column", "children" to mapOf("path" to "/items", "componentId" to "table")),
            table(mapOf("id" to "table", "rows" to mapOf("@path" to "rows"), "selectedRowKeys" to mapOf("@path" to "selected"), "action" to mapOf("event" to mapOf("name" to "selected", "context" to mapOf("selection" to mapOf("@path" to "selected")))))))
        val created = components(adapter, definitions).first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == A2UITableExtension.VIEW_NAME }
        val binding = assertNotNull(adapter.extensionBindingForTag(created.tag))
        assertEquals(mapOf("selectedRowKeys" to "items/0/selected"), binding.paths)
        assertNotNull(adapter.updateExtensionBinding(created.tag, binding, mapOf("selectedRowKeys" to listOf("b"))))
        assertNull(snapshot(adapter)["selected"])
        assertEquals(listOf("b"), ((snapshot(adapter)["items"] as List<*>)[0] as Map<*, *>)["selected"])
        val current = assertNotNull(adapter.extensionBindingForTag(created.tag))
        assertEquals(binding.paths, current.paths)
        val event = assertNotNull(SimpleJsonParser.parse(assertNotNull(adapter.getExtensionDispatchAction(created.tag, current.namespace, mapOf("rowKey" to "b")))))["action"] as Map<*, *>
        assertEquals("table", event["sourceComponentId"])
        assertEquals(listOf("b"), (event["context"] as Map<*, *>)["selection"])
    }

    @Test fun functionActionKeepsTopLevelShapeAndExecutesExactlyOnceWithWrittenData() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/selected", emptyList<String>())
        val action = mapOf("functionCall" to mapOf("@call" to "openUrl", "args" to mapOf("url" to mapOf("@call" to "formatString", "args" to mapOf("value" to "https://example.com/${'$'}{/selected/0}")))))
        val created = components(adapter, listOf(table(mapOf("selectedRowKeys" to mapOf("@path" to "/selected"), "action" to action)))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        val binding = assertNotNull(adapter.extensionBindingForTag(created.tag))
        assertNotNull(adapter.updateExtensionBinding(created.tag, binding, mapOf("selectedRowKeys" to listOf("b"))))
        var calls = 0
        adapter.customFunctionInvoker = { name, args, _ ->
            assertEquals("openUrl", name)
            assertEquals("https://example.com/b", assertNotNull(SimpleJsonParser.parse(args))["url"])
            calls++
            null
        }
        val dispatched = assertNotNull(adapter.getExtensionDispatchAction(created.tag, binding.namespace, mapOf("rowKey" to "b")))
        assertEquals(setOf("functionCall"), assertNotNull(SimpleJsonParser.parse(dispatched)).keys)
        assertEquals(0, calls)
        assertTrue(adapter.executeFunctionAction(dispatched))
        assertEquals(1, calls)
    }

    @Test fun literalSelectionHasNoWritePathAndResetRejectsOldBinding() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        val created = components(adapter, listOf(table(mapOf("selectedRowKeys" to listOf("a"))))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        val old = assertNotNull(adapter.extensionBindingForTag(created.tag))
        assertTrue(old.paths.isEmpty())
        assertTrue(assertNotNull(adapter.updateExtensionBinding(created.tag, old, mapOf("selectedRowKeys" to listOf("b")))).changedPaths.isEmpty())
        adapter.reset()
        assertNull(adapter.updateExtensionBinding(created.tag, old, mapOf("selectedRowKeys" to listOf("b"))))
        create(adapter)
        components(adapter, listOf(table()))
        assertNull(adapter.updateExtensionBinding(created.tag, old, mapOf("selectedRowKeys" to listOf("b"))))
    }
}
