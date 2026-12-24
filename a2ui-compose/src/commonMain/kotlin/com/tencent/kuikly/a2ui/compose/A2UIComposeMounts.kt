package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle

internal class A2UIComposeMounts {
    private val owners = mutableMapOf<A2UISemanticNodeHandle, Any>()
    fun acquire(handle: A2UISemanticNodeHandle, owner: Any) {
        val previous = owners[handle]
        check(previous == null || previous === owner) { "A2UI instance '${handle.id}' is mounted more than once" }
        owners[handle] = owner
    }
    fun release(handle: A2UISemanticNodeHandle, owner: Any) { if (owners[handle] === owner) owners.remove(handle) }
    fun clear() { owners.clear() }
}
