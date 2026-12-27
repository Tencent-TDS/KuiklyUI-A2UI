package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID

class A2UIComposeRegistry private constructor(internal val entries: Map<Pair<String, String>, Entry>) {
    class Entry internal constructor(
        val writableProperties: Map<String, String>,
        val validate: (Map<String, Any?>, com.tencent.kuikly.a2ui.theme.A2UIThemeResolver) -> List<String>,
        val content: @Composable (A2UIComposeComponentScope) -> Unit,
        internal val validateKeys: ((Map<String, Any?>) -> Unit)? = null,
    )

    internal fun entry(catalogId: String, component: String): Entry =
        entries[catalogId to component] ?: error("No Compose renderer for '$catalogId/$component'")

    fun capabilities(): A2UICapabilityRegistry = A2UICapabilityRegistry.forRenderer(
        entries.keys.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() })

    class Builder {
        private val entries = linkedMapOf<Pair<String, String>, Entry>()

        fun register(
            catalogId: String,
            component: String,
            writableProperties: Map<String, String> = emptyMap(),
            content: @Composable (A2UIComposeComponentScope) -> Unit,
        ): Builder = register(catalogId, component, writableProperties, { _, _ -> emptyList() }, content)

        fun register(
            catalogId: String,
            component: String,
            writableProperties: Map<String, String> = emptyMap(),
            validate: (Map<String, Any?>, com.tencent.kuikly.a2ui.theme.A2UIThemeResolver) -> List<String>,
            content: @Composable (A2UIComposeComponentScope) -> Unit,
        ): Builder = apply {
            require(catalogId.isNotBlank() && component.isNotBlank())
            require(catalogId to component !in entries) { "Renderer already registered; use override explicitly" }
            entries[catalogId to component] = Entry(writableProperties.toMap(), validate, content)
        }

        internal fun registerStandard(
            catalogId: String,
            component: String,
            writableProperties: Map<String, String> = emptyMap(),
            validate: (Map<String, Any?>, com.tencent.kuikly.a2ui.theme.A2UIThemeResolver) -> List<String>,
            content: @Composable (A2UIComposeComponentScope) -> Unit,
        ): Builder = apply {
            register(catalogId, component, writableProperties, validate, content)
            val entry = entries.getValue(catalogId to component)
            entries[catalogId to component] = Entry(entry.writableProperties, entry.validate, entry.content,
                { properties -> A2UIComposeContracts.styleKeys(component, properties) })
        }

        fun override(
            catalogId: String,
            component: String,
            writableProperties: Map<String, String> = emptyMap(),
            content: @Composable (A2UIComposeComponentScope) -> Unit,
        ): Builder = override(catalogId, component, writableProperties, { _, _ -> emptyList() }, content)

        fun override(
            catalogId: String,
            component: String,
            writableProperties: Map<String, String> = emptyMap(),
            validate: (Map<String, Any?>, com.tencent.kuikly.a2ui.theme.A2UIThemeResolver) -> List<String>,
            content: @Composable (A2UIComposeComponentScope) -> Unit,
        ): Builder = apply {
            require(catalogId to component in entries) { "Cannot override an unregistered renderer" }
            entries[catalogId to component] = Entry(writableProperties.toMap(), validate, content)
        }

        fun standardComponents(): Builder = apply {
            for (catalogId in listOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID)) {
                for (component in A2UIComposeStandardComponents.names) {
                    val writable = when (component) {
                        "TextField" -> mapOf("value" to "string")
                        "CheckBox" -> mapOf("value" to "boolean")
                        "Slider" -> mapOf("value" to "number")
                        else -> A2UIComposeExtendedComponents.writableProperties(component)
                    }
                    registerStandard(catalogId, component, writable, { props, theme -> A2UIComposeContracts.standard(component, props, theme) }) { scope -> A2UIComposeStandardComponents.Render(scope) }
                }
            }
        }

        fun tableComponent(): Builder = apply {
            registerStandard(KUIKLY_BASIC_CATALOG_ID, "Table", validate = A2UIComposeContracts::table) { ComposeTable(it) }
        }

        fun chartComponent(): Builder = apply {
            registerStandard(KUIKLY_BASIC_CATALOG_ID, "Chart", validate = A2UIComposeContracts::chart) { ComposeChart(it) }
        }

        fun build(): A2UIComposeRegistry = A2UIComposeRegistry(entries.toMap())
    }
}
