package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.protocol.A2UIMessage

internal typealias A2UICustomPropertyBindingSpec = com.tencent.kuikly.a2ui.runtime.A2UIPropertyBindingSpec
internal typealias A2UICustomPropertyBinding = com.tencent.kuikly.a2ui.runtime.A2UIPropertyBinding

data class A2UICustomPropertyUpdate(val path: String, val messages: List<A2UIMessage>)

internal class A2UICustomPropertyBindings {
    private val bindings = com.tencent.kuikly.a2ui.runtime.A2UIPropertyWriterBindings<Int>()

    fun replace(tag: Int, instanceId: String, specs: Map<String, A2UICustomPropertyBindingSpec>) = bindings.replace(tag, instanceId, specs)
    fun tokens(tag: Int): Map<String, String> = bindings.tokens(tag)
    fun resolve(tag: Int, property: String, token: String, value: Any?): A2UICustomPropertyBinding? = bindings.resolve(tag, property, token, value)
    fun renew(tag: Int): Map<String, String> = bindings.renew(tag)
    fun release(tag: Int) = bindings.release(tag)
    fun reset() = bindings.reset()
    fun checkpoint(): () -> Unit = bindings.checkpoint()

    companion object {
        val types = com.tencent.kuikly.a2ui.runtime.A2UIPropertyWriterBindings.types
        fun accepts(type: String, value: Any?): Boolean = com.tencent.kuikly.a2ui.runtime.A2UIPropertyWriterBindings.accepts(type, value)
    }
}
