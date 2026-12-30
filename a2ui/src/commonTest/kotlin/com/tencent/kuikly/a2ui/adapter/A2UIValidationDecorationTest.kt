package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.theme.A2UITheme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIValidationDecorationTest {
    @AfterTest
    fun restoreColorMode() {
        A2UITheme.setColorMode("light")
    }

    private fun adapter() = A2UIProtocolAdapter().apply {
        strictV10 = true
        onProtocolError = { error(it.toString()) }
    }

    private fun create(adapter: A2UIProtocolAdapter, components: List<Map<String, Any?>>, data: Map<String, Any?>) =
        adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "validation", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to components, "dataModel" to data,
        )))

    private fun check(path: String) = listOf(mapOf(
        "condition" to mapOf("@path" to path), "message" to "Choose a destination",
    ))

    private fun picker(id: String = "root", styles: Map<String, Any?> = emptyMap(), checkPath: String = "/valid") = mapOf(
        "id" to id, "component" to "ChoicePicker", "displayStyle" to "checkbox",
        "variant" to "mutuallyExclusive", "label" to "Destinations",
        "options" to listOf(mapOf("label" to "Dali", "value" to "dali"), mapOf("label" to "Sanya", "value" to "sanya")),
        "value" to mapOf("@path" to "/selected"), "@checks" to check(checkPath), "styles" to styles,
    )

    private fun update(adapter: A2UIProtocolAdapter, wire: Boolean, path: String, value: Any?): List<A2UIMessage> =
        if (wire) adapter.convertMessage(mapOf("version" to "1.0", "updateDataModel" to mapOf(
            "surfaceId" to "validation", "path" to path, "value" to value,
        ))) else adapter.updateDataModelValue(path, value)

    private fun border(messages: List<A2UIMessage>, tag: Int): Any? {
        val message = messages.lastOrNull { it.tag == tag && "border" in it.props.orEmpty() }
        assertTrue(message != null, "Missing border update for tag $tag: $messages")
        return message.props?.get("border")
    }

    private fun assertBorder(value: Any?, width: Float, style: String, hex: String) {
        val parts = value.toString().split(' ')
        assertEquals(width, parts[0].toFloat())
        assertEquals(style, parts[1])
        assertEquals(A2UIColorSupport.hexToKuiklyColor(hex), parts[2])
    }

    @Test
    fun choiceClicksDoNotIntroduceAnInputBorderAndCanClearAnErrorBorder() {
        val adapter = adapter()
        val definition = picker().toMutableMap().apply {
            put("@checks", listOf(mapOf(
                "condition" to mapOf("@call" to "required", "args" to mapOf("value" to mapOf("@path" to "/selected"))),
                "message" to "Choose a destination",
            )))
        }
        val initial = create(adapter, listOf(definition), mapOf("selected" to listOf("dali")))
        val root = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT }
        assertNull(root.props?.get("border"))
        val changed = adapter.updateChoicePickerSelection("root", "sanya")
        assertNull(border(changed, root.tag))
        val invalid = adapter.updateChoicePickerSelection("root", "sanya")
        assertBorder(border(invalid, root.tag), 1f, "solid", "#C51B20")
        assertEquals("Choose a destination", adapter.evaluateChecksForComponent("root").errorMessage)
        val restored = adapter.updateChoicePickerSelection("root", "dali")
        assertNull(border(restored, root.tag))
        assertNull(adapter.evaluateChecksForComponent("root").errorMessage)
        assertTrue((changed + invalid + restored).all { it.type == A2UIMessageType.UPDATE_COMPONENT })
    }

    @Test
    fun bothRefreshPathsRestoreAbsentExplicitAndZeroWidthBorders() {
        for (wire in listOf(false, true)) {
            for (style in listOf(emptyMap(), mapOf("border" to "2 dashed brand_primary"), mapOf("border" to "0 solid transparent"))) {
                val adapter = adapter()
                val initial = create(adapter, listOf(picker(styles = style)), mapOf("selected" to listOf("dali"), "valid" to false))
                val root = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT }
                assertBorder(root.props?.get("border"), 1f, "solid", "#C51B20")
                val restored = update(adapter, wire, "/valid", true)
                val value = border(restored, root.tag)
                when (style["border"]) {
                    null -> assertNull(value)
                    "2 dashed brand_primary" -> assertBorder(value, 2f, "dashed", "#0052D9")
                    else -> assertBorder(value, 0f, "solid", "#00000000")
                }
                val invalid = update(adapter, wire, "/valid", false)
                assertBorder(border(invalid, root.tag), 1f, "solid", "#C51B20")
                assertTrue((restored + invalid).none { it.type in listOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
            }
        }
    }

    @Test
    fun recoveryUsesCurrentDynamicBorderAndThemeRatherThanTheInitialValue() {
        for (wire in listOf(false, true)) {
            val adapter = adapter()
            val styles = mapOf("border" to mapOf("width" to mapOf("@path" to "/width"), "style" to "dotted", "color" to mapOf("@path" to "/ink")))
            val initial = create(adapter, listOf(picker(styles = styles)), mapOf("selected" to listOf("dali"), "valid" to false, "width" to 2, "ink" to "brand_primary"))
            val root = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT }
            update(adapter, wire, "/width", 3)
            update(adapter, wire, "/ink", "function_green")
            A2UITheme.setColorMode("dark")
            val restored = update(adapter, wire, "/valid", true)
            assertBorder(border(restored, root.tag), 3f, "dotted", "#34B35E")
            A2UITheme.setColorMode("light")
        }
    }

    @Test
    fun simultaneousCheckAndStyleUpdatesRestoreTheBorderInTheMergedMessage() {
        for (wire in listOf(false, true)) {
            val adapter = adapter()
            val initial = create(adapter, listOf(picker(
                styles = mapOf("border" to mapOf("@path" to "/state/border")), checkPath = "/state/valid",
            )), mapOf("selected" to listOf("dali"), "state" to mapOf("valid" to false, "border" to "2 solid brand_primary")))
            val root = initial.first { it.type == A2UIMessageType.CREATE_COMPONENT }
            val restored = update(adapter, wire, "/state", mapOf("valid" to true, "border" to "3 dashed function_green"))
            assertBorder(border(restored, root.tag), 3f, "dashed", "#23633C")
            assertTrue(restored.filter { it.tag == root.tag }.all { it.type == A2UIMessageType.UPDATE_COMPONENT })
        }
    }

    @Test
    fun liveInputsRestoreThemeBorderWidthAndBorderlessControlsStayBorderless() {
        for (wire in listOf(false, true)) {
            for (type in listOf("TextField", "DateTimeInput", "CheckBox", "Slider")) {
                val adapter = adapter()
                adapter.setTheme("""{"shape":{"text_field_border_width":3}}""")
                val definition = mapOf("id" to "root", "component" to type, "label" to "Input", "value" to when (type) {
                    "CheckBox" -> true
                    "Slider" -> 0.5
                    else -> "2026-12-30"
                }, "@checks" to check("/valid"))
                val initial = create(adapter, listOf(definition), mapOf("valid" to false))
                val decorated = initial.first { it.props?.get("border") == "1.0 solid ${A2UIColorSupport.hexToKuiklyColor("#C51B20")}" }
                val restored = update(adapter, wire, "/valid", true)
                if (type in listOf("TextField", "DateTimeInput")) {
                    assertBorder(border(restored, decorated.tag), 3f, "solid", "#D8D8D8")
                } else {
                    val props = restored.last { it.tag == decorated.tag }.props.orEmpty()
                    assertNull(props["border"], type)
                    assertTrue("border" in props || props[com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.FULL_SNAPSHOT] == true, type)
                }
            }
        }
    }

    @Test
    fun scopedTemplatesUseTheSameDecorationAndRestoreTheirOwnStyles() {
        for (wire in listOf(false, true)) {
            val adapter = adapter()
            val definition = picker(id = "picker", checkPath = "valid", styles = mapOf("border" to mapOf("width" to 2, "style" to "dashed", "color" to mapOf("@path" to "ink"))))
            val initial = create(adapter, listOf(
                mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "picker", "path" to "/items")), definition,
            ), mapOf("selected" to listOf("dali"), "items" to listOf(mapOf("valid" to false, "ink" to "brand_primary"))))
            assertTrue(initial.any { it.props?.get("border") == "1.0 solid ${A2UIColorSupport.hexToKuiklyColor("#C51B20")}" })
            update(adapter, wire, "/items/0/ink", "function_green")
            val restored = update(adapter, wire, "/items/0/valid", true)
            val instance = restored.lastOrNull { "border" in it.props.orEmpty() }
            assertTrue(instance != null, "No template border restored (wire=$wire): $restored")
            assertBorder(instance.props?.get("border"), 2f, "dashed", "#23633C")
            assertNull(instance.props?.get("__checkError"))
        }
    }

    @Test
    fun inputErrorMessagesClearAndButtonsKeepTheirExistingCheckBehavior() {
        for (wire in listOf(false, true)) {
            val adapter = adapter()
            val initial = create(adapter, listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("field", "button")),
                mapOf("id" to "field", "component" to "TextField", "value" to "Input", "@checks" to check("/valid")),
                mapOf("id" to "button", "component" to "Button", "child" to "label", "@checks" to check("/valid")),
                mapOf("id" to "label", "component" to "Text", "text" to "Submit"),
            ), mapOf("valid" to false))
            val errors = initial.filter { it.props?.get("text") == "Choose a destination" }
            assertTrue(errors.isNotEmpty())
            val button = initial.single { it.props?.get("__disabled") == true }
            assertEquals(0, button.props?.get("touchEnable"))
            assertEquals(0.45f, button.props?.get("opacity"))
            val restored = update(adapter, wire, "/valid", true)
            for (error in errors) {
                val cleared = restored.last { it.tag == error.tag }.props.orEmpty()
                assertEquals("", cleared["text"])
                assertEquals(0f, cleared["height"])
                assertEquals(0f, cleared["opacity"])
            }
            val enabled = restored.last { it.tag == button.tag }.props.orEmpty()
            assertEquals(false, enabled["__disabled"] ?: enabled["disabled"])
            assertEquals(1, enabled["touchEnable"])
            assertEquals(1f, enabled["opacity"])
            assertEquals(button.props?.get("border"), enabled["border"])
        }
    }

    @Test
    fun gradientInputsRecoverWithoutReintroducingTheSuppressedDefaultBorder() {
        for (wire in listOf(false, true)) {
            val adapter = adapter()
            val definition = mapOf("id" to "root", "component" to "TextField", "value" to "Input", "@checks" to check("/valid"),
                "styles" to mapOf("backgroundLinearGradient" to "linear-gradient(to-bottom, brand_primary 0, transparent 1)"))
            val initial = create(adapter, listOf(definition), mapOf("valid" to false))
            val decorated = initial.first { it.props?.get("border") == "1.0 solid ${A2UIColorSupport.hexToKuiklyColor("#C51B20")}" }
            assertNull(border(update(adapter, wire, "/valid", true), decorated.tag))
        }
    }
}
