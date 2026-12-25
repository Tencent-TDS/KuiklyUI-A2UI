package com.tencent.kuikly.a2ui.golden

import com.tencent.kuikly.a2ui.adapter.A2UICatalogTestFixtures
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.parser.A2UIParseError
import com.tencent.kuikly.a2ui.parser.A2UIStreamParser
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class A2UIFormalGoldenHostTest {
    @Test fun newTypedArchiveExercisesFiveWritersAndReadOnlyMirrors() {
        val case = A2UIGoldenCorpus.cases.single { it.sourcePath == "a2ui_custom_components/02_my_view/2_typed_binding.json" }
        A2UIGoldenReplay.withParser(case) { parser ->
            val messages = mutableListOf<com.tencent.kuikly.a2ui.protocol.A2UIMessage>()
            parser.setListener(object : A2UIStreamParser.A2UIStreamListener {
                override fun onMessageParsed(message: com.tencent.kuikly.a2ui.protocol.A2UIMessage) { messages.add(message) }
                override fun onError(error: com.tencent.kuikly.a2ui.parser.A2UIParseError) { kotlin.test.fail(error.message) }
                override fun onStreamEnd() {}
            })
            parser.protocolAdapter.strictV10 = true
            parser.feed(case.stream); parser.finish()
            val editors = messages.filter { it.viewName == "GoldenMyA2UIView" }
            val editor = editors.single { it.props?.get("mode") == "editor" }
            val mirror = editors.single { it.props?.get("mode") == "mirror" }
            val adapter = parser.protocolAdapter
            val tokens = adapter.getCustomPropertyBindingTokens(editor.tag)
            assertEquals(setOf("text", "count", "enabled", "labels", "payload"), tokens.keys)
            assertEquals("Hello, native binding!", editor.props!!["text"])
            assertEquals(3.5, (editor.props!!["count"] as Number).toDouble())
            assertEquals(true, editor.props!!["enabled"])
            assertEquals(listOf("Kotlin", "A2UI"), editor.props!!["labels"])
            assertTrue((editor.props!!["payload"] as Map<*, *>).containsKey("optional"))
            for (key in tokens.keys) assertEquals(editor.props!![key], mirror.props!![key])
            kotlin.test.assertNull(adapter.updateCustomPropertyValue(editor.tag, "title", "invalid", "missing"))
            kotlin.test.assertNull(adapter.updateCustomPropertyValue(editor.tag, "textPreview", "invalid", "missing"))
            val edits: Map<String, Any?> = mapOf("text" to "written", "count" to 4.25, "enabled" to false,
                "labels" to listOf("new"), "payload" to mapOf("nested" to listOf(1, false, null)))
            edits.forEach { (property, value) ->
                kotlin.test.assertNotNull(adapter.updateCustomPropertyValue(editor.tag, property, value, tokens.getValue(property)))
            }
            val model = kotlin.test.assertNotNull(com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(adapter.getDataModelSnapshot()))
            assertEquals(edits, model["form"])
        }
    }

    @Test fun newScopedArchiveUsesEachItemForWritersChecksAndActualDispatch() {
        val case = A2UIGoldenCorpus.cases.single { it.sourcePath == "a2ui_custom_components/02_my_view/3_scoped_binding.json" }
        A2UIGoldenReplay.withParser(case) { parser ->
            val messages = mutableListOf<com.tencent.kuikly.a2ui.protocol.A2UIMessage>()
            parser.setListener(object : A2UIStreamParser.A2UIStreamListener {
                override fun onMessageParsed(message: com.tencent.kuikly.a2ui.protocol.A2UIMessage) { messages.add(message) }
                override fun onError(error: com.tencent.kuikly.a2ui.parser.A2UIParseError) { kotlin.test.fail(error.message) }
                override fun onStreamEnd() {}
            })
            parser.protocolAdapter.strictV10 = true
            parser.feed(case.stream); parser.finish()
            val adapter = parser.protocolAdapter
            val editors = messages.filter { it.viewName == "GoldenMyA2UIView" }
            assertEquals(2, editors.size)
            assertEquals(editors[0].props!!["title"], editors[1].props!!["title"])
            assertEquals(true, editors[0].props!!["enabled"]); assertEquals(false, editors[1].props!!["enabled"])
            assertTrue(adapter.evaluateChecksForComponent("submit__0_2").isValid)
            assertTrue(!adapter.evaluateChecksForComponent("submit__1_2").isValid)
            val buttons = messages.filter { it.tag in adapter.getActionTags() && it.type == com.tencent.kuikly.a2ui.protocol.A2UIMessageType.CREATE_COMPONENT }
            val active = buttons.single { it.props?.get("__disabled") != true }
            val action = kotlin.test.assertNotNull(com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(kotlin.test.assertNotNull(adapter.getDispatchActionForTag(active.tag))))
            val event = action["action"] as Map<*, *>
            assertEquals("1.0", action["version"])
            assertEquals("cc-my-scoped", event["surfaceId"])
            assertEquals("submit", event["sourceComponentId"])
            assertEquals("submit_native_row", event["name"])
            val context = event["context"] as Map<*, *>
            for (key in listOf("text", "count", "enabled", "labels", "payload")) assertEquals(editors[0].props!![key], context[key])
            val token = adapter.getCustomPropertyBindingTokens(editors[0].tag).getValue("text")
            kotlin.test.assertNotNull(adapter.updateCustomPropertyValue(editors[0].tag, "text", "row one changed", token))
            val model = kotlin.test.assertNotNull(com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(adapter.getDataModelSnapshot()))
            val rows = model["rows"] as List<*>
            assertEquals("row one changed", (rows[0] as Map<*, *>)["text"])
            assertEquals(editors[1].props!!["text"], (rows[1] as Map<*, *>)["text"])
        }
    }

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
