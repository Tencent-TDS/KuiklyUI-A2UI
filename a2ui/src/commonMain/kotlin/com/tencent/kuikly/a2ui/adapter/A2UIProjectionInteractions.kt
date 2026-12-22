/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.CARD_DEFAULT_BACKGROUND_COLOR
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.CARD_DEFAULT_BORDER_RAW
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.CARD_DEFAULT_BOX_SHADOW_RAW
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.clearDefaultsIfGradient
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.hexToKuiklyColor
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.normalizeColorFieldsInPlace
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.normalizeHexInShorthand
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.withNormalizedColors
import com.tencent.kuikly.a2ui.adapter.A2UIDataPath.parsePathSegments
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.addThousandsSeparator
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.coerceToBool
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.coerceToInt
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.doubleToPlainString
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.findMatchingBrace
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.formatDateString
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.formatDouble
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.splitArguments
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolDefaults
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.protocol.A2UISurfaceConfig
import com.tencent.kuikly.a2ui.protocol.ProtocolKeys
import com.tencent.kuikly.a2ui.protocol.ValidationResult
import com.tencent.kuikly.a2ui.rpc.A2UIRpcDispatcher
import com.tencent.kuikly.a2ui.rpc.A2UIRpcError
import com.tencent.kuikly.a2ui.rpc.A2UIRpcRequest
import com.tencent.kuikly.a2ui.rpc.A2UIRpcResponse

internal fun A2UIComponentProjection.buildChoiceChipProps(isSelected: Boolean): MutableMap<String, Any?> {
        val props = mutableMapOf<String, Any?>(
            "alignItems" to "center",
            "justifyContent" to "center",
            // Don't let the chip stretch on the row's cross axis; keep it sized to its
            // text content so the chips read as compact pills.
            "alignSelf" to "flex-start",
            // Make every chip an interactive render view so taps are reliably received
            // (matches the working Tabs header chips).
            "touchEnable" to 1
        )

        props["__theme"] = theme
        props["borderRadius"] = theme.shape("choice_chip_corner_radius").toString()
        props["paddingLeft"] = theme.shape("choice_chip_padding_horizontal")
        props["paddingRight"] = theme.shape("choice_chip_padding_horizontal")
        props["paddingTop"] = theme.shape("choice_chip_padding_vertical")
        props["paddingBottom"] = theme.shape("choice_chip_padding_vertical")
        props["marginRight"] = theme.shape("choice_chip_gap")
        props["marginBottom"] = theme.shape("choice_chip_gap")
        props["backgroundColor"] = theme.color(if (isSelected) "choice_selected_bg" else "choice_unselected_bg")
        props["border"] = themeBorder(if (isSelected) "transparent" else "choice_unselected_border", if (isSelected) 0f else 1f)
        normalizeColorFieldsInPlace(props)
        return props
    }

    /**
     * Build props for a choice chip text (KRRichTextView).
     * Selected chips have white text; unselected have dark text.
     */
internal fun A2UIComponentProjection.buildChoiceChipTextProps(label: String, isSelected: Boolean): MutableMap<String, Any?> {
        val props = (textThemeProps("body") + mapOf(
            "text" to label,
            "fontSize" to theme.shape("choice_chip_title_size"),
            "lineHeight" to theme.shape("choice_chip_title_line_height"),
            "fontWeight" to theme.shape("choice_chip_title_weight").toInt().toString(),
            "color" to theme.color(if (isSelected) "choice_selected_title" else "choice_unselected_title")
        )).toMutableMap()
        normalizeColorFieldsInPlace(props)
        return props
    }

    /**
     * Build props for a checkbox/radio option row container (KRView).
     * Each option is a horizontal row with icon + label.
     */
internal fun A2UIComponentProjection.buildCheckboxOptionRowProps(isSelected: Boolean): MutableMap<String, Any?> {
        return mutableMapOf(
            "flexDirection" to "row",
            "alignItems" to "center",
            "paddingTop" to theme.shape("text_field_padding_vertical"),
            "paddingBottom" to theme.shape("text_field_padding_vertical"),
            "paddingLeft" to theme.shape("check_box_label_gap"),
            "paddingRight" to theme.shape("check_box_label_gap"),
            "alignSelf" to "stretch",
            "__theme" to theme,
            "touchEnable" to 1
        )
    }

    /**
     * Get the checkbox/radio icon for the given selection state and variant.
     */
internal fun A2UIComponentProjection.getCheckboxIcon(isSelected: Boolean, variant: String): String {
        return if (variant == "mutuallyExclusive") {
            // Radio style
            if (isSelected) "●" else "○"
        } else {
            // Checkbox style
            if (isSelected) "☑" else "□"
        }
    }

    /**
     * Filter ChoicePicker options by search text. Shows/hides options by setting height.
     * Returns update messages to apply.
     */
internal fun A2UIComponentProjection.filterChoicePickerOptions(componentId: String, filterText: String): List<A2UIMessage> {
        val messages = mutableListOf<A2UIMessage>()
        val chipTags = choicePickerChipTags[componentId] ?: return messages
        val chipLabels = choicePickerChipLabels[componentId] ?: return messages
        choicePickerFilters[componentId] = filterText
        val displayStyle = choicePickerDisplayStyles[componentId] ?: "checkbox"
        val lowerFilter = filterText.lowercase()

        for (i in chipTags.indices) {
            val chipTag = chipTags[i]
            val label = chipLabels.getOrNull(i) ?: ""
            val visible = lowerFilter.isEmpty() || label.lowercase().contains(lowerFilter)

            // Show/hide by setting height and overflow
            val props: MutableMap<String, Any?> = if (visible) {
                // Restore: remove fixed height constraint (Float.NaN clears styleHeight),
                // restore padding/margin and overflow so content is visible again.
                if (displayStyle == "checkbox") {
                    mutableMapOf(
                        "height" to Float.NaN,
                        "paddingTop" to theme.shape("text_field_padding_vertical"),
                        "paddingBottom" to theme.shape("text_field_padding_vertical"),
                        "opacity" to 1f,
                        "overflow" to "visible"
                    )
                } else {
                    mutableMapOf(
                        "height" to Float.NaN,
                        "paddingTop" to theme.shape("choice_chip_padding_vertical"),
                        "paddingBottom" to theme.shape("choice_chip_padding_vertical"),
                        "marginBottom" to theme.shape("choice_chip_gap"),
                        "marginRight" to theme.shape("choice_chip_gap"),
                        "opacity" to 1f,
                        "overflow" to "visible"
                    )
                }
            } else {
                // Hide: collapse height, remove padding/margin, hide overflow
                mutableMapOf(
                    "height" to 0f,
                    "paddingTop" to 0f,
                    "paddingBottom" to 0f,
                    "marginBottom" to 0f,
                    "marginRight" to 0f,
                    "opacity" to 0f,
                    "overflow" to "hidden"
                )
            }
            props["visibility"] = visible
            props["touchEnable"] = if (visible) 1 else 0
            props["__accessibilityHidden"] = !visible
            props["a2uiHidden"] = !visible
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_COMPONENT,
                surfaceId = currentSurfaceId,
                tag = chipTag,
                viewName = "KRView",
                props = props
            ))
        }
        return messages
    }

    /**
     * Handle ChoicePicker value change: update data model and return update messages
     * for re-rendering the chips with new selection state.
     *
     * @param componentId The ChoicePicker component ID
     * @param selectedValue The value of the chip that was tapped
     * @return List of update messages to apply
     */
internal fun A2UIComponentProjection.renderChoiceSelection(
    componentId: String,
    newSelection: List<String>,
    bindingPath: String?,
    variant: String,
): List<A2UIMessage> {

        // Re-render options with new selection state
        val messages = mutableListOf<A2UIMessage>()
        val chipTags = choicePickerChipTags[componentId] ?: return messages
        val chipValues = choicePickerChipValues[componentId] ?: return messages
        val displayStyle = choicePickerDisplayStyles[componentId] ?: "chips"

        for (i in chipTags.indices) {
            val chipTag = chipTags[i]
            val chipValue = chipValues[i]
            val isSelected = chipValue in newSelection

            if (displayStyle == "checkbox") {
                // Checkbox/Radio display: update icon text and color
                val iconTag = chipTag + 1 // Icon tag is always chipTag + 1
                val icon = getCheckboxIcon(isSelected, variant)
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId,
                    tag = iconTag,
                    viewName = "KRRichTextView",
                    props = mapOf(
                        "text" to icon,
                        "color" to theme.color(if (isSelected) "choice_selected_bg" else "choice_unselected_border")
                    )
                ))
            } else {
                // Chips display: update chip container style
                val chipProps = buildChoiceChipProps(isSelected).filterKeys { it == "backgroundColor" || it == "border" || it == "__theme" }
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId,
                    tag = chipTag,
                    viewName = "KRView",
                    props = chipProps
                ))

                // Update chip text color
                val chipTextTag = chipTag + 1 // Text tag is always chipTag + 1
                val textProps = buildChoiceChipTextProps("", isSelected).filterKeys { it != "text" }
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId,
                    tag = chipTextTag,
                    viewName = "KRRichTextView",
                    props = textProps
                ))
            }
        }

        // Also re-evaluate other components that depend on this data key
        // (only relevant when there's a real binding path, not internal tracking)
        if (bindingPath != null) {
        val affectedComponentIds = reactive.impact(
            A2UIDataChange(setOf(bindingPath), A2UIUpdateOrigin.CHOICE),
            excludedPathComponents = setOf(componentId),
        ).components

        for (compId in affectedComponentIds) {
            val compDef = idToOriginalDef[compId] ?: continue
            val compTag = idToTag[compId] ?: continue
            val compType = compDef["component"] as? String ?: continue
            val compViewName = resolveViewName(compType, getOriginalComponentId(compId))

            val updatedProps = mutableMapOf<String, Any?>()
            val skipKeys = bindingSkipKeys()
            for ((propKey, propValue) in compDef) {
                if (propKey in skipKeys) continue
                // Kuikly `styles` extension: re-expand on data-model change so
                // path-bound style values refresh together with other bound props.
                if (propKey == "styles" && propValue is Map<*, *>) {
                    for ((sk, sv) in expandThemeStyles(compType, propValue, compId)) {
                        updatedProps[sk] = sv
                    }
                    clearThemeDefaultsIfGradient(updatedProps, propValue, compDef)
                    continue
                }
                val mapped = A2UIComponentMapper.mapProp(compType, propKey, propValue)
                if (mapped != null) {
                    val (mappedKey, mappedValue) = mapped
                    if (mappedKey.isNotEmpty()) {
                        updatedProps[mappedKey] = resolveThemeProperty(mappedKey, mappedValue, compId)
                    }
                }
            }

            if (updatedProps.isNotEmpty()) {
                finalizeThemeProps(updatedProps)
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId,
                    tag = compTag,
                    viewName = compViewName,
                    props = updatedProps
                ))
            }
        }
        } // end if (bindingPath != null)

        return messages
    }

    /**
     * Get the ChoicePicker component ID for a given chip tag.
     * Returns null if the tag is not a chip.
     */
internal fun A2UIComponentProjection.getChoicePickerIdForChipTag(chipTag: Int): String? {
        for ((pickerId, tags) in choicePickerChipTags) {
            if (chipTag in tags) return pickerId
        }
        return null
    }

    /**
     * Get the option value for a given chip tag.
     */
internal fun A2UIComponentProjection.getChoiceOptionValueForChipTag(chipTag: Int): String? {
        for ((pickerId, tags) in choicePickerChipTags) {
            val index = tags.indexOf(chipTag)
            if (index >= 0) {
                return choicePickerChipValues[pickerId]?.getOrNull(index)
            }
        }
        return null
    }

    /**
     * Get the binding path for a ChoicePicker component.
     */
internal fun A2UIComponentProjection.getChoicePickerBindingPath(componentId: String): String? {
        val originalDef = idToOriginalDef[getOriginalComponentId(componentId)] ?: return null
        val valueSpec = originalDef["value"]
        if (valueSpec is Map<*, *>) {
            return readPathKey(valueSpec)?.let { A2UIDataPath.resolveScopedPath(it, instanceScopePath[componentId].orEmpty()).removePrefix("/") }
        }
        return null
    }

    // endregion

    // region Tabs helpers

    /**
     * Build props for a tab header button container.
     *
     * Each tab takes an equal share of the header row width via `flex: 1`. This is
     * required for the selected indicator: Kuikly's native render layer only
     * supports a full 4-side `border` (single-side `borderBottom` is ignored), so
     * the indicator is drawn as a child bar (see [buildTabUnderlineProps]). That
     * bar uses `alignSelf: stretch`, which only resolves a width when the header
     * has a *defined* width — a content-sized (auto-width) header collapses the bar
     * to 0px wide. `flex: 1` gives the header a defined width.
     */
internal fun A2UIComponentProjection.segmentedTabs(): Boolean = theme.value("shape.tabs_style") == "segmented"

internal fun A2UIComponentProjection.buildTabTrackProps(): Map<String, Any?> = withNormalizedColors(mapOf(
    "__theme" to theme,
    "flexDirection" to "row",
    "alignSelf" to "stretch",
    "alignItems" to "center",
    "height" to if (segmentedTabs()) theme.shape("tabs_height") else Float.NaN,
    "backgroundColor" to theme.color(if (segmentedTabs()) "tabs_track" else "transparent"),
    "borderRadius" to if (segmentedTabs()) theme.shape("tabs_track_corner_radius").toString() else "0",
    "padding" to if (segmentedTabs()) theme.shape("tabs_track_padding") else 0f,
    "gap" to 0f
))

internal fun A2UIComponentProjection.buildTabHeaderProps(isSelected: Boolean = false): Map<String, Any?> {
        return withNormalizedColors(mapOf(
            "__theme" to theme,
            "flex" to 1,
            "flexDirection" to "column",
            "alignItems" to "center",
            "justifyContent" to "center",
            "height" to if (segmentedTabs()) (theme.shape("tabs_height") - 2 * theme.shape("tabs_track_padding")).coerceAtLeast(0f) else Float.NaN,
            "paddingLeft" to if (segmentedTabs()) 0f else theme.shape("tabs_header_padding_horizontal"),
            "paddingRight" to if (segmentedTabs()) 0f else theme.shape("tabs_header_padding_horizontal"),
            "paddingTop" to if (segmentedTabs()) 0f else theme.shape("tabs_header_padding_top"),
            "paddingBottom" to if (segmentedTabs()) 0f else theme.shape("tabs_header_padding_bottom"),
            "borderRadius" to if (segmentedTabs()) theme.shape("tabs_pill_corner_radius").toString() else "0",
            "backgroundColor" to theme.color(if (segmentedTabs() && isSelected) "tabs_selected_bg" else "transparent"),
            "touchEnable" to 1
        ))
    }

    /**
     * Build props for the bottom underline indicator of a tab header.
     *
     * Rendered as a child bar (native Kuikly has no `borderBottom`). It always
     * occupies the same space and only toggles its background color, so [switchTab]
     * just needs to update `backgroundColor`.
     */
internal fun A2UIComponentProjection.buildTabUnderlineProps(isSelected: Boolean): Map<String, Any?> {
        return withNormalizedColors(mapOf(
            "__theme" to theme,
            "alignSelf" to "stretch",
            "marginTop" to if (segmentedTabs()) 0f else theme.shape("tabs_indicator_spacing"),
            "height" to if (segmentedTabs()) 0f else theme.shape("tabs_indicator_height"),
            "backgroundColor" to theme.color(if (isSelected && !segmentedTabs()) "brand_primary" else "transparent")
        ))
    }

    /**
     * Build props for a tab header text.
     */
internal fun A2UIComponentProjection.buildTabHeaderTextProps(title: String, isSelected: Boolean): Map<String, Any?> {
        return withNormalizedColors(textThemeProps("body") + mapOf(
            "text" to title,
            "fontSize" to theme.shape("tabs_title_size"),
            "lineHeight" to theme.shape("tabs_title_line_height"),
            "fontWeight" to theme.shape("tabs_title_weight").toInt().toString(),
            "color" to theme.color(if (isSelected) "tabs_selected_title" else "tabs_unselected_title")
        ))
    }

    /**
     * Switch the selected tab for a Tabs component.
     * Returns update messages to show/hide content panels and update header styles.
     *
     * @param tabsId The Tabs component ID
     * @param newIndex The index of the tab to select
     * @return List of update messages to apply
     */
internal fun A2UIComponentProjection.renderTabSelection(tabsId: String, newIndex: Int): List<A2UIMessage> {
        val messages = mutableListOf<A2UIMessage>()

        // Update content wrapper visibility
        val contentWrapperTags = tabsContentWrapperTags[tabsId] ?: return messages
        for ((tabIndex, wrapperTag) in contentWrapperTags.withIndex()) {
            val isSelected = tabIndex == newIndex
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_COMPONENT,
                surfaceId = currentSurfaceId,
                tag = wrapperTag,
                viewName = "KRView",
                props = tabPanelProps(isSelected)
            ))
        }

        // Update tab header styles
        val headerTags = tabsHeaderTags[tabsId] ?: return messages
        for ((tabIndex, headerTag) in headerTags.withIndex()) {
            val isSelected = tabIndex == newIndex
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_COMPONENT,
                surfaceId = currentSurfaceId,
                tag = headerTag,
                viewName = "KRView",
                props = buildTabHeaderProps(isSelected)
            ))
            // Update header text (color + weight). Text tag is always headerTag + 1.
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_COMPONENT,
                surfaceId = currentSurfaceId,
                tag = headerTag + 1,
                viewName = "KRRichTextView",
                props = buildTabHeaderTextProps("", isSelected).filterKeys { it != "text" }
            ))
            // Update the bottom underline indicator (child of the header).
            // Underline tag is always headerTag + 2 (text is headerTag + 1).
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_COMPONENT,
                surfaceId = currentSurfaceId,
                tag = headerTag + 2,
                viewName = "KRView",
                props = buildTabUnderlineProps(isSelected)
            ))
        }

        return messages
    }

    /**
     * Get the Tabs component ID for a given tab header tag.
     * Returns null if the tag is not a tab header.
     */
internal fun A2UIComponentProjection.getTabsIdForHeaderTag(headerTag: Int): String? {
        for ((tabsId, tags) in tabsHeaderTags) {
            if (headerTag in tags) return tabsId
        }
        return null
    }

internal fun A2UIComponentProjection.modalBackdropThemeProps(): Map<String, Any?> = withNormalizedColors(mapOf(
    "__theme" to theme, "backgroundColor" to theme.color("modal_scrim"),
    "paddingLeft" to theme.shape("modal_outer_padding"), "paddingRight" to theme.shape("modal_outer_padding")
))

internal fun A2UIComponentProjection.modalDialogThemeProps(): Map<String, Any?> = withNormalizedColors(mapOf(
    "__theme" to theme, "backgroundColor" to theme.color("bg_primary"), "borderRadius" to theme.shape("modal_radius").toString(),
    "paddingLeft" to theme.shape("modal_padding"), "paddingRight" to theme.shape("modal_padding"),
    "paddingTop" to theme.shape("modal_header_padding"), "paddingBottom" to theme.shape("modal_padding"),
    "minHeight" to theme.shape("modal_min_height")
))

internal fun A2UIComponentProjection.modalCloseThemeProps(): Map<String, Any?> = withNormalizedColors(mapOf(
    "__theme" to theme, "fontSize" to theme.shape("modal_close_size"), "color" to theme.color("text_secondary"),
    "paddingLeft" to theme.shape("modal_close_padding_left"), "paddingRight" to theme.shape("modal_close_padding"),
    "paddingTop" to theme.shape("modal_close_padding"), "paddingBottom" to theme.shape("modal_close_padding")
))

    // region Modal

    /**
     * Open the modal identified by [modalId].
     *
     * Builds the modal overlay on demand: a full-screen [ViewConst.TYPE_MODAL_VIEW]
     * window containing a dimmed backdrop, a centered dialog card with a close button,
     * and the modal's lazily-created content subtree.
     *
     * @return the messages that create the overlay, or empty if the modal is unknown
     *   or already open.
     */
internal fun A2UIComponentProjection.renderModalOpen(modalId: String): List<A2UIMessage> {
        val messages = mutableListOf<A2UIMessage>()
        val modalDef = modalDefinitions[modalId] ?: return messages
        if (!isReachableFromRoot(getOriginalComponentId(modalId)) || !hasCompleteTemplate(modalDef.contentId)) return messages
        if (modalId in modalInstanceBindings && (modalInstanceContentPaths[modalId] == null ||
                instanceScopePath[modalId]?.let { model.read(it) is Map<*, *> } != true)) return messages

        val surfaceId = currentSurfaceId
        val createdTags = mutableListOf<Pair<Int, Int>>()

        // 1. Full-screen modal window (top-level, above all card content).
        val modalTag = nextTag++
        tagToComponentName[modalTag] = "Modal"
        createdTags.add(modalTag to -1)
        messages.add(A2UIMessage(
            type = A2UIMessageType.CREATE_COMPONENT,
            surfaceId = surfaceId,
            tag = modalTag,
            viewName = "KRModalView",
            parentTag = -1,
            index = -1,
            props = mapOf("__modalId" to modalId)
        ))

        // 2. Dimmed backdrop that fills the window and centers the dialog.
        val backdropTag = nextTag++
        tagToComponentName[backdropTag] = "Column"
        createdTags.add(backdropTag to modalTag)
        messages.add(A2UIMessage(
            type = A2UIMessageType.CREATE_COMPONENT,
            surfaceId = surfaceId,
            tag = backdropTag,
            viewName = "KRView",
            parentTag = modalTag,
            index = 0,
            props = modalBackdropThemeProps() + mapOf(
                "flex" to 1,
                "zIndex" to 0,
                "flexDirection" to "column",
                "justifyContent" to "center",
                "alignItems" to "center",
                "touchEnable" to 1,
                "__modalClose" to modalId
            )
        ))

        // 3. Centered dialog card. Absorbs taps so they don't reach the backdrop.
        val dialogTag = nextTag++
        tagToComponentName[dialogTag] = "Column"
        createdTags.add(dialogTag to backdropTag)
        messages.add(A2UIMessage(
            type = A2UIMessageType.CREATE_COMPONENT,
            surfaceId = surfaceId,
            tag = dialogTag,
            viewName = "KRView",
            parentTag = backdropTag,
            index = 0,
            props = modalDialogThemeProps() + mapOf(
                "alignSelf" to "stretch",
                "zIndex" to 1,
                "flexDirection" to "column",
                "touchEnable" to 1,
                "__modalAbsorb" to 1
            )
        ))

        // 4. Header row with a close button aligned to the end.
        val closeRowTag = nextTag++
        tagToComponentName[closeRowTag] = "Row"
        createdTags.add(closeRowTag to dialogTag)
        messages.add(A2UIMessage(
            type = A2UIMessageType.CREATE_COMPONENT,
            surfaceId = surfaceId,
            tag = closeRowTag,
            viewName = "KRView",
            parentTag = dialogTag,
            index = 0,
            props = mapOf(
                "flexDirection" to "row",
                "justifyContent" to "flex-end",
                "alignItems" to "center",
                // The whole close row is the tap target (a container view) so the click
                // handler is wired on a DivView.
                "touchEnable" to 1,
                "__modalClose" to modalId
            )
        ))

        val closeBtnTag = nextTag++
        tagToComponentName[closeBtnTag] = "Text"
        createdTags.add(closeBtnTag to closeRowTag)
        messages.add(A2UIMessage(
            type = A2UIMessageType.CREATE_COMPONENT,
            surfaceId = surfaceId,
            tag = closeBtnTag,
            viewName = "KRRichTextView",
            parentTag = closeRowTag,
            index = 0,
            props = modalCloseThemeProps() + mapOf(
                "text" to "✕", "zIndex" to 1, "touchEnable" to 1, "__modalClose" to modalId,
            )
        ))

        // 5. The modal content subtree (created lazily here).
        val instanceBinding = modalInstanceBindings[modalId]
        if (instanceBinding != null) {
            val scope = instanceScopePath[modalId] ?: return emptyList()
            @Suppress("UNCHECKED_CAST")
            val item = model.read(scope) as? Map<String, Any?> ?: return emptyList()
            val contentPath = modalInstanceContentPaths[modalId] ?: return emptyList()
            val contentMessages = instantiateSubtree(modalDef.contentId, dialogTag, 1, contentPath, item, scope, surfaceId, instanceBinding)
            messages.addAll(contentMessages)
            contentMessages.filter { it.type == A2UIMessageType.CREATE_COMPONENT }.forEach { createdTags.add(it.tag to it.parentTag) }
        } else {
            buildModalContentSubtree(modalDef.contentId, dialogTag, 1, surfaceId, createdTags, messages)
        }

        modalOverlayTags[modalId] = createdTags

        // 6. ChildList templates inside the content were skipped while the modal was
        //    closed. Expand them now and record the instances so closeModal() removes them.
        val contentTags = createdTags.mapTo(mutableSetOf()) { it.first }
        val contentIds = idToTag.filterValues { it in contentTags }.keys
        for (message in expandChildListBindings(surfaceId, onlyParents = contentIds, pendingParentTags = contentTags)) {
            if (message.type == A2UIMessageType.CREATE_COMPONENT) {
                createdTags.add(message.tag to message.parentTag)
            }
            messages.add(message)
        }
        return messages
    }

    /**
     * Close the modal identified by [modalId], removing its overlay subtree.
     *
     * @return the removal messages, or empty if the modal is not open.
     */
internal fun A2UIComponentProjection.renderModalClose(modalId: String): List<A2UIMessage> {
        val messages = mutableListOf<A2UIMessage>()
        val createdTags = modalOverlayTags.remove(modalId) ?: return messages
        val contentTags = createdTags.mapTo(mutableSetOf()) { it.first }
        val nestedModals = modalTriggerToId.filter { (trigger, nestedId) ->
            nestedId != modalId && idToTag[trigger] in contentTags && nestedId in modalOverlayTags
        }.values.toSet()
        for (nestedId in nestedModals) {
            messages.addAll(renderModalClose(nestedId))
            interactions.setModalOpen(nestedId, false)
        }

        // Remove children before their parents (reverse creation order).
        for ((tag, parentTag) in createdTags.reversed()) {
            messages.add(A2UIMessage(
                type = A2UIMessageType.REMOVE_COMPONENT,
                surfaceId = currentSurfaceId,
                tag = tag,
                parentTag = parentTag
            ))
        }
        return messages
    }

    /**
     * Resolve the Modal component ID that the given trigger tag opens, if any.
     */
internal fun A2UIComponentProjection.getModalIdForTriggerTag(triggerTag: Int): String? {
        for ((triggerId, modalId) in modalTriggerToId) {
            if (idToTag[triggerId] == triggerTag) return modalId
        }
        return null
    }

    /**
     * Recursively create CREATE_COMPONENT messages for a component subtree, reusing the
     * standard prop builders. Used to materialize a Modal's content when it opens.
     */
internal fun A2UIComponentProjection.buildModalContentSubtree(
        compId: String,
        parentTag: Int,
        index: Int,
        surfaceId: String,
        createdTags: MutableList<Pair<Int, Int>>,
        messages: MutableList<A2UIMessage>
    ) {
        val def = idToOriginalDef[compId] ?: return
        val componentType = def["component"] as? String ?: return

        if (!idToTag.containsKey(compId)) {
            idToTag[compId] = nextTag++
        }
        val tag = idToTag[compId]!!
        tagToComponentName[tag] = componentType

        val viewName = resolveViewName(componentType, compId)
        val propertyPlan = planProperties(componentType, def)
        val builtProps = commitProperties(propertyPlan)
        val props = modalTriggerToId[compId]?.let { modalId ->
            builtProps + mapOf("__modalTriggerId" to modalId, "touchEnable" to 1)
        } ?: builtProps

        if (componentType == "Modal") {
            val modal = modalDefinitions[compId] ?: return
            buildModalContentSubtree(modal.triggerId, parentTag, index, surfaceId, createdTags, messages)
            return
        }
        if (componentType == "Tabs" || componentType == "ChoicePicker") {
            val expanded = renderComposite(compId, def, props, parentTag, index, true, surfaceId)
            messages.addAll(expanded)
            expanded.filter { it.type == A2UIMessageType.CREATE_COMPONENT }.forEach { createdTags.add(it.tag to it.parentTag) }
            if (componentType == "Tabs") {
                tabsDefinitions[compId].orEmpty().forEachIndexed { tabIndex, tab ->
                    val wrapper = tabsContentWrapperTags[compId]?.getOrNull(tabIndex) ?: return@forEachIndexed
                    buildModalContentSubtree(tab.childId, wrapper, 0, surfaceId, createdTags, messages)
                }
            }
            return
        }

        // TextField/DateTimeInput/Slider label wrapper: same logic as handleUpdateComponents
        val labelSpec: Any? = when (componentType) {
            "TextField", "DateTimeInput", "Slider" -> def["label"]
            else -> null
        }
        val hasLabel = when (labelSpec) {
            null -> false
            is String -> labelSpec.isNotEmpty()
            else -> true
        }
        val fieldLabel = if (hasLabel) resolveLabelString(labelSpec, compId) else ""
            val hasChecks = (readChecksKey(def) != null || def["validationRegexp"] != null) &&
            (componentType == "TextField" || componentType == "Button")
        val needsWrapper = (hasChecks || hasLabel) &&
            (componentType == "TextField" || componentType == "DateTimeInput" || componentType == "Slider")

        if (needsWrapper) {
            // Wrap in Column: [label?] [input] [error?]
            val wrapperTag = nextTag++
            idToCheckWrapperTag[compId] = wrapperTag
            tagToComponentName[wrapperTag] = "Column"

            val mutableProps = props.toMutableMap()
            val errorMessage = mutableProps.remove("__checkError") as? String
            val flexValue = mutableProps.remove("flex")
            val outerMargin = mutableProps.remove("margin")

            val wrapperProps = mutableMapOf<String, Any?>(
                "alignSelf" to "stretch",
                "flexDirection" to "column"
            )
            if (flexValue != null) wrapperProps["flex"] = flexValue
            if (outerMargin != null) wrapperProps["margin"] = outerMargin
            messages.add(A2UIMessage(
                type = A2UIMessageType.CREATE_COMPONENT,
                surfaceId = surfaceId,
                tag = wrapperTag,
                viewName = "KRView",
                parentTag = parentTag,
                index = index,
                props = wrapperProps
            ))
            createdTags.add(wrapperTag to parentTag)

            var childIndex = 0

            // Label Text (if present)
            if (hasLabel) {
                val labelTag = nextTag++
                tagToComponentName[labelTag] = "Text"
                idToFieldLabelTag[compId] = labelTag
                idToFieldLabelSpec[compId] = labelSpec
                messages.add(A2UIMessage(
                    type = A2UIMessageType.CREATE_COMPONENT,
                    surfaceId = surfaceId,
                    tag = labelTag,
                    viewName = "KRRichTextView",
                    parentTag = wrapperTag,
                    index = childIndex++,
                    props = fieldLabelThemeProps(fieldLabel)
                ))
                createdTags.add(labelTag to wrapperTag)
            }

            // The input itself
            messages.add(A2UIMessage(
                type = A2UIMessageType.CREATE_COMPONENT,
                surfaceId = surfaceId,
                tag = tag,
                viewName = viewName,
                parentTag = wrapperTag,
                index = childIndex++,
                props = mutableProps
            ))
            createdTags.add(tag to wrapperTag)

            // Error/hint Text below the component (only when there are checks)
            if (hasChecks) {
                val errorTag = nextTag++
                idToCheckErrorTag[compId] = errorTag
                tagToComponentName[errorTag] = "Text"
                val errorProps = (errorThemeProps() + mapOf("text" to (errorMessage ?: ""))).toMutableMap()
                if (errorMessage == null) {
                    errorProps["height"] = 0f
                    errorProps["opacity"] = 0f
                }
                messages.add(A2UIMessage(
                    type = A2UIMessageType.CREATE_COMPONENT,
                    surfaceId = surfaceId,
                    tag = errorTag,
                    viewName = "KRRichTextView",
                    parentTag = wrapperTag,
                    index = childIndex++,
                    props = errorProps
                ))
                createdTags.add(errorTag to wrapperTag)
            }
        } else if (componentType == "CheckBox" &&
            resolveLabelString(def["label"], compId).isNotEmpty()) {
            // Wrap in Row: [checkbox] [label text]
            val labelText = resolveLabelString(def["label"], compId)
            val mutableProps = props.toMutableMap()
            val outerMargin = mutableProps.remove("margin")

            val rowTag = nextTag++
            tagToComponentName[rowTag] = "Row"
            val rowProps = mutableMapOf<String, Any?>(
                "flexDirection" to "row",
                "alignItems" to "center",
                "alignSelf" to "stretch"
            )
            if (outerMargin != null) rowProps["margin"] = outerMargin
            messages.add(A2UIMessage(
                type = A2UIMessageType.CREATE_COMPONENT,
                surfaceId = surfaceId,
                tag = rowTag,
                viewName = "KRView",
                parentTag = parentTag,
                index = index,
                props = rowProps
            ))
            createdTags.add(rowTag to parentTag)

            // The checkbox itself
            if ("marginRight" !in ((props["__explicitStyleKeys"] as? Collection<*>) ?: emptyList<Any?>())) {
                mutableProps["marginRight"] = theme.shape("check_box_label_gap")
            }
            messages.add(A2UIMessage(
                type = A2UIMessageType.CREATE_COMPONENT,
                surfaceId = surfaceId,
                tag = tag,
                viewName = viewName,
                parentTag = rowTag,
                index = 0,
                props = mutableProps
            ))
            createdTags.add(tag to rowTag)

            // The label text
            val labelTag = nextTag++
            tagToComponentName[labelTag] = "Text"
            messages.add(A2UIMessage(
                type = A2UIMessageType.CREATE_COMPONENT,
                surfaceId = surfaceId,
                tag = labelTag,
                viewName = "KRRichTextView",
                parentTag = rowTag,
                index = 1,
                props = textThemeProps("Body") + mapOf("text" to labelText, "flex" to 1)
            ))
            createdTags.add(labelTag to rowTag)
        } else {
            // Normal component: single CREATE_COMPONENT
            messages.add(A2UIMessage(
                type = A2UIMessageType.CREATE_COMPONENT,
                surfaceId = surfaceId,
                tag = tag,
                viewName = viewName,
                parentTag = parentTag,
                index = index,
                props = props
            ))
            createdTags.add(tag to parentTag)
        }

        val inlineTemplateId = getInlineChildListBinding(def)?.second
        val children = getChildrenIds(def).filter { it != inlineTemplateId }
        for ((childIndex, childId) in children.withIndex()) {
            buildModalContentSubtree(childId, tag, childIndex, surfaceId, createdTags, messages)
        }
    }

    // endregion

    /**
     * Get the tab index for a given tab header tag.
     */
internal fun A2UIComponentProjection.getTabIndexForHeaderTag(headerTag: Int): Int {
        for ((_, tags) in tabsHeaderTags) {
            val index = tags.indexOf(headerTag)
            if (index >= 0) return index
        }
        return -1
    }
