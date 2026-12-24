package com.tencent.kuikly.a2ui.runtime

internal data class A2UITemplateScope(val indexPath: String, val scopePath: String, val index: Int?)

internal data class A2UITemplateInputs(
    val definitions: Map<String, Map<String, Any?>>,
    val rootValues: Map<String, Any?>,
)

internal object A2UITemplateSemantics {
    fun instanceId(originalId: String, indexPath: String): String = "${originalId}__${indexPath}"

    fun originalId(instanceId: String, isDefinition: Boolean, hasInstanceScope: Boolean): String {
        if (isDefinition && !hasInstanceScope) return instanceId
        val separator = instanceId.lastIndexOf("__")
        return if (separator > 0) instanceId.substring(0, separator) else instanceId
    }

    fun scopeIndex(scopePath: String): Int? = scopePath.substringAfterLast('/').toIntOrNull()

    fun rootScope(collectionPath: String, index: Int): A2UITemplateScope =
        A2UITemplateScope("$index", "/${collectionPath.removePrefix("/")}/$index", index)

    fun childScope(parent: A2UITemplateScope, ordinal: Int): A2UITemplateScope =
        parent.copy(indexPath = "${parent.indexPath}_$ordinal")

    fun itemScope(parent: A2UITemplateScope, collectionPath: String, index: Int): A2UITemplateScope {
        val base = if (collectionPath.startsWith('/')) collectionPath else "${parent.scopePath}/$collectionPath"
        return A2UITemplateScope("${parent.indexPath}_$index", "$base/$index", index)
    }

    fun canReuse(hadOld: Boolean, oldItem: Any?, newItem: Any?, inputsUnchanged: Boolean, rootAvailable: Boolean): Boolean =
        hadOld && oldItem == newItem && inputsUnchanged && rootAvailable

    fun isStructuralEdit(changedPath: String, collectionPath: String): Boolean =
        changedPath == "/" || changedPath == collectionPath || collectionPath.startsWith("$changedPath/") ||
            changedPath.startsWith("$collectionPath/") && !changedPath.removePrefix("$collectionPath/").contains('/')

    fun inlineBinding(definition: Map<String, Any?>): Pair<String, String>? {
        val children = definition["children"] as? Map<*, *> ?: return null
        val path = children["path"] as? String ?: return null
        val templateId = children["componentId"] as? String ?: return null
        return path to templateId
    }

    fun isComplete(templateId: String, definitions: Map<String, Map<String, Any?>>): Boolean {
        val visiting = mutableSetOf<String>()
        val complete = mutableSetOf<String>()
        fun visit(id: String): Boolean {
            if (id in complete) return true
            if (!visiting.add(id)) return false
            val definition = definitions[id] ?: return false
            if (definition["component"] !is String) return false
            val children = componentChildReferences(definition) + listOfNotNull(inlineBinding(definition)?.second)
            if (!children.all(::visit)) return false
            visiting.remove(id)
            complete.add(id)
            return true
        }
        return visit(templateId)
    }

    fun inputs(
        templateId: String,
        sourceDefinitions: Map<String, Map<String, Any?>>,
        dataPaths: (Map<String, Any?>) -> Set<String>,
        readRoot: (String) -> Any?,
    ): A2UITemplateInputs {
        val definitions = linkedMapOf<String, Map<String, Any?>>()
        val rootPaths = linkedSetOf<String>()
        fun visit(id: String) {
            if (id in definitions) return
            val definition = sourceDefinitions[id] ?: return
            definitions[id] = definition
            rootPaths.addAll(dataPaths(definition).filter { it.startsWith('/') })
            componentChildReferences(definition).forEach(::visit)
            inlineBinding(definition)?.let { (path, child) ->
                if (path.startsWith('/')) rootPaths.add(path)
                visit(child)
            }
        }
        visit(templateId)
        return A2UITemplateInputs(definitions, rootPaths.associateWith(readRoot))
    }
}
