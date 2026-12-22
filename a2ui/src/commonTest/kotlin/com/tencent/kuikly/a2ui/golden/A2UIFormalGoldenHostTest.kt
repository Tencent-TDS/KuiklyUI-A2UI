package com.tencent.kuikly.a2ui.golden

import com.tencent.kuikly.a2ui.adapter.A2UICatalogTestFixtures
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.parser.A2UIStreamParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class A2UIFormalGoldenHostTest {
    @Test
    fun customGoldenRecordsActualResultsInsteadOfMissingHandlerEmptyStrings() {
        val expectations = mapOf(
            "a2ui_custom_functions/01_string_return/1_custom_greeting.json" to "Hello, Kuikly!",
            "a2ui_custom_functions/01_string_return/2_custom_format_phone.json" to "138-0000-1234",
            "a2ui_custom_functions/02_boolean_return/1_custom_is_vip.json" to "\"text\" = \"true\"",
            "a2ui_custom_functions/03_number_return/1_custom_calculate_discount.json" to "139.3",
            "a2ui_custom_functions/05_args_passing/1_custom_build_summary.json" to "项目「KuiklyUI」当前状态: active，共 42 个任务",
        )
        for ((path, expected) in expectations) {
            val case = A2UIGoldenCorpus.cases.single { it.id.startsWith("v1_0.formal.") && it.sourcePath == path }
            val snapshot = A2UIGoldenReplay.run(case).snapshot
            assertTrue(snapshot.contains(expected), "$path: missing actual function result '$expected'\n${snapshot.take(3500)}")
        }
    }

    @Test
    fun replayRestoresExistingQualifiedRegistrations() {
        val names = listOf("getGreeting", "formatPhone", "isVip", "calculateDiscount", "logEvent", "buildSummary")
        val catalog = "demo_custom_catalog_v1_0.json"
        val previous = names.associateWith { A2UICustomFunctionRegistry.lookupExact(it, catalog) }
        val case = A2UIGoldenCorpus.cases.first { it.id.startsWith("v1_0.formal.") && it.sourcePath.startsWith("a2ui_custom_functions/") }
        A2UIGoldenReplay.run(case)
        assertEquals(previous, names.associateWith { A2UICustomFunctionRegistry.lookupExact(it, catalog) })
    }

    @Test
    fun formalLogEventBindingsPreserveCallerAndActivationRestrictions() {
        val catalog = "demo_custom_catalog_v1_0.json"
        val functions = A2UICustomFunctionRegistry
        val previous = functions.lookupExact("logEvent", catalog)
        functions.unregister("logEvent", catalog)
        try {
            val catalogs = A2UICapabilityRegistry.bundled()
            A2UICatalogTestFixtures.registerFormalFunctions(catalogs)
            val formal = catalogs.resolveFunction("logEvent", catalog)
            assertEquals("rendererOnly", formal.allowedCallers)
            assertTrue(formal.requiresUserActivation)
            assertTrue(formal.permissionError("agent", true) != null)
            assertTrue(formal.permissionError("renderer", false) != null)
            assertEquals(null, formal.permissionError("renderer", true))
            val host = A2UIFormalGoldenHost(A2UIStreamParser(catalogs))
            try {
                val local = requireNotNull(functions.lookupExact("logEvent", catalog))
                assertEquals(formal, local.copy(hasLocalImplementation = false))
            } finally {
                host.restore()
            }
        } finally {
            functions.unregister("logEvent", catalog)
            previous?.let(functions::register)
        }
    }

    @Test
    fun replayRestoresUnifiedCatalogComponentsFunctionsAndWritableProperties() {
        val catalog = "demo_custom_catalog_v1_0.json"
        val components = listOf("A2UIWeb", "MyA2UIView")
        val views = A2UICustomViewRegistry
        val functions = A2UICustomFunctionRegistry
        val previousViews = components.associateWith { views.lookupCatalog(catalog, it) }
        val previousProperties = components.associateWith { views.writableProperties(catalog, it) }
        val previousFunction = functions.lookupExact("getGreeting", catalog)
        val writable = mapOf("text" to "string", "count" to "number")
        try {
            components.forEach { name ->
                views.unregisterCatalog(catalog, name)
                views.registerCatalog(catalog, name, "Existing$name", writable)
            }
            functions.register("getGreeting", """{"catalogId":"$catalog","returnType":"string","allowedCallers":"rendererOrAgent","hasLocalImplementation":true}""")
            val expectedFunction = functions.lookupExact("getGreeting", catalog)
            val capabilities = A2UICapabilityRegistry.bundled()
            val previousCapabilities = capabilities.capabilities()
            val case = A2UIGoldenCorpus.cases.first {
                it.id.startsWith("v1_0.formal.extension.") && it.sourcePath.startsWith("a2ui_custom_functions/")
            }
            val result = A2UIGoldenReplay.run(case)
            assertTrue(result.errors.isEmpty(), result.errors.toString())
            components.forEach { name ->
                assertEquals("Existing$name", views.lookupCatalog(catalog, name))
                assertEquals(writable, views.writableProperties(catalog, name))
            }
            assertEquals(expectedFunction, functions.lookupExact("getGreeting", catalog))
            assertEquals(previousCapabilities, capabilities.capabilities())
            views.unregisterCatalog(catalog, "MyA2UIView")
            assertTrue(capabilities.contains(catalog))
            assertEquals("ExistingA2UIWeb", views.lookupCatalog(catalog, "A2UIWeb"))
            assertEquals(expectedFunction, functions.lookupExact("getGreeting", catalog))
        } finally {
            functions.unregister("getGreeting", catalog)
            previousFunction?.let(functions::register)
            components.forEach { name ->
                views.unregisterCatalog(catalog, name)
                previousViews[name]?.let { viewName ->
                    views.registerCatalog(catalog, name, viewName, previousProperties.getValue(name))
                }
            }
        }
    }
}
