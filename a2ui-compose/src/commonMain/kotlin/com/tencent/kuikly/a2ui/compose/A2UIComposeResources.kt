package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle
import com.tencent.kuikly.a2ui.runtime.A2UISemanticSnapshot

/** Stable identity of one mount-owned task; never use a global wire id as its owner. */
class A2UIComposeResourceKey

/** Completion is marshalled to the host dispatcher and discarded after replacement/disposal. */
class A2UIComposeResourceLease internal constructor(
    private var submit: ((() -> Unit) -> Unit)?,
    private var release: (() -> Unit)?,
) {
    fun complete(result: () -> Unit) { submit?.invoke(result) }
    fun cancel() { release?.invoke() }
    internal fun invalidate() { submit = null; release = null }
}

internal class A2UIComposeResources(
    private val dispatch: (() -> Unit) -> Unit,
    private val onError: (Throwable) -> Unit,
) {
    private class Task(val owner: A2UISemanticNodeHandle, val key: A2UIComposeResourceKey, val cancel: () -> Unit) {
        lateinit var lease: A2UIComposeResourceLease
    }
    private val tasks = mutableSetOf<Task>()
    private var live = emptySet<A2UISemanticNodeHandle>()
    private var clearing = false
    private var cancelling = false

    fun reconcile(snapshot: A2UISemanticSnapshot?) {
        live = snapshot?.nodes?.values?.mapTo(mutableSetOf()) { it.handle }.orEmpty()
        tasks.filter { it.owner !in live }.forEach(::cancel)
    }

    fun begin(owner: A2UISemanticNodeHandle, key: A2UIComposeResourceKey, cancelTask: () -> Unit): A2UIComposeResourceLease {
        check(!clearing && !cancelling && owner in live) { "Resource requires a live semantic instance" }
        tasks.filter { it.owner === owner && it.key === key }.forEach(::cancel)
        check(!clearing && !cancelling && owner in live) { "Resource owner invalidated during cancellation" }
        val task = Task(owner, key, cancelTask)
        val lease = A2UIComposeResourceLease({ result ->
            dispatch {
                if (task in tasks && owner in live) {
                    tasks.remove(task)
                    task.lease.invalidate()
                    result()
                }
            }
        }, { cancel(task) })
        task.lease = lease
        tasks.add(task)
        return lease
    }

    private fun cancel(task: Task) {
        if (!tasks.remove(task)) return
        task.lease.invalidate()
        val previous = cancelling
        cancelling = true
        try {
            try { task.cancel() } catch (error: Throwable) { runCatching { onError(error) } }
        } finally { cancelling = previous }
    }

    fun clear() {
        if (clearing) return
        clearing = true
        live = emptySet()
        try { tasks.toList().forEach(::cancel) } finally { clearing = false }
    }

    internal val size: Int get() = tasks.size
}
