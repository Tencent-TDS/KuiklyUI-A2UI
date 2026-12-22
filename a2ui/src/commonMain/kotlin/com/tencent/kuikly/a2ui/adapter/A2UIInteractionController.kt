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

import com.tencent.kuikly.a2ui.protocol.A2UIMessage

internal data class A2UIActionRegistration(
    val value: Any?,
    val componentId: String,
    val scopePath: String = "",
    val templateIndex: Int? = null,
)

internal class A2UIInteractionState {
    private val actions = mutableMapOf<Int, A2UIActionRegistration>()
    private val disabledActions = mutableMapOf<Int, Boolean>()
    private val selectedTabs = mutableMapOf<String, Int>()
    private val openModals = mutableSetOf<String>()
    fun registerAction(tag: Int, action: A2UIActionRegistration) {
        if (action.value == null) actions.remove(tag) else actions[tag] = action
    }
    fun setDisabled(tag: Int, disabled: Boolean) { disabledActions[tag] = disabled }
    fun registration(tag: Int): A2UIActionRegistration? = if (disabledActions[tag] == true) null else actions[tag]
    fun action(tag: Int): Any? = registration(tag)?.value
    fun actionTags(): Set<Int> = actions.keys
    fun selectedTab(id: String): Int = selectedTabs[id] ?: 0
    fun initializeTab(id: String) { selectedTabs.getOrPut(id) { 0 } }
    fun selectTab(id: String, index: Int) { selectedTabs[id] = index }
    fun isModalOpen(id: String): Boolean = id in openModals
    fun setModalOpen(id: String, open: Boolean) {
        if (open) openModals.add(id) else openModals.remove(id)
    }
    fun release(tag: Int) {
        actions.remove(tag)
        disabledActions.remove(tag)
    }
    fun releaseComponent(id: String) {
        selectedTabs.remove(id)
        openModals.remove(id)
    }
    fun reset() {
        actions.clear()
        disabledActions.clear()
        selectedTabs.clear()
        openModals.clear()
    }
}

/** User intent and local state; view identities and visual messages belong to projection. */
internal class A2UIInteractionController(
    private val model: A2UISurfaceModel,
    private val decoder: A2UIProtocolDecoder,
    private val values: A2UIValueEngine,
    private val projection: A2UIComponentProjection,
    private val state: A2UIInteractionState,
    private val clock: () -> Long,
) {
    private fun commit(messages: List<A2UIMessage>): List<A2UIMessage> =
        projection.commitBatch(A2UIProjectionBatch(messages))

    fun reset() = state.reset()

    fun getActionForTag(tag: Int): String? {
        val action = state.action(tag) ?: return null
        val context = A2UIEvaluationContext(model.data, catalogId = model.catalogId, surfaceId = model.surfaceId)
        return A2UIJsonValue.serializeToJson(values.action(action, context))
    }

    fun getDispatchActionForTag(tag: Int): String? {
        val registration = state.registration(tag) ?: return null
        if (model.surfaceId.isEmpty() || !projection.materialization.contains(tag)) return null
        if (projection.idToTag.values.none { it == tag }) return null
        val action = registration.value as? Map<*, *> ?: return null
        val item = if (registration.scopePath.isNotEmpty()) {
            @Suppress("UNCHECKED_CAST")
            (model.read(registration.scopePath.removePrefix("/")) as? Map<String, Any?>) ?: return null
        } else null
        val context = A2UIEvaluationContext(model.data, item, registration.templateIndex, model.catalogId,
            caller = "renderer", userActivated = true, surfaceId = model.surfaceId)
        val functionCall = action["functionCall"] as? Map<*, *>
        if (action.containsKey("functionCall")) {
            if (functionCall == null) return null
            val resolvedCall = values.prepareFunctionAction(functionCall, context) ?: return null
            return A2UIJsonValue.serializeToJson(linkedMapOf("functionCall" to resolvedCall))
        }
        val event = action["event"] as? Map<*, *> ?: action
        val name = event["name"] as? String ?: return null
        val resolvedContext = if (event.containsKey("context")) {
            values.dispatchActionValue(event["context"], context) as? Map<*, *> ?: return null
        } else emptyMap<String, Any?>()
        val userMessage = if (event.containsKey("userMessage")) {
            values.dispatchActionValue(event["userMessage"], context) as? String ?: return null
        } else null
        val payload = linkedMapOf<String, Any?>(
            "name" to name,
            "surfaceId" to model.surfaceId,
            "sourceComponentId" to registration.componentId,
            "timestamp" to formatActionTimestamp(clock()),
            "context" to resolvedContext,
        )
        if (userMessage != null) {
            payload["userMessage"] = userMessage
        }
        return A2UIJsonValue.serializeToJson(linkedMapOf("version" to "1.0", "action" to payload))
    }

    fun getActionTags(): Set<Int> = state.actionTags()

    fun updateDataModelValue(key: String, value: Any?): List<A2UIMessage> {
        val change = model.write(key, value, A2UIUpdateOrigin.BINDING)
        val path = change.paths.firstOrNull().orEmpty()
        val instances = projection.instanceScopePath.filterValues { path.startsWith("$it/") }.keys.toList()
        if (instances.isEmpty()) projection.preserveEditedTemplateSnapshot("", path)
        else instances.forEach { projection.preserveEditedTemplateSnapshot(it, path) }
        return commit(projection.reconcileChildLists(model.surfaceId, emptyList()) + projection.refreshBindingValue(change))
    }

    private fun sameJsonValue(previous: Any?, next: Any?): Boolean = when {
        previous is Number && next is Number -> previous.toDouble() == next.toDouble()
        previous is List<*> && next is List<*> -> previous.size == next.size && previous.indices.all { sameJsonValue(previous[it], next[it]) }
        previous is Map<*, *> && next is Map<*, *> -> previous.keys == next.keys && previous.keys.all { sameJsonValue(previous[it], next[it]) }
        else -> previous == next
    }

    fun getCustomPropertyBindingTokens(tag: Int): Map<String, String> =
        if (model.surfaceId.isNotEmpty() && projection.materialization.contains(tag) && tag in projection.idToTag.values)
            projection.customBindings.tokens(tag) else emptyMap()

    fun updateCustomPropertyValue(tag: Int, property: String, value: Any?, token: String): A2UICustomPropertyUpdate? {
        if (model.surfaceId.isEmpty() || !projection.materialization.contains(tag)) return null
        val instanceId = projection.idToTag.entries.firstOrNull { it.value == tag }?.key ?: return null
        val binding = projection.customBindings.resolve(tag, property, token, value) ?: return null
        if (binding.instanceId != instanceId) return null
        val originalId = projection.getOriginalComponentId(instanceId)
        val definition = model.definitions[originalId] ?: return null
        val componentType = definition["component"] as? String ?: return null
        val catalogId = projection.resolveComponentCatalogId(definition) ?: return null
        if (!projection.hasComponentImplementation(catalogId, componentType)) return null
        if (projection.writableProperties(catalogId, componentType)[property] != binding.type) return null
        val scopePath = projection.instanceScopePath[instanceId]
        if (scopePath != null && model.read(scopePath) !is Map<*, *>) return null
        if (sameJsonValue(model.read(binding.path), value)) return null
        val change = try {
            model.write(binding.path, value, A2UIUpdateOrigin.BINDING)
        } catch (_: IllegalArgumentException) {
            return null
        }
        projection.preserveEditedTemplateSnapshot(instanceId, binding.path)
        val messages = projection.reconcileChildLists(model.surfaceId, emptyList()) + projection.refreshBindingValue(change)
        return A2UICustomPropertyUpdate(binding.path, commit(messages))
    }

    fun updateChoicePickerSelection(componentId: String, selectedValue: String): List<A2UIMessage> {
        if (!projection.isMaterialized(componentId) || selectedValue !in projection.choicePickerChipValues[componentId].orEmpty()) return emptyList()
        val definition = model.definitions[projection.getOriginalComponentId(componentId)] ?: return emptyList()
        val variant = definition["variant"] as? String ?: "mutuallyExclusive"
        val valueSpec = definition["value"]
        val bindingPath = projection.getChoicePickerBindingPath(componentId)
        val effectivePath = bindingPath ?: "__cp_internal_${componentId}"
        val scope = projection.instanceScopePath[componentId].orEmpty()
        @Suppress("UNCHECKED_CAST")
        val item = if (scope.isEmpty()) null else model.read(scope) as? Map<String, Any?>
        val initial = if (bindingPath == null) projection.withEvaluationScope(componentId, item, scope) {
            (projection.resolveValue(valueSpec) as? List<*>)?.filterIsInstance<String>().orEmpty()
        } else emptyList()
        val local = projection.choicePickerLocalSelections[componentId]
        val selection = if (bindingPath == null) {
            if (local?.first == initial) local.second else initial
        } else (model.read(effectivePath) as? List<*>)?.filterIsInstance<String>().orEmpty()
        val updated = when (variant) {
            "mutuallyExclusive" -> if (selectedValue in selection) emptyList() else listOf(selectedValue)
            "multipleSelection" -> if (selectedValue in selection) selection.filter { it != selectedValue }
                else selection + selectedValue
            else -> listOf(selectedValue)
        }
        if (bindingPath == null) projection.choicePickerLocalSelections[componentId] = initial to updated
        else projection.choicePickerLocalSelections.remove(componentId)
        val change = model.write(effectivePath, updated, A2UIUpdateOrigin.CHOICE)
        projection.preserveEditedTemplateSnapshot(componentId, effectivePath)
        val chips = projection.renderChoiceSelection(componentId, updated, null, variant)
        return commit(chips + projection.refreshBindingValue(change, excludedPathComponents = setOf(componentId)))
    }

    fun filterChoicePickerOptions(componentId: String, filterText: String): List<A2UIMessage> =
        commit(projection.filterChoicePickerOptions(componentId, filterText))

    fun switchTab(tabsId: String, newIndex: Int): List<A2UIMessage> {
        val count = projection.tabCount(tabsId) ?: return emptyList()
        if (newIndex == state.selectedTab(tabsId) || newIndex !in 0 until count) return emptyList()
        state.selectTab(tabsId, newIndex)
        return commit(projection.renderTabSelection(tabsId, newIndex))
    }

    fun openModal(modalId: String): List<A2UIMessage> {
        if (state.isModalOpen(modalId)) return emptyList()
        val messages = projection.renderModalOpen(modalId)
        if (messages.isEmpty()) return emptyList()
        state.setModalOpen(modalId, true)
        return commit(messages)
    }

    fun closeModal(modalId: String): List<A2UIMessage> {
        if (!state.isModalOpen(modalId)) return emptyList()
        state.setModalOpen(modalId, false)
        return commit(projection.renderModalClose(modalId))
    }

    fun getChoicePickerIdForChipTag(chipTag: Int): String? = projection.getChoicePickerIdForChipTag(chipTag)
    fun getChoiceOptionValueForChipTag(chipTag: Int): String? = projection.getChoiceOptionValueForChipTag(chipTag)
    fun getChoicePickerBindingPath(componentId: String): String? = projection.getChoicePickerBindingPath(componentId)
    fun getTabsIdForHeaderTag(headerTag: Int): String? = projection.getTabsIdForHeaderTag(headerTag)
    fun getTabIndexForHeaderTag(headerTag: Int): Int = projection.getTabIndexForHeaderTag(headerTag)
    fun getModalIdForTriggerTag(triggerTag: Int): String? = projection.getModalIdForTriggerTag(triggerTag)
}
