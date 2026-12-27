package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class A2UIThemeIntegrationTest {
    @AfterTest
    fun restoreDefaults() {
        A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
        A2UITheme.setColorMode("light")
    }

    private fun adapter(): A2UIProtocolAdapter = A2UIProtocolAdapter().apply {
        setExpectedProtocolVersion(A2UIProtocolVersion.V1_0)
        strictV10 = true
    }

    private fun create(adapter: A2UIProtocolAdapter, components: List<Map<String, Any?>>, data: Map<String, Any?> = emptyMap()): List<A2UIMessage> =
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "theme-surface", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to components, "dataModel" to data,
        )))

    private fun color(token: String): String = A2UIColorSupport.hexToKuiklyColor(A2UITheme.globalResolver.color(token))

    @Test
    fun customFixedColorUsesNativeTextColorAndRefreshesWithoutRecreation() {
        val catalogId = "demo_custom_catalog_v1_0.json"
        val viewName = "ThemeTestMyA2UIView"
        val registry = com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
        registry.registerCatalog(catalogId, "MyA2UIView", viewName)
        try {
            assertEquals(listOf("textColor" to "text_primary"), A2UIComponentMapper.expandStyles(
                "MyA2UIView", mapOf("color" to "text_primary", "fontSize" to 30, "fontWeight" to 700),
            ))
            assertTrue(A2UIComponentMapper.expandStyles("Icon", mapOf("color" to "text_primary")).isEmpty())
            val adapter = adapter()
            adapter.setTheme("""{"colors":{"text_primary":{"light":"#123456","dark":"#654321"}}}""")
            val initial = create(adapter, listOf(mapOf(
                "id" to "root", "component" to "MyA2UIView", "@catalogId" to catalogId,
                "text" to "Fixed custom view", "styles" to mapOf("color" to "text_primary"),
            )))
            val created = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == viewName }
            assertEquals(A2UIColorSupport.hexToKuiklyColor("#123456"), created.props?.get("textColor"))
            assertEquals("Fixed custom view", created.props?.get("text"))
            val data = adapter.getDataModelSnapshot()
            A2UITheme.setColorMode("dark")
            val updates = adapter.refreshTheme()
            assertTrue(updates.none { it.type == A2UIMessageType.CREATE_COMPONENT })
            assertEquals(A2UIColorSupport.hexToKuiklyColor("#654321"), updates.first { it.tag == created.tag }.props?.get("textColor"))
            assertEquals(data, adapter.getDataModelSnapshot())
        } finally {
            registry.unregisterCatalog(catalogId, "MyA2UIView")
        }
    }

    @Test
    fun checkboxUsesDedicatedColorsAndRefreshesWithoutChangingSelection() {
        val adapter = adapter()
        adapter.setTheme("""{"colors":{"brand_primary":{"light":"#123456","dark":"#654321"}}}""")
        val initial = create(adapter, listOf(mapOf(
            "id" to "root", "component" to "CheckBox", "label" to "Selected",
            "value" to mapOf("@path" to "/selected"),
        )), mapOf("selected" to true))
        val created = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRCheckBoxView" }
        val props = created.props.orEmpty()
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#123456"), props["checkedColor"])
        assertEquals(color("checkbox_off"), props["uncheckedColor"])
        assertEquals(color("button_primary_title"), props["checkMarkColor"])
        assertEquals(true, props["checked"])
        assertTrue(props.keys.none { it.startsWith("__") && it.endsWith("Color") })
        val data = adapter.getDataModelSnapshot()
        A2UITheme.setColorMode("dark")
        val updates = adapter.refreshTheme()
        assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        val refreshed = updates.first { it.tag == created.tag }.props.orEmpty()
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#654321"), refreshed["checkedColor"])
        assertTrue(refreshed.keys.none { it.startsWith("__") && it.endsWith("Color") })
        assertEquals(data, adapter.getDataModelSnapshot())
    }

    @Test
    fun originalCardShapeFieldsDriveTheProjectedProperties() {
        val adapter = adapter()
        adapter.setTheme("""{"shape":{"card_corner_radius":23,"card_padding":7,"card_content_spacing":5,"card_border_width":2,"card_shadow_opacity_light":0}}""")
        val messages = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Card", "child" to "title"),
            mapOf("id" to "title", "component" to "Text", "text" to "Card"),
        ))
        val card = messages.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRView" }.props.orEmpty()
        assertEquals(23f, card["borderRadius"].toString().toFloat())
        assertEquals(7f, (card["padding"] as Number).toFloat())
        assertEquals(5f, (card["gap"] as Number).toFloat())
        assertTrue(card["border"].toString().startsWith("2"))
        assertEquals(5, adapter.theme.overrideCount)
    }

    @Test
    fun colorModeRefreshUpdatesExistingTagsWithoutChangingInputOrActions() {
        val adapter = adapter()
        adapter.setTheme("""{"colors":{"text_primary":{"light":"#112233","dark":"#445566"}}}""")
        val initial = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("text", "input", "button")),
            mapOf("id" to "text", "component" to "Text", "text" to "Title"),
            mapOf("id" to "input", "component" to "TextField", "label" to "Name", "value" to mapOf("@path" to "/name")),
            mapOf("id" to "button", "component" to "Button", "child" to "button-title", "variant" to "primary",
                "action" to mapOf("event" to mapOf("name" to "submit"))),
            mapOf("id" to "button-title", "component" to "Text", "text" to "Submit"),
        ), mapOf("name" to "Typed name"))
        val text = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Title" }
        val originalTags = initial.filter { it.type == A2UIMessageType.CREATE_COMPONENT }.map { it.tag }.toSet()
        val data = adapter.getDataModelSnapshot()
        val actions = adapter.getActionTags()
        A2UITheme.setColorMode("dark")
        val updates = adapter.refreshTheme()
        assertTrue(updates.isNotEmpty())
        assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag in originalTags })
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#445566"), updates.first { it.tag == text.tag }.props?.get("color"))
        assertTrue(updates.all { it.props?.containsKey("text") != true && it.props?.containsKey("value") != true })
        assertEquals(data, adapter.getDataModelSnapshot())
        assertEquals(actions, adapter.getActionTags())
        A2UITheme.setColorMode("light")
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#112233"), adapter.refreshTheme().first { it.tag == text.tag }.props?.get("color"))
    }

    @Test
    fun nestedTextAndLayoutsStayTransparentWhileExplicitBackgroundsRefresh() {
        val adapter = adapter()
        adapter.setTheme("""{"colors":{"bg_primary":{"light":"#123456","dark":"#654321"}}}""")
        val initial = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Card", "child" to "body"),
            mapOf("id" to "body", "component" to "Column", "children" to listOf("plain", "fixed", "clear", "button")),
            mapOf("id" to "plain", "component" to "Text", "text" to "Plain"),
            mapOf("id" to "fixed", "component" to "Text", "text" to "Fixed", "styles" to mapOf("backgroundColor" to "bg_primary")),
            mapOf("id" to "clear", "component" to "Text", "text" to "Clear", "styles" to mapOf("backgroundColor" to "transparent")),
            mapOf("id" to "button", "component" to "Button", "variant" to "primary", "child" to "button-row"),
            mapOf("id" to "button-row", "component" to "Row", "children" to listOf("button-title")),
            mapOf("id" to "button-title", "component" to "Text", "text" to "Nested title"),
        ))
        val created = initial.filter { it.type == A2UIMessageType.CREATE_COMPONENT }
        val card = created.first { it.parentTag == -1 }
        val body = created.first { it.parentTag == card.tag }
        val buttonTitle = created.first { it.props?.get("text") == "Nested title" }
        val buttonRow = created.first { it.tag == buttonTitle.parentTag }
        val button = created.first { it.tag == buttonRow.parentTag }
        val backgrounds = mutableMapOf(card.tag to "bg_primary", body.tag to "transparent", button.tag to "button_primary", buttonRow.tag to "transparent")
        for ((text, token) in listOf("Plain" to "transparent", "Fixed" to "bg_primary", "Clear" to "transparent", "Nested title" to "transparent")) {
            backgrounds[created.first { it.props?.get("text") == text }.tag] = token
        }
        fun assertBackgrounds(messages: List<A2UIMessage>) {
            for ((tag, token) in backgrounds) {
                assertEquals(A2UIColorSupport.hexToKuiklyColor(adapter.theme.color(token)), messages.first { it.tag == tag }.props?.get("backgroundColor"), "$tag/$token")
            }
        }
        assertBackgrounds(created)
        for (mode in listOf("dark", "light")) {
            A2UITheme.setColorMode(mode)
            val updates = adapter.refreshTheme()
            assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
            assertBackgrounds(updates)
        }
        assertBackgrounds(adapter.setTheme("""{"colors":{"bg_primary":{"light":"#ABCDEF","dark":"#FEDCBA"}}}"""))
        assertBackgrounds(adapter.clearTheme())
    }

    @Test
    fun explicitColorTokenHasPriorityOverTheTypographyColor() {
        val adapter = adapter()
        val messages = create(adapter, listOf(mapOf(
            "id" to "root", "component" to "Text", "text" to "Error", "styles" to mapOf("color" to "function_red"),
        )))
        val text = messages.first { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertEquals(color("function_red"), text.props?.get("color"))
        val updates = adapter.setTheme("""{"typography":{"body":{"color":"text_link"}}}""")
        assertEquals(color("function_red"), updates.first { it.tag == text.tag }.props?.get("color"))
    }

    @Test
    fun disabledButtonsUseTheConfiguredOpacityAndStayDisabledOnRefresh() {
        val adapter = adapter()
        adapter.setTheme("""{"shape":{"button_disabled_opacity":0.25}}""")
        val created = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Button", "child" to "title", "variant" to "primary",
                "action" to mapOf("event" to mapOf("name" to "submit")),
                "@checks" to listOf(mapOf("condition" to mapOf("@call" to "required", "args" to mapOf("value" to mapOf("@path" to "/name"))), "message" to "Name is required"))),
            mapOf("id" to "title", "component" to "Text", "text" to "Submit"),
        ), mapOf("name" to ""))
        val button = created.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("touchEnable") == 0 }
        assertEquals(0.25f, (button.props?.get("opacity") as Number).toFloat())
        val data = adapter.getDataModelSnapshot()
        val refreshed = adapter.setTheme("""{"shape":{"button_disabled_opacity":0.6}}""").first { it.tag == button.tag }
        assertEquals(0.6f, (refreshed.props?.get("opacity") as Number).toFloat())
        assertTrue(refreshed.props?.get("__disabled") == true)
        assertEquals(data, adapter.getDataModelSnapshot())
    }

    @Test
    fun authorHexAndUnknownTokensProduceDiagnostics() {
        for (invalid in listOf<Any>("#FFFFFF", "4294967295", 4294967295L, "red", "unknown_color_token")) {
            val adapter = adapter()
            val errors = mutableListOf<Map<String, Any?>>()
            adapter.onProtocolError = { errors.add(it) }
            create(adapter, listOf(mapOf("id" to "root", "component" to "Text", "text" to "Invalid", "styles" to mapOf("color" to invalid))))
            assertTrue(errors.isNotEmpty(), "Source color $invalid must not silently become transparent")
            assertTrue(errors.any { it["message"].toString().contains(invalid.toString()) })
        }
    }

    @Test
    fun deletingSurfaceClearsOverridesAndNextSurfaceInheritsDefault() {
        val adapter = adapter()
        adapter.setTheme("""{"shape":{"card_corner_radius":27}}""")
        create(adapter, listOf(mapOf("id" to "root", "component" to "Text", "text" to "Before")))
        adapter.convertMessage(mapOf("version" to "1.0", "deleteSurface" to mapOf("surfaceId" to "theme-surface")))
        assertEquals(0, adapter.theme.overrideCount)
        val next = create(adapter, listOf(mapOf("id" to "root", "component" to "Text", "text" to "After")))
        assertTrue(next.any { it.type == A2UIMessageType.CREATE_COMPONENT })
        assertEquals(A2UITheme.globalResolver.shape("card_corner_radius"), adapter.theme.shape("card_corner_radius"))
    }

    @Test
    fun sourceTokenIsRetainedAcrossRepeatedRefreshes() {
        val adapter = adapter()
        adapter.setTheme("""{"colors":{"custom_title":{"light":"#123456","dark":"#654321"}}}""")
        val created = create(adapter, listOf(mapOf("id" to "root", "component" to "Text", "text" to "Custom", "styles" to mapOf("color" to "custom_title"))))
        val tag = created.first { it.type == A2UIMessageType.CREATE_COMPONENT }.tag
        A2UITheme.setColorMode("dark")
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#654321"), adapter.refreshTheme().first { it.tag == tag }.props?.get("color"))
        A2UITheme.setColorMode("light")
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#123456"), adapter.refreshTheme().first { it.tag == tag }.props?.get("color"))
        assertEquals(2, adapter.theme.overrideCount)
    }

    @Test
    fun templateInstancesKeepTheirScopeDuringColorRefresh() {
        val adapter = adapter()
        adapter.setTheme("""{"colors":{"custom_title":{"light":"#123456","dark":"#654321"}}}""")
        val created = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to mapOf("componentId" to "row", "path" to "/rows")),
            mapOf("id" to "row", "component" to "Text", "text" to mapOf("@path" to "title"), "styles" to mapOf("color" to mapOf("@path" to "tone"))),
        ), mapOf("rows" to listOf(mapOf("title" to "First", "tone" to "custom_title"), mapOf("title" to "Second", "tone" to "function_red"))))
        val first = created.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "First" }
        val second = created.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Second" }
        assertEquals("0", first.props?.get("backgroundColor"))
        assertEquals("0", second.props?.get("backgroundColor"))
        val data = adapter.getDataModelSnapshot()
        A2UITheme.setColorMode("dark")
        val updates = adapter.refreshTheme()
        assertEquals("0", updates.first { it.tag == first.tag }.props?.get("backgroundColor"))
        assertEquals("0", updates.first { it.tag == second.tag }.props?.get("backgroundColor"))
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#654321"), updates.first { it.tag == first.tag }.props?.get("color"))
        assertEquals(color("function_red"), updates.first { it.tag == second.tag }.props?.get("color"))
        assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertEquals(data, adapter.getDataModelSnapshot())
    }

    @Test
    fun chartHeightUsesTheThemeUnlessTheAuthorSetsItExplicitly() {
        val adapter = adapter()
        adapter.setTheme("""{"shape":{"chart_height":210}}""")
        val created = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("chart", "fixed")),
            mapOf("id" to "chart", "component" to "Chart", "type" to "pie", "chartData" to listOf(mapOf("label" to "A", "value" to 1))),
            mapOf("id" to "fixed", "component" to "Chart", "type" to "pie", "chartData" to listOf(mapOf("label" to "B", "value" to 2)), "styles" to mapOf("height" to 190)),
        ))
        val charts = created.filter { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("type") == "pie" }
        assertEquals(2, charts.size)
        val inherited = charts.first { (it.props?.get("height") as Number).toFloat() == 210f }
        val fixed = charts.first { (it.props?.get("height") as Number).toFloat() == 190f }
        val updates = adapter.setTheme("""{"shape":{"chart_height":310}}""")
        assertEquals(310f, (updates.first { it.tag == inherited.tag }.props?.get("height") as Number).toFloat())
        assertEquals(190f, (updates.first { it.tag == fixed.tag }.props?.get("height") as Number).toFloat())
        assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
    }

    @Test
    fun unchangedSurfaceConfigurationDoesNotProduceUpdates() {
        val adapter = adapter()
        create(adapter, listOf(mapOf("id" to "root", "component" to "Text", "text" to "Noop")))
        assertTrue(adapter.setTheme("{}").isEmpty())
        assertTrue(adapter.clearTheme().isEmpty())
        assertFalse(adapter.setTheme("""{"shape":{"card_corner_radius":27}}""").isEmpty())
        assertTrue(adapter.setTheme("""{"shape":{"card_corner_radius":27}}""").isEmpty())
        assertNotNull(adapter.theme.value("shape.card_corner_radius"))
    }

    @Test
    fun layoutRootSpacingUsesSnakeCaseThemeAndPreservesExplicitPaddingAndDataOnRefresh() {
        for ((component, paddingKey, gapKey) in listOf(
            Triple("Row", "row_padding", "row_gap"),
            Triple("Column", "column_padding", "column_gap"),
            Triple("List", "list_padding", "list_item_gap"),
        )) {
            for (explicitPadding in listOf(false, true)) {
                val adapter = adapter()
                adapter.setTheme("""{"shape":{"$paddingKey":8,"$gapKey":5}}""")
                val initial = create(adapter, listOf(
                    mapOf("id" to "root", "component" to component, "children" to listOf("label"),
                        "styles" to if (explicitPadding) mapOf("padding" to 17) else emptyMap<String, Any?>()),
                    mapOf("id" to "label", "component" to "Text", "text" to mapOf("@path" to "/label")),
                ), mapOf("label" to "Retained data", "count" to 3))
                val root = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.parentTag == -1 }
                assertEquals(if (explicitPadding) 17f else 8f, (root.props?.get("padding") as Number).toFloat(), component)
                assertEquals(5f, (root.props?.get("gap") as Number).toFloat(), component)
                val data = adapter.getDataModelSnapshot()
                val updates = adapter.setTheme("""{"shape":{"$paddingKey":12,"$gapKey":9}}""")
                val refreshed = updates.first { it.tag == root.tag }
                assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT }, component)
                assertEquals(if (explicitPadding) 17f else 12f, (refreshed.props?.get("padding") as Number).toFloat(), component)
                assertEquals(9f, (refreshed.props?.get("gap") as Number).toFloat(), component)
                assertEquals(data, adapter.getDataModelSnapshot(), component)
            }
        }
    }

    @Test
    fun defaultBlueThemeSwitchesModeWithoutChangingTagsOrBoundData() {
        A2UITheme.setColorMode("light")
        val adapter = adapter()
        val initial = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("label", "toggle")),
            mapOf("id" to "label", "component" to "Text", "text" to mapOf("@path" to "/label")),
            mapOf("id" to "toggle", "component" to "CheckBox", "label" to "Selected", "value" to mapOf("@path" to "/selected")),
        ), mapOf("label" to "Cool blue", "selected" to true))
        val text = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Cool blue" }
        val checkbox = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRCheckBoxView" }
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#323232"), text.props?.get("color"))
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#0052D9"), checkbox.props?.get("checkedColor"))
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#0E1522"), checkbox.props?.get("checkMarkColor"))
        val tags = initial.filter { it.type == A2UIMessageType.CREATE_COMPONENT }.map { it.tag }.toSet()
        val data = adapter.getDataModelSnapshot()
        A2UITheme.setColorMode("dark")
        val updates = adapter.refreshTheme()
        assertTrue(updates.isNotEmpty() && updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag in tags })
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#F5F5F5"), updates.first { it.tag == text.tag }.props?.get("color"))
        val updatedCheckbox = updates.first { it.tag == checkbox.tag }.props.orEmpty()
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#82B1FF"), updatedCheckbox["checkedColor"])
        assertEquals(A2UIColorSupport.hexToKuiklyColor("#0E1522"), updatedCheckbox["checkMarkColor"])
        assertEquals(true, checkbox.props?.get("checked"))
        assertEquals(data, adapter.getDataModelSnapshot())
    }

    private fun assertBorder(message: A2UIMessage, width: Float, style: String, color: String) {
        val parts = message.props?.get("border").toString().trim().split(Regex("\\s+"))
        assertEquals(3, parts.size)
        assertEquals(width, parts[0].toFloat())
        assertEquals(style, parts[1])
        assertEquals(A2UIColorSupport.hexToKuiklyColor(color), parts[2])
        for (key in listOf("borderWidth", "borderColor", "borderStyle")) assertFalse(key in message.props.orEmpty())
    }

    @Test
    fun borderFormatsRefreshOrdinaryAndScopedTemplatesWithoutIllegalStyleSideEffects() {
        for (template in listOf(false, true)) {
            for (structured in listOf(false, true)) {
                A2UITheme.setColorMode("light")
                val adapter = adapter().apply { onProtocolError = { error(it.toString()) } }
                adapter.setTheme("""{"colors":{"business_border":{"light":"#123456","dark":"#654321"}}}""")
                val border = if (structured) mapOf("width" to 2, "style" to "dashed",
                    "color" to mapOf("@path" to if (template) "ink" else "/ink"))
                    else "2 dashed business_border"
                val initial = create(adapter, listOfNotNull(
                    if (template) mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "bordered", "path" to "/items")) else null,
                    mapOf("id" to if (template) "bordered" else "root", "component" to "Text",
                        "text" to if (template) mapOf("@path" to "title") else "Bordered",
                        "styles" to mapOf("border" to border, "borderColor" to "not_a_theme_color",
                            "borderWidth" to mapOf("@path" to "/ignored"), "borderStyle" to "not_a_border_style")),
                ), mapOf("items" to listOf(mapOf("title" to "Bordered", "ink" to "business_border")),
                    "ink" to "business_border", "ignored" to 7))
                val text = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Bordered" }
                assertBorder(text, 2f, "dashed", "#123456")
                assertFalse(adapter.updateDataModelValue("/ignored", 20).any { it.tag == text.tag })
                val data = adapter.getDataModelSnapshot()
                A2UITheme.setColorMode("dark")
                val refreshed = adapter.refreshTheme()
                assertTrue(refreshed.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
                assertBorder(refreshed.single { it.tag == text.tag }, 2f, "dashed", "#654321")
                assertEquals(data, adapter.getDataModelSnapshot())
            }
        }
    }

    @Test
    fun borderDefinitionUpdatesSwitchFormatsAndExplicitlyRemoveBorderWithoutRecreation() {
        A2UITheme.setColorMode("light")
        val adapter = adapter().apply { onProtocolError = { error(it.toString()) } }
        adapter.setTheme("""{"colors":{"business_border":{"light":"#123456","dark":"#654321"}}}""")
        fun definition(border: Any) = mapOf("id" to "root", "component" to "Text", "text" to "Bordered",
            "styles" to mapOf("border" to border))
        val initial = create(adapter, listOf(definition("2 dashed business_border")))
        val text = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT }
        val changed = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "theme-surface", "components" to listOf(definition(mapOf("width" to 3, "style" to "dotted", "color" to "business_border"))),
        )))
        assertTrue(changed.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertBorder(changed.single { it.tag == text.tag }, 3f, "dotted", "#123456")
        val cleared = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "theme-surface", "components" to listOf(definition(mapOf("width" to 0, "style" to "solid", "color" to "transparent"))),
        )))
        assertTrue(cleared.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertBorder(cleared.single { it.tag == text.tag }, 0f, "solid", "#00000000")
        A2UITheme.setColorMode("dark")
        val refreshed = adapter.refreshTheme()
        assertTrue(refreshed.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        assertBorder(refreshed.single { it.tag == text.tag }, 0f, "solid", "#00000000")
    }

    @Test
    fun chartExtensionUsesUnifiedBorderFormatsAcrossThemeRefresh() {
        for (border in listOf("2 solid business_border", mapOf("width" to 2, "style" to "solid", "color" to "business_border"))) {
            A2UITheme.setColorMode("light")
            val adapter = adapter().apply { onProtocolError = { error(it.toString()) } }
            adapter.setTheme("""{"colors":{"business_border":{"light":"#123456","dark":"#654321"}}}""")
            val initial = create(adapter, listOf(mapOf("id" to "root", "component" to "Chart", "type" to "bar",
                "chartData" to emptyList<Any?>(), "styles" to mapOf("border" to border))))
            val chart = initial.single { it.type == A2UIMessageType.CREATE_COMPONENT }
            assertBorder(chart, 2f, "solid", "#123456")
            A2UITheme.setColorMode("dark")
            assertBorder(adapter.refreshTheme().single { it.tag == chart.tag }, 2f, "solid", "#654321")
        }
    }

    @Test
    fun cardShadowUsesSnakeCaseOffsetsAndCurrentColorModeOpacityWithoutRecreation() {
        A2UITheme.setColorMode("light")
        val adapter = adapter()
        adapter.setTheme("""{"shape":{"card_shadow_offset_x":-2,"card_shadow_offset_y":-3,"card_shadow_radius":4,"card_shadow_opacity_light":0.25,"card_shadow_opacity_dark":0.5},"colors":{"card_shadow":{"light":"#000000","dark":"#000000"}}}""")
        val initial = create(adapter, listOf(
            mapOf("id" to "root", "component" to "Card", "child" to "label"),
            mapOf("id" to "label", "component" to "Text", "text" to mapOf("@path" to "/label")),
        ), mapOf("label" to "Retained card data"))
        val card = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT && it.parentTag == -1 }
        val lightShadow = card.props?.get("boxShadow").toString()
        assertTrue(lightShadow.contains("-2.0 -3.0 4.0"))
        assertTrue(lightShadow.contains(A2UIColorSupport.hexToKuiklyColor("#3F000000")))
        assertEquals(1, card.props?.get("wrapperBoxShadowView"))
        val data = adapter.getDataModelSnapshot()
        A2UITheme.setColorMode("dark")
        val updates = adapter.refreshTheme()
        assertTrue(updates.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        val refreshed = updates.first { it.tag == card.tag }
        val darkShadow = refreshed.props?.get("boxShadow").toString()
        assertTrue(darkShadow.contains("-2.0 -3.0 4.0"))
        assertTrue(darkShadow.contains(A2UIColorSupport.hexToKuiklyColor("#7F000000")))
        assertTrue(lightShadow != darkShadow)
        assertEquals(1, refreshed.props?.get("wrapperBoxShadowView"))
        assertEquals(data, adapter.getDataModelSnapshot())
    }
}
