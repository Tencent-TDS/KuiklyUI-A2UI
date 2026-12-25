package com.tencent.kuikly.a2ui.adapter

internal class A2UIActionDispatcher(private val values: A2UIValueEngine) {
    fun prepare(action: Map<*, *>, componentId: String, context: A2UIEvaluationContext, clock: () -> Long): Map<String, Any?>? {
        if (action.containsKey("functionCall")) {
            val call = action["functionCall"] as? Map<*, *> ?: return null
            val resolved = values.prepareFunctionAction(call, context) ?: return null
            return linkedMapOf("functionCall" to resolved)
        }
        val event = action["event"] as? Map<*, *> ?: action
        val name = event["name"] as? String ?: return null
        val resolvedContext = if (event.containsKey("context")) {
            values.dispatchActionValue(event["context"], context) as? Map<*, *> ?: return null
        } else emptyMap<String, Any?>()
        val userMessage = if (event.containsKey("userMessage")) {
            values.dispatchActionValue(event["userMessage"], context) as? String ?: return null
        } else null
        val payload = linkedMapOf<String, Any?>(
            "name" to name, "surfaceId" to context.surfaceId, "sourceComponentId" to componentId,
            "timestamp" to formatActionTimestamp(clock()), "context" to resolvedContext,
        )
        if (userMessage != null) payload["userMessage"] = userMessage
        return linkedMapOf("version" to "1.0", "action" to payload)
    }
}
