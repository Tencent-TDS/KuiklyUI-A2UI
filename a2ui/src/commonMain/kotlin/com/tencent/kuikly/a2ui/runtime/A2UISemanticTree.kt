package com.tencent.kuikly.a2ui.runtime

internal data class A2UISemanticInstance(
    val id: String,
    val componentId: String,
    val component: String,
    val catalogId: String,
    val parentId: String?,
    val children: List<String>,
    val scope: A2UITemplateScope?,
    val templateInputs: List<A2UITemplateInputs>,
    val item: Map<String, Any?>?,
)

internal class A2UISemanticTree(
    private val graph: A2UIComponentGraph,
    private val read: (String) -> Any?,
    private val paths: (Map<String, Any?>) -> Set<String>,
) {
    private fun complete(id: String, seen: MutableSet<String> = mutableSetOf()): Boolean {
        if (!seen.add(id)) return true
        val definition = graph.definitions[id] ?: return false
        return componentChildReferences(definition).all { complete(it, seen) }
    }

    fun build(): Map<String, A2UISemanticInstance> {
        val instances = linkedMapOf<String, A2UISemanticInstance>()
        fun visit(originalId: String, parent: String?, scope: A2UITemplateScope?, inputs: List<A2UITemplateInputs>): String? {
            val definition = graph.definitions[originalId] ?: return null
            val component = definition["component"] as? String ?: return null
            val catalog = graph.catalogIds[originalId] ?: return null
            val id = scope?.let { A2UITemplateSemantics.instanceId(originalId, it.indexPath) } ?: originalId
            require(id !in instances) { "Semantic instance identity collision at '$id'" }
            @Suppress("UNCHECKED_CAST")
            val item = scope?.let { read(it.scopePath) as? Map<String, Any?> }
            instances[id] = A2UISemanticInstance(id, originalId, component, catalog, parent, emptyList(), scope, inputs, item)
            val children = mutableListOf<String>()
            val binding = A2UITemplateSemantics.inlineBinding(definition)
            if (binding != null && complete(binding.second)) {
                val (path, templateId) = binding
                val collection = read(A2UIDataPointer.resolve(path, scope?.scopePath.orEmpty())) as? List<*>
                val templateInputs = inputs + A2UITemplateSemantics.inputs(templateId, graph.definitions, paths, read)
                collection.orEmpty().forEachIndexed { index, value ->
                    if (value is Map<*, *>) {
                        val itemScope = if (scope == null) A2UITemplateSemantics.rootScope(path, index)
                            else A2UITemplateSemantics.itemScope(scope, path, index)
                        visit(templateId, id, itemScope, templateInputs)?.let(children::add)
                    }
                }
            } else if (binding == null) {
                componentChildReferences(definition).forEachIndexed { ordinal, child ->
                    if (graph.parents[child] == originalId) {
                        val childScope = scope?.let { A2UITemplateSemantics.childScope(it, ordinal) }
                        visit(child, id, childScope, inputs)?.let(children::add)
                    }
                }
            }
            instances[id] = instances.getValue(id).copy(children = children.toList())
            return id
        }
        visit("root", null, null, emptyList())
        return instances
    }
}
