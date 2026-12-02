package com.tencent.kuikly.a2ui.function

import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class A2UICustomFunctionSpecCatalogTest {
    @Test fun catalogJsonSpecPreservesIdentityModeDefaultsAndDynamicSchemas() {
        val spec = """{"catalogId":"a","name":"typed","returnType":"validationResult","invokeMode":"async","hasLocalImplementation":true,"args":{"type":"object","properties":{"number":{"REF":"common_types.json#/DEFS/DynamicNumber"},"enabled":{"REF":"common_types.json#/DEFS/DynamicBoolean"},"tags":{"REF":"common_types.json#/DEFS/DynamicStringList"},"payload":{}},"required":["number"],"additionalProperties":false}}""".replace("REF", "\$ref").replace("DEFS", "\$defs")
        val descriptor = assertNotNull(A2UICustomFunctionDescriptor.parseSpec("a::typed", spec))
        assertEquals("rendererOnly", descriptor.allowedCallers)
        assertEquals(A2UIFunctionReturnType.VALIDATION_RESULT, descriptor.returnType)
        assertEquals(A2UIFunctionInvokeMode.SYNC, descriptor.invokeMode)
        assertEquals(mapOf("number" to "number", "enabled" to "boolean", "tags" to "array", "payload" to "any"), descriptor.argumentTypes)
        assertTrue(descriptor.hasLocalImplementation)
        val encoded = assertNotNull(SimpleJsonParser.parse(descriptor.toSpec()))
        assertEquals("a", encoded["catalogId"])
        assertEquals("typed", encoded["name"])
        assertEquals("sync", encoded["invokeMode"])
        assertEquals("validationResult", encoded["returnType"])
        assertEquals(SimpleJsonParser.parse(spec)?.get("args"), encoded["args"])
    }

    @Test fun legacyPipeSpecRemainsCompatibleAndImplementationOnlyMarkerRoundTrips() {
        val legacy = assertNotNull(A2UICustomFunctionDescriptor.parseSpec("legacy", "number|async"))
        assertEquals(A2UIFunctionInvokeMode.SYNC, legacy.invokeMode)
        assertEquals("number|sync", legacy.toSpec())
        val binding = assertNotNull(A2UICustomFunctionDescriptor.parseSpec("typed", """{"catalogId":"a","name":"typed","returnType":"any","hasLocalImplementation":true,"implementationOnly":true}"""))
        assertTrue(binding.implementationOnly)
        assertTrue(assertNotNull(A2UICustomFunctionDescriptor.parseSpec("typed", binding.toSpec())).implementationOnly)
    }
}
