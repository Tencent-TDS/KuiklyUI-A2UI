package com.tencent.kuikly.a2ui.catalog

import kotlin.test.*

class A2UICatalogFunctionTest {
    private fun document(callers: String = "rendererOrAgent", activation: Boolean = false): String = """{"catalogId":"functions","protocolVersion":"1.0","components":{},"functions":{"typed":{"type":"object","properties":{"@call":{"const":"typed"},"args":{"type":"object","properties":{"label":{"REF":"common_types.json#/DEFS/DynamicString"},"enabled":{"REF":"common_types.json#/DEFS/DynamicBoolean","default":true},"count":{"type":"integer","minimum":1},"tags":{"type":"array","items":{"type":"string"}}},"required":["label","count"],"unevaluatedProperties":false}},"required":["@call","args"],"returnType":"validationResult","allowedCallers":"$callers","requiresUserActivation":$activation}},"DEFS":{"anyComponent":{"not":{}},"anyFunction":{"oneOf":[{"REF":"#/functions/typed"}]}}}""".replace("DEFS", "\$defs").replace("REF", "\$ref")
    @Test fun resolvedArgumentsAreStrictWithDefaultsAndBooleanCoercion() {
        val function = A2UICatalogRegistry().register(document()).function("typed")!!
        assertEquals(true, function.prepareArguments(mapOf("label" to "ok", "count" to 2))["enabled"])
        assertEquals(false, function.prepareArguments(mapOf("label" to "ok", "count" to 2, "enabled" to mapOf("valid" to false)))["enabled"])
        for (args in listOf(emptyMap(), mapOf("label" to 3, "count" to 2), mapOf("label" to "ok", "count" to 0), mapOf("label" to "ok", "count" to 1.5), mapOf("label" to mapOf("@path" to "/x"), "count" to 2), mapOf("label" to "ok", "count" to 2, "tags" to listOf(3)), mapOf("label" to "ok", "count" to 2, "extra" to 3))) assertNotNull(function.validateArguments(args))
        assertNull(function.validateReturn(mapOf("valid" to true)))
        assertNotNull(function.validateReturn(mapOf("valid" to "true")))
    }
    @Test fun callersActivationAndWireSchemaAreEnforced() {
        val registry = A2UICatalogRegistry()
        registry.register(document("rendererOnly", true))
        val call = mapOf("@call" to "typed", "args" to mapOf("label" to "ok", "count" to 2))
        assertFailsWith<A2UICatalogException> { registry.validateFunction(call, "functions", "agent", true) }
        assertFailsWith<A2UICatalogException> { registry.validateFunction(call, "functions", "renderer", false) }
        assertEquals("typed", registry.validateFunction(call, "functions", "renderer", true).name)
        assertFailsWith<A2UICatalogException> { registry.validateFunction(call + ("extra" to true), "functions", "renderer", true) }
        assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(document("agentOnly", true)) }
    }
}
