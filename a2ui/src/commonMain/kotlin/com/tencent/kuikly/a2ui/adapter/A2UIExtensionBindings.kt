package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.protocol.A2UIMessage

internal data class A2UIExtensionBindingRegistration(
    val renderedId: String,
    val namespace: String,
    val paths: Map<String, String>,
)

internal data class A2UIExtensionBindingUpdate(
    val messages: List<A2UIMessage>,
    val changedPaths: List<String>,
)
