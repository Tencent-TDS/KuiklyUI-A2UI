package com.tencent.kuikly.a2ui.runtime

/** Undo committed facts and backend-local plans, without replacing their externally held owners. */
internal class A2UIStateCheckpoint {
    private val restores = mutableListOf<() -> Unit>()
    fun <K, V> map(target: MutableMap<K, V>, copy: (V) -> V = { it }) {
        val saved = target.mapValues { copy(it.value) }
        restores += { target.clear(); target.putAll(saved.mapValues { copy(it.value) }) }
    }
    fun <T> collection(target: MutableCollection<T>) {
        val saved = target.toList()
        restores += { target.clear(); target.addAll(saved) }
    }
    fun value(restore: () -> Unit) { restores += restore }
    fun restore() { restores.asReversed().forEach { it() } }
}

internal class A2UICommitEffects {
    private var pending: MutableList<() -> Unit>? = null
    fun submit(effect: () -> Unit) { pending?.add(effect) ?: effect() }
    fun <T> atomic(restore: () -> Unit, block: () -> T): T {
        val parent = pending
        val effects = mutableListOf<() -> Unit>()
        pending = effects
        val result = try { block() } catch (error: Exception) {
            pending = parent
            restore()
            throw error
        }
        pending = parent
        if (parent != null) parent.addAll(effects) else effects.forEach { it() }
        return result
    }
}
