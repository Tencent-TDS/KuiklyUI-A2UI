package com.tencent.kuikly.a2ui.function

import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UICatalogMultiplexTest {
    @BeforeTest fun setup() {
        A2UICustomFunctionRegistry.clearAll()
        A2UICustomViewRegistry.clearAll()
    }

    @AfterTest fun teardown() {
        A2UICustomFunctionRegistry.clearAll()
        A2UICustomViewRegistry.clearAll()
    }

    @Test fun customFunction_catalogQualifiedLookupTakesPrecedence() {
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor(
            "formatPhone", A2UIFunctionReturnType.STRING, A2UIFunctionInvokeMode.SYNC, "a"))
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor(
            "formatPhone", A2UIFunctionReturnType.BOOLEAN, A2UIFunctionInvokeMode.SYNC, "b"))
        assertEquals(A2UIFunctionReturnType.STRING, A2UICustomFunctionRegistry.lookupExact("formatPhone", "a")?.returnType)
        assertEquals(A2UIFunctionReturnType.BOOLEAN, A2UICustomFunctionRegistry.lookupExact("formatPhone", "b")?.returnType)
    }

    @Test fun customFunction_unqualifiedLookupUsesOnlyUnqualifiedRegistration() {
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor(
            "logEvent", A2UIFunctionReturnType.VOID, A2UIFunctionInvokeMode.ASYNC))
        A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor(
            "logEvent", A2UIFunctionReturnType.STRING, A2UIFunctionInvokeMode.SYNC, "a"))
        assertEquals(A2UIFunctionReturnType.VOID, A2UICustomFunctionRegistry.lookup("logEvent")?.returnType)
    }

    @Test fun customFunction_qualifiedLookupDoesNotFallbackToUnqualifiedRegistration() {
        assertTrue(A2UICustomFunctionRegistry.register("getGreeting", "string|sync"))
        assertNull(A2UICustomFunctionRegistry.lookup("getGreeting", "a"))
        assertNull(A2UICustomFunctionRegistry.lookupExact("getGreeting", "a"))
        val registry = A2UICapabilityRegistry().apply { register("a") }
        assertFailsWith<IllegalArgumentException> { registry.resolveFunction("getGreeting", "a") }
    }

    @Test fun customFunction_wireSpecRegisterOverloadAcceptsCatalogId() {
        assertTrue(A2UICustomFunctionRegistry.register("calculateDiscount", "number|sync", "a"))
        val hit = assertNotNull(A2UICustomFunctionRegistry.lookupExact("calculateDiscount", "a"))
        assertEquals(A2UIFunctionReturnType.NUMBER, hit.returnType)
        assertEquals("a", hit.catalogId)
        assertTrue(hit.hasLocalImplementation)
    }

    @Test fun customFunction_builtinNamesAreScopedAndSystemNamesRemainReserved() {
        assertFalse(A2UICustomFunctionRegistry.register("openUrl", "void|sync"))
        assertTrue(A2UICustomFunctionRegistry.register("openUrl", "void|sync", "a"))
        assertNotNull(A2UICustomFunctionRegistry.lookupExact("openUrl", "a"))
        assertFalse(A2UICustomFunctionRegistry.register("@index", "number|sync", "a"))
        A2UICustomFunctionRegistry.unregister("openUrl", "a")
        assertNull(A2UICustomFunctionRegistry.lookupExact("openUrl", "a"))
    }

    @Test fun customFunction_unregisterRespectsCatalogQualifier() {
        assertTrue(A2UICustomFunctionRegistry.register("formatPhone", "string|sync"))
        assertTrue(A2UICustomFunctionRegistry.register("formatPhone", "boolean|sync", "a"))
        A2UICustomFunctionRegistry.unregister("formatPhone", "a")
        assertNull(A2UICustomFunctionRegistry.lookupExact("formatPhone", "a"))
        assertEquals(A2UIFunctionReturnType.STRING, A2UICustomFunctionRegistry.lookup("formatPhone")?.returnType)
    }

    @Test fun bridgeCommandsRegisterAndUnregisterExactCatalogWithoutAffectingOtherBindings() {
        val registry = A2UICapabilityRegistry.bundled()
        val name = "sharedBridgeFunction"
        val first = "bridge:a"
        val second = "bridge:b"
        fun supportedIds(): List<*> = (registry.capabilities()["1.0"] as Map<*, *>)["supportedCatalogIds"] as List<*>
        fun register(spec: String) = A2UIBridgeManager.callKotlinMethod(
            A2UIKotlinMethod.REGISTER_CUSTOM_FUNCTION, "bridge-test", name, spec,
        )
        register("number|sync")
        register("""{"catalogId":"$first","name":"$name","returnType":"string","hasLocalImplementation":true}""")
        register("""{"catalogId":"$second","name":"$name","returnType":"boolean","hasLocalImplementation":true}""")
        assertEquals(A2UIFunctionReturnType.NUMBER, A2UICustomFunctionRegistry.lookup(name)?.returnType)
        assertEquals(A2UIFunctionReturnType.STRING, registry.resolveFunction(name, first).returnType)
        assertEquals(A2UIFunctionReturnType.BOOLEAN, registry.resolveFunction(name, second).returnType)
        assertTrue(first in supportedIds())
        assertTrue(second in supportedIds())

        A2UIBridgeManager.callKotlinMethod(A2UIKotlinMethod.UNREGISTER_CUSTOM_FUNCTION,
            "bridge-test", """{"name":"$name","catalogId":"$first"}""", null)
        assertNull(A2UICustomFunctionRegistry.lookupExact(name, first))
        assertFailsWith<IllegalArgumentException> { registry.resolveFunction(name, first) }
        assertEquals(A2UIFunctionReturnType.BOOLEAN, registry.resolveFunction(name, second).returnType)
        assertEquals(A2UIFunctionReturnType.NUMBER, A2UICustomFunctionRegistry.lookup(name)?.returnType)
        assertFalse(first in supportedIds())
        assertTrue(second in supportedIds())

        A2UIBridgeManager.callKotlinMethod(A2UIKotlinMethod.UNREGISTER_CUSTOM_FUNCTION, "bridge-test", name, null)
        assertNull(A2UICustomFunctionRegistry.lookup(name))
        assertEquals(A2UIFunctionReturnType.BOOLEAN, registry.resolveFunction(name, second).returnType)
        assertTrue(second in supportedIds())
    }

    @Test fun bundledCapabilitiesAdvertiseOnlyBasicIdsAndNoInlineCatalogs() {
        val registry = A2UICapabilityRegistry.bundled()
        val capabilities = registry.capabilities()["1.0"] as Map<*, *>
        assertEquals(setOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID),
            (capabilities["supportedCatalogIds"] as List<*>).toSet())
        assertEquals(setOf("supportedCatalogIds"), capabilities.keys)
        val components = setOf("Text", "Image", "Icon", "Video", "AudioPlayer", "Row", "Column", "List", "Card",
            "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput")
        val functions = setOf("required", "regex", "length", "numeric", "email", "and", "or", "not",
            "formatString", "formatNumber", "formatCurrency", "formatDate", "pluralize", "openUrl")
        assertEquals(18, components.size)
        assertEquals(14, functions.size)
        for (id in listOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID)) {
            assertTrue(components.all { registry.supportsComponent(id, it) })
            assertTrue(functions.all { registry.isBuiltinFunction(id, it) })
            assertFalse(registry.supportsComponent(id, "Missing"))
        }
    }

    @Test fun globalExactNativeRegistrationsAreVisibleToExistingAndNewRegistries() {
        val existing = A2UICapabilityRegistry.bundled()
        A2UICustomViewRegistry.registerCatalog("native", "Widget", "NativeWidget")
        assertTrue(A2UICustomFunctionRegistry.register("label", "string|sync", "native"))
        for (registry in listOf(existing, A2UICapabilityRegistry.bundled())) {
            assertEquals("native", registry.resolve("native", null, A2UIProtocolVersion.V1_0))
            assertTrue(registry.supportsComponent("native", "Widget"))
            assertTrue(registry.resolveFunction("label", "native").hasLocalImplementation)
            val ids = (registry.capabilities()["1.0"] as Map<*, *>)["supportedCatalogIds"] as List<*>
            assertTrue("native" in ids)
        }
    }

    @Test fun explicitUnknownAndBlankIdsNeverUseDefaultOrOnlyRegisteredCatalog() {
        val registry = A2UICapabilityRegistry().apply { register("a", components = setOf("Widget")) }
        assertFailsWith<IllegalArgumentException> { registry.resolve("missing", "a", A2UIProtocolVersion.V1_0) }
        assertFailsWith<IllegalArgumentException> { registry.resolve("", "a", A2UIProtocolVersion.V1_0) }
        assertFailsWith<IllegalArgumentException> { registry.resolve(null, null, A2UIProtocolVersion.V1_0) }
        assertEquals("a", registry.resolve(null, "a", A2UIProtocolVersion.V1_0))
    }

    @Test fun namesOnlyFunctionNeedsImplementationAndBuiltinsAreBasicOnly() {
        val registry = A2UICapabilityRegistry.bundled().apply { register("custom", functions = setOf("formatNumber")) }
        assertFailsWith<IllegalArgumentException> { registry.resolveFunction("formatNumber", "custom") }
        registry.registerFunction(A2UICustomFunctionDescriptor("formatNumber", A2UIFunctionReturnType.STRING,
            A2UIFunctionInvokeMode.SYNC, "custom", hasLocalImplementation = false))
        assertFalse(registry.resolveFunction("formatNumber", "custom").hasLocalImplementation)
        assertFalse(registry.isBuiltinFunction("custom", "formatNumber"))
        assertTrue(registry.isBuiltinFunction(OFFICIAL_BASIC_CATALOG_ID, "formatNumber"))
    }
}
