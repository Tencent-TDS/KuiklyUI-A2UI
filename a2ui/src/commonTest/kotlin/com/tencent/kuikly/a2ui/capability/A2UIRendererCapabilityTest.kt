package com.tencent.kuikly.a2ui.capability

import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.core.views.DivView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIRendererCapabilityTest {
    private fun ids(registry: A2UICapabilityRegistry): List<*> =
        (registry.capabilities().getValue("1.0") as Map<*, *>)["supportedCatalogIds"] as List<*>

    @Test fun globalFunctionsDoNotAddUndeclaredRendererCatalogsButCanBeExplicitlySelected() {
        val id = "test_renderer_function_isolation"
        val functions = com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
        assertTrue(functions.register("shared", "string|sync", id))
        try {
            val renderer = A2UICapabilityRegistry.forRenderer(emptyMap())
            assertFalse(renderer.contains(id))
            assertTrue(ids(renderer).isEmpty())
            val legacy = A2UICapabilityRegistry()
            assertTrue(legacy.contains(id))
            assertTrue(id in ids(legacy))
            renderer.register(id, functions = setOf("shared"))
            assertEquals(id, renderer.resolveFunction("shared", id).catalogId)
            assertEquals(listOf(id), ids(renderer))
        } finally {
            functions.unregister("shared", id)
        }
    }

    @Test fun rendererUsesExactSnapshotAndDoesNotAutoImplementBasicNames() {
        val registry = A2UICapabilityRegistry.forRenderer(mapOf(OFFICIAL_BASIC_CATALOG_ID to setOf("Text"), "business" to setOf("Card")))
        assertTrue(registry.supportsComponent(OFFICIAL_BASIC_CATALOG_ID, "Text"))
        assertTrue(registry.hasComponentImplementation(OFFICIAL_BASIC_CATALOG_ID, "Text"))
        assertFalse(registry.hasComponentImplementation(OFFICIAL_BASIC_CATALOG_ID, "Button"))
        assertTrue(registry.hasComponentImplementation("business", "Card"))
        assertFalse(registry.hasComponentImplementation("business", "Text"))
        assertEquals(listOf("business"), ids(registry))
        registry.register("business", components = setOf("Unimplemented"))
        assertTrue(registry.supportsComponent("business", "Unimplemented"))
        assertFalse(registry.hasComponentImplementation("business", "Unimplemented"))
        assertFalse("business" in ids(registry))
    }

    @Test fun callerMutationAndOtherInstancesDoNotChangeSnapshot() {
        val names = linkedSetOf("Widget")
        val source = linkedMapOf("business" to names as Set<String>)
        val first = A2UICapabilityRegistry.forRenderer(source)
        names.add("Later")
        source["another"] = setOf("Other")
        val second = A2UICapabilityRegistry.forRenderer(mapOf("business" to setOf("Different")))
        assertTrue(first.hasComponentImplementation("business", "Widget"))
        assertFalse(first.hasComponentImplementation("business", "Later"))
        assertFalse(first.contains("another"))
        assertFalse(second.hasComponentImplementation("business", "Widget"))
        assertTrue(second.hasComponentImplementation("business", "Different"))
    }

    @Test fun fullBasicCatalogAdvertisesAndKeepsBuiltinFunctions() {
        val registry = A2UICapabilityRegistry.forRenderer(mapOf(OFFICIAL_BASIC_CATALOG_ID to A2UIStandardCatalog.components,
            KUIKLY_BASIC_CATALOG_ID to A2UIStandardCatalog.components))
        assertEquals(listOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID), ids(registry))
        assertTrue(registry.isBuiltinFunction(OFFICIAL_BASIC_CATALOG_ID, "formatString"))
        assertEquals("formatString", registry.resolveFunction("formatString", OFFICIAL_BASIC_CATALOG_ID).name)
        assertFalse(registry.unregister(OFFICIAL_BASIC_CATALOG_ID))
    }

    @Test fun rendererDoesNotDiscoverGlobalKuiklyViewsOrExtensions() {
        val nativeId = "test_renderer_native_isolation"
        val extensionId = "test_renderer_extension_isolation"
        val extension = A2UIComponentExtension(extensionId, "Widget", "KRTest", emptyMap(), creator = { DivView() })
        A2UICustomViewRegistry.registerCatalog(nativeId, "NativeWidget", "KRNative")
        assertTrue(A2UIExtensionRegistry.register(extension))
        try {
            val legacy = A2UICapabilityRegistry()
            val renderer = A2UICapabilityRegistry.forRenderer(mapOf("renderer" to setOf("Widget")))
            assertTrue(legacy.contains(nativeId))
            assertTrue(legacy.contains(extensionId))
            assertTrue(legacy.hasComponentImplementation(nativeId, "NativeWidget"))
            assertTrue(legacy.hasComponentImplementation(extensionId, "Widget"))
            assertTrue(nativeId in ids(legacy))
            assertTrue(extensionId in ids(legacy))
            for (id in listOf(nativeId, extensionId)) {
                assertFalse(renderer.contains(id))
                assertFalse(id in ids(renderer))
                assertFalse(renderer.hasComponentImplementation(id, "Widget"))
            }
            assertFalse(renderer.supportsComponent(nativeId, "NativeWidget"))
            assertFailsWith<IllegalArgumentException> { renderer.resolve(extensionId, null, A2UIProtocolVersion.V1_0) }
        } finally {
            A2UICustomViewRegistry.unregisterCatalog(nativeId, "NativeWidget")
            A2UIExtensionRegistry.unregister(extensionId, "Widget")
        }
    }

    @Test fun legacyBundledStillSupportsBasicAndDeclaredButUnimplementedNamesAreNotAdvertised() {
        val legacy = A2UICapabilityRegistry.bundled()
        assertTrue(legacy.supportsComponent(OFFICIAL_BASIC_CATALOG_ID, "Button"))
        assertTrue(legacy.hasComponentImplementation(OFFICIAL_BASIC_CATALOG_ID, "Button"))
        assertTrue(OFFICIAL_BASIC_CATALOG_ID in ids(legacy))
        legacy.register("unimplemented", components = setOf("Widget"))
        assertTrue(legacy.supportsComponent("unimplemented", "Widget"))
        assertFalse(legacy.hasComponentImplementation("unimplemented", "Widget"))
        assertFalse("unimplemented" in ids(legacy))
    }

    @Test fun unregisterRemovesDeclaredVisibilityWithoutChangingImplementationSnapshot() {
        val registry = A2UICapabilityRegistry.forRenderer(mapOf("business" to setOf("Widget")))
        assertTrue(registry.unregister("business"))
        assertFalse(registry.contains("business"))
        assertFalse(registry.hasComponentImplementation("business", "Widget"))
        registry.register("business", components = setOf("Widget"))
        assertTrue(registry.hasComponentImplementation("business", "Widget"))
        assertEquals(listOf("business"), ids(registry))
    }

    @Test fun rendererSnapshotValidatesCatalogAndNames() {
        assertFailsWith<IllegalArgumentException> { A2UICapabilityRegistry.forRenderer(mapOf(" " to setOf("Widget"))) }
        assertFailsWith<IllegalArgumentException> { A2UICapabilityRegistry.forRenderer(mapOf("business" to setOf(""))) }
        assertTrue(ids(A2UICapabilityRegistry.forRenderer(emptyMap())).isEmpty())
    }
}
