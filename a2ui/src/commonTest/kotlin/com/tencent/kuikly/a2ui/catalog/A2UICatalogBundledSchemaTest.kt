package com.tencent.kuikly.a2ui.catalog

import kotlin.test.*

class A2UICatalogBundledSchemaTest {
    private val basic = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
    @Test fun actualCatalogsValidateRootFlatCommonCheckableAndStyles() {
        val registry = A2UICatalogRegistry.bundled(includeExtensions = true)
        assertNull(registry.validateComponent(mapOf("id" to "root", "component" to "Text", "text" to "Hello"), basic))
        assertNotNull(registry.validateComponent(mapOf("id" to "root", "component" to "Text", "text" to 4), basic))
        assertNotNull(registry.validateComponent(mapOf("id" to "root", "component" to "Text", "text" to "Hello", "unknown" to true), basic))
        val check = mapOf("condition" to mapOf("@call" to "required", "args" to mapOf("value" to "ok")))
        assertNull(registry.validateComponent(mapOf("id" to "root", "component" to "TextField", "label" to "Name", "value" to "ok", "@checks" to listOf(check)), basic, basic))
        assertNotNull(registry.validateComponent(mapOf("id" to "root", "component" to "TextField", "label" to "Name", "value" to "ok", "@checks" to listOf(mapOf("condition" to true))), basic, basic))
        assertNull(registry.validateComponent(mapOf("id" to "root", "component" to "Text", "text" to "Hello", "styles" to mapOf("fontSize" to 18)), "kuikly_a2ui_catalog_v1_0.json"))
        assertNotNull(registry.validateComponent(mapOf("id" to "root", "component" to "Text", "text" to "Hello", "styles" to mapOf("unknown" to 18)), "kuikly_a2ui_catalog_v1_0.json"))
    }
    @Test fun officialIndexTextAndChildListTemplatesFollowCommonSchemas() {
        val registry = A2UICatalogRegistry.bundled()
        val indexText = mapOf("id" to "item_index", "component" to "Text", "text" to mapOf("@call" to "@index", "args" to mapOf("offset" to 1)))
        assertNull(registry.validateComponent(indexText, basic, basic))
        val list = mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "template", "path" to "/items"))
        val column = mapOf("id" to "template", "component" to "Column", "children" to listOf("item_index"))
        assertNull(registry.validateComponent(list, basic, basic))
        assertNull(registry.validateComponent(column, basic, basic))
        assertEquals(listOf("template"), registry.catalog(basic)!!.component("List")!!.childReferences(list))
        assertEquals(listOf("item_index"), registry.catalog(basic)!!.component("Column")!!.childReferences(column))
    }
    @Test fun dynamicFunctionDefaultsAndActionActivationDoNotLeakCatalog() {
        val registry = A2UICatalogRegistry.bundled()
        val text = mapOf("id" to "root", "component" to "Text", "text" to mapOf("@call" to "formatString", "args" to mapOf("value" to "Hello")))
        assertNull(registry.validateComponent(text, basic, basic))
        assertNotNull(registry.validateComponent(text, basic, null))
        val action = mapOf("functionCall" to mapOf("@call" to "openUrl", "args" to mapOf("url" to "https://example.com")))
        assertNull(registry.validateComponent(mapOf("id" to "root", "component" to "Button", "child" to "text", "action" to action), basic, basic))
        assertFailsWith<A2UICatalogException> { registry.validateFunction(action["functionCall"].catalogObject("call"), basic, userActivated = false) }
    }
}
