package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNode
import com.tencent.kuikly.a2ui.runtime.A2UISemanticRuntime
import com.tencent.kuikly.a2ui.runtime.A2UISemanticSnapshot

/** All calls and dispatch completions must execute on the host Kuikly context. */
class A2UIComposeController(
    val registry: A2UIComposeRegistry,
    clock: () -> Long,
    dispatch: (() -> Unit) -> Unit,
) {
    val runtime = A2UISemanticRuntime(registry.capabilities(), clock, dispatch) { id, component ->
        registry.entry(id, component).writableProperties
    }
    private val nodes = mutableMapOf<String, MutableState<A2UISemanticNode?>>()
    internal val rootId = mutableStateOf<String?>(null)
    internal val themeRevision = mutableStateOf(0L)
    private var closed = false

    init { runtime.onSnapshotChanged = ::publish }

    private fun publish(snapshot: A2UISemanticSnapshot?) {
        Snapshot.withMutableSnapshot {
            nodes.keys.filter { it !in snapshot?.nodes.orEmpty() }.forEach { nodes.getValue(it).value = null }
            snapshot?.nodes?.forEach { (id, node) ->
                val state = nodes.getOrPut(id) { mutableStateOf(null) }
                if (state.value != node) state.value = node
            }
            rootId.value = "root".takeIf { snapshot?.nodes?.containsKey(it) == true }
            themeRevision.value = snapshot?.themeRevision ?: 0L
        }
        nodes.keys.retainAll(snapshot?.nodes.orEmpty().keys)
    }

    internal fun state(id: String): MutableState<A2UISemanticNode?>? = nodes[id]
    fun applyMessage(message: Map<String, Any?>): A2UISemanticSnapshot? {
        check(!closed) { "Controller is closed" }
        return runtime.applyMessage(message)
    }
    fun reset() { check(!closed); runtime.reset() }
    fun close() {
        if (closed) return
        runtime.close()
        closed = true
    }
}

/** Owned by this composition; use an externally owned controller for lazy item/offscreen retention. */
@Composable
fun rememberA2UIComposeController(
    registry: A2UIComposeRegistry,
    clock: () -> Long,
    dispatch: (() -> Unit) -> Unit,
): A2UIComposeController {
    val latestClock = rememberUpdatedState(clock)
    val latestDispatch = rememberUpdatedState(dispatch)
    val controller = remember(registry) { A2UIComposeController(registry, { latestClock.value() }, { latestDispatch.value(it) }) }
    DisposableEffect(controller) { onDispose { controller.close() } }
    return controller
}
