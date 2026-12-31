package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType

internal fun A2UIComponentProjection.tabPanelProps(selected: Boolean): Map<String, Any?> = mapOf(
    "flexDirection" to "column", "alignSelf" to "stretch", "overflow" to "hidden",
    "height" to if (selected) Float.NaN else 0f, "flex" to 0,
    "__a2uiTabPanel" to true,
    "visibility" to selected, "opacity" to if (selected) 1f else 0f, "touchEnable" to if (selected) 1 else 0,
    "__accessibilityHidden" to !selected, "a2uiHidden" to !selected,
)

/** Shared expansion for ordinary trees, template instances and modal content. */
internal fun A2UIComponentProjection.renderComposite(
    id: String,
    definition: Map<String, Any?>,
    props: Map<String, Any?>,
    parentTag: Int,
    index: Int,
    create: Boolean,
    surfaceId: String = currentSurfaceId,
): List<A2UIMessage> {
    val tag = idToTag[id] ?: return emptyList()
    val messages = mutableListOf<A2UIMessage>()
    fun emit(target: Int, view: String, parent: Int, position: Int, properties: Map<String, Any?>, fresh: Boolean = true) {
        messages.add(A2UIMessage(
            type = if (fresh) A2UIMessageType.CREATE_COMPONENT else A2UIMessageType.UPDATE_COMPONENT,
            surfaceId = surfaceId, tag = target, viewName = view, parentTag = parent, index = position, props = properties,
        ))
    }
    fun auxiliary(view: String, parent: Int, position: Int, properties: Map<String, Any?>, type: String): Int {
        val auxiliaryTag = nextTag++
        tagToComponentName[auxiliaryTag] = type
        emit(auxiliaryTag, view, parent, position, properties)
        return auxiliaryTag
    }
    when (definition["component"]) {
        "ChoicePicker" -> {
            val display = props["__choicePickerDisplayStyle"] as? String ?: "checkbox"
            val variant = props["__choicePickerVariant"] as? String ?: "mutuallyExclusive"
            val selected = (props["__choicePickerDirectValue"] as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty()
            if (!create) {
                compositeChildTags[id].orEmpty().forEach { child ->
                    messages.add(A2UIMessage(type = A2UIMessageType.REMOVE_COMPONENT, surfaceId = surfaceId, tag = child))
                }
            }
            val optionSizes = props.filterKeys { it in A2UIComponentSpecs.sizeStyleKeys }
            val containerProps = props - A2UIComponentSpecs.sizeStyleKeys
            val storedOptionSizes = if (optionSizes.isNotEmpty() || "__choiceOptionSizes" in materialization.propertiesOf(tag))
                mapOf("__choiceOptionSizes" to optionSizes) else emptyMap()
            val cleanProps = containerProps.filterKeys { !it.startsWith("__choicePicker") } + mapOf(
                "flexDirection" to "column", "alignItems" to "stretch", "flexWrap" to "nowrap",
            ) + storedOptionSizes
            emit(tag, "KRView", parentTag, index, cleanProps, create)
            val roots = mutableListOf<Int>()
            var childIndex = 0
            if (definition["label"] != null) {
                val label = props["__choicePickerLabel"] as? String ?: ""
                val labelTag = auxiliary("KRRichTextView", tag, childIndex++, fieldLabelThemeProps(label), "Text")
                roots.add(labelTag)
                idToFieldLabelTag[id] = labelTag
                idToFieldLabelSpec[id] = definition["label"]
            } else {
                idToFieldLabelTag.remove(id)
                idToFieldLabelSpec.remove(id)
            }
            if (props["__choicePickerFilterable"] == true) {
                val search = auxiliary("KRTextFieldView", tag, childIndex++, choiceSearchThemeProps() + mapOf(
                    "placeholder" to "", "text" to choicePickerFilters[id].orEmpty(), "__choicePickerFilterId" to id,
                ), "__ChoicePickerSearch")
                roots.add(search)
                choicePickerFilterInputTag[id] = search
            } else {
                choicePickerFilterInputTag.remove(id)
                choicePickerFilters.remove(id)
            }
            val optionsTag = auxiliary("KRView", tag, childIndex, containerProps.filterKeys { !it.startsWith("__") } + mapOf(
                "margin" to 0f, "flex" to 0,
            ), "__ChoiceOptions")
            roots.add(optionsTag)
            val chipTags = mutableListOf<Int>()
            val optionValues = mutableListOf<String>()
            val optionLabels = mutableListOf<String>()
            val options = props["__choicePickerOptions"] as? List<*> ?: emptyList<Any?>()
            options.forEach { raw ->
                val option = raw as? Map<*, *> ?: return@forEach
                val value = option["value"] as? String ?: return@forEach
                val label = option["label"] as? String ?: ""
                val isSelected = value in selected
                val optionProps = if (display == "checkbox") buildCheckboxOptionRowProps(isSelected) else buildChoiceChipProps(isSelected)
                optionProps.putAll(optionSizes)
                optionProps["__choicePickerParentId"] = id
                optionProps["__choiceOptionValue"] = value
                optionProps["__choicePickerVariant"] = variant
                val chip = auxiliary("KRView", optionsTag, chipTags.size, optionProps, "__ChoiceChip")
                chipTags.add(chip)
                optionValues.add(value)
                optionLabels.add(label)
                if (display == "checkbox") {
                    auxiliary("KRRichTextView", chip, 0, choiceIconThemeProps(isSelected) + mapOf(
                        "text" to getCheckboxIcon(isSelected, variant),
                    ), "__ChoiceCheckboxIcon")
                    auxiliary("KRRichTextView", chip, 1, textThemeProps("Label") + mapOf(
                        "text" to label, "color" to theme.color("choice_unselected_title"),
                    ), "__ChoiceChipText")
                } else {
                    auxiliary("KRRichTextView", chip, 0, buildChoiceChipTextProps(label, isSelected), "__ChoiceChipText")
                }
            }
            compositeChildTags[id] = roots
            choicePickerChipTags[id] = chipTags
            choicePickerChipValues[id] = optionValues
            choicePickerChipLabels[id] = optionLabels
            choicePickerDisplayStyles[id] = display
            choicePickerVariants[id] = variant
            choicePickerFilters[id]?.let { messages.addAll(filterChoicePickerOptions(id, it, optionSizes)) }
        }
        "Tabs" -> {
            val tabs = (definition["tabs"] as? List<*>).orEmpty().mapIndexedNotNull { position, raw ->
                val tab = raw as? Map<*, *> ?: return@mapIndexedNotNull null
                val child = tab["child"] as? String ?: return@mapIndexedNotNull null
                TabDefinition(resolveLabelString(tab["title"], id).ifEmpty { "Tab ${position + 1}" }, child, tab["title"])
            }
            tabsDefinitions[id] = tabs
            val selected = interactions.selectedTab(id).coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
            interactions.selectTab(id, selected)
            emit(tag, "KRView", parentTag, index, props, create)
            if (create) {
                val track = auxiliary("KRView", tag, 0, buildTabTrackProps(), "__TabsHeaderRow")
                val headers = mutableListOf<Int>()
                tabs.forEachIndexed { position, tab ->
                    val active = selected == position
                    val header = auxiliary("KRView", track, position, buildTabHeaderProps(active) + mapOf(
                        "__tabsParentId" to id, "__tabIndex" to position,
                    ), "__TabHeader")
                    headers.add(header)
                    auxiliary("KRRichTextView", header, 0, buildTabHeaderTextProps(tab.title, active), "__TabHeaderText")
                    auxiliary("KRView", header, 1, buildTabUnderlineProps(active), "__TabHeaderUnderline")
                }
                tabsHeaderTags[id] = headers
                tabsContentWrapperTags[id] = tabs.mapIndexed { position, _ ->
                    auxiliary("KRView", tag, position + 1, tabPanelProps(position == selected), "__TabContentWrapper")
                }
            } else {
                tabsHeaderTags[id].orEmpty().forEachIndexed { position, header ->
                    tabs.getOrNull(position)?.let { tab ->
                        emit(header + 1, "KRRichTextView", header, 0, buildTabHeaderTextProps(tab.title, position == selected), false)
                    }
                }
                messages.addAll(renderTabSelection(id, selected))
            }
        }
    }
    return messages
}

internal fun A2UIComponentProjection.applyChoiceProperties(
    definition: Map<String, Any?>,
    props: MutableMap<String, Any?>,
    id: String?,
) {
    val display = definition["displayStyle"] as? String ?: "checkbox"
    props["alignSelf"] = "stretch"
    props["flexDirection"] = if (display == "checkbox") "column" else "row"
    props["alignItems"] = if (display == "checkbox") "stretch" else "flex-start"
    props["flexWrap"] = if (display == "checkbox") "nowrap" else "wrap"
    props["alignContent"] = "flex-start"
    props["__choicePickerDisplayStyle"] = display
    props["__choicePickerVariant"] = definition["variant"] as? String ?: "mutuallyExclusive"
    props["__choicePickerFilterable"] = definition["filterable"] == true
    props["__choicePickerLabel"] = resolveLabelString(definition["label"], id)
    props["__choicePickerOptions"] = (definition["options"] as? List<*>).orEmpty().mapNotNull { raw ->
        val option = raw as? Map<*, *> ?: return@mapNotNull null
        val value = option["value"] as? String ?: return@mapNotNull null
        mapOf("value" to value, "label" to resolveLabelString(option["label"], id))
    }
    val value = definition["value"]
    val path = (value as? Map<*, *>)?.let(::readPathKey)
    props["__choicePickerBindingPath"] = path?.let { A2UIDataPath.resolveScopedPath(it, id?.let { instanceScopePath[it] }.orEmpty()).removePrefix("/") }
    val resolved = resolveValue(value, id)
    val initial = (resolved as? List<*>)?.filterIsInstance<String>().orEmpty()
    val local = if (path == null) id?.let { choicePickerLocalSelections[it] } else null
    val selected = if (local?.first == initial) local.second else initial
    props["__choicePickerDirectValue"] = selected
    if (id != null) {
        val draft = checkNotNull(pendingProperties)
        draft.choiceSelections[id] = selected
        if (local != null && local.first != initial) draft.expiredChoiceSelections.add(id)
    }
}

internal fun A2UIComponentProjection.refreshComposite(id: String, definition: Map<String, Any?>): List<A2UIMessage> {
    val type = definition["component"] as? String ?: return emptyList()
    val scope = instanceScopePath[id].orEmpty()
    @Suppress("UNCHECKED_CAST")
    val item = if (scope.isEmpty()) null else model.read(scope) as? Map<String, Any?> ?: return emptyList()
    return withEvaluationScope(id, item, scope) {
        val props = commitProperties(planProperties(type, definition, instanceId = if (scope.isEmpty()) null else id, item = item, scopePath = scope))
        renderComposite(id, definition, props, -1, -1, false)
    }
}
