package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion

/** Opaque instance identity; callbacks from another runtime or an older generation are rejected. */
class A2UISemanticNodeHandle internal constructor(internal val owner: Any, val id: String, val generation: Long)

data class A2UISemanticValidation(val valid: Boolean, val messages: List<String> = emptyList())

data class A2UISemanticNode(
    val handle: A2UISemanticNodeHandle,
    val componentId: String,
    val component: String,
    val catalogId: String,
    val parentId: String?,
    val children: List<String>,
    val scopePath: String,
    val templateIndex: Int?,
    val properties: Map<String, Any?>,
    val accessibility: Map<String, Any?>,
    val validation: A2UISemanticValidation,
    val action: Map<String, Any?>?,
    val diagnostics: List<String>,
    val writableTokens: Map<String, String> = emptyMap(),
)

data class A2UISemanticSnapshot(
    val surfaceId: String,
    val catalogId: String?,
    val protocolVersion: A2UIProtocolVersion,
    val sendDataModel: Boolean,
    val revision: Long,
    val themeRevision: Long,
    val themeOverrides: Map<String, Any?>,
    val metadata: Map<String, Any?>,
    val dataModel: Map<String, Any?>,
    val definitions: Map<String, Map<String, Any?>>,
    val nodes: Map<String, A2UISemanticNode>,
    val changedNodeIds: Set<String>,
    val removedNodeIds: Set<String>,
)

internal fun copySemanticValue(value: Any?): Any? = when (value) {
    is Map<*, *> -> value.entries.associate { (key, item) ->
        require(key is String) { "Semantic property keys must be strings" }
        key to copySemanticValue(item)
    }
    is List<*> -> value.map(::copySemanticValue)
    else -> value
}

@Suppress("UNCHECKED_CAST")
internal fun copySemanticMap(value: Map<String, Any?>): Map<String, Any?> = copySemanticValue(value) as Map<String, Any?>
