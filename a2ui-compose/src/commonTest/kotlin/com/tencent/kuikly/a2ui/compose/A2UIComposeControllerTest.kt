package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class A2UIComposeControllerTest {
    private fun controller(): A2UIComposeController = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
    private fun message(key: String, payload: Map<String, Any?>) = mapOf("version" to "1.0", key to payload)
    private fun create(controller: A2UIComposeController) = controller.applyMessage(message("createSurface", mapOf(
        "surfaceId" to "card", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
        "components" to listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("input", "other")),
            mapOf("id" to "input", "component" to "TextField", "value" to mapOf("@path" to "/name")),
            mapOf("id" to "other", "component" to "Text", "text" to "fixed")), "dataModel" to mapOf("name" to "old"))))!!

    @Test fun publishesStableNodeStatesAndOnlyChangedValues() {
        val controller = controller()
        try {
            create(controller)
            val state = controller.state("input")!!
            val other = controller.state("other")!!
            val previousOther = other.value
            val node = state.value!!
            val updated = controller.runtime.updateProperty(node.handle, "value", "new", node.writableTokens.getValue("value"))!!
            assertSame(state, controller.state("input"))
            assertSame(node.handle, state.value!!.handle)
            assertSame(previousOther, other.value)
            assertEquals(setOf("input"), updated.changedNodeIds)
            assertEquals("new", state.value!!.properties["value"])
            assertEquals("root", controller.rootId.value)
        } finally { controller.close() }
    }

    @Test fun resetDetachesAllStatesAndRecreateMakesNewHandles() {
        val controller = controller()
        try {
            create(controller)
            val previous = controller.state("input")!!
            val oldNode = previous.value!!
            controller.reset()
            assertNull(previous.value)
            assertNull(controller.rootId.value)
            assertNull(controller.state("input"))
            create(controller)
            assertTrue(oldNode.handle !== controller.state("input")!!.value!!.handle)
            assertNull(controller.runtime.updateProperty(oldNode.handle, "value", "late", oldNode.writableTokens.getValue("value")))
        } finally { controller.close() }
    }

    @Test fun themeRevisionRefreshesWithoutReplacingNodes() {
        val controller = controller()
        try {
            create(controller)
            val node = controller.state("input")!!.value
            val initial = controller.themeRevision.value
            controller.runtime.setTheme("{\"shape\":{\"card_padding\":20}}")
            assertTrue(controller.themeRevision.value > initial)
            assertSame(node, controller.state("input")!!.value)
        } finally { controller.close() }
    }

    @Test fun closeIsIdempotentAndOnlyClosesOwnSession() {
        val first = controller()
        val second = controller()
        try {
            create(first); create(second)
            first.close(); first.close()
            assertNull(first.rootId.value)
            assertNotNull(second.rootId.value)
            assertFailsWith<IllegalStateException> { create(first) }
        } finally { first.close(); second.close() }
    }

    @Test fun tableConsumesSharedModelsAndUpdatesSameSemanticNode() {
        val registry = A2UIComposeRegistry.Builder().standardComponents().tableComponent().build()
        val controller = A2UIComposeController(registry, { 0L }, { it() })
        try {
            val initial = controller.applyMessage(message("createSurface", mapOf("surfaceId" to "table",
                "catalogId" to com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID,
                "components" to listOf(mapOf("id" to "root", "component" to "Table", "columns" to listOf(mapOf("title" to "Name"), mapOf("title" to "Count", "type" to "number")),
                    "rows" to mapOf("@path" to "/rows"))), "dataModel" to mapOf("rows" to listOf(listOf("A", "2"))))))!!
            val node = initial.nodes.getValue("root")
            val columns = com.tencent.kuikly.a2ui.extensions.table.A2UITableData.columns(node.properties["columns"])
            val rows = com.tencent.kuikly.a2ui.extensions.table.A2UITableData.rows(node.properties["rows"], columns.size, "—")
            assertEquals(listOf(listOf("A", "2")), rows)
            assertEquals("end", columns[1].resolvedAlign)
            assertEquals(listOf(160f, 160f), com.tencent.kuikly.a2ui.extensions.table.A2UITableData.widths(columns, 320f, 80f))
            val updated = controller.applyMessage(message("updateDataModel", mapOf("surfaceId" to "table", "path" to "/rows", "value" to listOf(listOf("B", "3")))))!!
            assertSame(node.handle, updated.nodes.getValue("root").handle)
            assertEquals(setOf("root"), updated.changedNodeIds)
        } finally { controller.close() }
    }

    @Test fun registryRejectsImplicitOverridesAndDoesNotAdvertisePartialBasicCatalog() {
        val builder = A2UIComposeRegistry.Builder().standardComponents()
        assertFailsWith<IllegalArgumentException> { builder.register(OFFICIAL_BASIC_CATALOG_ID, "Text") {} }
        builder.override(OFFICIAL_BASIC_CATALOG_ID, "Text") {}
        builder.register("business", "Panel") {}
        val registry = builder.build()
        builder.register("later", "NotInSnapshot") {}
        assertTrue(registry.capabilities().hasComponentImplementation("business", "Panel"))
        assertTrue(!registry.capabilities().contains("later"))
        val capabilities = registry.capabilities().capabilities()["1.0"] as Map<*, *>
        assertEquals(listOf("business"), capabilities["supportedCatalogIds"])
    }
}
