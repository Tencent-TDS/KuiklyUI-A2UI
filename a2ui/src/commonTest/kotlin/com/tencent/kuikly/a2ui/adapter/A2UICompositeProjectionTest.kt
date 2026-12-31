package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.dsl.supportsA2UIWebHostProperties
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UICompositeProjectionTest {
    private class Fixture(val catalogs: A2UICapabilityRegistry = A2UICapabilityRegistry.bundled(), catalogId: String = OFFICIAL_BASIC_CATALOG_ID) {
        val model = A2UISurfaceModel().also { it.surfaceId = "composites"; it.catalogId = catalogId }
        val decoder = A2UIProtocolDecoder { model.surfaceId }
        val values = A2UIValueEngine(decoder, catalogs)
        val reactive = A2UIReactiveEngine()
        val state = A2UIInteractionState()
        val projection = A2UIComponentProjection(model, decoder, values, reactive, state, catalogs)
        val controller = A2UIInteractionController(model, decoder, values, projection, state) { 0L }
        fun components(vararg definitions: Map<String, Any?>): List<A2UIMessage> = projection.commitBatch(A2UIProjectionBatch(
            projection.handleUpdateComponents(mapOf("surfaceId" to model.surfaceId, "components" to definitions.toList()))))
        fun data(path: String, value: Any?): List<A2UIMessage> = projection.commitBatch(A2UIProjectionBatch(
            projection.handleUpdateDataModel(mapOf("surfaceId" to model.surfaceId, "path" to path, "value" to value))))
        fun node(id: String): A2UIMessage = projection.materialization.snapshot().single { it.tag == projection.idToTag[id] }
    }
    private fun column(vararg children: String) = mapOf("id" to "root", "component" to "Column", "children" to children.toList())
    private fun text(id: String, value: Any?) = mapOf("id" to id, "component" to "Text", "text" to value)
    private fun tab(title: Any?, child: String) = mapOf("title" to title, "child" to child)
    private fun tabs(vararg entries: Map<String, Any?>) = mapOf("id" to "tabs", "component" to "Tabs", "tabs" to entries.toList())
    private fun option(value: String, label: Any?) = mapOf("value" to value, "label" to label)
    private fun picker(value: Any?, options: List<Map<String, Any?>>, label: Any? = null) = mapOf(
        "id" to "picker", "component" to "ChoicePicker", "value" to value, "options" to options, "label" to label,
    )
    private fun creates(messages: List<A2UIMessage>) = messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT }

    @Test
    fun oldTabsIdRebuildsReorderedAddedAndRemovedPanelsAndClampsSelection() {
        val f = Fixture()
        f.components(column("tabs"), tabs(tab("A", "a"), tab("B", "b")), text("a", "Body A"), text("b", "Body B"))
        val oldHeaders = f.projection.tabsHeaderTags.getValue("tabs")
        assertTrue(f.controller.switchTab("tabs", 1).isNotEmpty())
        val reordered = f.components(tabs(tab("B2", "b"), tab("C", "c"), tab("A2", "a")), text("c", "Body C"))
        assertEquals(listOf("b", "c", "a"), f.projection.tabsDefinitions.getValue("tabs").map { it.childId })
        assertEquals(3, f.projection.tabsHeaderTags.getValue("tabs").size)
        assertEquals(1, f.state.selectedTab("tabs"))
        assertTrue(creates(reordered).any { it.props?.get("text") == "B2" })
        assertTrue(oldHeaders.all { f.projection.getTabsIdForHeaderTag(it) == null })
        f.components(tabs(tab("Only", "a")))
        assertEquals(0, f.state.selectedTab("tabs"))
        assertEquals(1, f.projection.tabsContentWrapperTags.getValue("tabs").size)
        val panel = f.projection.tabsContentWrapperTags.getValue("tabs").single()
        assertEquals(panel, f.node("a").parentTag)
        assertFalse(f.projection.isMaterialized("b"))
        assertFalse(f.projection.isMaterialized("c"))
    }

    @Test
    fun tabsTitleBindingsRefreshInPlaceAndHiddenPanelsAreNotInteractive() {
        val f = Fixture()
        f.data("/title", "Before")
        f.components(column("tabs"), tabs(tab(mapOf("@path" to "/title"), "a"), tab("B", "b")), text("a", "A"), text("b", "B"))
        val headers = f.projection.tabsHeaderTags.getValue("tabs").toList()
        val refreshed = f.data("/title", "After")
        assertTrue(creates(refreshed).isEmpty())
        assertTrue(refreshed.any { it.tag == headers[0] + 1 && it.props?.get("text") == "After" })
        val updates = f.controller.switchTab("tabs", 1)
        val panels = f.projection.tabsContentWrapperTags.getValue("tabs")
        val hidden = updates.single { it.tag == panels[0] }.props.orEmpty()
        val shown = updates.single { it.tag == panels[1] }.props.orEmpty()
        assertEquals(0f, hidden["height"])
        assertEquals(false, hidden["visibility"])
        assertEquals(0, hidden["touchEnable"])
        assertEquals(true, hidden["__accessibilityHidden"])
        assertTrue((shown["height"] as Float).isNaN())
        assertEquals(0, shown["flex"])
        assertEquals(true, shown["visibility"])
        assertEquals(false, shown["__accessibilityHidden"])
        assertEquals(1f, shown["opacity"])
        assertEquals(0f, hidden["opacity"])
        assertEquals(false, shown["a2uiHidden"])
        assertEquals(true, hidden["a2uiHidden"])
    }

    @Test
    fun oldPickerIdUpdatesDynamicLabelsOptionsAndDefaultCheckboxSelection() {
        val f = Fixture()
        f.data("/", mapOf("label" to "Pick", "name" to "Alpha", "selected" to listOf("a")))
        f.components(column("picker"), picker(mapOf("@path" to "/selected"), listOf(
            option("a", mapOf("@path" to "/name")), option("b", "Beta")), mapOf("@path" to "/label")))
        assertEquals("checkbox", f.projection.choicePickerDisplayStyles["picker"])
        assertEquals(listOf("Alpha", "Beta"), f.projection.choicePickerChipLabels["picker"])
        val oldChips = f.projection.choicePickerChipTags.getValue("picker").toList()
        val renamed = f.data("/name", "Renamed")
        assertTrue(creates(renamed).any { it.props?.get("text") == "Renamed" })
        assertTrue(oldChips.all { f.projection.getChoicePickerIdForChipTag(it) == null })
        val updated = f.components(picker(listOf("c"), listOf(option("c", "Gamma")), "New label"))
        assertEquals(listOf("c"), f.projection.choicePickerChipValues["picker"])
        assertEquals(listOf("Gamma"), f.projection.choicePickerChipLabels["picker"])
        assertTrue(creates(updated).any { it.props?.get("text") == "New label" })
        val chip = f.projection.choicePickerChipTags.getValue("picker").single()
        assertTrue(creates(updated).any { it.tag == chip + 1 && it.props?.get("text") == f.projection.getCheckboxIcon(true, "mutuallyExclusive") })
        assertTrue(f.controller.updateChoicePickerSelection("picker", "c").isNotEmpty())
        assertEquals(emptyList<String>(), f.model.read("__cp_internal_picker"))
        assertTrue(f.controller.updateChoicePickerSelection("picker", "missing").isEmpty())
    }

    @Test
    fun emptyBoundPickerLabelMaterializesBeforeDataAndFilterSurvivesRefresh() {
        val f = Fixture()
        val definition = picker(emptyList<String>(), listOf(option("a", mapOf("@path" to "/name")), option("b", "Beta")), mapOf("@path" to "/label")) + mapOf("filterable" to true)
        f.components(column("picker"), definition)
        assertTrue(f.projection.idToFieldLabelTag.containsKey("picker"))
        f.controller.filterChoicePickerOptions("picker", "Alpha")
        val changed = f.data("/", mapOf("name" to "Alpha", "label" to "Choose"))
        assertTrue(creates(changed).any { it.props?.get("text") == "Choose" })
        assertTrue(creates(changed).any { it.viewName == "KRTextFieldView" && it.props?.get("text") == "Alpha" })
        val beta = f.projection.choicePickerChipTags.getValue("picker")[1]
        val hidden = changed.last { it.tag == beta }.props.orEmpty()
        assertEquals(false, hidden["visibility"])
        assertEquals(0, hidden["touchEnable"])
    }

    @Test fun pickerSizesOnlyOptionsAndRestoresTheirDimensionsAfterFiltering() {
        val sizes = mapOf("width" to 160, "height" to 54, "minWidth" to 130, "maxWidth" to 180,
            "minHeight" to 52, "maxHeight" to 60)
        val keys = A2UIComponentSpecs.sizeStyleKeys
        for (display in listOf("checkbox", "chips")) for (withAccessories in listOf(false, true)) {
            val f = Fixture()
            val definition = picker(listOf("a"), listOf(option("a", "Alpha"), option("b", "Beta")),
                if (withAccessories) "Choose" else null) + mapOf(
                "displayStyle" to display, "filterable" to withAccessories, "styles" to sizes,
            )
            f.components(column("picker"), definition)
            val p = f.projection
            fun assertOptionsHaveSizes() {
                for (tag in p.choicePickerChipTags.getValue("picker")) {
                    val props = p.materialization.propertiesOf(tag)
                    for ((key, size) in sizes) assertEquals(size.toFloat(), (props[key] as Number).toFloat(), "$display $key")
                }
            }
            assertOptionsHaveSizes()
            val outer = p.idToTag.getValue("picker")
            val group = p.materialization.parentOf(p.choicePickerChipTags.getValue("picker").first())!!
            for (tag in listOf(outer, group) + listOfNotNull(p.idToFieldLabelTag["picker"])) {
                assertTrue(p.materialization.propertiesOf(tag).keys.none { it in keys })
            }
            val themeOuter = p.refreshTheme().single { it.tag == outer }.props.orEmpty()
            assertTrue(themeOuter.keys.none { it in keys })
            if (withAccessories) {
                val search = p.materialization.propertiesOf(p.choicePickerFilterInputTag.getValue("picker"))
                assertFalse("width" in search)
                assertFalse((search["height"] as? Number)?.toFloat() == 54f)
                f.controller.filterChoicePickerOptions("picker", "Alpha")
                val beta = p.choicePickerChipTags.getValue("picker")[1]
                val hidden = p.materialization.propertiesOf(beta)
                assertEquals(0f, hidden["height"])
                assertEquals(0f, hidden["minHeight"])
                f.controller.filterChoicePickerOptions("picker", "")
                assertOptionsHaveSizes()
                f.components(definition - "styles")
                f.controller.filterChoicePickerOptions("picker", "Alpha")
                f.controller.filterChoicePickerOptions("picker", "")
                val newBeta = p.materialization.propertiesOf(p.choicePickerChipTags.getValue("picker")[1])
                assertFalse((newBeta["height"] as? Number)?.toFloat() == 54f)
                assertFalse((newBeta["minHeight"] as? Number)?.toFloat() == 52f)
            }
        }
    }

    @Test fun pickerThemeUsesCommittedSelectionAndDiscardedPlansCannotInvalidateIt() {
        val f = Fixture()
        val options = listOf(option("a", "A"), option("b", "B"))
        f.components(column("picker"), picker(listOf("a"), options))
        f.controller.updateChoicePickerSelection("picker", "a")
        assertEquals(emptyList(), f.projection.choicePickerResolvedSelections["picker"])
        val candidate = f.projection.planProperties("ChoicePicker", picker(listOf("b"), options))
        assertEquals(emptyList(), f.projection.choicePickerResolvedSelections["picker"])
        assertTrue("picker" in f.projection.choicePickerLocalSelections)
        f.projection.commitProperties(candidate)
        assertEquals(listOf("b"), f.projection.choicePickerResolvedSelections["picker"])
        assertFalse("picker" in f.projection.choicePickerLocalSelections)
        f.components(column("picker"), picker(listOf("b"), options))
        val b = f.projection.choicePickerChipTags.getValue("picker")[1]
        val expected = f.projection.choiceIconThemeProps(true)
        assertEquals(expected["color"], f.projection.refreshTheme().single { it.tag == b + 1 }.props!!["color"])
        val restore = f.projection.checkpoint()
        f.projection.commitProperties(f.projection.planProperties("ChoicePicker", picker(listOf("a"), options)))
        restore()
        assertEquals(listOf("b"), f.projection.choicePickerResolvedSelections["picker"])
        f.projection.releaseInstance("picker", f.projection.idToTag.getValue("picker"))
        assertFalse("picker" in f.projection.choicePickerResolvedSelections)
        f.projection.reset(); assertTrue(f.projection.choicePickerResolvedSelections.isEmpty())
    }

    @Test
    fun functionPickerValueIsEvaluatedAsAnArrayIncludingInitialToggle() {
        val catalog = "test:composite-array"
        val function = "compositeSelection"
        val registry = A2UICatalogTestFixtures.withFunctions(catalog, mapOf(function to "array"))
        A2UICatalogTestFixtures.bindLocal(catalog, function, "array|sync")
        try {
            val f = Fixture(registry, catalog)
            var calls = 0
            f.values.customFunctionInvoker = { _, _, _ -> calls++; listOf("b") }
            val created = f.components(column("picker"), picker(mapOf("@call" to function, "args" to emptyMap<String, Any?>()), listOf(option("a", "A"), option("b", "B"))))
            val b = f.projection.choicePickerChipTags.getValue("picker")[1]
            assertTrue(creates(created).any { it.tag == b + 1 && it.props?.get("text") == f.projection.getCheckboxIcon(true, "mutuallyExclusive") })
            val beforeTheme = calls
            val themed = f.projection.refreshTheme()
            assertEquals(beforeTheme, calls)
            val expected = f.projection.choiceIconThemeProps(true)
            assertEquals(expected["color"], themed.single { it.tag == b + 1 }.props!!["color"])
            f.controller.updateChoicePickerSelection("picker", "b")
            assertEquals(emptyList<String>(), f.model.read("__cp_internal_picker"))
        } finally {
            A2UICustomFunctionRegistry.unregister(function, catalog)
        }
    }

    @Test
    fun incompleteModalCanBeRetriedAfterChildDefinitionsArrive() {
        val f = Fixture()
        val inline = f.components(column("modal"), mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "body"),
            text("trigger", "Open"), mapOf("id" to "body", "component" to "Column", "children" to listOf("late")))
        assertTrue(inline.any { it.viewName == "KRRichTextView" && it.props?.get("__modalTriggerId") == "modal" })
        assertTrue(f.controller.openModal("modal").isEmpty())
        assertFalse(f.state.isModalOpen("modal"))
        f.components(text("late", "Ready"))
        assertTrue(f.controller.openModal("modal").any { it.props?.get("text") == "Ready" })
        assertTrue(f.state.isModalOpen("modal"))
    }

    @Test fun modalSizesOnlyTheDialogAndKeepsThemAcrossThemeAndDefinitionUpdates() {
        val f = Fixture()
        val modal = mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "body")
        val sizes = mapOf("width" to 160, "height" to 220, "minWidth" to 120, "maxWidth" to 180,
            "minHeight" to 120, "maxHeight" to 240)
        val keys = A2UIComponentSpecs.sizeStyleKeys
        f.components(column("modal"), modal + ("styles" to sizes), text("trigger", "Open"), text("body", "Body"))
        assertTrue(f.node("trigger").props.orEmpty().keys.none { it in keys })

        fun dialog(messages: List<A2UIMessage>) = creates(messages).single { it.props?.get("__modalAbsorb") == 1 }
        val opened = f.controller.openModal("modal")
        val box = dialog(opened)
        val backdrop = creates(opened).single { it.tag == box.parentTag }
        assertTrue(backdrop.props.orEmpty().keys.none { it in keys })
        val themed = f.projection.refreshTheme().single { it.tag == box.tag }
        for ((key, size) in sizes) {
            assertEquals(size.toFloat(), (box.props?.get(key) as Number).toFloat(), key)
            assertEquals(size.toFloat(), (themed.props?.get(key) as Number).toFloat(), key)
        }
        val updated = dialog(f.components(modal + ("styles" to mapOf("maxHeight" to 48))))
        assertEquals(48f, (updated.props?.get("maxHeight") as Number).toFloat())
        assertTrue((updated.props?.get("minHeight") as Number).toFloat() <= 48f)
        assertFalse("width" in updated.props.orEmpty())
        assertTrue(f.state.isModalOpen("modal"))
    }

    @Test
    fun modalContentExpandsTabsPickerAndChildListAndReopensWithoutStaleMaps() {
        val f = Fixture()
        f.data("/items", listOf(mapOf("name" to "Item")))
        f.components(column("modal"), mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "tabs"), text("trigger", "Open"),
            tabs(tab("Pick", "picker"), tab("List", "list")), picker(listOf("a"), listOf(option("a", "Alpha"))),
            mapOf("id" to "list", "component" to "List", "children" to mapOf("componentId" to "item", "path" to "/items")), text("item", mapOf("@path" to "name")))
        assertFalse(f.projection.isMaterialized("tabs"))
        val opened = f.controller.openModal("modal")
        val close = creates(opened).single { it.props?.get("text") == "✕" }
        assertEquals(1, close.props?.get("touchEnable"))
        assertEquals("modal", close.props?.get("__modalClose"))
        val dialog = creates(opened).single { it.props?.get("__modalAbsorb") == 1 }
        val backdrop = creates(opened).single { it.tag == dialog.parentTag }
        assertEquals(1, dialog.props?.get("zIndex"))
        assertEquals(0, backdrop.props?.get("zIndex"))
        assertTrue(creates(opened).any { it.props?.get("text") == "Alpha" })
        assertTrue(creates(opened).any { it.props?.get("text") == "Item" })
        assertEquals(f.projection.tabsContentWrapperTags.getValue("tabs")[0], f.node("picker").parentTag)
        val oldChips = f.projection.choicePickerChipTags.getValue("picker")
        f.controller.closeModal("modal")
        assertNull(f.projection.choicePickerChipTags["picker"])
        assertNull(f.projection.tabsHeaderTags["tabs"])
        assertTrue(oldChips.all { f.projection.getChoicePickerIdForChipTag(it) == null })
        assertTrue(creates(f.data("/items", listOf(mapOf("name" to "Updated")))).isEmpty())
        val reopened = f.controller.openModal("modal")
        assertTrue(creates(reopened).any { it.props?.get("text") == "Updated" })
        assertEquals(1, f.projection.modalOverlayTags.size)
    }

    @Test
    fun childListTabsAndPickerUseInstanceIdsAndScopedBindings() {
        val f = Fixture()
        f.data("/items", listOf(mapOf("title" to "First", "label" to "Option", "selected" to listOf("a"))))
        f.components(mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "tabs", "path" to "/items")),
            tabs(tab(mapOf("@path" to "title"), "picker")), picker(mapOf("@path" to "selected"), listOf(option("a", mapOf("@path" to "label")))))
        val instance = "picker__0_0"
        assertEquals(listOf("Option"), f.projection.choicePickerChipLabels[instance])
        assertEquals("items/0/selected", f.controller.getChoicePickerBindingPath(instance))
        assertEquals(f.projection.tabsContentWrapperTags.getValue("tabs__0").single(), f.node(instance).parentTag)
        f.controller.updateChoicePickerSelection(instance, "a")
        assertEquals(emptyList<String>(), f.model.read("/items/0/selected"))
        val unrelated = f.components(text("unattached", "No effect"))
        assertTrue(creates(unrelated).isEmpty())
        assertEquals(1, f.projection.tabsHeaderTags.getValue("tabs__0").size)
        f.data("/items", emptyList<Map<String, Any?>>())
        assertNull(f.projection.tabsHeaderTags["tabs__0"])
        assertNull(f.projection.choicePickerChipTags[instance])
    }

    @Test
    fun templateModalDefersScopedContentAndRemovingItemClosesOverlay() {
        val f = Fixture()
        f.data("/items", listOf(mapOf("name" to "Scoped", "label" to "Option", "selected" to listOf("a"))))
        val inline = f.components(mapOf("id" to "root", "component" to "List", "children" to mapOf("componentId" to "modal", "path" to "/items")),
            mapOf("id" to "modal", "component" to "Modal", "trigger" to "trigger", "content" to "picker"), text("trigger", mapOf("@path" to "name")),
            picker(mapOf("@path" to "selected"), listOf(option("a", mapOf("@path" to "label")))))
        assertTrue(creates(inline).any { it.props?.get("text") == "Scoped" && it.props?.get("__modalTriggerId") == "modal__0" })
        assertFalse(creates(inline).any { it.props?.get("text") == "Option" })
        assertTrue(creates(f.controller.openModal("modal__0")).any { it.props?.get("text") == "Option" })
        f.components(text("unattached", "No effect"))
        assertTrue(f.state.isModalOpen("modal__0"))
        assertTrue(f.projection.modalTriggerToId.containsValue("modal__0"))
        val removed = f.data("/items", emptyList<Map<String, Any?>>())
        assertTrue(removed.any { it.type == A2UIMessageType.REMOVE_COMPONENT })
        assertTrue(f.projection.modalOverlayTags.isEmpty())
        assertFalse(f.state.isModalOpen("modal__0"))
        assertTrue(f.projection.modalInstanceBindings.isEmpty())
        assertTrue(f.projection.instanceScopePath.isEmpty())
    }

    @Test
    fun closingParentModalAlsoClosesNestedModalContent() {
        val f = Fixture()
        f.components(column("outer"), mapOf("id" to "outer", "component" to "Modal", "trigger" to "openOuter", "content" to "inner"),
            text("openOuter", "Outer"), mapOf("id" to "inner", "component" to "Modal", "trigger" to "openInner", "content" to "body"),
            text("openInner", "Inner"), text("body", "Nested body"))
        assertTrue(f.controller.openModal("outer").any { it.props?.get("__modalTriggerId") == "inner" })
        assertTrue(f.controller.openModal("inner").any { it.props?.get("text") == "Nested body" })
        f.controller.closeModal("outer")
        assertTrue(f.projection.modalOverlayTags.isEmpty())
        assertFalse(f.state.isModalOpen("inner"))
        assertFalse(f.projection.isMaterialized("body"))
    }

    @Test
    fun controlDataRefreshKeepsBindingsAndFieldPlaceholder() {
        val f = Fixture()
        f.data("/", mapOf("name" to "Before", "checked" to false, "amount" to 10))
        f.components(column("input", "check", "slider"),
            mapOf("id" to "input", "component" to "TextField", "label" to "Name", "placeholder" to "Enter name", "value" to mapOf("@path" to "/name")),
            mapOf("id" to "check", "component" to "CheckBox", "value" to mapOf("@path" to "/checked")),
            mapOf("id" to "slider", "component" to "Slider", "min" to 0, "max" to 100, "value" to mapOf("@path" to "/amount")))
        assertEquals("Enter name", f.node("input").props?.get("placeholder"))
        val refreshed = f.data("/", mapOf("name" to "After", "checked" to true, "amount" to 20))
        for ((id, marker, path) in listOf(Triple("input", "__textFieldBindingPath", "name"),
            Triple("check", "__checkBoxBindingPath", "checked"), Triple("slider", "__sliderBindingPath", "amount"))) {
            assertEquals(path, refreshed.single { it.type == A2UIMessageType.UPDATE_COMPONENT && it.tag == f.projection.idToTag[id] }.props?.get(marker))
        }
    }

    @Test
    fun removedControlConstraintsCarryNullTombstones() {
        val f = Fixture()
        for (type in listOf("Slider", "DateTimeInput")) {
            val props = f.projection.planProperties(type, mapOf("id" to "control", "component" to type, "value" to if (type == "Slider") 10 else "2026-12-21")).props
            assertTrue("min" in props && "max" in props)
            assertNull(props["min"])
            assertNull(props["max"])
            if (type == "Slider") { assertTrue("steps" in props); assertNull(props["steps"]) }
        }
    }

    @Test
    fun svgIconHasThemedHeightForOrdinaryAndTemplateProjection() {
        val f = Fixture()
        val definition = mapOf("id" to "svg", "component" to "Icon", "name" to mapOf("svgPath" to "M0 0 L24 24"))
        val ordinary = f.projection.planProperties("Icon", definition).props
        val scoped = f.projection.planProperties("Icon", definition, instanceId = "svg__0", item = emptyMap(), scopePath = "/items/0").props
        for (props in listOf(ordinary, scoped)) {
            if (supportsA2UIWebHostProperties) assertEquals(f.model.theme.shape("icon_size"), props["height"])
            else assertNull(props["height"])
            assertEquals(f.model.theme.shape("icon_glyph_size"), props["fontSize"])
            assertEquals("center", props["textAlign"])
            if (supportsA2UIWebHostProperties) {
                assertEquals("M0 0 L24 24", props["a2uiSvgPath"])
            } else {
                assertNull(props["a2uiSvgPath"])
                assertEquals("●", props["text"])
            }
        }
        val glyph = definition + mapOf("name" to "home")
        val ordinaryGlyph = f.projection.planProperties("Icon", glyph).props
        val scopedGlyph = f.projection.planProperties("Icon", glyph, instanceId = "svg__0", item = emptyMap(), scopePath = "/items/0").props
        assertTrue("a2uiSvgPath" in ordinaryGlyph && "a2uiSvgPath" in scopedGlyph)
        assertNull((ordinary + ordinaryGlyph)["a2uiSvgPath"])
        assertNull((scoped + scopedGlyph)["a2uiSvgPath"])
    }

    @Test
    fun literalControlPlansExplicitlyClearOldBindingMarkers() {
        val f = Fixture()
        for ((type, marker) in listOf("TextField" to "__textFieldBindingPath", "CheckBox" to "__checkBoxBindingPath", "Slider" to "__sliderBindingPath")) {
            val literal: Any = when (type) { "TextField" -> "literal"; "CheckBox" -> false; else -> 25 }
            val bound = f.projection.planProperties(type, mapOf("id" to "control", "component" to type, "value" to mapOf("@path" to "/old"))).props
            assertEquals("old", bound[marker])
            val updated = f.projection.planProperties(type, mapOf("id" to "control", "component" to type, "value" to literal)).props
            assertTrue(marker in updated)
            assertNull(updated[marker])
            assertNull((bound + updated)[marker])
            val scopedBound = f.projection.planProperties(type, mapOf("id" to "control", "component" to type,
                "value" to mapOf("@path" to "old")), instanceId = "control__0", item = mapOf("old" to literal), scopePath = "/items/0").props
            assertEquals("items/0/old", scopedBound[marker])
            val scopedLiteral = f.projection.planProperties(type, mapOf("id" to "control", "component" to type,
                "value" to literal), instanceId = "control__0", item = emptyMap(), scopePath = "/items/0").props
            assertTrue(marker in scopedLiteral)
            assertNull((scopedBound + scopedLiteral)[marker])
        }
    }

    @Test
    fun optionalCheckMessageSupportsBooleanConditionsAndReactiveRecovery() {
        val f = Fixture()
        f.data("/valid", true)
        f.components(mapOf("id" to "root", "component" to "TextField", "label" to "Name", "value" to "Alice",
            "@checks" to listOf(mapOf("condition" to mapOf("@path" to "/valid")))))
        assertTrue(f.projection.evaluateChecksForComponent("root").isValid)
        val failed = f.data("/valid", false)
        assertFalse(f.projection.evaluateChecksForComponent("root").isValid)
        assertEquals("Invalid value", f.projection.evaluateChecksForComponent("root").errorMessage)
        assertTrue(failed.any { it.props?.get("text") == "Invalid value" })
        f.data("/valid", true)
        assertTrue(f.projection.evaluateChecksForComponent("root").isValid)
        assertNull(f.projection.evaluateChecksForComponent("root").errorMessage)
    }

    @Test
    fun structuredCheckResultMessagePrecedesOptionalRuleFallback() {
        val f = Fixture()
        f.data("/validation", mapOf("valid" to false, "message" to "Result message"))
        f.projection.registerChecks("field", listOf(mapOf("condition" to mapOf("@path" to "/validation"), "message" to "Fallback")))
        assertEquals("Result message", f.projection.evaluateChecksForComponent("field").errorMessage)
        f.data("/validation", mapOf("valid" to true, "message" to "Ignored on success"))
        assertTrue(f.projection.evaluateChecksForComponent("field").isValid)
        assertNull(f.projection.evaluateChecksForComponent("field").errorMessage)
        f.data("/validation", mapOf("valid" to false))
        assertEquals("Fallback", f.projection.evaluateChecksForComponent("field").errorMessage)
    }

    @Test
    fun optionalCheckMessageSupportsBuiltinValidationFunctions() {
        val f = Fixture()
        f.projection.registerChecks("field", listOf(mapOf("condition" to mapOf("@call" to "required",
            "args" to mapOf("value" to mapOf("@path" to "/name"))))))
        f.data("/name", "")
        val invalid = f.projection.evaluateChecksForComponent("field")
        assertFalse(invalid.isValid)
        assertEquals("Invalid value", invalid.errorMessage)
        assertEquals("required", invalid.failedRuleName)
        f.data("/name", "Alice")
        assertTrue(f.projection.evaluateChecksForComponent("field").isValid)
    }
}
