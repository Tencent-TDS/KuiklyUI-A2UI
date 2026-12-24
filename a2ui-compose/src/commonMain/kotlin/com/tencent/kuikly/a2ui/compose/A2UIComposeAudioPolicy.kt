package com.tencent.kuikly.a2ui.compose

/** Android focus-loss values; gain never auto-starts a paused player. */
internal fun audioFocusMustPause(change: Int): Boolean = change in -3..-1
