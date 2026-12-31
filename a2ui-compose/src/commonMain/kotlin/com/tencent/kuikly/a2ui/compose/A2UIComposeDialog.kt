package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.onSizeChanged
import com.tencent.kuikly.compose.ui.unit.IntSize
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.window.Dialog
import com.tencent.kuikly.compose.ui.window.DialogProperties

@Composable
internal fun A2UIComposeDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    useDefaultWidth: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismissRequest)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    val latestViewport by rememberUpdatedState(viewport)
    val latestContentSize by rememberUpdatedState(contentSize)
    Dialog(onDismissRequest = onDismissRequest,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().onSizeChanged { viewport = it }.pointerInput(Unit) {
            detectTapGestures(onTap = { position ->
                if (dialogTapOutside(position.x, position.y, latestViewport, latestContentSize)) dismiss()
            })
        }, contentAlignment = Alignment.Center) {
            val smallestWidth = minOf(maxWidth, maxHeight)
            val width = when {
                smallestWidth >= 600.dp -> 580.dp
                smallestWidth >= 480.dp -> 440.dp
                else -> 320.dp
            }
            val viewportModifier = if (useDefaultWidth) Modifier.widthIn(max = minOf(width, maxWidth)) else Modifier
            Box(viewportModifier.then(modifier).onSizeChanged { contentSize = it }) {
                content()
            }
        }
    }
}

internal fun modalUsesDefaultDialogWidth(properties: Map<String, Any?>): Boolean =
    A2UIComponentSpecs.styles("Modal", properties).keys.none { it in setOf("width", "minWidth", "maxWidth") }

internal fun dialogTapOutside(x: Float, y: Float, viewport: IntSize, content: IntSize): Boolean {
    if (viewport.width <= 0 || viewport.height <= 0 || content.width <= 0 || content.height <= 0) return false
    val left = (viewport.width - content.width) / 2f
    val top = (viewport.height - content.height) / 2f
    return x < left || x >= left + content.width || y < top || y >= top + content.height
}
