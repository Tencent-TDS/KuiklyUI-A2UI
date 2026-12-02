package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.catalog.A2UICatalogRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIFunctionRuntimeCatalogTest {
    @AfterTest fun cleanup() = A2UICustomFunctionRegistry.clearAll()

    private fun definition(name: String, type: String, callers: String = "rendererOrAgent", activation: Boolean = false): Map<String, Any?> = mapOf(
        "type" to "object", "properties" to mapOf(
            "@call" to mapOf("const" to name),
            "args" to mapOf("type" to "object", "additionalProperties" to true),
        ), "required" to listOf("@call", "args"), "returnType" to type,
        "allowedCallers" to callers, "requiresUserActivation" to activation,
    )

    private fun registry(vararg catalogs: Pair<String, List<Map<String, Any?>>>): A2UICatalogRegistry {
        val result = A2UICatalogRegistry()
        catalogs.forEach { (id, functions) ->
            val members = functions.associateBy { ((it["properties"] as Map<*, *>)["@call"] as Map<*, *>)["const"] as String }
            val document = mapOf("catalogId" to id, "protocolVersion" to "1.0", "components" to emptyMap<String, Any?>(),
                "functions" to members, "\$defs" to mapOf("anyComponent" to mapOf("not" to emptyMap<String, Any?>()),
                    "anyFunction" to mapOf("oneOf" to members.keys.map { mapOf("\$ref" to "#/functions/$it") })))
            result.register(A2UIJsonValue.serializeToJson(document)!!)
        }
        return result
    }

    private fun engine(registry: A2UICatalogRegistry): A2UIValueEngine {
        val decoder = A2UIProtocolDecoder { "" }
        decoder.decode(mapOf("version" to "1.0"))
        return A2UIValueEngine(decoder, registry)
    }

    private fun call(name: String, args: Map<String, Any?> = emptyMap(), catalog: String? = null): Map<String, Any?> =
        linkedMapOf<String, Any?>("@call" to name, "args" to args).apply { if (catalog != null) put("catalogId", catalog) }

    private fun local(name: String, id: String, type: A2UIFunctionReturnType, implementationOnly: Boolean = false) {
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor(name, type, A2UIFunctionInvokeMode.SYNC,
            catalogId = id, hasLocalImplementation = true, implementationOnly = implementationOnly))
    }

    @Test fun typedResultsAndArgumentsStayStructuredWithoutGlobalFallback() {
        val values = engine(registry("a" to listOf(definition("payload", "object"), definition("number", "number"), definition("echo", "object"))))
        local("payload", "a", A2UIFunctionReturnType.OBJECT)
        local("number", "a", A2UIFunctionReturnType.NUMBER)
        local("echo", "a", A2UIFunctionReturnType.OBJECT)
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor("ghost", A2UIFunctionReturnType.BOOLEAN, A2UIFunctionInvokeMode.SYNC))
        values.customFunctionInvoker = { name, args, spec ->
            assertEquals("a", SimpleJsonParser.parse(spec)?.get("catalogId"))
            when (name) { "payload" -> "{\"items\":[1,true,{\"x\":2}]}"; "number" -> 7; else -> SimpleJsonParser.parse(args) }
        }
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a", surfaceId = "surface")
        val result = values.evaluateFunction(call("echo", mapOf("payload" to call("payload"), "count" to call("number"), "flags" to listOf(false, 3))), context) as Map<*, *>
        assertEquals(listOf(1, true, mapOf("x" to 2)), (result["payload"] as Map<*, *>)["items"])
        assertEquals(7, result["count"])
        assertEquals(listOf(false, 3), result["flags"])
        assertFalse(values.check(call("ghost"), context))
        assertNull(values.evaluateFunction(call("echo", catalog = "unknown"), context))
    }

    @Test fun builtinsAndChecksUseCatalogPermissionAndActivationGates() {
        val values = engine(registry("a" to listOf(definition("required", "boolean", "agentOnly"),
            definition("formatNumber", "string", "rendererOnly", true))))
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a")
        assertFalse(values.check(call("required", mapOf("value" to "present")), context))
        assertTrue(values.check(call("required", mapOf("value" to "present")), context.copy(caller = "agent")))
        assertNull(values.evaluateFunction(call("formatNumber", mapOf("value" to 12)), context))
        assertEquals("12", values.evaluateFunction(call("formatNumber", mapOf("value" to 12)), context.copy(userActivated = true)))
        assertFalse(values.check(call("unknown"), context))
    }

    @Test fun inlineInterpolationUsesOuterCatalogButNormalNestedCallUsesSurfaceDefault() {
        val functions = listOf(definition("label", "string"), definition("echo", "string"), definition("formatString", "string"))
        val values = engine(registry("a" to functions, "b" to functions))
        for (id in listOf("a", "b")) { local("label", id, A2UIFunctionReturnType.STRING); local("echo", id, A2UIFunctionReturnType.STRING) }
        values.customFunctionInvoker = { name, args, spec ->
            if (name == "label") SimpleJsonParser.parse(spec)?.get("catalogId") else SimpleJsonParser.parse(args)?.get("value")
        }
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a")
        assertEquals("b", values.evaluateFunction(call("formatString", mapOf("value" to "\${label()}"), "b"), context))
        assertEquals("a", values.evaluateFunction(call("echo", mapOf("value" to call("label")), "b"), context))
    }

    @Test fun schemaOnlyAgentCacheSeparatesPendingResolvedFailedSurfaceCatalogAndArgs() {
        val functions = listOf(definition("remote", "object"))
        val values = engine(registry("a" to functions, "b" to functions))
        val completions = mutableListOf<(Result<Any?>) -> Unit>()
        var nativeCalls = 0
        values.customFunctionInvoker = { _, _, _ -> nativeCalls++; emptyMap<String, Any?>() }
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor("remote", A2UIFunctionReturnType.OBJECT, A2UIFunctionInvokeMode.SYNC, "a"))
        values.agentFunctionInvoker = { _, _, _, _, complete -> completions += complete }
        val refreshed = mutableListOf<String>()
        values.onAsyncValueChanged = { refreshed += it }
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a", surfaceId = "one")
        val expression = call("remote", mapOf("value" to 1))
        assertNull(values.evaluateFunction(expression, context))
        assertNull(values.evaluateFunction(expression, context))
        assertEquals(1, completions.size)
        completions[0](Result.success(mapOf("value" to listOf(1, false))))
        assertEquals(mapOf("value" to listOf(1, false)), values.evaluateFunction(expression, context))
        assertEquals(listOf("one"), refreshed)
        assertNull(values.evaluateFunction(expression, context.copy(surfaceId = "two")))
        assertNull(values.evaluateFunction(expression, context.copy(catalogId = "b")))
        assertNull(values.evaluateFunction(call("remote", mapOf("value" to 2)), context))
        assertEquals(4, completions.size)
        completions[1](Result.failure(IllegalStateException("failed")))
        assertNull(values.evaluateFunction(expression, context.copy(surfaceId = "two")))
        assertEquals(4, completions.size)
        values.clearAsyncValues("one")
        completions[3](Result.success(mapOf("stale" to true)))
        assertNull(values.evaluateFunction(expression, context))
        assertEquals(5, completions.size)
        assertEquals(0, nativeCalls)
    }

    @Test fun nonVoidActionsRequireTrustedActivationAndNeverReuseExpressionCache() {
        val values = engine(registry("a" to listOf(definition("act", "number", "rendererOnly", true))))
        val activation = mutableListOf<Boolean>()
        values.agentFunctionInvoker = { _, _, _, active, complete -> activation += active; complete(Result.success(1)) }
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a", surfaceId = "one")
        assertNull(values.prepareFunctionAction(call("act"), context))
        assertTrue(activation.isEmpty())
        repeat(2) { assertNull(values.prepareFunctionAction(call("act"), context.copy(userActivated = true))) }
        assertEquals(listOf(true, true), activation)
        local("act", "a", A2UIFunctionReturnType.STRING, implementationOnly = true)
        var calls = 0
        values.customFunctionInvoker = { _, _, spec -> calls++; assertEquals("number", SimpleJsonParser.parse(spec)?.get("returnType")); 9 }
        val prepared = values.prepareFunctionAction(call("act"), context.copy(userActivated = true))
        assertNotNull(prepared)
        assertEquals("a", prepared["catalogId"])
        assertEquals(0, calls)
        assertTrue(values.executeAction(prepared, context.copy(userActivated = true, argsResolved = true)))
        assertEquals(1, calls)
        assertTrue(values.hasLocalFunction("act", "a"))
    }

    @Test fun noAgentTransportAndFailedNestedFunctionsAreFailClosed() {
        val values = engine(registry("a" to listOf(definition("remote", "object"), definition("not", "boolean"))))
        val errors = mutableListOf<String>()
        values.onFunctionError = { errors += it }
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a")
        assertNull(values.evaluateFunction(call("remote"), context))
        assertTrue(errors.any { it.contains("No agent function transport") })
        assertFalse(values.check(call("not", mapOf("value" to call("missing"))), context))
        assertNull(values.dispatchActionValue(mapOf("value" to call("missing")), context))
    }

    @Test fun resolvedLiteralDynamicKeysAndIndexRemainTyped() {
        val values = engine(registry("a" to listOf(definition("echo", "object"), definition("validation", "validationResult"))))
        local("echo", "a", A2UIFunctionReturnType.OBJECT)
        local("validation", "a", A2UIFunctionReturnType.VALIDATION_RESULT)
        values.customFunctionInvoker = { name, args, _ -> if (name == "validation") mapOf("valid" to false, "message" to "invalid") else SimpleJsonParser.parse(args) }
        val context = A2UIEvaluationContext(emptyMap(), catalogId = "a", index = 3)
        val literal = mapOf("@call" to "literal", "@path" to "/not-a-binding")
        assertEquals(mapOf("value" to literal), values.evaluateFunction(call("echo", mapOf("value" to literal)), context.copy(argsResolved = true)))
        val args = values.evaluateFunction(call("echo", mapOf("value" to call("@index", mapOf("offset" to 1)))), context) as Map<*, *>
        assertEquals(4, args["value"])
        assertEquals(mapOf("valid" to false, "message" to "invalid"), values.evaluateFunction(call("validation"), context))
        assertFalse(values.check(call("validation"), context))
    }
}
