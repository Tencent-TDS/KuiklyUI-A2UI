package com.tencent.kuikly.a2ui.extensions

internal data class A2UIExtensionInteraction(val details: Map<String, Any?>, val updates: Map<String, Any?> = emptyMap())

internal interface A2UIExtensionInteractionView {
    fun bindExtensionInteraction(handler: ((A2UIExtensionInteraction) -> Unit)?)
}
