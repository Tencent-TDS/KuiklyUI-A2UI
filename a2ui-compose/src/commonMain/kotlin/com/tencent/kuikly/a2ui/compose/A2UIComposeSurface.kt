package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNode
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier

val LocalA2UITheme = staticCompositionLocalOf<A2UIThemeResolver> { error("No A2UI Compose surface") }

/** A composable root, not a Kuikly DSL Surface. It does not own the controller. */
@Composable
fun A2UIComposeSurface(controller: A2UIComposeController, modifier: Modifier = Modifier) {
    val root = controller.rootId.value
    CompositionLocalProvider(LocalA2UITheme provides controller.runtime.theme) {
        Box(modifier, propagateMinConstraints = true) { if (root != null) RenderNode(controller, root) }
    }
}

@Composable
private fun RenderNode(controller: A2UIComposeController, id: String, parentModifier: Modifier = Modifier) {
    val node = controller.state(id)?.value ?: return
    key(node.handle) {
        val owner = androidx.compose.runtime.remember { Any() }
        androidx.compose.runtime.DisposableEffect(controller, node.handle) {
            controller.mounts.acquire(node.handle, owner)
            onDispose { controller.mounts.release(node.handle, owner) }
        }
        val themeRevision = controller.themeRevision.value
        val entry = controller.registry.entry(node.catalogId, node.component)
        entry.content(A2UIComposeComponentScope(controller, node, parentModifier.then(componentModifier(node, controller.runtime.theme) {
            controller.reportRenderDiagnostic(node, "pattern-border", it)
        }), themeRevision))
    }
}

class A2UIComposeComponentScope internal constructor(
    private val controller: A2UIComposeController,
    val node: A2UISemanticNode,
    val modifier: Modifier,
    val themeRevision: Long,
) {
    val properties: Map<String, Any?> get() = node.properties
    val theme: A2UIThemeResolver get() = controller.runtime.theme

    fun dispatchAction(): String? = controller.dispatchAction(node.handle)
    fun interactionEnabled(valid: Boolean = true): Boolean = controller.interactionEnabled(node, valid)
    internal fun propertiesCurrent(keys: List<String>): Boolean = controller.propertiesCurrent(node, keys)
    fun reportRenderDiagnostic(code: String, message: String?) = controller.reportRenderDiagnostic(node, code, message)

    /** Retained while the semantic handle is live; reset/delete/replacement invalidate it. */
    fun <T> retainedState(key: A2UIComposeStateKey<T>, inputs: Any? = Unit, initial: () -> T): androidx.compose.runtime.MutableState<T> =
        controller.uiStates.state(node.handle, key, inputs, initial)

    /** Start/cancel on the host context; asynchronous callbacks must submit through the lease. */
    @Composable
    fun ResourceEffect(key: A2UIComposeResourceKey, inputs: Any? = Unit, cancel: () -> Unit, start: (A2UIComposeResourceLease) -> Unit) {
        androidx.compose.runtime.DisposableEffect(controller, node.handle, key, inputs) {
            val lease = controller.beginResource(node.handle, key, cancel)
            try { start(lease) } catch (error: Throwable) { lease.cancel(); throw error }
            onDispose { lease.cancel() }
        }
    }

    /** Mount-owned players/subscriptions: retirement cancels immediately; marshal ongoing callbacks to the host. */
    @Composable
    fun MountEffect(key: A2UIComposeResourceKey, inputs: Any? = Unit, cancel: () -> Unit, start: () -> Unit) {
        androidx.compose.runtime.DisposableEffect(controller, node.handle, key, inputs) {
            val lease = controller.beginResource(node.handle, key, cancel)
            try { start() } catch (error: Throwable) { lease.cancel(); throw error }
            onDispose { lease.cancel() }
        }
    }

    @Composable
    fun ObserveActivation(componentId: String, onActivate: () -> Unit) {
        val current = androidx.compose.runtime.rememberUpdatedState(onActivate)
        androidx.compose.runtime.DisposableEffect(controller, node.handle, componentId) {
            val unsubscribe = controller.observeActivation(node.handle, componentId) { current.value() }
            onDispose { unsubscribe() }
        }
    }

    fun hasChild(componentId: String): Boolean = node.children.any { controller.state(it)?.value?.componentId == componentId }
    fun writeProperty(property: String, value: Any?): com.tencent.kuikly.a2ui.runtime.A2UISemanticSnapshot? {
        val token = node.writableTokens[property] ?: return null
        val before = controller.runtime.snapshot()
        return controller.runtime.updateProperty(node.handle, property, value, token)?.takeUnless { it === before }
    }

    @Composable
    fun Children() { Children { Modifier } }

    @Composable
    fun Children(modifier: (Int) -> Modifier) { node.children.forEachIndexed { index, id -> RenderNode(controller, id, modifier(index)) } }

    @Composable
    fun ChildAt(index: Int, modifier: Modifier = Modifier) { node.children.getOrNull(index)?.let { RenderNode(controller, it, modifier) } }

    fun childProperties(index: Int): Map<String, Any?> = node.children.getOrNull(index)?.let { controller.state(it)?.value?.properties }.orEmpty()

    internal fun childLayoutProperties(index: Int): Map<String, Any?> {
        val child = node.children.getOrNull(index)?.let { controller.state(it)?.value } ?: return emptyMap()
        if (!hasSeparateControlSize(child.component)) return child.properties
        val styles = com.tencent.kuikly.a2ui.components.A2UIComponentSpecs.styles(child.component, child.properties)
        return child.properties + ("styles" to withoutControlSize(styles))
    }

    /** Reference an existing child by original componentId; each child must be mounted at most once. */
    @Composable
    fun Slot(componentId: String) { Slot(componentId, Modifier) }

    @Composable
    fun Slot(componentId: String, modifier: Modifier) {
        val matches = node.children.filter { controller.state(it)?.value?.componentId == componentId }
        require(matches.size <= 1) { "Ambiguous slot '$componentId'; use ChildAt for template instances" }
        matches.singleOrNull()?.let { RenderNode(controller, it, modifier) }
    }
}
