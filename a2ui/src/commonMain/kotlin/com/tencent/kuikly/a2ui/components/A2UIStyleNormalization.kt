package com.tencent.kuikly.a2ui.components

object A2UIStyleNormalization {
    val outerControlKeys = setOf("flex", "__a2uiWeight", "margin", "marginTop", "marginRight", "marginBottom", "marginLeft")
    private val sides = listOf("Top", "Right", "Bottom", "Left")

    fun normalize(styles: Map<String, Any?>): Map<String, Any?> {
        val normalized = styles.filterValues { it != null }.toMutableMap()
        for (group in listOf("margin", "padding")) {
            val all = normalized[group] ?: continue
            val edges = sides.associate { side ->
                val key = group + side
                key to (normalized.remove(key) ?: all)
            }
            normalized.remove(group)
            normalized[group] = all
            normalized.putAll(edges)
        }
        return normalized
    }

    fun apply(props: MutableMap<String, Any?>, styles: Map<String, Any?>) {
        val normalized = normalize(styles)
        for ((key, value) in normalized) {
            props.remove(key)
            props[key] = value
        }
        if ("width" in normalized || "maxWidth" in normalized) {
            props.remove("__textAlignPostLayout")
            props.remove("__textInRowPostLayout")
        }
    }
}
