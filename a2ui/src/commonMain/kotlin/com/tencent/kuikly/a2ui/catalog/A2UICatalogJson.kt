package com.tencent.kuikly.a2ui.catalog

import com.tencent.kuikly.a2ui.parser.SimpleJsonParser

internal fun parseCatalogJson(text: String): Map<String, Any?> {
    try {
        CatalogJsonSyntax(text).check()
        return snapshotMap(SimpleJsonParser.parse(text) ?: throw A2UICatalogException("Catalog must be a JSON object"))
    } catch (error: A2UICatalogException) {
        throw error
    } catch (error: Exception) {
        throw A2UICatalogException("Malformed catalog JSON: ${error.message}")
    }
}

private class CatalogJsonSyntax(private val text: String) {
    private var index = 0
    fun check() {
        whitespace()
        if (text.getOrNull(index) != '{') fail()
        value(0)
        whitespace()
        if (index != text.length) fail()
    }
    private fun fail(): Nothing = throw A2UICatalogException("Malformed catalog JSON at offset $index")
    private fun whitespace() {
        while (text.getOrNull(index) in listOf(' ', '\n', '\r', '\t')) index++
    }
    private fun take(character: Char) {
        whitespace()
        if (text.getOrNull(index) != character) fail()
        index++
    }
    private fun value(depth: Int) {
        if (depth > 128) fail()
        whitespace()
        when (text.getOrNull(index)) {
            '{' -> {
                index++
                whitespace()
                val keys = mutableSetOf<String>()
                if (text.getOrNull(index) != '}') {
                    while (true) {
                        whitespace()
                        val key = string()
                        if (!keys.add(key)) throw A2UICatalogException("Duplicate JSON key '$key'")
                        take(':')
                        value(depth + 1)
                        whitespace()
                        if (text.getOrNull(index) != ',') break
                        index++
                    }
                }
                take('}')
            }
            '[' -> {
                index++
                whitespace()
                if (text.getOrNull(index) != ']') {
                    while (true) {
                        value(depth + 1)
                        whitespace()
                        if (text.getOrNull(index) != ',') break
                        index++
                    }
                }
                take(']')
            }
            '"' -> string()
            't' -> literal("true")
            'f' -> literal("false")
            'n' -> literal("null")
            else -> {
                val start = index
                if (text.getOrNull(index) == '-') index++
                if (text.getOrNull(index) == '0') index++ else {
                    if (text.getOrNull(index) !in '1'..'9') fail()
                    while (text.getOrNull(index) in '0'..'9') index++
                }
                if (text.getOrNull(index) == '.') {
                    index++
                    if (text.getOrNull(index) !in '0'..'9') fail()
                    while (text.getOrNull(index) in '0'..'9') index++
                }
                if (text.getOrNull(index) == 'e' || text.getOrNull(index) == 'E') {
                    index++
                    if (text.getOrNull(index) == '+' || text.getOrNull(index) == '-') index++
                    if (text.getOrNull(index) !in '0'..'9') fail()
                    while (text.getOrNull(index) in '0'..'9') index++
                }
                if (index == start) fail()
            }
        }
    }
    private fun literal(literal: String) {
        if (!text.startsWith(literal, index)) fail()
        index += literal.length
    }
    private fun string(): String {
        if (text.getOrNull(index) != '"') fail()
        index++
        val result = StringBuilder()
        while (index < text.length) {
            val character = text[index++]
            if (character == '"') return result.toString()
            if (character < ' ') fail()
            if (character != '\\') result.append(character) else {
                val escape = text.getOrNull(index++) ?: fail()
                result.append(when (escape) {
                    '"', '\\', '/' -> escape
                    'b' -> '\b'
                    'f' -> '\u000c'
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    'u' -> {
                        if (index + 4 > text.length) fail()
                        val code = text.substring(index, index + 4)
                        if (code.any { it !in "0123456789abcdefABCDEF" }) fail()
                        index += 4
                        code.toInt(16).toChar()
                    }
                    else -> fail()
                })
            }
        }
        fail()
    }
}

internal fun snapshot(value: Any?): Any? = when (value) {
    is Map<*, *> -> {
        val copy = linkedMapOf<String, Any?>()
        value.forEach { (key, item) ->
            if (key !is String) throw A2UICatalogException("JSON object keys must be strings")
            copy[key] = snapshot(item)
        }
        CatalogSnapshotMap(copy)
    }
    is List<*> -> CatalogSnapshotList(value.map { snapshot(it) })
    is String, is Boolean, null -> value
    is Number -> {
        if (!value.toDouble().isFinite()) throw A2UICatalogException("JSON numbers must be finite")
        value
    }
    else -> throw A2UICatalogException("Unsupported JSON value")
}

@Suppress("UNCHECKED_CAST")
internal fun snapshotMap(value: Map<String, Any?>): Map<String, Any?> = snapshot(value) as Map<String, Any?>

private class CatalogSnapshotMap(private val valuesSnapshot: Map<String, Any?>) : AbstractMap<String, Any?>() {
    override val entries: Set<Map.Entry<String, Any?>> = CatalogSnapshotSet(valuesSnapshot.map { (key, value) ->
        object : Map.Entry<String, Any?> {
            override val key = key
            override val value = value
            override fun equals(other: Any?): Boolean = other is Map.Entry<*, *> && key == other.key && value == other.value
            override fun hashCode(): Int = key.hashCode() xor (value?.hashCode() ?: 0)
        }
    })
    override fun get(key: String): Any? = valuesSnapshot[key]
    override fun containsKey(key: String): Boolean = valuesSnapshot.containsKey(key)
}
private class CatalogSnapshotList(private val valuesSnapshot: List<Any?>) : AbstractList<Any?>() {
    override val size: Int get() = valuesSnapshot.size
    override fun get(index: Int): Any? = valuesSnapshot[index]
}
internal class CatalogSnapshotSet<T>(values: Collection<T>) : AbstractSet<T>() {
    private val valuesSnapshot = values.toList()
    override val size: Int get() = valuesSnapshot.size
    override fun iterator(): Iterator<T> = object : Iterator<T> {
        private var index = 0
        override fun hasNext(): Boolean = index < size
        override fun next(): T = valuesSnapshot[index++]
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.catalogObject(label: String): Map<String, Any?> =
    this as? Map<String, Any?> ?: throw A2UICatalogException("$label must be an object")
internal fun Any?.catalogStrings(label: String): List<String> {
    val list = this as? List<*> ?: throw A2UICatalogException("$label must be an array of strings")
    if (list.any { it !is String } || list.distinct().size != list.size) throw A2UICatalogException("$label must contain unique strings")
    return list.map { it as String }
}
