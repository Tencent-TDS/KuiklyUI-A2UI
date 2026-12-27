package com.tencent.kuikly.a2ui.runtime

internal object A2UIPropertyPatch {
    const val FULL_SNAPSHOT = "__a2uiFullSnapshot"
    const val RESET_KEYS = "__a2uiResetKeys"

    fun resetKeys(updates: Map<String, Any?>): Set<String> =
        (updates[RESET_KEYS] as? Collection<*>)?.filterIsInstance<String>()?.toSet().orEmpty()

    fun values(properties: Map<String, Any?>): Map<String, Any?> =
        if (FULL_SNAPSHOT !in properties && RESET_KEYS !in properties) properties
        else properties.filterKeys { it != FULL_SNAPSHOT && it != RESET_KEYS }

    fun fromSnapshot(previous: Map<String, Any?>, next: Map<String, Any?>): Map<String, Any?> {
        val values = values(next)
        val removed = previous.keys - values.keys - setOf(FULL_SNAPSHOT, RESET_KEYS)
        return if (removed.isEmpty()) values else values + (RESET_KEYS to removed.toList())
    }

    fun merge(previous: Map<String, Any?>, updates: Map<String, Any?>): Map<String, Any?> {
        val base = if (updates[FULL_SNAPSHOT] == true) emptyMap() else previous - resetKeys(updates)
        return base + values(updates)
    }

    fun application(effective: Map<String, Any?>, updates: Map<String, Any?>): Map<String, Any?> =
        resetKeys(updates).associateWith { null } + effective
}
