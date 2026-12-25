package com.tencent.kuikly.a2ui.runtime

internal data class A2UIInstanceIdentity(
    val component: String,
    val catalogId: String?,
    val parent: Any?,
    val scope: Any?,
    val inputs: Any?,
    val item: Any?,
    val backendIdentity: Any? = null,
)

/** Both adapters use the same generation/retirement rules; backend tags never enter shared facts. */
internal class A2UIInstanceLifecycle {
    val owner = Any()
    private data class Record(val identity: A2UIInstanceIdentity, val handle: A2UISemanticNodeHandle)
    private val records = mutableMapOf<String, Record>()
    private var nextGeneration = 1L
    fun acquire(id: String, identity: A2UIInstanceIdentity, bindingEdit: Boolean = false): A2UISemanticNodeHandle {
        val previous = records[id]
        val reusable = previous != null && (previous.identity == identity ||
            bindingEdit && previous.identity.copy(item = identity.item, inputs = identity.inputs) == identity)
        val handle = previous?.handle?.takeIf { reusable } ?: A2UISemanticNodeHandle(owner, id, nextGeneration++)
        records[id] = Record(identity, handle)
        return handle
    }
    fun current(id: String): A2UISemanticNodeHandle? = records[id]?.handle
    fun retain(ids: Set<String>) { records.keys.retainAll(ids) }
    fun clear() { records.clear() }
    fun checkpoint(): () -> Unit {
        val saved = records.toMap()
        return { records.clear(); records.putAll(saved) }
    }
}

/** A template group's snapshots belong to the session, while each backend supplies its actual rendered ids. */
internal class A2UITemplateMaterialization(
    val generated: MutableList<String>,
    val byIndex: MutableMap<Int, MutableList<String>>,
    val items: MutableMap<Int, Any?>,
    private val readInputs: () -> String?,
    private val writeInputs: (String?) -> Unit,
) {
    fun checkpoint(): () -> Unit {
        val state = A2UIStateCheckpoint()
        state.collection(generated); state.map(byIndex) { it.toMutableList() }; state.map(items, ::copySemanticValue)
        val inputs = readInputs()
        return { state.restore(); writeInputs(inputs) }
    }
    fun clear() { generated.clear(); byIndex.clear(); items.clear(); writeInputs(null) }
}

internal class A2UITemplateMaterializations {
    private val groups = mutableMapOf<Any, A2UITemplateMaterialization>()
    fun own(key: Any, state: A2UITemplateMaterialization) { groups[key] = state }
    fun retain(keys: Set<Any>) {
        groups.keys.filter { it !in keys }.forEach { groups.remove(it)?.clear() }
    }
    fun clear() { groups.values.forEach { it.clear() }; groups.clear() }
    fun checkpoint(): () -> Unit {
        val saved = groups.toMap()
        val restores = saved.values.map { it.checkpoint() }
        return { groups.keys.filter { it !in saved }.forEach { groups.remove(it)?.clear() }; groups.clear(); groups.putAll(saved); restores.forEach { it() } }
    }
}
