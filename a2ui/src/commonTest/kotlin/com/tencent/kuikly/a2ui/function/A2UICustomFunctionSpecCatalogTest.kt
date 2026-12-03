package com.tencent.kuikly.a2ui.function

import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class A2UICustomFunctionSpecCatalogTest {
    @Test fun catalogSpecPreservesExecutionMetadataWithoutSchema() {
        val spec = """{"catalogId":"a","name":"typed","returnType":"validationResult","invokeMode":"async","hasLocalImplementation":true,"args":{"type":"object","required":["number"],"additionalProperties":false}}"""
        val descriptor = assertNotNull(A2UICustomFunctionDescriptor.parseSpec("a::typed", spec))
        assertEquals("rendererOnly", descriptor.allowedCallers)
        assertEquals(A2UIFunctionReturnType.VALIDATION_RESULT, descriptor.returnType)
        assertEquals(A2UIFunctionInvokeMode.SYNC, descriptor.invokeMode)
        assertTrue(descriptor.hasLocalImplementation)
        val encoded = assertNotNull(SimpleJsonParser.parse(descriptor.toSpec()))
        assertEquals("a", encoded["catalogId"])
        assertEquals("typed", encoded["name"])
        assertEquals("sync", encoded["invokeMode"])
        assertEquals("validationResult", encoded["returnType"])
        assertFalse(encoded.containsKey("args"))
        assertFalse(encoded.containsKey("argumentSchemaJson"))
    }

    @Test fun legacyPipeSpecRemainsCompatibleAndLocalImplementationDefaultsTrue() {
        val legacy = assertNotNull(A2UICustomFunctionDescriptor.parseSpec("legacy", "number|async"))
        assertEquals(A2UIFunctionInvokeMode.SYNC, legacy.invokeMode)
        assertEquals("number|sync", legacy.toSpec())
        assertTrue(legacy.hasLocalImplementation)
        val remote = assertNotNull(A2UICustomFunctionDescriptor.parseSpec("typed", """{"catalogId":"a","name":"typed","returnType":"any","hasLocalImplementation":false}"""))
        assertFalse(remote.hasLocalImplementation)
        assertFalse(assertNotNull(A2UICustomFunctionDescriptor.parseSpec("typed", remote.toSpec())).hasLocalImplementation)
    }
}
