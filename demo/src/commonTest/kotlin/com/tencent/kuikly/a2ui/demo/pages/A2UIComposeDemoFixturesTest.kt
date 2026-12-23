package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIComposeDemoFixturesTest {
    private fun controller(): A2UIComposeController {
        val registry = A2UIComposeRegistry.Builder().standardComponents().tableComponent()
            .register(A2UIComposeDemoFixtures.customCatalog, "Panel") {}.build()
        return A2UIComposeController(registry, { 0L }, { it() })
    }

    @Test fun allEightRoutesCreateUpdateAndRecreateWithoutProtocolErrors() {
        assertEquals(8, A2UIComposeDemoFixtures.routes.size)
        for (route in A2UIComposeDemoFixtures.routes.keys) {
            val controller = controller()
            try {
                val errors = mutableListOf<Map<String, Any?>>()
                controller.runtime.onProtocolError = { errors.add(it) }
                val initial = controller.applyMessage(A2UIComposeDemoFixtures.create(route))
                assertNotNull(initial, route)
                assertTrue(initial.nodes.isNotEmpty(), route)
                repeat(3) { step -> assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.update(route, step)), route) }
                controller.reset()
                assertNull(controller.runtime.snapshot(), route)
                assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create(route)), route)
                assertTrue(errors.isEmpty(), "$route: $errors")
            } finally { controller.close() }
        }
    }

    @Test fun listAndCustomFixturesProduceRealScopedChildren() {
        val controller = controller()
        try {
            val list = controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeList"))!!
            assertEquals(8, list.nodes.getValue("root").children.size)
            assertEquals("模板行 3", list.nodes.getValue("name__3_0").properties["text"])
            assertEquals("/items/3", list.nodes.getValue("name__3_0").scopePath)
            controller.reset()
            val custom = controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeCustom"))!!
            assertEquals(A2UIComposeDemoFixtures.customCatalog, custom.nodes.getValue("panel").catalogId)
            assertEquals(listOf("content"), custom.nodes.getValue("panel").children)
        } finally { controller.close() }
    }

    @Test fun rpcControlUsesHostMockAndErrorsAreObservable() {
        val controller = controller()
        try {
            controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeProtocol"))
            val wire = mutableListOf<String>()
            controller.runtime.emitWireMessage = { wire.add(it) }
            A2UIComposeDemoFixtures.installMockRpc(controller.runtime)
            controller.applyMessage(A2UIComposeDemoFixtures.envelope("callRendererFunction", mapOf(
                "surfaceId" to "compose-demo", "functionCallId" to "mock-one", "callFunction" to mapOf("@call" to "mock", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID, "args" to emptyMap<String, Any?>()))))
            val response = SimpleJsonParser.parse(wire.single())!!["rendererFunctionResponse"] as Map<*, *>
            assertEquals("mock-one", response["functionCallId"])
            assertNull(response["error"], response.toString())
            assertEquals(mapOf("mock" to true), response["value"])
            controller.applyMessage(A2UIComposeDemoFixtures.envelope("updateDataModel", mapOf("surfaceId" to "wrong", "value" to 7)))
            assertNotNull(SimpleJsonParser.parse(wire.last())!!["error"])
        } finally { controller.close() }
    }
}
