package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** DSL and native use the same View backend but own distinct adapters; UI hosts are tested separately. */
class A2UIThreeEntryCompatibilityTest {
    private fun envelope(key: String, payload: Map<String, Any?>) = mapOf("version" to "1.0", key to payload)
    private fun controller() = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().build(), { 0L }, { it() })
    private val create = envelope("createSurface", mapOf("surfaceId" to "same-wire-id", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
        "dataModel" to mapOf("name" to "initial", "enabled" to true)))
    private val components = envelope("updateComponents", mapOf("surfaceId" to "same-wire-id", "components" to listOf(
        mapOf("id" to "root", "component" to "Column", "children" to listOf("text", "button")),
        mapOf("id" to "text", "component" to "Text", "text" to mapOf("@path" to "/name")),
        mapOf("id" to "button", "component" to "Button", "child" to "caption", "action" to mapOf("event" to mapOf("name" to "tap", "context" to mapOf("name" to mapOf("@path" to "/name"))))),
        mapOf("id" to "caption", "component" to "Text", "text" to "Tap"))))

    private fun model(adapter: A2UIProtocolAdapter) = SimpleJsonParser.parse(adapter.getDataModelSnapshot())
    private fun action(json: String): Map<*, *> = (SimpleJsonParser.parse(json)!!.getValue("action") as Map<*, *>).filterKeys { it != "timestamp" }

    @Test fun wholeAndChunkedComposeInputPreserveAllSemanticNodeFields() {
        val whole = controller()
        val chunked = controller()
        try {
            val commands = listOf(
                """{"version":"1.0","createSurface":{"surfaceId":"same-wire-id","catalogId":"$OFFICIAL_BASIC_CATALOG_ID","dataModel":{"name":"initial"},"components":[{"id":"root","component":"Column","children":["text","button"]},{"id":"text","component":"Text","text":{"@path":"/name"}},{"id":"button","component":"Button","child":"caption","action":{"event":{"name":"tap","context":{"name":{"@path":"/name"}}}}},{"id":"caption","component":"Text","text":"Tap"}]}}""",
                """{"version":"1.0","updateDataModel":{"surfaceId":"same-wire-id","path":"/name","value":"escaped \" { text }"}}""",
            )
            val errors = mutableListOf<Any>()
            whole.runtime.onProtocolError = { errors.add(it) }
            chunked.runtime.onProtocolError = { errors.add(it) }
            chunked.onStreamError = { errors.add(it) }
            commands.forEach { whole.applyMessage(assertNotNull(SimpleJsonParser.parse(it))) }
            commands.joinToString("")
                .chunked(17).forEach(chunked::writeStream)
            chunked.finishStream()
            val expected = whole.runtime.snapshot()!!
            val actual = chunked.runtime.snapshot()!!
            assertEquals(expected.surfaceId, actual.surfaceId)
            assertEquals(expected.catalogId, actual.catalogId)
            assertEquals(whole.rootId.value, chunked.rootId.value)
            assertEquals(expected.protocolVersion, actual.protocolVersion)
            assertEquals(expected.themeOverrides, actual.themeOverrides)
            assertEquals(expected.definitions, actual.definitions)
            assertEquals(expected.changedNodeIds, actual.changedNodeIds)
            assertEquals(expected.removedNodeIds, actual.removedNodeIds)
            assertEquals(expected.dataModel, actual.dataModel)
            assertEquals(expected.metadata, actual.metadata)
            assertEquals(expected.sendDataModel, actual.sendDataModel)
            assertEquals(expected.revision, actual.revision)
            assertEquals(expected.themeRevision, actual.themeRevision)
            assertEquals(expected.nodes.keys, actual.nodes.keys)
            expected.nodes.forEach { (id, node) ->
                assertEquals(node, actual.nodes.getValue(id).copy(handle = node.handle))
            }
            assertEquals(action(whole.runtime.dispatchAction(expected.nodes.getValue("button").handle)!!),
                action(chunked.runtime.dispatchAction(actual.nodes.getValue("button").handle)!!))
            assertTrue(errors.isEmpty(), errors.toString())
        } finally { whole.close(); chunked.close() }
    }

    @Test fun sameFixturesHaveEqualDataAndActionsAcrossThreeIndependentEntries() {
        val compose = controller()
        val dsl = A2UIProtocolAdapter()
        val native = A2UIProtocolAdapter()
        try {
            listOf(create, components).forEach { message -> compose.applyMessage(message); dsl.convertMessage(message); native.convertMessage(message) }
            repeat(20) { index ->
                val update = envelope("updateDataModel", mapOf("surfaceId" to "same-wire-id", "path" to "/name", "value" to "value-$index"))
                compose.applyMessage(update); dsl.convertMessage(update); native.convertMessage(update)
                assertEquals(model(dsl), compose.runtime.snapshot()!!.dataModel)
                assertEquals(model(dsl), model(native))
                val node = compose.runtime.snapshot()!!.nodes.getValue("button")
                val event = action(assertNotNull(compose.runtime.dispatchAction(node.handle)))
                assertEquals(event, action(assertNotNull(dsl.getDispatchActionForTag(dsl.getActionTags().single()))))
                assertEquals(event, action(assertNotNull(native.getDispatchActionForTag(native.getActionTags().single()))))
            }
        } finally { compose.close(); dsl.reset(); native.reset() }
    }

    @Test fun deletingOrMutatingOneEntryDoesNotAffectOtherSameNamedSurfaces() {
        val compose = controller()
        val dsl = A2UIProtocolAdapter()
        val native = A2UIProtocolAdapter()
        try {
            listOf(create, components).forEach { compose.applyMessage(it); dsl.convertMessage(it); native.convertMessage(it) }
            val handle = compose.runtime.snapshot()!!.nodes.getValue("text").handle
            native.updateDataModelValue("/name", "native-only")
            dsl.reset()
            assertEquals("initial", compose.runtime.snapshot()!!.dataModel["name"])
            assertEquals("native-only", model(native)!!["name"])
            assertEquals(emptyMap(), model(dsl))
            compose.runtime.updateDataModelValue("/name", "compose-only")
            assertSame(handle, compose.runtime.snapshot()!!.nodes.getValue("text").handle)
            assertEquals("native-only", model(native)!!["name"])
            compose.close()
            assertNull(compose.runtime.snapshot())
            assertTrue(native.getActionTags().isNotEmpty())
        } finally { compose.close(); dsl.reset(); native.reset() }
    }

    @Test fun burstUpdatesKeepNodeStateStableAndReleaseRemovedNodes() {
        val compose = controller()
        try {
            compose.applyMessage(create); compose.applyMessage(components)
            val state = compose.state("text")!!
            val handle = state.value!!.handle
            repeat(300) { compose.runtime.updateDataModelValue("/name", "burst-$it") }
            assertSame(state, compose.state("text"))
            assertSame(handle, state.value!!.handle)
            assertEquals("burst-299", state.value!!.properties["text"])
            val deleted = envelope("deleteSurface", mapOf("surfaceId" to "same-wire-id"))
            compose.applyMessage(deleted)
            assertNull(state.value)
            assertNull(compose.state("text"))
            assertFalse(compose.rootId.value != null)
        } finally { compose.close() }
    }
}
