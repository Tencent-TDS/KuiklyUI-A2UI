package com.tencent.kuikly.a2ui.theme

/** Shared defaults and color mode. Call setters on the Kuikly Context Thread. */
object A2UITheme {
    private val builtIn by lazy { flattenTheme(A2UIThemeJson.parse(A2UIThemeDefaults.JSON)) }
    internal var defaults: Map<String, Any?> = emptyMap()
        private set
    private val listeners = linkedSetOf<() -> Unit>()
    private var appliedDefaultsJson: String? = null
    var mode: String = "light"
        private set
    var revision: Long = 0
        private set
    val globalResolver: A2UIThemeResolver by lazy { A2UIThemeResolver() }

    internal fun defaultValue(path: String): Any? = effectiveDefaults()[path]
    internal fun effectiveDefaults(): Map<String, Any?> = defaults.takeIf { it.isNotEmpty() } ?: builtIn

    fun setDefaultTheme(designTokensJson: String) {
        if (designTokensJson == appliedDefaultsJson) return
        val parsed = A2UIThemeJson.parse(designTokensJson)
        validateSections(parsed, false)
        val candidate = flattenTheme(parsed).toMutableMap()
        val colorModes = listOf("light", "dark")
        // Older complete themes used text_secondary for chart labels. Preserve their pairing with custom series colors.
        if ("chart_label" !in (parsed["colors"] as Map<*, *>)) {
            for (mode in colorModes) candidate["colors.chart_label.$mode"] = candidate["colors.text_secondary.$mode"]
        }
        validateTheme(candidate, builtIn, false) { candidate[it] }
        appliedDefaultsJson = designTokensJson
        if (candidate == effectiveDefaults()) return
        defaults = candidate
        changed()
    }

    fun setColorMode(mode: String) {
        require(mode == "light" || mode == "dark") { "Color mode must be 'light' or 'dark'" }
        if (this.mode == mode) return
        this.mode = mode
        changed()
    }

    fun addListener(listener: () -> Unit) { listeners.add(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }

    fun defaultThemeSnapshot(): Map<String, Any?> = expandTheme(effectiveDefaults())

    internal fun builtInSchema(): Map<String, Any?> = builtIn

    private fun changed() {
        revision++
        listeners.toList().forEach { it() }
    }
}

/** Stores only explicit surface overrides; inherited defaults are never copied into this object. */
class A2UIThemeResolver {
    private var overrides: Map<String, Any?> = emptyMap()
    private var localRevision: Long = 0
    val revision: Long get() = A2UITheme.revision + localRevision
    val overrideCount: Int get() = overrides.size
    internal fun checkpoint(): () -> Unit {
        val saved = overrides; val revision = localRevision
        return { overrides = saved; localRevision = revision }
    }

    fun value(path: String): Any? = copyThemeValue(if (overrides.containsKey(path)) overrides[path] else A2UITheme.defaultValue(path))

    fun shape(name: String): Float {
        val result = value("shape.$name") as? Number
            ?: throw IllegalArgumentException("Missing numeric theme field: shape.$name")
        return result.toFloat()
    }

    fun color(token: String): String {
        require(COLOR_TOKEN.matches(token)) { "Expected color token, got '$token'" }
        return value("colors.$token.${A2UITheme.mode}") as? String
            ?: throw IllegalArgumentException("Unknown color token '$token' in ${A2UITheme.mode} mode")
    }

    fun resolveColor(value: String): String = color(value)

    fun typography(role: String): Map<String, Any?> {
        val prefix = "typography.$role"
        val size = value("$prefix.size") as? Number
            ?: throw IllegalArgumentException("Unknown typography role '$role'")
        val lineHeight = value("$prefix.line_height") as? Number
            ?: throw IllegalArgumentException("Missing $prefix.line_height")
        val weight = value("$prefix.weight") as? Number
            ?: throw IllegalArgumentException("Missing $prefix.weight")
        val token = value("$prefix.color") as? String
            ?: throw IllegalArgumentException("Missing $prefix.color")
        return linkedMapOf<String, Any?>(
            "fontSize" to size.toFloat(),
            "lineHeight" to lineHeight.toFloat(),
            "fontWeight" to weight.toInt().toString(),
            "color" to color(token),
        ).apply {
            (value("$prefix.font_family") ?: value("typography.body.font_family"))?.let { put("fontFamily", it) }
            (value("$prefix.letter_spacing") ?: value("typography.body.letter_spacing"))?.let { put("letterSpacing", it) }
        }
    }

    fun patch(designTokensJson: String) {
        val parsed = A2UIThemeJson.parse(designTokensJson)
        validateSections(parsed, true)
        val patch = flattenTheme(parsed)
        val candidate = overrides.toMutableMap()
        patch.forEach { (path, value) ->
            if (value == null) {
                candidate.keys.filter { it == path || it.startsWith("$path.") }.forEach(candidate::remove)
            } else {
                candidate.keys.filter { it.startsWith("$path.") || path.startsWith("$it.") }.forEach(candidate::remove)
                candidate[path] = value
            }
        }
        val schema = A2UITheme.builtInSchema()
        validateTheme(candidate, schema, true) { path ->
            if (candidate.containsKey(path)) candidate[path] else A2UITheme.defaultValue(path)
        }
        if (candidate == overrides) return
        overrides = candidate.toMap()
        localRevision++
    }

    fun clear() {
        if (overrides.isEmpty()) return
        overrides = emptyMap()
        localRevision++
    }

    fun overrideSnapshot(): Map<String, Any?> = expandTheme(overrides)

    /** Resolves internal property trees; author-supplied colors must first pass resolveColor. */
    fun resolveColors(value: Any?): Any? = when (value) {
        is Map<*, *> -> value.entries.associate { (key, child) ->
            val name = key as? String ?: throw IllegalArgumentException("Property keys must be strings")
            name to if (isColorField(name) && child is String && !HEX_COLOR.matches(child) && !isDecimalColor(child)) {
                color(child)
            } else resolveColors(child)
        }
        is List<*> -> value.map(::resolveColors)
        else -> value
    }

    companion object {
        fun isColorField(name: String): Boolean = name == "color" || name.endsWith("Color", true)
    }
}

private val COLOR_TOKEN = Regex("^[a-z][a-z0-9_]*$")
private val HEX_COLOR = Regex("^#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
private fun isDecimalColor(value: String): Boolean = value.toLongOrNull() != null

private fun validateSections(value: Map<String, Any?>, patch: Boolean) {
    for (section in listOf("colors", "typography", "shape")) {
        if (!value.containsKey(section)) {
            require(patch) { "Default theme requires '$section'" }
            continue
        }
        require(value[section] is Map<*, *> || patch && value[section] == null) { "'$section' must be an object" }
    }
    (value["shape"] as? Map<*, *>)?.keys?.forEach { name ->
        require(name is String && COLOR_TOKEN.matches(name)) { "Shape fields must use snake_case: '$name'" }
    }
    val typography = value["typography"] as? Map<*, *>
    typography?.forEach { (role, fields) ->
        require(role is String && COLOR_TOKEN.matches(role)) { "Typography roles must use snake_case: '$role'" }
        (fields as? Map<*, *>)?.keys?.forEach { field ->
            require(field is String && COLOR_TOKEN.matches(field)) { "Typography fields must use snake_case: '$role.$field'" }
        }
    }
    val schema = A2UITheme.builtInSchema()
    fun validateContainers(path: String, child: Any?) {
        if (child is Map<*, *>) {
            require(!schema.containsKey(path)) { "Theme field '$path' cannot be an object" }
            child.forEach { (key, item) -> validateContainers(if (path.isEmpty()) key.toString() else "$path.$key", item) }
        }
    }
    validateContainers("", value)
}

private fun validateTheme(
    values: Map<String, Any?>,
    schema: Map<String, Any?>,
    patch: Boolean,
    lookup: (String) -> Any?,
) {
    if (!patch) schema.keys.forEach { require(values.containsKey(it)) { "Default theme missing '$it'" } }
    val containers = buildSet {
        schema.keys.forEach { path ->
            path.indices.forEach { index -> if (path[index] == '.') add(path.substring(0, index)) }
        }
    }
    values.forEach { (path, value) ->
        require(value != null) { "Theme field '$path' cannot be null" }
        var ancestor: String? = null
        var separator = path.indexOf('.')
        while (separator >= 0 && ancestor == null) {
            val prefix = path.substring(0, separator)
            if (schema.containsKey(prefix)) ancestor = prefix
            separator = path.indexOf('.', separator + 1)
        }
        require(ancestor == null) { "Theme field '$ancestor' cannot be an object" }
        require(path !in containers) { "Theme field '$path' must be an object" }
        when (val expected = schema[path]) {
            is Number -> require(value is Number) { "Theme field '$path' must be numeric" }
            is String -> require(value is String) { "Theme field '$path' must be a string" }
            is Boolean -> require(value is Boolean) { "Theme field '$path' must be boolean" }
            is List<*> -> require(value is List<*>) { "Theme field '$path' must be an array" }
            else -> require(expected == null) { "Unsupported theme field '$path'" }
        }
        if (value is Number) {
            require(value.toDouble().isFinite()) { "Theme field '$path' must be finite" }
            if (schema[path] is Number || path.startsWith("typography.")) {
                require(value.toFloat().isFinite()) { "Theme field '$path' exceeds the renderable numeric range" }
            }
            if (path.startsWith("shape.") && schema[path] is Number && !path.contains("_offset_")) {
                require(value.toDouble() >= 0) { "Theme field '$path' cannot be negative" }
            }
            if (path.contains("Opacity") || path.startsWith("shape.") && path.contains("_opacity")) {
                require(value.toDouble() in 0.0..1.0) { "Opacity '$path' must be between 0 and 1" }
            }
            if (path.endsWith("Weight") || path.startsWith("shape.") && path.endsWith("_weight") ||
                path.startsWith("typography.") && path.endsWith(".weight")) {
                require(value.toDouble() % 100.0 == 0.0 && value.toInt() in 100..900) { "'$path' must be 100..900 in steps of 100" }
            }
            if (path.startsWith("typography.") && path.substringAfterLast('.') in listOf("size", "line_height")) {
                require(value.toDouble() > 0) { "'$path' must be positive" }
            }
        }
    }
    require(lookup("shape.tabs_style") in listOf("underline", "segmented")) { "shape.tabs_style must be 'underline' or 'segmented'" }
    val colorTokens = values.keys.filter { it.startsWith("colors.") }.map { it.split('.')[1] }.toSet()
    colorTokens.forEach { token ->
        require(COLOR_TOKEN.matches(token)) { "Invalid color token '$token'" }
        for (mode in listOf("light", "dark")) {
            val path = "colors.$token.$mode"
            val color = lookup(path)
            require(color is String && HEX_COLOR.matches(color)) { "'$path' requires #RRGGBB or #AARRGGBB" }
        }
    }
    values.keys.filter { it.startsWith("colors.") }.forEach { path ->
        require(path.split('.').size == 3 && path.substringAfterLast('.') in listOf("light", "dark")) { "Invalid color field '$path'" }
    }
    val roles = (schema.keys + values.keys).filter { it.startsWith("typography.") }.map { it.split('.')[1] }.toSet()
    roles.forEach { role ->
        for (field in listOf("size", "line_height", "weight")) {
            require(lookup("typography.$role.$field") is Number) { "Missing numeric typography.$role.$field" }
        }
        val token = lookup("typography.$role.color")
        require(token is String && COLOR_TOKEN.matches(token)) { "typography.$role.color must be a color token" }
        for (mode in listOf("light", "dark")) {
            require(lookup("colors.$token.$mode") is String) { "Unknown typography color token '$token'" }
        }
    }
}

private fun flattenTheme(value: Map<String, Any?>): Map<String, Any?> {
    val result = linkedMapOf<String, Any?>()
    fun visit(path: String, child: Any?) {
        if (child is Map<*, *>) {
            child.forEach { (key, value) ->
                require(key is String && key.isNotEmpty() && !key.contains('.')) { "Theme keys must be non-empty and cannot contain '.'" }
                visit(if (path.isEmpty()) key else "$path.$key", value)
            }
        } else {
            result[path] = child
        }
    }
    visit("", value)
    return result
}

private fun expandTheme(value: Map<String, Any?>): Map<String, Any?> {
    val result = linkedMapOf<String, Any?>()
    value.forEach { (path, child) ->
        var target: MutableMap<String, Any?> = result
        val segments = path.split('.')
        segments.dropLast(1).forEach { segment ->
            @Suppress("UNCHECKED_CAST")
            val next = target.getOrPut(segment) { linkedMapOf<String, Any?>() } as MutableMap<String, Any?>
            target = next
        }
        target[segments.last()] = copyThemeValue(child)
    }
    return result
}

private fun copyThemeValue(value: Any?): Any? = when (value) {
    is Map<*, *> -> value.mapValues { copyThemeValue(it.value) }
    is List<*> -> value.map(::copyThemeValue)
    else -> value
}
