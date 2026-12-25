package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class A2UISemanticRuntimeTest {
    private fun runtime(dispatch: (() -> Unit) -> Unit = { it() }, writable: (String, String) -> Map<String, String> = { _, _ -> emptyMap() }): A2UISemanticRuntime =
        A2UISemanticRuntime(A2UICapabilityRegistry.forRenderer(mapOf(OFFICIAL_BASIC_CATALOG_ID to setOf("Text", "Column", "List", "Button", "TextField", "Tabs", "Modal"))), { 0L }, dispatch, writable)

    private fun message(key: String, payload: Map<String, Any?>) = mapOf("version" to "1.0", key to payload)
    private fun node(id: String, type: String = "Text", vararg props: Pair<String, Any?>): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to id, "component" to type).apply { putAll(props) }
    private fun create(runtime: A2UISemanticRuntime, components: List<Map<String, Any?>>, data: Map<String, Any?> = emptyMap()): A2UISemanticSnapshot =
        runtime.applyMessage(message("createSurface", mapOf("surfaceId" to "card", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
            "components" to components, "dataModel" to data, "sendDataModel" to true, "metadata" to mapOf("label" to "test"))))!!
    private fun update(runtime: A2UISemanticRuntime, path: String, value: Any?): A2UISemanticSnapshot =
        runtime.applyMessage(message("updateDataModel", mapOf("surfaceId" to "card", "path" to path, "value" to value)))!!

    @Test fun graphSnapshotChangesAfterComponentsAndRecoversAfterRejectedGraph() {
        val runtime = runtime()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            runtime.onProtocolError = { errors.add(it) }
            create(runtime, listOf(node("root", "Column", "children" to listOf("title")),
                node("title", "Text", "text" to mapOf("@path" to "/name"))), mapOf("name" to "initial"))
            runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(
                node("title", "Text", "text" to mapOf("@path" to "/other"))))))
            val snapshot = runtime.snapshot()!!
            runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(
                node("root", "Column", "children" to listOf("root"))))))
            assertEquals(1, errors.size)
            assertSame(snapshot, runtime.snapshot())
            val updated = update(runtime, "/other", "fresh")
            assertEquals("fresh", updated.nodes.getValue("title").properties["text"])
            assertEquals(mapOf("@path" to "/other"), updated.definitions.getValue("title")["text"])
            runtime.reset()
            val recreated = create(runtime, listOf(node("root", "Text", "text" to "new")))
            assertEquals(setOf("root"), recreated.nodes.keys)
        } finally { runtime.close() }
    }

    @Test fun legacyGlobalCapabilitiesCannotBePassedToSemanticRuntime() {
        val error = assertFailsWith<IllegalArgumentException> { A2UISemanticRuntime(A2UICapabilityRegistry.bundled(), { 0L }) }
        assertTrue(error.message!!.contains("forRenderer"))
    }

    @Test fun inlineCreateProducesSemanticSnapshotWithoutRenderProjection() {
        val runtime = runtime()
        try {
            var notifications = 0
            runtime.onSnapshotChanged = { notifications++ }
            val snapshot = create(runtime, listOf(node("root", "Column", "children" to listOf("title", "button")),
                node("title", "Text", "text" to mapOf("@path" to "/name")), node("button", "Button", "child" to "caption"), node("caption", "Text", "text" to "Buy")), mapOf("name" to "Tea"))
            assertEquals("Tea", snapshot.nodes.getValue("title").properties["text"])
            assertEquals(listOf("caption"), snapshot.nodes.getValue("button").children)
            assertEquals("caption", snapshot.nodes.getValue("button").properties["child"])
            assertEquals("Text", snapshot.nodes.getValue("title").component)
            assertEquals(mapOf("label" to "test"), snapshot.metadata)
            assertTrue(snapshot.sendDataModel)
            assertEquals(1, notifications)
            assertEquals(snapshot.nodes.keys, snapshot.changedNodeIds)
            assertFalse(snapshot.nodes.values.any { "viewName" in it.properties || "parentTag" in it.properties })
        } finally { runtime.close() }
    }

    @Test fun dataChangesTrackExactDependenciesAndKeepOrdinaryIdentity() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "Column", "children" to listOf("a", "b")),
                node("a", "Text", "text" to mapOf("@path" to "/first")), node("b", "Text", "text" to mapOf("@path" to "/second"))), mapOf("first" to "A", "second" to "B"))
            val next = update(runtime, "/first", "new")
            assertEquals(setOf("a"), next.changedNodeIds)
            assertSame(first.nodes.getValue("a").handle, next.nodes.getValue("a").handle)
            assertEquals(first.nodes.getValue("b"), next.nodes.getValue("b"))
            assertEquals("A", first.nodes.getValue("a").properties["text"])
            assertEquals("A", first.dataModel["first"])
        } finally { runtime.close() }
    }

    @Test fun componentReparentAndRemovalInvalidateOldHandles() {
        val runtime = runtime()
        try {
            val initial = create(runtime, listOf(node("root", "Column", "children" to listOf("left", "right")),
                node("left", "Column", "children" to listOf("child")), node("right", "Column"), node("child", "Button", "action" to mapOf("name" to "tap"))))
            val old = initial.nodes.getValue("child").handle
            val moved = runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(
                node("left", "Column", "children" to emptyList<String>()), node("right", "Column", "children" to listOf("child"))))))!!
            assertNotSame(old, moved.nodes.getValue("child").handle)
            assertNull(runtime.dispatchAction(old))
            val removed = runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(node("right", "Column", "children" to emptyList<String>())))))!!
            assertEquals(setOf("child"), removed.removedNodeIds)
        } finally { runtime.close() }
    }

    @Test fun invalidGraphOrDataDoesNotPublishOrChangeActiveFacts() {
        val runtime = runtime()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            runtime.onProtocolError = { errors.add(it) }
            val first = create(runtime, listOf(node("root", "Column", "children" to listOf("a")), node("a")), mapOf("x" to "before"))
            assertSame(first, runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(node("a", "Column", "children" to listOf("root")))))))
            assertSame(first, update(runtime, "/", "badRoot"))
            assertSame(first, runtime.applyMessage(message("updateDataModel", mapOf("surfaceId" to "other", "value" to emptyMap<String, Any?>()))))
            assertEquals(3, errors.size)
            assertEquals("before", runtime.snapshot()!!.dataModel["x"])
        } finally { runtime.close() }
    }

    @Test fun multipleWireCommandsAreRejectedWithoutPublishingPartialState() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "Text", "text" to mapOf("@path" to "/name"))), mapOf("name" to "old"))
            val errors = mutableListOf<Map<String, Any?>>()
            runtime.onProtocolError = { errors.add(it) }
            var publications = 0
            runtime.onSnapshotChanged = { publications++ }
            val next = runtime.applyMessage(mapOf("version" to "1.0",
                "updateComponents" to mapOf("surfaceId" to "card", "components" to listOf(node("root", "Text", "text" to "not committed"))),
                "updateDataModel" to mapOf("surfaceId" to "card", "value" to "bad root")))!!
            assertSame(first, next)
            assertEquals("old", next.nodes.getValue("root").properties["text"])
            assertEquals(1, errors.size)
            assertEquals(0, publications)
            val after = runtime.updateDataModelValue("/name", "new")!!
            assertEquals("new", after.nodes.getValue("root").properties["text"])
            assertEquals("new", after.dataModel["name"])
        } finally { runtime.close() }
    }

    @Test fun failedPropertyEvaluationDoesNotReplaceWriterOrDependencyGraph() {
        val runtime = runtime(writable = { _, _ -> mapOf("value" to "string") })
        try {
            val first = create(runtime, listOf(node("root", "TextField", "value" to mapOf("@path" to "/name"))), mapOf("name" to "old"))
            val node = first.nodes.getValue("root")
            assertSame(first, runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(
                node("root", "TextField", "value" to mapOf("@path" to "/bad~2")))))))
            val edited = runtime.updateProperty(node.handle, "value", "new", node.writableTokens.getValue("value"))!!
            assertEquals("new", edited.nodes.getValue("root").properties["value"])
            assertSame(node.handle, edited.nodes.getValue("root").handle)
        } finally { runtime.close() }
    }

    @Test fun createThemeRemainsUnsupportedAndHostThemeStillWorks() {
        val runtime = runtime()
        try {
            assertNull(runtime.applyMessage(message("createSurface", mapOf("surfaceId" to "card", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                "theme" to mapOf("shape" to mapOf("card_padding" to 24)), "components" to listOf(node("root"))))))
            assertEquals("", runtime.surfaceId)
            create(runtime, listOf(node("root")))
            runtime.setTheme("{\"shape\":{\"card_padding\":24}}")
            assertEquals(24f, runtime.theme.shape("card_padding"))
        } finally { runtime.close() }
    }

    @Test fun rejectedCreateLeavesRuntimeAvailableForValidCreate() {
        val runtime = runtime()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            runtime.onProtocolError = { errors.add(it) }
            assertNull(runtime.applyMessage(message("createSurface", mapOf("surfaceId" to "card", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                "components" to listOf(node("root", "Missing"))))))
            assertEquals("", runtime.surfaceId)
            assertEquals(1, errors.size)
            assertNotNull(create(runtime, listOf(node("root"))))
        } finally { runtime.close() }
    }

    @Test fun strictRejectedAndMissingValueMessagesDoNotPublish() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root")))
            assertSame(first, runtime.applyMessage(message("updateDataModel", mapOf("surfaceId" to "card", "value" to mapOf("@unknown" to 1)))))
            assertSame(first, runtime.applyMessage(message("updateDataModel", mapOf("surfaceId" to "card", "path" to "/x"))))
            assertSame(first, runtime.applyMessage(mapOf("version" to "1.0", "unknown" to emptyMap<String, Any?>())))
        } finally { runtime.close() }
    }

    @Test fun deepSnapshotsAreDetachedFromInputAndSubsequentWrites() {
        val runtime = runtime()
        try {
            val nested = mutableMapOf<String, Any?>("name" to "old")
            val literal = mutableMapOf<String, Any?>("payload" to mutableListOf("first"))
            val first = create(runtime, listOf(node("root", "Text", "details" to literal)), mapOf("nested" to nested, "@@literal" to "yes"))
            nested["name"] = "external"
            literal["payload"] = listOf("changed")
            update(runtime, "/nested/name", "new")
            assertEquals("old", (first.dataModel["nested"] as Map<*, *>)["name"])
            assertEquals("yes", first.dataModel["@literal"])
            assertEquals(listOf("first"), (first.nodes.getValue("root").properties["details"] as Map<*, *>)["payload"])
        } finally { runtime.close() }
    }

    @Test fun templatesKeepIndexHolesAndRegenerateChangedWireItems() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "List", "children" to mapOf("componentId" to "row", "path" to "/items")),
                node("row", "Text", "text" to mapOf("@path" to "name"))), mapOf("items" to listOf(mapOf("name" to "A"), null, mapOf("name" to "C"))))
            assertEquals(listOf("row__0", "row__2"), first.nodes.getValue("root").children)
            assertEquals("/items/2", first.nodes.getValue("row__2").scopePath)
            val next = update(runtime, "/items/0/name", "new")
            assertNotSame(first.nodes.getValue("row__0").handle, next.nodes.getValue("row__0").handle)
            assertSame(first.nodes.getValue("row__2").handle, next.nodes.getValue("row__2").handle)
            val shortened = update(runtime, "/items", listOf(mapOf("name" to "new")))
            assertEquals(setOf("row__2"), shortened.removedNodeIds)
        } finally { runtime.close() }
    }

    @Test fun nestedTemplatesUseRelativeScopeAndInnermostIndex() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "Column", "children" to mapOf("componentId" to "group", "path" to "/groups")),
                node("group", "Column", "children" to mapOf("componentId" to "row", "path" to "items")),
                node("row", "Text", "text" to mapOf("@path" to "name"), "ordinal" to mapOf("@call" to "@index", "args" to emptyMap<String, Any?>()))),
                mapOf("groups" to listOf(mapOf("items" to listOf(mapOf("name" to "A"), mapOf("name" to "B"))))))
            val row = first.nodes.getValue("row__0_1")
            assertEquals("B", row.properties["text"])
            assertEquals("/groups/0/items/1", row.scopePath)
            assertEquals(1, row.templateIndex)
            assertEquals("1", row.properties["ordinal"])
        } finally { runtime.close() }
    }

    @Test fun missingTemplateDefinitionsRemainUninstantiatedUntilComplete() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "List", "children" to mapOf("componentId" to "row", "path" to "/items"))), mapOf("items" to listOf(mapOf("name" to "A"))))
            assertEquals(setOf("root"), first.nodes.keys)
            val next = runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(node("row", "Text", "text" to mapOf("@path" to "name"))))))!!
            assertEquals("A", next.nodes.getValue("row__0").properties["text"])
        } finally { runtime.close() }
    }

    @Test fun bindingWritesKeepTemplateIdentityButWireReplacementDoesNot() {
        val runtime = runtime(writable = { _, type -> if (type == "TextField") mapOf("value" to "string") else emptyMap() })
        try {
            val first = create(runtime, listOf(node("root", "List", "children" to mapOf("componentId" to "input", "path" to "/items")),
                node("input", "TextField", "value" to mapOf("@path" to "name"))), mapOf("items" to listOf(mapOf("name" to "old"))))
            val node = first.nodes.getValue("input__0")
            val edited = runtime.updateProperty(node.handle, "value", "typed", node.writableTokens.getValue("value"))!!
            assertSame(node.handle, edited.nodes.getValue("input__0").handle)
            assertEquals("typed", edited.nodes.getValue("input__0").properties["value"])
            assertNull(runtime.updateProperty(node.handle, "value", "typed", node.writableTokens.getValue("value")))
            assertSame(edited, runtime.snapshot())
            assertNull(runtime.updateProperty(node.handle, "value", 2, node.writableTokens.getValue("value")))
            val replaced = update(runtime, "/items", listOf(mapOf("name" to "server")))
            assertNotSame(node.handle, replaced.nodes.getValue("input__0").handle)
            assertNull(runtime.updateProperty(node.handle, "value", "late", node.writableTokens.getValue("value")))
        } finally { runtime.close() }
    }

    @Test fun changedBindingsInvalidateWriterTokenWithoutChangingOrdinaryHandle() {
        val runtime = runtime(writable = { _, _ -> mapOf("value" to "string") })
        try {
            val first = create(runtime, listOf(node("root", "TextField", "value" to mapOf("@path" to "/a"))), mapOf("a" to "A", "b" to "B"))
            val old = first.nodes.getValue("root")
            val next = runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(node("root", "TextField", "value" to mapOf("@path" to "/b"))))))!!
            assertSame(old.handle, next.nodes.getValue("root").handle)
            assertNull(runtime.updateProperty(old.handle, "value", "late", old.writableTokens.getValue("value")))
            assertEquals("A", next.dataModel["a"])
        } finally { runtime.close() }
    }

    @Test fun checksAccessibilityAndActionsUseCurrentScopedData() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "List", "children" to mapOf("componentId" to "button", "path" to "/items")),
                node("button", "Button", "@accessibility" to mapOf("label" to mapOf("@path" to "name")),
                    "@checks" to listOf(mapOf("condition" to mapOf("@path" to "valid"), "message" to "Blocked")),
                    "action" to mapOf("event" to mapOf("name" to "buy", "context" to mapOf("name" to mapOf("@path" to "name"), "index" to mapOf("@call" to "@index", "args" to emptyMap<String, Any?>())))))),
                mapOf("items" to listOf(mapOf("name" to "Tea", "valid" to true))))
            val button = first.nodes.getValue("button__0")
            assertEquals("Tea", button.accessibility["label"])
            runtime.updateDataModelValue("/items/0/name", "Coffee")
            val action = SimpleJsonParser.parse(runtime.dispatchAction(button.handle)!!)!!["action"] as Map<*, *>
            assertEquals("button", action["sourceComponentId"])
            assertEquals("Coffee", (action["context"] as Map<*, *>)["name"])
            assertEquals("1970-01-01T00:00:00.000Z", action["timestamp"])
            val invalid = runtime.updateDataModelValue("/items/0/valid", false)!!.nodes.getValue("button__0")
            assertEquals(listOf("Blocked"), invalid.validation.messages)
            assertNull(runtime.dispatchAction(button.handle))
        } finally { runtime.close() }
    }

    @Test fun runtimeHandlesCannotBeUsedAcrossSessionsOrAfterRecreate() {
        val first = runtime()
        val second = runtime()
        try {
            val a = create(first, listOf(node("root", "Button", "action" to mapOf("name" to "tap"))))
            create(second, listOf(node("root", "Button", "action" to mapOf("name" to "tap"))))
            assertNull(second.dispatchAction(a.nodes.getValue("root").handle))
            assertNull(first.applyMessage(message("deleteSurface", mapOf("surfaceId" to "card"))))
            val next = create(first, listOf(node("root", "Button", "action" to mapOf("name" to "tap"))))
            assertNotSame(a.nodes.getValue("root").handle, next.nodes.getValue("root").handle)
            assertNull(first.dispatchAction(a.nodes.getValue("root").handle))
            assertNotNull(second.snapshot())
        } finally { first.close(); second.close() }
    }

    @Test fun themePatchPublishesWithoutRecreatingNodesAndCloseIsTerminal() {
        val runtime = runtime()
        val first = create(runtime, listOf(node("root")))
        val patched = runtime.setTheme("{\"shape\":{\"small\":7}}")!!
        assertTrue(patched.themeRevision > first.themeRevision)
        assertSame(first.nodes.getValue("root").handle, patched.nodes.getValue("root").handle)
        assertSame(patched, runtime.setTheme("{\"shape\":{\"small\":7}}"))
        assertTrue(runtime.clearTheme()!!.themeOverrides.isEmpty())
        runtime.close()
        runtime.close()
        assertNull(runtime.snapshot())
        assertFailsWith<IllegalStateException> { create(runtime, listOf(node("root"))) }
    }

    @Test fun localFunctionActionsExecuteViaSharedEvaluatorWithoutUpstreamEvent() {
        val runtime = runtime()
        try {
            runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("record", A2UIFunctionReturnType.VOID, A2UIFunctionInvokeMode.SYNC, OFFICIAL_BASIC_CATALOG_ID))
            val calls = mutableListOf<String>()
            runtime.customFunctionInvoker = { name, args, _ -> calls.add("$name:$args"); null }
            val snapshot = create(runtime, listOf(node("root", "Button", "action" to mapOf("functionCall" to mapOf("@call" to "record", "args" to mapOf("value" to mapOf("@path" to "/name")))))), mapOf("name" to "Tea"))
            assertNull(runtime.dispatchAction(snapshot.nodes.getValue("root").handle))
            assertEquals(1, calls.size)
            assertTrue(calls.single().contains("Tea"))
        } finally { runtime.close() }
    }

    @Test fun asyncAgentExpressionPublishesOnHostContextAndLateResponseIsIgnored() {
        val tasks = mutableListOf<() -> Unit>()
        val runtime = runtime(dispatch = { tasks.add(it) })
        try {
            runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("remote", A2UIFunctionReturnType.STRING,
                A2UIFunctionInvokeMode.SYNC, OFFICIAL_BASIC_CATALOG_ID, hasLocalImplementation = false))
            val wire = mutableListOf<String>()
            runtime.emitWireMessage = { wire.add(it) }
            val first = create(runtime, listOf(node("root", "Text", "text" to mapOf("@call" to "remote", "args" to emptyMap<String, Any?>()))))
            val call = SimpleJsonParser.parse(wire.first())!!["callAgentFunction"] as Map<*, *>
            runtime.applyMessage(message("agentFunctionResponse", mapOf("functionCallId" to call["functionCallId"], "value" to "ready")))
            assertEquals(first, runtime.snapshot())
            assertTrue(tasks.isNotEmpty())
            tasks.removeAt(0).invoke()
            assertEquals("ready", runtime.snapshot()!!.nodes.getValue("root").properties["text"])
            val second = runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(node("root", "Text", "text" to mapOf("@call" to "remote", "args" to mapOf("v" to 2)))))))!!
            assertTrue(second.revision > first.revision)
            val pending = SimpleJsonParser.parse(wire.last())!!["callAgentFunction"] as Map<*, *>
            runtime.applyMessage(message("agentFunctionResponse", mapOf("functionCallId" to pending["functionCallId"], "value" to "late")))
            runtime.applyMessage(message("deleteSurface", mapOf("surfaceId" to "card")))
            val recreated = create(runtime, listOf(node("root", "Text", "text" to "new lifecycle")))
            while (tasks.isNotEmpty()) tasks.removeAt(0).invoke()
            assertSame(recreated, runtime.snapshot())
            assertEquals("new lifecycle", runtime.snapshot()!!.nodes.getValue("root").properties["text"])
        } finally { runtime.close() }
    }

    @Test fun synchronousFunctionCompletionPublishesOneCompleteDelta() {
        val runtime = runtime()
        try {
            runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("remote", A2UIFunctionReturnType.STRING,
                A2UIFunctionInvokeMode.SYNC, OFFICIAL_BASIC_CATALOG_ID, hasLocalImplementation = false))
            val published = mutableListOf<A2UISemanticSnapshot?>()
            runtime.onSnapshotChanged = { published.add(it) }
            val snapshot = create(runtime, listOf(node("root", "Column", "children" to listOf("literal", "remote")),
                node("literal", "Text", "text" to "constant"), node("remote", "Text", "text" to mapOf("@call" to "remote", "args" to emptyMap<String, Any?>()))))
            assertEquals(1, published.size)
            assertEquals(snapshot.nodes.keys, snapshot.changedNodeIds)
            assertSame(snapshot, published.single())
        } finally { runtime.close() }
    }

    @Test fun templateDefinitionAndAbsoluteInputChangesRenewInstances() {
        val runtime = runtime()
        try {
            val first = create(runtime, listOf(node("root", "List", "children" to mapOf("componentId" to "row", "path" to "/items")),
                node("row", "Text", "text" to mapOf("@path" to "/shared"))), mapOf("items" to listOf(mapOf("name" to "A")), "shared" to "before"))
            val changed = update(runtime, "/shared", "after")
            assertNotSame(first.nodes.getValue("row__0").handle, changed.nodes.getValue("row__0").handle)
            assertEquals("after", changed.nodes.getValue("row__0").properties["text"])
            val patched = runtime.applyMessage(message("updateComponents", mapOf("surfaceId" to "card", "components" to listOf(node("row", "Text", "text" to "literal")))))!!
            assertNotSame(changed.nodes.getValue("row__0").handle, patched.nodes.getValue("row__0").handle)
        } finally { runtime.close() }
    }

    @Test fun tabsModalAndSharedTriggerRetainProtocolReferencesWithoutAuxiliaryNodes() {
        val runtime = runtime()
        try {
            val snapshot = create(runtime, listOf(node("root", "Column", "children" to listOf("trigger", "modal", "tabs")),
                node("trigger", "Button"), node("modal", "Modal", "trigger" to "trigger", "content" to "content"), node("content"),
                node("tabs", "Tabs", "tabs" to listOf(mapOf("title" to mapOf("@path" to "/title"), "child" to "tabBody"))), node("tabBody")), mapOf("title" to "One"))
            assertEquals("root", snapshot.nodes.getValue("trigger").parentId)
            assertEquals(listOf("content"), snapshot.nodes.getValue("modal").children)
            assertEquals("trigger", snapshot.nodes.getValue("modal").properties["trigger"])
            assertEquals(listOf("tabBody"), snapshot.nodes.getValue("tabs").children)
            val tab = (snapshot.nodes.getValue("tabs").properties["tabs"] as List<*>).single() as Map<*, *>
            assertEquals("One", tab["title"])
            assertEquals(setOf("root", "trigger", "modal", "content", "tabs", "tabBody"), snapshot.nodes.keys)
        } finally { runtime.close() }
    }

    @Test fun templateIdentityCollisionRejectsWithoutPublishingPartialTree() {
        val runtime = runtime()
        try {
            val snapshot = create(runtime, listOf(node("root", "Column", "children" to listOf("list", "row__0")),
                node("list", "List", "children" to mapOf("componentId" to "row", "path" to "/items")), node("row"), node("row__0")))
            val errors = mutableListOf<Map<String, Any?>>()
            runtime.onProtocolError = { errors.add(it) }
            assertSame(snapshot, update(runtime, "/items", listOf(mapOf("name" to "A"))))
            assertTrue(errors.single()["message"].toString().contains("identity collision"))
            assertFalse("items" in runtime.snapshot()!!.dataModel)
        } finally { runtime.close() }
    }

    @Test fun incomingRendererRpcUsesSharedFunctionDispatcherAndCallerPermissions() {
        val runtime = runtime()
        try {
            runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("echo", A2UIFunctionReturnType.STRING,
                A2UIFunctionInvokeMode.SYNC, OFFICIAL_BASIC_CATALOG_ID, allowedCallers = "rendererOrAgent"))
            runtime.customFunctionInvoker = { _, args, _ -> SimpleJsonParser.parse(args)?.get("value") }
            create(runtime, listOf(node("root")))
            val wire = mutableListOf<String>()
            runtime.emitWireMessage = { wire.add(it) }
            runtime.applyMessage(message("callRendererFunction", mapOf("surfaceId" to "card", "functionCallId" to "rpc-one",
                "callFunction" to mapOf("@call" to "echo", "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "args" to mapOf("value" to "hello")))))
            val response = SimpleJsonParser.parse(wire.single())!!["rendererFunctionResponse"] as Map<*, *>
            assertEquals("rpc-one", response["functionCallId"])
            assertEquals("hello", response["value"])
            runtime.applyMessage(message("callRendererFunction", mapOf("surfaceId" to "card", "functionCallId" to "rpc-denied",
                "callFunction" to mapOf("@call" to "formatString", "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "args" to mapOf("value" to "hello")))))
            val denied = SimpleJsonParser.parse(wire.last())!!["rendererFunctionResponse"] as Map<*, *>
            assertNotNull(denied["error"])
        } finally { runtime.close() }
    }
}
