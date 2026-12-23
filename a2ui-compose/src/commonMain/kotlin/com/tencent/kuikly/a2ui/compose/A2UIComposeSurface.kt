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
        Box(modifier) { if (root != null) RenderNode(controller, root) }
    }
}

@Composable
private fun RenderNode(controller: A2UIComposeController, id: String) {
    val node = controller.state(id)?.value ?: return
    key(node.handle) {
        val themeRevision = controller.themeRevision.value
        val entry = controller.registry.entry(node.catalogId, node.component)
        entry.content(A2UIComposeComponentScope(controller, node, componentModifier(node, controller.runtime.theme), themeRevision))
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

    fun dispatchAction(): String? = controller.runtime.dispatchAction(node.handle)
    fun writeProperty(property: String, value: Any?): com.tencent.kuikly.a2ui.runtime.A2UISemanticSnapshot? {
        val token = node.writableTokens[property] ?: return null
        return controller.runtime.updateProperty(node.handle, property, value, token)
    }

    @Composable
    fun Children() { node.children.forEach { RenderNode(controller, it) } }

    @Composable
    fun ChildAt(index: Int) { node.children.getOrNull(index)?.let { RenderNode(controller, it) } }

    /** Reference an existing child by original componentId; each child must be mounted at most once. */
    @Composable
    fun Slot(componentId: String) {
        node.children.forEach { id ->
            if (controller.state(id)?.value?.componentId == componentId) RenderNode(controller, id)
        }
    }
}
