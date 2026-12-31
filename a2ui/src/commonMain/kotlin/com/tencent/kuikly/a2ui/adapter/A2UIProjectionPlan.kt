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

import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType

internal data class A2UICheckRegistration(val rules: List<Map<String, Any?>>, val paths: Set<String>)
internal data class A2UICustomPropertyRegistration(
    val instanceId: String,
    val specs: Map<String, A2UICustomPropertyBindingSpec>,
)

internal data class A2UIProjectionPlan(
    val props: Map<String, Any?>,
    val pathDependencies: Map<String, Set<String>>,
    val functionDependencies: Map<String, Set<String>>,
    val definitions: Map<String, Map<String, Any?>>,
    val actions: Map<Int, A2UIActionRegistration>,
    val disabledActions: Map<Int, Boolean>,
    val checks: Map<String, A2UICheckRegistration>,
    val initialValues: Map<String, Any?>,
    val customBindings: Map<Int, A2UICustomPropertyRegistration> = emptyMap(),
    val dependencyOwners: Set<String> = emptySet(),
    val choiceSelections: Map<String, List<String>> = emptyMap(),
    val expiredChoiceSelections: Set<String> = emptySet(),
)

internal class A2UIProjectionDraft {
    val pathDependencies = linkedMapOf<String, MutableSet<String>>()
    val functionDependencies = linkedMapOf<String, MutableSet<String>>()
    val definitions = linkedMapOf<String, Map<String, Any?>>()
    val actions = linkedMapOf<Int, A2UIActionRegistration>()
    val disabledActions = linkedMapOf<Int, Boolean>()
    val checks = linkedMapOf<String, A2UICheckRegistration>()
    val initialValues = linkedMapOf<String, Any?>()
    val customBindings = linkedMapOf<Int, A2UICustomPropertyRegistration>()
    val dependencyOwners = linkedSetOf<String>()
    val choiceSelections = linkedMapOf<String, List<String>>()
    val expiredChoiceSelections = linkedSetOf<String>()

    fun finish(props: Map<String, Any?>) = A2UIProjectionPlan(
        props.toMap(), pathDependencies.mapValues { it.value.toSet() },
        functionDependencies.mapValues { it.value.toSet() }, definitions.toMap(),
        actions.toMap(), disabledActions.toMap(), checks.toMap(), initialValues.toMap(),
        customBindings.toMap(), dependencyOwners.toSet(), choiceSelections.mapValues { it.value.toList() }, expiredChoiceSelections.toSet(),
    )
}

internal fun A2UIComponentProjection.planProperties(
    componentType: String,
    definition: Map<String, Any?>,
    instanceId: String? = null,
    item: Map<String, Any?>? = null,
    scopePath: String = "",
): A2UIProjectionPlan {
    val previous = pendingProperties
    val draft = A2UIProjectionDraft()
    pendingProperties = draft
    try {
        return withEvaluationScope(instanceId, item, scopePath) {
            val extension = resolveComponentCatalogId(definition)?.let {
                com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(it, componentType)
            }
            val customExtension = extension != null && extension.catalogId != com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
            val props = when {
                customExtension -> computeExtensionProperties(checkNotNull(extension), definition, instanceId, item, scopePath)
                item != null && instanceId != null -> computeScopedProperties(componentType, definition, instanceId, item, scopePath)
                else -> computeProperties(componentType, definition)
            }.toMutableMap()
            val componentId = definition["id"] as? String
            val renderedId = instanceId ?: componentId
            val tag = renderedId?.let { idToTag[it] }
            if (customExtension) props["__a2uiHasAction"] = definition["action"] != null
            if (item != null && instanceId != null) {
                readChecksKey(definition)?.let { checks ->
                    registerChecks(instanceId, checks)
                    val errorMessage = evaluateChecksForComponent(instanceId).errorMessage
                    props["__checkError"] = errorMessage
                    if (!customExtension && componentType == "Button") {
                        val disabled = errorMessage != null
                        if (tag != null) planDisabled(tag, disabled)
                        props["__disabled"] = disabled
                        props["touchEnable"] = if (disabled) 0 else 1
                        props["opacity"] = buttonOpacity(definition, disabled, instanceId)
                    } else if (!customExtension) {
                        applyValidationDecoration(props, errorMessage)
                    }
                }
            }
            if (renderedId != null) draft.dependencyOwners.add(renderedId)
            if (tag != null && componentId != null) {
                draft.actions[tag] = A2UIActionRegistration(
                    definition["action"], componentId, scopePath,
                    if (item != null) currentTemplateIndex else null,
                )
                val catalogId = resolveComponentCatalogId(definition)
                val writable = catalogId?.let { writableProperties(it, componentType) }.orEmpty()
                if (writable.isNotEmpty()) {
                    val specs = linkedMapOf<String, A2UICustomPropertyBindingSpec>()
                    for ((property, type) in writable) {
                        val expression = definition[property]
                        val path = when (expression) {
                            is Map<*, *> -> readPathKey(expression)
                            is A2UIValue.PathBinding -> expression.path
                            else -> null
                        } ?: continue
                        specs[property] = A2UICustomPropertyBindingSpec(A2UIDataPath.resolveScopedPath(path, scopePath), type)
                    }
                    draft.customBindings[tag] = A2UICustomPropertyRegistration(checkNotNull(renderedId), specs)
                }
            }
            draft.finish(props)
        }
    } finally {
        pendingProperties = previous
    }
}

internal fun A2UIComponentProjection.commitProperties(plan: A2UIProjectionPlan): Map<String, Any?> {
    plan.dependencyOwners.forEach(reactive::release)
    plan.pathDependencies.forEach { (id, paths) -> paths.forEach { reactive.registerPath(id, it) } }
    plan.functionDependencies.forEach { (id, paths) -> paths.forEach { reactive.registerFunction(id, it) } }
    plan.definitions.forEach { (id, definition) -> model.rememberDefinition(id, definition) }
    plan.actions.forEach { (tag, action) -> interactions.registerAction(tag, action) }
    plan.disabledActions.forEach { (tag, disabled) -> interactions.setDisabled(tag, disabled) }
    plan.initialValues.forEach { (path, value) -> model.write(path, value, A2UIUpdateOrigin.BINDING) }
    plan.checks.forEach { (id, registration) -> reactive.registerChecks(id, registration.rules, registration.paths) }
    plan.expiredChoiceSelections.forEach(choicePickerLocalSelections::remove)
    choicePickerResolvedSelections.putAll(plan.choiceSelections)
    val previouslyBoundTags = plan.customBindings.keys.filterTo(mutableSetOf()) { customBindings.tokens(it).isNotEmpty() }
    plan.customBindings.forEach { (tag, registration) -> customBindings.replace(tag, registration.instanceId, registration.specs) }
    val props = plan.props + (com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.FULL_SNAPSHOT to true)
    val tag = plan.customBindings.keys.singleOrNull() ?: return props
    val tokens = customBindings.tokens(tag)
    return if (tokens.isEmpty() && tag !in previouslyBoundTags) props
        else props + mapOf("__a2uiBindingTokens" to tokens)
}

internal fun A2UIComponentProjection.planDefinition(id: String, definition: Map<String, Any?>) {
    val draft = checkNotNull(pendingProperties)
    draft.definitions[id] = definition
}

internal fun A2UIComponentProjection.planAction(tag: Int, action: Any?) {
    val componentId = idToTag.entries.firstOrNull { it.value == tag }?.key ?: return
    checkNotNull(pendingProperties).actions[tag] = A2UIActionRegistration(action, componentId)
}

internal fun A2UIComponentProjection.planDisabled(tag: Int, disabled: Boolean) {
    checkNotNull(pendingProperties).disabledActions[tag] = disabled
}

internal fun A2UIComponentProjection.planInitialValue(path: String, value: Any?) {
    checkNotNull(pendingProperties).initialValues[path] = value
}

internal fun <T> A2UIComponentProjection.withoutPendingProperties(block: () -> T): T {
    val previous = pendingProperties
    pendingProperties = null
    try {
        return block()
    } finally {
        pendingProperties = previous
    }
}

internal data class A2UIProjectionBatch(val messages: List<A2UIMessage>)

internal class A2UIMaterializationState {
    private val parents = mutableMapOf<Int, Int>()
    private val rendered = mutableMapOf<Int, A2UIMessage>()

    fun contains(tag: Int): Boolean = parents.containsKey(tag)
    fun parentOf(tag: Int): Int? = parents[tag]
    fun propertiesOf(tag: Int): Map<String, Any?> = rendered[tag]?.props.orEmpty()
    fun snapshot(): List<A2UIMessage> = rendered.values.toList()
    fun reset() { parents.clear(); rendered.clear() }
    fun checkpoint(): () -> Unit {
        val state = com.tencent.kuikly.a2ui.runtime.A2UIStateCheckpoint()
        state.map(parents); state.map(rendered)
        return state::restore
    }
    fun commit(batch: A2UIProjectionBatch) {
        for (message in batch.messages) {
            when (message.type) {
                A2UIMessageType.CREATE_COMPONENT -> {
                    parents[message.tag] = message.parentTag
                    rendered[message.tag] = message
                }
                A2UIMessageType.UPDATE_COMPONENT -> rendered[message.tag]?.let { previous ->
                    rendered[message.tag] = previous.copy(props = com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.merge(previous.props.orEmpty(), message.props.orEmpty()))
                }
                A2UIMessageType.REMOVE_COMPONENT -> {
                    val removed = mutableSetOf(message.tag)
                    do {
                        val added = parents.filter { (tag, parent) -> parent in removed && tag !in removed }.keys
                        removed.addAll(added)
                    } while (added.isNotEmpty())
                    removed.forEach { parents.remove(it); rendered.remove(it) }
                }
                else -> Unit
            }
        }
    }
}

private val THEME_VISUAL_KEYS = setOf(
    "fontSize", "fontWeight", "fontFamily", "lineHeight", "lineSpacing", "letterSpacing", "fontStyle",
    "textAlign", "textDecoration", "textShadow", "backgroundLinearGradient", "boxShadow", "border", "borderRadius",
    "borderWidth", "borderStyle", "padding", "paddingTop", "paddingBottom", "paddingLeft", "paddingRight",
    "margin", "marginTop", "marginBottom", "marginLeft", "marginRight", "gap", "rowGap", "columnGap",
    "width", "height", "minHeight", "minWidth", "maxHeight", "maxWidth", "opacity", "wrapperBoxShadowView",
    "trackThickness", "thumbSize", "checkBoxSize", "checkBoxCornerRadius", "checkBoxBorderWidth", "__disabled",
    "__theme", "__explicitStyleKeys", "__themeTypographyRole", "__themeRevision",
)

internal fun isThemeVisualProperty(key: String): Boolean = key in THEME_VISUAL_KEYS || key == "color" || key.endsWith("Color", true) || key.startsWith("__featureAutoSize")

private fun containsThemeColor(value: Any?): Boolean = when (value) {
    is Map<*, *> -> if (value.keys.any { it in setOf("@path", "@call") }) false else value.any { (key, child) -> key == "color" || key.toString().endsWith("Color", true) || containsThemeColor(child) }
    is List<*> -> value.any(::containsThemeColor)
    else -> false
}

private fun A2UIComponentProjection.refreshThemeColorTree(raw: Any?, current: Any?, componentId: String?, item: Map<String, Any?>?, path: String): Any? = when (raw) {
    is Map<*, *> -> {
        val existing = (current as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }.orEmpty().toMutableMap()
        for ((key, value) in raw) {
            val name = key.toString()
            if (name == "color" || name.endsWith("Color", true)) existing[name] = resolveThemeProperty(name, value, componentId, item, "$path.$name")
            else if (containsThemeColor(value)) existing[name] = refreshThemeColorTree(value, existing[name], componentId, item, "$path.$name")
        }
        existing
    }
    is List<*> -> raw.mapIndexed { index, value ->
        val existing = (current as? List<*>)?.getOrNull(index)
        if (containsThemeColor(value)) refreshThemeColorTree(value, existing, componentId, item, "$path[$index]") else existing
    }
    else -> current
}

internal fun A2UIComponentProjection.refreshTheme(): List<A2UIMessage> {
    val previous = pendingProperties
    pendingProperties = A2UIProjectionDraft()
    try {
        val output = mutableListOf<A2UIMessage>()
        val idsByTag = idToTag.entries.associate { it.value to it.key }
        val nodes = materialization.snapshot()
        val nodesByTag = nodes.associateBy { it.tag }
        for (node in nodes) {
            val props = mutableMapOf<String, Any?>()
            val nestedVisualKeys = mutableSetOf<String>()
            val renderedId = idsByTag[node.tag]
            val originalId = renderedId?.let(::getOriginalComponentId)
            val definition = originalId?.let { idToOriginalDef[it] }
            if (definition != null) {
                val componentType = definition["component"] as? String ?: continue
                applyThemeDefaults(componentType, props, definition, renderedId)
                val scopePath = renderedId?.let { instanceScopePath[it] }
                @Suppress("UNCHECKED_CAST")
                val item = scopePath?.let { model.read(it.removePrefix("/")) as? Map<String, Any?> }
                val index = scopePath?.substringAfterLast('/')?.toIntOrNull()
                if (index != null) templateIndexStack.addLast(index)
                try {
                    for ((key, value) in definition) {
                        if (key == "styles" && value is Map<*, *>) {
                            for ((styleKey, styleValue) in expandThemeStyles(componentType, value.filterKeys { isThemeVisualProperty(it.toString()) }, renderedId, item)) {
                                props[styleKey] = styleValue
                            }
                            clearThemeDefaultsIfGradient(props, value, definition)
                        } else if (isThemeVisualProperty(key) && !key.startsWith("__")) {
                            props[key] = resolveThemeProperty(key, value, renderedId, item)
                        } else if (key !in bindingSkipKeys() && containsThemeColor(value)) {
                            props[key] = refreshThemeColorTree(value, node.props?.get(key), renderedId, item, key)
                            nestedVisualKeys.add(key)
                        } else if (key !in bindingSkipKeys() && containsThemeColor(node.props?.get(key)) &&
                            (value is A2UIValue.PathBinding || value is Map<*, *> && value.containsKey("@path"))) {
                            val raw = if (item == null) resolveValue(value, renderedId) else resolveValueWithScope(value, item, renderedId)
                            props[key] = refreshThemeColorTree(raw, node.props?.get(key), renderedId, item, key)
                            nestedVisualKeys.add(key)
                        }
                    }
                } finally {
                    if (index != null) templateIndexStack.removeLast()
                }
                if (node.props?.containsKey("margin") != true) props.remove("margin")
                if (componentType == "CheckBox" && node.props?.containsKey("marginRight") == true &&
                    "marginRight" !in ((props["__explicitStyleKeys"] as? Collection<*>) ?: emptyList<Any?>())) {
                    props["marginRight"] = theme.shape("check_box_label_gap")
                }
                if (componentType == "Button") {
                    val disabled = node.props?.get("__disabled") == true
                    props["opacity"] = buttonOpacity(definition, disabled, renderedId)
                    props["__disabled"] = disabled
                }
                val errorTag = idToCheckErrorTag[renderedId]
                val error = errorTag?.let { tag -> nodesByTag[tag]?.props?.get("text") as? String }
                if (!error.isNullOrEmpty() && componentType != "Button") props["border"] = themeBorder("function_red")
            } else {
                props.putAll(auxiliaryThemeProperties(node))
            }
            if (props.isEmpty()) continue
            props["__theme"] = theme
            props["__themeRevision"] = theme.revision
            val old = node.props.orEmpty()
            if ((old["opacity"] as? Number)?.toFloat() == 0f) props.remove("opacity")
            if ((old["height"] as? Number)?.toFloat() == 0f && (old["opacity"] as? Number)?.toFloat() == 0f) {
                props.keys.filter { it == "height" || it == "minHeight" || it.startsWith("padding") || it.startsWith("margin") }.toList().forEach(props::remove)
            }
            props.keys.filter { !isThemeVisualProperty(it) && it !in nestedVisualKeys && it != "__themeRevision" && it != "__themeTypographyRole" }.toList().forEach(props::remove)
            finalizeThemeProps(props)
            for (key in listOf("boxShadow", "wrapperBoxShadowView", "border", "backgroundColor", "backgroundLinearGradient", "textShadow", "fontFamily", "letterSpacing")) {
                if (key in old && key !in props) props[key] = null
            }
            val componentType = definition?.get("component") as? String
            val visualProps = when {
                componentType == "ChoicePicker" -> props - A2UIComponentSpecs.sizeStyleKeys
                renderedId != null && componentType != null &&
                    (componentType == "CheckBox" || A2UIComponentSpecs.sizesApplyToInnerControl(componentType)) ->
                    liveControlProps(renderedId, props).filterKeys { it in props }
                else -> props
            }
            output.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT, surfaceId = currentSurfaceId,
                tag = node.tag, viewName = node.viewName, props = visualProps))
        }
        return output
    } finally {
        pendingProperties = previous
    }
}

internal fun A2UIComponentProjection.auxiliaryThemeProperties(node: A2UIMessage): Map<String, Any?> {
    val kind = tagToComponentName[node.tag]
    if (node.tag in idToCheckErrorTag.values) return errorThemeProps()
    val labelId = idToFieldLabelTag.entries.firstOrNull { it.value == node.tag }?.key
    if (labelId != null) {
        return if (idToOriginalDef[getOriginalComponentId(labelId)]?.get("component") == "CheckBox") textThemeProps("Body")
            else fieldLabelThemeProps("").filterKeys { it != "text" }
    }
    if (kind == "__ChoicePickerSearch") return choiceSearchThemeProps()
    if (kind == "__TabsHeaderRow") return buildTabTrackProps()
    for ((id, headers) in tabsHeaderTags) {
        val index = headers.indexOfFirst { node.tag in it..(it + 2) }
        if (index >= 0) {
            val selected = index == interactions.selectedTab(id)
            return when (node.tag - headers[index]) {
                0 -> buildTabHeaderProps(selected)
                1 -> buildTabHeaderTextProps("", selected).filterKeys { it != "text" }
                else -> buildTabUnderlineProps(selected)
            }
        }
    }
    for ((id, chips) in choicePickerChipTags) {
        val index = chips.indexOfFirst { node.tag in it..(it + if (choicePickerDisplayStyles[id] == "checkbox") 2 else 1) }
        if (index >= 0) {
            val definition = idToOriginalDef[getOriginalComponentId(id)].orEmpty()
            val path = getChoicePickerBindingPath(id)
            val value = path?.let(model::read) ?: choicePickerResolvedSelections[id] ?: definition["value"]
            val selected = when (value) {
                is List<*> -> choicePickerChipValues[id]?.getOrNull(index) in value.map { it.toString() }
                is String -> choicePickerChipValues[id]?.getOrNull(index) == value
                else -> false
            }
            val checkbox = choicePickerDisplayStyles[id] == "checkbox"
            return when (node.tag - chips[index]) {
                0 -> if (checkbox) buildCheckboxOptionRowProps(selected) else buildChoiceChipProps(selected)
                1 -> if (checkbox) choiceIconThemeProps(selected) else buildChoiceChipTextProps("", selected).filterKeys { it != "text" }
                else -> textThemeProps("Label") + mapOf("color" to theme.color("choice_unselected_title"))
            }
        }
    }
    for ((id, tags) in modalOverlayTags) {
        val index = tags.indexOfFirst { it.first == node.tag }
        if (index in 1..4) return when (index) {
            1 -> modalBackdropThemeProps()
            2 -> modalDialogThemeProps(id)
            4 -> modalCloseThemeProps()
            else -> mapOf("__theme" to theme)
        }
    }
    val role = node.props?.get("__themeTypographyRole") as? String
    if (role != null) return textThemeProps(role)
    if (kind == "Text") return textThemeProps("Body")
    if (node.props?.containsKey("margin") == true) {
        val owner = idToTag.entries.firstOrNull { materialization.parentOf(it.value) == node.tag }?.key
        val definition = owner?.let { idToOriginalDef[getOriginalComponentId(it)] }.orEmpty()
        val explicit = (definition["styles"] as? Map<*, *>)?.get("margin") ?: definition["margin"]
        val parentId = owner?.let { childToParentCache[it] ?: getOriginalParentId(it) }
        val parentType = parentId?.let { idToOriginalDef[getOriginalComponentId(it)]?.get("component") }
        val margin = if (explicit != null) resolveThemeProperty("margin", explicit, owner)
            else if (parentType == "Card" || parentType == "Button") 0f else theme.shape("leaf_margin")
        return mapOf("margin" to margin, "__theme" to theme)
    }
    return mapOf("__theme" to theme)
}

internal fun A2UIComponentProjection.commitBatch(batch: A2UIProjectionBatch): List<A2UIMessage> {
    val renewedTokens = releaseDetachedInstances(batch.messages)
    val patch = com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch
    val messages = batch.messages.map { message ->
        val prepared = if (message.type == A2UIMessageType.CREATE_COMPONENT || message.type == A2UIMessageType.UPDATE_COMPONENT) {
            val themed = message.props.orEmpty() + mapOf("__theme" to theme, "__themeRevision" to theme.revision)
            val tokens = renewedTokens[message.tag]
            val props = if (tokens == null) themed else themed + mapOf("__a2uiBindingTokens" to tokens)
            val previous = materialization.propertiesOf(message.tag)
            message.copy(props = when {
                message.type == A2UIMessageType.CREATE_COMPONENT -> patch.values(props)
                props[patch.FULL_SNAPSHOT] == true -> patch.fromSnapshot(previous, props)
                else -> props
            })
        } else message
        materialization.commit(A2UIProjectionBatch(listOf(prepared)))
        prepared
    }
    val ids = idToTag.filterValues { materialization.contains(it) }
    val rendered = materialization.snapshot().associateBy { it.tag }
    for ((id, tag) in ids) {
        val original = getOriginalComponentId(id)
        val scope = instanceScopePath[id]
        lifecycle.acquire(id, com.tencent.kuikly.a2ui.runtime.A2UIInstanceIdentity(
            tagToComponentName[tag].orEmpty(), idToOriginalDef[original]?.let(::resolveComponentCatalogId), rendered[tag]?.parentTag, scope,
            null, scope?.let { model.read(it) }, tag))
    }
    lifecycle.retain(ids.keys)
    val groups = (childListBindings.values + modalInstanceBindings.values).associateBy { it.materializationOwner }
    groups.forEach { (id, binding) -> templates.own(id, com.tencent.kuikly.a2ui.runtime.A2UITemplateMaterialization(
        binding.generatedInstanceIds, binding.lastInstancesByIndex, binding.lastItemSnapshots,
        { binding.templateInputSnapshot }, { binding.templateInputSnapshot = it })) }
    templates.retain(groups.keys)
    return messages
}
