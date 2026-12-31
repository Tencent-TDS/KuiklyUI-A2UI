package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIWrappedControlLayoutTest {
    private val sizes = mapOf("width" to 140, "height" to 60, "minWidth" to 0,
        "minHeight" to 20, "maxWidth" to 180, "maxHeight" to 90,
        "marginLeft" to 9, "marginRight" to 17)
    private val outerKeys = sizes.keys + setOf("flex", "__a2uiWeight")
    private val sizeKeys = A2UIComponentSpecs.sizeStyleKeys

    private fun adapter() = A2UIProtocolAdapter().apply {
        strictV10 = true
        onProtocolError = { error(it.toString()) }
    }

    private fun definitions(template: Boolean, styled: Boolean = true, weight: Int? = 2): List<Map<String, Any?>> {
        val prefix = if (template) "" else "/"
        fun control(id: String, type: String): Map<String, Any?> = buildMap {
            put("id", id)
            put("component", type)
            put("label", mapOf("@path" to "${prefix}label"))
            put("value", mapOf("@path" to prefix + if (type == "CheckBox") "checked" else "name"))
            if (type == "TextField") put("@checks", listOf(mapOf("condition" to false, "message" to "Invalid")))
            if (styled) put("styles", sizes)
            if (weight != null) put("weight", weight)
        }
        return listOfNotNull(
            if (template) mapOf("id" to "root", "component" to "List",
                "children" to mapOf("componentId" to "row", "path" to "/items")) else null,
            mapOf("id" to if (template) "row" else "root", "component" to "Row",
                "children" to listOf("input", "check")),
            control("input", "TextField"), control("check", "CheckBox"),
        )
    }

    private fun create(adapter: A2UIProtocolAdapter, template: Boolean): List<A2UIMessage> {
        val item = mapOf("name" to "Before", "checked" to false, "label" to "")
        return adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "wrapped", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to definitions(template),
            "dataModel" to if (template) mapOf("items" to listOf(item)) else item,
        )))
    }

    private fun update(adapter: A2UIProtocolAdapter, template: Boolean, styled: Boolean, weight: Int?) =
        adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "wrapped", "components" to definitions(template, styled, weight),
        )))

    private fun controls(messages: List<A2UIMessage>) = messages.filter {
        it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName in setOf("KRTextFieldView", "KRCheckBoxView")
    }

    private fun assertOuter(messages: List<A2UIMessage>, control: A2UIMessage, adapter: A2UIProtocolAdapter): A2UIMessage {
        val outer = messages.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == control.parentTag }
        val checkbox = control.viewName == "KRCheckBoxView"
        for ((key, value) in sizes) {
            val onEditor = !checkbox && key in sizeKeys
            val target = if (onEditor) control else outer
            assertEquals(value.toFloat(), (target.props!![key] as Number).toFloat(), key)
            if (onEditor) assertFalse(key in outer.props.orEmpty(), key)
        }
        assertEquals(2, outer.props!!["flex"])
        assertEquals(2, outer.props!!["__a2uiWeight"])
        assertFalse(control.props!!.containsKey("flex"))
        assertFalse(control.props!!.containsKey("__a2uiWeight"))
        if (checkbox) {
            assertFalse(control.props!!.keys.any { it in sizes && it !in setOf("marginRight", "width", "height") })
            assertEquals(adapter.theme.shape("check_box_size"), control.props!!["width"])
            assertEquals(adapter.theme.shape("check_box_size"), control.props!!["height"])
            assertEquals(adapter.theme.shape("check_box_label_gap"), control.props!!["marginRight"])
            assertEquals("center", control.props!!["alignSelf"])
            assertEquals("row", outer.props!!["flexDirection"])
            assertEquals("center", outer.props!!["alignItems"])
        } else {
            assertFalse(control.props!!.keys.any { it in sizes && it !in sizeKeys })
            assertEquals("stretch", control.props!!["alignSelf"])
            assertEquals("column", outer.props!!["flexDirection"])
            assertEquals("stretch", outer.props!!["alignItems"])
        }
        return outer
    }

    private fun assertEmptyLabelBinding(adapter: A2UIProtocolAdapter, created: List<A2UIMessage>, template: Boolean) {
        val labels = controls(created).map { control -> created.single {
            it.type == A2UIMessageType.CREATE_COMPONENT && it.viewName == "KRRichTextView" &&
                it.parentTag == control.parentTag && it.index == if (control.viewName == "KRCheckBoxView") 1 else 0
        } }
        assertTrue(labels.all { it.props!!["text"] == "" })
        for (value in listOf("Ready", "")) {
            val changes = adapter.updateDataModelValue(if (template) "/items/0/label" else "/label", value)
            assertFalse(changes.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
            for (label in labels) assertEquals(value, changes.single { it.tag == label.tag }.props!!["text"])
        }
    }

    @Test fun ordinaryWeightedWrappersResetExplicitDimensionsAndKeepEmptyLabelBindings() {
        val adapter = adapter()
        val created = create(adapter, false)
        val inputs = controls(created)
        assertEquals(2, inputs.size)
        val wrappers = inputs.map { assertOuter(created, it, adapter) }
        assertEmptyLabelBinding(adapter, created, false)
        val changed = update(adapter, false, true, 3)
        assertFalse(changed.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
        for (wrapper in wrappers) assertEquals(3, changed.single { it.tag == wrapper.tag }.props!!["flex"])
        val removed = update(adapter, false, false, null)
        assertFalse(removed.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
        for ((input, wrapper) in inputs.zip(wrappers)) {
            val props = removed.single { it.tag == wrapper.tag }.props!!
            val expected = if (input.viewName == "KRTextFieldView") outerKeys - sizeKeys else outerKeys
            assertTrue(A2UIPropertyPatch.resetKeys(props).containsAll(expected))
            val state = A2UIPropertyPatch.merge(A2UIPropertyPatch.merge(wrapper.props!!,
                changed.single { it.tag == wrapper.tag }.props!!), props)
            assertFalse(state.keys.any { it in outerKeys })
        }
        for (input in inputs) {
            val props = removed.single { it.tag == input.tag }.props!!
            assertFalse(props.containsKey("flex"))
            val state = A2UIPropertyPatch.merge(A2UIPropertyPatch.merge(input.props!!,
                changed.single { it.tag == input.tag }.props!!), props)
            assertEquals(if (input.viewName == "KRCheckBoxView") "center" else "stretch", state["alignSelf"])
            if (input.viewName == "KRTextFieldView") {
                assertEquals(adapter.theme.shape("text_field_min_height"), (state["minHeight"] as Number).toFloat())
                assertFalse(state.keys.any { it in sizeKeys && it != "minHeight" })
            } else {
                assertFalse(state.containsKey("minHeight"))
            }
        }
    }

    @Test fun templateWeightedWrappersMatchOrdinaryAndClearDimensionsOnRebuild() {
        val ordinary = adapter()
        val expected = create(ordinary, false)
        val adapter = adapter()
        val created = create(adapter, true)
        val inputs = controls(created)
        assertEquals(2, inputs.size)
        val wrappers = inputs.map { assertOuter(created, it, adapter) }
        for (input in inputs) {
            val baseline = controls(expected).single { it.viewName == input.viewName }
            val expectedOuter = expected.single { it.tag == baseline.parentTag }
            val outer = wrappers.single { it.tag == input.parentTag }
            assertEquals(expectedOuter.props!!.filterKeys { !it.startsWith("__") }, outer.props!!.filterKeys { !it.startsWith("__") })
        }
        assertEmptyLabelBinding(adapter, created, true)
        val rebuilt = update(adapter, true, false, null)
        assertTrue(rebuilt.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        for (input in controls(rebuilt)) {
            val outer = rebuilt.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == input.parentTag }
            assertFalse(outer.props!!.keys.any { it in outerKeys })
            assertFalse(input.props!!.containsKey("flex"))
            assertEquals(if (input.viewName == "KRCheckBoxView") "center" else "stretch", input.props!!["alignSelf"])
            if (input.viewName == "KRCheckBoxView") assertTrue((input.props!!["width"] as Number).toFloat() > 0f)
            if (input.viewName == "KRTextFieldView") {
                assertEquals(adapter.theme.shape("text_field_min_height"), (input.props!!["minHeight"] as Number).toFloat())
            }
        }
        assertEquals(2, controls(rebuilt).size)
    }

    @Test fun labeledTextFieldKeepsExplicitMinHeightOnTheInput() {
        val adapter = adapter()
        val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "wrapped", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("name")),
                mapOf("id" to "name", "component" to "TextField", "label" to "姓名", "value" to "",
                    "variant" to "shortText", "styles" to mapOf("margin" to 0, "minHeight" to 44)),
            ),
        )))
        val input = controls(created).single()
        val wrapper = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == input.parentTag }
        assertFalse("minHeight" in wrapper.props.orEmpty())
        assertEquals(44f, (input.props!!["minHeight"] as Number).toFloat())
        assertTrue("minHeight" in ((input.props!!["__explicitStyleKeys"] as? Collection<*>)?.filterIsInstance<String>().orEmpty()))
        val themed = adapter.setTheme("""{"shape":{"text_field_min_height":48}}""")
        val editorUpdate = themed.single { it.tag == input.tag }.props.orEmpty()
        assertEquals(44f, (editorUpdate["minHeight"] as Number).toFloat())
        assertFalse("margin" in editorUpdate)
        assertFalse(themed.any { it.tag == wrapper.tag && "minHeight" in it.props.orEmpty() })
        val reset = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "wrapped", "components" to listOf(
                mapOf("id" to "name", "component" to "TextField", "label" to "姓名", "value" to "", "variant" to "shortText"),
            ),
        )))
        assertEquals(48f, (reset.single { it.tag == input.tag }.props!!["minHeight"] as Number).toFloat())
    }

    @Test fun checkedButtonKeepsDimensionsOnTheButtonAcrossValidationThemeAndStyleUpdates() {
        val adapter = adapter()
        val definition = mapOf("id" to "submit", "component" to "Button", "child" to "label", "weight" to 2,
            "@checks" to listOf(mapOf("condition" to mapOf("@path" to "/valid"), "message" to "Invalid")),
            "action" to mapOf("event" to mapOf("name" to "submit")), "styles" to sizes)
        val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "wrapped", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to listOf(
                mapOf("id" to "root", "component" to "Row", "children" to listOf("submit")),
                definition,
                mapOf("id" to "label", "component" to "Text", "text" to "Submit"),
            ),
            "dataModel" to mapOf("valid" to false),
        )))
        val button = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("__disabled") == true }
        val wrapper = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == button.parentTag }
        val error = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Invalid" }
        assertEquals(wrapper.tag, error.parentTag)
        assertEquals(button.index + 1, error.index)
        assertEquals(2, wrapper.props?.get("flex"))
        for ((key, value) in sizes) {
            val isSize = key in sizeKeys
            assertEquals(value.toFloat(), ((if (isSize) button else wrapper).props?.get(key) as Number).toFloat(), key)
            assertFalse(key in (if (isSize) wrapper else button).props.orEmpty(), key)
        }

        val validated = adapter.updateDataModelValue("/valid", true)
        val cleared = validated.last { it.tag == error.tag }.props.orEmpty()
        assertEquals("", cleared["text"])
        assertEquals(0f, cleared["height"])
        val enabled = A2UIPropertyPatch.merge(button.props.orEmpty(), validated.last { it.tag == button.tag }.props.orEmpty())
        assertEquals(false, enabled["__disabled"])
        assertEquals(60f, (enabled["height"] as Number).toFloat())

        val themed = adapter.setTheme("""{"shape":{"button_corner_radius":12}}""")
        val buttonTheme = themed.single { it.tag == button.tag }.props.orEmpty()
        assertEquals(60f, (buttonTheme["height"] as Number).toFloat())
        assertFalse("marginLeft" in buttonTheme)
        assertFalse(themed.any { it.tag == wrapper.tag && it.props.orEmpty().keys.any { key -> key in sizeKeys } })

        val reset = adapter.convertMessage(mapOf("version" to "1.0", "updateComponents" to mapOf(
            "surfaceId" to "wrapped", "components" to listOf(definition - "styles"),
        )))
        assertFalse(reset.any { it.type in setOf(A2UIMessageType.CREATE_COMPONENT, A2UIMessageType.REMOVE_COMPONENT) })
        val resetButton = reset.single { it.tag == button.tag }.props.orEmpty()
        assertTrue(A2UIPropertyPatch.resetKeys(resetButton).containsAll(sizeKeys))
    }

    @Test fun onlyCheckboxInnerAlignmentChangesAndOuterConstraintsStayIntact() {
        val props = mapOf("width" to 16f, "height" to 16f, "minHeight" to 44f,
            "margin" to 0f, "alignSelf" to "flex-end", "flex" to 2,
            "__a2uiWeight" to 2, "__explicitStyleKeys" to listOf("minHeight", "margin"))
        val outer = wrappedControlOuterProperties("CheckBox", props)
        val inner = wrappedControlInnerProperties("CheckBox", props)
        assertEquals("flex-end", outer["alignSelf"])
        assertEquals("center", outer["alignItems"])
        assertEquals(44f, outer["minHeight"])
        assertEquals(0f, outer["margin"])
        assertEquals(2, outer["flex"])
        assertEquals(2, outer["__a2uiWeight"])
        assertEquals("center", inner["alignSelf"])
        assertEquals(16f, inner["width"])
        assertEquals(16f, inner["height"])
        assertFalse(inner.containsKey("minHeight"))
        assertFalse(inner.containsKey("flex"))
        for (type in listOf("TextField", "DateTimeInput", "Slider", "AudioPlayer", "Button")) {
            val editor = wrappedControlInnerProperties(type, props)
            assertEquals("stretch", editor["alignSelf"], type)
            val controlOuter = wrappedControlOuterProperties(type, props)
            assertEquals("column", controlOuter["flexDirection"], type)
            assertEquals("stretch", controlOuter["alignItems"], type)
            val keepsInnerSize = type in setOf("TextField", "Button", "DateTimeInput", "Slider", "AudioPlayer")
            assertEquals(44f, (if (keepsInnerSize) editor else controlOuter)["minHeight"], type)
            assertFalse("minHeight" in if (keepsInnerSize) controlOuter else editor, type)
        }
    }

    @Test fun sizedCheckboxRowsKeepTheNativeSquareWithOrWithoutALabelAndAfterThemeRefresh() {
        for (label in listOf("Checked", null)) {
            val adapter = adapter()
            val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
                "surfaceId" to "wrapped", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
                "components" to listOf(
                    mapOf("id" to "root", "component" to "Column", "children" to listOf("check")),
                    mapOf("id" to "check", "component" to "CheckBox", "label" to label, "value" to false,
                        "styles" to mapOf("width" to 160, "height" to 44, "minHeight" to 40)),
                ),
            )))
            val input = controls(created).single()
            val row = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == input.parentTag }
            assertEquals(160f, (row.props!!["width"] as Number).toFloat())
            assertEquals(44f, (row.props!!["height"] as Number).toFloat())
            assertEquals(40f, (row.props!!["minHeight"] as Number).toFloat())
            assertEquals(adapter.theme.shape("check_box_size"), input.props!!["width"])
            assertEquals(input.props!!["width"], input.props!!["height"])
            assertFalse("minHeight" in input.props.orEmpty())
            assertEquals(label != null, "marginRight" in input.props.orEmpty())

            val updates = adapter.setTheme("""{"shape":{"check_box_size":20}}""")
            val square = updates.single { it.tag == input.tag }.props.orEmpty()
            assertEquals(20f, square["width"])
            assertEquals(20f, square["height"])
            assertFalse("minHeight" in square)
            assertFalse(updates.any { it.tag == row.tag && "height" in it.props.orEmpty() })
        }
    }

    @Test fun directTemplateCheckboxRemovalTargetsItsOuterRoot() {
        val adapter = adapter()
        val created = adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "wrapped", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to listOf(
                mapOf("id" to "root", "component" to "List",
                    "children" to mapOf("componentId" to "check", "path" to "/items")),
                mapOf("id" to "check", "component" to "CheckBox", "label" to mapOf("@path" to "label"),
                    "value" to mapOf("@path" to "checked"), "styles" to sizes),
            ),
            "dataModel" to mapOf("items" to listOf(mapOf("label" to "", "checked" to false))),
        )))
        val input = controls(created).single()
        val wrapper = created.single { it.type == A2UIMessageType.CREATE_COMPONENT && it.tag == input.parentTag }
        assertFalse(wrapper.props!!.containsKey("__a2uiWeight"))
        val removed = adapter.updateDataModelValue("/items", emptyList<Any?>())
        assertTrue(removed.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == wrapper.tag })
        assertFalse(removed.any { it.type == A2UIMessageType.REMOVE_COMPONENT && it.tag == input.tag })
    }
}
