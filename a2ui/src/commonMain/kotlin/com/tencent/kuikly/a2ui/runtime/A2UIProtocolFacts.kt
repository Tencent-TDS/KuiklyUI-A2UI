package com.tencent.kuikly.a2ui.runtime

internal data class A2UIProtocolFacts(
    val surfaceId: String,
    val catalogId: String?,
    val protocolVersion: String,
    val sendDataModel: Boolean,
    val metadata: Map<String, Any?>,
    val model: Map<String, Any?>,
    val graph: A2UIComponentGraph,
    val theme: Map<String, Any?>,
    val themeRevision: Long,
    val pendingRpc: Int,
    val ended: Boolean,
)

internal fun A2UIRuntimeSession.facts(): A2UIProtocolFacts = A2UIProtocolFacts(model.surfaceId, model.catalogId,
    decoder.protocolVersion.wireValue, model.sendDataModel, copySemanticMap(model.metadata), copySemanticMap(model.data),
    model.graph.copy(definitions = model.definitions.mapValues { copySemanticMap(it.value) }),
    copySemanticMap(model.theme.overrideSnapshot()), model.theme.revision, rpcDispatcher.pendingCountFor(), model.surfaceId.isEmpty())
