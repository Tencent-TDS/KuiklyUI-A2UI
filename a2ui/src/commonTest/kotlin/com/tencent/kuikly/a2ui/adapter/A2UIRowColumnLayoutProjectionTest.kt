package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.components.A2UIStyleNormalization
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIRowColumnLayoutProjectionTest {
    private fun render(template: Boolean, styles: Map<String, Any?> = emptyMap(), weight: Int? = null): List<A2UIMessage> {
        val timeCell = linkedMapOf<String, Any?>(
            "id" to "time_cell", "component" to "Column", "children" to listOf("time"),
            "styles" to styles, "weight" to weight,
        )
        val row = mapOf("id" to if (template) "agenda_row" else "root", "component" to "Row",
            "align" to "center", "children" to listOf("time_cell", "item"))
        val components = listOfNotNull(
            if (template) mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "agenda_row", "path" to "/items")) else null,
            row, timeCell,
            mapOf("id" to "time", "component" to "Text", "text" to if (template) mapOf("@path" to "time") else "09:30"),
            mapOf("id" to "item", "component" to "Column", "children" to listOf("event"), "weight" to 1,
                "styles" to mapOf("minWidth" to 0, "paddingLeft" to 12)),
            mapOf("id" to "event", "component" to "Text", "text" to "项目晨会"),
        )
        val adapter = A2UIProtocolAdapter().apply {
            strictV10 = true
            onProtocolError = { error("Unexpected layout error: $it") }
        }
        return adapter.convertMessage(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "agenda", "catalogId" to "kuikly_a2ui_catalog_v1_0.json", "components" to components,
            "dataModel" to mapOf("items" to listOf(mapOf("time" to "09:30"))),
        ))).filter { it.type == A2UIMessageType.CREATE_COMPONENT }
    }

    private fun cell(messages: List<A2UIMessage>, text: String): A2UIMessage {
        val leaf = messages.single { it.props?.get("text") == text }
        return messages.single { it.tag == leaf.parentTag }
    }

    @Test
    fun ordinaryAndTemplateColumnsDoNotGrowWithoutExplicitWeight() {
        for (template in listOf(false, true)) {
            val messages = render(template)
            assertFalse("flex" in cell(messages, "09:30").props.orEmpty())
            assertEquals(1, cell(messages, "项目晨会").props?.get("flex"))
        }
    }

    @Test
    fun fixedTimeSlotKeepsWidthWithoutImplicitGrowth() {
        for (template in listOf(false, true)) {
            val props = cell(render(template, mapOf("width" to 58, "flexShrink" to 0)), "09:30").props.orEmpty()
            assertEquals(58, props["width"])
            assertFalse("flexShrink" in props)
            assertFalse("flex" in props)
        }
    }

    @Test
    fun illegalGrowthStylesCannotOverrideTopLevelWeight() {
        for (template in listOf(false, true)) {
            for (styles in listOf(
                mapOf("flex" to 0),
                mapOf("flexGrow" to 0),
                mapOf("flex" to 2, "flexGrow" to 4),
                mapOf("flexGrow" to 4, "flex" to 2, "flexShrink" to 0, "flexBasis" to 58),
            )) {
                for (weight in listOf(null, 0, 3)) {
                    val props = cell(render(template, styles, weight), "09:30").props.orEmpty()
                    if (weight == null) assertFalse("flex" in props) else assertEquals(weight, props["flex"])
                    for (key in listOf("flexGrow", "flexShrink", "flexBasis")) assertFalse(key in props)
                }
            }
        }
    }

    @Test
    fun shorthandOverridesDefaultsAndExplicitSidesWinRegardlessOfOrder() {
        for (template in listOf(false, true)) {
            for (styles in listOf(
                linkedMapOf("paddingLeft" to 0, "padding" to 8, "marginRight" to 0, "margin" to 3),
                linkedMapOf("margin" to 3, "marginRight" to 0, "padding" to 8, "paddingLeft" to 0),
            )) {
                val props = cell(render(template, styles), "09:30").props.orEmpty()
                assertEquals(0, props["paddingLeft"])
                assertEquals(8, props["paddingRight"])
                assertEquals(8, props["paddingTop"])
                assertEquals(0, props["marginRight"])
                assertEquals(3, props["marginLeft"])
                assertTrue(props.keys.indexOf("padding") < props.keys.indexOf("paddingLeft"))
            }
        }
    }

    @Test
    fun illegalCrossAxisAlignmentCannotOverrideParentCorrection() {
        for (template in listOf(false, true)) {
            val baseline = cell(render(template, mapOf("height" to 32)), "09:30").props.orEmpty()
            val props = cell(render(template, mapOf("height" to 32, "alignSelf" to "stretch")), "09:30").props.orEmpty()
            assertEquals(baseline["alignSelf"], props["alignSelf"])
            assertEquals(32, props["height"])
        }
    }

    @Test
    fun explicitTextConstraintsRemoveInheritedPostLayoutHintWithoutChangingInternalGrowth() {
        val props = mutableMapOf<String, Any?>("__textAlignPostLayout" to "center", "flex" to 2)
        A2UIStyleNormalization.apply(props, mapOf("width" to 58))
        assertFalse("__textAlignPostLayout" in props)
        assertEquals(2, props["flex"])
    }

    @Test
    fun linearDefaultsAreNoWrapWithoutInventedWeight() {
        listOf("Row", "Column").forEach { component ->
            val props = mutableMapOf<String, Any?>()
            applyLinearLayoutDefaults(component, props)
            assertEquals("nowrap", props["flexWrap"])
            assertEquals("stretch", props["alignItems"])
            assertEquals("flex-start", props["justifyContent"])
            assertEquals(true, props["__a2uiLinear"])
            assertFalse("flex" in props)
        }
    }

    @Test
    fun weightsKeepZeroAndDoNotApplyThroughNonLinearWrappers() {
        listOf("Row", "Column").forEach { parent ->
            val props = mutableMapOf<String, Any?>()
            applyProjectedWeight(0, parent, props)
            assertEquals(0, props["flex"])
            assertEquals(0, props["__a2uiWeight"])
        }
        listOf(null, "Card", "List", "Button").forEach { parent ->
            val props = mutableMapOf<String, Any?>()
            applyProjectedWeight(2, parent, props)
            assertFalse("flex" in props)
        }
        val invalid = mutableMapOf<String, Any?>()
        applyProjectedWeight(-1, "Row", invalid)
        assertEquals(-1, invalid["__a2uiInvalidWeight"])
        assertFalse("flex" in invalid)
    }

    @Test
    fun explicitCrossSizeAndParentAlignmentWinOverComponentStretchDefaults() {
        val explicit = mutableMapOf<String, Any?>("height" to 24, "alignSelf" to "stretch")
        applyParentAlignment("Column", mapOf("component" to "Row"), explicit)
        assertEquals("auto", explicit["alignSelf"])
        val start = mutableMapOf<String, Any?>("alignSelf" to "stretch")
        applyParentAlignment("Column", mapOf("component" to "Row", "align" to "start"), start)
        assertEquals("auto", start["alignSelf"])
        val inherited = mutableMapOf<String, Any?>("alignSelf" to "stretch")
        applyParentAlignment("Column", mapOf("component" to "Row"), inherited)
        assertEquals("stretch", inherited["alignSelf"])
    }
}
