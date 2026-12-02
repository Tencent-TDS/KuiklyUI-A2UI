package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.catalog.A2UICatalogRegistry
import com.tencent.kuikly.a2ui.catalog.A2UICatalogException
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UICatalogIdentityIntegrationTest {
    private fun registry(): A2UICatalogRegistry = A2UICatalogRegistry().apply {
        register("""{"catalogId":"test","protocolVersion":"1.0","components":{"Text":{"type":"object","properties":{"component":{"const":"Text"},"text":{"type":"string"}},"required":["component","text"]}},"functions":{},"${'$'}defs":{"anyComponent":{"oneOf":[{"${'$'}ref":"#/components/Text"}]},"anyFunction":{"not":{}}}}""")
    }

    private fun create(catalogId: String? = "test") = mapOf(
        "version" to "1.0",
        "createSurface" to linkedMapOf<String, Any?>("surfaceId" to "s").apply {
            if (catalogId != null) put("catalogId", catalogId)
        },
    )

    private fun components(explicitId: String? = null) = mapOf(
        "version" to "1.0",
        "updateComponents" to mapOf(
            "surfaceId" to "s",
            "components" to listOf(linkedMapOf<String, Any?>("id" to "root", "component" to "Text", "text" to "OK").apply {
                if (explicitId != null) put("@catalogId", explicitId)
            }),
        ),
    )

    @Test fun unknownDefaultDoesNotCreateSurface() {
        val adapter = A2UIProtocolAdapter(registry())
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        assertTrue(adapter.convertMessage(create("unknown")).isEmpty())
        assertEquals("", adapter.surfaceId)
        assertEquals("VALIDATION_FAILED", errors.single()["code"])
    }

    @Test fun explicitUnknownDoesNotFallbackToDefault() {
        val adapter = A2UIProtocolAdapter(registry())
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        adapter.convertMessage(create())
        assertTrue(adapter.convertMessage(components("unknown")).isEmpty())
        assertEquals(1, errors.size)
        assertTrue(adapter.convertMessage(components()).any { it.type == A2UIMessageType.CREATE_COMPONENT })
    }

    @Test fun singleRegisteredCatalogDoesNotBecomeDefault() {
        val adapter = A2UIProtocolAdapter(registry())
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        adapter.convertMessage(create(null))
        assertTrue(adapter.convertMessage(components()).isEmpty())
        assertEquals(1, errors.size)
        assertTrue(adapter.convertMessage(components("test")).any { it.type == A2UIMessageType.CREATE_COMPONENT })
    }

    @Test fun updateWithoutSurfaceFails() {
        val adapter = A2UIProtocolAdapter(registry())
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        assertTrue(adapter.convertMessage(components("test")).isEmpty())
        assertEquals("INTEGRITY_ERROR", errors.single()["code"])
    }

    @Test fun inlineUnknownCatalogDoesNotCommitSurface() {
        val adapter = A2UIProtocolAdapter(registry())
        val errors = mutableListOf<Map<String, Any?>>()
        adapter.onProtocolError = { errors.add(it) }
        val componentPayload = components("unknown")["updateComponents"] as Map<*, *>
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "s", "catalogId" to "test", "components" to componentPayload["components"],
        )))
        assertEquals("", adapter.surfaceId)
        assertEquals(1, errors.size)
    }

    private class GraphFixture(
        textConstraint: String = "",
        columnConstraint: String = "",
        val catalogId: String = "graph",
    ) {
        val registry = A2UICatalogRegistry().apply {
            register("""{"catalogId":"$catalogId","protocolVersion":"1.0","components":{
                "Column":{"type":"object","properties":{"component":{"const":"Column"},"children":{"${'$'}ref":"common_types.json#/${'$'}defs/ChildList"},"slot":{"${'$'}ref":"common_types.json#/${'$'}defs/Child"}},"required":["component"]$columnConstraint},
                "Text":{"type":"object","properties":{"component":{"const":"Text"},"text":{"type":"string"}},"required":["component","text"]$textConstraint},
                "Modal":{"type":"object","properties":{"component":{"const":"Modal"},"trigger":{"${'$'}ref":"common_types.json#/${'$'}defs/Child"},"content":{"${'$'}ref":"common_types.json#/${'$'}defs/Child"}},"required":["component","trigger","content"]}
            },"functions":{},"${'$'}defs":{"anyComponent":{"oneOf":[{"${'$'}ref":"#/components/Column"},{"${'$'}ref":"#/components/Text"},{"${'$'}ref":"#/components/Modal"}]},"anyFunction":{"not":{}}}}""")
        }
        val model = A2UISurfaceModel().apply { this.catalogId = this@GraphFixture.catalogId }
        val decoder = A2UIProtocolDecoder { model.surfaceId }.apply {
            strictV10 = true
            decode(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to emptyList<Any?>())))
        }
        init { model.surfaceId = "s" }
        val projection = A2UIComponentProjection(model, decoder, A2UIValueEngine(decoder, registry), A2UIReactiveEngine(), A2UIInteractionState(), registry)
        fun update(vararg definitions: Map<String, Any?>): List<A2UIMessage> {
            val messages = projection.handleUpdateComponents(mapOf("surfaceId" to "s", "components" to definitions.toList()))
            return projection.commitBatch(A2UIProjectionBatch(messages))
        }
        fun column(id: String = "root", children: List<String> = emptyList()) = mapOf<String, Any?>("id" to id, "component" to "Column", "children" to children)
        fun text(id: String = "text") = mapOf<String, Any?>("id" to id, "component" to "Text", "text" to "OK")
    }

    @Test fun invalidMemberAndExplicitCatalogDoNotAllocateOrRemember() {
        val f = GraphFixture()
        for (definition in listOf(
            f.text("root") + mapOf("component" to "Missing"),
            f.text("root") + mapOf("@catalogId" to "missing"),
            f.text("root") + mapOf("@catalogId" to ""),
            f.text("root") + mapOf("text" to 7),
        )) {
            assertFailsWith<A2UICatalogException> { f.update(definition) }
            assertTrue(f.model.definitions.isEmpty())
            assertTrue(f.model.componentCatalogs.isEmpty())
            assertTrue(f.projection.idToTag.isEmpty())
            assertEquals(1, f.projection.nextTag)
        }
        assertEquals(1, f.update(f.text("root")).single { it.type == A2UIMessageType.CREATE_COMPONENT }.tag)
    }

    @Test fun nullConstraintsAreUnconstrainedButEmptyConstraintsDeny() {
        val unrestricted = GraphFixture()
        assertEquals(2, unrestricted.update(unrestricted.column(children = listOf("text")), unrestricted.text()).count { it.type == A2UIMessageType.CREATE_COMPONENT })
        val noParents = GraphFixture(textConstraint = ",\"allowedParents\":[]")
        assertFailsWith<A2UICatalogException> { noParents.update(noParents.column(children = listOf("text")), noParents.text()) }
        assertTrue(noParents.model.definitions.isEmpty())
        val noChildren = GraphFixture(columnConstraint = ",\"allowedChildren\":[]")
        assertFailsWith<A2UICatalogException> { noChildren.update(noChildren.column(children = listOf("text")), noChildren.text()) }
        assertTrue(noChildren.projection.idToTag.isEmpty())
    }

    @Test fun pendingNonRootDoesNotPretendToHaveSurfaceParent() {
        val f = GraphFixture(textConstraint = ",\"allowedParents\":[\"Column\"]")
        assertTrue(f.update(f.text()).isEmpty())
        assertFalse(f.projection.isMaterialized("text"))
        assertTrue(f.model.definitions.containsKey("text"))
        val connected = f.update(f.column(children = listOf("text")))
        val text = connected.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" }
        assertEquals(f.projection.idToTag["root"], text.parentTag)
        assertEquals("root", f.model.originalParents["text"])
    }

    @Test fun laterChildUsesPersistentParentAndSchemaDrivenSlot() {
        val f = GraphFixture(textConstraint = ",\"allowedParents\":[\"Column\"]")
        f.update(f.column() + mapOf("slot" to "text"))
        val child = f.update(f.text()).single { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertEquals(f.projection.idToTag["root"], child.parentTag)
        assertEquals("root", f.model.currentParents["text"])
        assertEquals("root", f.model.originalParents["text"])
    }

    @Test fun reparentRemovesOldPlacementAndRecreatesUnderNewParent() {
        val f = GraphFixture(textConstraint = ",\"allowedParents\":[\"Column\"]")
        f.update(f.column(children = listOf("left", "right")), f.column("left", listOf("text")), f.column("right"), f.text())
        val textTag = f.projection.idToTag.getValue("text")
        val moved = f.update(f.column("left"), f.column("right", listOf("text")))
        val removal = moved.single { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == textTag }
        val creation = moved.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == textTag }
        assertTrue(moved.indexOf(removal) < moved.indexOf(creation))
        assertEquals(f.projection.idToTag["right"], creation.parentTag)
        assertEquals("right", f.model.originalParents["text"])
        f.update(f.column("right"))
        assertNull(f.model.originalParents["text"])
        assertFalse(f.projection.isMaterialized("text"))
    }

    @Test fun invalidParentCannotRenderDescendantsAndCannotReplaceValidGraph() {
        val f = GraphFixture(columnConstraint = ",\"allowedParents\":[\"Surface\"]")
        assertFailsWith<A2UICatalogException> {
            f.update(f.column(children = listOf("parent")), f.column("parent", listOf("text")), f.text())
        }
        assertTrue(f.projection.idToTag.isEmpty())
        f.update(f.column(children = listOf("text")), f.text())
        val previous = f.model.definitions.toMap()
        assertFailsWith<A2UICatalogException> { f.update(f.column(children = listOf("root"))) }
        assertEquals(previous, f.model.definitions)
        assertEquals("root", f.model.originalParents["text"])
    }

    @Test fun catalogQualifiedSameNameIsPreservedForTemplates() {
        val f = GraphFixture(catalogId = "graph-template")
        A2UICustomViewRegistry.registerCatalog(f.catalogId, "Text", "GraphCustomText")
        try {
            f.model.write("items", listOf(mapOf("name" to "one")), A2UIUpdateOrigin.WIRE)
            val messages = f.update(
                f.column() + mapOf("children" to mapOf("path" to "/items", "componentId" to "template")),
                f.text("template"),
            )
            val templateTag = f.projection.idToTag.getValue("template__0")
            assertEquals("GraphCustomText", messages.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == templateTag }.viewName)
            assertFalse(f.projection.isMaterialized("template"))
        } finally {
            A2UICustomViewRegistry.unregisterCatalog(f.catalogId, "Text")
        }
    }

    @Test fun unboundCatalogComponentDoesNotFallbackToGlobalName() {
        val f = GraphFixture()
        f.registry.register("""{"catalogId":"unbound","protocolVersion":"1.0","components":{"Widget":{"type":"object","properties":{"component":{"const":"Widget"}},"required":["component"]}},"functions":{},"${'$'}defs":{"anyComponent":{"oneOf":[{"${'$'}ref":"#/components/Widget"}]},"anyFunction":{"not":{}}}}""")
        A2UICustomViewRegistry.register("Widget")
        try {
            assertFailsWith<A2UICatalogException> {
                f.update(mapOf("id" to "root", "component" to "Widget", "@catalogId" to "unbound"))
            }
            assertTrue(f.projection.idToTag.isEmpty())
            assertTrue(f.model.definitions.isEmpty())
        } finally {
            A2UICustomViewRegistry.unregister("Widget")
        }
    }

    @Test fun inlineCandidateGraphUsesExplicitDefaultWithoutMutatingOldSurface() {
        val f = GraphFixture()
        f.model.catalogId = "previous"
        f.model.rememberDefinition("old", mapOf("id" to "old", "component" to "Missing"))
        val graph = f.projection.prevalidateComponentGraph(listOf(f.column()), f.catalogId, emptyMap())
        assertEquals(setOf("root"), graph.definitions.keys)
        assertEquals("previous", f.model.catalogId)
        assertEquals(setOf("old"), f.model.definitions.keys)
        assertTrue(f.projection.idToTag.isEmpty())
        assertFailsWith<A2UICatalogException> {
            f.projection.prevalidateComponentGraph(listOf(f.column(children = listOf("root"))), f.catalogId, emptyMap())
        }
        assertEquals(setOf("old"), f.model.definitions.keys)
    }

    @Test fun templateConstraintsAreValidatedBeforeAnyInstanceOrRootIsAllocated() {
        val f = GraphFixture(textConstraint = ",\"allowedParents\":[]")
        f.model.write("items", listOf(mapOf("value" to "one")), A2UIUpdateOrigin.WIRE)
        assertFailsWith<A2UICatalogException> {
            f.update(f.column() + mapOf("children" to mapOf("path" to "/items", "componentId" to "template")), f.text("template"))
        }
        assertTrue(f.projection.idToTag.isEmpty())
        assertTrue(f.projection.childListBindings.isEmpty())
        assertEquals(1, f.projection.nextTag)
        assertEquals(listOf(mapOf("value" to "one")), f.model.read("items"))
    }

    @Test fun differentCatalogBindingsDoNotShareNativeIdentity() {
        val first = GraphFixture(catalogId = "graph-first")
        val second = GraphFixture(catalogId = "graph-second")
        A2UICustomViewRegistry.registerCatalog(first.catalogId, "Text", "GraphFirstText")
        A2UICustomViewRegistry.registerCatalog(second.catalogId, "Text", "GraphSecondText")
        try {
            assertEquals("GraphFirstText", first.update(first.text("root")).single { it.type == A2UIMessageType.CREATE_COMPONENT }.viewName)
            assertEquals("GraphSecondText", second.update(second.text("root")).single { it.type == A2UIMessageType.CREATE_COMPONENT }.viewName)
        } finally {
            A2UICustomViewRegistry.unregisterCatalog(first.catalogId, "Text")
            A2UICustomViewRegistry.unregisterCatalog(second.catalogId, "Text")
        }
    }

    @Test fun removingChildListBindingRemovesAllOldInstances() {
        val f = GraphFixture()
        f.model.write("items", listOf(mapOf("name" to "one"), mapOf("name" to "two")), A2UIUpdateOrigin.WIRE)
        f.update(f.column() + mapOf("children" to mapOf("path" to "/items", "componentId" to "template")), f.text("template"))
        val oldTags = listOf(f.projection.idToTag.getValue("template__0"), f.projection.idToTag.getValue("template__1"))
        val updated = f.update(f.column())
        assertEquals(oldTags.toSet(), updated.filter { it.type == A2UIMessageType.REMOVE_COMPONENT }.map { it.tag }.toSet())
        assertTrue(f.projection.childListBindings.isEmpty())
        assertFalse(f.projection.idToTag.containsKey("template__0"))
        assertFalse(f.projection.idToTag.containsKey("template__1"))
        assertTrue(oldTags.none(f.projection.materialization::contains))
    }

    @Test fun modalContentConstraintsRejectBeforeAnyTagIsAllocated() {
        val f = GraphFixture(textConstraint = ",\"allowedParents\":[\"Column\"]")
        assertFailsWith<A2UICatalogException> {
            f.update(f.column(children = listOf("modal")),
                mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "content"),
                f.text("trigger"), f.text("content"))
        }
        assertTrue(f.model.definitions.isEmpty())
        assertTrue(f.projection.idToTag.isEmpty())
        assertTrue(f.projection.modalDefinitions.isEmpty())
    }

    @Test fun modalWaitsForMissingDescendantAndOnlyExpandsScopedTemplate() {
        val f = GraphFixture()
        f.model.write("items", listOf(mapOf("value" to "one")), A2UIUpdateOrigin.WIRE)
        val inline = f.column("content") + mapOf("children" to mapOf("path" to "/items", "componentId" to "template"))
        f.update(f.column(children = listOf("modal")),
            mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "content"),
            f.text("trigger"), inline)
        val nextTag = f.projection.nextTag
        assertTrue(f.projection.renderModalOpen("modal").isEmpty())
        assertEquals(nextTag, f.projection.nextTag)
        f.update(f.text("template"))
        val opened = f.projection.renderModalOpen("modal")
        assertFalse(opened.any { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == f.projection.idToTag["template"] })
        assertEquals(1, opened.count { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == f.projection.idToTag["template__0"] })
    }

    @Test fun changingOpenModalRebuildsContentWithUpdatedParentRelationships() {
        val f = GraphFixture()
        f.update(f.column(children = listOf("modal")),
            mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "content"),
            f.text("trigger"), f.column("content", listOf("text")), f.text())
        val opened = f.projection.renderModalOpen("modal")
        f.projection.commitBatch(A2UIProjectionBatch(opened))
        val oldWindow = opened.single { it.viewName == "KRModalView" }.tag
        val updated = f.update(f.column("content", listOf("replacement")), f.text("replacement"))
        assertTrue(updated.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == oldWindow })
        val newWindow = updated.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRModalView" }
        assertTrue(newWindow.tag != oldWindow)
        val replacement = updated.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == f.projection.idToTag["replacement"] }
        assertEquals(f.projection.idToTag["content"], replacement.parentTag)
        assertEquals("content", f.model.originalParents["replacement"])
        assertNull(f.model.originalParents["text"])
        assertFalse(f.projection.isMaterialized("text"))
    }

    @Test fun resetClearsSurfaceDefinitionsParentsVariantsAndCatalogs() {
        val f = GraphFixture()
        f.update(f.column(children = listOf("text")), f.text())
        f.model.rememberVariant("text", "old")
        f.model.reset()
        assertTrue(f.model.definitions.isEmpty())
        assertTrue(f.model.originalParents.isEmpty())
        assertTrue(f.model.currentParents.isEmpty())
        assertTrue(f.model.variants.isEmpty())
        assertTrue(f.model.componentCatalogs.isEmpty())
    }
}
