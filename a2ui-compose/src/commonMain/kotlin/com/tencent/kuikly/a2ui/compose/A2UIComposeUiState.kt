package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNodeHandle
import com.tencent.kuikly.a2ui.runtime.A2UISemanticSnapshot
import com.tencent.kuikly.compose.foundation.ExperimentalFoundationApi
import com.tencent.kuikly.compose.foundation.lazy.LazyListState

/** Keep one stable key per value type. State belongs to a live semantic instance, not its UI mount. */
class A2UIComposeStateKey<T>

internal class A2UIComposeUiStateStore {
    private class Value(val inputs: Any?, val state: MutableState<*>)
    private val entries = mutableMapOf<A2UISemanticNodeHandle, MutableMap<A2UIComposeStateKey<*>, Value>>()
    private var live = emptySet<A2UISemanticNodeHandle>()

    fun reconcile(snapshot: A2UISemanticSnapshot?) {
        live = snapshot?.nodes?.values?.mapTo(mutableSetOf()) { it.handle }.orEmpty()
        entries.keys.retainAll(live)
    }

    fun <T> state(handle: A2UISemanticNodeHandle, key: A2UIComposeStateKey<T>, inputs: Any?, initial: () -> T): MutableState<T> {
        check(handle in live) { "UI state requires a live semantic instance" }
        val values = entries.getOrPut(handle) { mutableMapOf() }
        val previous = values[key]
        if (previous == null || previous.inputs != inputs) values[key] = Value(inputs, mutableStateOf(initial()))
        @Suppress("UNCHECKED_CAST")
        return values.getValue(key).state as MutableState<T>
    }

    fun clear() { live = emptySet(); entries.clear() }
    internal val size: Int get() = entries.size
}

internal data class A2UIComposeScrollPosition(val index: Int = 0, val offset: Int = 0, val anchor: String? = null) {
    fun resolve(items: List<String>?): A2UIComposeScrollPosition {
        if (items == null) return copy(index = index.coerceAtLeast(0), offset = offset.coerceAtLeast(0))
        if (items.isEmpty()) return A2UIComposeScrollPosition()
        val found = anchor?.let(items::indexOf)?.takeIf { it >= 0 }
        val resolved = found ?: index.coerceIn(items.indices)
        return A2UIComposeScrollPosition(resolved, if (found != null || resolved == index) offset.coerceAtLeast(0) else 0, items[resolved])
    }
}

@Composable
internal fun A2UIComposeComponentScope.retainedEditor(key: A2UIComposeStateKey<com.tencent.kuikly.compose.ui.text.input.TextFieldValue>, inputs: Any? = Unit, initial: String): MutableState<com.tencent.kuikly.compose.ui.text.input.TextFieldValue> {
    val editor = retainedState(key, inputs) { com.tencent.kuikly.compose.ui.text.input.TextFieldValue(initial) }
    DisposableEffect(node.handle, key, editor) {
        onDispose { editor.value = editor.value.copy(composition = null) }
    }
    return editor
}

/** Only positions survive unmount; the state holding layout/coroutine references remains mount-owned. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun A2UIComposeComponentScope.rememberScrollState(key: A2UIComposeStateKey<A2UIComposeScrollPosition>, items: List<String>? = null): LazyListState {
    val saved = retainedState(key) { A2UIComposeScrollPosition() }
    val state = remember(node.handle, key) {
        val position = saved.value.resolve(items)
        LazyListState(position.index, position.offset)
    }
    val latestItems = rememberUpdatedState(items)
    DisposableEffect(node.handle, key, state) {
        onDispose {
            saved.value = A2UIComposeScrollPosition(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset,
                latestItems.value?.getOrNull(state.firstVisibleItemIndex))
        }
    }
    return state
}
