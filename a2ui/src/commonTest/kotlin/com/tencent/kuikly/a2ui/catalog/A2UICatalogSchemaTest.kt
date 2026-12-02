package com.tencent.kuikly.a2ui.catalog

import kotlin.test.*

class A2UICatalogSchemaTest {
    private fun catalog(component: String, leaf: String = ""): String = """{"catalogId":"test","protocolVersion":"1.0","components":{"Widget":$component},"functions":{},"DEFS":{"anyComponent":{"oneOf":[{"REF":"#/components/Widget"}]},"anyFunction":{"not":{}}$leaf}}""".replace("DEFS", "\$defs").replace("REF", "\$ref")
    private fun component(value: String = "{\"type\":\"string\"}", extra: String = ""): String = """{"type":"object","properties":{"component":{"const":"Widget"},"value":$value},"required":["component","value"]$extra}"""
    @Test fun rootFlatCommonTraitsAndTypedPropertiesAreValidated() {
        val registry = A2UICatalogRegistry()
        val widget = registry.register(catalog(component())).component("Widget")!!
        assertNull(widget.validate(mapOf("id" to "root", "component" to "Widget", "value" to "text")))
        assertNotNull(widget.validate(mapOf("component" to "Widget", "value" to "text")))
        assertNotNull(widget.validate(mapOf("id" to "root", "component" to "Widget", "value" to 4)))
        assertNotNull(widget.validate(mapOf("id" to "root", "component" to "Widget", "value" to "text", "unknown" to true)))
        assertNotNull(widget.validate(mapOf("id" to "root", "component" to mapOf("Widget" to emptyMap<String, Any?>()))))
    }
    @Test fun constraintsDistinguishAbsentAndEmpty() {
        assertNull(A2UICatalogRegistry().register(catalog(component())).component("Widget")!!.allowedParents)
        assertEquals(emptySet(), A2UICatalogRegistry().register(catalog(component(extra = ",\"allowedParents\":[]"))).component("Widget")!!.allowedParents)
        assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(catalog(component(extra = ",\"allowedChildren\":[\"*\"]"))) }
    }
    @Test fun referencesAndUnsupportedSchemaAreRejectedAtLoad() {
        for (value in listOf("{\"REF\":\"https://evil.invalid/types.json#/Value\"}", "{\"REF\":\"#/DEFS/Missing\"}", "{\"type\":\"string\",\"unrecognizedValidation\":true}", "{\"type\":\"invalid\"}")) assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(catalog(component(value))) }
        assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(catalog(component("{\"REF\":\"#/DEFS/Loop\"}"), ",\"Loop\":{\"REF\":\"#/DEFS/Loop\"}")) }
        val registry = A2UICatalogRegistry()
        val widget = registry.register(catalog(component("{\"REF\":\"#/DEFS/Label\"}"), ",\"Label\":{\"type\":\"string\",\"minLength\":2}")).component("Widget")!!
        assertNotNull(widget.validate(mapOf("id" to "root", "component" to "Widget", "value" to "x")))
        assertNull(widget.validate(mapOf("id" to "root", "component" to "Widget", "value" to "ok")))
    }
    @Test fun immutableSnapshotsCannotBeMutatedViaMutableCasts() {
        val definition = A2UICatalogRegistry().register(catalog(component()))
        @Suppress("UNCHECKED_CAST")
        assertFailsWith<ClassCastException> { (definition.document as MutableMap<String, Any?>)["catalogId"] = "changed" }
        @Suppress("UNCHECKED_CAST")
        assertFailsWith<ClassCastException> { (definition.component("Widget")!!.schema["required"] as MutableList<Any?>).clear() }
        assertEquals("test", definition.catalogId)
    }
    @Test fun catalogAndComponentMetadataRejectUnknownFieldsAndNonXidKeys() {
        val validMetadata = ",\"metadata\":{\"extensions\":{\"vendor_组件\":{\"value\":1}}}"
        assertNotNull(A2UICatalogRegistry().register(catalog(component(extra = validMetadata))))
        assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(catalog(component(extra = ",\"metadata\":{\"unexpected\":true}"))) }
        assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(catalog(component(extra = ",\"metadata\":{\"extensions\":{\"bad-key\":true}}"))) }
        assertFailsWith<A2UICatalogException> { A2UICatalogRegistry().register(catalog(component()).dropLast(1) + ",\"metadata\":{\"unexpected\":true}}") }
    }
    @Test fun unicodeIdentifiersAndMetadataExtensionsUseXid() {
        assertTrue(isCatalogIdentifier("组件é"))
        assertTrue(isCatalogIdentifier("_a\u0301"))
        assertTrue(isCatalogIdentifier("\uD801\uDC00"))
        assertFalse(isCatalogIdentifier("bad-name"))
        assertFalse(isCatalogIdentifier("\u0301a"))
    }
}
