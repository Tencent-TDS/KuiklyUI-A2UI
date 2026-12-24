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

    @Test fun chunkedStreamFinishKeepsBindingsAndReportsTruncation() {
        val controller = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
        try {
            val errors = mutableListOf<com.tencent.kuikly.a2ui.parser.A2UIParseError>()
            controller.onStreamError = { errors.add(it) }
            val create = """{"version":"1.0","createSurface":{"surfaceId":"stream","catalogId":"${OFFICIAL_BASIC_CATALOG_ID}","components":[{"id":"root","component":"Text","text":{"@path":"/name"}}],"dataModel":{"name":"first"}}}"""
            create.chunked(7).forEach(controller::writeStream)
            controller.finishStream()
            val handle = controller.runtime.snapshot()!!.nodes.getValue("root").handle
            controller.writeStream("{\"version\":")
            controller.finishStream()
            assertEquals(1, errors.size)
            controller.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"stream","path":"/name","value":"second"}}""")
            controller.finishStream()
            assertSame(handle, controller.runtime.snapshot()!!.nodes.getValue("root").handle)
            assertEquals("second", controller.state("root")!!.value!!.properties["text"])
        } finally { controller.close() }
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

    @Test fun extendedRegistryUsesExactWriterTypesAndExcludesMedia() {
        val registry = A2UIComposeRegistry.Builder().standardComponents().build()
        for (catalog in listOf(OFFICIAL_BASIC_CATALOG_ID, com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID)) {
            for (name in A2UIComposeExtendedComponents.names) assertTrue(registry.capabilities().hasComponentImplementation(catalog, name))
            assertEquals(mapOf("value" to "stringList"), registry.entry(catalog, "ChoicePicker").writableProperties)
            assertEquals(mapOf("value" to "string"), registry.entry(catalog, "DateTimeInput").writableProperties)
            assertTrue(registry.entry(catalog, "Tabs").writableProperties.isEmpty())
            assertTrue(!registry.capabilities().hasComponentImplementation(catalog, "Video"))
            assertTrue(!registry.capabilities().hasComponentImplementation(catalog, "AudioPlayer"))
        }
        assertTrue("Video" in A2UIComposeExtendedComponents.unsupported)
        assertTrue("AudioPlayer" in A2UIComposeExtendedComponents.unsupported)
    }

    @Test fun choiceSelectionFiltersAndExclusiveTogglePreserveWireArrays() {
        val values = A2UIComposeControlValues
        val options = values.options(listOf(mapOf("label" to "Alpha", "value" to "a"), mapOf("label" to "Beta", "value" to "b"),
            mapOf("label" to "duplicate", "value" to "a"), mapOf("label" to "invalid")))
        assertEquals(listOf("a", "b"), options.map { it.value })
        assertEquals(listOf("a"), values.selection(emptyList(), "a", "mutuallyExclusive", options))
        assertEquals(emptyList(), values.selection(listOf("a"), "a", "mutuallyExclusive", options))
        assertEquals(listOf("b"), values.selection(listOf("a"), "b", "mutuallyExclusive", options))
        assertEquals(listOf("a", "a", "unknown", "b"), values.selection(listOf("a", "a", "unknown"), "b", "multipleSelection", options))
        assertEquals(listOf("a", "b"), values.selection(listOf("a"), "b", "multipleSelection", options))
        assertEquals(listOf("a"), values.selection(listOf("a"), "a", "unknownVariant", options))
        assertEquals(listOf("b"), values.selection(listOf("a", "b"), "a", "multipleSelection", options))
        assertEquals(listOf("a"), values.selection(listOf("a"), "unknown", "multipleSelection", options))
        assertEquals(listOf("b"), values.filtered(options, "BETA").map { it.value })
        assertEquals(listOf("a", "b"), options.map { it.value })
    }

    @Test fun tabsKeepRepeatedContentAndSelectTheDescriptorIdentity() {
        val values = A2UIComposeControlValues
        val tabs = values.tabs(listOf(mapOf("title" to "one", "child" to "a"), mapOf("title" to "two", "child" to "b"),
            mapOf("title" to "duplicate", "child" to "a"), mapOf("child" to "")))
        assertEquals(listOf("a", "b", "a"), tabs.map { it.child })
        assertEquals(1, values.selectedIndex(tabs, "b"))
        assertEquals(1, values.selectedIndex(tabs.reversed(), "b"))
        assertEquals(2, values.selectedTabIndex(tabs, tabs[2].identity))
        assertEquals(0, values.selectedTabIndex(tabs.reversed(), tabs[2].identity))
        assertTrue(tabs[0].identity != tabs[2].identity)
        assertEquals(0, values.selectedIndex(tabs, "deleted"))
        assertEquals(0, values.selectedIndex(emptyList(), "a"))
    }

    @Test fun dateTimeModesValidateCalendarBoundsAndTimezoneWithoutInventingUtc() {
        val values = A2UIComposeDateTimeValues
        assertEquals("2024-02-29", values.accept("2024-02-29", true, false, "", ""))
        assertNull(values.accept("1900-02-29", true, false, "", ""))
        assertNull(values.accept("2026-04-31", true, false, "", ""))
        assertEquals("09:07", values.accept("09:07", false, true, "", ""))
        assertNull(values.accept("24:00", false, true, "", ""))
        assertNull(values.accept("09:00+08:60", false, true, "", ""))
        assertNull(values.accept("2026-12-21", true, true, "", ""))
        assertNull(values.accept("2026-12-21T09:07", false, false, "", ""))
        assertEquals("", values.accept("", true, false, "2026-12-21", "2026-12-22"))
        assertNull(values.accept("   ", true, false, "", ""))
        assertNull(values.accept("2026-12-21", true, false, "2026-12-22", "2026-12-20"))
        assertEquals("2026-12-21", values.accept("2026-12-21", true, false, "2026-12-21", "2026-12-21"))
        assertNull(values.accept("09:07:41.126", false, true, "", "09:07:41.125"))
        val zoned = "2026-12-21T00:30:15+02:00"
        assertEquals(zoned, values.accept(zoned, true, true, "2026-12-20T22:30:15Z", "2026-12-20T22:30:15Z"))
        assertEquals(zoned, values.accept(zoned, true, true, "2026-12-21T00:30:14", "2026-12-21T00:30:16"))
        assertEquals("2026-12-21", values.normalize(zoned, true, false))
        assertEquals("00:30:15+02:00", values.normalize(zoned, false, true))
    }

    @Test fun choiceAndDateWritersRejectWrongTypesAndRetiredHandles() {
        val controller = controller()
        try {
            val snapshot = controller.applyMessage(message("createSurface", mapOf("surfaceId" to "controls", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                "components" to listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("choice", "date")),
                    mapOf("id" to "choice", "component" to "ChoicePicker", "options" to listOf(mapOf("label" to "A", "value" to "a")), "value" to mapOf("@path" to "/selected")),
                    mapOf("id" to "date", "component" to "DateTimeInput", "enableDate" to true, "value" to mapOf("@path" to "/date"))),
                "dataModel" to mapOf("selected" to emptyList<String>(), "date" to ""))))!!
            val choice = snapshot.nodes.getValue("choice")
            val date = snapshot.nodes.getValue("date")
            assertNull(controller.runtime.updateProperty(choice.handle, "value", "a", choice.writableTokens.getValue("value")))
            assertNull(controller.runtime.updateProperty(date.handle, "value", listOf("a"), date.writableTokens.getValue("value")))
            val updated = controller.runtime.updateProperty(choice.handle, "value", listOf("a"), choice.writableTokens.getValue("value"))!!
            assertEquals(listOf("a"), updated.nodes.getValue("choice").properties["value"])
            assertSame(choice.handle, updated.nodes.getValue("choice").handle)
            val dated = controller.runtime.updateProperty(date.handle, "value", "2026-12-21", date.writableTokens.getValue("value"))!!
            assertEquals("2026-12-21", dated.nodes.getValue("date").properties["value"])
            controller.reset()
            assertNull(controller.runtime.updateProperty(choice.handle, "value", listOf("a"), choice.writableTokens.getValue("value")))
        } finally { controller.close() }
    }

    @Test fun templateChoiceBindingsStayScopedAndChecksDoNotBlockCorrection() {
        val controller = controller()
        try {
            val first = controller.applyMessage(message("createSurface", mapOf("surfaceId" to "choices", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                "components" to listOf(mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "choice", "path" to "/items")),
                    mapOf("id" to "choice", "component" to "ChoicePicker", "options" to listOf(mapOf("label" to mapOf("@path" to "label"), "value" to "a")),
                        "value" to mapOf("@path" to "selected"), "@checks" to listOf(mapOf("condition" to mapOf("@path" to "valid"), "message" to "Choose one")),
                        "action" to mapOf("event" to mapOf("name" to "choose", "context" to mapOf("selected" to mapOf("@path" to "selected")))))),
                "dataModel" to mapOf("items" to listOf(mapOf("label" to "First", "selected" to emptyList<String>(), "valid" to false),
                    mapOf("label" to "Second", "selected" to emptyList<String>(), "valid" to true))))))!!
            val choice = first.nodes.getValue("choice__0")
            assertTrue(!choice.validation.valid)
            assertEquals("First", A2UIComposeControlValues.options(choice.properties["options"]).single().label)
            assertNull(controller.runtime.dispatchAction(choice.handle))
            val corrected = controller.runtime.updateProperty(choice.handle, "value", listOf("a"), choice.writableTokens.getValue("value"))!!
            assertEquals(listOf("a"), corrected.nodes.getValue("choice__0").properties["value"])
            assertEquals(emptyList<String>(), corrected.nodes.getValue("choice__1").properties["value"])
            assertSame(choice.handle, corrected.nodes.getValue("choice__0").handle)
            controller.applyMessage(message("updateDataModel", mapOf("surfaceId" to "choices", "path" to "/items/0/valid", "value" to true)))
            val valid = controller.state("choice__0")!!.value!!
            val action = controller.runtime.dispatchAction(valid.handle)
            assertNotNull(action)
            assertTrue(action.contains("\"selected\":[\"a\"]"))
        } finally { controller.close() }
    }

    @Test fun modalActivationsAreScopedValidatedUnsubscribedAndReset() {
        val controller = controller()
        try {
            val snapshot = controller.applyMessage(message("createSurface", mapOf("surfaceId" to "modals", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                "components" to listOf(mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "group", "path" to "/items")),
                    mapOf("id" to "group", "component" to "Column", "children" to listOf("trigger", "modal")),
                    mapOf("id" to "trigger", "component" to "Button", "disabled" to mapOf("@path" to "disabled"),
                        "@checks" to listOf(mapOf("condition" to mapOf("@path" to "valid"), "message" to "Blocked"))),
                    mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "content"),
                    mapOf("id" to "content", "component" to "Text", "text" to "Dialog")),
                "dataModel" to mapOf("items" to listOf(mapOf("disabled" to false, "valid" to true), mapOf("disabled" to true, "valid" to true))))))!!
            fun node(componentId: String, scopePath: String) = controller.runtime.snapshot()!!.nodes.values.single {
                it.componentId == componentId && it.scopePath == scopePath
            }
            val first = snapshot.nodes.values.single { it.componentId == "modal" && it.scopePath == "/items/0" }
            val second = snapshot.nodes.values.single { it.componentId == "modal" && it.scopePath == "/items/1" }
            val trigger = snapshot.nodes.values.single { it.componentId == "trigger" && it.scopePath == "/items/0" }
            val secondTrigger = snapshot.nodes.values.single { it.componentId == "trigger" && it.scopePath == "/items/1" }
            val hits = mutableListOf<String>()
            val unsubscribe = controller.observeActivation(first.handle, "trigger") { hits.add("first") }
            controller.observeActivation(second.handle, "trigger") { hits.add("second") }
            assertNull(controller.dispatchAction(trigger.handle))
            assertEquals(listOf("first"), hits)
            controller.dispatchAction(secondTrigger.handle)
            assertEquals(listOf("first"), hits)
            controller.applyMessage(message("updateDataModel", mapOf("surfaceId" to "modals", "path" to "/items/1/disabled", "value" to false)))
            val updatedModal = node("modal", "/items/1")
            assertTrue(updatedModal.handle !== second.handle)
            controller.observeActivation(updatedModal.handle, "trigger") { hits.add("second") }
            controller.dispatchAction(node("trigger", "/items/1").handle)
            assertEquals(listOf("first", "second"), hits)
            controller.applyMessage(message("updateDataModel", mapOf("surfaceId" to "modals", "path" to "/items/0/valid", "value" to false)))
            controller.observeActivation(node("modal", "/items/0").handle, "trigger") { hits.add("invalid") }
            controller.dispatchAction(node("trigger", "/items/0").handle)
            assertEquals(listOf("first", "second"), hits)
            unsubscribe()
            controller.applyMessage(message("updateDataModel", mapOf("surfaceId" to "modals", "path" to "/items/0/valid", "value" to true)))
            controller.dispatchAction(node("trigger", "/items/0").handle)
            assertEquals(listOf("first", "second"), hits)
            controller.reset()
            assertNull(controller.dispatchAction(trigger.handle))
            assertEquals(listOf("first", "second"), hits)
        } finally { controller.close() }
    }

    @Test fun modalTriggerSlotsRespectExistingParentAndWireActionIsPreserved() {
        for (external in listOf(false, true)) {
            val controller = controller()
            try {
                val snapshot = controller.applyMessage(message("createSurface", mapOf("surfaceId" to "modal", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                    "components" to listOf(mapOf("id" to "root", "component" to "Column", "children" to if (external) listOf("trigger", "modal") else listOf("modal")),
                        mapOf("id" to "trigger", "component" to "Button", "action" to mapOf("event" to mapOf("name" to "open"))),
                        mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "content"),
                        mapOf("id" to "content", "component" to "Text", "text" to "Body")))))!!
                val modal = snapshot.nodes.getValue("modal")
                val scope = A2UIComposeComponentScope(controller, modal, com.tencent.kuikly.compose.ui.Modifier, 0L)
                assertEquals(!external, scope.hasChild("trigger"))
                assertTrue(scope.hasChild("content"))
                var activated = 0
                val unsubscribe = controller.observeActivation(modal.handle, "trigger") { activated++ }
                val action = controller.dispatchAction(snapshot.nodes.getValue("trigger").handle)
                assertEquals(1, activated)
                assertNotNull(action)
                assertTrue(action.contains("open"))
                unsubscribe()
                controller.dispatchAction(snapshot.nodes.getValue("trigger").handle)
                assertEquals(1, activated)
                controller.observeActivation(modal.handle, "trigger") { activated++ }
                controller.applyMessage(message("deleteSurface", mapOf("surfaceId" to "modal")))
                assertNull(controller.dispatchAction(snapshot.nodes.getValue("trigger").handle))
                assertEquals(1, activated)
            } finally { controller.close() }
        }
    }

    @Test fun sharedDateAndChoiceRulesMatchComposeAdapters() {
        for (value in listOf("", "2024-02-29", "1900-02-29", "09:07", "2026-12-21T09:07:41.125+08:00", "invalid")) {
            for (date in listOf(false, true)) for (time in listOf(false, true)) {
                assertEquals(com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.pickerValue(value, date, time, "", ""),
                    A2UIComposeDateTimeValues.accept(value, date, time, "", ""))
            }
        }
        val options = A2UIComposeControlValues.options(listOf(mapOf("label" to "A", "value" to "a")))
        for (variant in listOf("mutuallyExclusive", "multipleSelection", "unknown")) {
            assertEquals(com.tencent.kuikly.a2ui.components.A2UIChoiceValues.selection(listOf("a", "a"), "a", variant),
                A2UIComposeControlValues.selection(listOf("a", "a"), "a", variant, options))
        }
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
