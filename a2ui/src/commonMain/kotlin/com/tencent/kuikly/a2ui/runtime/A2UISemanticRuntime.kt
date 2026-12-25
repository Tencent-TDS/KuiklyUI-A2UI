package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIActionDispatcher
import com.tencent.kuikly.a2ui.adapter.A2UICommandKind
import com.tencent.kuikly.a2ui.adapter.A2UIDataChange
import com.tencent.kuikly.a2ui.adapter.A2UIEvaluationContext
import com.tencent.kuikly.a2ui.adapter.A2UIJsonValue
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolDecoder
import com.tencent.kuikly.a2ui.adapter.A2UIReactiveEngine
import com.tencent.kuikly.a2ui.adapter.A2UIRpcAdapter
import com.tencent.kuikly.a2ui.adapter.A2UISurfaceModel
import com.tencent.kuikly.a2ui.adapter.A2UIUpdateOrigin
import com.tencent.kuikly.a2ui.adapter.A2UIValueEngine
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.rpc.A2UIRpcDispatcher
import com.tencent.kuikly.a2ui.rpc.A2UIRpcError
import com.tencent.kuikly.a2ui.rpc.A2UIRpcRequest
import com.tencent.kuikly.a2ui.rpc.A2UIRpcResponse
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

/** One surface on the host's serial context. dispatch must marshal asynchronous completions to that context. */
class A2UISemanticRuntime(
    val catalogs: A2UICapabilityRegistry,
    private val clock: () -> Long,
    private val dispatch: (() -> Unit) -> Unit = { it() },
    private val writableProperties: (catalogId: String, component: String) -> Map<String, String> = { _, _ -> emptyMap() },
) {
    var validatePropertyKeys: ((String, String, Map<String, Any?>) -> Unit)? = null
    var validateProperties: ((String, String, Map<String, Any?>, A2UIThemeResolver) -> List<String>)? = null
    private val session = A2UIRuntimeSession(catalogs, clock, dispatch)
    private val owner get() = session.instances.owner
    private val model get() = session.model
    private val decoder get() = session.decoder
    private val values get() = session.values
    private var reactive
        get() = session.reactive
        set(value) { session.reactive = value }
    private val properties = A2UISemanticProperties(values)
    private val writers = A2UIPropertyWriterBindings<A2UISemanticNodeHandle>()
    private var graph
        get() = model.graph
        set(value) { model.updateGraph(value) }
    private var instances = emptyMap<String, A2UISemanticInstance>()
    private var metadata
        get() = model.metadata
        set(value) { model.metadata = value }
    private var current: A2UISemanticSnapshot? = null
    private var revision = 0L
    private var busy = false
    private var pendingRefresh = false
    private var closed = false

    val protocolVersion: A2UIProtocolVersion get() = decoder.protocolVersion
    val surfaceId: String get() = model.surfaceId
    val theme: A2UIThemeResolver get() = model.theme
    var strictV10: Boolean
        get() = decoder.strictV10
        set(value) { decoder.strictV10 = value }
    var onSnapshotChanged: ((A2UISemanticSnapshot?) -> Unit)? = null
    var onProtocolError: ((Map<String, Any?>) -> Unit)? = null
    var emitWireMessage: ((String) -> Unit)?
        get() = session.emitWireMessage
        set(value) { session.emitWireMessage = value }
    var onIncomingAgentCall: ((A2UIRpcRequest) -> Unit)?
        get() = session.onIncomingAgentCall
        set(value) { session.onIncomingAgentCall = value }
    var preferHostRpcHandler: Boolean
        get() = session.preferHostRpcHandler
        set(value) { session.preferHostRpcHandler = value }
    var customFunctionInvoker: ((name: String, argsJson: String, spec: String) -> Any?)?
        get() = values.customFunctionInvoker
        set(value) { values.customFunctionInvoker = value }
    private val rpcDispatcher get() = session.rpcDispatcher
    private val rpc get() = session.rpc
    fun expireRpcRequests(nowMs: Long? = null): Int {
        check(!closed) { "Runtime is closed" }
        return session.expireRpcRequests(nowMs)
    }
    private val themeListener: () -> Unit = { dispatch {
        if (!closed && surfaceId.isNotEmpty()) {
            if (busy) pendingRefresh = true else refreshTheme()
        }
    } }

    init {
        require(catalogs.isRendererScoped) { "Semantic runtime requires A2UICapabilityRegistry.forRenderer" }
        A2UITheme.addListener(themeListener)
        values.onFunctionError = { report("EXPRESSION_ERROR", it) }
        values.onAsyncValueChanged = { id ->
            if (!closed && id == surfaceId) {
                if (busy) pendingRefresh = true else operation { rebuild(A2UIDataChange(emptySet(), A2UIUpdateOrigin.FUNCTION)) }
            }
        }
    }

    fun snapshot(): A2UISemanticSnapshot? = current
    internal fun protocolFacts() = session.facts()
    fun setExpectedProtocolVersion(version: A2UIProtocolVersion?) = decoder.setExpectedProtocolVersion(version)

    fun applyMessage(message: Map<String, Any?>): A2UISemanticSnapshot? = operation {
        val envelope = decoder.decode(copySemanticMap(message))
        require(!envelope?.commands.isNullOrEmpty()) { "Envelope was rejected by protocol validation" }
        for (command in envelope!!.commands) {
            val payload = command.payload
            when (command.kind) {
                A2UICommandKind.CREATE -> create(requireNotNull(payload))
                A2UICommandKind.COMPONENTS -> {
                    requireSurface(payload)
                    val batch = payload?.get("components") as? List<*> ?: throw IllegalArgumentException("updateComponents requires components")
                    graph = buildGraph(batch, model.catalogId, graph.definitions)
                    rebuild()
                }
                A2UICommandKind.DATA -> {
                    requireSurface(payload)
                    require(payload?.containsKey("value") == true) { "updateDataModel requires value; null explicitly deletes the path" }
                    val path = payload["path"] as? String ?: "/"
                    val value = decoder.unescapeAtKeysDeep(payload["value"])
                    rebuild(writeData(path, value, A2UIUpdateOrigin.WIRE))
                }
                A2UICommandKind.DELETE -> { requireSurface(payload); clearSurface() }
                A2UICommandKind.CALL_RENDERER -> rpc.handleCallRendererFunction(payload)
                A2UICommandKind.RENDERER_RESPONSE -> rpc.handleRendererFunctionResponse(payload)
                A2UICommandKind.CALL_AGENT -> rpc.handleCallAgentFunctionIncoming(payload)
                A2UICommandKind.AGENT_RESPONSE -> rpc.handleAgentFunctionResponse(payload)
            }
        }
    }

    private fun create(payload: Map<String, Any?>) {
        require(surfaceId.isEmpty()) { "INTEGRITY_ERROR: surface '$surfaceId' already exists" }
        val id = payload["surfaceId"] as? String
        require(!id.isNullOrEmpty()) { "createSurface requires a non-empty surfaceId" }
        val catalog = payload["catalogId"] as? String
        if (catalog != null) catalogs.resolve(catalog, null, protocolVersion)
        val initialGraph = buildGraph(payload["components"] as? List<*> ?: emptyList<Any?>(), catalog, emptyMap())
        val data = decoder.unescapeAtKeysDeep(payload["dataModel"])
        require(data == null || data is Map<*, *>) { "The data model root must be an object or null" }
        model.surfaceId = id
        model.catalogId = catalog
        model.sendDataModel = payload["sendDataModel"] as? Boolean ?: false
        graph = initialGraph
        @Suppress("UNCHECKED_CAST")
        metadata = copySemanticMap(payload["metadata"] as? Map<String, Any?> ?: emptyMap())
        writeData("/", data, A2UIUpdateOrigin.WIRE)
        session.openSurface(id)
        rebuild()
    }

    private fun buildGraph(batch: List<*>, defaultId: String?, existing: Map<String, Map<String, Any?>>): A2UIComponentGraph =
        A2UIComponentGraphBuilder.build(batch, existing,
            resolveCatalog = { catalogs.resolve(it["@catalogId"] as? String, defaultId, protocolVersion) },
            hasImplementation = { id, type -> catalogs.supportsComponent(id, type) && catalogs.hasComponentImplementation(id, type) })

    private fun requireSurface(payload: Map<String, Any?>?) {
        require(surfaceId.isNotEmpty() && payload?.get("surfaceId") == surfaceId) { "surfaceId must identify the active surface" }
    }

    private fun writeData(path: String, value: Any?, origin: A2UIUpdateOrigin): A2UIDataChange {
        if (path == "/" || path.isEmpty()) {
            require(value == null || value is Map<*, *>) { "The data model root must be an object or null" }
            @Suppress("UNCHECKED_CAST")
            return model.replaceData(copySemanticMap(value as? Map<String, Any?> ?: emptyMap()), origin)
        }
        return model.write(path, copySemanticValue(value), origin)
    }

    private fun contextForSurface(id: String): A2UIEvaluationContext = A2UIEvaluationContext(
        if (id == surfaceId) model.data else emptyMap(), catalogId = if (id == surfaceId) model.catalogId else null, surfaceId = id)

    private fun context(instance: A2UISemanticInstance, activated: Boolean = false): A2UIEvaluationContext =
        contextForSurface(surfaceId).copy(item = instance.item, index = instance.scope?.index, userActivated = activated)

    private fun rebuild(change: A2UIDataChange? = null) {
        if (surfaceId.isEmpty()) return
        val graph = this.graph
        val nextInstances = A2UISemanticTree(graph, { copySemanticValue(model.read(it)) }) { properties.paths(it) }.build()
        val impact = change?.let { reactive.impact(it) }
        val collectionPaths = (instances.values + nextInstances.values).mapNotNull { instance ->
            A2UITemplateSemantics.inlineBinding(graph.definitions[instance.componentId].orEmpty())?.let {
                A2UIDataPointer.resolve(it.first, instance.scope?.scopePath.orEmpty())
            }
        }.toSet()
        val bindingEdit = change?.origin == A2UIUpdateOrigin.BINDING && change.paths.none { path ->
            val changedPath = A2UIDataPointer.resolve(path)
            collectionPaths.any { A2UITemplateSemantics.isStructuralEdit(changedPath, it) }
        }
        val nextNodes = linkedMapOf<String, A2UISemanticNode>()
        for ((id, instance) in nextInstances) {
            val oldInstance = instances[id]
            val old = current?.nodes?.get(id)
            val handle = session.instances.acquire(id, A2UIInstanceIdentity(instance.component, instance.catalogId,
                instance.parentId?.let { nextNodes.getValue(it).handle }, instance.scope, instance.templateInputs, instance.item), bindingEdit)
            val unchanged = old != null && handle === old.handle && oldInstance == instance &&
                change != null && id !in impact!!.components && id !in impact.checks
            nextNodes[id] = if (unchanged) old!! else evaluate(instance, handle, graph)
        }
        val specs = nextInstances.mapValues { (_, instance) -> bindingSpecs(instance, graph) }
        val nextReactive = A2UIReactiveEngine()
        for ((id, instance) in nextInstances) registerDependencies(id, instance, nextReactive, graph)
        val removed = current?.nodes.orEmpty().keys - nextNodes.keys
        current?.nodes.orEmpty().forEach { (id, node) ->
            if (nextNodes[id]?.handle !== node.handle) writers.release(node.handle)
        }
        nextNodes.keys.toList().forEach { id ->
            val node = nextNodes.getValue(id)
            writers.replace(node.handle, id, specs.getValue(id))
            nextNodes[id] = node.copy(writableTokens = writers.tokens(node.handle))
        }
        reactive = nextReactive
        val changed = nextNodes.keys.filterTo(linkedSetOf()) { nextNodes[it] != current?.nodes?.get(it) }
        instances = nextInstances
        session.instances.retain(nextNodes.keys)
        current = A2UISemanticSnapshot(surfaceId, model.catalogId, protocolVersion, model.sendDataModel, ++revision,
            theme.revision, copySemanticMap(theme.overrideSnapshot()), metadata, copySemanticMap(model.data),
            graph.definitions.mapValues { copySemanticMap(it.value) }, nextNodes.toMap(), changed, removed)
    }

    private fun evaluate(instance: A2UISemanticInstance, handle: A2UISemanticNodeHandle, graph: A2UIComponentGraph): A2UISemanticNode {
        val definition = graph.definitions.getValue(instance.componentId)
        val scope = instance.scope?.scopePath.orEmpty()
        val diagnostics = mutableListOf<String>()
        val context = context(instance)
        val props = definition.filterKeys { it !in setOf("id", "component", "children", "action", "@catalogId", "@checks", "@accessibility") }
        validatePropertyKeys?.invoke(instance.catalogId, instance.component, props)
        @Suppress("UNCHECKED_CAST")
        val resolved = properties.resolve(props, context, model::read, scope, diagnostics) as Map<String, Any?>
        validateProperties?.invoke(instance.catalogId, instance.component, resolved, theme)?.let(diagnostics::addAll)
        @Suppress("UNCHECKED_CAST")
        val accessibility = properties.resolve(definition["@accessibility"] ?: emptyMap<String, Any?>(), context, model::read, scope, diagnostics) as? Map<String, Any?> ?: emptyMap()
        val checks = definition["@checks"] as? List<*> ?: emptyList<Any?>()
        val validation = properties.validation(checks, context, model::read, scope, diagnostics)
        @Suppress("UNCHECKED_CAST")
        val action = (definition["action"] as? Map<String, Any?>)?.let(::copySemanticMap)
        return A2UISemanticNode(handle, instance.componentId, instance.component, instance.catalogId, instance.parentId,
            instance.children, scope, instance.scope?.index, copySemanticMap(resolved), accessibility, validation, action,
            diagnostics.toList())
    }

    private fun bindingSpecs(instance: A2UISemanticInstance, graph: A2UIComponentGraph): Map<String, A2UIPropertyBindingSpec> {
        val definition = graph.definitions.getValue(instance.componentId)
        return writableProperties(instance.catalogId, instance.component).mapNotNull { (property, type) ->
            require(property.isNotBlank() && !property.startsWith("@") && !property.startsWith("__")) { "Invalid writable property '$property'" }
            require(type in A2UIPropertyWriterBindings.types) { "Invalid writable property type '$type'" }
            val value = definition[property] as? Map<*, *> ?: return@mapNotNull null
            val path = value["@path"] as? String ?: return@mapNotNull null
            require(value.size == 1) { "Writable properties require an exact @path binding" }
            property to A2UIPropertyBindingSpec(A2UIDataPointer.resolve(path, instance.scope?.scopePath.orEmpty()), type)
        }.toMap()
    }

    private fun registerDependencies(id: String, instance: A2UISemanticInstance, reactive: A2UIReactiveEngine, graph: A2UIComponentGraph) {
        val definition = graph.definitions.getValue(instance.componentId).filterKeys { it != "action" }
        val scope = instance.scope?.scopePath.orEmpty()
        val paths = properties.paths(definition).mapTo(linkedSetOf()) { A2UIDataPointer.resolve(it, scope) }
        paths.forEach { reactive.registerPath(id, it) }
        if (properties.containsCall(definition)) (paths + "__a2uiFunction__").forEach { reactive.registerFunction(id, it) }
        reactive.registerChecks(id, definition["@checks"] as? List<*> ?: emptyList<Any?>(), paths)
    }

    fun updateDataModelValue(path: String, value: Any?): A2UISemanticSnapshot? = operation {
        require(surfaceId.isNotEmpty()) { "No active surface" }
        rebuild(writeData(path, value, A2UIUpdateOrigin.BINDING))
    }

    fun updateProperty(handle: A2UISemanticNodeHandle, property: String, value: Any?, token: String): A2UISemanticSnapshot? {
        if (!validHandle(handle)) return null
        val binding = writers.resolve(handle, property, token, value) ?: return null
        val instance = instances[handle.id] ?: return null
        if (writableProperties(instance.catalogId, instance.component)[property] != binding.type) return null
        if (A2UIPropertyWriterBindings.sameJsonValue(model.read(binding.path), value)) return null
        return updateDataModelValue(binding.path, value)
    }

    fun dispatchAction(handle: A2UISemanticNodeHandle): String? {
        if (!validHandle(handle)) return null
        val node = current?.nodes?.get(handle.id) ?: return null
        if (!com.tencent.kuikly.a2ui.components.A2UIComponentSpecs.enabled(node.properties, node.validation.valid)) return null
        val instance = instances.getValue(handle.id)
        val prepared = A2UIActionDispatcher(values).prepare(node.action ?: return null, node.componentId, context(instance, true), clock) ?: return null
        val call = prepared["functionCall"] as? Map<*, *>
        if (call != null) { values.executePreparedAction(call, context(instance, true)); return null }
        val json = A2UIJsonValue.serializeToJson(prepared) ?: return null
        emitWireMessage?.invoke(json)
        return json
    }

    private fun validHandle(handle: A2UISemanticNodeHandle): Boolean = !closed && handle.owner === owner && current?.nodes?.get(handle.id)?.handle === handle
    fun setTheme(json: String): A2UISemanticSnapshot? = operation { val before = theme.revision; theme.patch(json); if (before != theme.revision) rebuild() }
    fun clearTheme(): A2UISemanticSnapshot? = operation { val before = theme.revision; theme.clear(); if (before != theme.revision) rebuild() }
    fun refreshTheme(): A2UISemanticSnapshot? = operation { if (current?.themeRevision != theme.revision) rebuild() }
    fun respondToAgent(surfaceId: String, requestId: String, result: Any?) = rpc.respondToAgent(surfaceId, requestId, result)
    fun failAgentRequest(surfaceId: String, requestId: String, error: A2UIRpcError) = rpc.failAgentRequest(surfaceId, requestId, error)
    fun invokeAgentFunction(name: String, args: Map<String, Any?>, catalogId: String? = null, timeoutMs: Long? = null, onComplete: (A2UIRpcResponse) -> Unit): String =
        rpc.invokeAgentFunction(surfaceId, name, args, timeoutMs, onComplete, catalogId)

    private fun operation(block: () -> Unit): A2UISemanticSnapshot? {
        check(!closed) { "Runtime is closed" }
        check(!busy) { "Runtime operations must not be reentrant" }
        val before = current
        busy = true
        try {
            recover(block)
            session.expireRpcRequests()
            while (pendingRefresh && surfaceId.isNotEmpty()) {
                pendingRefresh = false
                recover { rebuild(A2UIDataChange(emptySet(), A2UIUpdateOrigin.FUNCTION)) }
            }
        } finally { busy = false }
        if (current !== before) {
            current = current?.let { snapshot -> snapshot.copy(
                changedNodeIds = snapshot.nodes.keys.filterTo(linkedSetOf()) { snapshot.nodes[it] != before?.nodes?.get(it) },
                removedNodeIds = before?.nodes.orEmpty().keys - snapshot.nodes.keys,
            ) }
            onSnapshotChanged?.invoke(current)
        }
        return current
    }

    private fun recover(block: () -> Unit) {
        val oldGraph = graph; val oldMetadata = metadata; val oldCurrent = current
        val oldInstances = instances; val oldReactive = reactive; val oldRevision = revision
        val pending = pendingRefresh
        val restoreWriters = writers.checkpoint()
        try {
            session.atomic({
                graph = oldGraph; metadata = oldMetadata; current = oldCurrent; instances = oldInstances
                reactive = oldReactive; revision = oldRevision; pendingRefresh = pending; restoreWriters()
            }, block)
        } catch (error: IllegalArgumentException) {
            report("VALIDATION_FAILED", error.message ?: "Invalid A2UI message")
        }
    }

    private fun report(code: String, message: String) {
        val payload = linkedMapOf<String, Any?>("code" to code, "message" to message)
        if (surfaceId.isNotEmpty()) payload["surfaceId"] = surfaceId
        onProtocolError?.invoke(payload)
        emitWireMessage?.invoke(A2UIJsonValue.buildJsonString(mapOf("version" to "1.0", "error" to payload)))
    }

    private fun clearSurface() {
        val id = surfaceId
        session.endSurface(null)
        pendingRefresh = false
        reactive.reset()
        writers.reset()
        graph = emptyGraph()
        instances = emptyMap()
        metadata = emptyMap()
        model.reset()
        current = null
    }

    fun reset(): A2UISemanticSnapshot? = operation { clearSurface(); decoder.reset() }
    fun close() {
        if (closed) return
        reset()
        closed = true
        A2UITheme.removeListener(themeListener)
        onSnapshotChanged = null
        onProtocolError = null
        emitWireMessage = null
        onIncomingAgentCall = null
        values.customFunctionInvoker = null
    }

    private fun emptyGraph() = A2UIComponentGraph(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptySet())
}
