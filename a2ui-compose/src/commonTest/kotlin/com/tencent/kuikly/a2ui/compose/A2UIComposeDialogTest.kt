package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIComposeDialogTest {
    @Test fun explicitModalWidthConstraintsOverrideTheDefaultDialogWidthPolicy() {
        assertTrue(modalUsesDefaultDialogWidth(emptyMap()))
        assertTrue(modalUsesDefaultDialogWidth(mapOf("styles" to mapOf("height" to 220))))
        for (key in listOf("width", "minWidth", "maxWidth")) {
            assertFalse(modalUsesDefaultDialogWidth(mapOf("styles" to mapOf(key to 400))), key)
        }
    }

    @Test fun outsideDismissalUsesMeasuredBoundsAndKeepsContentTaps() {
        val viewport = IntSize(402, 874)
        val content = IntSize(320, 560)
        assertFalse(dialogTapOutside(41f, 157f, viewport, content))
        assertFalse(dialogTapOutside(200f, 400f, viewport, content))
        assertFalse(dialogTapOutside(360f, 716f, viewport, content))
        assertTrue(dialogTapOutside(40f, 400f, viewport, content))
        assertTrue(dialogTapOutside(361f, 400f, viewport, content))
        assertTrue(dialogTapOutside(200f, 156f, viewport, content))
        assertTrue(dialogTapOutside(200f, 717f, viewport, content))
    }
    @Test fun unmeasuredOrFullViewportContentDoesNotDismiss() {
        assertFalse(dialogTapOutside(1f, 1f, IntSize.Zero, IntSize.Zero))
        val viewport = IntSize(400, 800)
        assertFalse(dialogTapOutside(1f, 1f, viewport, IntSize.Zero))
        assertFalse(dialogTapOutside(1f, 1f, viewport, viewport))
    }
}
