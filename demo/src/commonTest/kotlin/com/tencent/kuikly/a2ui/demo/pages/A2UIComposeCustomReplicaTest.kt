package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.*

class A2UIComposeCustomReplicaTest {
    private fun controller(): A2UIComposeController {
        val builder = A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent()
        installComposeReplicaComponents(builder)
        return A2UIComposeController(builder.build(), { 0L }, { it() })
    }

    @Test
    fun originalFiveTypedDefinitionsRemainBindableWithoutNativeRegistration() {
        val runtime = controller()
        try {
            val errors = mutableListOf<String>()
            runtime.runtime.onProtocolError = { errors += it.toString() }
            fun feed(message: String) { runtime.writeStream(message); runtime.finishStream() }
            A2UICustomDSLDemo.initialMessages(0).forEach(::feed)
            assertTrue(errors.isEmpty(), errors.joinToString())
            val editor = runtime.runtime.snapshot()!!.nodes.getValue("editor")
            assertEquals(composeReplicaWritableProperties.keys, editor.writableTokens.keys)
            for ((key, value) in mapOf("name" to "edited", "count" to 42, "enabled" to false, "labels" to listOf("Native", "A2UI"), "payload" to listOf(1, false, mapOf("nested" to true)))) {
                val node = runtime.runtime.snapshot()!!.nodes.getValue("editor")
                assertNotNull(runtime.runtime.updateProperty(node.handle, key, value, node.writableTokens.getValue(key)), key)
                assertEquals(value, (runtime.runtime.snapshot()!!.dataModel["form"] as Map<*, *>)[key])
            }
            val stale = runtime.runtime.snapshot()!!.nodes.getValue("editor")
            feed(A2UICustomDSLDemo.editorMessage(true, false, true))
            assertNull(runtime.runtime.updateProperty(stale.handle, "count", 99, stale.writableTokens.getValue("count")))
            feed(A2UICustomDSLDemo.editorMessage(false, true, true))
            assertTrue(runtime.runtime.snapshot()!!.nodes.getValue("editor").writableTokens.isEmpty())
            feed(A2UICustomDSLDemo.deleteMessage())
            assertNull(runtime.runtime.snapshot())
        } finally { runtime.close() }
    }

    @Test
    fun jsonValuesAreSerializedWithoutLosingTypes() {
        val value = mapOf("name" to "hello\nquoted\"", "count" to 3.5, "enabled" to false,
            "labels" to listOf("Kotlin", "Native"), "payload" to listOf(1, true, mapOf("child" to null)))
        assertEquals(value, SimpleJsonParser.parse(composeReplicaJson(value)))
    }

    @Test
    fun webRemainsExplicitlyUnsupportedRatherThanNativeFallback() {
        val builder = A2UIComposeRegistry.Builder().standardComponents()
        installComposeReplicaComponents(builder)
        val registry = builder.build()
        assertTrue(registry.capabilities().supportsComponent("demo_custom_catalog_v1_0.json", "MyA2UIView"))
        assertFalse(registry.capabilities().supportsComponent("demo_custom_catalog_v1_0.json", "A2UIWeb"))
    }
}
