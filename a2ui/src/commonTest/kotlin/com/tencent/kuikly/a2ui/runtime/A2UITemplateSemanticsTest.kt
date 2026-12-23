package com.tencent.kuikly.a2ui.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UITemplateSemanticsTest {
    @Test fun identityIncludesChildOrdinalsWithoutChangingDataScope() {
        val root = A2UITemplateSemantics.rootScope("/sections", 3)
        val child = A2UITemplateSemantics.childScope(root, 1)
        val nested = A2UITemplateSemantics.itemScope(child, "items", 2)
        assertEquals(A2UITemplateScope("3", "/sections/3", 3), root)
        assertEquals(A2UITemplateScope("3_1", "/sections/3", 3), child)
        assertEquals(A2UITemplateScope("3_1_2", "/sections/3/items/2", 2), nested)
        assertEquals("row__3_1_2", A2UITemplateSemantics.instanceId("row", nested.indexPath))
        assertEquals(2, A2UITemplateSemantics.scopeIndex(nested.scopePath))
    }

    @Test fun absoluteNestedCollectionChangesScopeButPreservesIdentityPrefix() {
        val parent = A2UITemplateSemantics.rootScope("/sections", 1)
        assertEquals(A2UITemplateScope("1_4", "/shared/4", 4), A2UITemplateSemantics.itemScope(parent, "/shared", 4))
        assertEquals(A2UITemplateScope("1_4_0", "/shared/4", 4),
            A2UITemplateSemantics.childScope(A2UITemplateSemantics.itemScope(parent, "/shared", 4), 0))
    }

    @Test fun legacyScopeConcatenationIsNotSilentlyNormalized() {
        val root = A2UITemplateSemantics.rootScope("//items/", 0)
        assertEquals("//items//0", root.scopePath)
        assertEquals("//items//0/./2", A2UITemplateSemantics.itemScope(root, ".", 2).scopePath)
        assertEquals("//shared//2", A2UITemplateSemantics.itemScope(root, "//shared/", 2).scopePath)
        assertEquals("/items/0//2", A2UITemplateSemantics.itemScope(A2UITemplateSemantics.rootScope("/items", 0), "", 2).scopePath)
    }

    @Test fun originalDefinitionIdsContainingSeparatorAreProtected() {
        assertEquals("name__part", A2UITemplateSemantics.originalId("name__part", true, false))
        assertEquals("name__part", A2UITemplateSemantics.originalId("name__part__0_2", false, true))
        assertEquals("name", A2UITemplateSemantics.originalId("name__0", true, true))
        assertEquals("__0", A2UITemplateSemantics.originalId("__0", false, true))
        assertEquals("plain", A2UITemplateSemantics.originalId("plain", false, false))
    }

    @Test fun reuseRequiresSameIndexItemUnchangedInputsAndAvailableRoot() {
        val item = mapOf("value" to "one")
        assertTrue(A2UITemplateSemantics.canReuse(true, item, item.toMap(), true, true))
        assertFalse(A2UITemplateSemantics.canReuse(false, item, item, true, true))
        assertFalse(A2UITemplateSemantics.canReuse(true, item, mapOf("value" to "two"), true, true))
        assertFalse(A2UITemplateSemantics.canReuse(true, item, item, false, true))
        assertFalse(A2UITemplateSemantics.canReuse(true, item, item, true, false))
    }

    @Test fun scopeIndexUsesInnermostSegmentAndKeepsLegacyParsing() {
        assertEquals(7, A2UITemplateSemantics.scopeIndex("/sections/1/items/7"))
        assertEquals(1, A2UITemplateSemantics.scopeIndex("/items/01"))
        assertNull(A2UITemplateSemantics.scopeIndex("/items/"))
        assertNull(A2UITemplateSemantics.scopeIndex("/items/name"))
        assertNull(A2UITemplateSemantics.scopeIndex(""))
    }

    @Test fun inlineBindingUsesBareWireFieldsOnly() {
        assertEquals("/items" to "row", A2UITemplateSemantics.inlineBinding(mapOf("children" to mapOf("path" to "/items", "componentId" to "row"))))
        assertNull(A2UITemplateSemantics.inlineBinding(mapOf("children" to listOf("row"))))
        assertNull(A2UITemplateSemantics.inlineBinding(mapOf("children" to mapOf("@path" to "/items", "componentId" to "row"))))
        assertNull(A2UITemplateSemantics.inlineBinding(mapOf("children" to mapOf("path" to "/items"))))
    }

    @Test fun inputCollectionPreservesTraversalOrderAndAbsoluteReadsOnly() {
        val definitions = linkedMapOf<String, Map<String, Any?>>(
            "root" to mapOf("component" to "Column", "children" to listOf("nested", "leaf", "missing")),
            "nested" to mapOf("component" to "List", "children" to mapOf("componentId" to "row", "path" to "/items")),
            "row" to mapOf("component" to "Text"),
            "leaf" to mapOf("component" to "Text"),
        )
        val reads = mutableListOf<String>()
        val inputs = A2UITemplateSemantics.inputs("root", definitions,
            dataPaths = { definition -> when (definition) {
                definitions["root"] -> linkedSetOf("/config", "relative")
                definitions["row"] -> linkedSetOf("/shared", "/config")
                else -> emptySet()
            } }, readRoot = { reads.add(it); "value:$it" })
        assertEquals(listOf("root", "nested", "row", "leaf"), inputs.definitions.keys.toList())
        assertEquals(listOf("/config", "/shared", "/items"), reads)
        assertEquals(reads, inputs.rootValues.keys.toList())
        assertEquals("value:/items", inputs.rootValues["/items"])
        assertEquals(4, definitions.size)
    }

    @Test fun inputCollectionTerminatesOnCyclesAndToleratesMissingDefinitions() {
        val definitions = mapOf<String, Map<String, Any?>>(
            "a" to mapOf("children" to listOf("b")), "b" to mapOf("child" to "a"))
        val inputs = A2UITemplateSemantics.inputs("a", definitions, { emptySet() }, { error("Unexpected read") })
        assertEquals(listOf("a", "b"), inputs.definitions.keys.toList())
        assertTrue(inputs.rootValues.isEmpty())
        assertTrue(A2UITemplateSemantics.inputs("missing", definitions, { emptySet() }, { null }).definitions.isEmpty())
    }
}
