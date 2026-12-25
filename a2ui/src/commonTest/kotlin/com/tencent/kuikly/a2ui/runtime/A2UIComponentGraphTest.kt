package com.tencent.kuikly.a2ui.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIComponentGraphTest {
    private fun node(id: String, type: String = "Text", vararg props: Pair<String, Any?>): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to id, "component" to type).apply { putAll(props) }

    private fun build(
        batch: List<*>,
        existing: Map<String, Map<String, Any?>> = emptyMap(),
        implementations: Map<String, Set<String>> = mapOf("test" to setOf("Text", "Column", "List", "Button", "Tabs", "Modal")),
    ): A2UIComponentGraph = A2UIComponentGraphBuilder.build(
        batch, existing,
        resolveCatalog = { definition ->
            val selected = definition["@catalogId"] as? String ?: "test"
            require(selected in implementations) { "Unknown catalog '$selected'" }
            selected
        },
        hasImplementation = { catalog, type -> type in implementations.getValue(catalog) },
    )

    @Test
    fun mergesDefinitionsWithoutReorderingOrMutatingInputs() {
        val root = node("root", "Column", "children" to listOf("child"))
        val previous = linkedMapOf("root" to root, "child" to node("child", "Text", "text" to "old"))
        val snapshot = previous.toMap()
        val replacement = node("child", "Text", "text" to "new")
        val batch = listOf(null, "ignored", mapOf("id" to 7), replacement, node("pending"))
        val graph = build(batch, previous)
        assertEquals(listOf("root", "child", "pending"), graph.definitions.keys.toList())
        assertEquals(replacement, graph.definitions["child"])
        assertEquals(snapshot, previous)
        assertEquals(setOf("root", "child"), graph.reachableIds)
        assertEquals(mapOf("child" to "root"), graph.parents)
    }

    @Test
    fun duplicateIdsUseLastDefinitionAndKeepFirstPosition() {
        val graph = build(listOf(node("root", "Column", "children" to listOf("child")),
            node("child", "Text", "text" to "first"), node("pending"), node("child", "Text", "text" to "last")))
        assertEquals(listOf("root", "child", "pending"), graph.definitions.keys.toList())
        assertEquals("last", graph.definitions.getValue("child")["text"])
    }

    @Test
    fun childReferencesPreserveOrderAndRemoveDuplicates() {
        assertEquals(listOf("first", "second", "third"), componentChildReferences(node("root", "Column",
            "children" to listOf("first", 7, "second", "first"), "child" to "third")))
        assertEquals(listOf("template"), componentChildReferences(node("root", "List",
            "children" to mapOf("componentId" to "template", "path" to "/items"))))
        assertEquals(listOf("first", "second"), componentChildReferences(node("root", "Tabs",
            "tabs" to listOf(mapOf("child" to "first"), "ignored", mapOf("child" to "second"), mapOf("child" to "first")))))
        assertEquals(listOf("trigger", "content"), componentChildReferences(node("modal", "Modal",
            "trigger" to "trigger", "content" to "content")))
        val graph = build(listOf(node("root", "Column", "children" to listOf("first", "second", "first")), node("first"), node("second")))
        assertEquals(mapOf("first" to 0, "second" to 1), graph.childOrder)
    }

    @Test
    fun pendingReferencesRemainAttachedUntilDefinitionArrives() {
        val initial = build(listOf(node("root", "Column", "children" to listOf("later"))))
        assertEquals("root", initial.parents["later"])
        assertEquals(setOf("root"), initial.reachableIds)
        val next = build(listOf(node("later")), initial.definitions)
        assertEquals(setOf("root", "later"), next.reachableIds)
        assertEquals("root", next.parents["later"])
        assertFalse("later" in initial.definitions)
    }

    @Test
    fun templatesAndTabsParticipateInGraphValidation() {
        val graph = build(listOf(node("root", "Column", "children" to listOf("list", "tabs")),
            node("list", "List", "children" to mapOf("componentId" to "template", "path" to "/items")),
            node("template"), node("tabs", "Tabs", "tabs" to listOf(mapOf("title" to "one", "child" to "tabContent"))), node("tabContent")))
        assertEquals("list", graph.parents["template"])
        assertEquals("tabs", graph.parents["tabContent"])
        assertEquals(graph.definitions.keys, graph.reachableIds)
    }

    @Test
    fun canonicalRootCannotHaveParent() {
        val error = assertFailsWith<IllegalArgumentException> {
            build(listOf(node("root", "Column", "children" to listOf("root"))))
        }
        assertEquals("Canonical root cannot have a component parent", error.message)
    }

    @Test
    fun multipleParentsFailWithoutReplacingPreviousGraph() {
        val previous = linkedMapOf("root" to node("root", "Column", "children" to listOf("left", "right")),
            "left" to node("left", "Column", "children" to listOf("child")), "right" to node("right", "Column"), "child" to node("child"))
        val snapshot = previous.toMap()
        val error = assertFailsWith<IllegalArgumentException> {
            build(listOf(node("right", "Column", "children" to listOf("child"))), previous)
        }
        assertEquals("Component 'child' has multiple parents 'left' and 'right'", error.message)
        assertEquals(snapshot, previous)
    }

    @Test
    fun disconnectedCyclesAreRejectedEvenWithoutRootReachability() {
        val error = assertFailsWith<IllegalArgumentException> {
            build(listOf(node("root"), node("a", "Column", "children" to listOf("b")), node("b", "Column", "children" to listOf("a"))))
        }
        assertEquals("Component reference cycle at 'a'", error.message)
        assertTrue(build(listOf(node("pending"))).reachableIds.isEmpty())
    }

    @Test
    fun modalTriggerKeepsItsExistingParent() {
        val graph = build(listOf(node("root", "Column", "children" to listOf("trigger", "modal")), node("trigger", "Button"),
            node("modal", "Modal", "trigger" to "trigger", "content" to "content"), node("content")))
        assertEquals("root", graph.parents["trigger"])
        assertEquals(0, graph.childOrder["trigger"])
        assertEquals("modal", graph.parents["content"])
        assertEquals(1, graph.childOrder["content"])
        assertEquals(graph.definitions.keys, graph.reachableIds)
    }

    @Test
    fun modalTriggerWithoutParentIsAttachedToModal() {
        val graph = build(listOf(node("root", "Column", "children" to listOf("modal")),
            node("modal", "Modal", "trigger" to "trigger", "content" to "content"), node("trigger"), node("content")))
        assertEquals("modal", graph.parents["trigger"])
        assertEquals(0, graph.childOrder["trigger"])
        assertEquals(graph.definitions.keys, graph.reachableIds)
    }

    @Test
    fun modalTriggerReferenceStillParticipatesInCycleChecks() {
        val error = assertFailsWith<IllegalArgumentException> {
            build(listOf(node("root", "Column", "children" to listOf("trigger")),
                node("trigger", "Column", "children" to listOf("modal")), node("modal", "Modal", "trigger" to "trigger")))
        }
        assertEquals("Component reference cycle at 'trigger'", error.message)
    }

    @Test
    fun implementationsAreQueriedByExactCatalogWithoutGlobalFallback() {
        val implementations = mapOf("test" to setOf("Text"), "business" to setOf("Widget"))
        val graph = build(listOf(node("root", "Widget", "@catalogId" to "business")), implementations = implementations)
        assertEquals("business", graph.catalogIds["root"])
        val error = assertFailsWith<IllegalArgumentException> {
            build(listOf(node("root", "Widget")), implementations = implementations)
        }
        assertEquals("Component 'Widget' has no implementation in 'test'", error.message)
    }

    @Test
    fun resolvesCatalogBeforeSkippingMissingComponentType() {
        val calls = mutableListOf<String>()
        val graph = A2UIComponentGraphBuilder.build(listOf(mapOf("id" to "pending")), emptyMap(),
            resolveCatalog = { calls.add(it.getValue("id") as String); "test" },
            hasImplementation = { _, _ -> error("No component type was supplied") })
        assertEquals(listOf("pending"), calls)
        assertEquals(setOf("pending"), graph.definitions.keys)
        assertTrue(graph.catalogIds.isEmpty())
        val error = assertFailsWith<IllegalArgumentException> {
            build(listOf(mapOf("id" to "pending", "@catalogId" to "missing")))
        }
        assertEquals("Unknown catalog 'missing'", error.message)
    }

    @Test
    fun independentBuildsDoNotShareCatalogOrGraphState() {
        val first = build(listOf(node("root", "Column", "children" to listOf("child")), node("child")))
        val second = build(listOf(node("root", "Widget", "@catalogId" to "business")),
            implementations = mapOf("test" to setOf("Text"), "business" to setOf("Widget")))
        assertEquals(setOf("root", "child"), first.definitions.keys)
        assertEquals(setOf("root"), second.definitions.keys)
        assertEquals("test", first.catalogIds["root"])
        assertEquals("business", second.catalogIds["root"])
        assertEquals(mapOf("child" to "root"), first.parents)
        assertTrue(second.parents.isEmpty())
    }
}
