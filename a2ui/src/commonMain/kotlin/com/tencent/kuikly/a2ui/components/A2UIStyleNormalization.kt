package com.tencent.kuikly.a2ui.components

object A2UIStyleNormalization {
    val outerControlKeys = setOf("flex", "margin", "marginTop", "marginRight", "marginBottom", "marginLeft")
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

    fun growth(styles: Map<String, Any?>, weight: Any?): Any? =
        styles["flexGrow"] ?: styles["flex"] ?: weight

    fun apply(props: MutableMap<String, Any?>, styles: Map<String, Any?>) {
        val normalized = normalize(styles)
        for ((key, value) in normalized) {
            props.remove(key)
            props[key] = value
        }
        growth(normalized, null)?.let { props["flex"] = it }
        if ("alignSelf" in normalized || "width" in normalized || "maxWidth" in normalized) {
            props.remove("__textAlignPostLayout")
        }
    }
}
