package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.*
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.golden.A2UIMessageSnapshot
import com.tencent.kuikly.a2ui.parser.A2UIEnvelopeStream
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.*
import com.tencent.kuikly.a2ui.rpc.*
import kotlin.test.*

class A2UIAdapterConvergenceTest {
    private class PairRun(writable: (String, String) -> Map<String, String> = { _, _ -> emptyMap() }) {
        var time = 100L
        val legacy = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply { strictV10 = true; actionClock = { time } }
        val semanticCatalogs = A2UICapabilityRegistry.forRenderer(mapOf(OFFICIAL_BASIC_CATALOG_ID to setOf("Column", "Text", "Button", "TextField", "List", "Tabs", "Modal")))
        val semantic = A2UISemanticRuntime(semanticCatalogs, { time }, writableProperties = writable)
        val oldErrors = mutableListOf<Map<String, Any?>>()
        val newErrors = mutableListOf<Map<String, Any?>>()
        val oldWire = mutableListOf<String>()
        val newWire = mutableListOf<String>()
        val oldMessages = mutableListOf<A2UIMessage>()
        init {
            legacy.onProtocolError = { oldErrors.add(it) }; semantic.onProtocolError = { newErrors.add(it) }
            legacy.emitWireMessage = { oldWire.add(it) }; semantic.emitWireMessage = { newWire.add(it) }
        }
        fun apply(command: Map<String, Any?>): List<A2UIMessage> {
            val messages = legacy.convertMessage(command)
            oldMessages.addAll(messages)
            semantic.applyMessage(command)
            assertEquals(legacy.protocolFacts(), semantic.protocolFacts(), "Complete protocol facts must agree")
            return messages
        }
        fun close() { legacy.reset(); semantic.close() }
    }
    private fun command(kind: String, payload: Map<String, Any?>) = mapOf("version" to "1.0", kind to payload)
    private fun path(value: String) = mapOf("@path" to value)
    private val nodes = listOf(
        mapOf("id" to "root", "component" to "Column", "children" to listOf("text", "button")),
        mapOf("id" to "text", "component" to "Text", "text" to path("/name")),
        mapOf("id" to "button", "component" to "Button", "child" to "caption", "action" to mapOf("event" to mapOf("name" to "tap", "context" to mapOf("name" to path("/name"))))),
        mapOf("id" to "caption", "component" to "Text", "text" to "Tap"))
    private fun create(components: List<Map<String, Any?>> = nodes, data: Map<String, Any?> = mapOf("name" to "initial")) = command("createSurface", mapOf(
        "surfaceId" to "s", "catalogId" to OFFICIAL_BASIC_CATALOG_ID, "sendDataModel" to true,
        "metadata" to mapOf("trace" to listOf("same-source", 1)), "dataModel" to data, "components" to components))
    private fun update(pointer: String, value: Any?) = command("updateDataModel", mapOf("surfaceId" to "s", "path" to pointer, "value" to value))
    private fun parsed(value: String) = assertNotNull(SimpleJsonParser.parse(value))

    @Test fun fullFactsEvaluationActionErrorsAndEndStateAgreeOnIndependentRawInput() {
        val run = PairRun()
        try {
            val messages = run.apply(create())
            assertEquals(A2UIMessageType.CREATE_SURFACE, messages.first().type)
            val text = messages.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "initial" }
            val button = messages.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag in run.legacy.getActionTags() }
            val changed = run.apply(update("/name", "latest"))
            assertEquals("latest", changed.last { it.tag == text.tag }.props?.get("text"))
            assertEquals("latest", run.semantic.snapshot()!!.nodes.getValue("text").properties["text"])
            val oldAction = parsed(run.legacy.getDispatchActionForTag(button.tag)!!)
            assertEquals(oldAction, parsed(run.semantic.dispatchAction(run.semantic.snapshot()!!.nodes.getValue("button").handle)!!))
            assertTrue(run.oldWire.isEmpty())
            assertEquals(listOf(oldAction), run.newWire.map(::parsed))
            run.newWire.clear()
            val before = run.legacy.protocolFacts()
            val prior = run.semantic.snapshot()
            assertTrue(run.apply(update("/bad~2", 1)).isEmpty())
            assertEquals(before, run.legacy.protocolFacts()); assertSame(prior, run.semantic.snapshot())
            assertEquals(run.oldErrors, run.newErrors); assertEquals(run.oldWire, run.newWire)
            run.apply(command("deleteSurface", mapOf("surfaceId" to "s")))
            assertTrue(run.legacy.protocolFacts().ended); assertNull(run.semantic.snapshot())
            assertEquals(A2UIMessageType.DESTROY_SURFACE, run.oldMessages.last().type)
            run.apply(create())
            assertFalse(run.legacy.protocolFacts().ended)
        } finally { run.close() }
    }

    @Test fun wholeAndSeventeenCharacterStreamsPreserveEveryLegacyMessageAndSemanticField() {
        val whole = PairRun(); val chunked = PairRun()
        try {
            val commands = listOf(create(), update("/name", "escaped \" { value }"), update("/items", listOf(1, 2)),
                update("/bad~2", "reject"), command("deleteSurface", mapOf("surfaceId" to "s")), create())
            commands.forEach(whole::apply)
            val errors = mutableListOf<Any>()
            val stream = A2UIEnvelopeStream({ chunked.apply(it) }, { errors.add(it) })
            commands.joinToString("") { A2UIJsonValue.buildJsonString(it) }.chunked(17).forEach(stream::feed)
            stream.finish()
            assertTrue(errors.isEmpty())
            assertEquals(A2UIMessageSnapshot.render(whole.oldMessages), A2UIMessageSnapshot.render(chunked.oldMessages))
            assertEquals(whole.legacy.protocolFacts(), chunked.legacy.protocolFacts())
            assertEquals(whole.oldErrors, chunked.oldErrors); assertEquals(whole.newErrors, chunked.newErrors)
            assertEquals(whole.oldWire, chunked.oldWire); assertEquals(whole.newWire, chunked.newWire)
            val expected = whole.semantic.snapshot()!!; val actual = chunked.semantic.snapshot()!!
            val aligned = actual.copy(nodes = actual.nodes.mapValues { (id, node) -> node.copy(handle = expected.nodes.getValue(id).handle) })
            assertEquals(expected, aligned)
            stream.close()
        } finally { whole.close(); chunked.close() }
    }

    @Test fun failedCreateRollsBackAllocatedTagsFactsBindingsAndOutputs() {
        val run = PairRun()
        try {
            val bad = create(listOf(mapOf("id" to "root", "component" to "Text", "text" to path("/bad~2"))))
            assertTrue(run.apply(bad).isEmpty())
            assertTrue(run.legacy.protocolFacts().ended)
            assertNull(run.semantic.snapshot())
            assertEquals(0, run.legacy.protocolFacts().pendingRpc)
            val failure: Map<String, Any?> = mapOf("code" to "VALIDATION_FAILED", "message" to "Invalid JSON Pointer escape in 'bad~2'")
            assertEquals(listOf(failure + ("surfaceId" to "s")), run.oldErrors)
            assertEquals(listOf(failure), run.newErrors)
            assertEquals(listOf(mapOf("version" to "1.0", "error" to failure + ("surfaceId" to "s"))), run.oldWire.map(::parsed))
            assertEquals(listOf(mapOf("version" to "1.0", "error" to failure)), run.newWire.map(::parsed))
            val recovered = run.apply(create())
            val clean = PairRun()
            try {
                val expected = clean.apply(create())
                assertEquals(A2UIMessageSnapshot.render(expected), A2UIMessageSnapshot.render(recovered))
            } finally { clean.close() }
        } finally { run.close() }
    }

    @Test fun failedComponentPlanPreservesOldActionSubscriptionsAndFullDefinitionGraph() {
        val run = PairRun()
        try {
            val messages = run.apply(create())
            val old = run.legacy.protocolFacts(); val semantic = run.semantic.snapshot()
            val button = messages.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag in run.legacy.getActionTags() }
            val action = run.legacy.getDispatchActionForTag(button.tag)
            val invalid = nodes.map { if (it["id"] == "text") it + ("text" to path("/bad~2")) else it }
            assertTrue(run.apply(command("updateComponents", mapOf("surfaceId" to "s", "components" to invalid))).isEmpty())
            assertEquals(old, run.legacy.protocolFacts()); assertSame(semantic, run.semantic.snapshot())
            assertEquals(action, run.legacy.getDispatchActionForTag(button.tag))
            run.apply(update("/name", "still-live"))
            assertEquals("still-live", run.semantic.snapshot()!!.nodes.getValue("text").properties["text"])
            assertTrue(run.legacy.getDispatchActionForTag(button.tag)!!.contains("still-live"))
        } finally { run.close() }
    }

    @Test fun templateAppendReplacementRemovalAndNestedValidationRemainLiveAcrossFailure() {
        val run = PairRun()
        try {
            val templates = listOf(mapOf("id" to "root", "component" to "Column", "children" to mapOf("path" to "/items", "componentId" to "row")),
                mapOf("id" to "row", "component" to "Text", "text" to path("name")))
            val messages = run.apply(create(templates, mapOf("items" to listOf(mapOf("name" to "one")))))
            val firstTag = messages.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "one" }.tag
            val firstHandle = run.semantic.snapshot()!!.nodes.getValue("row__0").handle
            val appended = run.apply(update("/items", listOf(mapOf("name" to "one"), mapOf("name" to "two"))))
            assertFalse(appended.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == firstTag })
            assertSame(firstHandle, run.semantic.snapshot()!!.nodes.getValue("row__0").handle)
            run.apply(update("/bad~2", "bad"))
            val replaced = run.apply(update("/items", listOf(mapOf("name" to "replacement"))))
            assertTrue(replaced.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == firstTag })
            assertNotSame(firstHandle, run.semantic.snapshot()!!.nodes.getValue("row__0").handle)
            run.apply(update("/items", emptyList<Any>()))
            assertFalse(run.semantic.snapshot()!!.nodes.containsKey("row__0"))
            run.apply(command("deleteSurface", mapOf("surfaceId" to "s")))
            assertTrue(run.legacy.protocolFacts().graph.definitions.isEmpty())
        } finally { run.close() }
    }

    @Test fun validationSharesRuleCalculationButRetainsFirstVsAllPresentationPolicies() {
        val registry = A2UICapabilityRegistry.bundled()
        val engine = A2UIValueEngine(A2UIProtocolDecoder(getSurfaceId = { "s" }), registry)
        val context = A2UIEvaluationContext(mapOf("name" to ""), catalogId = OFFICIAL_BASIC_CATALOG_ID, surfaceId = "s")
        val rules = listOf(mapOf("condition" to mapOf("@call" to "required", "args" to mapOf("value" to path("/name"))), "message" to "name required"),
            mapOf("condition" to false, "message" to "second"))
        var oldCalls = 0; var newCalls = 0
        val old = A2UIValidationEngine.evaluate(rules, true, { it["message"] as String }) { condition, fallback -> oldCalls++; engine.checkResult(condition, context, fallback) }
        val current = A2UIValidationEngine.evaluate(rules, false, { it["message"] as String }) { condition, fallback -> newCalls++; engine.checkResult(condition, context, fallback) }
        assertEquals(old.legacy(), current.legacy()); assertEquals(1, oldCalls); assertEquals(2, newCalls)
        assertEquals(listOf("name required", "second"), current.semantic().messages)
        assertFalse(current.semantic().valid)
        var fallbackCalls = 0
        val fallback = { fallbackCalls++; "fallback" }
        assertTrue(engine.checkResult(true, context, fallback).isValid)
        assertEquals(0, fallbackCalls)
        val resultContext = context.copy(data = mapOf("check" to mapOf("valid" to false, "message" to "result message")))
        assertEquals("result message", engine.checkResult(path("/check"), resultContext, fallback).errorMessage)
        assertEquals(0, fallbackCalls)
        assertEquals("fallback", engine.checkResult(false, context, fallback).errorMessage)
        assertEquals(1, fallbackCalls)
        val diagnostics = mutableListOf<String>()
        assertFalse(engine.checkResult(mapOf("@call" to "@index"), context, fallback, diagnostics).isValid)
        assertEquals(1, diagnostics.size)
    }

    @Test fun incomingRpcTimeoutAndCancellationEmitEqualCompleteWireResponsesAndEndState() {
        val run = PairRun()
        try {
            val catalog = "convergence.rpc"
            registerRpcTestCapabilities(run.legacy.catalogs, catalog); registerRpcTestCapabilities(run.semanticCatalogs, catalog)
            val a = mutableListOf<A2UIRpcRequest>(); val b = mutableListOf<A2UIRpcRequest>()
            run.legacy.onIncomingAgentCall = { a.add(it) }; run.semantic.onIncomingAgentCall = { b.add(it) }
            run.legacy.preferHostRpcHandler = true; run.semantic.preferHostRpcHandler = true
            run.apply(command("createSurface", mapOf("surfaceId" to "s", "catalogId" to catalog)))
            fun request(id: String) = command("callRendererFunction", mapOf("surfaceId" to "s", "functionCallId" to id,
                "callFunction" to mapOf("@call" to "hostFunction", "catalogId" to catalog, "args" to emptyMap<String, Any?>())))
            run.apply(request("timeout")); assertEquals(a, b); assertEquals(1, a.size)
            run.time += 30_001
            assertEquals(1, run.legacy.expireRpcRequests()); assertEquals(1, run.semantic.expireRpcRequests())
            assertEquals(run.oldWire.map(::parsed), run.newWire.map(::parsed))
            assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
            run.legacy.respondToAgent("s", "timeout", "late"); run.semantic.respondToAgent("s", "timeout", "late")
            run.apply(request("cancel")); run.apply(command("deleteSurface", mapOf("surfaceId" to "s")))
            assertEquals(run.oldWire.map(::parsed), run.newWire.map(::parsed))
            assertEquals(0, run.legacy.protocolFacts().pendingRpc)
            run.legacy.respondToAgent("s", "cancel", "late"); run.semantic.respondToAgent("s", "cancel", "late")
            assertEquals(run.oldWire.map(::parsed), run.newWire.map(::parsed))
        } finally { run.close() }
    }

    @Test fun outboundRpcTimeoutHasEqualCallbackPayloadDespiteIndependentCorrelationIds() {
        val run = PairRun()
        try {
            val catalog = "convergence.rpc"
            registerRpcTestCapabilities(run.legacy.catalogs, catalog); registerRpcTestCapabilities(run.semanticCatalogs, catalog)
            run.apply(command("createSurface", mapOf("surfaceId" to "s", "catalogId" to catalog)))
            val a = mutableListOf<A2UIRpcResponse>(); val b = mutableListOf<A2UIRpcResponse>()
            val oldId = run.legacy.invokeAgentFunction("s", "remote", emptyMap(), 10, { a.add(it) }, catalog)
            val newId = run.semantic.invokeAgentFunction("remote", emptyMap(), catalog, 10) { b.add(it) }
            assertNotEquals(oldId, newId)
            run.time += 11; run.legacy.expireRpcRequests(); run.semantic.expireRpcRequests()
            assertEquals(a.single(), b.single().copy(requestId = oldId))
            assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
        } finally { run.close() }
    }

    @Test fun asyncExpressionResultsAdvanceBothAdaptersAndDeletionDiscardsLateResponse() {
        val run = PairRun()
        try {
            val catalog = "convergence.rpc"
            registerRpcTestCapabilities(run.legacy.catalogs, catalog); registerRpcTestCapabilities(run.semanticCatalogs, catalog)
            val remote = listOf(mapOf("id" to "root", "component" to "Text", "text" to mapOf("@call" to "remote", "catalogId" to catalog,
                "args" to mapOf("name" to path("/name")))))
            run.apply(create(remote))
            val oldRequest = parsed(run.oldWire.single()).getValue("callAgentFunction") as Map<*, *>
            val newRequest = parsed(run.newWire.single()).getValue("callAgentFunction") as Map<*, *>
            val oldId = oldRequest["functionCallId"] as String; val newId = newRequest["functionCallId"] as String
            assertEquals(oldRequest, newRequest + ("functionCallId" to oldId))
            val refresh = mutableListOf<A2UIMessage>(); run.legacy.onAsyncMessages = { refresh.addAll(it) }
            refresh.addAll(run.legacy.convertMessage(command("agentFunctionResponse", mapOf("functionCallId" to oldId, "value" to "fresh-result"))))
            run.semantic.applyMessage(command("agentFunctionResponse", mapOf("functionCallId" to newId, "value" to "fresh-result")))
            assertEquals("fresh-result", refresh.last { it.type == A2UIMessageType.UPDATE_COMPONENT }.props?.get("text"))
            assertEquals("fresh-result", run.semantic.snapshot()!!.nodes.getValue("root").properties["text"])
            assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
            run.apply(update("/name", "new-input"))
            val latestOld = (parsed(run.oldWire.last())["callAgentFunction"] as Map<*, *>)["functionCallId"] as String
            val latestNew = (parsed(run.newWire.last())["callAgentFunction"] as Map<*, *>)["functionCallId"] as String
            run.apply(command("deleteSurface", mapOf("surfaceId" to "s")))
            refresh.clear()
            run.legacy.convertMessage(command("agentFunctionResponse", mapOf("functionCallId" to latestOld, "value" to "stale")))
            run.semantic.applyMessage(command("agentFunctionResponse", mapOf("functionCallId" to latestNew, "value" to "stale")))
            assertTrue(refresh.isEmpty()); assertNull(run.semantic.snapshot())
            assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
        } finally { run.close() }
    }

    @Test fun ordinaryMessagesExpireRpcAndRecreationStartsFreshRemoteExpressions() {
        val run = PairRun()
        try {
            val catalog = "convergence.rpc"
            registerRpcTestCapabilities(run.legacy.catalogs, catalog); registerRpcTestCapabilities(run.semanticCatalogs, catalog)
            val remote = listOf(mapOf("id" to "root", "component" to "Text", "text" to mapOf("@call" to "remote", "catalogId" to catalog,
                "args" to mapOf("name" to path("/name")))))
            run.apply(create(remote))
            run.time += 30_001
            run.apply(update("/unrelated", "tick"))
            assertEquals(0, run.legacy.protocolFacts().pendingRpc)
            assertEquals(run.oldErrors, run.newErrors)
            assertEquals("EXPRESSION_ERROR", run.oldErrors.single()["code"])
            assertTrue(run.oldErrors.single()["message"].toString().contains(assertNotNull(A2UIRpcError.timeout(30_000).message)))
            assertEquals(run.oldWire.map(::parsed), run.newWire.map(::parsed).map { wire ->
                val oldCall = parsed(run.oldWire.first())["callAgentFunction"] as? Map<*, *>
                val call = wire["callAgentFunction"] as? Map<*, *>
                if (call == null) wire else wire + ("callAgentFunction" to call + ("functionCallId" to oldCall!!["functionCallId"]))
            })
            run.apply(command("deleteSurface", mapOf("surfaceId" to "s")))
            run.oldWire.clear(); run.newWire.clear()
            run.apply(create(remote))
            assertEquals(1, run.legacy.protocolFacts().pendingRpc)
            val oldRequest = parsed(run.oldWire.single()).getValue("callAgentFunction") as Map<*, *>
            val newRequest = parsed(run.newWire.single()).getValue("callAgentFunction") as Map<*, *>
            val oldId = oldRequest["functionCallId"] as String; val newId = newRequest["functionCallId"] as String
            assertEquals(oldRequest, newRequest + ("functionCallId" to oldId))
            val refreshed = run.legacy.convertMessage(command("agentFunctionResponse", mapOf("functionCallId" to oldId, "value" to "recreated")))
            run.semantic.applyMessage(command("agentFunctionResponse", mapOf("functionCallId" to newId, "value" to "recreated")))
            assertEquals("recreated", refreshed.last { it.type == A2UIMessageType.UPDATE_COMPONENT }.props?.get("text"))
            assertEquals("recreated", run.semantic.snapshot()!!.nodes.getValue("root").properties["text"])
            assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
        } finally { run.close() }
    }

    @Test fun bindingLeafEditsKeepHandlesButItemAndListReplacementRejectStaleWriters() {
        val run = PairRun { _, component -> if (component == "TextField") mapOf("value" to "string") else emptyMap() }
        try {
            val templates = listOf(mapOf("id" to "root", "component" to "Column", "children" to mapOf("path" to "/items", "componentId" to "row")),
                mapOf("id" to "row", "component" to "TextField", "value" to path("name")))
            run.apply(create(templates, mapOf("items" to listOf(mapOf("name" to "one")))))
            fun node() = run.semantic.snapshot()!!.nodes.getValue("row__0")
            var old = node()
            fun edit(pointer: String, value: Any?): List<A2UIMessage> {
                val messages = run.legacy.updateDataModelValue(pointer, value)
                run.semantic.updateDataModelValue(pointer, value)
                assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
                return messages
            }
            val leaf = edit("/items/0/name", "edited")
            assertSame(old.handle, node().handle)
            assertFalse(leaf.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
            for ((pointer, value) in listOf("/items/0" to mapOf("name" to "item replacement"),
                "/items" to listOf(mapOf("name" to "list replacement")))) {
                old = node()
                val token = old.writableTokens.getValue("value")
                assertTrue(edit(pointer, value).any { it.type == A2UIMessageType.REMOVE_COMPONENT })
                assertNotSame(old.handle, node().handle)
                assertNull(run.semantic.updateProperty(old.handle, "value", "stale", token))
                assertFalse(run.semantic.snapshot()!!.dataModel.toString().contains("stale"))
            }
        } finally { run.close() }
    }

    @Test fun removingModalTemplateAliasDoesNotClearTheSurvivingMaterialization() {
        val run = PairRun()
        try {
            val templates = listOf(mapOf("id" to "root", "component" to "Column", "children" to mapOf("path" to "/items", "componentId" to "modal")),
                mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "content"),
                mapOf("id" to "trigger", "component" to "Text", "text" to path("name")),
                mapOf("id" to "content", "component" to "Text", "text" to path("name")))
            val one = mapOf("name" to "one"); val two = mapOf("name" to "two")
            val created = run.apply(create(templates, mapOf("items" to listOf(one, two))))
            val tag = created.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "one" }.tag
            val handle = run.semantic.snapshot()!!.nodes.getValue("modal__0").handle
            run.apply(update("/items", listOf(one)))
            for (value in listOf(listOf(one), listOf(one, two))) {
                val messages = run.apply(update("/items", value))
                assertFalse(messages.any { it.tag == tag && it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
                assertSame(handle, run.semantic.snapshot()!!.nodes.getValue("modal__0").handle)
            }
        } finally { run.close() }
    }

    @Test fun failedCreateDoesNotEmitPlannedAgentCallsOrLeavePendingRequests() {
        val run = PairRun()
        try {
            val catalog = "convergence.rpc"
            registerRpcTestCapabilities(run.legacy.catalogs, catalog); registerRpcTestCapabilities(run.semanticCatalogs, catalog)
            val invalid = listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("remote", "bad")),
                mapOf("id" to "remote", "component" to "Text", "text" to mapOf("@call" to "remote", "catalogId" to catalog, "args" to emptyMap<String, Any?>())),
                mapOf("id" to "bad", "component" to "Text", "text" to path("/bad~2")))
            assertTrue(run.apply(create(invalid)).isEmpty())
            assertTrue(run.oldWire.map(::parsed).all { "callAgentFunction" !in it })
            assertTrue(run.newWire.map(::parsed).all { "callAgentFunction" !in it })
            assertEquals(0, run.legacy.protocolFacts().pendingRpc)
            run.apply(create())
            assertEquals(run.legacy.protocolFacts(), run.semantic.protocolFacts())
        } finally { run.close() }
    }
}
