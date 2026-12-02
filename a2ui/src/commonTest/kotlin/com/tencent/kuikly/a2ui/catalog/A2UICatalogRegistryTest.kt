package com.tencent.kuikly.a2ui.catalog

import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import kotlin.test.*

class A2UICatalogRegistryTest {
    private fun empty(id: String = "empty"): String = """{"catalogId":"$id","protocolVersion":"1.0","components":{},"functions":{},"DEFS":{"anyComponent":{"not":{}},"anyFunction":{"not":{}}}}""".replace("DEFS", "\$defs")
    @Test fun emptyRegistryAndExplicitSelectionAreStrict() {
        val registry = A2UICatalogRegistry()
        assertFalse(registry.contains("empty"))
        assertNull(registry.catalog("empty"))
        assertFailsWith<A2UICatalogException> { registry.resolve(null, null, A2UIProtocolVersion.V1_0) }
        assertFailsWith<A2UICatalogException> { registry.resolve("unknown", null, A2UIProtocolVersion.V1_0) }
        val definition = registry.register(empty())
        assertTrue(definition.components.isEmpty())
        assertSame(definition, registry.resolve(null, "empty", A2UIProtocolVersion.V1_0))
        assertFailsWith<A2UICatalogException> { registry.resolve("unknown", "empty", A2UIProtocolVersion.V1_0) }
        assertFailsWith<A2UICatalogException> { registry.resolve("empty", null, A2UIProtocolVersion.V0_9) }
    }
    @Test fun duplicateContentIsIdempotentAndAtomic() {
        val registry = A2UICatalogRegistry()
        val definition = registry.register(empty())
        assertSame(definition, registry.register(empty()))
        assertFailsWith<A2UICatalogException> { registry.register(empty().replace("\"components\":{}", "\"title\":\"different\",\"components\":{}")) }
        assertSame(definition, registry.catalog("empty"))
        val capabilities = registry.capabilities(true)["1.0"].catalogObject("capabilities")
        assertEquals(listOf("empty"), capabilities["supportedCatalogIds"])
        assertEquals(listOf(definition.document), capabilities["inlineCatalogs"])
    }
    @Test fun malformedAndUnsupportedDocumentsFailClosed() {
        val registry = A2UICatalogRegistry()
        val invalid = listOf("{}", empty().dropLast(1), empty() + "true", empty().replace("\"protocolVersion\":\"1.0\"", "\"protocolVersion\":\"0.9\""), empty().replace("\"protocolVersion\":\"1.0\",", ""), empty().replace("\"functions\":{}", "\"functions\":{},\"functions\":{}"), empty().replace("\"not\":{}", "\"oneOf\":[]"))
        for (json in invalid) assertFailsWith<A2UICatalogException>(json) { registry.register(json) }
        assertTrue((registry.capabilities()["1.0"].catalogObject("caps")["supportedCatalogIds"] as List<*>).isEmpty())
    }
    @Test fun bundledOnlyAdvertisesAuthorizedBasics() {
        val registry = A2UICatalogRegistry.bundled()
        assertTrue(registry.contains("kuikly_a2ui_catalog_v1_0.json"))
        assertFalse(registry.contains("custom_functions_catalog_v1_0.json"))
        assertNotNull(registry.catalog("https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"))
    }
}
