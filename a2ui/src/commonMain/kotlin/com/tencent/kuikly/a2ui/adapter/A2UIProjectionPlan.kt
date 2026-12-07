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

import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType

internal data class A2UICheckRegistration(val rules: List<Map<String, Any?>>, val paths: Set<String>)

internal data class A2UIProjectionPlan(
    val props: Map<String, Any?>,
    val pathDependencies: Map<String, Set<String>>,
    val functionDependencies: Map<String, Set<String>>,
    val definitions: Map<String, Map<String, Any?>>,
    val actions: Map<Int, A2UIActionRegistration>,
    val disabledActions: Map<Int, Boolean>,
    val checks: Map<String, A2UICheckRegistration>,
    val initialValues: Map<String, Any?>,
    val extensionBindings: Map<Int, A2UIExtensionBindingRegistration?>,
)

internal class A2UIProjectionDraft {
    val pathDependencies = linkedMapOf<String, MutableSet<String>>()
    val functionDependencies = linkedMapOf<String, MutableSet<String>>()
    val definitions = linkedMapOf<String, Map<String, Any?>>()
    val actions = linkedMapOf<Int, A2UIActionRegistration>()
    val disabledActions = linkedMapOf<Int, Boolean>()
    val checks = linkedMapOf<String, A2UICheckRegistration>()
    val initialValues = linkedMapOf<String, Any?>()
    val extensionBindings = linkedMapOf<Int, A2UIExtensionBindingRegistration?>()

    fun finish(props: Map<String, Any?>) = A2UIProjectionPlan(
        props.toMap(), pathDependencies.mapValues { it.value.toSet() },
        functionDependencies.mapValues { it.value.toSet() }, definitions.toMap(),
        actions.toMap(), disabledActions.toMap(), checks.toMap(), initialValues.toMap(), extensionBindings.toMap(),
    )
}

internal fun A2UIComponentProjection.planProperties(
    componentType: String,
    definition: Map<String, Any?>,
    kuikly: Boolean = false,
    instanceId: String? = null,
    item: Map<String, Any?>? = null,
    scopePath: String = "",
): A2UIProjectionPlan {
    val previous = pendingProperties
    val draft = A2UIProjectionDraft()
    pendingProperties = draft
    try {
        val props = when {
            item != null && instanceId != null -> computeScopedProperties(componentType, definition, instanceId, item, scopePath)
            kuikly -> computeKuiklyProperties(componentType, definition)
            else -> computeProperties(componentType, definition)
        }
        val componentId = definition["id"] as? String
        val renderedId = instanceId ?: componentId
        val tag = renderedId?.let { idToTag[it] }
        if (tag != null && componentId != null) {
            draft.actions[tag] = A2UIActionRegistration(
                definition["action"], componentId, scopePath,
                if (item != null) currentTemplateIndex else null,
            )
            val catalogId = resolveComponentCatalogId(definition)
            val extension = catalogId?.let { com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(it, componentType) }
            draft.extensionBindings[tag] = extension?.interactionNamespace?.let { namespace ->
                val paths = extension.writableProperties.mapNotNull { property ->
                    val spec = definition[property] as? Map<*, *> ?: return@mapNotNull null
                    val path = readPathKey(spec)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val effective = if (path.startsWith("/")) path else if (scopePath.isNotEmpty()) "${scopePath.trimEnd('/')}/$path" else "/$path"
                    property to effective.removePrefix("/")
                }.toMap()
                A2UIExtensionBindingRegistration(renderedId, namespace, paths)
            }
        }
        return draft.finish(props)
    } finally {
        pendingProperties = previous
    }
}

internal fun A2UIComponentProjection.commitProperties(plan: A2UIProjectionPlan): Map<String, Any?> {
    plan.pathDependencies.forEach { (id, paths) -> paths.forEach { reactive.registerPath(id, it) } }
    plan.functionDependencies.forEach { (id, paths) -> paths.forEach { reactive.registerFunction(id, it) } }
    plan.definitions.forEach { (id, definition) -> model.rememberDefinition(id, definition) }
    plan.actions.forEach { (tag, action) -> interactions.registerAction(tag, action) }
    plan.extensionBindings.forEach { (tag, binding) -> interactions.registerExtensionBinding(tag, binding) }
    plan.disabledActions.forEach { (tag, disabled) -> interactions.setDisabled(tag, disabled) }
    plan.initialValues.forEach { (path, value) -> model.write(path, value, A2UIUpdateOrigin.BINDING) }
    plan.checks.forEach { (id, registration) -> reactive.registerChecks(id, registration.rules, registration.paths) }
    return plan.props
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

    fun contains(tag: Int): Boolean = parents.containsKey(tag)
    fun parentOf(tag: Int): Int? = parents[tag]
    fun reset() = parents.clear()
    fun commit(batch: A2UIProjectionBatch) {
        for (message in batch.messages) {
            when (message.type) {
                A2UIMessageType.CREATE_COMPONENT -> parents[message.tag] = message.parentTag
                A2UIMessageType.REMOVE_COMPONENT -> {
                    val removed = mutableSetOf(message.tag)
                    do {
                        val added = parents.filter { (tag, parent) -> parent in removed && tag !in removed }.keys
                        removed.addAll(added)
                    } while (added.isNotEmpty())
                    removed.forEach(parents::remove)
                }
                else -> Unit
            }
        }
    }
}

internal fun A2UIComponentProjection.commitBatch(batch: A2UIProjectionBatch): List<A2UIMessage> {
    materialization.commit(batch)
    if (batch.messages.any { it.type == A2UIMessageType.REMOVE_COMPONENT }) {
        interactions.removeUnmountedExtensionBindings(materialization::contains)
    }
    return batch.messages
}
