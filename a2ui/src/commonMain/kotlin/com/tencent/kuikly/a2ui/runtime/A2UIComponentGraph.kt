package com.tencent.kuikly.a2ui.runtime

internal data class A2UIComponentGraph(
    val definitions: Map<String, Map<String, Any?>>,
    val catalogIds: Map<String, String>,
    val parents: Map<String, String>,
    val childOrder: Map<String, Int>,
    val reachableIds: Set<String>,
)

internal fun componentChildReferences(definition: Map<String, Any?>): List<String> {
    val references = mutableListOf<String>()
    when (val children = definition["children"]) {
        is List<*> -> references.addAll(children.filterIsInstance<String>())
        is Map<*, *> -> (children["componentId"] as? String)?.let(references::add)
    }
    (definition["child"] as? String)?.let(references::add)
    when (definition["component"]) {
        "Tabs" -> (definition["tabs"] as? List<*>)?.forEach { tab ->
            ((tab as? Map<*, *>)?.get("child") as? String)?.let(references::add)
        }
        "Modal" -> {
            (definition["trigger"] as? String)?.let(references::add)
            (definition["content"] as? String)?.let(references::add)
        }
    }
    return references.distinct()
}

internal object A2UIComponentGraphBuilder {
    fun build(
        batch: List<*>,
        existingDefinitions: Map<String, Map<String, Any?>>,
        resolveCatalog: (Map<String, Any?>) -> String,
        hasImplementation: (catalogId: String, componentType: String) -> Boolean,
    ): A2UIComponentGraph {
        val definitions = existingDefinitions.toMutableMap()
        for (raw in batch) {
            @Suppress("UNCHECKED_CAST")
            val definition = raw as? Map<String, Any?> ?: continue
            val id = definition["id"] as? String ?: continue
            definitions[id] = definition
        }
        val catalogIds = linkedMapOf<String, String>()
        val references = linkedMapOf<String, List<String>>()
        for ((id, definition) in definitions) {
            val selected = resolveCatalog(definition)
            val type = definition["component"] as? String ?: continue
            require(hasImplementation(selected, type)) { "Component '$type' has no implementation in '$selected'" }
            catalogIds[id] = selected
            references[id] = componentChildReferences(definition)
        }
        val parents = linkedMapOf<String, String>()
        val childOrder = linkedMapOf<String, Int>()
        fun attach(child: String, parent: String, index: Int) {
            if (child == "root") throw IllegalArgumentException("Canonical root cannot have a component parent")
            val previous = parents[child]
            if (previous != null && previous != parent) throw IllegalArgumentException("Component '$child' has multiple parents '$previous' and '$parent'")
            parents[child] = parent
            childOrder[child] = index
        }
        for ((id, children) in references) {
            val trigger = definitions[id]?.takeIf { it["component"] == "Modal" }?.get("trigger") as? String
            children.forEachIndexed { index, child -> if (child != trigger) attach(child, id, index) }
        }
        for ((id, definition) in definitions) {
            if (definition["component"] != "Modal") continue
            val trigger = definition["trigger"] as? String ?: continue
            if (parents[trigger] == null) attach(trigger, id, 0)
        }
        val complete = mutableSetOf<String>()
        val visiting = mutableSetOf<String>()
        fun checkCycle(id: String) {
            if (id in complete) return
            if (!visiting.add(id)) throw IllegalArgumentException("Component reference cycle at '$id'")
            references[id].orEmpty().filter { it in definitions }.forEach(::checkCycle)
            visiting.remove(id)
            complete.add(id)
        }
        definitions.keys.forEach(::checkCycle)
        val childrenByParent = parents.entries.groupBy({ it.value }, { it.key })
        val reachable = mutableSetOf<String>()
        fun visit(id: String) {
            if (id !in definitions || !reachable.add(id)) return
            childrenByParent[id].orEmpty().forEach(::visit)
        }
        visit("root")
        return A2UIComponentGraph(definitions, catalogIds, parents, childOrder, reachable)
    }
}
