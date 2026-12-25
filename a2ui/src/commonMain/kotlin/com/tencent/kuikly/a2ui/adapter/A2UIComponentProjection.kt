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


internal class A2UIComponentProjection(
    internal val model: A2UISurfaceModel,
    internal val decoder: A2UIProtocolDecoder,
    internal val values: A2UIValueEngine,
    internal val reactive: A2UIReactiveEngine,
    internal val interactions: A2UIInteractionState,
    internal val catalogs: com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry,
    internal val lifecycle: com.tencent.kuikly.a2ui.runtime.A2UIInstanceLifecycle = com.tencent.kuikly.a2ui.runtime.A2UIInstanceLifecycle(),
    internal val templates: com.tencent.kuikly.a2ui.runtime.A2UITemplateMaterializations = com.tencent.kuikly.a2ui.runtime.A2UITemplateMaterializations(),
) {
    internal val idToOriginalDef get() = model.definitions
    internal val originalChildToParent get() = model.originalParents
    internal val childToParentCache get() = model.currentParents
    internal val componentVariantCache get() = model.variants
    internal val componentCatalogIds get() = model.componentCatalogs
    internal val dataModel get() = model.data
    internal val _protocolVersion get() = decoder.protocolVersion
    internal val strictV10 get() = decoder.strictV10
    internal var currentSurfaceId: String
        get() = model.surfaceId
        set(value) { model.surfaceId = value }
    internal var currentCatalogId: String?
        get() = model.catalogId
        set(value) { model.catalogId = value }
    internal val theme get() = model.theme
    internal var primaryColor: String
        get() = theme.color("brand_primary")
        set(value) {
            val color = if (value.startsWith("#")) value else theme.resolveColor(value)
            theme.patch("""{"colors":{"brand_primary":{"light":"$color","dark":"$color"}}}""")
        }
    internal var sendDataModel: Boolean
        get() = model.sendDataModel
        set(value) { model.sendDataModel = value }

    internal var pendingProperties: A2UIProjectionDraft? = null
    internal val materialization = A2UIMaterializationState()
    internal val customBindings = A2UICustomPropertyBindings()
    private var evaluationItem: Map<String, Any?>? = null
    private var evaluationScopePath: String = ""

    internal fun <T> withEvaluationScope(instanceId: String?, item: Map<String, Any?>?, scopePath: String, block: () -> T): T {
        val previousItem = evaluationItem
        val previousScope = evaluationScopePath
        val currentScope = scopePath.ifEmpty { instanceId?.let { instanceScopePath[it] }.orEmpty() }
        val index = if (item != null) com.tencent.kuikly.a2ui.runtime.A2UITemplateSemantics.scopeIndex(currentScope) else null
        evaluationItem = item
        evaluationScopePath = currentScope
        if (index != null) templateIndexStack.addLast(index)
        try {
            return block()
        } finally {
            if (index != null) templateIndexStack.removeLast()
            evaluationItem = previousItem
            evaluationScopePath = previousScope
        }
    }

    internal fun tabCount(id: String): Int? = tabsDefinitions[id]?.size
    internal fun modalContentId(id: String): String? = modalDefinitions[id]?.contentId
    internal fun isMaterialized(id: String): Boolean = idToTag[id]?.let(materialization::contains) == true

    internal fun context(item: Map<String, Any?>? = null): A2UIEvaluationContext {
        val initial = pendingProperties?.initialValues.orEmpty()
        val data = if (initial.isEmpty()) model.data else model.data + initial
        return A2UIEvaluationContext(data, item ?: evaluationItem, currentTemplateIndex, model.catalogId, surfaceId = model.surfaceId)
    }

    private fun registerValueDependencies(value: Any?, componentId: String, scopePath: String) {
        val dependencies = values.dependencies(value)
        val absolutePaths = dependencies.paths.mapTo(linkedSetOf()) { A2UIDataPath.resolveScopedPath(it, scopePath) }
        val definition = idToOriginalDef[componentId]
        val componentType = idToTag[componentId]?.let { tagToComponentName[it] } ?: definition?.get("component") as? String
        val catalogId = if (componentType != null) catalogs.resolve(componentCatalogIds[componentId], model.catalogId, _protocolVersion) else null
        val ordinaryBasic = scopePath.isEmpty() && componentId !in instanceScopePath && componentType != null && componentType in BASIC_COMPONENTS &&
            catalogId != null && !com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry.usesNativeCustomView(catalogId, componentType) &&
            com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(catalogId, componentType) == null
        val rootPaths = absolutePaths.mapTo(linkedSetOf()) { path ->
            if (path == "/") path else "/${path.removePrefix("/").substringBefore('/')}"
        }
        val paths = if (ordinaryBasic) rootPaths else absolutePaths
        val functions = if (dependencies.containsCall) absolutePaths + paths + "__a2uiFunction__" else emptySet()
        val draft = pendingProperties
        if (draft == null) {
            paths.forEach { reactive.registerPath(componentId, it) }
            functions.forEach { reactive.registerFunction(componentId, it) }
        } else {
            draft.pathDependencies.getOrPut(componentId) { linkedSetOf() }.addAll(paths)
            draft.functionDependencies.getOrPut(componentId) { linkedSetOf() }.addAll(functions)
        }
    }

    internal fun resolveValue(value: Any?, componentId: String? = null): Any? {
        if (componentId != null) registerValueDependencies(value, componentId, evaluationScopePath)
        return values.evaluate(value, context(), false).value
    }

    internal fun resolveValueWithScope(value: Any?, item: Map<String, Any?>, instanceId: String?): Any? {
        if (instanceId != null) registerValueDependencies(value, instanceId, instanceScopePath[instanceId] ?: evaluationScopePath)
        return values.evaluate(value, context(item), false).value
    }

    internal fun resolveRelativePath(path: String, item: Map<String, Any?>): Any? =
        A2UIEvaluationWorker(context(item), decoder, values.customFunctionInvoker, values).resolveRelativePath(path, item)

    internal fun evaluateFunctionCall(call: Map<*, *>): String? = values.function(call, context())

    internal fun resolveNestedDataPath(key: String): Any? = model.read(key)
    internal fun setNestedDataPath(key: String, value: Any?) {
        model.write(key, value, A2UIUpdateOrigin.WIRE)
    }
    internal fun getRootDataKey(key: String) = A2UIDataPath.getRootDataKey(key)
    internal fun readPathKey(map: Map<*, *>) = decoder.readPathKey(map)
    internal fun readCallKey(map: Map<*, *>) = decoder.readCallKey(map)
    internal fun readChecksKey(map: Map<*, *>) = decoder.readChecksKey(map)
    internal fun readAccessibilityKey(map: Map<*, *>) = decoder.readAccessibilityKey(map)
    internal fun readMixinKey(map: Map<*, *>, key: String) = decoder.readMixinKey(map, key)
    internal fun bindingSkipKeys(extra: Set<String> = emptySet()) = decoder.bindingSkipKeys(extra)
    internal fun unescapeAtKeysDeep(value: Any?) = decoder.unescapeAtKeysDeep(value)
    internal fun extractDataPaths(value: Any?): Set<String> = values.paths(value)
    internal fun resolveComponentCatalogId(map: Map<*, *>): String? {
        val explicit = readMixinKey(map, "catalogId")
        return catalogs.resolve(explicit, model.catalogId, _protocolVersion)
    }

    internal fun hasComponentImplementation(catalogId: String, componentType: String): Boolean =
        catalogs.supportsComponent(catalogId, componentType) && catalogs.hasComponentImplementation(catalogId, componentType)

    internal fun writableProperties(catalogId: String, componentType: String): Map<String, String> {
        val extension = com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(catalogId, componentType)
        if (extension != null) return extension.writableProperties
        val native = com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
        return if (native.usesNativeCustomView(catalogId, componentType)) native.writableProperties(catalogId, componentType)
            else emptyMap()
    }

    internal fun resolveViewName(componentType: String, componentId: String): String {
        val selected = catalogs.resolve(componentCatalogIds[componentId], model.catalogId, _protocolVersion)
        com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(selected, componentType)?.let { return it.viewName }
        com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry.lookupCatalog(selected, componentType)?.let { return it }
        require(hasComponentImplementation(selected, componentType)) { "Component '$componentType' has no implementation in '$selected'" }
        return if (componentType == "TextField") A2UIComponentMapper.mapTextFieldViewName(componentVariantCache[componentId])
        else A2UIComponentMapper.mapComponentName(componentType)
    }

    private val BASIC_COMPONENTS = com.tencent.kuikly.a2ui.capability.A2UIStandardCatalog.components

    internal fun registerChecks(id: String, checks: List<*>) {
        val scopePath = instanceScopePath[id] ?: evaluationScopePath
        val paths = checks.filterIsInstance<Map<*, *>>().flatMap { extractDataPaths(it["condition"]) }
            .mapTo(linkedSetOf()) { A2UIDataPath.resolveScopedPath(it, scopePath) }
        val draft = pendingProperties
        if (draft == null) {
            reactive.registerChecks(id, checks, paths)
        } else {
            @Suppress("UNCHECKED_CAST")
            val rules = checks.filterIsInstance<Map<*, *>>().map { it as Map<String, Any?> }
            if (rules.isNotEmpty()) draft.checks[id] = A2UICheckRegistration(rules, paths)
        }
    }
    internal fun evaluateChecksForComponent(id: String): ValidationResult {
        val rules = pendingProperties?.checks?.get(id)?.rules ?: reactive.checksFor(id)
        val scopePath = instanceScopePath[id]
        @Suppress("UNCHECKED_CAST")
        val item = scopePath?.let { model.read(it) as? Map<String, Any?> } ?: evaluationItem
        val index = scopePath?.substringAfterLast('/')?.toIntOrNull() ?: currentTemplateIndex
        val evaluationContext = context(item).copy(index = index)
        return com.tencent.kuikly.a2ui.runtime.A2UIValidationEngine.evaluate(rules, true,
            { it["message"] as? String ?: "Invalid value" },
            { condition, fallback -> values.checkResult(values.scoped(condition, scopePath ?: evaluationScopePath), evaluationContext, fallback) }
        ).legacy()
    }

    internal fun checkpoint(): () -> Unit {
        val state = com.tencent.kuikly.a2ui.runtime.A2UIStateCheckpoint()
        state.map(idToTag); state.map(tagToComponentName); state.map(idToChildren)
        state.map(idToCheckErrorTag); state.map(idToCheckWrapperTag); state.map(idToFieldLabelTag); state.map(idToFieldLabelSpec)
        state.map(choicePickerChipTags); state.map(choicePickerChipValues); state.map(choicePickerChipLabels)
        state.map(choicePickerDisplayStyles); state.map(choicePickerVariants); state.map(choicePickerFilterInputTag)
        state.map(choicePickerFilters); state.map(choicePickerLocalSelections); state.map(choicePickerResolvedSelections)
        state.map(compositeChildTags)
        state.map(modalInstanceBindings); state.map(modalInstanceContentPaths)
        state.map(tabsDefinitions); state.map(tabsHeaderTags); state.map(tabsContentWrapperTags)
        state.map(modalDefinitions); state.map(modalTriggerToId); state.collection(modalDeferredIds)
        state.map(modalOverlayTags) { it.toMutableList() }
        state.map(childListBindings); state.map(instanceScopePath); state.map(lastMaterializedIds)
        state.collection(templateIndexStack)
        (childListBindings.values + modalInstanceBindings.values).distinct().forEach { binding ->
            state.collection(binding.generatedInstanceIds)
            state.map(binding.lastInstancesByIndex) { it.toMutableList() }
            state.map(binding.lastItemSnapshots) { com.tencent.kuikly.a2ui.runtime.copySemanticValue(it) }
            val inputs = binding.templateInputSnapshot
            state.value { binding.templateInputSnapshot = inputs }
        }
        val tag = nextTag; val item = evaluationItem; val scope = evaluationScopePath; val pending = pendingProperties
        val restoreMaterialization = materialization.checkpoint()
        val restoreBindings = customBindings.checkpoint()
        val restoreInteractions = interactions.checkpoint()
        return {
            state.restore(); nextTag = tag; evaluationItem = item; evaluationScopePath = scope; pendingProperties = pending
            restoreMaterialization(); restoreBindings(); restoreInteractions()
        }
    }

    fun reset() {
        idToTag.clear()
        materialization.reset()
        tagToComponentName.clear()
        childListBindings.clear()
        instanceScopePath.clear()
        customBindings.reset()
        reactive.reset()
        idToChildren.clear()
        idToCheckErrorTag.clear()
        idToCheckWrapperTag.clear()
        idToFieldLabelTag.clear()
        idToFieldLabelSpec.clear()
        choicePickerChipTags.clear()
        choicePickerChipValues.clear()
        choicePickerChipLabels.clear()
        choicePickerDisplayStyles.clear()
        choicePickerVariants.clear()
        choicePickerFilterInputTag.clear()
        choicePickerFilters.clear()
        choicePickerLocalSelections.clear()
        choicePickerResolvedSelections.clear()
        compositeChildTags.clear()
        modalInstanceBindings.clear()
        modalInstanceContentPaths.clear()
        tabsDefinitions.clear()
        tabsHeaderTags.clear()
        tabsContentWrapperTags.clear()
        modalDefinitions.clear()
        modalTriggerToId.clear()
        modalDeferredIds.clear()
        modalOverlayTags.clear()
        evaluationItem = null
        evaluationScopePath = ""
        pendingProperties = null
        lastMaterializedIds.clear()
        nextTag = 1
        templateIndexStack.clear()
    }

    private val lastMaterializedIds = mutableMapOf<Int, String>()

    internal fun releaseInstance(instanceId: String, tag: Int) {
        reactive.release(instanceId)
        reactive.release("__childlist__$instanceId")
        customBindings.release(tag)
        interactions.release(tag)
        tagToComponentName.remove(tag)
        idToCheckErrorTag.remove(instanceId)
        idToCheckWrapperTag.remove(instanceId)
        idToFieldLabelTag.remove(instanceId)
        idToFieldLabelSpec.remove(instanceId)
        idToChildren.remove(instanceId)
        compositeChildTags.remove(instanceId)
        choicePickerChipTags.remove(instanceId)
        choicePickerChipValues.remove(instanceId)
        choicePickerChipLabels.remove(instanceId)
        choicePickerDisplayStyles.remove(instanceId)
        choicePickerVariants.remove(instanceId)
        choicePickerFilterInputTag.remove(instanceId)
        choicePickerFilters.remove(instanceId)
        choicePickerLocalSelections.remove(instanceId)
        choicePickerResolvedSelections.remove(instanceId)
        tabsDefinitions.remove(instanceId)
        tabsHeaderTags.remove(instanceId)
        tabsContentWrapperTags.remove(instanceId)
        modalDefinitions.remove(instanceId)
        modalTriggerToId.entries.removeAll { it.key == instanceId || it.value == instanceId }
        modalInstanceBindings.remove(instanceId)
        modalInstanceContentPaths.remove(instanceId)
        interactions.releaseComponent(instanceId)
    }

    internal fun releaseDetachedInstances(messages: List<A2UIMessage>): Map<Int, Map<String, String>> {
        val removed = mutableSetOf<Int>()
        val recreated = mutableSetOf<Int>()
        val parents = materialization.snapshot().associate { it.tag to it.parentTag }.toMutableMap()
        for (message in messages) {
            when (message.type) {
                A2UIMessageType.CREATE_COMPONENT -> {
                    parents[message.tag] = message.parentTag
                    recreated.add(message.tag)
                }
                A2UIMessageType.REMOVE_COMPONENT -> {
                    val detached = mutableSetOf(message.tag)
                    do {
                        val children = parents.filter { (tag, parent) -> parent in detached && tag !in detached }.keys
                        detached.addAll(children)
                    } while (children.isNotEmpty())
                    removed.addAll(detached)
                    detached.forEach { parents.remove(it); recreated.remove(it) }
                }
                else -> Unit
            }
        }
        val renewedTokens = (removed intersect recreated).associateWith { customBindings.renew(it) }.filterValues { it.isNotEmpty() }
        val ids = lastMaterializedIds + idToTag.entries.associate { it.value to it.key }
        for (tag in removed - recreated) {
            val id = ids[tag]
            val replacementTag = id?.let { idToTag[it] }
            if (id != null && (replacementTag == null || replacementTag == tag)) {
                releaseInstance(id, tag)
                instanceScopePath.remove(id)
            } else {
                customBindings.release(tag)
                interactions.release(tag)
                tagToComponentName.remove(tag)
            }
            lastMaterializedIds.remove(tag)
        }
        idToTag.forEach { (id, tag) -> lastMaterializedIds[tag] = id }
        return renewedTokens
    }

    private fun replanLiveProperties(componentId: String, componentType: String, definition: Map<String, Any?>): Map<String, Any?>? {
        val scopePath = instanceScopePath[componentId]
        if (scopePath == null) return commitProperties(planProperties(componentType, definition))
        @Suppress("UNCHECKED_CAST")
        val item = model.read(scopePath) as? Map<String, Any?> ?: return null
        return commitProperties(planProperties(componentType, definition, instanceId = componentId, item = item, scopePath = scopePath))
    }

    internal fun liveControlProps(componentId: String, props: Map<String, Any?>): Map<String, Any?> {
        if (componentId !in idToCheckWrapperTag) return props
        val inner = props.filterKeys { it !in com.tencent.kuikly.a2ui.components.A2UIStyleNormalization.outerControlKeys }.toMutableMap()
        if (idToOriginalDef[getOriginalComponentId(componentId)]?.get("component") == "CheckBox") {
            inner["marginRight"] = if ("marginRight" in ((props["__explicitStyleKeys"] as? Collection<*>) ?: emptyList<Any?>())) {
                props["marginRight"]
            } else theme.shape("check_box_label_gap")
        }
        return inner
    }

    internal fun refreshFieldAccessories(componentId: String, props: Map<String, Any?>): List<A2UIMessage> {
        val output = mutableListOf<A2UIMessage>()
        idToCheckWrapperTag[componentId]?.let { wrapperTag ->
            val outer = props.filterKeys { it in com.tencent.kuikly.a2ui.components.A2UIStyleNormalization.outerControlKeys }
            if (outer.isNotEmpty()) output.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT,
                surfaceId = currentSurfaceId, tag = wrapperTag, viewName = "KRView", props = outer))
        }
        val scope = instanceScopePath[componentId].orEmpty()
        @Suppress("UNCHECKED_CAST")
        val item = if (scope.isEmpty()) null else model.read(scope) as? Map<String, Any?>
        idToFieldLabelTag[componentId]?.let { labelTag ->
            val label = withEvaluationScope(componentId, item, scope) { resolveLabelString(idToFieldLabelSpec[componentId], componentId) }
            output.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT, surfaceId = currentSurfaceId,
                tag = labelTag, viewName = "KRRichTextView", props = mapOf("text" to label)))
        }
        idToCheckErrorTag[componentId]?.let { errorTag ->
            output.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT, surfaceId = currentSurfaceId,
                tag = errorTag, viewName = "KRRichTextView", props = checkErrorTextProps(props["__checkError"] as? String)))
        }
        return output
    }

    private fun requiresLivePlan(componentId: String, componentType: String, definition: Map<String, Any?>): Boolean {
        if (componentId in instanceScopePath || componentType in setOf("TextField", "CheckBox", "Slider", "DateTimeInput")) return true
        val selected = resolveComponentCatalogId(definition) ?: return false
        return com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry.usesNativeCustomView(selected, componentType) ||
            com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(selected, componentType) != null
    }

    /** Map from string component ID to integer tag */
    internal val idToTag = mutableMapOf<String, Int>()

    /** Map from tag to component standard name */
    internal val tagToComponentName = mutableMapOf<Int, String>()

    /** Map from component ID to its current children IDs (for incremental updates) */
    internal val idToChildren = mutableMapOf<String, List<String>>()

    /** Map from component ID to its check error text view tag */
    internal val idToCheckErrorTag = mutableMapOf<String, Int>()

    /** Map from component ID to its check wrapper Column tag */
    internal val idToCheckWrapperTag = mutableMapOf<String, Int>()

    /**
     * Map from component ID to the tag of the persistent label/title Text rendered ABOVE
     * the component (TextField/DateTimeInput `label`, AudioPlayer `description`). Used to
     * refresh the label when its bound data path arrives/changes (the label is not a
     * normal component with its own id, so it is updated explicitly here).
     */
    internal val idToFieldLabelTag = mutableMapOf<String, Int>()

    /** Map from component ID to the original label/title spec (literal or data binding) for [idToFieldLabelTag]. */
    internal val idToFieldLabelSpec = mutableMapOf<String, Any?>()

    /** ChoicePicker: map from component ID to list of chip container tags */
    internal val choicePickerChipTags = mutableMapOf<String, List<Int>>()

    /** ChoicePicker: map from component ID to list of chip option values (parallel to chipTags) */
    internal val choicePickerChipValues = mutableMapOf<String, List<String>>()

    /** ChoicePicker: map from component ID to list of chip option labels (parallel to chipTags) */
    internal val choicePickerChipLabels = mutableMapOf<String, List<String>>()

    /** ChoicePicker: map from component ID to displayStyle ("chips" or "checkbox") */
    internal val choicePickerDisplayStyles = mutableMapOf<String, String>()

    /** ChoicePicker: map from component ID to variant ("mutuallyExclusive" or "multipleSelection") */
    internal val choicePickerVariants = mutableMapOf<String, String>()

    /** ChoicePicker: map from component ID to the filter input tag (when filterable=true) */
    internal val choicePickerFilterInputTag = mutableMapOf<String, Int>()
    internal val choicePickerFilters = mutableMapOf<String, String>()
    internal val choicePickerLocalSelections = mutableMapOf<String, Pair<List<String>, List<String>>>()
    internal val choicePickerResolvedSelections = mutableMapOf<String, List<String>>()
    internal val compositeChildTags = mutableMapOf<String, List<Int>>()
    internal val modalInstanceBindings = mutableMapOf<String, ChildListBinding>()
    internal val modalInstanceContentPaths = mutableMapOf<String, String>()

    /** Tabs: map from Tabs component ID to its tab definitions (title + child ID) */
    internal val tabsDefinitions = mutableMapOf<String, List<TabDefinition>>()

    /** Tabs: map from Tabs component ID to list of tab header button tags */
    internal val tabsHeaderTags = mutableMapOf<String, List<Int>>()

    /** Tabs: map from Tabs component ID to list of content wrapper tags (one per tab) */
    internal val tabsContentWrapperTags = mutableMapOf<String, List<Int>>()

    /** Modal: map from Modal component ID to its definition (trigger + content IDs) */
    internal val modalDefinitions = mutableMapOf<String, ModalDefinition>()

    /** Modal: map from trigger component ID to the Modal component ID it opens */
    internal val modalTriggerToId = mutableMapOf<String, String>()

    /** Modal: set of component IDs (the content subtree) deferred until the modal opens */
    internal val modalDeferredIds = mutableSetOf<String>()

    /**
     * Modal: map from Modal ID to the list of (tag, parentTag) created for its open
     * overlay, in creation order. Used to tear the overlay down (children first) on close.
     */
    internal val modalOverlayTags = mutableMapOf<String, MutableList<Pair<Int, Int>>>()

    /** ChildList template bindings: parentId -> ChildListBinding(dataPath, templateId) */
    internal val childListBindings = mutableMapOf<String, ChildListBinding>()

    /** Map from generated instance ID to its relative data scope path (e.g., "/events/0") */
    internal val instanceScopePath = mutableMapOf<String, String>()

    /** Next available tag */
    internal var nextTag = 1
    internal val templateIndexStack: ArrayDeque<Int> = ArrayDeque()

    /** Top of [templateIndexStack], or `null` outside any template scope. */
    internal val currentTemplateIndex: Int?
        get() = templateIndexStack.lastOrNull()
    fun refreshBindingValue(change: A2UIDataChange, excludedPathComponents: Set<String> = emptySet()): List<A2UIMessage> {
        val messages = mutableListOf<A2UIMessage>()
        val impact = reactive.impact(change, excludedPathComponents)
        val affectedComponentIds = impact.components + impact.checks.filter { id ->
            val definition = idToOriginalDef[getOriginalComponentId(id)] ?: return@filter false
            val type = definition["component"] as? String ?: return@filter false
            requiresLivePlan(id, type, definition)
        }

        for (compId in affectedComponentIds) {
            val originalDef = idToOriginalDef[getOriginalComponentId(compId)] ?: continue
            val tag = idToTag[compId] ?: continue
            val componentType = originalDef["component"] as? String ?: continue
            if (!materialization.contains(tag)) continue
            if (componentType == "Tabs" || componentType == "ChoicePicker") {
                messages.addAll(refreshComposite(compId, originalDef))
                continue
            }
            if (requiresLivePlan(compId, componentType, originalDef)) {
                val props = replanLiveProperties(compId, componentType, originalDef) ?: continue
                messages.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT, surfaceId = currentSurfaceId,
                    tag = tag, viewName = resolveViewName(componentType, getOriginalComponentId(compId)), props = liveControlProps(compId, props)))
                messages.addAll(refreshFieldAccessories(compId, props))
                continue
            }
            val extension = componentCatalogIds[compId]?.let {
                com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(it, componentType)
            }
            if (extension != null) {
                val props = commitProperties(planProperties(componentType, originalDef))
                messages.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId, tag = tag, viewName = extension.viewName, props = props))
                continue
            }

            // Special handling for ChoicePicker: re-render options with new selection state
            if (componentType == "ChoicePicker" && choicePickerChipTags.containsKey(compId)) {
                val bindingPath = getChoicePickerBindingPath(compId)
                if (bindingPath != null) {
                    val selectedValues = when (val raw = resolveNestedDataPath(bindingPath)) {
                        is List<*> -> raw.map { it.toString() }.toSet()
                        is String -> setOf(raw)
                        else -> emptySet()
                    }
                    val chipTags = choicePickerChipTags[compId] ?: continue
                    val chipValues = choicePickerChipValues[compId] ?: continue
                    val cpDisplayStyle = choicePickerDisplayStyles[compId] ?: "chips"
                    val cpVariant = choicePickerVariants[compId] ?: "mutuallyExclusive"
                    for (i in chipTags.indices) {
                        val chipTag = chipTags[i]
                        val chipValue = chipValues[i]
                        val isSelected = chipValue in selectedValues
                        if (cpDisplayStyle == "checkbox") {
                            // Update icon
                            val icon = getCheckboxIcon(isSelected, cpVariant)
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = currentSurfaceId,
                                tag = chipTag + 1,
                                viewName = "KRRichTextView",
                                props = mapOf(
                                    "text" to icon,
                                    "color" to theme.color(if (isSelected) "choice_selected_bg" else "choice_unselected_border")
                                )
                            ))
                        } else {
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = currentSurfaceId,
                                tag = chipTag,
                                viewName = "KRView",
                                props = buildChoiceChipProps(isSelected).filterKeys { it == "backgroundColor" || it == "border" || it == "__theme" }
                            ))
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = currentSurfaceId,
                                tag = chipTag + 1,
                                viewName = "KRRichTextView",
                                props = buildChoiceChipTextProps("", isSelected).filterKeys { it != "text" }
                            ))
                        }
                    }
                }
                continue
            }

            // Special handling for Tabs: re-resolve bound tab titles and update header text
            if (componentType == "Tabs" && tabsDefinitions.containsKey(compId)) {
                val tabDefs = tabsDefinitions[compId]!!
                val headerTags = tabsHeaderTags[compId]
                val selectedIndex = interactions.selectedTab(compId)
                if (headerTags != null) {
                    for ((tabIndex, tabDef) in tabDefs.withIndex()) {
                        // Only re-resolve if the title has a binding spec (Map with path)
                        if (tabDef.titleSpec is Map<*, *>) {
                            val newTitle = resolveLabelString(tabDef.titleSpec, compId).ifEmpty { "Tab ${tabIndex + 1}" }
                            val isSelected = tabIndex == selectedIndex
                            val headerTag = headerTags[tabIndex]
                            // Text tag is always headerTag + 1 (see switchTab / creation logic)
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = currentSurfaceId,
                                tag = headerTag + 1,
                                viewName = "KRRichTextView",
                                props = buildTabHeaderTextProps(newTitle, isSelected)
                            ))
                        }
                    }
                }
                continue
            }

            val viewName = resolveViewName(componentType, compId)

            val updatedProps = mutableMapOf<String, Any?>()
            val skipKeys = bindingSkipKeys()
            for ((propKey, propValue) in originalDef) {
                if (propKey in skipKeys) continue
                // Kuikly `styles` extension: re-expand on data-model change so
                // path-bound style values (e.g. `styles.color = {path: "/theme/color"}`)
                // refresh in place.
                if (propKey == "styles" && propValue is Map<*, *>) {
                    for ((sk, sv) in expandThemeStyles(componentType, propValue, compId)) {
                        updatedProps[sk] = sv
                    }
                    clearThemeDefaultsIfGradient(updatedProps, propValue, originalDef)
                    continue
                }
                val mapped = A2UIComponentMapper.mapProp(componentType, propKey, propValue)
                if (mapped != null) {
                    val (mappedKey, mappedValue) = mapped
                    if (mappedKey.isNotEmpty()) {
                        val resolved = resolveThemeProperty(mappedKey, mappedValue, compId)
                        updatedProps[mappedKey] = if (mappedKey == "text") resolved?.toString().orEmpty() else resolved
                    }
                }
            }

            if (updatedProps.isNotEmpty()) {
                finalizeThemeProps(updatedProps)
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId,
                    tag = tag,
                    viewName = viewName,
                    props = updatedProps
                ))
            }
        }

        // Re-evaluate checks for components that depend on this data key
        val checksAffectedIds = impact.checks

        for (compId in checksAffectedIds) {
            val originalDef = idToOriginalDef[getOriginalComponentId(compId)] ?: continue
            val componentType = originalDef["component"] as? String ?: continue
            if (requiresLivePlan(compId, componentType, originalDef)) continue
            // PR-5: evaluateChecksForComponent now returns a structured
            // ValidationResult; existing downstream code only needs the
            // user-facing message, which keeps the `String?` null-means-pass
            // contract the Button / error-text props expect.
            val errorMessage = evaluateChecksForComponent(compId).errorMessage

            if (componentType == "Button") {
                // Button: toggle the dispatch guard, dim the button, and show/hide
                // the inline hint text. Per A2UI spec a failing button is disabled.
                val btnTag = idToTag[compId]
                if (btnTag != null) interactions.setDisabled(btnTag, errorMessage != null)
                idToCheckErrorTag[compId]?.let { errorTag ->
                    messages.add(A2UIMessage(
                        type = A2UIMessageType.UPDATE_COMPONENT,
                        surfaceId = currentSurfaceId,
                        tag = errorTag,
                        viewName = "KRRichTextView",
                        props = checkErrorTextProps(errorMessage)
                    ))
                }
                if (btnTag != null) {
                    val disabled = errorMessage != null
                    val visualProps = mapOf<String, Any?>(
                        "opacity" to buttonOpacity(originalDef, disabled, compId),
                        "__disabled" to disabled,
                        "touchEnable" to if (disabled) 0 else 1
                    )
                    val existingMsg = messages.find { it.tag == btnTag && it.type == A2UIMessageType.UPDATE_COMPONENT }
                    if (existingMsg != null) {
                        val mutableProps = existingMsg.props?.toMutableMap() ?: mutableMapOf()
                        mutableProps.putAll(visualProps)
                        val idx = messages.indexOf(existingMsg)
                        messages[idx] = existingMsg.copy(props = mutableProps)
                    } else {
                        messages.add(A2UIMessage(
                            type = A2UIMessageType.UPDATE_COMPONENT,
                            surfaceId = currentSurfaceId,
                            tag = btnTag,
                            viewName = resolveViewName(componentType, compId),
                            props = visualProps
                        ))
                    }
                }
            } else {
                // TextField/Input: update the error text component and border
                val errorTag = idToCheckErrorTag[compId]
                val compTag = idToTag[compId]
                if (errorTag != null) {
                    // Update error text component
                    val errorProps = mutableMapOf<String, Any?>()
                    if (errorMessage != null) {
                        errorProps["text"] = errorMessage
                        errorProps["height"] = Float.NaN // auto height
                        errorProps["opacity"] = 1f
                    } else {
                        errorProps["text"] = ""
                        errorProps["height"] = 0f
                        errorProps["opacity"] = 0f
                    }
                    messages.add(A2UIMessage(
                        type = A2UIMessageType.UPDATE_COMPONENT,
                        surfaceId = currentSurfaceId,
                        tag = errorTag,
                        viewName = "KRRichTextView",
                        props = errorProps
                    ))
                }
                // Update TextField border
                if (compTag != null) {
                    if (compId in affectedComponentIds) {
                        val existingMsg = messages.find { it.tag == compTag && it.type == A2UIMessageType.UPDATE_COMPONENT }
                        if (existingMsg != null) {
                            val mutableProps = existingMsg.props?.toMutableMap() ?: mutableMapOf()
                mutableProps["border"] = themeBorder(if (errorMessage != null) "function_red" else "input_border")
                            mutableProps.remove("__checkError") // No longer needed
                            val idx = messages.indexOf(existingMsg)
                            messages[idx] = existingMsg.copy(props = mutableProps)
                        }
                    } else {
                        val viewName = resolveViewName(componentType, compId)
                        messages.add(A2UIMessage(
                            type = A2UIMessageType.UPDATE_COMPONENT,
                            surfaceId = currentSurfaceId,
                            tag = compTag,
                            viewName = viewName,
                            props = mapOf("border" to themeBorder(if (errorMessage != null) "function_red" else "input_border"))
                        ))
                    }
                }
            }
        }

        return messages
    }
    internal fun handleCreateSurface(data: Map<String, Any?>): List<A2UIMessage> {
        val surfaceId = data["surfaceId"] as? String ?: return emptyList()
        val catalogId = data["catalogId"] as? String
        require(currentSurfaceId.isEmpty()) { "INTEGRITY_ERROR: surface '$currentSurfaceId' already exists" }
        if (catalogId != null) catalogs.resolve(catalogId, null, _protocolVersion)
        val inlineGraph = (data["components"] as? List<*>)?.let {
            buildComponentGraph(it, defaultCatalogId = catalogId, existingDefinitions = emptyMap())
        }
        currentSurfaceId = surfaceId
        sendDataModel = data["sendDataModel"] as? Boolean ?: false
        currentCatalogId = catalogId
        @Suppress("UNCHECKED_CAST")
        model.metadata = com.tencent.kuikly.a2ui.runtime.copySemanticMap(data["metadata"] as? Map<String, Any?> ?: emptyMap())
        model.clearCatalogs()

        // Emit the CREATE_SURFACE message first so downstream consumers
        // see the surface before any updateComponents/updateDataModel.
        val messages = mutableListOf(
            A2UIMessage(
                type = A2UIMessageType.CREATE_SURFACE,
                surfaceId = surfaceId,
                config = A2UISurfaceConfig(
                    width = 0f, // Will be set by the platform layer
                    height = 0f,
                    incrementalRender = true,
                    catalogId = catalogId
                )
            )
        )

        val inlineDataModel = data["dataModel"]
        if (inlineDataModel != null) {
            val wrapped = mapOf<String, Any?>(
                "surfaceId" to surfaceId,
                "path" to "/",
                "value" to inlineDataModel
            )
            messages.addAll(handleUpdateDataModel(wrapped))
        }

        val inlineComponents = data["components"]
        if (inlineComponents is List<*>) {
            val wrapped = mapOf<String, Any?>(
                "surfaceId" to surfaceId,
                "components" to inlineComponents
            )
            messages.addAll(handleUpdateComponents(wrapped, inlineGraph))
        }

        return messages
    }
    internal fun handleUpdateDataModel(data: Map<String, Any?>, pendingOutput: List<A2UIMessage> = emptyList()): List<A2UIMessage> {
        val surfaceId = data["surfaceId"] as? String ?: currentSurfaceId
        // NOTE(v1.0): `updateDataModel` envelope keeps bare `path` / `value` /
        //   `surfaceId` field names in v1.0 — the `@`-prefix rename only
        //   applies to in-document DataBinding / FunctionCall mixin keys,
        //   NOT to top-level envelope fields. Do not route this through
        //   readPathKey().
        val path = data["path"] as? String

        require(data.containsKey("value")) { "updateDataModel requires value; null explicitly deletes the path" }

        // Per A2UI protocol, `value` can be any JSON type (string / number / boolean /
        // array / object). Keep it as Any? here and only narrow to Map where the
        // full-replace semantics require it.
        // Unescape literal @@-prefixed keys throughout the data model.
        val value: Any? = unescapeAtKeysDeep(data["value"])
        @Suppress("UNCHECKED_CAST")
        val valueAsMap = value as? Map<String, Any?>

        // v1.0 delete signal: `value: null` at a specific path means
        // "remove this leaf and notify downstream". We detect it here so
        // the UPDATE_DATA emit branch below can propagate the deletion.
        val isDeleteSignal = path != null && value == null

        // Per protocol: if path is omitted or "/", replace entire data model
        // If path is specified, update at that path
        if (path == null || path == "/") {
            require(value == null || valueAsMap != null) { "The data model root must be an object or null" }
            model.replaceData(valueAsMap ?: emptyMap(), A2UIUpdateOrigin.WIRE)
        } else {
            // Update at specific path (e.g., "/user/firstName" -> nested update).
            // value may be any JSON type; setNestedDataPath supports arbitrary leaf values.
            // A null value removes the leaf (see setNestedDataPath KDoc) — this is
            // also how the v1.0 delete signal is realised.
            val key = path.removePrefix("/")
            // Write into the nested Map structure so resolveNestedDataPath() can
            // read the value back (handles both single-segment and nested keys).
            setNestedDataPath(key, value)
        }

        val messages = mutableListOf<A2UIMessage>()

        // Emit UPDATE_DATA message for the dispatcher's binding mechanism.
        // For full-replace, forward the original Map. For partial upsert, wrap the
        // written value under its path key so downstream consumers see a Map too.
        // For v1.0 delete (value == null at a specific path) we still emit an
        // UPDATE_DATA carrying `{pathKey -> null}` so dependents re-resolve
        // bindings and ChildLists shrink correctly.
        if (valueAsMap != null) {
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_DATA,
                surfaceId = surfaceId,
                data = valueAsMap
            ))
        } else if (path != null && value != null) {
            val pathKey = path.removePrefix("/")
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_DATA,
                surfaceId = surfaceId,
                data = mapOf(pathKey to value)
            ))
        } else if (isDeleteSignal) {
            val pathKey = path!!.removePrefix("/")
            messages.add(A2UIMessage(
                type = A2UIMessageType.UPDATE_DATA,
                surfaceId = surfaceId,
                data = mapOf(pathKey to null)
            ))
        }

        // Expand ChildList template bindings that depend on changed data
        messages.addAll(reconcileChildLists(surfaceId, pendingOutput))

        // Re-evaluate bindings that depend on changed keys
        val changedKeys = if (path != null && path != "/") setOf(A2UIDataPath.resolveScopedPath(path))
            else setOf("/")
        val impact = reactive.impact(A2UIDataChange(changedKeys.toSet(), A2UIUpdateOrigin.WIRE))
        val affectedComponentIds = impact.components + impact.checks.filter { id ->
            val definition = idToOriginalDef[getOriginalComponentId(id)] ?: return@filter false
            val type = definition["component"] as? String ?: return@filter false
            requiresLivePlan(id, type, definition)
        }

        for (compId in affectedComponentIds) {
            val originalDef = idToOriginalDef[getOriginalComponentId(compId)] ?: continue
            val tag = idToTag[compId] ?: continue
            val componentType = originalDef["component"] as? String ?: continue
            if (!materialization.contains(tag)) continue
            if (componentType == "Tabs" || componentType == "ChoicePicker") {
                messages.addAll(refreshComposite(compId, originalDef))
                continue
            }
            if (requiresLivePlan(compId, componentType, originalDef)) {
                val props = replanLiveProperties(compId, componentType, originalDef) ?: continue
                messages.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT, surfaceId = currentSurfaceId,
                    tag = tag, viewName = resolveViewName(componentType, getOriginalComponentId(compId)), props = liveControlProps(compId, props)))
                messages.addAll(refreshFieldAccessories(compId, props))
                continue
            }
            val extension = componentCatalogIds[compId]?.let {
                com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(it, componentType)
            }
            if (extension != null) {
                val props = commitProperties(planProperties(componentType, originalDef))
                messages.add(A2UIMessage(type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = currentSurfaceId, tag = tag, viewName = extension.viewName, props = props))
                continue
            }

            // Special handling for ChoicePicker: re-render options with new selection state
            if (componentType == "ChoicePicker" && choicePickerChipTags.containsKey(compId)) {
                val bindingPath = getChoicePickerBindingPath(compId)
                if (bindingPath != null) {
                    val selectedValues = when (val raw = resolveNestedDataPath(bindingPath)) {
                        is List<*> -> raw.map { it.toString() }.toSet()
                        is String -> setOf(raw)
                        else -> emptySet()
                    }
                    val chipTags = choicePickerChipTags[compId] ?: continue
                    val chipValues = choicePickerChipValues[compId] ?: continue
                    val cpDisplayStyle = choicePickerDisplayStyles[compId] ?: "chips"
                    val cpVariant = choicePickerVariants[compId] ?: "mutuallyExclusive"
                    for (i in chipTags.indices) {
                        val chipTag = chipTags[i]
                        val chipValue = chipValues[i]
                        val isSelected = chipValue in selectedValues
                        if (cpDisplayStyle == "checkbox") {
                            val icon = getCheckboxIcon(isSelected, cpVariant)
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = surfaceId,
                                tag = chipTag + 1,
                                viewName = "KRRichTextView",
                                props = mapOf(
                                    "text" to icon,
                                    "color" to theme.color(if (isSelected) "choice_selected_bg" else "choice_unselected_border")
                                )
                            ))
                        } else {
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = surfaceId,
                                tag = chipTag,
                                viewName = "KRView",
                                props = buildChoiceChipProps(isSelected).filterKeys { it == "backgroundColor" || it == "border" || it == "__theme" }
                            ))
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = surfaceId,
                                tag = chipTag + 1,
                                viewName = "KRRichTextView",
                                props = buildChoiceChipTextProps("", isSelected).filterKeys { it != "text" }
                            ))
                        }
                    }
                }
                continue
            }

            // Special handling for Tabs: re-resolve bound tab titles and update header text
            if (componentType == "Tabs" && tabsDefinitions.containsKey(compId)) {
                val tabDefs = tabsDefinitions[compId]!!
                val headerTags = tabsHeaderTags[compId]
                val selectedIndex = interactions.selectedTab(compId)
                if (headerTags != null) {
                    for ((tabIndex, tabDef) in tabDefs.withIndex()) {
                        // Only re-resolve if the title has a binding spec (Map with path)
                        if (tabDef.titleSpec is Map<*, *>) {
                            val newTitle = resolveLabelString(tabDef.titleSpec, compId).ifEmpty { "Tab ${tabIndex + 1}" }
                            val isSelected = tabIndex == selectedIndex
                            val headerTag = headerTags[tabIndex]
                            // Text tag is always headerTag + 1 (see switchTab / creation logic)
                            messages.add(A2UIMessage(
                                type = A2UIMessageType.UPDATE_COMPONENT,
                                surfaceId = surfaceId,
                                tag = headerTag + 1,
                                viewName = "KRRichTextView",
                                props = buildTabHeaderTextProps(newTitle, isSelected)
                            ))
                        }
                    }
                }
                continue
            }

            val viewName = resolveViewName(componentType, compId)

            // Re-evaluate properties that use data bindings (path references and function calls)
            val updatedProps = mutableMapOf<String, Any?>()
            val skipKeys = bindingSkipKeys()
            for ((propKey, propValue) in originalDef) {
                if (propKey in skipKeys) continue
                // Kuikly `styles` extension: re-expand on data-model change.
                if (propKey == "styles" && propValue is Map<*, *>) {
                    for ((sk, sv) in expandThemeStyles(componentType, propValue, compId)) {
                        updatedProps[sk] = sv
                    }
                    clearThemeDefaultsIfGradient(updatedProps, propValue, originalDef)
                    continue
                }
                val mapped = A2UIComponentMapper.mapProp(componentType, propKey, propValue)
                if (mapped != null) {
                    val (mappedKey, mappedValue) = mapped
                    if (mappedKey.isNotEmpty()) {
                        if (mappedKey == "color" || mappedKey.endsWith("Color", true) || mappedKey in setOf("backgroundLinearGradient", "boxShadow", "textShadow", "border")) {
                            updatedProps[mappedKey] = resolveThemeProperty(mappedKey, mappedValue, compId)
                            continue
                        }
                        when (mappedValue) {
                            is A2UIValue.PathBinding -> {
                                // Type-safe path binding - resolve from data model
                                val resolved = resolveNestedDataPath(mappedValue.key)
                                updatedProps[mappedKey] = if (componentType == "Icon" && mappedKey == "text") {
                                    A2UIComponentMapper.resolveIconNameToChar(resolved?.toString().orEmpty())
                                } else if (mappedKey == "text") resolved?.toString().orEmpty() else resolved
                            }
                            is A2UIValue.IconPathBinding -> {
                                // Data-bound Icon name in image mode: resolve the underlying
                                // path to the raw icon name, then translate to a URI via the
                                // registry (with fallback). Always write the result so the
                                // fallback image is applied even when the source name
                                // resolves to null / an empty string.
                                val name = resolveNestedDataPath(mappedValue.binding.key)?.toString()
                                updatedProps[mappedKey] = A2UIIconRegistry.resolveIconUriOrFallback(name)
                            }
                            is A2UIValue.FunctionCall -> {
                                // Type-safe function call - re-evaluate
                                val evaluated = evaluateFunctionCall(mappedValue.definition)
                                if (evaluated != null) {
                                    updatedProps[mappedKey] = evaluated
                                }
                            }
                            is A2UIValue.Literal -> {
                                // Literal values don't need re-evaluation
                            }
                            is Map<*, *> -> {
                                // Legacy Map form (not wrapped in A2UIValue) - handle for backward compatibility
                                val pathRef = (mappedValue as? Map<*, *>)?.get("path") as? String
                                if (pathRef != null) {
                                    val dataKey = pathRef.removePrefix("/")
                                    val resolved = resolveNestedDataPath(dataKey)
                                    if (resolved != null) {
                                        if (componentType == "Icon" && mappedKey == "text") {
                                            updatedProps[mappedKey] = A2UIComponentMapper.resolveIconNameToChar(resolved.toString())
                                        } else {
                                            updatedProps[mappedKey] = resolved
                                        }
                                    }
                                } else {
                                    val evaluated = evaluateFunctionCall(mappedValue)
                                    if (evaluated != null) {
                                        updatedProps[mappedKey] = evaluated
                                    }
                                }
                            }
                            else -> {
                                // Other types don't need re-evaluation
                            }
                        }
                    }
                }
            }

            if (updatedProps.isNotEmpty()) {
                finalizeThemeProps(updatedProps)
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = surfaceId,
                    tag = tag,
                    viewName = viewName,
                    parentTag = -1,
                    index = -1,
                    props = updatedProps
                ))
            }

            // Refresh the persistent label/title Text rendered ABOVE this component when its
            // bound data path changes (e.g. AudioPlayer `description` -> /episodeTitle).
            val labelTag = idToFieldLabelTag[compId]
            if (labelTag != null) {
                val labelText = resolveLabelString(idToFieldLabelSpec[compId], compId)
                messages.add(A2UIMessage(
                    type = A2UIMessageType.UPDATE_COMPONENT,
                    surfaceId = surfaceId,
                    tag = labelTag,
                    viewName = "KRRichTextView",
                    parentTag = -1,
                    index = -1,
                    props = mapOf("text" to labelText)
                ))
            }
        }

        // Re-evaluate checks for components that depend on changed data keys
        val checksAffectedIds = impact.checks

        for (compId in checksAffectedIds) {
            val originalDef = idToOriginalDef[getOriginalComponentId(compId)] ?: continue
            val tag = idToTag[compId] ?: continue
            val componentType = originalDef["component"] as? String ?: continue
            if (requiresLivePlan(compId, componentType, originalDef)) continue
            val viewName = resolveViewName(componentType, compId)

            // PR-5: see note above — only .errorMessage is consumed here.
            val errorMessage = evaluateChecksForComponent(compId).errorMessage

            if (componentType == "Button") {
                // Button: toggle the dispatch guard, dim the button, and show/hide
                // the inline hint text. Per A2UI spec a failing button is disabled.
                interactions.setDisabled(tag, errorMessage != null)
                idToCheckErrorTag[compId]?.let { errorTag ->
                    messages.add(A2UIMessage(
                        type = A2UIMessageType.UPDATE_COMPONENT,
                        surfaceId = surfaceId,
                        tag = errorTag,
                        viewName = "KRRichTextView",
                        parentTag = -1,
                        index = -1,
                        props = checkErrorTextProps(errorMessage)
                    ))
                }
                val disabled = errorMessage != null
                val visualProps = mapOf<String, Any?>(
                    "opacity" to buttonOpacity(originalDef, disabled, compId),
                        "__disabled" to disabled,
                    "touchEnable" to if (disabled) 0 else 1
                )
                val existingMsg = messages.find { it.tag == tag && it.type == A2UIMessageType.UPDATE_COMPONENT }
                if (existingMsg != null) {
                    val mutableProps = existingMsg.props?.toMutableMap() ?: mutableMapOf()
                    mutableProps.putAll(visualProps)
                    val idx = messages.indexOf(existingMsg)
                    messages[idx] = existingMsg.copy(props = mutableProps)
                } else {
                    messages.add(A2UIMessage(
                        type = A2UIMessageType.UPDATE_COMPONENT,
                        surfaceId = surfaceId,
                        tag = tag,
                        viewName = viewName,
                        parentTag = -1,
                        index = -1,
                        props = visualProps
                    ))
                }
            } else {
                // TextField/Input: update the error text component and border
                val errorTag = idToCheckErrorTag[compId]
                if (errorTag != null) {
                    // Update error text component
                    val errorProps = mutableMapOf<String, Any?>()
                    if (errorMessage != null) {
                        errorProps["text"] = errorMessage
                        errorProps["height"] = Float.NaN // auto height
                        errorProps["opacity"] = 1f
                    } else {
                        errorProps["text"] = ""
                        errorProps["height"] = 0f
                        errorProps["opacity"] = 0f
                    }
                    messages.add(A2UIMessage(
                        type = A2UIMessageType.UPDATE_COMPONENT,
                        surfaceId = surfaceId,
                        tag = errorTag,
                        viewName = "KRRichTextView",
                        parentTag = -1,
                        index = -1,
                        props = errorProps
                    ))
                }
                // Update TextField border
                val existingMsg = messages.find { it.tag == tag && it.type == A2UIMessageType.UPDATE_COMPONENT }
                if (existingMsg != null) {
                    val mutableProps = existingMsg.props?.toMutableMap() ?: mutableMapOf()
                mutableProps["border"] = themeBorder(if (errorMessage != null) "function_red" else "input_border")
                    mutableProps.remove("__checkError")
                    val idx = messages.indexOf(existingMsg)
                    messages[idx] = existingMsg.copy(props = mutableProps)
                } else {
                    messages.add(A2UIMessage(
                        type = A2UIMessageType.UPDATE_COMPONENT,
                        surfaceId = surfaceId,
                        tag = tag,
                        viewName = viewName,
                        parentTag = -1,
                        index = -1,
                props = mapOf("border" to themeBorder(if (errorMessage != null) "function_red" else "input_border"))
                    ))
                }
            }
        }

        return messages
    }
}
