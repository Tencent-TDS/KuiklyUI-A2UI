package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIEvaluationContext
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolDecoder
import com.tencent.kuikly.a2ui.adapter.A2UIValue
import com.tencent.kuikly.a2ui.adapter.A2UIValueEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UISharedSemanticsTest {
    private fun engine() = A2UIValueEngine(A2UIProtocolDecoder(getSurfaceId = { "test" }),
        com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry.bundled())

    @Test fun typedAndRawDependenciesUseOneTraversalWithoutScanningLiterals() {
        val literal = A2UIValue.Literal(mapOf("@path" to "/ignored", "@call" to "ignored"))
        val expression = listOf(A2UIValue.PathBinding("relative"), A2UIValue.IconPathBinding(A2UIValue.PathBinding("/icon")),
            A2UIValue.FunctionCall(mapOf("@call" to "formatString", "args" to mapOf("value" to mapOf("@path" to "/name")))), literal)
        val engine = engine()
        assertEquals(linkedSetOf("relative", "/icon", "/name"), engine.paths(expression))
        assertEquals(engine.paths(expression), A2UISemanticProperties(engine).paths(expression))
        assertTrue(engine.dependencies(expression).containsCall)
        assertFalse(engine.dependencies(literal).containsCall)
    }

    @Test fun interpolationKeepsNestedParserAndEscapedMixinKeysAreNotBindings() {
        val engine = engine()
        val expression = listOf("\${formatString(\${name})} / \${/items/0}", mapOf("@@path" to "not-binding"),
            mapOf("@path" to "/name"))
        assertEquals(setOf("/name", "/items/0"), engine.paths(expression))
        assertFalse(engine.dependencies(mapOf("@@call" to "ignored")).containsCall)
        assertTrue(engine.dependencies(mapOf("args" to listOf(mapOf("@call" to "required")))).containsCall)
    }

    @Test fun nestedInlineCompletenessRejectsMissingDefinitionsAndCycles() {
        val definitions = linkedMapOf<String, Map<String, Any?>>("outer" to mapOf("component" to "Column", "children" to listOf("inner")),
            "inner" to mapOf("component" to "List", "children" to mapOf("path" to "items", "componentId" to "leaf")))
        assertFalse(A2UITemplateSemantics.isComplete("outer", definitions))
        definitions["leaf"] = mapOf("component" to "Text", "text" to "ok")
        assertTrue(A2UITemplateSemantics.isComplete("outer", definitions))
        definitions["leaf"] = mapOf("component" to "Column", "child" to "outer")
        assertFalse(A2UITemplateSemantics.isComplete("outer", definitions))
        assertFalse(A2UITemplateSemantics.isComplete("missing", definitions))
    }

    @Test fun sharedDagIsCompleteButUntypedDefinitionIsNot() {
        val definitions = mapOf<String, Map<String, Any?>>("root" to mapOf("component" to "Column", "children" to listOf("a", "b")),
            "a" to mapOf("component" to "Column", "child" to "leaf"), "b" to mapOf("component" to "Column", "child" to "leaf"),
            "leaf" to mapOf("component" to "Text"))
        assertTrue(A2UITemplateSemantics.isComplete("root", definitions))
        assertFalse(A2UITemplateSemantics.isComplete("root", definitions + ("leaf" to emptyMap())))
    }

    @Test fun scopedConversionLeavesLiteralsAbsolutePathsAndSourceUntouched() {
        val expression = mapOf("@call" to "required", "args" to listOf(A2UIValue.PathBinding("name"), mapOf("@path" to "/global"), A2UIValue.Literal("\${name}")))
        val scoped = engine().scoped(expression, "/items/2") as Map<*, *>
        assertEquals(listOf(mapOf("@path" to "/items/2/name"), mapOf("@path" to "/global"), A2UIValue.Literal("\${name}")), scoped["args"])
        assertTrue((expression["args"] as List<*>)[0] is A2UIValue.PathBinding)
    }

    @Test fun semanticCallReadsCurrentScopedModelInsteadOfStaleItemSnapshot() {
        val engine = engine()
        val model = mapOf("items" to listOf(mapOf("name" to "fresh")))
        val properties = A2UISemanticProperties(engine)
        val diagnostics = mutableListOf<String>()
        val expression = mapOf("@call" to "required", "args" to mapOf("value" to mapOf("@path" to "name")))
        val context = A2UIEvaluationContext(model, mapOf("name" to ""), catalogId = com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID)
        val result = properties.resolve(expression, context, { null }, "/items/0", diagnostics)
        assertEquals(mapOf("valid" to true), result)
        assertTrue(diagnostics.isEmpty())
    }
}
