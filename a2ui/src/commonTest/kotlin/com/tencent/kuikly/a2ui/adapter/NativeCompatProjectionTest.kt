package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeCompatProjectionTest {
    private class Fixture {
        val catalogs = A2UICapabilityRegistry.bundled()
        val model = A2UISurfaceModel().also {
            it.surfaceId = "native-compat"
            it.catalogId = OFFICIAL_BASIC_CATALOG_ID
        }
        val decoder = A2UIProtocolDecoder { model.surfaceId }
        val values = A2UIValueEngine(decoder, catalogs)
        val reactive = A2UIReactiveEngine()
        val state = A2UIInteractionState()
        val projection = A2UIComponentProjection(model, decoder, values, reactive, state, catalogs)
        val controller = A2UIInteractionController(model, decoder, values, projection, state) { 0L }

        fun components(vararg definitions: Map<String, Any?>): List<A2UIMessage> =
            projection.commitBatch(A2UIProjectionBatch(projection.handleUpdateComponents(mapOf(
                "surfaceId" to model.surfaceId, "components" to definitions.toList(),
            ))))

        fun data(path: String, value: Any?): List<A2UIMessage> =
            projection.commitBatch(A2UIProjectionBatch(projection.handleUpdateDataModel(mapOf(
                "surfaceId" to model.surfaceId, "path" to path, "value" to value,
            ))))

        fun node(tag: Int): A2UIMessage = projection.materialization.snapshot().single { it.tag == tag }
        fun node(id: String): A2UIMessage = node(projection.idToTag.getValue(id))
    }

    private fun column(id: String, vararg children: String) =
        mapOf("id" to id, "component" to "Column", "children" to children.toList())
    private fun text(id: String, value: Any?) = mapOf("id" to id, "component" to "Text", "text" to value)
    private fun option(value: String, label: Any?) = mapOf("value" to value, "label" to label)
    private fun picker(value: Any?, label: Any? = "Choose") = mapOf(
        "id" to "picker", "component" to "ChoicePicker", "value" to value, "label" to label,
        "options" to listOf(option("a", "Alpha"), option("b", mapOf("@path" to "/optionLabel"))),
    )

    private fun assertPanel(f: Fixture, tag: Int, selected: Boolean) {
        val props = f.node(tag).props.orEmpty()
        val height = props["height"] as Float
        if (selected) assertTrue(height.isNaN()) else assertEquals(0f, height)
        assertEquals(0, props["flex"])
        assertEquals(selected, props["visibility"])
        assertEquals(if (selected) 1f else 0f, props["opacity"])
        assertEquals(if (selected) 1 else 0, props["touchEnable"])
        assertEquals(!selected, props["__accessibilityHidden"])
        assertEquals(!selected, props["a2uiHidden"])
    }

    private fun assertCheckboxSelection(f: Fixture, selected: String?) {
        val tags = f.projection.choicePickerChipTags.getValue("picker")
        val values = f.projection.choicePickerChipValues.getValue("picker")
        tags.forEachIndexed { index, tag ->
            assertEquals(f.projection.getCheckboxIcon(values[index] == selected, "mutuallyExclusive"),
                f.node(tag + 1).props?.get("text"))
        }
    }

    @Test
    fun tabChildTreeChangesKeepSelectedPanelAndRestoreHiddenPanelProperties() {
        val f = Fixture()
        f.components(column("root", "tabs"), mapOf(
            "id" to "tabs", "component" to "Tabs", "tabs" to listOf(
                mapOf("title" to "First", "child" to "first"),
                mapOf("title" to "Second", "child" to "second"),
            ),
        ), column("first", "old"), column("second", "input"), text("old", "Before"), mapOf(
            "id" to "input", "component" to "TextField", "value" to mapOf("@path" to "/name"),
        ))
        assertTrue(f.controller.switchTab("tabs", 1).isNotEmpty())
        val panels = f.projection.tabsContentWrapperTags.getValue("tabs").toList()
        val headers = f.projection.tabsHeaderTags.getValue("tabs").toList()
        val inputTag = f.projection.idToTag.getValue("input")
        val changed = f.components(column("first", "new"), text("new", "After"))
        assertTrue(changed.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertTrue(changed.any { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "After" })
        assertFalse(f.projection.isMaterialized("old"))
        assertEquals(1, f.state.selectedTab("tabs"))
        assertEquals(panels, f.projection.tabsContentWrapperTags["tabs"])
        assertEquals(headers, f.projection.tabsHeaderTags["tabs"])
        assertEquals(inputTag, f.projection.idToTag["input"])
        assertEquals(panels[0], f.node("first").parentTag)
        assertEquals(f.node("first").tag, f.node("new").parentTag)
        assertPanel(f, panels[0], false)
        assertPanel(f, panels[1], true)
        assertTrue(f.controller.switchTab("tabs", 0).isNotEmpty())
        assertPanel(f, panels[0], true)
        assertPanel(f, panels[1], false)
        assertTrue(f.controller.switchTab("tabs", 1).isNotEmpty())
        assertPanel(f, panels[0], false)
        assertPanel(f, panels[1], true)
    }

    @Test
    fun omittedChoiceStyleUsesCheckboxAndExplicitChipsCanReturnToDefault() {
        val f = Fixture()
        f.data("/optionLabel", "Beta")
        val definition = picker(listOf("a"))
        f.components(column("root", "picker"), definition)
        assertEquals("checkbox", f.projection.choicePickerDisplayStyles["picker"])
        assertCheckboxSelection(f, "a")
        val original = f.projection.choicePickerChipTags.getValue("picker").toList()
        f.components(definition + mapOf("displayStyle" to "chips"))
        assertEquals("chips", f.projection.choicePickerDisplayStyles["picker"])
        assertTrue(original.all { f.controller.getChoicePickerIdForChipTag(it) == null })
        val chips = f.projection.choicePickerChipTags.getValue("picker")
        assertEquals(listOf("Alpha", "Beta"), chips.map { f.node(it + 1).props?.get("text") })
        f.components(definition)
        assertEquals("checkbox", f.projection.choicePickerDisplayStyles["picker"])
        assertTrue(chips.all { f.controller.getChoicePickerIdForChipTag(it) == null })
        assertCheckboxSelection(f, "a")
    }

    @Test
    fun literalChoiceSelectionSurvivesBoundLabelRefreshWithoutInventingBinding() {
        val f = Fixture()
        f.data("/label", "Before")
        f.data("/optionLabel", "Beta")
        f.components(column("root", "picker"), picker(listOf("a"), mapOf("@path" to "/label")))
        assertNull(f.controller.getChoicePickerBindingPath("picker"))
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isNotEmpty())
        assertEquals(listOf("b"), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, "b")
        val refreshed = f.data("/label", "After")
        assertTrue(refreshed.any { it.props?.get("text") == "After" })
        assertNull(f.controller.getChoicePickerBindingPath("picker"))
        assertEquals(listOf("b"), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, "b")
    }

    @Test
    fun literalChoiceSelectionSurvivesOptionLabelRefreshAndStillTogglesOff() {
        val f = Fixture()
        f.data("/optionLabel", "Beta")
        f.components(column("root", "picker"), picker(listOf("a")))
        f.controller.updateChoicePickerSelection("picker", "b")
        assertCheckboxSelection(f, "b")
        val oldChips = f.projection.choicePickerChipTags.getValue("picker").toList()
        f.data("/optionLabel", "Renamed Beta")
        assertEquals(listOf("Alpha", "Renamed Beta"), f.projection.choicePickerChipLabels["picker"])
        assertTrue(oldChips.all { f.controller.getChoicePickerIdForChipTag(it) == null })
        assertEquals(listOf("b"), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, "b")
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isNotEmpty())
        assertEquals(emptyList<String>(), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, null)
    }

    @Test
    fun literalChoiceSelectionSurvivesOptionsDefinitionRefreshWithUnchangedValue() {
        val f = Fixture()
        f.data("/optionLabel", "Beta")
        val definition = picker(listOf("a"))
        f.components(column("root", "picker"), definition)
        f.controller.updateChoicePickerSelection("picker", "b")
        assertCheckboxSelection(f, "b")
        val oldChips = f.projection.choicePickerChipTags.getValue("picker").toList()
        val refreshed = f.components(definition + mapOf(
            "label" to "New label",
            "options" to listOf(option("b", "New Beta"), option("c", "Gamma"), option("a", "New Alpha")),
        ))
        assertTrue(refreshed.any { it.props?.get("text") == "New label" })
        assertEquals(listOf("b", "c", "a"), f.projection.choicePickerChipValues["picker"])
        assertEquals(listOf("New Beta", "Gamma", "New Alpha"), f.projection.choicePickerChipLabels["picker"])
        assertTrue(oldChips.all { f.controller.getChoicePickerIdForChipTag(it) == null })
        assertNull(f.controller.getChoicePickerBindingPath("picker"))
        assertEquals(listOf("b"), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, "b")
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isNotEmpty())
        assertEquals(emptyList<String>(), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, null)
    }

    @Test
    fun emptyLocalChoiceSelectionDoesNotFallBackToLiteralOnLabelRefresh() {
        val f = Fixture()
        f.data("/label", "Before")
        f.data("/optionLabel", "Beta")
        f.components(column("root", "picker"), picker(listOf("a"), mapOf("@path" to "/label")))
        assertTrue(f.controller.updateChoicePickerSelection("picker", "a").isNotEmpty())
        assertEquals(emptyList<String>(), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, null)
        f.data("/label", "After")
        assertEquals(emptyList<String>(), f.model.read("__cp_internal_picker"))
        assertCheckboxSelection(f, null)
    }

    @Test
    fun changedLiteralChoiceValueOverridesLocalSelectionAndBecomesToggleBaseline() {
        val f = Fixture()
        f.data("/optionLabel", "Beta")
        val definition = picker(listOf("a")) + mapOf(
            "options" to listOf(option("a", "Alpha"), option("b", "Beta"), option("c", "Gamma")),
        )
        f.components(column("root", "picker"), definition)
        assertCheckboxSelection(f, "a")
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isNotEmpty())
        assertCheckboxSelection(f, "b")
        f.components(definition + mapOf("value" to listOf("c")))
        assertNull(f.controller.getChoicePickerBindingPath("picker"))
        assertCheckboxSelection(f, "c")
        assertTrue(f.controller.updateChoicePickerSelection("picker", "c").isNotEmpty())
        assertCheckboxSelection(f, null)
        f.components(definition + mapOf("value" to listOf("c"), "label" to "Updated label"))
        assertCheckboxSelection(f, null)
        assertTrue(f.controller.updateChoicePickerSelection("picker", "c").isNotEmpty())
        assertCheckboxSelection(f, "c")
    }

    @Test
    fun removedAndRecreatedLiteralChoiceDoesNotInheritPreviousLocalSelection() {
        val f = Fixture()
        f.data("/optionLabel", "Beta")
        val definition = picker(listOf("a"))
        f.components(column("root", "picker"), definition)
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isNotEmpty())
        assertCheckboxSelection(f, "b")
        val oldChips = f.projection.choicePickerChipTags.getValue("picker").toList()
        val removed = f.components(column("root"))
        assertTrue(removed.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertFalse(f.projection.isMaterialized("picker"))
        assertTrue(oldChips.all { f.controller.getChoicePickerIdForChipTag(it) == null })
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isEmpty())
        f.components(column("root", "picker"), definition)
        assertCheckboxSelection(f, "a")
        assertTrue(f.controller.updateChoicePickerSelection("picker", "a").isNotEmpty())
        assertCheckboxSelection(f, null)
        assertTrue(f.controller.updateChoicePickerSelection("picker", "b").isNotEmpty())
        assertCheckboxSelection(f, "b")
    }

    @Test
    fun boundChoiceSelectionStillFollowsAuthoritativeDataAfterLabelRefresh() {
        val f = Fixture()
        f.data("/selected", listOf("a"))
        f.data("/optionLabel", "Beta")
        f.components(column("root", "picker"), picker(mapOf("@path" to "/selected")))
        f.controller.updateChoicePickerSelection("picker", "b")
        assertEquals(listOf("b"), f.model.read("/selected"))
        assertNull(f.model.read("__cp_internal_picker"))
        f.data("/optionLabel", "Renamed Beta")
        assertCheckboxSelection(f, "b")
        f.data("/selected", listOf("a"))
        assertCheckboxSelection(f, "a")
    }

    @Test
    fun editedTemplateInputSurvivesUnrelatedDataAndComponentUpdatesWithoutRemount() {
        val f = Fixture()
        f.data("/items", listOf(mapOf("name" to "Before")))
        f.components(mapOf(
            "id" to "root", "component" to "List",
            "children" to mapOf("componentId" to "input", "path" to "/items"),
        ), mapOf("id" to "input", "component" to "TextField", "value" to mapOf("@path" to "name")))
        val instance = "input__0"
        val inputTag = f.projection.idToTag.getValue(instance)
        assertEquals("items/0/name", f.node(instance).props?.get("__textFieldBindingPath"))
        val edited = f.controller.updateDataModelValue("/items/0/name", "Edited")
        assertFalse(edited.any { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertEquals("Edited", f.model.read("/items/0/name"))
        assertEquals("Edited", f.node(instance).props?.get("text"))
        val binding = f.projection.childListBindings.getValue("root")
        assertEquals(mapOf("name" to "Edited"), binding.lastItemSnapshots[0])
        val unrelated = f.data("/unrelated", "No effect") + f.components(text("unattached", "No effect"))
        assertFalse(unrelated.any { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertEquals(inputTag, f.projection.idToTag[instance])
        assertEquals("Edited", f.node(instance).props?.get("text"))
        assertEquals("items/0/name", f.node(instance).props?.get("__textFieldBindingPath"))
        assertTrue(f.projection.templateIndexStack.isEmpty())
    }

    @Test
    fun templateDefinitionRefreshUsesEditedDataThenUnrelatedUpdatesKeepNewSnapshot() {
        val f = Fixture()
        f.data("/items", listOf(mapOf("name" to "Before")))
        val definition = mapOf("id" to "input", "component" to "TextField", "value" to mapOf("@path" to "name"))
        f.components(mapOf(
            "id" to "root", "component" to "List",
            "children" to mapOf("componentId" to "input", "path" to "/items"),
        ), definition)
        f.controller.updateDataModelValue("/items/0/name", "Edited")
        val refreshed = f.components(definition + mapOf("placeholder" to "New placeholder"))
        assertTrue(refreshed.any { it.type == A2UIMessageType.CREATE_COMPONENT && it.props?.get("text") == "Edited" })
        val instance = "input__0"
        val tag = f.projection.idToTag.getValue(instance)
        assertEquals("New placeholder", f.node(instance).props?.get("placeholder"))
        val unrelated = f.data("/unrelated", 1)
        assertFalse(unrelated.any { it.type == A2UIMessageType.CREATE_COMPONENT || it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertEquals(tag, f.projection.idToTag[instance])
        assertEquals("Edited", f.node(instance).props?.get("text"))
        assertEquals(mapOf("name" to "Edited"), f.projection.childListBindings.getValue("root").lastItemSnapshots[0])
    }
}
