package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class A2UIProtocolConversionTest {
    @Test fun throwingProtocolCallbackDoesNotLeaveConversionBusy() {
        val adapter = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply { strictV10 = true }
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "A", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID, "components" to listOf(mapOf("id" to "root", "component" to "Text", "text" to "ready")),
        )))
        adapter.onProtocolError = { error("host callback failure") }
        assertFailsWith<IllegalStateException> {
            adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
                "surfaceId" to "B", "path" to "/value", "value" to "bad",
            )))
        }
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "A", "path" to "/value", "value" to "good",
        )))
        assertTrue(errors.isEmpty())
        assertEquals("{\"value\":\"good\"}", adapter.getDataModelSnapshot())
    }
}
