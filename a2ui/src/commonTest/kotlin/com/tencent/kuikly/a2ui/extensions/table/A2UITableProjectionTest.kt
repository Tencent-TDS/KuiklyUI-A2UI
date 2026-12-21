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
    private val columns = listOf(mapOf("title" to "Name", "width" to 160))
    private val rows = listOf(listOf("A"), listOf("B"))
    private fun create(adapter: A2UIProtocolAdapter, catalog: String = KUIKLY_BASIC_CATALOG_ID) {
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "s", "catalogId" to catalog)))
    }
    private fun flatten(messages: List<A2UIMessage>): List<A2UIMessage> = messages.flatMap {
        if (it.type == A2UIMessageType.BATCH_UPDATE) flatten(it.messages.orEmpty()) else listOf(it)
    }
    private fun data(adapter: A2UIProtocolAdapter, path: String, value: Any?) = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf("surfaceId" to "s", "path" to path, "value" to value))))
    private fun components(adapter: A2UIProtocolAdapter, definitions: List<Map<String, Any?>>) = flatten(adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to definitions))))
    private fun table(extra: Map<String, Any?> = emptyMap()): Map<String, Any?> = mapOf("id" to "root", "component" to "Table", "columns" to columns, "rows" to rows) + extra

    @Test fun optionsRejectClientColorsWhileNullDataUpdatesDeleteTheField() {
        for (field in listOf("headerBackgroundColor", "stripeColor")) {
            for (value in listOf("table_header_bg", null)) {
                val adapter = A2UIProtocolAdapter()
                val errors = mutableListOf<Map<String, Any?>>()
                adapter.onProtocolError = { errors.add(it) }
                create(adapter)
                data(adapter, "/options", mapOf("striped" to true))
                val created = components(adapter, listOf(table(mapOf("options" to mapOf("@path" to "/options")))))
                assertTrue(errors.isEmpty(), "Valid options must not report errors: $errors")
                assertTrue(created.any { it.type == A2UIMessageType.CREATE_COMPONENT })
                val rejected = data(adapter, "/options/$field", value)
                if (value == null) {
                    assertTrue(errors.isEmpty(), "A null data update deletes the field: $errors")
                    val options = rejected.first { it.type == A2UIMessageType.UPDATE_COMPONENT }.props?.get("options") as Map<*, *>
                    assertFalse(options.containsKey(field))
                } else {
                    val detail = assertNotNull(errors.singleOrNull(), "$field=$value must report an error; messages=$rejected")["message"].toString()
                    assertTrue(detail.contains("options") && detail.contains(field), detail)
                    assertTrue(rejected.none { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.UPDATE_COMPONENT })
                }

                val initial = A2UIProtocolAdapter()
                val initialErrors = mutableListOf<Map<String, Any?>>()
                initial.onProtocolError = { initialErrors.add(it) }
                create(initial)
                val initialOptions = if (value == null) mapOf(field to null) else {
                    data(initial, "/options", mapOf(field to value))
                    assertTrue(initialErrors.isEmpty())
                    mapOf("@path" to "/options")
                }
                val initialRejected = components(initial, listOf(table(mapOf("options" to initialOptions))))
                assertTrue(assertNotNull(initialErrors.singleOrNull())["message"].toString().contains(field))
                assertTrue(initialRejected.none { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.UPDATE_COMPONENT })
            }
        }
    }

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
        assertFalse(created.props.orEmpty().containsKey("rowKey"))
        assertFalse(created.props.orEmpty().containsKey("selectedRowKeys"))
    }

    @Test fun removingExplicitHeightPublishesAutoHeightWithoutRecreation() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        components(adapter, listOf(table(mapOf("styles" to mapOf("height" to 220)))))
        val update = components(adapter, listOf(table())).first { it.type == A2UIMessageType.UPDATE_COMPONENT }
        assertTrue(update.props.orEmpty().containsKey("height"))
        assertNull(update.props?.get("height"))
    }

    @Test fun fullArrayBindingsTrackNestedUpdatesAndClearWithoutRecreation() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/columns", columns)
        data(adapter, "/rows", rows)
        val created = components(adapter, listOf(table(mapOf("columns" to mapOf("@path" to "/columns"), "rows" to mapOf("@path" to "/rows"))))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertTrue(created.props.orEmpty().containsKey("height"))
        assertNull(created.props?.get("height"))
        assertEquals(rows, created.props?.get("rows"))
        val update = data(adapter, "/rows/0/0", "Updated")
        assertTrue(update.none { it.type == A2UIMessageType.CREATE_COMPONENT })
        val refreshed = update.first { it.type == A2UIMessageType.UPDATE_COMPONENT }
        assertEquals("Updated", ((refreshed.props?.get("rows") as List<*>)[0] as List<*>)[0])
        val renamed = data(adapter, "/columns/0/title", "Renamed").first { it.type == A2UIMessageType.UPDATE_COMPONENT }
        assertEquals("Renamed", ((renamed.props?.get("columns") as List<*>)[0] as Map<*, *>)["title"])
        assertTrue(A2UITableData.rows(data(adapter, "/rows", null).first { it.type == A2UIMessageType.UPDATE_COMPONENT }.props?.get("rows"), columns.size, "—").isEmpty())
    }

    @Test fun standardEventReadsLatestModelWithoutWritingOrInjectingDetails() {
        val adapter = A2UIProtocolAdapter()
        adapter.actionClock = { 0L }
        create(adapter)
        data(adapter, "/rows", rows)
        val action = mapOf("event" to mapOf("name" to "tableClicked", "context" to mapOf("rows" to mapOf("@path" to "/rows"), "table" to "business-value")))
        val created = components(adapter, listOf(table(mapOf("action" to action)))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        data(adapter, "/rows/0/0", "Updated")
        val before = adapter.getDataModelSnapshot()
        val event = assertNotNull(SimpleJsonParser.parse(assertNotNull(adapter.getDispatchActionForTag(created.tag))))["action"] as Map<*, *>
        assertEquals("s", event["surfaceId"])
        assertEquals("root", event["sourceComponentId"])
        assertNotNull(event["timestamp"])
        val context = event["context"] as Map<*, *>
        assertEquals(listOf(listOf("Updated"), listOf("B")), context["rows"])
        assertEquals("business-value", context["table"])
        assertEquals(before, adapter.getDataModelSnapshot())
    }

    @Test fun templateRowsAndActionUseLiveItemScope() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/items", listOf(mapOf("rows" to rows, "label" to "original")))
        val definitions = listOf(mapOf("id" to "root", "component" to "Column", "children" to mapOf("path" to "/items", "componentId" to "table")),
            table(mapOf("id" to "table", "rows" to mapOf("@path" to "rows"), "action" to mapOf("event" to mapOf("name" to "tableClicked", "context" to mapOf("label" to mapOf("@path" to "label")))))))
        val created = components(adapter, definitions).first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == A2UITableExtension.VIEW_NAME }
        assertEquals(rows, created.props?.get("rows"))
        val refreshed = data(adapter, "/items/0/label", "latest")
        val current = refreshed.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == A2UITableExtension.VIEW_NAME }
        assertNull(adapter.getDispatchActionForTag(created.tag))
        assertEquals(rows, current.props?.get("rows"))
        val event = assertNotNull(SimpleJsonParser.parse(assertNotNull(adapter.getDispatchActionForTag(current.tag))))["action"] as Map<*, *>
        assertEquals("table", event["sourceComponentId"])
        assertEquals("latest", (event["context"] as Map<*, *>)["label"])
    }

    @Test fun functionActionKeepsTopLevelShapeAndExecutesExactlyOnce() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        data(adapter, "/url", "https://example.com/table")
        val action = mapOf("functionCall" to mapOf("@call" to "openUrl", "args" to mapOf("url" to mapOf("@path" to "/url"))))
        val created = components(adapter, listOf(table(mapOf("action" to action)))).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        var calls = 0
        adapter.customFunctionInvoker = { name, args, _ ->
            assertEquals("openUrl", name)
            assertEquals("https://example.com/table", assertNotNull(SimpleJsonParser.parse(args))["url"])
            calls++
            null
        }
        val dispatched = assertNotNull(adapter.getDispatchActionForTag(created.tag))
        assertEquals(setOf("functionCall"), assertNotNull(SimpleJsonParser.parse(dispatched)).keys)
        assertEquals(0, calls)
        assertTrue(adapter.executeFunctionAction(dispatched))
        assertEquals(1, calls)
    }

    @Test fun noActionAndCancelledActionDoNotDispatchAndResetClearsState() {
        val adapter = A2UIProtocolAdapter()
        create(adapter)
        val created = components(adapter, listOf(table())).first { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertEquals(1, created.props?.get("touchEnable"))
        assertFalse(created.props.orEmpty().containsKey("__a2uiHasAction"))
        assertNull(adapter.getDispatchActionForTag(created.tag))
        val clickable = components(adapter, listOf(table(mapOf("action" to mapOf("event" to mapOf("name" to "clicked")))))).first { it.type == A2UIMessageType.UPDATE_COMPONENT }
        assertEquals(1, clickable.props?.get("touchEnable"))
        assertFalse(clickable.props.orEmpty().containsKey("__a2uiHasAction"))
        assertNotNull(adapter.getDispatchActionForTag(created.tag))
        val cancelled = components(adapter, listOf(table())).first { it.type == A2UIMessageType.UPDATE_COMPONENT }
        assertEquals(1, cancelled.props?.get("touchEnable"))
        assertFalse(cancelled.props.orEmpty().containsKey("__a2uiHasAction"))
        assertNull(adapter.getDispatchActionForTag(created.tag))
        components(adapter, listOf(table(mapOf("action" to mapOf("event" to mapOf("name" to "beforeReset"))))))
        assertNotNull(adapter.getDispatchActionForTag(created.tag))
        adapter.reset()
        assertNull(adapter.getDispatchActionForTag(created.tag))
    }
}
