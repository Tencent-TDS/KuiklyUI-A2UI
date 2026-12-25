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
    internal val uiStates = A2UIComposeUiStateStore()
    internal val mounts = A2UIComposeMounts()
    internal val rootId = mutableStateOf<String?>(null)
    internal val themeRevision = mutableStateOf(0L)
    private var closed = false
    private var initialStateBatch = false
    private class ActivationObserver(
        val owner: com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle,
        val componentId: String,
        val callback: () -> Unit,
    )
    private val activationObservers = mutableListOf<ActivationObserver>()
    var onStreamError: ((com.tencent.kuikly.a2ui.parser.A2UIParseError) -> Unit)? = null
    var onResourceError: ((Throwable) -> Unit)? = null
    var onRenderDiagnosticsChanged: ((com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle, List<String>) -> Unit)? = null
    private val renderDispatch = dispatch
    private data class RenderReport(val node: A2UISemanticNode, val messages: MutableMap<String, String>)
    private val renderReports = mutableMapOf<com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle, RenderReport>()
    fun renderDiagnostics(handle: com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle): List<String> =
        renderReports[handle]?.messages?.values?.toList().orEmpty()

    internal fun reportRenderDiagnostic(node: A2UISemanticNode, code: String, message: String?) {
        renderDispatch {
            val current = runtime.snapshot()?.nodes?.get(node.handle.id)
            if (!closed && current?.handle === node.handle && current.properties == node.properties) {
                val report = renderReports.getOrPut(node.handle) { RenderReport(current, mutableMapOf()) }
                val previous = if (message == null) report.messages.remove(code) else report.messages.put(code, message)
                if (previous != message) onRenderDiagnosticsChanged?.invoke(node.handle, report.messages.values.toList())
            }
        }
    }

    internal val resources = A2UIComposeResources(dispatch) { onResourceError?.invoke(it) }
    private val stream = com.tencent.kuikly.a2ui.parser.A2UIEnvelopeStream(
        onEnvelope = { applyMessage(it) }, onError = { onStreamError?.invoke(it) },
    )

    init {
        runtime.validatePropertyKeys = { catalog, component, properties -> registry.entry(catalog, component).validateKeys?.invoke(properties) }
        runtime.validateProperties = { catalog, component, properties, theme -> registry.entry(catalog, component).validate(properties, theme) }
        runtime.onSnapshotChanged = ::publish
    }

    private fun publish(snapshot: A2UISemanticSnapshot?) {
        uiStates.reconcile(snapshot)
        if (initialStateBatch) publishStates(snapshot) else Snapshot.withMutableSnapshot { publishStates(snapshot) }
        nodes.keys.retainAll(snapshot?.nodes.orEmpty().keys)
        activationObservers.removeAll { snapshot?.nodes?.get(it.owner.id)?.handle !== it.owner }
        resources.reconcile(snapshot)
        renderReports.entries.removeAll { (handle, report) ->
            val current = snapshot?.nodes?.get(handle.id)
            current?.handle !== handle || current.properties != report.node.properties
        }
    }

    private fun publishStates(snapshot: A2UISemanticSnapshot?) {
        nodes.keys.filter { it !in snapshot?.nodes.orEmpty() }.forEach { nodes.getValue(it).value = null }
        snapshot?.nodes?.forEach { (id, node) ->
            val state = nodes.getOrPut(id) { mutableStateOf(null) }
            if (state.value != node) state.value = node
        }
        rootId.value = "root".takeIf { snapshot?.nodes?.containsKey(it) == true }
        themeRevision.value = snapshot?.themeRevision ?: 0L
    }

    /** Before mounting: each envelope commits independently, only Compose State publication is batched. */
    fun loadInitialMessages(chunks: List<String>, finish: Boolean = true) {
        check(!closed && !initialStateBatch && runtime.snapshot() == null && nodes.isEmpty()) { "Initial messages require an unmounted empty controller" }
        var failure: Throwable? = null
        Snapshot.withMutableSnapshot {
            initialStateBatch = true
            try {
                chunks.forEach(::writeStream)
                if (finish) finishStream()
            } catch (error: Throwable) {
                failure = error
            } finally { initialStateBatch = false }
        }
        failure?.let { throw it }
    }

    internal fun beginResource(owner: com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle, key: A2UIComposeResourceKey, cancel: () -> Unit): A2UIComposeResourceLease {
        check(!closed) { "Controller is closed" }
        return resources.begin(owner, key, cancel)
    }

    internal fun state(id: String): MutableState<A2UISemanticNode?>? = nodes[id]

    internal fun observeActivation(
        owner: com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle,
        componentId: String,
        callback: () -> Unit,
    ): () -> Unit {
        if (closed || runtime.snapshot()?.nodes?.get(owner.id)?.handle !== owner) return {}
        val observer = ActivationObserver(owner, componentId, callback)
        activationObservers.add(observer)
        return { activationObservers.remove(observer); Unit }
    }

    internal fun dispatchAction(handle: com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle): String? {
        if (closed) return null
        val current = runtime.snapshot()?.nodes?.get(handle.id) ?: return null
        if (current.handle !== handle || !activationEnabled(current)) return null
        activationObservers.toList().forEach { observer ->
            val owner = runtime.snapshot()?.nodes?.get(observer.owner.id)
            if (observer in activationObservers && owner != null && owner.handle === observer.owner && activationEnabled(owner) &&
                owner.scopePath == current.scopePath && observer.componentId == current.componentId) observer.callback()
        }
        return runtime.dispatchAction(handle)
    }

    private fun activationEnabled(node: A2UISemanticNode): Boolean = interactionEnabled(node, node.validation.valid)

    internal fun propertiesCurrent(node: A2UISemanticNode, keys: List<String>): Boolean {
        if (closed) return false
        val current = runtime.snapshot()?.nodes?.get(node.handle.id) ?: return false
        return current.handle === node.handle && keys.all { current.properties[it] == node.properties[it] }
    }

    internal fun interactionEnabled(node: A2UISemanticNode, valid: Boolean): Boolean {
        if (closed) return false
        val snapshot = runtime.snapshot() ?: return false
        val current = snapshot.nodes[node.handle.id] ?: return false
        if (current.handle !== node.handle) return false
        val currentValid = valid && (!node.validation.valid || current.validation.valid)
        if (!interactionEnabled(current.properties, currentValid)) return false
        var parent = current.parentId
        val visited = mutableSetOf(current.handle.id)
        while (parent != null) {
            if (!visited.add(parent)) return false
            val ancestor = snapshot.nodes[parent] ?: return false
            if (!interactionEnabled(ancestor.properties, true)) return false
            parent = ancestor.parentId
        }
        return true
    }
    fun applyMessage(message: Map<String, Any?>): A2UISemanticSnapshot? {
        check(!closed) { "Controller is closed" }
        return runtime.applyMessage(message)
    }
    fun writeStream(chunk: String) { check(!closed); stream.feed(chunk) }
    fun finishStream() { check(!closed); stream.finish() }
    fun reset() { check(!closed); activationObservers.clear(); renderReports.clear(); resources.clear(); uiStates.clear(); mounts.clear(); stream.reset(); runtime.reset() }
    fun close() {
        if (closed) return
        closed = true
        activationObservers.clear()
        renderReports.clear()
        resources.clear()
        uiStates.clear()
        mounts.clear()
        stream.close()
        try { runtime.close() } finally { onStreamError = null; onResourceError = null; onRenderDiagnosticsChanged = null }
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
