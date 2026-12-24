package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.*
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.*

class A2UISessionTransactionTest {
    @Test fun atomicRestoresDeepFactsSubscriptionsLifecycleAndCancelsUncommittedEffects() {
        val session = A2UIRuntimeSession(A2UICapabilityRegistry.bundled(), { 0L }, { it() })
        session.model.surfaceId = "s"
        session.model.replaceData(mapOf("items" to listOf(mapOf("name" to "old"))), A2UIUpdateOrigin.WIRE)
        session.reactive.registerPath("root", "/items/0/name")
        val identity = A2UIInstanceIdentity("Text", OFFICIAL_BASIC_CATALOG_ID, null, null, null, null)
        val handle = session.instances.acquire("root", identity)
        var sent = 0
        assertFailsWith<IllegalArgumentException> {
            session.atomic {
                session.model.write("/items/0/name", "partial", A2UIUpdateOrigin.WIRE)
                session.reactive.reset()
                session.instances.clear()
                session.effects.submit { sent++ }
                throw IllegalArgumentException("reject")
            }
        }
        assertEquals("old", session.model.read("/items/0/name"))
        assertSame(handle, session.instances.current("root"))
        assertEquals(setOf("root"), session.reactive.impact(A2UIDataChange(setOf("/items/0/name"), A2UIUpdateOrigin.WIRE)).components)
        assertEquals(0, sent)
        session.atomic { session.model.write("/items/0/name", "committed", A2UIUpdateOrigin.WIRE); session.effects.submit { sent++ } }
        assertEquals("committed", session.model.read("/items/0/name")); assertEquals(1, sent)
    }

    @Test fun oldWriterTokenAndModelSurviveFailureAfterEarlierComponentWasRebound() {
        val catalog = "convergence.writer"
        val descriptor = A2UIComponentExtension(catalog, "Editor", "ConvergenceEditor", emptyMap(), mapOf("name" to "string")) { error("No View is constructed") }
        assertTrue(A2UIExtensionRegistry.register(descriptor))
        try {
            val adapter = A2UIProtocolAdapter(A2UICapabilityRegistry.bundled()).apply { strictV10 = true }
            val errors = mutableListOf<Map<String, Any?>>()
            adapter.onProtocolError = { errors.add(it) }
            fun editor(pointer: String) = mapOf("id" to "editor", "component" to "Editor", "@catalogId" to catalog, "name" to mapOf("@path" to pointer))
            val nodes = listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("editor", "bad")), editor("/name"),
                mapOf("id" to "bad", "component" to "Text", "text" to "ok"))
            fun command(kind: String, payload: Map<String, Any?>) = mapOf("version" to "1.0", kind to payload)
            val created = adapter.convertMessage(command("createSurface", mapOf("surfaceId" to "s", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
                "components" to nodes, "dataModel" to mapOf("name" to "old", "other" to "other"))))
            val tag = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "ConvergenceEditor" }.tag
            val token = adapter.getCustomPropertyBindingTokens(tag).getValue("name")
            val before = adapter.protocolFacts()
            val invalid = listOf(editor("/other"), mapOf("id" to "bad", "component" to "Text", "text" to mapOf("@path" to "/bad~2")))
            assertTrue(adapter.convertMessage(command("updateComponents", mapOf("surfaceId" to "s", "components" to invalid))).isEmpty())
            assertEquals(1, errors.size); assertEquals(before, adapter.protocolFacts())
            assertEquals(token, adapter.getCustomPropertyBindingTokens(tag).getValue("name"))
            assertNotNull(adapter.updateCustomPropertyValue(tag, "name", "written", token))
            assertEquals("written", adapter.protocolFacts().model["name"])
            assertEquals("other", adapter.protocolFacts().model["other"])
            adapter.reset()
            assertNull(adapter.updateCustomPropertyValue(tag, "name", "stale", token))
        } finally { A2UIExtensionRegistry.unregister(catalog, "Editor") }
    }

    @Test fun instanceRegistryRetiresReplacementsButKeepsBindingEditsAndRollbackHandles() {
        val registry = A2UIInstanceLifecycle()
        val a = A2UIInstanceIdentity("TextField", "catalog", "parent", "/items/0", "inputs", mapOf("name" to "a"))
        val first = registry.acquire("input", a)
        assertSame(first, registry.acquire("input", a.copy(item = mapOf("name" to "b")), true))
        val restore = registry.checkpoint()
        val replaced = registry.acquire("input", a.copy(component = "Text"))
        assertNotSame(first, replaced)
        restore(); assertSame(first, registry.current("input"))
        val moved = registry.acquire("input", a.copy(parent = "another"))
        assertNotSame(first, moved); assertNotSame(replaced, moved)
        registry.retain(emptySet()); assertNull(registry.current("input"))
        assertNotSame(first, registry.acquire("input", a))
    }

    @Test fun nestedSavepointsCommitEffectsOnlyOnceAndDiscardFailedCandidates() {
        val session = A2UIRuntimeSession(A2UICapabilityRegistry.bundled(), { 0L }, { it() })
        val emitted = mutableListOf<String>()
        session.atomic {
            session.effects.submit { emitted.add("outer") }
            session.atomic {
                session.model.write("/name", "nested", A2UIUpdateOrigin.BINDING)
                session.effects.submit { emitted.add("nested") }
            }
            assertEquals("nested", session.model.read("/name")); assertTrue(emitted.isEmpty())
            assertFailsWith<IllegalArgumentException> {
                session.atomic {
                    session.model.write("/name", "failed", A2UIUpdateOrigin.BINDING)
                    session.effects.submit { emitted.add("failed") }
                    throw IllegalArgumentException("reject nested")
                }
            }
            assertEquals("nested", session.model.read("/name"))
            session.effects.submit { emitted.add("last") }
        }
        assertEquals(listOf("outer", "nested", "last"), emitted)
        assertFailsWith<IllegalArgumentException> {
            session.atomic {
                session.atomic {
                    session.model.write("/name", "candidate", A2UIUpdateOrigin.BINDING)
                    session.effects.submit { emitted.add("candidate") }
                }
                throw IllegalArgumentException("reject outer")
            }
        }
        assertEquals("nested", session.model.read("/name"))
        assertEquals(listOf("outer", "nested", "last"), emitted)
    }

    @Test fun templateSnapshotsHaveOneOwnerAndClearOrRollbackWithoutReplacingTheirReferences() {
        val groups = A2UITemplateMaterializations()
        val generated = mutableListOf("row__0")
        val rows = mutableMapOf(0 to mutableListOf("row__0"))
        val items = mutableMapOf<Int, Any?>(0 to mapOf("name" to "old"))
        var inputs: String? = "definition"
        groups.own("root", A2UITemplateMaterialization(generated, rows, items, { inputs }, { inputs = it }))
        val restore = groups.checkpoint()
        generated.add("row__1"); rows[0]!!.clear(); items[0] = mapOf("name" to "bad"); inputs = "changed"
        groups.clear(); restore()
        assertEquals(listOf("row__0"), generated); assertEquals(listOf("row__0"), rows[0]?.toList()); assertEquals(mapOf("name" to "old"), items[0]); assertEquals("definition", inputs)
        groups.retain(emptySet())
        assertTrue(generated.isEmpty()); assertTrue(rows.isEmpty()); assertTrue(items.isEmpty()); assertNull(inputs)
    }
}
