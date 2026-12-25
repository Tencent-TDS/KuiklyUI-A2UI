/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIProjectionArchitectureTest {
    private class Fixture {
        val model = A2UISurfaceModel().apply { catalogId = "test:projection" }
        val decoder = A2UIProtocolDecoder { model.surfaceId }
        val catalogs = A2UICatalogTestFixtures.withFunctions("test:projection", mapOf("architectureLabel" to "string"))
        init { A2UICatalogTestFixtures.bindLocal("test:projection", "architectureLabel", "string|sync") }
        val values = A2UIValueEngine(decoder, catalogs)
        val reactive = A2UIReactiveEngine()
        val state = A2UIInteractionState()
        val projection = A2UIComponentProjection(model, decoder, values, reactive, state, catalogs)
    }

    @Test
    fun contentAndLayoutBackgroundsRemainTransparentWhenPrimaryBackgroundChanges() {
        val f = Fixture()
        val types = listOf("Text", "Row", "Column", "List", "Image", "Icon", "Chart", "Table", "Slider", "CheckBox", "ChoicePicker", "Tabs", "Modal")
        for (patch in listOf("{}", """{"colors":{"bg_primary":{"light":"#123456","dark":"#654321"}}}""")) {
            f.model.theme.patch(patch)
            for (type in types) {
                val props = f.projection.planProperties(type, mapOf("id" to type, "component" to type)).props
                assertEquals("0", props["backgroundColor"], type)
            }
        }
    }

    @Test
    fun surfaceAndControlBackgroundsKeepTheirSemanticThemeTokens() {
        val f = Fixture()
        f.model.theme.patch("""{"colors":{"bg_primary":{"light":"#123456","dark":"#654321"},"input_bg":{"light":"#ABCDEF","dark":"#FEDCBA"}}}""")
        for ((type, token) in listOf("Card" to "bg_primary", "Video" to "bg_primary", "AudioPlayer" to "bg_primary", "TextField" to "input_bg", "DateTimeInput" to "input_bg", "Divider" to "divider_default", "Button" to "button_gray")) {
            val props = f.projection.planProperties(type, mapOf("id" to type, "component" to type)).props
            assertEquals(A2UIColorSupport.hexToKuiklyColor(f.model.theme.color(token)), props["backgroundColor"], type)
        }
        for ((variant, token) in listOf("primary" to "button_primary", "borderless" to "transparent")) {
            val props = f.projection.planProperties("Button", mapOf("id" to variant, "component" to "Button", "variant" to variant)).props
            assertEquals(A2UIColorSupport.hexToKuiklyColor(f.model.theme.color(token)), props["backgroundColor"], variant)
        }
    }

    @Test
    fun explicitBackgroundStylesOverrideDefaultsAndSourceColorsRemainStrict() {
        val f = Fixture()
        for (type in listOf("Text", "Row", "Column", "List", "Card", "Image", "Icon", "Chart", "Table", "Video", "AudioPlayer", "Slider", "CheckBox")) {
            for (token in listOf("transparent", "bg_primary", "function_red")) {
                val styled = f.projection.planProperties(type, mapOf("id" to type, "component" to type, "styles" to mapOf("backgroundColor" to token))).props
                assertEquals(A2UIColorSupport.hexToKuiklyColor(f.model.theme.color(token)), styled["backgroundColor"], "$type/$token")
            }
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            f.projection.planProperties("Text", mapOf("id" to "bad", "component" to "Text", "color" to "text_primary"))
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            f.decoder.decode(mapOf("version" to "1.0", "createSurface" to mapOf(
                "surfaceId" to "theme", "catalogId" to "test:projection", "theme" to mapOf("primaryColor" to "brand_primary"),
            )))
        }
        assertTrue(f.model.theme.overrideSnapshot().keys.none { it.startsWith("colors.brand_primary") })
    }

    @Test
    fun illegalStyleFieldsAreFilteredBeforeTokenAndBindingResolution() {
        val f = Fixture()
        val illegalKeys = listOf("flex", "flexGrow", "flexShrink", "flexBasis", "alignSelf", "borderWidth", "borderColor", "borderStyle", "padding", "paddingTop", "paddingRight", "paddingBottom", "paddingLeft")
        for ((index, key) in illegalKeys.withIndex()) {
            val id = "ignored-$index"
            val path = "ignored/$index"
            f.model.write(path, "not_a_theme_color", A2UIUpdateOrigin.WIRE)
            f.projection.idToTag[id] = index + 1
            for (value in listOf("not_a_theme_color", mapOf("@path" to "/$path"))) {
                val definition = mapOf("id" to id, "component" to "Text", "text" to "Unchanged", "styles" to mapOf(key to value))
                val plan = f.projection.planProperties("Text", definition)
                assertFalse(key in plan.props, key)
                assertFalse(key in (plan.props["__explicitStyleKeys"] as? Collection<*>).orEmpty(), key)
                assertTrue(plan.pathDependencies.values.all { it.isEmpty() }, key)
                f.projection.commitProperties(plan)
                assertTrue(f.reactive.pathDependents(path).isEmpty(), key)
            }
        }
    }

    @Test
    fun ignoredStyleCallsAndColorBindingsStayInertAcrossOrdinaryTemplateAndThemeUpdates() {
        val catalogId = "test:ignored-styles"
        val name = "ignoredStyleGrowth"
        val catalogs = A2UICatalogTestFixtures.withFunctions(catalogId, mapOf(name to "number"))
        A2UICatalogTestFixtures.bindLocal(catalogId, name, "number|sync")
        try {
            for (template in listOf(false, true)) {
                for (borderColor in listOf("not_a_theme_color", mapOf("@path" to "/ignoredInk"))) {
                    var calls = 0
                    val adapter = A2UIProtocolAdapter(catalogs).apply {
                        strictV10 = true
                        onProtocolError = { error(it.toString()) }
                        customFunctionInvoker = { _, _, _ -> calls++; 9 }
                    }
                    adapter.setTheme("""{"colors":{"business_ink":{"light":"#123456","dark":"#123456"}}}""")
                    val definitions = listOfNotNull(
                        if (template) mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "row", "path" to "/items")) else null,
                        mapOf("id" to if (template) "row" else "root", "component" to "Row", "children" to listOf("text")),
                        mapOf("id" to "text", "component" to "Text", "weight" to 1,
                            "text" to if (template) mapOf("@path" to "title") else "Retained",
                            "styles" to mapOf("color" to "business_ink", "borderColor" to borderColor,
                                "flexGrow" to mapOf("@call" to name, "catalogId" to catalogId,
                                    "args" to mapOf("value" to mapOf("@path" to "/ignoredGrowth"))))),
                    )
                    val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
                        "surfaceId" to "ignored", "catalogId" to catalogId, "components" to definitions,
                        "dataModel" to mapOf("items" to listOf(mapOf("title" to "Retained")), "ignoredInk" to "not_a_theme_color", "ignoredGrowth" to 3),
                    )))
                    val text = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Retained" }
                    assertEquals(1, text.props?.get("flex"))
                    assertFalse("flexGrow" in text.props.orEmpty())
                    assertFalse("borderColor" in text.props.orEmpty())
                    assertEquals(0, calls)
                    for ((path, value) in listOf("/ignoredInk" to "still_not_a_theme_color", "/ignoredGrowth" to 7)) {
                        assertFalse(adapter.updateDataModelValue(path, value).any { it.tag == text.tag }, "$template/$path")
                        assertEquals(0, calls)
                    }
                    adapter.setTheme("""{"colors":{"business_ink":{"light":"#654321","dark":"#654321"}}}""")
                    val refreshed = adapter.refreshTheme()
                    assertTrue(refreshed.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
                    val props = refreshed.single { it.tag == text.tag }.props.orEmpty()
                    assertEquals(A2UIColorSupport.hexToKuiklyColor("#654321"), props["color"])
                    assertFalse("borderColor" in props)
                    assertFalse("flexGrow" in props)
                    assertEquals(1, (text.props.orEmpty() + props)["flex"])
                    assertEquals(0, calls)
                    assertFalse(adapter.updateDataModelValue("/ignoredGrowth", 11).any { it.tag == text.tag })
                    assertEquals(0, calls)
                }
            }
        } finally {
            A2UICustomFunctionRegistry.unregister(name, catalogId)
        }
    }

    @Test
    fun ignoredLeafPaddingCannotOverrideInternalControlThemePadding() {
        val f = Fixture()
        val paddingKeys = listOf("padding", "paddingTop", "paddingRight", "paddingBottom", "paddingLeft")
        for (type in listOf("Text", "Image", "Icon", "Button", "Slider", "TextField", "DateTimeInput", "CheckBox", "ChoicePicker", "Chart", "Table", "Video", "AudioPlayer")) {
            val baseline = f.projection.planProperties(type, mapOf("id" to type, "component" to type)).props
            val styled = f.projection.planProperties(type, mapOf("id" to type, "component" to type,
                "styles" to paddingKeys.associateWith { 99 })).props
            for (key in paddingKeys) assertEquals(baseline[key], styled[key], "$type/$key")
            assertFalse((styled["__explicitStyleKeys"] as? Collection<*>).orEmpty().any { it in paddingKeys }, type)
        }
    }

    @Test
    fun propertyPlanningDoesNotCommitFactsActionsOrSubscriptions() {
        val f = Fixture()
        f.model.write("name", "Alice", A2UIUpdateOrigin.WIRE)
        f.projection.idToTag["text"] = 1
        val definition = mapOf<String, Any?>(
            "id" to "text", "component" to "Text", "text" to mapOf("@path" to "/name"),
            "action" to mapOf("name" to "tap"),
        )
        val plan = f.projection.planProperties("Text", definition)
        assertEquals("Alice", plan.props["text"])
        assertTrue(f.model.definitions.isEmpty())
        assertTrue(f.reactive.pathDependents("name").isEmpty())
        assertTrue(f.state.actionTags().isEmpty())
        assertNull(f.projection.pendingProperties)
        f.projection.commitProperties(plan)
        assertEquals(definition, f.model.definitions["text"])
        assertEquals(setOf("text"), f.reactive.pathDependents("name"))
        assertEquals(setOf(1), f.state.actionTags())
    }

    @Test
    fun inputValueAndChecksArePlannedTogetherWithoutImplicitBindings() {
        val f = Fixture()
        f.projection.idToTag["input"] = 1
        val plan = f.projection.planProperties("TextField", mapOf(
            "id" to "input", "component" to "TextField", "value" to "bad",
            "@checks" to listOf(mapOf("condition" to false, "message" to "Invalid input")),
        ))
        assertEquals("bad", plan.props["text"])
        assertTrue(plan.initialValues.isEmpty())
        assertTrue(f.model.data.isEmpty())
        assertFalse(f.reactive.hasChecks("input"))
        assertEquals("Invalid input", plan.props["__checkError"])
        f.projection.commitProperties(plan)
        assertTrue(f.model.data.isEmpty())
        assertTrue(f.reactive.hasChecks("input"))
    }

    @Test
    fun propertyCommitNeverInvokesHostFunctionsAgain() {
        val f = Fixture()
        val name = "architectureLabel"
        A2UICatalogTestFixtures.bindLocal("test:projection", name, "string|sync")
        try {
            var calls = 0
            f.values.customFunctionInvoker = { _, _, _ -> calls++; "result" }
            f.projection.idToTag["text"] = 1
            val plan = f.projection.planProperties("Text", mapOf(
                "id" to "text", "component" to "Text", "text" to mapOf("@call" to name, "args" to emptyMap<String, Any?>()),
            ))
            assertEquals("result", plan.props["text"])
            assertEquals(1, calls)
            f.projection.commitProperties(plan)
            assertEquals(1, calls)
        } finally {
            A2UICustomFunctionRegistry.unregister(name, "test:projection")
        }
    }

    @Test
    fun definitionAllocatedIdentityAndMaterializationAreDistinct() {
        val f = Fixture()
        f.model.rememberDefinition("text", mapOf("component" to "Text"))
        f.projection.idToTag["text"] = 1
        assertFalse(f.projection.isMaterialized("text"))
        val create = A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = "s", tag = 1, parentTag = 7)
        f.projection.commitBatch(A2UIProjectionBatch(listOf(create)))
        assertTrue(f.projection.isMaterialized("text"))
        assertEquals(7, f.projection.materialization.parentOf(1))
        f.projection.commitBatch(A2UIProjectionBatch(listOf(create.copy(type = A2UIMessageType.REMOVE_COMPONENT))))
        assertFalse(f.projection.isMaterialized("text"))
        assertEquals(1, f.projection.idToTag["text"])
        assertTrue(f.model.definitions.containsKey("text"))
    }

    @Test
    fun evaluationContextsPreserveScopedMissingValueAndDependencyDifferences() {
        val f = Fixture()
        val binding = mapOf("@path" to "/name")
        val ordinary = f.values.evaluate(binding, A2UIEvaluationContext(emptyMap()), true)
        assertEquals("", ordinary.value)
        assertEquals(setOf("name"), ordinary.paths)
        val scoped = f.values.evaluate(mapOf("@path" to "name"), A2UIEvaluationContext(emptyMap(), item = mapOf("name" to "item")), true)
        assertEquals("item", scoped.value)
        assertTrue(scoped.paths.isEmpty())
        val unsupported = mapOf("@call" to "unknown", "args" to emptyMap<String, Any?>())
        assertEquals("", f.values.evaluate(unsupported, A2UIEvaluationContext(emptyMap()), false).value)
        assertNull(f.values.function(unsupported, A2UIEvaluationContext(emptyMap())))
        assertNull(f.values.action(unsupported, A2UIEvaluationContext(emptyMap())))
    }

    @Test
    fun indexDiagnosticsAreLocalToEachEvaluation() {
        val f = Fixture()
        val expression = mapOf("@call" to "@index")
        val missing = f.values.evaluate(expression, A2UIEvaluationContext(emptyMap()), false)
        assertEquals("", missing.value)
        assertEquals(1, missing.diagnostics.size)
        val scoped = f.values.evaluate(expression, A2UIEvaluationContext(emptyMap(), index = 2), false)
        assertEquals("2", scoped.value)
        assertTrue(scoped.diagnostics.isEmpty())
    }

    @Test
    fun hostReentryAndCallbackReplacementDoNotLeakPropertyDrafts() {
        val name = "architectureReentrantLabel"
        val catalogId = "test:reentry"
        val adapter = A2UIProtocolAdapter(A2UICatalogTestFixtures.withFunctions(catalogId, mapOf(name to "string")))
        A2UICatalogTestFixtures.bindLocal(catalogId, name, "string|sync")
        try {
            adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf("surfaceId" to "s", "catalogId" to catalogId)))
            adapter.updateDataModelValue("other", "before")
            adapter.updateDataModelValue("name", "initial")
            adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("outer", "nested")),
                mapOf("id" to "nested", "component" to "Text", "text" to mapOf("@path" to "/other")),
            ))))
            var calls = 0
            val reentrantUpdates = mutableListOf<A2UIMessage>()
            adapter.customFunctionInvoker = { _, _, _ ->
                calls++
                reentrantUpdates.addAll(adapter.updateDataModelValue("other", "reentrant"))
                "first"
            }
            val outerCreated = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf("surfaceId" to "s", "components" to listOf(
                mapOf("id" to "outer", "component" to "Text", "text" to mapOf(
                    "@call" to name, "catalogId" to catalogId, "args" to mapOf("value" to mapOf("@path" to "/name")),
                )),
            ))))
            assertEquals(1, calls)
            assertTrue(reentrantUpdates.any { it.props?.get("text") == "reentrant" })
            assertTrue(outerCreated.any { it.props?.get("text") == "first" })
            val nestedUpdates = adapter.updateDataModelValue("other", "after")
            assertTrue(nestedUpdates.any { it.props?.get("text") == "after" })
            adapter.customFunctionInvoker = { _, _, _ -> "second" }
            val outerUpdates = adapter.updateDataModelValue("name", "updated")
            assertTrue(outerUpdates.any { it.props?.get("text") == "second" })
        } finally {
            A2UICustomFunctionRegistry.unregister(name, catalogId)
        }
    }

    @Test
    fun themeRefreshOnlyUpdatesMaterializedVisualsWithoutReevaluatingContentOrCommittingState() {
        val f = Fixture()
        f.model.surfaceId = "theme-refresh"
        var calls = 0
        f.values.customFunctionInvoker = { _, _, _ -> calls++; "content" }
        f.model.rememberDefinition("text", mapOf("id" to "text", "component" to "Text", "text" to mapOf("@call" to "architectureLabel", "catalogId" to "test:projection", "args" to emptyMap<String, Any?>())))
        f.model.rememberDefinition("input", mapOf("id" to "input", "component" to "TextField", "value" to mapOf("@path" to "/input"), "@checks" to listOf(mapOf("condition" to false, "message" to "Invalid"))))
        f.projection.idToTag["text"] = 1
        f.projection.idToTag["input"] = 2
        f.projection.idToTag["not-created"] = 9
        f.model.write("input", "123", A2UIUpdateOrigin.BINDING)
        f.state.registerAction(1, A2UIActionRegistration(mapOf("name" to "tap"), "text"))
        f.state.setDisabled(1, true)
        f.state.selectTab("tabs", 2)
        f.projection.commitBatch(A2UIProjectionBatch(listOf(
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 1, viewName = "KRRichTextView", props = mapOf("text" to "content")),
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 2, viewName = "KRTextFieldView", props = mapOf("text" to "123")),
        )))
        val data = f.model.data.toMap()
        val definitions = f.model.definitions.toMap()
        val tags = f.projection.idToTag.toMap()
        val messages = f.projection.refreshTheme()
        assertEquals(setOf(1, 2), messages.map { it.tag }.toSet())
        assertTrue(messages.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertTrue(messages.all { "text" !in it.props.orEmpty() && "value" !in it.props.orEmpty() && "opacity" !in it.props.orEmpty() && "touchEnable" !in it.props.orEmpty() })
        assertEquals(0, calls)
        assertEquals(data, f.model.data)
        assertEquals(definitions, f.model.definitions)
        assertEquals(tags, f.projection.idToTag)
        assertEquals(2, f.state.selectedTab("tabs"))
        assertNull(f.state.registration(1))
        assertTrue(f.reactive.pathDependents("input").isEmpty())
        assertFalse(f.reactive.hasChecks("input"))
    }

    @Test
    fun strictAuthorColorsResolveAfterBindingsAndBeforeGradientSerialization() {
        val f = Fixture()
        f.model.write("ink", "brand_primary", A2UIUpdateOrigin.WIRE)
        val plan = f.projection.planProperties("Text", mapOf("id" to "text", "component" to "Text", "styles" to mapOf(
            "color" to mapOf("@path" to "/ink"),
            "backgroundLinearGradient" to mapOf("direction" to "to-bottom", "colorStops" to listOf(
                mapOf("color" to "brand_primary", "stop" to 0), mapOf("color" to "transparent", "stop" to 1)
            )),
        )))
        assertEquals(A2UIColorSupport.hexToKuiklyColor(f.model.theme.color("brand_primary")), plan.props["color"])
        assertFalse(plan.props["backgroundLinearGradient"].toString().contains("brand_primary"))
        val error = kotlin.test.assertFailsWith<IllegalArgumentException> {
            f.projection.planProperties("Text", mapOf("id" to "bad", "component" to "Text", "styles" to mapOf("color" to "#FFFFFF")))
        }
        assertTrue(error.message.orEmpty().contains("bad"))
        assertTrue(error.message.orEmpty().contains("styles.color"))
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            f.projection.planProperties("Text", mapOf("id" to "bad", "component" to "Text", "color" to "not_a_theme_color"))
        }
    }

    @Test
    fun themeRefreshPreservesScopedTemplatesFilteredChoicesSelectedTabsErrorsAndOpenModalIdentity() {
        val f = Fixture()
        f.model.surfaceId = "auxiliary-theme"
        f.model.theme.patch("""{"colors":{"business_ink":{"light":"#123456","dark":"#654321"}}}""")
        f.model.write("items", listOf(mapOf("ink" to "business_ink", "title" to "Scoped title")), A2UIUpdateOrigin.WIRE)
        f.model.rememberDefinition("template", mapOf("id" to "template", "component" to "Text", "text" to mapOf("@path" to "title"), "styles" to mapOf("color" to mapOf("@path" to "ink"))))
        f.projection.idToTag["template__0"] = 1
        f.projection.instanceScopePath["template__0"] = "/items/0"
        f.model.rememberDefinition("picker", mapOf("id" to "picker", "component" to "ChoicePicker", "value" to listOf("a")))
        f.projection.choicePickerChipTags["picker"] = listOf(10)
        f.projection.choicePickerChipValues["picker"] = listOf("a")
        f.projection.choicePickerDisplayStyles["picker"] = "chips"
        f.projection.tabsHeaderTags["tabs"] = listOf(20, 30)
        f.state.selectTab("tabs", 1)
        f.projection.idToCheckErrorTag["input"] = 5
        f.projection.idToFieldLabelTag["input"] = 6
        f.projection.tagToComponentName[23] = "__TabsHeaderRow"
        f.projection.modalOverlayTags["modal"] = mutableListOf(40 to -1, 41 to 40, 42 to 41, 43 to 42, 44 to 43)
        f.state.setModalOpen("modal", true)
        val tags = listOf(1, 5, 6, 10, 11, 20, 21, 22, 23, 30, 31, 32, 40, 41, 42, 43, 44)
        f.projection.commitBatch(A2UIProjectionBatch(tags.map { tag ->
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = tag,
                viewName = if (tag in listOf(1, 5, 6, 11, 21, 31, 44)) "KRRichTextView" else "KRView",
                props = when (tag) {
                    1 -> mapOf("text" to "Scoped title")
                    5 -> mapOf("text" to "Invalid", "height" to 0f, "opacity" to 0f)
                    10 -> mapOf("height" to 0f, "opacity" to 0f, "paddingTop" to 0f, "marginBottom" to 0f)
                    else -> emptyMap()
                })
        }))
        val before = f.model.data.toMap()
        f.model.theme.patch("""{"colors":{"business_ink":{"light":"#ABCDEF","dark":"#FEDCBA"}}}""")
        val updates = f.projection.refreshTheme().associateBy { it.tag }
        assertEquals(tags.toSet(), updates.keys)
        assertTrue(updates.values.all { it.type == A2UIMessageType.UPDATE_COMPONENT && "text" !in it.props.orEmpty() && "touchEnable" !in it.props.orEmpty() })
        assertEquals(A2UIColorSupport.hexToKuiklyColor(f.model.theme.color("business_ink")), updates[1]?.props?.get("color"))
        assertFalse(updates[10]?.props.orEmpty().containsKey("height"))
        assertFalse(updates[10]?.props.orEmpty().containsKey("paddingTop"))
        assertFalse(updates[5]?.props.orEmpty().containsKey("height"))
        assertEquals(f.projection.buildTabHeaderTextProps("", true)["color"], updates[31]?.props?.get("color"))
        assertEquals(f.projection.modalBackdropThemeProps()["backgroundColor"], updates[41]?.props?.get("backgroundColor"))
        assertEquals(before, f.model.data)
        assertEquals(1, f.state.selectedTab("tabs"))
        assertTrue(f.state.isModalOpen("modal"))
        assertTrue(f.projection.templateIndexStack.isEmpty())
        assertTrue(f.reactive.pathDependents("items").isEmpty())
    }

    @Test
    fun originalChoiceTabsButtonAndInputShapeFieldsDriveTheirActualProperties() {
        val f = Fixture()
        f.model.theme.patch("""{"shape":{"choice_chip_corner_radius":9,"choice_chip_padding_vertical":7,"choice_chip_padding_horizontal":14,"choice_chip_title_size":12,"choice_chip_title_line_height":18,"choice_chip_title_weight":600,"choice_chip_gap":11,"tabs_height":40,"tabs_track_padding":4,"tabs_track_corner_radius":10,"tabs_pill_corner_radius":8,"tabs_title_size":13,"tabs_title_weight":500,"tabs_title_line_height":22,"text_field_corner_radius":12,"text_field_min_height":41,"text_field_padding_vertical":10,"text_field_padding_horizontal":15,"text_field_border_width":2,"button_title_size":14,"button_title_line_height":21,"button_title_weight":600}}""")
        val chip = f.projection.buildChoiceChipProps(true)
        assertEquals("9.0", chip["borderRadius"])
        assertEquals(7f, chip["paddingTop"])
        assertEquals(14f, chip["paddingLeft"])
        assertEquals(11f, chip["marginRight"])
        val chipTitle = f.projection.buildChoiceChipTextProps("A", true)
        assertEquals(12f, chipTitle["fontSize"])
        assertEquals(18f, chipTitle["lineHeight"])
        assertEquals("600", chipTitle["fontWeight"])
        val track = f.projection.buildTabTrackProps()
        assertEquals(40f, track["height"])
        assertEquals("10.0", track["borderRadius"])
        assertEquals(4f, track["padding"])
        val pill = f.projection.buildTabHeaderProps(true)
        assertEquals(32f, pill["height"])
        assertEquals("8.0", pill["borderRadius"])
        val title = f.projection.buildTabHeaderTextProps("B", true)
        assertEquals(13f, title["fontSize"])
        assertEquals("500", title["fontWeight"])
        val input = f.projection.planProperties("TextField", mapOf("id" to "input", "component" to "TextField")).props
        assertEquals("12.0", input["borderRadius"])
        assertEquals(41f, input["minHeight"])
        assertFalse("height" in input)
        assertEquals(10f, input["paddingTop"])
        assertEquals(15f, input["paddingLeft"])
        assertTrue(input["border"].toString().startsWith("2"))
        f.model.rememberDefinition("button", mapOf("id" to "button", "component" to "Button", "variant" to "primary"))
        f.model.replaceBatchParents(mapOf("label" to "button"))
        val buttonTitle = f.projection.planProperties("Text", mapOf("id" to "label", "component" to "Text", "text" to "Go")).props
        assertEquals(14f, buttonTitle["fontSize"])
        assertEquals(21f, buttonTitle["lineHeight"])
        assertEquals("600", buttonTitle["fontWeight"])
    }

    @Test
    fun refreshClearsShadowAndKeepsExplicitStylesAndDisabledOpacityState() {
        val f = Fixture()
        f.model.surfaceId = "paint-refresh"
        f.model.rememberDefinition("card", mapOf("id" to "card", "component" to "Card"))
        f.model.rememberDefinition("button", mapOf("id" to "button", "component" to "Button", "styles" to mapOf("opacity" to 0.5f)))
        f.model.rememberDefinition("hidden", mapOf("id" to "hidden", "component" to "Button", "styles" to mapOf("opacity" to 1f)))
        f.projection.idToTag["card"] = 1
        f.projection.idToTag["button"] = 2
        f.projection.idToTag["hidden"] = 3
        f.projection.commitBatch(A2UIProjectionBatch(listOf(
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 1, viewName = "KRView", props = mapOf("boxShadow" to "0 1 2 4278190080 0", "wrapperBoxShadowView" to 1)),
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 2, viewName = "KRView", props = mapOf("__disabled" to true, "opacity" to 0.25f, "touchEnable" to 0)),
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 3, viewName = "KRView", props = mapOf("height" to 0, "opacity" to 0, "minHeight" to 0)),
        )))
        f.model.theme.patch("""{"shape":{"card_shadow_opacity_light":0,"card_shadow_opacity_dark":0,"button_disabled_opacity":0.2}}""")
        val updates = f.projection.refreshTheme().associateBy { it.tag }
        assertTrue(updates[1]?.props?.containsKey("boxShadow") == true)
        assertNull(updates[1]?.props?.get("boxShadow"))
        assertNull(updates[1]?.props?.get("wrapperBoxShadowView"))
        assertEquals(0.1f, updates[2]?.props?.get("opacity"))
        assertEquals(true, updates[2]?.props?.get("__disabled"))
        assertFalse(updates[2]?.props?.containsKey("touchEnable") == true)
        assertFalse(updates[3]?.props?.containsKey("opacity") == true)
        assertFalse(updates[3]?.props?.containsKey("height") == true)
        assertFalse(updates[3]?.props?.containsKey("minHeight") == true)
        assertFalse(updates[3]?.props?.containsKey("paddingTop") == true)
        val explicit = f.projection.planProperties("Text", mapOf("id" to "markdown", "component" to "Text", "styles" to mapOf("fontSize" to 15, "color" to "function_red"))).props
        assertEquals(setOf("fontSize", "color"), explicit["__explicitStyleKeys"])
    }

    @Test
    fun mapperVariantDefaultsUseTheRequestedSurfaceResolver() {
        val f = Fixture()
        f.model.theme.patch("""{"colors":{"mapper_ink":{"light":"#123456","dark":"#654321"}},"typography":{"h1":{"size":27,"weight":600,"color":"mapper_ink"},"body":{"size":12,"weight":500,"color":"text_link"},"caption":{"size":8,"color":"mapper_ink"}}}""")
        assertEquals(27f, A2UIComponentMapper.getVariantFontSize("h1", f.model.theme))
        assertEquals("600", A2UIComponentMapper.getVariantFontWeight("h1", f.model.theme))
        assertEquals(f.model.theme.color("mapper_ink"), A2UIComponentMapper.getVariantColor("h1", f.model.theme))
        assertEquals(8f, A2UIComponentMapper.getVariantFontSize("caption", f.model.theme))
        assertEquals(f.model.theme.color("mapper_ink"), A2UIComponentMapper.getVariantColor("caption", f.model.theme))
        assertEquals(12f, A2UIComponentMapper.getVariantFontSize("unknown", f.model.theme))
        assertEquals("500", A2UIComponentMapper.getVariantFontWeight("body", f.model.theme))
        assertEquals(com.tencent.kuikly.a2ui.theme.A2UITheme.globalResolver.typography("h2")["fontSize"], A2UIComponentMapper.getVariantFontSize("h2"))
    }

    @Test
    fun themeInputDimensionsDoNotChangeTheExistingParentAlignmentPolicy() {
        val f = Fixture()
        f.model.rememberDefinition("row", mapOf("id" to "row", "component" to "Row", "align" to "start"))
        f.model.replaceBatchParents(mapOf("short" to "row", "long" to "row", "date" to "row", "explicit-date" to "row"))
        val short = f.projection.planProperties("TextField", mapOf("id" to "short", "component" to "TextField")).props
        assertFalse("alignSelf" in short)
        assertFalse("height" in short)
        val long = f.projection.planProperties("TextField", mapOf("id" to "long", "component" to "TextField", "variant" to "longText")).props
        assertEquals("stretch", long["alignSelf"])
        val date = f.projection.planProperties("DateTimeInput", mapOf("id" to "date", "component" to "DateTimeInput")).props
        assertEquals("stretch", date["alignSelf"])
        val explicit = f.projection.planProperties("DateTimeInput", mapOf("id" to "explicit-date", "component" to "DateTimeInput", "styles" to mapOf("height" to 50))).props
        assertFalse("alignSelf" in explicit)
        assertEquals(50, explicit["height"])
    }

    @Test
    fun chartHeightFollowsSurfaceThemeAndRetainsExplicitHeightAcrossRefresh() {
        val f = Fixture()
        f.model.surfaceId = "chart-theme"
        f.model.theme.patch("""{"shape":{"chart_height":300}}""")
        val plain = mapOf<String, Any?>("id" to "chart", "component" to "Chart")
        val explicit = mapOf<String, Any?>("id" to "explicit", "component" to "Chart", "styles" to mapOf("height" to 180))
        assertEquals(300f, f.projection.planProperties("Chart", plain).props["height"])
        assertEquals(180, f.projection.planProperties("Chart", explicit).props["height"])
        f.model.rememberDefinition("chart", plain)
        f.model.rememberDefinition("explicit", explicit)
        f.projection.idToTag["chart"] = 1
        f.projection.idToTag["explicit"] = 2
        f.projection.commitBatch(A2UIProjectionBatch(listOf(
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 1, viewName = "Chart", props = mapOf("height" to 300f)),
            A2UIMessage(type = A2UIMessageType.CREATE_COMPONENT, surfaceId = f.model.surfaceId, tag = 2, viewName = "Chart", props = mapOf("height" to 180)),
        )))
        f.model.theme.patch("""{"shape":{"chart_height":360}}""")
        val updates = f.projection.refreshTheme().associateBy { it.tag }
        assertEquals(360f, updates[1]?.props?.get("height"))
        assertEquals(180, updates[2]?.props?.get("height"))
        assertTrue(updates.values.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
    }

    @Test
    fun decoderRejectsMultipleMessagesAndPlansOfficialRpcWithoutMutatingModel() {
        val f = Fixture()
        val rpc = mapOf("functionCallId" to "test", "callFunction" to mapOf(
            "@call" to "architectureLabel", "catalogId" to "test:projection", "args" to emptyMap<String, Any?>(),
        ))
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            f.decoder.decode(mapOf("version" to "1.0", "callRendererFunction" to rpc,
                "createSurface" to mapOf("surfaceId" to "s", "catalogId" to "test:projection")))
        }
        val envelope = f.decoder.decode(mapOf("version" to "1.0", "callRendererFunction" to rpc))
        assertEquals(listOf(A2UICommandKind.CALL_RENDERER), envelope?.commands?.map { it.kind })
        assertEquals("", f.model.surfaceId)
        assertTrue(f.model.data.isEmpty())
    }
}
